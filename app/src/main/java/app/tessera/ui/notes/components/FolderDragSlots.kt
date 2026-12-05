package app.tessera.ui.notes.components

import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderPlacement
import app.tessera.domain.model.FolderTreeNode
import app.tessera.domain.model.withPlacement
import kotlin.math.abs

fun folderDragSlots(tree: List<FolderTreeNode>, draggedId: FolderId): List<FolderPlacement> {
    if (tree.any { it.folder.id == draggedId }) {
        val roots = tree.size - 1
        return (0..roots).map { FolderPlacement(draggedId, null, it) }
    }
    if (tree.none { node -> node.children.any { it.id == draggedId } }) return emptyList()
    return tree.flatMap { node ->
        val siblings = node.children.count { it.id != draggedId }
        (0..siblings).map { FolderPlacement(draggedId, node.folder.id, it) }
    }
}

fun currentFolderPlacement(tree: List<FolderTreeNode>, folderId: FolderId): FolderPlacement? {
    val rootIndex = tree.indexOfFirst { it.folder.id == folderId }
    if (rootIndex >= 0) return FolderPlacement(folderId, null, rootIndex)
    val parent = tree.firstOrNull { node -> node.children.any { it.id == folderId } } ?: return null
    return FolderPlacement(folderId, parent.folder.id, parent.children.indexOfFirst { it.id == folderId })
}

fun nearestFolderSlot(
    tree: List<FolderTreeNode>,
    draggedId: FolderId,
    rowHeights: Map<FolderId, Float>,
    blockCenter: Float,
): FolderPlacement? {
    val blockIds = folderBlockIds(tree, draggedId)
    val blockHeight = blockIds.sumOf { (rowHeights[it] ?: 0f).toDouble() }.toFloat()
    return folderDragSlots(tree, draggedId).minByOrNull { slot ->
        abs(folderRowTop(tree.withPlacement(slot), draggedId, rowHeights) + blockHeight / 2f - blockCenter)
    }
}

fun folderRowIds(tree: List<FolderTreeNode>): List<FolderId> =
    tree.flatMap { node -> listOf(node.folder.id) + node.children.map { it.id } }

fun folderRowTop(tree: List<FolderTreeNode>, id: FolderId, pitches: Map<FolderId, Float>): Float =
    folderRowIds(tree).takeWhile { it != id }.sumOf { (pitches[it] ?: 0f).toDouble() }.toFloat()

fun adjacentFolderSlot(tree: List<FolderTreeNode>, draggedId: FolderId, up: Boolean): FolderPlacement? {
    val slots = folderDragSlots(tree, draggedId)
    val current = currentFolderPlacement(tree, draggedId) ?: return null
    val at = slots.indexOf(current)
    if (at < 0) return null
    return slots.getOrNull(if (up) at - 1 else at + 1)
}

fun folderBlockIds(tree: List<FolderTreeNode>, draggedId: FolderId): List<FolderId> {
    val root = tree.firstOrNull { it.folder.id == draggedId } ?: return listOf(draggedId)
    return listOf(root.folder.id) + root.children.map { it.id }
}
