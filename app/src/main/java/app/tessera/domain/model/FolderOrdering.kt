package app.tessera.domain.model

data class FolderPlacement(
    val folderId: FolderId,
    val parentId: FolderId?,
    val index: Int,
)

fun List<Folder>.inDisplayOrder(): List<Folder> =
    sortedWith(compareBy<Folder> { it.position == null }.thenBy { it.position ?: 0.0 })

fun List<FolderTreeNode>.displayStructure(): List<Pair<FolderId, FolderId?>> =
    flatMap { node ->
        listOf(node.folder.id to node.folder.parentId) + node.children.map { it.id to it.parentId }
    }

fun List<FolderTreeNode>.withPlacement(p: FolderPlacement): List<FolderTreeNode> {
    val movedRoot = firstOrNull { it.folder.id == p.folderId }
    if (movedRoot != null) {
        if (p.parentId != null) return this
        val rest = filter { it !== movedRoot }
        return rest.toMutableList().apply { add(p.index.coerceIn(0, rest.size), movedRoot) }
    }
    val source = firstOrNull { node -> node.children.any { it.id == p.folderId } } ?: return this
    val target = firstOrNull { it.folder.id == p.parentId } ?: return this
    val moved = source.children.first { it.id == p.folderId }
    return map { node ->
        when (node.folder.id) {
            target.folder.id -> {
                val rest = node.children.filter { it.id != p.folderId }
                node.copy(
                    children = rest.toMutableList().apply {
                        add(p.index.coerceIn(0, rest.size), moved.copy(parentId = target.folder.id))
                    },
                )
            }
            source.folder.id -> node.copy(children = node.children.filter { it.id != p.folderId })
            else -> node
        }
    }
}
