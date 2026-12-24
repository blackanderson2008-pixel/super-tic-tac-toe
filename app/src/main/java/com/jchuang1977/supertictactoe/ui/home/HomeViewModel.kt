package com.jchuang1977.supertictactoe.ui.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jchuang1977.supertictactoe.AppContainer
import com.jchuang1977.supertictactoe.data.MatchRepository
import com.jchuang1977.supertictactoe.data.PreferencesRepository
import com.jchuang1977.supertictactoe.data.model.AppPreferences
import com.jchuang1977.supertictactoe.data.model.LoadState
import com.jchuang1977.supertictactoe.data.model.MatchStats
import com.jchuang1977.supertictactoe.data.model.SavedMatch
import com.jchuang1977.supertictactoe.data.model.SavedOnlineSession
import com.jchuang1977.supertictactoe.domain.model.AiDifficulty
import com.jchuang1977.supertictactoe.domain.model.GameConfig
import com.jchuang1977.supertictactoe.domain.model.GameMode
import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class HomeContentData(
    val selectedConfig: GameConfig = GameConfig(),
    val savedMatch: SavedMatch? = null,
    val savedOnlineSession: SavedOnlineSession? = null,
    val stats: MatchStats = MatchStats(),
    val preferences: AppPreferences = AppPreferences(),
)

@Immutable
sealed interface HomeUiState {
    data object Loading : HomeUiState
    data object Error : HomeUiState
    data class Content(val data: HomeContentData) : HomeUiState
}

class HomeViewModel(
    private val matchRepository: MatchRepository,
    private val preferencesRepository: PreferencesRepository,
) : ViewModel() {

    private val selectedConfig = MutableStateFlow(GameConfig())
    private val retryTrigger = MutableStateFlow(0)

    val uiState: StateFlow<HomeUiState> = combine(
        matchRepository.snapshot,
        preferencesRepository.preferences,
        selectedConfig,
        retryTrigger,
    ) { snapshotState, prefs, config, _ ->
        when (snapshotState) {
            LoadState.Loading -> HomeUiState.Loading
            is LoadState.Error -> HomeUiState.Error
            is LoadState.Success -> HomeUiState.Content(
                HomeContentData(
                    selectedConfig = config,
                    savedMatch = snapshotState.data.savedMatch,
                    savedOnlineSession = snapshotState.data.savedOnlineSession,
                    stats = snapshotState.data.stats,
                    preferences = prefs,
                ),
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState.Loading,
    )

    fun selectMode(mode: GameMode) {
        selectedConfig.update { it.copy(mode = mode) }
    }

    fun selectDifficulty(difficulty: AiDifficulty) {
        selectedConfig.update { it.copy(aiDifficulty = difficulty) }
    }

    fun selectHumanPlayer(player: Player) {
        selectedConfig.update { it.copy(humanPlayer = player) }
    }

    fun retryLoad() {
        retryTrigger.update { it + 1 }
    }

    fun resetSavedData() {
        viewModelScope.launch {
            try {
                matchRepository.resetAllData()
                retryTrigger.update { it + 1 }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep Error UI visible if storage remains unavailable
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            try {
                preferencesRepository.setThemeMode(mode)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal preference write failure
            }
        }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                preferencesRepository.setHapticsEnabled(enabled)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal preference write failure
            }
        }
    }

    fun clearStats() {
        viewModelScope.launch {
            try {
                matchRepository.clearStats()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal clear failure
            }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HomeViewModel(
                        matchRepository = container.matchRepository,
                        preferencesRepository = container.preferencesRepository,
                    ) as T
                }
            }
    }
}
