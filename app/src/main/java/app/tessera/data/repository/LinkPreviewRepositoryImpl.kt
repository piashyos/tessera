package app.tessera.data.repository

import app.tessera.core.util.Clock
import app.tessera.data.local.dao.LinkPreviewDao
import app.tessera.data.mapper.toDomain
import app.tessera.data.mapper.toEntity
import app.tessera.data.remote.LinkPreviewFetcher
import app.tessera.domain.model.LinkPreview
import app.tessera.domain.repository.LinkPreviewRepository
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

class LinkPreviewRepositoryImpl @Inject constructor(
    private val dao: LinkPreviewDao,
    private val fetcher: LinkPreviewFetcher,
    private val clock: Clock,
) : LinkPreviewRepository {
    override suspend fun get(url: String): LinkPreview? {
        val cached = safe { dao.byUrl(url) }?.takeIf { it.toDomain().hasContent() }
        val now = clock.nowMs()
        // A fetchedAt in the future means the clock moved back: treat it as stale rather than fresh forever.
        if (cached != null && now - cached.fetchedAt in 0 until FRESH_MS) return cached.toDomain()
        val fresh = safe { fetcher.fetch(url) }?.copy(url = url)?.takeIf { it.hasContent() }
        if (fresh == null) return cached?.toDomain()
        safe { dao.upsert(fresh.toEntity(now)) }
        return fresh
    }

    private fun LinkPreview.hasContent() = title != null || siteName != null || imageUrl != null

    private suspend fun <T> safe(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

    private companion object {
        val FRESH_MS = TimeUnit.DAYS.toMillis(7)
    }
}
