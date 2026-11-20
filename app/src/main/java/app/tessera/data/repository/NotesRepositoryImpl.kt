package app.tessera.data.repository

import app.tessera.core.text.deriveTitleFromContent
import app.tessera.core.text.matchScore
import app.tessera.core.text.searchTerms
import app.tessera.core.util.Clock
import app.tessera.data.local.dao.NoteDao
import app.tessera.data.local.dao.TagDao
import app.tessera.data.local.entity.NoteTagCrossRef
import app.tessera.data.local.entity.TagEntity
import app.tessera.data.mapper.NoteMapper
import app.tessera.data.local.entity.NoteEntity
import app.tessera.domain.model.InviteResult
import app.tessera.domain.model.Note
import app.tessera.domain.model.NoteId
import app.tessera.domain.model.ShareMember
import app.tessera.domain.model.ShareRole
import app.tessera.domain.model.Tag
import app.tessera.domain.model.UserId
import app.tessera.domain.repository.NotesRepository
import app.tessera.domain.repository.SyncScheduler
import app.tessera.sync.ImageWorkScheduler
import app.tessera.sync.NoOpImageWorkScheduler
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

@Singleton
class NotesRepositoryImpl @Inject constructor(
    private val noteDao: NoteDao,
    private val tagDao: TagDao,
    private val noteMapper: NoteMapper,
    private val clock: Clock,
    private val syncScheduler: SyncScheduler,
    private val sharedNotes: SharedNotesGateway,
    private val imageWorkScheduler: ImageWorkScheduler = NoOpImageWorkScheduler,
) : NotesRepository {
    override fun observeNotes(): Flow<List<Note>> =
        combine(noteDao.observeActive(), tagDao.observeAllCrossRefs()) { notes, _ -> notes }
            .map { notes -> notes.map { note -> toDomain(note) }.filterNot(Note::isBlankDraft) }

    override fun observeNote(id: NoteId): Flow<Note?> =
        noteDao.observeById(id.value).map { note ->
            note?.let { toDomain(it) }
        }

    override fun searchNotes(query: String): Flow<List<Note>> {
        val terms = searchTerms(query)
        if (terms.isEmpty()) {
            return observeNotes()
        }

        // Smart, in-memory match over the active notes: case- and diacritic-insensitive across
        // scripts, with substring/prefix and typo (edit-distance) tolerance. Ranked by relevance,
        // then most-recently-updated. Reuses observeNotes() so results stay reactive to edits/sync.
        return observeNotes().map { notes ->
            notes
                .mapNotNull { note ->
                    matchScore(
                        title = note.title,
                        body = note.content,
                        tags = note.tags.map { it.name },
                        terms = terms,
                    )?.let { score -> note to score }
                }
                .sortedWith(
                    compareByDescending<Pair<Note, Int>> { it.second }
                        .thenByDescending { it.first.updatedAt },
                )
                .map { it.first }
        }
    }

    override suspend fun getNote(id: NoteId): Note? =
        noteDao.getById(id.value)?.let { toDomain(it) }

    override suspend fun createNote(ownerId: UserId?): Note {
        val now = clock.nowMs()
        val note =
            Note(
                id = NoteId(UUID.randomUUID().toString()),
                title = "",
                content = "",
                tags = emptyList(),
                isPinned = false,
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
                syncedAt = null,
                ownerId = ownerId,
            )
        noteDao.upsert(noteMapper.toEntity(note))
        syncScheduler.requestSync()
        return note
    }

    override suspend fun updateNote(note: Note): Note {
        if (note.isBlankDraft()) {
            tagDao.clearTagsForNote(note.id.value)
            noteDao.hardDelete(note.id.value)
            syncScheduler.requestSync()
            return note
        }

        val persisted =
            note.copy(
                title = deriveTitleFromContent(note.content),
                tags = noteMapper.normalizeTags(note.tags),
                updatedAt = clock.nowMs(),
                syncedAt = null,
            )

        replaceTags(persisted)
        // A content save leaves the share fields as stored: share/unshare/sync change them without touching updatedAt,
        // so the caller's copy (an editor's baseline from when it opened) can predate them, and writing it back would send
        // the text to the wrong document (the private one after a share, the deleted shared one after an unshare).
        // Archive and trash have their own writes too: an archive or a restore merged in from another device stays.
        val stored = noteDao.getById(note.id.value)
        val entity = noteMapper.toEntity(persisted).let { entity ->
            if (stored == null) {
                entity
            } else {
                entity.copy(
                    ownerId = stored.ownerId,
                    shareState = stored.shareState,
                    myRole = stored.myRole,
                    isArchived = stored.isArchived,
                    deletedAt = stored.deletedAt,
                )
            }
        }
        noteDao.upsert(entity)
        syncScheduler.requestSync()
        // The save may have removed an image reference from the content, orphaning its row; kick the
        // cleanup sweep so it stamps (and eventually reclaims) any now-unreferenced image.
        imageWorkScheduler.requestCleanup()
        return toDomain(entity, persisted.tags.map(Tag::name))
    }

    override suspend fun deleteNote(id: NoteId) {
        noteDao.softDelete(id.value, clock.nowMs())
        syncScheduler.requestSync()
    }

    override suspend fun permanentlyDeleteNote(id: NoteId) {
        tagDao.clearTagsForNote(id.value)
        noteDao.hardDelete(id.value)
        syncScheduler.requestSync()
    }

    override suspend fun restoreNote(id: NoteId) {
        noteDao.restore(id.value, clock.nowMs())
        syncScheduler.requestSync()
    }

    override suspend fun togglePin(id: NoteId) {
        val current = getNote(id) ?: return
        noteDao.setPinned(id.value, !current.isPinned, clock.nowMs())
        syncScheduler.requestSync()
    }

    override fun observeArchivedNotes(): Flow<List<Note>> =
        combine(noteDao.observeArchived(), tagDao.observeAllCrossRefs()) { notes, _ -> notes }
            .map { notes -> notes.map { note -> toDomain(note) }.filterNot(Note::isBlankDraft) }

    override fun observeDeletedNotes(): Flow<List<Note>> =
        combine(noteDao.observeDeleted(), tagDao.observeAllCrossRefs()) { notes, _ -> notes }
            .map { notes -> notes.map { note -> toDomain(note) }.filterNot(Note::isBlankDraft) }

    override suspend fun setArchived(id: NoteId, archived: Boolean) {
        noteDao.setArchived(id.value, archived, clock.nowMs())
        syncScheduler.requestSync()
    }

    override suspend fun shareNote(id: NoteId): Result<Unit> = sharedNotes.shareNote(id)

    override suspend fun inviteByEmail(
        id: NoteId,
        email: String,
        role: ShareRole,
    ): Result<InviteResult> = sharedNotes.inviteByEmail(id, email, role)

    override suspend fun changeRole(id: NoteId, uid: UserId, role: ShareRole): Result<Unit> =
        sharedNotes.changeRole(id, uid, role)

    override suspend fun removeMember(id: NoteId, uid: UserId): Result<Unit> =
        sharedNotes.removeMember(id, uid)

    override suspend fun leaveSharedNote(id: NoteId): Result<Unit> =
        sharedNotes.leaveSharedNote(id)

    override suspend fun unshareNote(id: NoteId): Result<Unit> = sharedNotes.unshareNote(id)

    override fun observeMembers(id: NoteId): Flow<List<ShareMember>> =
        sharedNotes.observeMembers(id)

    /** [tagNames]: the note's tags when the caller already has them (in their saved order); read from the table otherwise. */
    private suspend fun toDomain(entity: NoteEntity, tagNames: List<String>? = null): Note {
        val members =
            if (entity.shareState == NoteEntity.SHARE_STATE_SHARED) {
                sharedNotes.membersForNote(NoteId(entity.id))
            } else {
                emptyList()
            }
        return noteMapper.toDomain(entity, tagNames ?: tagDao.tagsForNote(entity.id), members)
    }

    private suspend fun replaceTags(note: Note) {
        val tagNames = note.tags.map { it.name }
        tagDao.clearTagsForNote(note.id.value)

        if (tagNames.isEmpty()) {
            return
        }

        val existingTags = tagDao.findByNames(tagNames).associateBy { it.name }
        val missingTags =
            tagNames
                .filterNot(existingTags::containsKey)
                .map { name -> TagEntity(id = UUID.randomUUID().toString(), name = name) }

        if (missingTags.isNotEmpty()) {
            tagDao.insertTags(missingTags)
        }

        val allTagsByName = tagDao.findByNames(tagNames).associateBy { it.name }
        val refs =
            tagNames.mapNotNull { name ->
                allTagsByName[name]?.let { tag ->
                    NoteTagCrossRef(noteId = note.id.value, tagId = tag.id)
                }
            }
        tagDao.linkTagsToNote(refs)
    }
}
