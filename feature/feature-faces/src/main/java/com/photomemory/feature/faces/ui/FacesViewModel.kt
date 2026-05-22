package com.photomemory.feature.faces.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.photomemory.core.db.dao.ClusterDao
import com.photomemory.core.db.dao.FaceDao
import com.photomemory.core.db.dao.PhotoDao
import com.photomemory.core.model.Face
import com.photomemory.core.model.FaceCluster
import com.photomemory.core.model.Photo
import com.photomemory.ml.face.FaceClusteringEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ClusterCard(
    val cluster: FaceCluster,
    val representativeFace: Face?,
)

data class FacesUiState(
    val clusters: List<ClusterCard> = emptyList(),
    val loading: Boolean = true,
)

data class ClusterDetailUiState(
    val cluster: FaceCluster? = null,
    val photos: List<Photo> = emptyList(),
)

@HiltViewModel
class FacesViewModel @Inject constructor(
    private val clusterDao: ClusterDao,
    private val faceDao: FaceDao,
    private val photoDao: PhotoDao,
    private val clusteringEngine: FaceClusteringEngine,
) : ViewModel() {

    private val _state = MutableStateFlow(FacesUiState())
    val state: StateFlow<FacesUiState> = _state.asStateFlow()

    private val _detail = MutableStateFlow(ClusterDetailUiState())
    val detail: StateFlow<ClusterDetailUiState> = _detail.asStateFlow()

    init {
        viewModelScope.launch {
            clusterDao.observeNonEmpty().collectLatest { entities ->
                val cards = entities.map { cluster ->
                    val face = cluster.representativeFaceId?.let { faceDao.getById(it) }
                    ClusterCard(cluster.toDomain(), face?.toDomain())
                }
                _state.value = FacesUiState(clusters = cards, loading = false)
            }
        }
    }

    fun loadCluster(clusterId: Long) = viewModelScope.launch {
        val cluster = clusterDao.getById(clusterId)?.toDomain() ?: return@launch
        val faces = faceDao.getByClusterId(clusterId)
        val photoIds = faces.map { it.photoId }.distinct()
        val photos = photoDao.getByIds(photoIds).map { it.toDomain() }
        _detail.value = ClusterDetailUiState(cluster = cluster, photos = photos)
    }

    fun renameCluster(clusterId: Long, newLabel: String) = viewModelScope.launch {
        clusterDao.setLabel(clusterId, newLabel.trim().takeIf { it.isNotEmpty() })
        clusteringEngine.invalidate()
        loadCluster(clusterId)
    }

    fun mergeClusters(sourceId: Long, targetId: Long) = viewModelScope.launch {
        faceDao.reassignCluster(sourceId, targetId)
        clusterDao.deleteById(sourceId)
        val newCount = faceDao.getByClusterId(targetId).size
        clusterDao.updateFaceCount(targetId, newCount)
        clusteringEngine.invalidate()
        loadCluster(targetId)
    }
}
