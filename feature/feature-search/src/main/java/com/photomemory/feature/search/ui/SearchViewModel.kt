package com.photomemory.feature.search.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.photomemory.core.model.ParsedQuery
import com.photomemory.core.model.SearchResult
import com.photomemory.feature.search.QueryParser
import com.photomemory.feature.search.SearchEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val parsed: ParsedQuery? = null,
    val results: List<SearchResult> = emptyList(),
    val searching: Boolean = false,
)

@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchEngine: SearchEngine,
    private val queryParser: QueryParser,
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var parseJob: Job? = null

    init {
        // Live query parsing for the chip preview — light, can run synchronously.
        queryFlow
            .debounce(150L)
            .distinctUntilChanged()
            .onEach { q ->
                parseJob?.cancel()
                parseJob = viewModelScope.launch {
                    val parsed = if (q.isBlank()) null else queryParser.parse(q)
                    _state.value = _state.value.copy(parsed = parsed)
                }
            }
            .launchIn(viewModelScope)

        // Debounced search execution.
        queryFlow
            .debounce(300L)
            .distinctUntilChanged()
            .flatMapLatest { q ->
                if (q.isBlank()) {
                    kotlinx.coroutines.flow.flowOf(emptyList())
                } else {
                    _state.value = _state.value.copy(searching = true)
                    searchEngine.search(q)
                }
            }
            .onEach { results ->
                _state.value = _state.value.copy(results = results, searching = false)
            }
            .launchIn(viewModelScope)
    }

    fun updateQuery(value: String) {
        queryFlow.value = value
        _state.value = _state.value.copy(query = value)
    }

    fun clear() {
        queryFlow.value = ""
        _state.value = SearchUiState()
    }
}
