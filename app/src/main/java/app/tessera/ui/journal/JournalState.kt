package app.tessera.ui.journal

import app.tessera.core.preferences.JournalViewMode
import java.time.LocalDate

sealed interface JournalState {
    val viewMode: JournalViewMode
    val today: LocalDate
    val viewModeKnown: Boolean

    data class Loading(
        override val viewMode: JournalViewMode,
        override val today: LocalDate,
        override val viewModeKnown: Boolean = true,
    ) : JournalState

    data class Content(
        override val viewMode: JournalViewMode,
        override val today: LocalDate,
        val feed: List<JournalFeedDay>,
        val byDate: Map<LocalDate, List<JournalLine>>,
        val nowMinute: Int = 0,
        val timeline: Map<LocalDate, List<JournalLine>> = byDate,
    ) : JournalState {
        override val viewModeKnown: Boolean get() = true
    }
}
