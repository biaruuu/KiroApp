package com.biaruuu.kiro.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.biaruuu.kiro.data.AniListRepository
import com.biaruuu.kiro.data.HomeContent
import com.biaruuu.kiro.data.HomeSection
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.ApiErrors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Success(val content: HomeContent) : HomeUiState
    data class Error(val message: String) : HomeUiState
}

class HomeViewModel : ViewModel() {

    private val _state = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    /** Each secondary group appears as soon as it loads, preserving the editorial order. */
    private val _more = MutableStateFlow<List<com.biaruuu.kiro.data.HomeSection>>(emptyList())
    val more: StateFlow<List<com.biaruuu.kiro.data.HomeSection>> = _more.asStateFlow()
    private val _latest = MutableStateFlow<List<Anime>>(emptyList())
    val latest = _latest.asStateFlow()
    private var autoRetries = 0

    private suspend fun refreshLatest() {
        try {
            val until = AniListRepository.episodeWindowEnd()
            val newest = linkedMapOf<Int, Anime>()
            var page = 1
            do {
                val batch = AniListRepository.newEpisodes(page++, until)
                batch.items.forEach { newest.putIfAbsent(it.anime.id, it.anime) }
            } while (batch.hasNext && newest.size < 16)
            _latest.value = newest.values.take(16)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Retain the previous schedule on a transient failure.
        }
    }

    init {
        load()
        // Keep the Top 10 live: quietly reload every few minutes while the app is open.
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(REFRESH_MS)
                if (_state.value is HomeUiState.Success) {
                    try {
                        _state.value = HomeUiState.Success(AniListRepository.loadHome())
                        refreshLatest()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // keep showing what we have
                    }
                }
            }
        }
    }

    private companion object {
        const val REFRESH_MS = 5 * 60 * 1000L
    }

    fun load() {
        _state.value = HomeUiState.Loading
        viewModelScope.launch {
            val releases = launch { refreshLatest() }
            try {
                _state.value = HomeUiState.Success(AniListRepository.loadHome())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                releases.cancel()
                _state.value = HomeUiState.Error(ApiErrors.userMessage(e))
                // AniList asked us to wait and nothing is saved: try again by itself, twice at most.
                if (e is com.biaruuu.kiro.data.AniListGate.RateLimitedException && autoRetries < 2) {
                    autoRetries++
                    kotlinx.coroutines.delay((e.retryAtMs - System.currentTimeMillis()).coerceIn(1_000L, 60_000L) + 500L)
                    load()
                }
                return@launch
            }
            val groups = List(2) { emptyList<HomeSection>() }.toMutableList()
            for (group in groups.indices) launch {
                try {
                    groups[group] = AniListRepository.loadHomeGroup(group)
                    _more.value = groups.flatten()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Optional shelf groups fail independently.
                }
            }
        }
    }
}
