package app.tessera.ui.editor.cover

import app.cash.turbine.test
import app.tessera.domain.model.CoverPhoto
import app.tessera.domain.model.CoverPhotosResult
import app.tessera.domain.repository.CoverPhotoRepository
import app.tessera.test.fakes.FakeCoverPhotoRepository
import app.tessera.ui.editor.samplePhoto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CoverPickerViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val first = CoverPreset.entries.first()
    private val photos = CoverPhotosResult.Photos(listOf(samplePhoto("a"), samplePhoto("b")))

    private fun repo(): FakeCoverPhotoRepository = FakeCoverPhotoRepository(result = photos)

    @Test
    fun `the presets follow the order of the spec and ask in English`() {
        assertEquals(
            listOf("nature", "mountains", "ocean", "abstract", "texture", "minimal", "city", "space"),
            CoverPreset.entries.map { it.query },
        )
    }

    @Test
    fun `init asks nothing and shows the first preset`() = runTest(dispatcher.scheduler) {
        val repo = repo()
        val vm = CoverPickerViewModel(repo)
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(0, repo.searchCount)
        assertEquals(first, vm.state.value.selectedPreset)
        assertEquals("", vm.state.value.query)
        assertEquals(CoverPickerContent.Loading, vm.state.value.content)
    }

    @Test
    fun `reset searches the first preset and shows its photos`() = runTest(dispatcher.scheduler) {
        val repo = repo()
        val vm = CoverPickerViewModel(repo)

        vm.state.test {
            assertEquals(CoverPickerContent.Loading, awaitItem().content)
            vm.reset()
            runCurrent()
            assertEquals(CoverPickerContent.Photos(photos.photos), awaitItem().content)
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(listOf(first.query), repo.searches)
    }

    @Test
    fun `reset empties the field, picks the first preset and shows no earlier results on its first frame`() = runTest(dispatcher.scheduler) {
        val repo = repo()
        repo.resultsByQuery["ocean"] = CoverPhotosResult.Photos(listOf(samplePhoto("o")))
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        runCurrent()
        vm.onPresetClick(CoverPreset.Ocean)
        vm.onQueryChange("zebra")
        runCurrent()

        vm.reset()

        assertEquals("", vm.state.value.query)
        assertEquals(first, vm.state.value.selectedPreset)
        assertEquals(CoverPickerContent.Photos(photos.photos), vm.state.value.content)
    }

    @Test
    fun `reset keeps the cache, so a second open asks nothing`() = runTest(dispatcher.scheduler) {
        val repo = repo()
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        runCurrent()
        vm.reset()
        runCurrent()

        assertEquals(1, repo.searchCount)
        assertEquals(CoverPickerContent.Photos(photos.photos), vm.state.value.content)
    }

    @Test
    fun `two letters search after 500 ms of quiet and take the chip off`() = runTest(dispatcher.scheduler) {
        val repo = repo()
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        runCurrent()

        vm.onQueryChange("ab")
        advanceTimeBy(499)
        runCurrent()
        assertEquals(1, repo.searchCount)
        assertEquals(first, vm.state.value.selectedPreset)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(first.query, "ab"), repo.searches)
        assertNull(vm.state.value.selectedPreset)
        assertEquals("ab", vm.state.value.query)
    }

    @Test
    fun `typing again restarts the quiet time and only the last text is searched`() = runTest(dispatcher.scheduler) {
        val repo = repo()
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        runCurrent()

        vm.onQueryChange("ab")
        advanceTimeBy(300)
        vm.onQueryChange("abc")
        advanceTimeBy(300)
        runCurrent()
        assertEquals(1, repo.searchCount)
        advanceTimeBy(200)
        runCurrent()

        assertEquals(listOf(first.query, "abc"), repo.searches)
    }

    @Test
    fun `the text is trimmed before it is searched and counted`() = runTest(dispatcher.scheduler) {
        val repo = repo()
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        runCurrent()

        vm.onQueryChange("  a ")
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, repo.searchCount)

        vm.onQueryChange("  ab  ")
        advanceTimeBy(500)
        runCurrent()
        assertEquals(listOf(first.query, "ab"), repo.searches)
    }

    @Test
    fun `one letter does nothing and the earlier photos stay`() = runTest(dispatcher.scheduler) {
        val repo = repo()
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        runCurrent()

        vm.onQueryChange("a")
        advanceTimeBy(2_000)
        runCurrent()

        assertEquals(1, repo.searchCount)
        assertEquals("a", vm.state.value.query)
        assertEquals(first, vm.state.value.selectedPreset)
        assertEquals(CoverPickerContent.Photos(photos.photos), vm.state.value.content)
    }

    @Test
    fun `cutting the text down to one letter drops the search that was waiting`() = runTest(dispatcher.scheduler) {
        val repo = repo()
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        runCurrent()

        vm.onQueryChange("ab")
        advanceTimeBy(300)
        vm.onQueryChange("a")
        advanceTimeBy(2_000)
        runCurrent()

        assertEquals(1, repo.searchCount)
    }

    @Test
    fun `the search action of the keyboard searches at once from one letter`() = runTest(dispatcher.scheduler) {
        val repo = repo()
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        runCurrent()

        vm.onQueryChange("a")
        vm.onSearch()
        runCurrent()

        assertEquals(listOf(first.query, "a"), repo.searches)
        assertNull(vm.state.value.selectedPreset)
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(2, repo.searchCount)
    }

    @Test
    fun `the search action of the keyboard does nothing on an empty field`() = runTest(dispatcher.scheduler) {
        val repo = repo()
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        runCurrent()

        vm.onQueryChange("  ")
        vm.onSearch()
        runCurrent()

        assertEquals(1, repo.searchCount)
    }

    @Test
    fun `an empty field brings back the last chip that was chosen`() = runTest(dispatcher.scheduler) {
        val repo = repo()
        repo.resultsByQuery["mountains"] = CoverPhotosResult.Photos(listOf(samplePhoto("m")))
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        runCurrent()
        vm.onPresetClick(CoverPreset.Mountains)
        runCurrent()
        vm.onQueryChange("zebra")
        advanceTimeBy(500)
        runCurrent()
        assertNull(vm.state.value.selectedPreset)

        vm.onQueryChange("")
        runCurrent()

        assertEquals(CoverPreset.Mountains, vm.state.value.selectedPreset)
        assertEquals(CoverPickerContent.Photos(listOf(samplePhoto("m"))), vm.state.value.content)
        assertEquals("zebra", repo.searches.last())
    }

    @Test
    fun `a tap on a chip clears the field and searches the chip`() = runTest(dispatcher.scheduler) {
        val repo = repo()
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        runCurrent()
        vm.onQueryChange("zebra")
        advanceTimeBy(500)
        runCurrent()

        vm.onPresetClick(CoverPreset.Space)
        runCurrent()

        assertEquals("", vm.state.value.query)
        assertEquals(CoverPreset.Space, vm.state.value.selectedPreset)
        assertEquals("space", repo.searches.last())
    }

    @Test
    fun `a tap on a chip drops a search that was waiting`() = runTest(dispatcher.scheduler) {
        val repo = repo()
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        runCurrent()

        vm.onQueryChange("zebra")
        advanceTimeBy(300)
        vm.onPresetClick(CoverPreset.City)
        advanceTimeBy(2_000)
        runCurrent()

        assertEquals(listOf(first.query, "city"), repo.searches)
    }

    @Test
    fun `a new request cancels the old one and the last one wins`() = runTest(dispatcher.scheduler) {
        val slow = ControlledRepository()
        val vm = CoverPickerViewModel(slow)
        vm.reset()
        runCurrent()
        vm.onPresetClick(CoverPreset.Ocean)
        runCurrent()

        slow.answer("ocean", CoverPhotosResult.Photos(listOf(samplePhoto("ocean"))))
        runCurrent()
        slow.answer("nature", CoverPhotosResult.Photos(listOf(samplePhoto("nature"))))
        runCurrent()

        assertEquals(CoverPickerContent.Photos(listOf(samplePhoto("ocean"))), vm.state.value.content)
    }

    @Test
    fun `only successful answers are cached`() = runTest(dispatcher.scheduler) {
        val repo = FakeCoverPhotoRepository()
        repo.resultsByQuery["nature"] = photos
        repo.resultsByQuery["mountains"] = CoverPhotosResult.Photos(emptyList())
        repo.resultsByQuery["ocean"] = CoverPhotosResult.Failed
        repo.resultsByQuery["abstract"] = CoverPhotosResult.RateLimited
        repo.resultsByQuery["texture"] = CoverPhotosResult.NotConfigured
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        runCurrent()
        val presets = listOf(
            CoverPreset.Mountains to CoverPickerContent.Empty,
            CoverPreset.Ocean to CoverPickerContent.Failed,
            CoverPreset.Abstract to CoverPickerContent.RateLimited,
            CoverPreset.Texture to CoverPickerContent.NotConfigured,
        )
        for ((preset, content) in presets) {
            vm.onPresetClick(preset)
            runCurrent()
            assertEquals(content, vm.state.value.content)
        }
        val before = repo.searchCount

        for ((preset, _) in presets) {
            vm.onPresetClick(preset)
            runCurrent()
        }

        assertEquals(before + 3, repo.searchCount, "the empty answer is cached, the three failures are asked again")
        vm.onPresetClick(first)
        runCurrent()
        assertEquals(before + 3, repo.searchCount)
    }

    @Test
    fun `the same request while loading is not sent twice`() = runTest(dispatcher.scheduler) {
        val slow = FakeCoverPhotoRepository(result = photos)
        slow.gate = CompletableDeferred()
        val vm = CoverPickerViewModel(slow)
        vm.reset()
        runCurrent()
        vm.onPresetClick(first)
        vm.onPresetClick(first)
        runCurrent()
        vm.onQueryChange("zebra")
        vm.onSearch()
        vm.onSearch()
        runCurrent()

        assertEquals(listOf(first.query, "zebra"), slow.searches)
    }

    @Test
    fun `reset still searches when the state was loading from the start`() = runTest(dispatcher.scheduler) {
        val repo = repo()
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        runCurrent()

        assertEquals(1, repo.searchCount)
    }

    @Test
    fun `retry asks the last query again`() = runTest(dispatcher.scheduler) {
        val repo = FakeCoverPhotoRepository(result = CoverPhotosResult.Failed)
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        runCurrent()
        assertEquals(CoverPickerContent.Failed, vm.state.value.content)

        repo.result = photos
        vm.onRetry()
        runCurrent()

        assertEquals(listOf(first.query, first.query), repo.searches)
        assertEquals(CoverPickerContent.Photos(photos.photos), vm.state.value.content)
    }

    @Test
    fun `retry of a typed query asks that text`() = runTest(dispatcher.scheduler) {
        val repo = FakeCoverPhotoRepository(result = CoverPhotosResult.RateLimited)
        val vm = CoverPickerViewModel(repo)
        vm.reset()
        vm.onQueryChange("zebra")
        advanceTimeBy(500)
        runCurrent()

        vm.onRetry()
        runCurrent()

        assertEquals("zebra", repo.searches.last())
    }

    @Test
    fun `loading shows while the answer is on its way`() = runTest(dispatcher.scheduler) {
        val slow = ControlledRepository()
        val vm = CoverPickerViewModel(slow)
        vm.reset()
        runCurrent()
        assertEquals(CoverPickerContent.Loading, vm.state.value.content)

        slow.answer("nature", photos)
        runCurrent()

        assertEquals(CoverPickerContent.Photos(photos.photos), vm.state.value.content)
    }

    private class ControlledRepository : CoverPhotoRepository {
        private val pending = mutableMapOf<String, CompletableDeferred<CoverPhotosResult>>()

        override suspend fun search(query: String): CoverPhotosResult =
            pending.getOrPut(query) { CompletableDeferred() }.await()

        override suspend fun trackDownload(photo: CoverPhoto) = Unit

        fun answer(query: String, result: CoverPhotosResult) {
            pending.getOrPut(query) { CompletableDeferred() }.complete(result)
        }
    }
}
