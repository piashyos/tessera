package app.tessera.ui.editor

import app.tessera.domain.model.NoteCover
import app.tessera.domain.model.ShareContact
import app.tessera.domain.model.ShareMember
import app.tessera.domain.model.ShareRole
import app.tessera.domain.model.canDeleteForAll
import app.tessera.domain.model.canEditContent
import app.tessera.domain.model.canLeave
import app.tessera.domain.model.canManageAccess

data class NoteEditorState(
    val noteId: String = "",
    val content: String = "",
    val tags: List<String> = emptyList(),
    val isPinned: Boolean = false,
    val cover: NoteCover? = null,
    val availableTags: List<String> = emptyList(),
    /** Folder path (root → leaf) of the note, shown as a breadcrumb. Empty = no folder. */
    val folderBreadcrumb: List<String> = emptyList(),
    /** Note's last-modified epoch millis, shown in the editor meta row. 0 = unknown/new. */
    val updatedAt: Long = 0L,
    val isLoading: Boolean = true,
    // --- Sharing (Phase 4) ---
    /** The signed-in user's id, used to hide their own avatar and resolve [myRole]. */
    val currentUserId: String? = null,
    /** True when this note lives in `sharedNotes` (has at least its owner as a member). */
    val isShared: Boolean = false,
    /** True when the current user owns this private note and may therefore share it. */
    val isOwner: Boolean = false,
    /** The current user's role on this note, or null when private / unknown. */
    val myRole: ShareRole? = null,
    /** Live member list of the shared note (includes the owner); empty when private. */
    val members: List<ShareMember> = emptyList(),
    val inviteCandidates: List<ShareContact> = emptyList(),
    val membersSheetVisible: Boolean = false,
    val inviteState: InviteUiState = InviteUiState.Idle,
    /** One-shot: a share action that failed; null when there's nothing to surface. */
    val shareError: ShareError? = null,
    /**
     * The note left this device while open, not by this screen: the user was removed from it, or it was deleted for
     * everyone / on another device. Nothing is saved any more (a save would bring it back); the screen says so and closes.
     */
    val noteGone: Boolean = false,
    /** A leave is on its way to the server (offline it waits there): nothing typed meanwhile could be saved. */
    val leaving: Boolean = false,
    /** The user left the shared note: the screen closes. */
    val left: Boolean = false,
) {
    /** Viewers see the note but cannot type — the editor body is rendered read-only. */
    val isReadOnly: Boolean get() = noteGone || leaving || isShared && myRole == ShareRole.VIEWER

    /** May edit title/body/tags/pin. Private notes are always editable by their single user. */
    val canEditContent: Boolean get() = !noteGone && !leaving && (!isShared || (myRole?.canEditContent == true))

    /** Owner of a private note → can promote it to shared. */
    val canMakeShared: Boolean get() = !isShared && isOwner

    /** Owner/Manager of a shared note → can open the members sheet and manage access. */
    val canManageAccess: Boolean get() = isShared && (myRole?.canManageAccess == true)

    /** Non-owner member → can leave the shared note. */
    val canLeave: Boolean get() = isShared && (myRole?.canLeave == true)

    /** Owner/Manager → can delete the note for every member. */
    val canDeleteForAll: Boolean get() = isShared && (myRole?.canDeleteForAll == true)

    /** Only the owner can pull the note back out of sharing (make it private again). */
    val canUnshare: Boolean get() = isShared && myRole == ShareRole.OWNER
}

/** The share action that failed; the screen shows its own text for each (never the server's raw message). */
enum class ShareError { Share, ChangeRole, RemoveMember, Leave, Unshare }
