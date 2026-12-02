package app.tessera.ui.notes

import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderTreeNode
import app.tessera.domain.model.Note
import app.tessera.domain.model.NoteId
import app.tessera.domain.model.Tag

internal fun classicNote(
    id: String,
    title: String,
    content: String,
    pinned: Boolean = false,
    tags: List<String> = emptyList(),
    updatedAt: Long = 1L,
): Note =
    Note(
        id = NoteId(id),
        title = title,
        content = content,
        tags = tags.map(::Tag),
        isPinned = pinned,
        createdAt = 1L,
        updatedAt = updatedAt,
        deletedAt = null,
        syncedAt = null,
        ownerId = null,
    )

internal fun classicFolders() =
    listOf(
        Folder(id = FolderId("work"), name = "Work", parentId = null, createdAt = 1L, color = "teal"),
        Folder(id = FolderId("personal"), name = "Personal", parentId = null, createdAt = 2L),
    )

internal fun classicFolderTree() =
    listOf(
        FolderTreeNode(
            folder = Folder(id = FolderId("work"), name = "Work", parentId = null, createdAt = 1L, color = "teal"),
            children = listOf(
                Folder(id = FolderId("projects"), name = "Projects", parentId = FolderId("work"), createdAt = 3L),
            ),
        ),
        FolderTreeNode(
            folder = Folder(id = FolderId("personal"), name = "Personal", parentId = null, createdAt = 2L),
            children = emptyList(),
        ),
    )

internal fun classicContentState(
    viewMode: NotesViewMode = NotesViewMode.List,
    selection: Set<NoteId> = emptySet(),
    selectionMode: Boolean = false,
    searchExpanded: Boolean = false,
    query: String = "",
    recentSearches: List<String> = emptyList(),
    isTrashView: Boolean = false,
    extraNotes: Int = 0,
) =
    NotesListState.Content(
        notes = List(extraNotes) { classicNote(id = "extra-$it", title = "Extra note $it", content = "Filler text $it") } + listOf(
            classicNote(
                id = "note-1",
                title = "Material You redesign",
                content = "Pinned cards, search overlay, and folder drawer now drive the list.",
                pinned = true,
                tags = listOf("android", "compose"),
            ),
            classicNote(
                id = "note-2",
                title = "Grocery list",
                content = "Milk, eggs, bread, and a fresh baseline.",
                tags = listOf("home"),
            ),
            classicNote(
                id = "note-3",
                title = "Reading list",
                content = "Effective Kotlin, Compose internals.",
                tags = listOf("books"),
            ),
        ),
        pinnedCount = 1,
        query = query,
        selection = selection,
        selectionMode = selectionMode,
        availableTags = listOf("android", "compose", "home", "books"),
        selectedTags = emptySet(),
        viewMode = viewMode,
        folders = classicFolders(),
        folderTree = classicFolderTree(),
        searchExpanded = searchExpanded,
        recentSearches = recentSearches,
        isTrashView = isTrashView,
    )

internal fun classicEmptyState() =
    NotesListState.Empty(
        query = "",
        availableTags = emptyList(),
        selectedTags = emptySet(),
        viewMode = NotesViewMode.List,
    )
