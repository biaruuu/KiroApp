package com.biaruuu.kiro.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.biaruuu.kiro.data.AniListRepository
import com.biaruuu.kiro.data.HomeContent
import com.biaruuu.kiro.data.HomeSection
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.ApiErrors
import com.biaruuu.kiro.data.Catalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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
    /** True once Home is showing rows from Kiro's database; nothing else then replaces them. */
    private var fromCatalog = false

    private suspend fun refreshLatest() {
        try {
            // Newest English-subbed releases first; AniList's airing list is the fallback.
            com.biaruuu.kiro.data.ReleaseTimes.ensure()
            val released = com.biaruuu.kiro.data.ReleaseTimes.latestIds().take(30)
            val subbed = withContext(Dispatchers.IO) { com.biaruuu.kiro.data.AniListExtra.byIds(released) }
            if (subbed.isNotEmpty()) {
                _latest.value = subbed.take(16)
                return
            }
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
        // Kiro's own database: rows paint at once from the phone's saved copy and then change live when the
        // sync job updates them. AniList (below) stays the fallback and the quick refresh.
        viewModelScope.launch {
            Catalog.homeContent().collect { content ->
                if (content != null) {
                    fromCatalog = true
                    // The featured slider keeps the same shows and pictures while the app is open.
                    val hero = (_state.value as? HomeUiState.Success)?.content?.hero
                    _state.value = HomeUiState.Success(
                        if (hero.isNullOrEmpty()) content else HomeContent(hero, content.sections, content.aired),
                    )
                }
            }
        }
        viewModelScope.launch {
            Catalog.moreSections().collect { rows ->
                if (rows.isNotEmpty()) _more.value = rows
            }
        }
        load()
        // Database rows update by themselves. Release lists (and the fallback rows) refresh every few minutes.
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(REFRESH_MS)
                if (_state.value !is HomeUiState.Success) continue
                try {
                    if (!fromCatalog) _state.value = HomeUiState.Success(AniListRepository.loadHome())
                    refreshLatest()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // keep showing what we have
                }
            }
        }
    }

    private companion object {
        const val REFRESH_MS = 5 * 60 * 1000L
        const val CATALOG_WAIT_MS = 4000L
    }

    fun load() {
        // Rows already shown from Kiro's database stay on screen while AniList answers.
        if (_state.value !is HomeUiState.Success) _state.value = HomeUiState.Loading
        viewModelScope.launch {
            val releases = launch { refreshLatest() }
            if (_state.value !is HomeUiState.Success) {
                kotlinx.coroutines.withTimeoutOrNull(CATALOG_WAIT_MS) { _state.first { it is HomeUiState.Success } }
            }
            // The database answered: no need to ask anywhere else.
            if (fromCatalog) return@launch
            try {
                val content = AniListRepository.loadHome()
                if (!fromCatalog) _state.value = HomeUiState.Success(content)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                releases.cancel()
                // Rows from my database are good enough: no error screen when AniList is busy.
                if (_state.value is HomeUiState.Success) return@launch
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
                    if (!fromCatalog) _more.value = groups.flatten()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Optional shelf groups fail independently.
                }
            }
        }
    }
}
