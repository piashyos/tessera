package app.tessera.ui.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tessera.domain.model.AppUpdateState
import app.tessera.domain.repository.AppUpdateRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppUpdateViewModel @Inject constructor(
    private val repository: AppUpdateRepository,
) : ViewModel() {
    val state: StateFlow<AppUpdateState> = repository.state

    private val mutableSheetOpen = MutableStateFlow(false)
    val sheetOpen: StateFlow<Boolean> = mutableSheetOpen.asStateFlow()

    init {
        viewModelScope.launch {
            repository.state.collect { if (it is AppUpdateState.None) closeSheet() }
        }
    }

    fun refresh() {
        viewModelScope.launch { repository.refresh() }
    }

    fun openSheet() {
        if (repository.state.value is AppUpdateState.None) return
        if (!mutableSheetOpen.compareAndSet(expect = false, update = true)) return
        repository.setSheetOpen(true)
    }

    fun closeSheet() {
        if (!mutableSheetOpen.compareAndSet(expect = true, update = false)) return
        repository.setSheetOpen(false)
    }

    fun startDownload() = repository.startDownload()

    fun cancelDownload() = repository.cancelDownload()

    override fun onCleared() {
        if (mutableSheetOpen.value) repository.setSheetOpen(false)
    }
}
