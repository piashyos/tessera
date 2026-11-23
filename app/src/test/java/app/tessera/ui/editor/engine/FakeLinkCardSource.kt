package app.tessera.ui.editor.engine

/**
 * A [LinkCardSource] a test drives by hand: what is in memory ([memory]) and every load that was asked for, held until the test delivers an update
 * with [deliver]. An update can also be delivered to a load that was cancelled: the engine must throw it away, whatever the contract says.
 */
internal class FakeLinkCardSource : LinkCardSource {
    class Request(val url: String, val onUpdate: (LinkCardContent) -> Unit) { var cancelled = false }

    val memory = HashMap<String, LinkCardContent>()
    val requests = ArrayList<Request>()

    val pending: List<Request> get() = requests.filter { !it.cancelled }

    override fun peek(url: String): LinkCardContent? = memory[url]

    override fun load(url: String, onUpdate: (LinkCardContent) -> Unit): () -> Unit {
        val r = Request(url, onUpdate)
        requests += r
        return { r.cancelled = true }
    }

    /** Hands [content] to [r]; [final]: the source remembers it, as the real one does when a load is over. */
    fun deliver(r: Request, content: LinkCardContent, final: Boolean = false) {
        if (final) memory[r.url] = content
        r.onUpdate(content)
    }
}
