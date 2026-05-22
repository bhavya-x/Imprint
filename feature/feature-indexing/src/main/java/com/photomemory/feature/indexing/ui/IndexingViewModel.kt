package com.photomemory.feature.indexing.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.photomemory.core.db.dao.IndexingJobDao
import com.photomemory.core.db.dao.PhotoDao
import com.photomemory.core.model.IndexingPhase
import com.photomemory.feature.indexing.IndexingPreferences
import com.photomemory.feature.indexing.ThermalGuard
import com.photomemory.feature.indexing.workers.IndexingScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class IndexingUiState(
    val total: Int = 0,
    val indexed: Int = 0,
    val failed: Int = 0,
    val phaseBreakdown: Map<IndexingPhase, Int> = emptyMap(),
    val requireCharging: Boolean = false,
    val thermalDescription: String = "Normal",
) {
    val remaining: Int get() = (total - indexed - failed).coerceAtLeast(0)
    val progress: Float get() = if (total == 0) 0f else indexed.toFloat() / total.toFloat()
}

@HiltViewModel
class IndexingViewModel @Inject constructor(
    photoDao: PhotoDao,
    private val jobDao: IndexingJobDao,
    private val preferences: IndexingPreferences,
    private val scheduler: IndexingScheduler,
    private val thermalGuard: ThermalGuard,
) : ViewModel() {

    val state: StateFlow<IndexingUiState> = combine(
        photoDao.observeTotalCount(),
        photoDao.observeIndexedCount(),
        jobDao.observeFailedCount(),
        jobDao.observePhaseBreakdown(),
        preferences.requireCharging,
    ) { total, indexed, failed, phases, requireCharging ->
        val map = phases.associate {
            (runCatching { IndexingPhase.valueOf(it.phase) }.getOrDefault(IndexingPhase.PENDING)) to it.count
        }
        IndexingUiState(
            total = total,
            indexed = indexed,
            failed = failed,
            phaseBreakdown = map,
            requireCharging = requireCharging,
            thermalDescription = thermalGuard.describe(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), IndexingUiState())

    fun setRequireCharging(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setRequireCharging(enabled)
            // Reschedule with new constraints.
            scheduler.scheduleNextInitialBatch()
        }
    }

    fun startIndexing() = scheduler.ensureInitial()

    fun clearIndex() {
        viewModelScope.launch {
            scheduler.cancelAll()
            jobDao.deleteAll()
        }
    }
}
