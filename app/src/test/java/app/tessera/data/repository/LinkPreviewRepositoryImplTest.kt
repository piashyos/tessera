package app.tessera.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tessera.core.util.Clock
import app.tessera.data.local.NotesDatabase
import app.tessera.data.mapper.toEntity
import app.tessera.data.remote.LinkPreviewFetcher
import app.tessera.domain.model.LinkPreview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LinkPreviewRepositoryImplTest {
    private lateinit var db: NotesDatabase
    private var now = 1_000_000_000L
    private val clock = object : Clock { override fun nowMs() = now }
    private var result: () -> LinkPreview? = { null }
    private var fetches = 0
    private val fetcher = LinkPreviewFetcher { fetches++; result() }
    private lateinit var repo: LinkPreviewRepositoryImpl

    private val url = "https://example.com/a"
    private fun preview(title: String) = LinkPreview(url, title, "Site", "https://example.com/i.png")

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), NotesDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = LinkPreviewRepositoryImpl(db.linkPreviewDao(), fetcher, clock)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `miss fetches, caches and the second call is served from cache`() = runTest {
        result = { preview("One") }

        assertEquals(preview("One"), repo.get(url))
        result = { preview("Two") }
        assertEquals(preview("One"), repo.get(url))
        assertEquals(1, fetches)
    }

    @Test
    fun `entry older than 7 days is refetched`() = runTest {
        result = { preview("Old") }
        repo.get(url)
        now += TimeUnit.DAYS.toMillis(7)
        result = { preview("New") }

        assertEquals(preview("New"), repo.get(url))
        assertEquals(2, fetches)
    }

    @Test
    fun `entry just under 7 days is still fresh`() = runTest {
        result = { preview("Old") }
        repo.get(url)
        now += TimeUnit.DAYS.toMillis(7) - 1

        assertEquals(preview("Old"), repo.get(url))
        assertEquals(1, fetches)
    }

    @Test
    fun `failed refresh falls back to the stale entry and keeps it`() = runTest {
        result = { preview("Old") }
        repo.get(url)
        now += TimeUnit.DAYS.toMillis(8)
        result = { null }

        assertEquals(preview("Old"), repo.get(url))
        result = { preview("New") }
        assertEquals(preview("New"), repo.get(url))
    }

    @Test
    fun `failure on a miss gives null and is not cached`() = runTest {
        result = { null }
        assertNull(repo.get(url))
        result = { preview("Now") }

        assertEquals(preview("Now"), repo.get(url))
        assertEquals(2, fetches)
    }

    @Test
    fun `an empty page on a miss gives null and is not cached`() = runTest {
        result = { LinkPreview(url, null, null, null) }
        assertNull(repo.get(url))
        result = { preview("Now") }

        assertEquals(preview("Now"), repo.get(url))
        assertEquals(2, fetches)
    }

    @Test
    fun `an empty entry already in the cache is fetched again`() = runTest {
        db.linkPreviewDao().upsert(LinkPreview(url, null, null, null).toEntity(now))
        result = { preview("Now") }

        assertEquals(preview("Now"), repo.get(url))
        assertEquals(1, fetches)
    }

    @Test
    fun `an empty refresh falls back to the stale entry`() = runTest {
        result = { preview("Old") }
        repo.get(url)
        now += TimeUnit.DAYS.toMillis(8)
        result = { LinkPreview(url, null, null, null) }

        assertEquals(preview("Old"), repo.get(url))
    }

    @Test
    fun `cache entry from the future is treated as stale`() = runTest {
        result = { preview("Old") }
        repo.get(url)
        now -= TimeUnit.DAYS.toMillis(30)
        result = { preview("New") }

        assertEquals(preview("New"), repo.get(url))
    }

    @Test
    fun `a throwing fetcher gives null, cancellation still propagates`() = runTest {
        result = { error("boom") }
        assertNull(repo.get(url))

        result = { throw CancellationException("cancelled") }
        assertThrows(CancellationException::class.java) { kotlinx.coroutines.runBlocking { repo.get(url) } }
    }

    @Test
    fun `fetched preview is stored under the requested url`() = runTest {
        result = { LinkPreview("https://other.example/final", "T", null, null) }

        assertEquals(LinkPreview(url, "T", null, null), repo.get(url))
        assertEquals(LinkPreview(url, "T", null, null), repo.get(url))
        assertEquals(1, fetches)
    }
}
