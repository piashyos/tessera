package app.tessera.ui.journal

import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.domain.model.JournalEntryId

internal suspend fun JournalTimelineState.expandAround(id: JournalEntryId, rootY: Float? = null) {
    if (anchorAt(id, rootY)) expansion.animateTo(1f, TesseraMotion.smoothSpring())
}
