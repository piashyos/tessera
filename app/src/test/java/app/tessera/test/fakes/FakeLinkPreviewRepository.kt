package app.tessera.test.fakes

import app.tessera.domain.model.LinkPreview
import app.tessera.domain.repository.LinkPreviewRepository
import kotlinx.coroutines.CompletableDeferred

/**
 * Previews by url; an unknown url (or a `null` value) is "no data". Set [gate] to hold every
 * `get` until the test completes it — simulates a preview that arrives after the card is drawn.
 */
class FakeLinkPreviewRepository(initial: Map<String, LinkPreview?> = emptyMap()) : LinkPreviewRepository {
    val previews: MutableMap<String, LinkPreview?> = initial.toMutableMap()
    val requested = mutableListOf<String>()
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun get(url: String): LinkPreview? {
        requested += url
        gate?.await()
        return previews[url]
    }
}
