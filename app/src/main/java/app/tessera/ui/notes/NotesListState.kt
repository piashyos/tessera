package app.tessera.ui.notes

import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderTreeNode
import app.tessera.domain.model.Note
import app.tessera.domain.model.NoteId
import app.tessera.domain.model.UserId

data class ListSection(
    val folderId: FolderId? = null,
    val isTrash: Boolean = false,
    val isArchive: Boolean = false,
    val isShared: Boolean = false,
    val isPinned: Boolean = false,
) {
    val isRoot: Boolean get() = this == ListSection()
}

fun searchHasInput(
    query: String,
    searchFolderId: FolderId?,
    searchTags: Set<String>,
    datePeriod: DatePeriod,
): Boolean =
    query.isNotBlank() || searchFolderId != null || searchTags.isNotEmpty() || datePeriod != DatePeriod.All

sealed interface NotesListState {
    val folders: List<Folder>
    val folderTree: List<FolderTreeNode>
    val reorderTick: Int
    val selectedFolderId: FolderId?
    val searchExpanded: Boolean
    val isArchiveView: Boolean
    val isTrashView: Boolean
    val isSharedView: Boolean
    val isPinnedView: Boolean
    val hasSharedNotes: Boolean
    val recentSearches: List<String>
    val datePeriod: DatePeriod
    val searchFolderId: FolderId?
    val searchTags: Set<String>
    val listSectionOverride: ListSection?

    val listSection: ListSection
        get() = listSectionOverride
            ?: ListSection(selectedFolderId, isTrashView, isArchiveView, isSharedView, isPinnedView)

    data object Loading : NotesListState {
        override val folders: List<Folder> = emptyList()
        override val folderTree: List<FolderTreeNode> = emptyList()
        override val reorderTick: Int = 0
        override val selectedFolderId: FolderId? = null
        override val searchExpanded: Boolean = false
        override val isArchiveView: Boolean = false
        override val isTrashView: Boolean = false
        override val isSharedView: Boolean = false
        override val isPinnedView: Boolean = false
        override val hasSharedNotes: Boolean = false
        override val recentSearches: List<String> = emptyList()
        override val datePeriod: DatePeriod = DatePeriod.All
        override val searchFolderId: FolderId? = null
        override val searchTags: Set<String> = emptySet()
        override val listSectionOverride: ListSection? = null
    }

    data class Empty(
        val query: String,
        val availableTags: List<String>,
        val selectedTags: Set<String>,
        val viewMode: NotesViewMode,
        override val folders: List<Folder> = emptyList(),
        override val folderTree: List<FolderTreeNode> = emptyList(),
        override val reorderTick: Int = 0,
        override val selectedFolderId: FolderId? = null,
        override val searchExpanded: Boolean = false,
        override val isArchiveView: Boolean = false,
        override val isTrashView: Boolean = false,
        override val isSharedView: Boolean = false,
        override val isPinnedView: Boolean = false,
        override val hasSharedNotes: Boolean = false,
        override val recentSearches: List<String> = emptyList(),
        override val datePeriod: DatePeriod = DatePeriod.All,
        override val searchFolderId: FolderId? = null,
        override val searchTags: Set<String> = emptySet(),
        override val listSectionOverride: ListSection? = null,
    ) : NotesListState

    data class Content(
        val notes: List<Note>,
        val pinnedCount: Int,
        val query: String,
        val selection: Set<NoteId>,
        val selectionMode: Boolean,
        val availableTags: List<String>,
        val selectedTags: Set<String>,
        val viewMode: NotesViewMode,
        val currentUserId: UserId? = null,
        /** Folder colour key per note for the cards; empty where cards are not tinted (inside one folder). */
        val noteTints: Map<NoteId, String> = emptyMap(),
        override val folders: List<Folder> = emptyList(),
        override val folderTree: List<FolderTreeNode> = emptyList(),
        override val reorderTick: Int = 0,
        override val selectedFolderId: FolderId? = null,
        override val searchExpanded: Boolean = false,
        override val isArchiveView: Boolean = false,
        override val isTrashView: Boolean = false,
        override val isSharedView: Boolean = false,
        override val isPinnedView: Boolean = false,
        override val hasSharedNotes: Boolean = false,
        override val recentSearches: List<String> = emptyList(),
        override val datePeriod: DatePeriod = DatePeriod.All,
        override val searchFolderId: FolderId? = null,
        override val searchTags: Set<String> = emptySet(),
        override val listSectionOverride: ListSection? = null,
    ) : NotesListState
}
