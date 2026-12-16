package app.tessera.ui.editor

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tessera.domain.model.Folder
import app.tessera.domain.model.CoverPhoto
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.InviteResult
import app.tessera.domain.model.Note
import app.tessera.domain.model.NoteId
import app.tessera.domain.model.ShareRole
import app.tessera.domain.model.Tag
import app.tessera.domain.model.UserId
import app.tessera.domain.model.toNoteCover
import app.tessera.domain.model.isShared
import app.tessera.domain.repository.AuthRepository
import app.tessera.domain.repository.CoverPhotoRepository
import app.tessera.domain.repository.FolderRepository
import app.tessera.domain.repository.ShareContactsRepository
import app.tessera.domain.usecase.ChangeMemberRoleUseCase
import app.tessera.domain.usecase.DeleteNoteUseCase
import app.tessera.domain.usecase.GetNoteUseCase
import app.tessera.domain.usecase.InsertImageUseCase
import app.tessera.domain.usecase.InviteMemberUseCase
import app.tessera.domain.usecase.LeaveSharedNoteUseCase
import app.tessera.domain.usecase.ObserveMembersUseCase
import app.tessera.domain.usecase.ObserveNotesUseCase
import app.tessera.domain.usecase.PermanentlyDeleteNoteUseCase
import app.tessera.domain.usecase.RemoveMemberUseCase
import app.tessera.domain.usecase.ShareNoteUseCase
import app.tessera.domain.usecase.UnshareNoteUseCase
import app.tessera.domain.usecase.UpdateNoteUseCase
import app.tessera.core.text.notedoc.NoteBlock
import app.tessera.core.text.notedoc.NoteMarkdown
import app.tessera.ui.editor.components.NoteObjectImageSourceFactory
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val AutosaveDebounceMs = 500L

@HiltViewModel
class NoteEditorViewModel @Inject constructor(
    private val getNoteUseCase: GetNoteUseCase,
    private val updateNoteUseCase: UpdateNoteUseCase,
    private val observeNotesUseCase: ObserveNotesUseCase,
    private val deleteNoteUseCase: DeleteNoteUseCase,
    private val permanentlyDeleteNoteUseCase: PermanentlyDeleteNoteUseCase,
    private val observeMembersUseCase: ObserveMembersUseCase,
    private val shareNoteUseCase: ShareNoteUseCase,
    private val inviteMemberUseCase: InviteMemberUseCase,
    private val changeMemberRoleUseCase: ChangeMemberRoleUseCase,
    private val removeMemberUseCase: RemoveMemberUseCase,
    private val leaveSharedNoteUseCase: LeaveSharedNoteUseCase,
    private val unshareNoteUseCase: UnshareNoteUseCase,
    private val insertImageUseCase: InsertImageUseCase,
    private val objectImageSourceFactory: NoteObjectImageSourceFactory,
    private val linkCardSourceFactory: app.tessera.ui.editor.components.NoteLinkCardSourceFactory,
    private val driveAuthManager: app.tessera.data.drive.DriveAuthManager,
    private val authRepository: AuthRepository,
    private val folderRepository: FolderRepository,
    private val coverPhotoRepository: CoverPhotoRepository,
    private val shareContactsRepository: ShareContactsRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val noteId: NoteId = NoteId(
        savedStateHandle.get<String>("noteId")
            ?: error("NoteEditorViewModel requires 'noteId' in SavedStateHandle"),
    )

    /** Pictures of the editor, bound to [viewModelScope] so loads end with the ViewModel. The screen hands it to the editor. */
    val imageSource by lazy { objectImageSourceFactory.create(viewModelScope) }

    /** Metadata of the link cards, bound to [viewModelScope] as [imageSource] is. */
    val linkCardSource by lazy { linkCardSourceFactory.create(viewModelScope) }

    /**
     * Consent prompts from the Drive auth flow. A recipient's first image download (or an owner's
     * first upload) with no cached token makes [DriveAuthManager.accessToken] emit a `PendingIntent`
     * here; the screen launches it via `StartIntentSenderForResult` to obtain the `drive.file` scope.
     */
    val consentRequests: kotlinx.coroutines.flow.SharedFlow<android.app.PendingIntent> =
        driveAuthManager.consentRequests

    /**
     * One-shot stream of newly-inserted imageIds. [insertImage] sends here AFTER
     * [InsertImageUseCase] succeeds; the screen collects it once the editor is there and splices the span at the caret via
     * [RichBodyActions.insertImage]. The channel keeps an id until then (a picker result that lands while the note is still
     * loading, or after a process death) and hands each one out once, so re-collection (config change) does not re-insert it.
     */
    private val _imageInserts = Channel<String>(Channel.UNLIMITED)
    val imageInserts: Flow<String> = _imageInserts.receiveAsFlow()

    private val _state = MutableStateFlow(
        NoteEditorState(
            noteId = noteId.value,
            currentUserId = authRepository.currentUser.value?.value,
        ),
    )
    val state: StateFlow<NoteEditorState> = _state.asStateFlow()

    // The baseline Note preserves immutable fields (id, createdAt, ownerId, deletedAt, syncedAt)
    // across saves. Starts null until the initial load completes.
    private var baselineNote: Note? = null

    /** The store's latest snapshot of the note while it loads (no baseline yet): the load shows it when it is newer than what it read. */
    private var loadingSnapshot: Note? = null

    private var autosaveJob: Job? = null
    private var autosavePending = false

    /** Writes run one at a time; each compares the screen's text with what the previous one wrote (see [persist]). */
    private val persistMutex = Mutex()

    /** Set by delete / leave: nothing writes the note after that, not even a write that was already waiting. */
    private var closed = false

    /** Outlives [viewModelScope]: the last save of [onCleared] must not die with it, and must not block the main thread. */
    private val lastSaveScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        viewModelScope.launch {
            val read = getNoteUseCase(noteId)
            if (read != null) {
                prefetchImageSizes(read.content) // before `content` reaches the state: the placeholders get their exact size, nothing jumps (spec §3.1)
                // A newer version stored while the prefetch suspended found no baseline (see [applyRemoteIfIdle]): show that one.
                val note = loadingSnapshot?.takeIf { it.updatedAt > read.updatedAt } ?: read
                loadingSnapshot = null
                // after the prefetch, which suspends: a flush in that window (Back) would find a baseline and an empty content and delete the note as blank
                baselineNote = note
                val me = authRepository.currentUser.value
                _state.update { current ->
                    current.copy(
                        content = note.content,
                        tags = note.tags.map { it.name },
                        isPinned = note.isPinned,
                        cover = note.cover,
                        updatedAt = note.updatedAt,
                        isOwner = me != null && (note.ownerId == null || note.ownerId == me),
                        isLoading = false,
                    )
                }
            } else {
                _state.update { it.copy(isLoading = false) }
            }
        }

        viewModelScope.launch {
            observeNotesUseCase().collect { allNotes ->
                val allTagNames = allNotes
                    .flatMap { it.tags }
                    .map { it.name }
                    .distinct()
                _state.update { current ->
                    val noteTags = current.tags.toSet()
                    current.copy(availableTags = allTagNames.filter { it !in noteTags })
                }
                // Live content: when a collaborator's edit has merged into the local store,
                // adopt it in the open editor. observeNotes reflects the same store the remote
                // Firestore listener writes into, so this is near-realtime for shared notes.
                // Not in the list: a draft, archived, in the trash — or gone from this device (see [storedOrGone]).
                val note = allNotes.firstOrNull { it.id == noteId }
                if (note != null) applyRemoteIfIdle(note) else baselineNote?.let { storedOrGone(it) }
            }
        }

        // Folder breadcrumb: the note's folder + its ancestor chain, resolved into a
        // root → leaf list of names. Recomputes when the assignment or any folder changes.
        viewModelScope.launch {
            combine(
                folderRepository.observeFolderForNote(noteId),
                folderRepository.observeFolders(),
            ) { folderId, folders ->
                buildBreadcrumb(folderId, folders)
            }.collect { breadcrumb ->
                _state.update { it.copy(folderBreadcrumb = breadcrumb) }
            }
        }

        // Live membership: drives the avatar/members UI and derives the current user's role.
        // A note is shared exactly when it has members; private notes emit an empty list.
        viewModelScope.launch {
            observeMembersUseCase(noteId).collect { members ->
                val me = authRepository.currentUser.value
                val myRole = members.firstOrNull { it.uid == me }?.role
                _state.update { current ->
                    current.copy(
                        members = members,
                        isShared = members.isNotEmpty(),
                        myRole = myRole,
                    )
                }
            }
        }

        viewModelScope.launch {
            combine(
                shareContactsRepository.observeShareContacts(),
                observeMembersUseCase(noteId),
            ) { contacts, members ->
                val excluded = members.map { it.uid }.toSet() + authRepository.currentUser.value
                contacts.filter { it.uid !in excluded }
            }.collect { candidates ->
                _state.update { it.copy(inviteCandidates = candidates) }
            }
        }
    }

    /** Reads the bounds of the note's local images off the main thread. A failure only means the placeholders are 160dp: the note opens anyway. */
    private suspend fun prefetchImageSizes(content: String) {
        if (!content.contains("tessera-img://")) return
        try {
            withContext(Dispatchers.IO) {
                val srcs = NoteMarkdown.parse(content).blocks.filterIsInstance<NoteBlock.Image>().map { it.src }
                if (srcs.isNotEmpty()) imageSource.prefetchSizes(srcs)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    fun onContentChange(content: String) {
        _state.update { it.copy(content = content) }
        scheduleAutosave()
    }

    fun onAddTag(tag: String) {
        if (!_state.value.canEditContent) return // a viewer: the sync would roll it back
        _state.update { current ->
            // In the order the store keeps them (case-insensitive): an appended tag would differ from the saved list for good,
            // and every later sync would be taken for a local edit and ignored.
            val newTags = (current.tags + tag).distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
            current.copy(
                tags = newTags,
                availableTags = current.availableTags.filter { it != tag },
            )
        }
        scheduleAutosave()
    }

    fun onRemoveTag(tag: String) {
        if (!_state.value.canEditContent) return
        _state.update { current ->
            val newTags = current.tags.filter { it != tag }
            current.copy(tags = newTags)
        }
        scheduleAutosave()
    }

    fun onTogglePin() {
        if (!_state.value.canEditContent) return
        _state.update { it.copy(isPinned = !it.isPinned) }
        scheduleAutosave()
    }

    fun onSetCover(photo: CoverPhoto) {
        if (!_state.value.canEditContent) return
        _state.update { it.copy(cover = photo.toNoteCover()) }
        scheduleAutosave()
        lastSaveScope.launch { coverPhotoRepository.trackDownload(photo) }
    }

    fun onRemoveCover() {
        if (!_state.value.canEditContent) return
        _state.update { it.copy(cover = null) }
        scheduleAutosave()
    }

    /**
     * Compress + store [uri] as a Drive-backed image for this note, then signal the editor to
     * splice `![](tessera-img://<id>)` at the caret. The markup is emitted ONLY after the use case
     * succeeds — a failed compression/insertion inserts nothing. Local inserts are sub-second
     * (per spec), so no progress UI is shown on this path.
     */
    fun insertImage(uri: Uri) {
        viewModelScope.launch {
            insertImageUseCase(noteId, uri).onSuccess { imageId ->
                _imageInserts.send(imageId)
            }
        }
    }

    /** Intermediate save (ON_STOP): never deletes, a blank text is left alone (see [persist]). */
    fun flush(): Job {
        autosaveJob?.cancel()
        autosaveJob = null
        autosavePending = false
        return viewModelScope.launch { persist() }
    }

    /** Back (arrow or system): the last save of the visit; a note left blank is deleted. */
    fun flushAndLeave(): Job {
        autosaveJob?.cancel()
        autosaveJob = null
        autosavePending = false
        return viewModelScope.launch { persist(leaving = true) }
    }

    fun delete() {
        autosaveJob?.cancel()
        autosaveJob = null
        autosavePending = false
        // A late autosave or flush (the editor's dispose hands over its last key after this) must not write the note back
        // out of the trash: `persist` does nothing without a baseline.
        baselineNote = null
        closed = true
        // Behind a write that is already running: it upserts from its baseline with deletedAt = null, so a delete that
        // slipped in between its steps would be undone by it.
        viewModelScope.launch { withContext(NonCancellable) { persistMutex.withLock { deleteNoteUseCase(noteId) } } }
    }

    // --- Sharing actions (Phase 4) ---

    /** Owner promotes a private note to shared, then opens the members sheet to invite people. */
    fun makeShared() {
        viewModelScope.launch {
            shareNoteUseCase(noteId)
                .onSuccess {
                    _state.update { it.copy(membersSheetVisible = true) }
                }
                .onFailure {
                    _state.update { it.copy(shareError = ShareError.Share) }
                }
        }
    }

    /** Dismisses the one-shot [NoteEditorState.shareError] after the UI has shown it. */
    fun clearShareError() {
        _state.update { it.copy(shareError = null) }
    }

    fun openMembersSheet() {
        _state.update { it.copy(membersSheetVisible = true, inviteState = InviteUiState.Idle) }
    }

    fun dismissMembersSheet() {
        _state.update { it.copy(membersSheetVisible = false, inviteState = InviteUiState.Idle) }
    }

    /** Resets the invite feedback when the user edits the email field again. */
    fun onInviteInputChanged() {
        if (_state.value.inviteState != InviteUiState.Idle) {
            _state.update { it.copy(inviteState = InviteUiState.Idle) }
        }
    }

    fun invite(email: String, role: ShareRole) {
        val trimmed = email.trim()
        if (trimmed.isEmpty()) return
        _state.update { it.copy(inviteState = InviteUiState.Loading) }
        viewModelScope.launch {
            inviteMemberUseCase(noteId, trimmed, role)
                .onSuccess { result ->
                    val next = when (result) {
                        InviteResult.Added -> InviteUiState.Added
                        InviteResult.UserNotFound -> InviteUiState.UserNotFound
                        InviteResult.AlreadyMember -> InviteUiState.AlreadyMember
                    }
                    _state.update { it.copy(inviteState = next) }
                }
                .onFailure {
                    _state.update { it.copy(inviteState = InviteUiState.Error) }
                }
        }
    }

    fun changeRole(uid: UserId, role: ShareRole) {
        viewModelScope.launch {
            changeMemberRoleUseCase(noteId, uid, role).onFailure {
                _state.update { it.copy(shareError = ShareError.ChangeRole) }
            }
        }
    }

    fun removeMember(uid: UserId) {
        viewModelScope.launch {
            removeMemberUseCase(noteId, uid).onFailure {
                _state.update { it.copy(shareError = ShareError.RemoveMember) }
            }
        }
    }

    /** Current user leaves the shared note: the screen closes once it went through ([NoteEditorState.left]). */
    fun leave() {
        if (_state.value.leaving) return
        autosaveJob?.cancel()
        autosaveJob = null
        autosavePending = false
        val baseline = baselineNote
        baselineNote = null
        closed = true
        _state.update { it.copy(leaving = true) } // read-only until it is through: offline the write waits for the server
        viewModelScope.launch {
            val result = withContext(NonCancellable) { persistMutex.withLock { leaveSharedNoteUseCase(noteId) } }
            result
                .onSuccess { _state.update { it.copy(left = true) } }
                .onFailure {
                    // Still on the note: writes resume, and the autosave this leave cancelled is made up for.
                    closed = false
                    baselineNote = baseline
                    _state.update { it.copy(leaving = false, shareError = ShareError.Leave) }
                    scheduleAutosave()
                }
        }
    }

    /** Owner returns the note to their private subtree; the editor stays open on the now-private note. */
    fun unshare() {
        viewModelScope.launch {
            unshareNoteUseCase(noteId)
                .onSuccess {
                    _state.update {
                        it.copy(
                            membersSheetVisible = false,
                            isShared = false,
                            myRole = null,
                            members = emptyList(),
                        )
                    }
                }
                .onFailure {
                    _state.update { it.copy(shareError = ShareError.Unshare) }
                }
        }
    }

    /**
     * Walks the parent chain of [folderId] using [folders], producing the names ordered
     * root → leaf. Returns empty when the note has no folder. A visited-set guards against
     * cyclic `parentId` data so the walk always terminates.
     */
    private fun buildBreadcrumb(folderId: FolderId?, folders: List<Folder>): List<String> {
        if (folderId == null) return emptyList()
        val byId = folders.associateBy { it.id }
        val chain = ArrayDeque<String>()
        val visited = mutableSetOf<FolderId>()
        var current: Folder? = byId[folderId]
        while (current != null && visited.add(current.id)) {
            chain.addFirst(current.name)
            current = current.parentId?.let { byId[it] }
        }
        return chain.toList()
    }

    /**
     * Adopts [remote] into the open editor, but only when the user has no unsaved local edits —
     * otherwise an incoming snapshot would wipe their in-progress typing. This is document-level
     * last-write-wins (v1, pre-CRDT): concurrent edits still resolve by `updatedAt` in the sync
     * layer; here we only surface the already-merged result without clobbering the local draft.
     */
    private fun applyRemoteIfIdle(remote: Note) {
        val baseline = baselineNote ?: run {
            if (_state.value.isLoading) loadingSnapshot = remote // the load picks it up when it is the newer one
            return
        }
        val current = _state.value
        val baselineTags = baseline.tags.map { it.name }
        val hasLocalEdits = current.content != baseline.content ||
            current.isPinned != baseline.isPinned ||
            current.cover != baseline.cover ||
            current.tags != baselineTags
        if (hasLocalEdits) return

        // Only adopt a snapshot that is strictly newer than what we already have. Right after
        // an autosave the local store echoes our own write back through Firestore, and that
        // echo can briefly carry the PRE-edit content (eventual consistency) stamped with an
        // older `updatedAt`. Adopting it would push stale text into the open editor — and since
        // the editor then has no unsaved edits, it reloads it, resurrecting the
        // character the user just deleted. A genuine collaborator edit always has a newer
        // `updatedAt`, so live sync still flows through.
        if (remote.updatedAt <= baseline.updatedAt) return

        baselineNote = remote
        val remoteTags = remote.tags.map { it.name }
        if (remote.content != current.content ||
            remote.isPinned != current.isPinned ||
            remote.cover != current.cover ||
            remoteTags != current.tags ||
            remote.updatedAt != current.updatedAt
        ) {
            _state.update {
                it.copy(
                    content = remote.content,
                    tags = remoteTags,
                    isPinned = remote.isPinned,
                    cover = remote.cover,
                    updatedAt = remote.updatedAt,
                )
            }
        }
    }

    /**
     * The note as stored now; null when it left this device while open and not by this screen ([closed]): the user was
     * removed from the shared note, or it was deleted for everyone / on another device. A save would bring it back (for a
     * shared note: as a copy whose push the rules reject, dropped again by the next sync), so nothing writes any more and
     * the screen is told ([NoteEditorState.noteGone]).
     */
    private suspend fun storedOrGone(baseline: Note): Note? {
        val stored = getNoteUseCase(noteId)
        // A note opened from the trash is a tombstone from the start; one that turns into one while open was deleted elsewhere.
        if (stored != null && (stored.deletedAt == null || baseline.deletedAt != null)) return stored
        if (!closed) {
            closed = true
            _state.update { it.copy(noteGone = true) }
        }
        return null
    }

    private fun scheduleAutosave() {
        autosaveJob?.cancel()
        autosavePending = true
        autosaveJob = viewModelScope.launch {
            delay(AutosaveDebounceMs)
            autosavePending = false
            persist()
        }
    }

    /**
     * Leaving the screen hands over the editor's last edit (its dispose flushes), and the 500 ms autosave that edit
     * starts dies with [viewModelScope] when the back stack entry goes first: save what is pending, once.
     */
    override fun onCleared() {
        // A blank text counts as pending too: the autosave that saw it wrote nothing (see [persist]), so a note emptied and
        // left without Back is deleted here, as it is on Back.
        if (autosavePending || _state.value.content.isBlank()) {
            lastSaveScope.launch { persist(leaving = true) }
        }
    }

    // NonCancellable: a write that was started (or is next in line) is finished even when the back stack entry takes
    // viewModelScope with it; a cancelled one would leave the store with a text that `baselineNote` does not know about.
    private suspend fun persist(leaving: Boolean = false) = withContext(NonCancellable) { persistLocked(leaving) }

    /** [leaving]: the screen is being left (Back, onCleared); only then does a blank text delete the note. */
    private suspend fun persistLocked(leaving: Boolean) = persistMutex.withLock {
        // Read inside the lock: the text of the moment the write starts, against what the write before it left behind.
        if (closed) return@withLock
        val current = _state.value
        val baseline = baselineNote ?: return@withLock
        // Skip the save entirely when nothing the user can edit has actually changed —
        // otherwise opening a note bumps `updatedAt` and shuffles it to the top of the
        // list without any real edit having happened.
        val contentUnchanged = current.content == baseline.content
        val pinUnchanged = current.isPinned == baseline.isPinned
        val baselineTags = baseline.tags.map { it.name }
        val tagsUnchanged = current.tags == baselineTags
        val coverUnchanged = current.cover == baseline.cover
        if (contentUnchanged && pinUnchanged && tagsUnchanged && coverUnchanged) return@withLock

        // Blank on the way (autosave, ON_STOP): the user may be about to type again (select all, Delete, new text). Writing
        // or deleting now would lose the note under them; the baseline stays, and the next non-blank save goes over it.
        if (current.content.isBlank() && !leaving) return@withLock

        // What the note is now, not what it was when the screen opened: shared or made private meanwhile, or gone.
        val stored = storedOrGone(baseline) ?: return@withLock

        // A note edited down to blank and left is removed everywhere (cloud + local), not kept as a draft.
        // A local-only hard delete would leave the remote document intact, and the next remote pull
        // would resurrect the note with its old title. Routing through the permanent-delete use case
        // deletes the cloud doc first (when signed in) so it can't come back. Clear the baseline so a
        // trailing autosave (e.g. the editor's dispose-time flush) can't re-persist the gone note.
        // A shared note is not deleted for its members by emptying it: the blank never left this device, the others
        // still hold the text, so the note stays as last saved.
        if (current.content.isBlank()) {
            if (!stored.isShared) {
                closed = true // our own delete: the store losing the note is not news to the screen
                permanentlyDeleteNoteUseCase(noteId)
            }
            baselineNote = null
            return@withLock
        }

        val updated = baseline.copy(
            content = current.content,
            tags = current.tags.map { Tag(it) },
            isPinned = current.isPinned,
            cover = current.cover,
        )
        val saved = updateNoteUseCase(updated)
        // What was written is the baseline of the next write (a delete that came meanwhile keeps its null).
        if (!closed) baselineNote = saved
    }
}
