package app.tessera.ui.journal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tessera.core.preferences.JournalViewMode
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.UserPreferences
import app.tessera.core.util.Clock
import app.tessera.domain.model.JournalEditOutcome
import app.tessera.domain.model.JournalEntry
import app.tessera.domain.model.JournalEntryId
import app.tessera.domain.model.snapToJournalStep
import app.tessera.domain.repository.JournalRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TickMs = 60_000L
private const val SaveDelayMs = 250L

@HiltViewModel
class JournalViewModel @Inject constructor(
    private val journalRepository: JournalRepository,
    private val userPreferences: UserPreferences,
    private val clock: Clock,
) : ViewModel() {

    private fun currentMoment(): LocalDateTime =
        Instant.ofEpochMilli(clock.nowMs()).atZone(ZoneId.systemDefault()).toLocalDateTime()

    private fun currentDay(): LocalDate = currentMoment().toLocalDate()

    private val now = flow {
        while (true) {
            val moment = currentMoment()
            emit(moment.toLocalDate() to moment.hour * 60 + moment.minute)
            delay(TickMs - clock.nowMs() % TickMs)
        }
    }.distinctUntilChanged()

    private val editState = MutableStateFlow<JournalEdit?>(null)
    val edit: StateFlow<JournalEdit?> = editState.asStateFlow()

    private val eventChannel = Channel<JournalEvent>(Channel.BUFFERED)
    val events: Flow<JournalEvent> = eventChannel.receiveAsFlow()

    private val writes = Mutex()
    private var saveJob: Job? = null
    private var creating = false
    private var lastEntries: List<JournalEntry> = emptyList()
    private val continued = mutableMapOf<JournalEntryId, JournalEntryId>()

    init {
        viewModelScope.launch {
            journalRepository.observeEntries().collect { entries ->
                lastEntries = entries
                reconcileEdit(entries)
            }
        }
    }

    private suspend fun reconcileEdit(entries: List<JournalEntry>) {
        val current = editState.value ?: return
        val row = entries.firstOrNull { it.id == current.id }
        if (row != null) {
            val sameSpot = row.date == current.date && row.minuteOfDay == current.minuteOfDay
            editState.update {
                when {
                    it?.id != current.id -> it
                    !it.seen -> it.copy(seen = true, placedAt = row.placedAt)
                    sameSpot && it.placedAt != row.placedAt -> it.copy(placedAt = row.placedAt)
                    else -> it
                }
            }
            return
        }
        if (!current.seen) return
        writes.withLock {
            val live = editState.value?.takeIf { it.id == current.id } ?: return@withLock
            val newId = journalRepository.continueAfterRemoteDelete(live.id, live.date, live.minuteOfDay, live.placedAt ?: 0L, live.text)
            if (newId != null) continued[live.id] = newId
            editState.update {
                when {
                    it?.id != live.id -> it
                    newId == null -> null
                    else -> it.copy(id = newId, isNew = true, originalText = "", seen = false)
                }
            }
            if (newId == null && editState.value == null) {
                saveJob?.cancel()
                saveJob = null
            }
        }
    }

    val state: StateFlow<JournalState> = combine(
        journalRepository.observeEntries(),
        userPreferences.journalViewMode,
        now,
        editState.map { it?.pin() }.distinctUntilChanged(),
    ) { entries, viewMode, (day, minute), pin ->
        val byDate = groupJournalDays(entries)
        JournalState.Content(
            viewMode = viewMode,
            today = day,
            feed = buildJournalFeed(byDate, day),
            byDate = byDate,
            nowMinute = minute,
            timeline = if (pin == null) byDate else groupJournalTimeline(entries, pin),
        ) as JournalState
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), userPreferences.cachedJournalViewMode.let { cached ->
        JournalState.Loading(cached ?: JournalViewMode.Feed, currentDay(), cached != null)
    })

    val backdrop: StateFlow<JournalBackdrop> = combine(
        listOf<Flow<Any?>>(
            userPreferences.themeMode,
            userPreferences.amoled,
            userPreferences.grainEnabled,
            userPreferences.grainIntensity,
            userPreferences.grainSize,
            userPreferences.gradientEnabled,
            userPreferences.backgroundMotionEnabled,
        ),
    ) { values ->
        JournalBackdrop(
            themeMode = values[0] as ThemeMode,
            amoled = values[1] as Boolean,
            grainEnabled = values[2] as Boolean,
            grainIntensity = values[3] as Float,
            grainSize = values[4] as Int,
            gradientEnabled = values[5] as Boolean,
            motionEnabled = values[6] as Boolean,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        JournalBackdrop(
            themeMode = userPreferences.cachedThemeMode,
            amoled = userPreferences.cachedAmoled,
            grainEnabled = userPreferences.cachedGrainEnabled,
            grainIntensity = userPreferences.cachedGrainIntensity,
            grainSize = userPreferences.cachedGrainSize,
            gradientEnabled = userPreferences.cachedGradientEnabled,
            motionEnabled = userPreferences.cachedBackgroundMotionEnabled,
        ),
    )

    var dayMonthExpanded by mutableStateOf(false)
        private set

    fun onDayMonthExpandedChange(expanded: Boolean) {
        dayMonthExpanded = expanded
    }

    fun onToggleViewMode() {
        val content = state.value as? JournalState.Content ?: return
        val next = if (content.viewMode == JournalViewMode.Feed) JournalViewMode.Calendar else JournalViewMode.Feed
        viewModelScope.launch { userPreferences.setJournalViewMode(next) }
    }

    private fun enqueue(block: suspend () -> Unit) {
        viewModelScope.launch { writes.withLock { block() } }
    }

    private fun currentMinuteOfDay(): Int = currentMoment().let { it.hour * 60 + it.minute }

    fun onCreate(date: LocalDate) {
        if (editState.value != null || creating) return
        creating = true
        val minute = snapToJournalStep(currentMinuteOfDay())
        val startedAt = clock.nowMs()
        viewModelScope.launch {
            try {
                val id = writes.withLock { journalRepository.create(date, minute) }
                editState.value = JournalEdit(id, date, minute, "", true, startedAt, "")
            } finally {
                creating = false
            }
        }
    }

    fun onFreeTap(date: LocalDate, doubleTapWindowMs: Long) {
        val current = editState.value
        when {
            creating -> Unit
            current == null -> onCreate(date)
            clock.nowMs() - current.startedAtMs < doubleTapWindowMs -> Unit
            else -> onFinish()
        }
    }

    fun onStartEdit(date: LocalDate, line: JournalLine) {
        if (creating) return
        val current = editState.value
        if (current?.keyId == line.id) return
        val placedAt = lastEntries.firstOrNull { it.id == line.id }?.placedAt
        editState.value = JournalEdit(line.id, date, line.minuteOfDay, line.body, false, clock.nowMs(), line.body, placedAt = placedAt, seen = placedAt != null)
        if (current != null) finish(current)
    }

    fun onTextChange(text: String) {
        val current = editState.value ?: return
        if (current.text == text) return
        editState.value = current.copy(text = text)
        scheduleSave(current.keyId)
    }

    private fun scheduleSave(keyId: JournalEntryId) {
        if (saveJob?.isActive == true) return
        saveJob = viewModelScope.launch {
            delay(SaveDelayMs)
            do {
                val written = writes.withLock {
                    val latest = editState.value?.takeIf { it.keyId == keyId } ?: return@withLock null
                    journalRepository.updateText(latest.id, latest.text)
                    latest.id to latest.text
                }
            } while (written != null && editState.value?.takeIf { it.keyId == keyId }?.let { it.id to it.text } != written)
        }
    }

    fun onFinish() {
        val current = editState.value ?: return
        editState.value = null
        finish(current)
    }

    private fun finish(edit: JournalEdit) {
        saveJob?.cancel()
        saveJob = null
        enqueue {
            val target = continued[edit.id] ?: edit.id
            when (journalRepository.finishEdit(target, edit.text)) {
                JournalEditOutcome.Deleted -> eventChannel.trySend(JournalEvent.EntryDeleted(edit.id, edit.text.ifBlank { edit.originalText }))
                JournalEditOutcome.Discarded -> if (!edit.isNew && edit.text.isNotBlank() && edit.seen) {
                    val newId = journalRepository.continueAfterRemoteDelete(target, edit.date, edit.minuteOfDay, edit.placedAt ?: 0L, edit.text)
                    if (newId != null) journalRepository.finishEdit(newId, edit.text)
                }
                else -> Unit
            }
        }
    }

    fun onDelete() {
        val current = editState.value ?: return
        editState.value = null
        saveJob?.cancel()
        saveJob = null
        enqueue {
            if (journalRepository.delete(continued[current.id] ?: current.id) == JournalEditOutcome.Deleted) {
                eventChannel.trySend(JournalEvent.EntryDeleted(current.id, current.text.ifBlank { current.originalText }))
            }
        }
    }

    fun onTimeChosen(id: JournalEntryId, minuteOfDay: Int) {
        val snapped = snapToJournalStep(minuteOfDay)
        val current = editState.value
        val target = if (current != null && (current.keyId == id || current.id == id)) current.id else id
        editState.update { if (it != null && it.id == target) it.copy(minuteOfDay = snapped) else it }
        enqueue { journalRepository.move(continued[target] ?: target, snapped) }
    }

    fun onMove(id: JournalEntryId, minuteOfDay: Int) {
        enqueue { journalRepository.move(id, minuteOfDay) }
    }

    fun onUndoDelete(id: JournalEntryId, text: String) {
        enqueue { journalRepository.restore(id, text) }
    }
}
