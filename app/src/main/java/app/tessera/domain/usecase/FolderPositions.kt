package app.tessera.domain.usecase

import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId

fun planFolderPositions(siblings: List<Folder>, movedId: FolderId, index: Int): Map<FolderId, Double> {
    val others = siblings.filter { it.id != movedId }
    val placed = others.takeWhile { it.position != null }
    val last = placed.lastOrNull()?.position

    if (index > placed.size) {
        val unplaced = others.subList(placed.size, index.coerceAtMost(others.size))
        val ids = unplaced.map { it.id } + movedId
        if (last != null && last + 1.0 == last) {
            return (placed.map { it.id } + ids).mapIndexed { i, id -> id to i.toDouble() }.toMap()
        }
        val start = last?.plus(1.0) ?: 0.0
        return ids.mapIndexed { i, id -> id to start + i }.toMap()
    }

    val previous = placed.getOrNull(index - 1)?.position
    val next = placed.getOrNull(index)?.position
    val position = when {
        previous == null && next == null -> 0.0
        previous == null -> next!! - 1.0
        next == null -> previous + 1.0
        else -> (previous + next) / 2.0
    }
    val collides = position == previous || position == next
    if (!collides) return mapOf(movedId to position)

    val ordered = placed.map { it.id }.toMutableList().apply { add(index, movedId) }
    return ordered.mapIndexed { i, id -> id to i.toDouble() }.toMap()
}
