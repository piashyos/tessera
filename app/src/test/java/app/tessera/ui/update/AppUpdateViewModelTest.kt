package app.tessera.ui.update

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.tessera.domain.model.AppUpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdateViewModelTest {
    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun openingTwiceTellsTheRepositoryOnce() {
        val repository = FakeAppUpdateRepository(available())
        val viewModel = AppUpdateViewModel(repository)

        viewModel.openSheet()
        viewModel.openSheet()

        assertTrue(viewModel.sheetOpen.value)
        assertEquals(listOf(true), repository.sheetCalls)
    }

    @Test
    fun closingTellsTheRepositoryAndOnlyOnce() {
        val repository = FakeAppUpdateRepository(available())
        val viewModel = AppUpdateViewModel(repository)
        viewModel.openSheet()

        viewModel.closeSheet()
        viewModel.closeSheet()

        assertFalse(viewModel.sheetOpen.value)
        assertEquals(listOf(true, false), repository.sheetCalls)
    }

    @Test
    fun theSheetClosesWhenTheUpdateGoesAway() {
        val repository = FakeAppUpdateRepository(available())
        val viewModel = AppUpdateViewModel(repository)
        viewModel.openSheet()

        repository.set(AppUpdateState.None)

        assertFalse(viewModel.sheetOpen.value)
        assertEquals(listOf(true, false), repository.sheetCalls)
    }

    @Test
    fun refreshGoesToTheRepository() {
        val repository = FakeAppUpdateRepository()
        val viewModel = AppUpdateViewModel(repository)

        viewModel.refresh()
        viewModel.refresh()

        assertEquals(2, repository.refreshCount)
    }

    @Test
    fun downloadAndCancelGoToTheRepository() {
        val repository = FakeAppUpdateRepository(available())
        val viewModel = AppUpdateViewModel(repository)

        viewModel.startDownload()
        viewModel.cancelDownload()

        assertEquals(1, repository.downloadCount)
        assertEquals(1, repository.cancelCount)
    }

    @Test
    fun stateIsTheRepositoryState() {
        val repository = FakeAppUpdateRepository()
        val viewModel = AppUpdateViewModel(repository)

        repository.set(available())

        assertTrue(viewModel.state.value is AppUpdateState.Available)
    }

    @Test
    fun openingWithoutAnUpdateDoesNothing() {
        val repository = FakeAppUpdateRepository(AppUpdateState.None)
        val viewModel = AppUpdateViewModel(repository)

        viewModel.openSheet()

        assertFalse(viewModel.sheetOpen.value)
        assertTrue(repository.sheetCalls.isEmpty())
    }

    @Test
    fun clearingTheViewModelClosesTheSheetForTheRepository() {
        val repository = FakeAppUpdateRepository(available())
        val store = ViewModelStore()
        val viewModel =
            ViewModelProvider(store, viewModelFactory { initializer { AppUpdateViewModel(repository) } })[AppUpdateViewModel::class.java]
        viewModel.openSheet()

        store.clear()

        assertEquals(listOf(true, false), repository.sheetCalls)
    }
}
