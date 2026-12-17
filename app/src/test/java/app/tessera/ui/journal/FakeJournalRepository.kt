package app.tessera.ui.journal

import app.tessera.domain.model.JournalEditOutcome
import app.tessera.domain.model.JournalEntry
import app.tessera.domain.model.JournalEntryId
import app.tessera.domain.model.inStepOrder
import app.tessera.domain.model.snapToJournalStep
import app.tessera.domain.repository.JournalRepository
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.map

class FakeJournalRepository(initial: List<JournalEntry> = emptyList()) : JournalRepository {
    val entries = MutableStateFlow(initial)
    val removed = mutableMapOf<JournalEntryId, JournalEntry>()
    val pushed = mutableMapOf<JournalEntryId, String?>()
    val writes = mutableListOf<String>()
    var tick = 1_000_000L
    var createGate: CompletableDeferred<Unit>? = null
    var updateGate: CompletableDeferred<Unit>? = null
    var continueGate: CompletableDeferred<Unit>? = null
    private val tombstones = mutableSetOf<JournalEntryId>()
    var withholdCreate = false
    private val withheld = mutableListOf<JournalEntry>()
    private var counter = 0

    private fun next(): Long = ++tick

    private fun replace(id: JournalEntryId, transform: (JournalEntry) -> JournalEntry) {
        entries.value = entries.value.map { if (it.id == id) transform(it) else it }
    }

    private fun entry(id: JournalEntryId): JournalEntry? = entries.value.firstOrNull { it.id == id }

    private fun push(entry: JournalEntry) {
        if (!entry.isNew) pushed[entry.id] = entry.text
    }

    val staleFeed = MutableSharedFlow<List<JournalEntry>>(extraBufferCapacity = 8)

    override fun observeEntries(): Flow<List<JournalEntry>> = merge(entries, staleFeed)

    override fun observeDay(date: LocalDate): Flow<List<JournalEntry>> =
        entries.map { all -> all.filter { it.date == date }.inStepOrder() }

    override suspend fun create(date: LocalDate, minuteOfDay: Int): JournalEntryId {
        createGate?.await()
        val id = JournalEntryId("new-${++counter}")
        val now = next()
        val created = JournalEntry(id, date, snapToJournalStep(minuteOfDay), "", now, true, now)
        if (withholdCreate) withheld += created else entries.value = entries.value + created
        writes += "create:${id.value}"
        return id
    }

    override suspend fun updateText(id: JournalEntryId, text: String) {
        updateGate?.await()
        if (id in tombstones) return
        writes += "text:${id.value}:$text"
        replace(id) { it.copy(text = text, updatedAt = next()) }
        entry(id)?.let(::push)
    }

    override suspend fun finishEdit(id: JournalEntryId, text: String): JournalEditOutcome {
        writes += "finish:${id.value}:$text"
        if (id in tombstones) return JournalEditOutcome.Discarded
        val current = entry(id) ?: return JournalEditOutcome.Discarded
        val blank = text.isBlank()
        return when {
            current.isNew && blank -> {
                entries.value = entries.value.filterNot { it.id == id }
                JournalEditOutcome.Discarded
            }
            current.isNew -> {
                replace(id) { it.copy(text = text, isNew = false, updatedAt = next()) }
                push(entry(id)!!)
                JournalEditOutcome.Kept
            }
            blank -> {
                removed[id] = current
                entries.value = entries.value.filterNot { it.id == id }
                pushed[id] = null
                JournalEditOutcome.Deleted
            }
            else -> {
                if (text != current.text) {
                    replace(id) { it.copy(text = text, updatedAt = next()) }
                    push(entry(id)!!)
                }
                JournalEditOutcome.Kept
            }
        }
    }

    override suspend fun move(id: JournalEntryId, minuteOfDay: Int) {
        val current = entry(id) ?: return
        val minute = snapToJournalStep(minuteOfDay)
        if (minute == current.minuteOfDay) return
        writes += "move:${id.value}:$minute"
        val now = next()
        replace(id) { it.copy(minuteOfDay = minute, placedAt = now, updatedAt = now) }
        push(entry(id)!!)
    }

    override suspend fun delete(id: JournalEntryId): JournalEditOutcome {
        val current = entry(id) ?: return JournalEditOutcome.Discarded
        if (id in tombstones) return JournalEditOutcome.Discarded
        writes += "delete:${id.value}"
        entries.value = entries.value.filterNot { it.id == id }
        if (current.isNew) return JournalEditOutcome.Discarded
        removed[id] = current
        pushed[id] = null
        return JournalEditOutcome.Deleted
    }

    override suspend fun continueAfterRemoteDelete(
        id: JournalEntryId,
        date: LocalDate,
        minuteOfDay: Int,
        placedAt: Long,
        text: String,
    ): JournalEntryId? {
        continueGate?.await()
        val gone = removed[id] ?: return null
        val newId = JournalEntryId("new-${++counter}")
        val now = next()
        entries.value = entries.value.filterNot { it.id == id } +
            gone.copy(id = newId, date = date, minuteOfDay = minuteOfDay, placedAt = placedAt, text = text, isNew = true, updatedAt = now)
        writes += "continue:${id.value}:${newId.value}:$text"
        return newId
    }

    fun tombstoneOnly(id: JournalEntryId) {
        val current = entry(id) ?: return
        removed[id] = current
        tombstones += id
    }

    fun remoteDelete(id: JournalEntryId) {
        val current = entry(id) ?: return
        removed[id] = current
        entries.value = entries.value.filterNot { it.id == id }
    }

    fun remoteMove(id: JournalEntryId, date: LocalDate, minuteOfDay: Int) {
        replace(id) { it.copy(date = date, minuteOfDay = minuteOfDay, placedAt = next(), updatedAt = next()) }
    }

    fun releaseWithheld() {
        entries.value = entries.value + withheld
        withheld.clear()
    }

    fun wipe() {
        entries.value = emptyList()
    }

    override suspend fun restore(id: JournalEntryId, text: String?) {
        val gone = removed.remove(id) ?: return
        writes += "restore:${id.value}:$text"
        val restored = gone.copy(text = text ?: gone.text, updatedAt = next())
        entries.value = entries.value + restored
        push(restored)
    }
}

fun journalEntry(
    date: LocalDate,
    minuteOfDay: Int,
    text: String = "entry",
    id: String = "$date-$minuteOfDay",
    placedAt: Long = minuteOfDay.toLong(),
    isNew: Boolean = false,
) = JournalEntry(
    id = JournalEntryId(id),
    date = date,
    minuteOfDay = minuteOfDay,
    text = text,
    placedAt = placedAt,
    isNew = isNew,
    updatedAt = placedAt,
)
