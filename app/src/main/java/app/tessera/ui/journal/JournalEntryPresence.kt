package app.tessera.ui.journal

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.util.lerp
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.domain.model.JournalEntryId

internal const val JournalMoveFadeMillis = 100
internal const val JournalMoveExpandDelayMillis = 140L

@Stable
internal class JournalEntryPresence(initial: List<JournalLine>) {
    val levels = mutableStateMapOf<JournalEntryId, Float>()
    val moveMix = mutableFloatStateOf(0f)

    private val known = LinkedHashMap<JournalEntryId, JournalLine>()
    private val ghosts = LinkedHashMap<JournalEntryId, JournalLine>()
    private val lastBody = HashMap<JournalEntryId, String>()
    private val moveFrom = HashMap<JournalEntryId, Float>()
    private var cleanups by mutableIntStateOf(0)
    private var shownIds: List<JournalEntryId> = initial.map { it.id }

    private var fastLeave = false

    var leaving by mutableIntStateOf(0)
        private set

    var epoch = 0
        private set
    var moveEpoch = 0
        private set

    init {
        initial.forEach { known[it.id] = it }
    }

    fun level(id: JournalEntryId): Float = levels[id] ?: 1f

    fun isGhost(id: JournalEntryId): Boolean = id in ghosts

    fun moveDelta(id: JournalEntryId, currentY: Float): Float {
        val mix = moveMix.floatValue
        if (mix <= 0f) return 0f
        val from = moveFrom[id] ?: return 0f
        return (from - currentY) * mix
    }

    fun merge(
        entries: List<JournalLine>,
        editingId: JournalEntryId?,
        editingText: String?,
        geometry: TimelineGeometry?,
        steady: Boolean = false,
    ): List<JournalLine> {
        if (cleanups < 0) return entries
        if (editingId != null && editingText != null) lastBody[editingId] = editingText
        val live = entries.associateBy { it.id }
        var changed = false
        for (id in live.keys) {
            if (ghosts.remove(id) != null) changed = true
        }
        for ((id, line) in live) {
            if (id !in known) {
                levels[id] = 0f
                changed = true
            }
            known[id] = line
        }
        for (id in known.keys.toList()) {
            if (id !in live) {
                val line = known.remove(id)!!
                val body = lastBody[id] ?: line.body
                ghosts[id] = line.copy(text = body, body = body)
                changed = true
                if (steady) fastLeave = true
            }
        }
        leaving = ghosts.size
        val stale = levels.keys.filter { it !in live && it !in ghosts }
        stale.forEach { levels.remove(it) }
        val previousSet = shownIds.toSet()
        val before = shownIds.filter { it in live }
        val after = entries.map { it.id }.filter { it in previousSet }
        if (before != after && geometry != null && !steady) {
            moveFrom.clear()
            before.forEach { id ->
                val index = geometry.indexOf(id)
                if (index >= 0) moveFrom[id] = geometry.stackY[index]
            }
            moveMix.floatValue = 1f
            moveEpoch++
        }
        val result = entries.toMutableList()
        for ((id, line) in ghosts) {
            var insertAt = 0
            val previousIndex = shownIds.indexOf(id)
            for (j in previousIndex - 1 downTo 0) {
                val position = result.indexOfFirst { it.id == shownIds[j] }
                if (position >= 0) {
                    insertAt = position + 1
                    break
                }
            }
            result.add(insertAt, line)
        }
        shownIds = result.map { it.id }
        if (changed) epoch++
        return result
    }

    suspend fun animate() {
        val entering = levels.filter { (id, level) -> id !in ghosts && level < 1f }.keys.toList()
        val leaving = ghosts.keys.toList()
        if (entering.isEmpty() && leaving.isEmpty()) return
        val from = (entering + leaving).associateWith { level(it) }
        val spec = if (fastLeave && leaving.isNotEmpty()) tween<Float>(JournalMoveFadeMillis) else TesseraMotion.smoothSpring()
        fastLeave = false
        animate(0f, 1f, animationSpec = spec) { q, _ ->
            entering.forEach { levels[it] = lerp(from.getValue(it), 1f, q) }
            leaving.forEach { levels[it] = lerp(from.getValue(it), 0f, q) }
        }
        entering.forEach { levels.remove(it) }
        leaving.forEach { ghosts.remove(it) }
        this.leaving = ghosts.size
        cleanups++
    }

    suspend fun animateMove() {
        animate(moveMix.floatValue, 0f, animationSpec = TesseraMotion.smoothSpring()) { value, _ ->
            moveMix.floatValue = value
        }
        moveFrom.clear()
    }
}
