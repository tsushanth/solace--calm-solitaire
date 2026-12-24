package com.factory.solacecalmsolitaire.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.factory.solacecalmsolitaire.SolaceApplication
import com.factory.solacecalmsolitaire.data.repository.StatsRepository
import com.factory.solacecalmsolitaire.data.repository.StatsSummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Which games the stats sheet summarises. */
enum class StatsMode(val drawCount: Int?) { ALL(null), DRAW_ONE(1), DRAW_THREE(3) }

class StatsViewModel(application: Application) : AndroidViewModel(application) {

    private val statsRepository: StatsRepository =
        (application as SolaceApplication).statsRepository

    private val _mode = MutableStateFlow(StatsMode.ALL)
    val mode: StateFlow<StatsMode> = _mode.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val summary: StateFlow<StatsSummary> = _mode
        .flatMapLatest { statsRepository.observeSummary(it.drawCount) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StatsSummary())

    fun setMode(mode: StatsMode) {
        _mode.value = mode
    }

    fun clearHistory() {
        viewModelScope.launch { statsRepository.clearHistory() }
    }
}
