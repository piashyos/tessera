package app.tessera.ui.editor.cover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tessera.domain.model.CoverPhoto
import app.tessera.domain.model.CoverPhotosResult
import app.tessera.domain.repository.CoverPhotoRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val SearchDebounceMs = 500L
private const val MinTypedQueryLength = 2

sealed interface CoverPickerContent {
    data object Loading : CoverPickerContent

    data class Photos(val photos: List<CoverPhoto>) : CoverPickerContent

    data object Empty : CoverPickerContent

    data object NotConfigured : CoverPickerContent

    data object RateLimited : CoverPickerContent

    data object Failed : CoverPickerContent
}

data class CoverPickerState(
    val query: String = "",
    val selectedPreset: CoverPreset? = CoverPreset.entries.first(),
    val content: CoverPickerContent = CoverPickerContent.Loading,
)

@HiltViewModel
class CoverPickerViewModel @Inject constructor(
    private val repository: CoverPhotoRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(CoverPickerState())
    val state: StateFlow<CoverPickerState> = _state.asStateFlow()

    private val firstPreset = CoverPreset.entries.first()
    private val cache = mutableMapOf<String, CoverPickerContent>()
    private val requests = Channel<String>(Channel.UNLIMITED)
    private var lastPreset = firstPreset
    private var lastQuery = firstPreset.query
    private var debounceJob: Job? = null

    init {
        viewModelScope.launch { requests.receiveAsFlow().collectLatest(::load) }
    }

    fun reset() {
        debounceJob?.cancel()
        lastPreset = firstPreset
        _state.value = CoverPickerState()
        request(firstPreset.query, skipIfLoading = false)
    }

    fun onQueryChange(text: String) {
        debounceJob?.cancel()
        _state.update { it.copy(query = text) }
        val trimmed = text.trim()
        when {
            trimmed.isEmpty() -> selectPreset(lastPreset)
            trimmed.length < MinTypedQueryLength -> Unit
            else -> debounceJob = viewModelScope.launch {
                delay(SearchDebounceMs)
                searchTyped(trimmed)
            }
        }
    }

    fun onSearch() {
        val trimmed = _state.value.query.trim()
        if (trimmed.isEmpty()) return
        debounceJob?.cancel()
        searchTyped(trimmed)
    }

    fun onPresetClick(preset: CoverPreset) {
        debounceJob?.cancel()
        _state.update { it.copy(query = "") }
        selectPreset(preset)
    }

    fun onRetry() {
        request(lastQuery)
    }

    private fun selectPreset(preset: CoverPreset) {
        lastPreset = preset
        _state.update { it.copy(selectedPreset = preset) }
        request(preset.query)
    }

    private fun searchTyped(query: String) {
        _state.update { it.copy(selectedPreset = null) }
        request(query)
    }

    private fun request(query: String, skipIfLoading: Boolean = true) {
        if (skipIfLoading && query == lastQuery && _state.value.content == CoverPickerContent.Loading) return
        lastQuery = query
        _state.update { it.copy(content = cache[query] ?: CoverPickerContent.Loading) }
        requests.trySend(query)
    }

    private suspend fun load(query: String) {
        if (query in cache) return
        val content = when (val result = repository.search(query)) {
            is CoverPhotosResult.Photos ->
                if (result.photos.isEmpty()) CoverPickerContent.Empty else CoverPickerContent.Photos(result.photos)
            CoverPhotosResult.NotConfigured -> CoverPickerContent.NotConfigured
            CoverPhotosResult.RateLimited -> CoverPickerContent.RateLimited
            CoverPhotosResult.Failed -> CoverPickerContent.Failed
        }
        if (content is CoverPickerContent.Photos || content == CoverPickerContent.Empty) cache[query] = content
        _state.update { it.copy(content = content) }
    }
}
