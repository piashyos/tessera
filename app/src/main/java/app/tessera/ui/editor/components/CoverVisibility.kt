package app.tessera.ui.editor.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.tessera.domain.model.NoteCover

internal class CoverVisibility(initial: NoteCover? = null) {
    var base: NoteCover? by mutableStateOf(initial)
        private set
    var incoming: NoteCover? by mutableStateOf(null)
        private set
    private var revealed by mutableStateOf(false)
    private var removed by mutableStateOf(false)

    val visible: NoteCover? get() = if (revealed) incoming else base

    fun onCover(cover: NoteCover) {
        val current = base
        if (removed || current == null) {
            base = cover
            incoming = null
            revealed = false
            removed = false
            return
        }
        if (revealed) {
            base = incoming
            revealed = false
        }
        val settled = base ?: current
        if (cover.photoId == settled.photoId) {
            base = cover
            incoming = null
        } else {
            incoming = cover
        }
    }

    fun onRemoved() {
        removed = true
    }

    fun onReveal(photoId: String) {
        if (incoming?.photoId == photoId) revealed = true
    }

    fun onSettled(photoId: String) {
        val next = incoming ?: return
        if (next.photoId != photoId || !revealed) return
        base = next
        incoming = null
        revealed = false
    }

    fun onFailed(photoId: String) {
        val next = incoming ?: return
        if (next.photoId != photoId) return
        base = next
        incoming = null
        revealed = false
    }
}
