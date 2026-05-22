package com.photomemory.feature.gallery.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.photomemory.core.db.dao.ClusterDao
import com.photomemory.core.db.dao.FaceDao
import com.photomemory.core.db.dao.PhotoDao
import com.photomemory.core.model.Face
import com.photomemory.core.model.FaceCluster
import com.photomemory.core.model.Photo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PhotoDetailUiState(
    val photo: Photo? = null,
    val faces: List<Pair<Face, FaceCluster?>> = emptyList(),
    val loading: Boolean = true,
)

@HiltViewModel
class PhotoDetailViewModel @Inject constructor(
    private val photoDao: PhotoDao,
    private val faceDao: FaceDao,
    private val clusterDao: ClusterDao,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val photoId: Long = savedStateHandle.get<Long>("photoId") ?: 0L

    private val _state = MutableStateFlow(PhotoDetailUiState())
    val state: StateFlow<PhotoDetailUiState> = _state.asStateFlow()

    init {
        load()
    }

    private fun load() = viewModelScope.launch {
        val photo = photoDao.getById(photoId)?.toDomain()
        val faces = faceDao.getByPhotoId(photoId).map { it.toDomain() }
        val clusterIds = faces.mapNotNull { it.clusterId }.distinct()
        val clusterMap = clusterIds.associateWith { clusterDao.getById(it)?.toDomain() }
        _state.value = PhotoDetailUiState(
            photo = photo,
            faces = faces.map { it to it.clusterId?.let { id -> clusterMap[id] } },
            loading = false,
        )
    }

    fun toggleFavorite() = viewModelScope.launch {
        val cur = _state.value.photo ?: return@launch
        val newValue = !cur.isFavorite
        photoDao.setFavorite(cur.id, newValue)
        _state.value = _state.value.copy(photo = cur.copy(isFavorite = newValue))
    }
}
