package app.tessera.ui.editor.engine

import android.graphics.drawable.Drawable

/** What a link card shows besides the address (link spec §4.5): a title, a site name and a picture, each may be missing. */
data class LinkCardContent(val title: String?, val siteName: String?, val thumbnail: Drawable?)

/**
 * Where the link cards of the engine get their metadata (the engine knows nothing of Room or the network; the host gives it `NoteLinkCardSource`).
 * [url] is the canonical address of the card.
 */
interface LinkCardSource {
    /** What is in the memory for [url] (the final content), else `null`. Synchronous. */
    fun peek(url: String): LinkCardContent?

    /**
     * Starts loading [url]. [onUpdate] runs on the main thread up to twice — first the metadata without the picture, then with it (if there is
     * one) — and never after the returned cancel function was called. No data at all: [onUpdate] is not called.
     */
    fun load(url: String, onUpdate: (LinkCardContent) -> Unit): () -> Unit
}
