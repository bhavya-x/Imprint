package com.photomemory.feature.gallery.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.photomemory.core.db.dao.PhotoDao
import com.photomemory.core.model.Photo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class HomeUiState(
    val recents: List<Photo> = emptyList(),
    val totalCount: Int = 0,
    val indexedCount: Int = 0,
) {
    val remainingToIndex: Int get() = (totalCount - indexedCount).coerceAtLeast(0)
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val photoDao: PhotoDao,
) : ViewModel() {

    val state: StateFlow<HomeUiState> = combine(
        photoDao.observeAll().map { entities -> entities.map { it.toDomain() } },
        photoDao.observeTotalCount(),
        photoDao.observeIndexedCount(),
    ) { all, total, indexed ->
        HomeUiState(
            recents = all,
            totalCount = total,
            indexedCount = indexed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), HomeUiState())
}
