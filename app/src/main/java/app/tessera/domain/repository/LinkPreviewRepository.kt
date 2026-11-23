package app.tessera.domain.repository

import app.tessera.domain.model.LinkPreview

interface LinkPreviewRepository {
    /**
     * Never throws. A cache entry younger than 7 days wins; otherwise the page is fetched and cached.
     * A failed fetch falls back to the stale entry, or `null`. Failures are not cached.
     */
    suspend fun get(url: String): LinkPreview?
}
