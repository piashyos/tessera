package app.tessera.data.repository

import android.util.Log
import app.tessera.core.util.Clock
import app.tessera.data.local.Transactor
import app.tessera.data.local.dao.FolderDao
import app.tessera.data.local.dao.NoteDao
import app.tessera.data.local.dao.NoteImageDao
import app.tessera.data.local.dao.SharedMemberDao
import app.tessera.data.local.dao.TagDao
import app.tessera.data.local.entity.FolderEntity
import app.tessera.data.local.entity.ImageStatus
import app.tessera.data.local.entity.NoteEntity
import app.tessera.data.local.entity.NoteFolderCrossRef
import app.tessera.data.local.entity.NoteTagCrossRef
import app.tessera.data.local.entity.TagEntity
import app.tessera.data.mapper.NoteImageMapper
import app.tessera.data.mapper.NoteMapper
import app.tessera.data.mapper.SharedNoteMapper
import app.tessera.data.remote.RemoteFolder
import app.tessera.data.remote.RemoteFoldersDataSource
import app.tessera.data.remote.RemoteImageRef
import app.tessera.data.remote.RemoteJournalEntry
import app.tessera.data.remote.RemoteNote
import app.tessera.data.remote.RemoteNotesDataSource
import app.tessera.data.remote.RemoteSharedNote
import app.tessera.data.remote.RemoteSharedNotesDataSource
import app.tessera.data.remote.RemoteTag
import app.tessera.data.remote.RemoteTagsDataSource
import app.tessera.domain.model.NoteId
import app.tessera.domain.model.ShareRole
import app.tessera.domain.model.UserId
import app.tessera.domain.model.canDeleteForAll
import app.tessera.domain.model.canEditContent
import app.tessera.domain.repository.SyncRepository
import app.tessera.domain.usecase.TESSERA_IMAGE_SCHEME
import app.tessera.sync.ImageWorkScheduler
import app.tessera.sync.NoOpImageWorkScheduler
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class SyncRepositoryImpl @Inject constructor(
    private val transactor: Transactor,
    private val noteDao: NoteDao,
    private val tagDao: TagDao,
    private val folderDao: FolderDao,
    private val sharedMemberDao: SharedMemberDao,
    private val noteImageDao: NoteImageDao,
    private val remote: RemoteNotesDataSource,
    private val remoteFolders: RemoteFoldersDataSource,
    private val remoteShared: RemoteSharedNotesDataSource,
    private val remoteTags: RemoteTagsDataSource,
    private val mapper: NoteMapper,
    private val sharedMapper: SharedNoteMapper,
    private val imageMapper: NoteImageMapper,
    private val clock: Clock,
    private val journalSyncer: JournalSyncer,
    private val imageWorkScheduler: ImageWorkScheduler = NoOpImageWorkScheduler,
) : SyncRepository {
    // Serializes every Room merge so the one-shot SyncWorker and the live Firestore listener — both
    // active right after sign-in — can't interleave their writes. Without this, two merges race on
    // the SQLite connection and a failed transaction in one can corrupt the other, surfacing as
    // "cannot start a transaction within a transaction" on the next write (e.g. creating a note).
    private val mergeMutex = Mutex()
    override suspend fun syncNow(uid: UserId): Result<Unit> =
        runCatching {
            Log.d(TAG, "syncNow start uid=${uid.value}")
            pushPendingFolders(uid)
            val remoteFolderList = remoteFolders.fetchAll(uid.value)
            Log.d(TAG, "Pulled ${remoteFolderList.size} folder(s) from Firestore")
            mergeRemoteFolders(uid, remoteFolderList)
            // Pull before push: a newer cloud copy must reach the merge (which keeps an unsent local
            // edit as a conflict copy) before the push would overwrite it with an older version.
            val remoteNoteList = remote.fetchAll(uid.value)
            Log.d(TAG, "Pulled ${remoteNoteList.size} note(s) from Firestore")
            mergeRemote(uid, remoteNoteList)
            pushPending(uid)
            val remoteSharedList = remoteShared.fetchAll(uid.value)
            Log.d(TAG, "Pulled ${remoteSharedList.size} shared note(s) from Firestore")
            mergeRemoteShared(uid, remoteSharedList)
            // Own runCatching: until the `users/{uid}/tags` rules are deployed this fails with
            // PERMISSION_DENIED, which must not stop the notes and folders that already synced.
            syncTagAppearances(uid)
            republishLostImageRefs(uid, remoteNoteList)
            mergeRemoteJournal(uid, journalSyncer.fetch(uid))
            journalSyncer.push(uid)
            Log.d(TAG, "syncNow finished uid=${uid.value}")
        }

    override suspend fun pushLocalChanges(uid: UserId): Result<Unit> =
        runCatching {
            pushPendingFolders(uid)
            pushPending(uid)
            journalSyncer.push(uid)
            // Sign-in wipes the local tables next; unsent tag appearances would be lost with them.
            runCatching { pushPendingTags(uid) }.onFailure(::logTagFailure)
        }

    override suspend fun purgeTombstones(uid: UserId): Result<Unit> =
        runCatching {
            val threshold = clock.nowMs() - TOMBSTONE_RETENTION_MS
            noteDao.purgeOldTombstones(threshold)
            folderDao.purgeOldTombstones(threshold)
            remote.deleteOlderTombstones(uid.value, threshold)
            remoteFolders.deleteOlderTombstones(uid.value, threshold)
            journalSyncer.purgeTombstones(uid, threshold)
        }

    override suspend fun purgeLocalTombstones(): Result<Unit> =
        runCatching {
            val threshold = clock.nowMs() - TOMBSTONE_RETENTION_MS
            noteDao.purgeOldTombstones(threshold)
            folderDao.purgeOldTombstones(threshold)
            journalSyncer.purgeLocalTombstones(threshold)
        }

    override suspend fun permanentlyDelete(uid: UserId, ids: List<NoteId>): Result<Unit> =
        runCatching {
            if (ids.isEmpty()) return@runCatching
            val raw = ids.map { it.value }
            val shared = raw.mapNotNull { noteDao.getById(it) }
                .filter { it.shareState == NoteEntity.SHARE_STATE_SHARED }
            // Remove the cloud docs first so the live snapshot / next pull can't resurrect them.
            remote.deleteByIds(uid.value, raw)
            // A shared note lives in `sharedNotes`: a manager/owner deletes it for everyone, anyone else
            // may only leave it (firestore.rules) — either way it drops out of this user's next pull.
            shared.forEach { note ->
                try {
                    if (ShareRole.fromWire(note.myRole).canDeleteForAll) {
                        remoteShared.deleteNote(note.id)
                    } else {
                        remoteShared.leaveNote(note.id, uid.value)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Rules deny a delete of a document that is already gone (another member or device
                    // deleted it): nothing is left to resurrect it, so the local copy still goes.
                    Log.w(TAG, "Shared delete rejected for ${note.id}; dropping the local copy", e)
                }
            }
            raw.forEach { id ->
                tagDao.clearTagsForNote(id)
                noteDao.hardDelete(id)
            }
        }

    override fun observeRemote(uid: UserId): Flow<Unit> {
        // Independent listeners — if the folders permission is missing/misconfigured in
        // Firestore rules, the folder snapshot stream can fail without blocking the
        // notes stream (and vice versa). Each side gets its own `catch` that logs the
        // cause and swallows the exception so the other side keeps flowing.
        val notesFlow = remote.observeNotes(uid.value)
            .onEach { remoteNotes ->
                Log.d(TAG, "Remote notes snapshot: ${remoteNotes.size} doc(s)")
                mergeRemote(uid, remoteNotes)
            }
            .catch { error -> Log.w(TAG, "Notes snapshot listener stopped", error) }
            .map { }
        val foldersFlow = remoteFolders.observeFolders(uid.value)
            .onEach { remoteFolderList ->
                Log.d(TAG, "Remote folders snapshot: ${remoteFolderList.size} doc(s)")
                mergeRemoteFolders(uid, remoteFolderList)
            }
            .catch { error -> Log.w(TAG, "Folders snapshot listener stopped", error) }
            .map { }
        val sharedFlow = remoteShared.observeSharedNotes(uid.value)
            .onEach { remoteSharedList ->
                Log.d(TAG, "Remote shared notes snapshot: ${remoteSharedList.size} doc(s)")
                mergeRemoteShared(uid, remoteSharedList)
            }
            .catch { error -> Log.w(TAG, "Shared notes snapshot listener stopped", error) }
            .map { }
        val tagsFlow = remoteTags.observeTags(uid.value)
            .onEach { remoteTagList ->
                Log.d(TAG, "Remote tags snapshot: ${remoteTagList.size} doc(s)")
                mergeRemoteTags(remoteTagList)
            }
            .catch { error -> Log.w(TAG, "Tags snapshot listener stopped", error) }
            .map { }
        val journalFlow = journalSyncer.observe(uid) { mergeRemoteJournal(uid, it) }
        return merge(foldersFlow, notesFlow, sharedFlow, tagsFlow, journalFlow)
    }

    private suspend fun mergeRemoteJournal(uid: UserId, entries: List<RemoteJournalEntry>) =
        mergeMutex.withLock { journalSyncer.merge(uid, entries) }

    private suspend fun syncTagAppearances(uid: UserId) {
        try {
            mergeRemoteTags(remoteTags.fetchAll(uid.value))
            pushPendingTags(uid)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logTagFailure(e)
        }
    }

    private fun logTagFailure(error: Throwable) {
        if (error is kotlinx.coroutines.CancellationException) throw error
        Log.w(TAG, "Tag appearance sync failed; notes and folders are unaffected", error)
    }

    private suspend fun pushPendingTags(uid: UserId) {
        val pending = tagDao.getPendingSync()
        if (pending.isEmpty()) return
        remoteTags.upsertAll(
            uid.value,
            pending.map { RemoteTag(name = it.name, color = it.color, icon = it.icon, updatedAt = it.updatedAt) },
        )
        val now = clock.nowMs()
        pending.forEach { tagDao.markSynced(it.name, now, it.updatedAt) }
    }

    internal suspend fun mergeRemoteTags(remoteTagList: List<RemoteTag>) = mergeMutex.withLock {
        transactor.transaction {
            val now = clock.nowMs()
            for (remoteTag in remoteTagList) {
                val local = tagDao.findByNames(listOf(remoteTag.name)).firstOrNull()
                if (local != null && local.updatedAt >= remoteTag.updatedAt) continue
                tagDao.applyRemote(remoteTag.name, remoteTag.color, remoteTag.icon, remoteTag.updatedAt, now)
            }
        }
    }

    private suspend fun pushPending(uid: UserId) {
        val pending =
            noteDao
                .getPendingSync()
                .filterNot { it.title.isBlank() && it.content.isBlank() }
        if (pending.isEmpty()) return

        val (shared, private) =
            pending.partition { it.shareState == NoteEntity.SHARE_STATE_SHARED }
        pushPendingPrivate(uid, private)
        pushPendingShared(shared)
    }

    private suspend fun pushPendingPrivate(uid: UserId, pending: List<NoteEntity>) {
        if (pending.isEmpty()) return
        val payload = pending.map { entity ->
            mapper.toRemote(
                entity,
                tagDao.tagsForNote(entity.id),
                folderId = folderDao.folderIdForNote(entity.id),
            )
        }
        remote.upsertAll(uid.value, payload)
        val now = clock.nowMs()
        pending.forEach { noteDao.markSynced(it.id, now, it.updatedAt) }
    }

    /**
     * Pushes content edits to `sharedNotes`. A note is pushed only when the current user may edit
     * content (their stale local role permits it); otherwise the local edit is left pending and will
     * be rolled back to the remote state on the next merge (see [mergeRemoteShared]).
     *
     * The local role check is only a cheap optimization — it can be stale (e.g. the user was
     * downgraded to VIEWER remotely but hasn't merged yet). The authoritative guard is the server's
     * security rules, which reject a content write from a non-editor. Such a rejection is handled
     * per-note: we log a warning and leave the note pending (no [NoteDao.markSynced]) so the
     * [mergeRemoteShared] call later in the same `syncNow` reconciles the role and rolls the edit
     * back. One note's push failure must never abort the whole sync.
     */
    private suspend fun pushPendingShared(pending: List<NoteEntity>) {
        if (pending.isEmpty()) return
        val now = clock.nowMs()
        for (entity in pending) {
            val role = ShareRole.fromWire(entity.myRole)
            if (!role.canEditContent) continue
            // Deleting a shared note "for everyone" is a tombstone (deletedAt) — a manager/owner
            // capability. An editor must not propagate a soft-delete to all members; withhold the
            // tombstone push (mirrors firestore.rules) and leave it pending for merge rollback.
            if (entity.deletedAt != null && !role.canDeleteForAll) continue
            try {
                remoteShared.pushSharedNote(
                    sharedMapper.toRemoteContent(entity, tagDao.tagsForNote(entity.id)),
                )
                noteDao.markSynced(entity.id, now, entity.updatedAt)
            } catch (e: kotlinx.coroutines.CancellationException) {
                // Never swallow structured-concurrency cancellation; let it unwind the coroutine.
                throw e
            } catch (e: Exception) {
                // The role may have been downgraded server-side; the push is rejected by rules.
                // Leave the note pending so the upcoming mergeRemoteShared rolls it back / refreshes
                // the role, instead of aborting the entire sync.
                Log.w(
                    TAG,
                    "Shared push rejected for ${entity.id}; leaving pending for merge reconciliation",
                    e,
                )
            }
        }
    }

    private suspend fun pushPendingFolders(uid: UserId) {
        val pending = folderDao.getPendingSync()
        if (pending.isEmpty()) {
            Log.d(TAG, "No pending folders to push")
            return
        }
        Log.d(TAG, "Pushing ${pending.size} folder(s) to Firestore")
        val payload = pending.map { entity ->
            RemoteFolder(
                id = entity.id,
                name = entity.name,
                parentId = entity.parentId,
                createdAt = entity.createdAt,
                updatedAt = entity.updatedAt,
                deletedAt = entity.deletedAt,
                color = entity.color,
                icon = entity.icon,
                position = entity.position,
            )
        }
        remoteFolders.upsertAll(uid.value, payload)
        val now = clock.nowMs()
        pending.forEach { folderDao.markSynced(it.id, now, it.updatedAt) }
    }

    internal suspend fun mergeRemote(
        uid: UserId,
        remoteNotes: List<RemoteNote>,
    ) = mergeMutex.withLock {
        // One transaction for the whole batch: writes commit (or roll back) atomically, so a
        // failure can't leave the connection mid-transaction and crash the next writer.
        transactor.transaction {
            val now = clock.nowMs()
            for (remoteNote in remoteNotes) {
                val local = noteDao.getById(remoteNote.id)
                // A note that is now shared lives in `sharedNotes`; the tombstone left behind in the
                // owner's private subtree on share must not clobber the shared copy.
                if (local != null && local.shareState == NoteEntity.SHARE_STATE_SHARED) continue
                // Before the content check: a manifest entry lands after its content edit and doesn't
                // bump updatedAt, so a snapshot carrying only the new entry is never "newer".
                mergeImageManifest(remoteNote.id, remoteNote.images)
                if (local != null && local.updatedAt >= remoteNote.updatedAt) continue
                // The cloud copy is newer but this device holds an edit that never went out (made
                // offline): keep it as its own note instead of silently replacing it.
                if (local != null && local.syncedAt == null && local.deletedAt == null &&
                    local.content != remoteNote.content &&
                    !(local.title.isBlank() && local.content.isBlank())
                ) {
                    keepAsConflictCopy(local, now)
                }

                noteDao.upsert(mapper.toEntity(remoteNote, ownerId = uid.value, syncedAt = now))
                replaceTags(remoteNote.id, remoteNote.tags)
                replaceFolderAssignment(remoteNote.id, remoteNote.folderId)
            }
        }
    }

    // ponytail: the copy shares the original's image ids (rows stay keyed to the original note), so
    // its images won't resolve on other devices; per-copy image rows if that ever matters.
    private suspend fun keepAsConflictCopy(local: NoteEntity, now: Long) {
        val copyId = UUID.randomUUID().toString()
        noteDao.upsert(local.copy(id = copyId, updatedAt = now, syncedAt = null))
        replaceTags(copyId, tagDao.tagsForNote(local.id))
        folderDao.folderIdForNote(local.id)?.let { folderDao.assignNote(NoteFolderCrossRef(copyId, it)) }
    }

    /**
     * Lands a pulled note's `images` manifest into Room. Upserts only entries with NO existing local
     * row (covers share recipients AND the owner's second device / fresh install) and NEVER overwrites
     * an existing row. Recipient rows carry the real owner's uid and `localPath = null`, so no file is
     * created here — only DB rows for the renderer/downloader. Runs inside the caller's transaction.
     */
    private suspend fun mergeImageManifest(noteId: String, manifest: Map<String, RemoteImageRef>) {
        if (manifest.isEmpty()) return
        val existing = noteImageDao.byNote(noteId).mapTo(mutableSetOf()) { it.imageId }
        imageMapper.rowsToUpsert(noteId, manifest, existing).forEach { noteImageDao.upsert(it) }
    }

    /**
     * Puts back the manifest entries of my uploaded images that the cloud copy lost (older builds
     * erased `images` on every push) or never got (the upload finished before the note's first push).
     * Only for images the cloud content still references, so one another device removed stays removed.
     * A failure never stops the sync; the next run tries again.
     */
    private suspend fun republishLostImageRefs(uid: UserId, remoteNotes: List<RemoteNote>) {
        try {
            val mine = noteImageDao.byOwnerAndStatus(uid.value, ImageStatus.UPLOADED)
                .filter { it.driveFileId != null }
                .groupBy { it.noteId }
            for (note in remoteNotes) {
                for (row in mine[note.id].orEmpty()) {
                    if (row.imageId in note.images) continue
                    if (TESSERA_IMAGE_SCHEME + row.imageId !in note.content) continue
                    remote.updateImageManifest(uid.value, note.id, row.imageId, imageMapper.toRemoteRef(row))
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not restore lost image manifest entries; the next sync retries", e)
        }
    }

    /**
     * Marks every image row of a note as [ImageStatus.ACCESS_LOST] (idempotent). Called when our
     * access to a shared note is revoked so the orphan sweep won't reclaim the owner's images and we
     * can restore them if we regain access.
     */
    private suspend fun markImagesAccessLost(noteId: String) {
        noteImageDao.byNote(noteId).forEach { row ->
            if (row.status != ImageStatus.ACCESS_LOST) {
                noteImageDao.upsert(row.copy(status = ImageStatus.ACCESS_LOST))
            }
        }
    }

    /**
     * Reverses [markImagesAccessLost] for a note whose access was regained. STATUS-AWARE, never a
     * blanket flip to UPLOADED: a row with a `driveFileId` is a real uploaded file → [ImageStatus.UPLOADED];
     * one without is a never-uploaded local image → [ImageStatus.LOCAL_ONLY]. A blanket UPLOADED would
     * hand a null fileId to the permission worker and the manifest patch.
     */
    private suspend fun restoreAccessLostImages(noteId: String) {
        noteImageDao.byNote(noteId).forEach { row ->
            if (row.status == ImageStatus.ACCESS_LOST) {
                val restored =
                    if (row.driveFileId != null) ImageStatus.UPLOADED else ImageStatus.LOCAL_ONLY
                noteImageDao.upsert(row.copy(status = restored))
            }
        }
    }

    /**
     * Merges the set of shared notes the current user is a member of. The snapshot is authoritative
     * about membership, so:
     *  - shared notes that vanished from the snapshot mean the user was removed (or left) — they are
     *    deleted locally. The owner is never evicted this way (unshare/delete is handled elsewhere).
     *  - for each present note the member mirror and the user's role are always refreshed.
     *  - content is applied last-write-wins, **except** when the user can no longer edit and has
     *    unsynced local edits: the remote content wins (role-downgrade rollback).
     */
    internal suspend fun mergeRemoteShared(
        uid: UserId,
        remoteShared: List<RemoteSharedNote>,
    ) = mergeMutex.withLock {
        transactor.transaction {
            val myUid = uid.value
            val now = clock.nowMs()
            val remoteIds = remoteShared.mapTo(mutableSetOf()) { it.id }

            noteDao.getSharedNotes()
                .filter { it.id !in remoteIds && it.myRole != ShareRole.OWNER.name }
                .forEach { evicted ->
                    // A LIVE shared note vanishing from the membership-filtered snapshot means our
                    // access was revoked (removed from the member set) — Firestore silently drops it
                    // from the query rather than surfacing a per-note PERMISSION_DENIED. Do NOT delete
                    // its image rows: mark them ACCESS_LOST so the orphan sweep leaves them be and we
                    // can restore them if re-added (see restoreAccessLostImages). A note that is
                    // already a local tombstone is a genuine delete/purge, not an access loss — leave
                    // its images to the normal orphan flow.
                    if (evicted.deletedAt == null) {
                        Log.d(TAG, "Shared note ${evicted.id} access lost; marking its images ACCESS_LOST")
                        markImagesAccessLost(evicted.id)
                    } else {
                        Log.d(TAG, "Evicting deleted shared note ${evicted.id}; leaving images to orphan flow")
                    }
                    noteDao.hardDelete(evicted.id) // CASCADE clears shared_members
                }

            for (remoteNote in remoteShared) {
                val local = noteDao.getById(remoteNote.id)
                val myRole = sharedMapper.myRole(remoteNote, myUid)
                val hasUnsyncedLocalEdits = local != null && local.syncedAt == null
                val remoteContentIsNewer = local == null || remoteNote.updatedAt > local.updatedAt
                val rollbackDowngrade = hasUnsyncedLocalEdits && !myRole.canEditContent

                if (remoteContentIsNewer || rollbackDowngrade) {
                    noteDao.upsert(sharedMapper.toEntity(remoteNote, myUid, syncedAt = now))
                    replaceTags(remoteNote.id, remoteNote.tags)
                } else {
                    // Keep newer local content (will be pushed) but still refresh share state/role.
                    noteDao.setShareState(remoteNote.id, NoteEntity.SHARE_STATE_SHARED, myRole.name)
                }
                sharedMemberDao.replaceForNote(remoteNote.id, sharedMapper.toMemberEntities(remoteNote))
                mergeImageManifest(remoteNote.id, remoteNote.images)
                // A note we can see again (re-added / access regained) may hold ACCESS_LOST image
                // rows from a prior eviction — restore them so they render and sync again. No-op for
                // notes that were never lost.
                restoreAccessLostImages(remoteNote.id)
            }
        }
        // Member sets may have changed for notes I own; reconcile my uploaded images' Drive
        // permissions so added members gain access and removed ones lose it. No-op when I own no
        // uploaded images.
        imageWorkScheduler.requestPermissionSync()
    }

    private suspend fun mergeRemoteFolders(
        @Suppress("UNUSED_PARAMETER") uid: UserId,
        remoteFolderList: List<RemoteFolder>,
    ) = mergeMutex.withLock {
        // `FolderEntity.parentId` is a deferred self-FK (checked at COMMIT). Upserting each folder in
        // its own transaction fails when a child arrives before its parent in the remote list, and
        // that failed commit corrupts the connection — crashing the next write. Doing the whole
        // batch in ONE transaction defers the check to a single commit, by which point every parent
        // row exists, so any insertion order is safe.
        transactor.transaction {
            val now = clock.nowMs()
            for (remoteFolder in remoteFolderList) {
                val local = folderDao.getById(remoteFolder.id)
                if (local != null && local.updatedAt >= remoteFolder.updatedAt) continue
                folderDao.upsert(
                    FolderEntity(
                        id = remoteFolder.id,
                        name = remoteFolder.name,
                        parentId = remoteFolder.parentId,
                        createdAt = remoteFolder.createdAt,
                        updatedAt = remoteFolder.updatedAt,
                        deletedAt = remoteFolder.deletedAt,
                        syncedAt = now,
                        color = remoteFolder.color,
                        icon = remoteFolder.icon,
                        position = remoteFolder.position ?: local?.position?.takeIf { local.parentId == remoteFolder.parentId },
                    ),
                )
            }
        }
    }

    private suspend fun replaceTags(
        noteId: String,
        tagNames: List<String>,
    ) {
        tagDao.clearTagsForNote(noteId)
        if (tagNames.isEmpty()) return

        val existing = tagDao.findByNames(tagNames).associateBy { it.name }
        val missing =
            tagNames
                .filterNot(existing::containsKey)
                .distinct()
                .map { name -> TagEntity(id = UUID.randomUUID().toString(), name = name) }
        if (missing.isNotEmpty()) {
            tagDao.insertTags(missing)
        }

        val byName = tagDao.findByNames(tagNames).associateBy { it.name }
        val refs =
            tagNames.mapNotNull { name ->
                byName[name]?.let { tag -> NoteTagCrossRef(noteId = noteId, tagId = tag.id) }
            }
        tagDao.linkTagsToNote(refs)
    }

    private suspend fun replaceFolderAssignment(noteId: String, folderId: String?) {
        folderDao.clearAssignment(noteId)
        if (folderId != null) {
            folderDao.assignNote(NoteFolderCrossRef(noteId = noteId, folderId = folderId))
        }
    }

    private companion object {
        const val TOMBSTONE_RETENTION_MS = 30L * 24 * 60 * 60 * 1000
        const val TAG = "SyncRepository"
    }
}
