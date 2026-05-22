package com.photomemory.feature.gallery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.photomemory.core.model.Photo
import com.photomemory.feature.search.ui.SearchBarWithChips
import com.photomemory.feature.search.ui.SearchViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onPhotoClick: (Long) -> Unit,
    homeViewModel: HomeViewModel = hiltViewModel(),
    searchViewModel: SearchViewModel = hiltViewModel(),
) {
    val home by homeViewModel.state.collectAsStateWithLifecycle()
    val search by searchViewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("PhotoMemory") })
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 12.dp),
        ) {
            SearchBarWithChips(
                query = search.query,
                parsed = search.parsed,
                onQueryChange = searchViewModel::updateQuery,
                onClear = searchViewModel::clear,
                modifier = Modifier.padding(vertical = 8.dp),
            )

            val photos: List<Photo> = when {
                search.query.isNotBlank() -> search.results.mapNotNull { it.photo }
                else -> home.recents
            }

            if (search.searching && search.results.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (photos.isEmpty()) {
                EmptyState(remaining = home.remainingToIndex, indexed = home.indexedCount)
            } else {
                Photos(photos = photos, onPhotoClick = onPhotoClick)
            }
        }
    }
}

@Composable
private fun Photos(photos: List<Photo>, onPhotoClick: (Long) -> Unit) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(140.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalItemSpacing = 6.dp,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(photos, key = { it.id }) { photo ->
            PhotoThumbnail(photo = photo, onClick = { onPhotoClick(photo.id) })
        }
    }
}

@Composable
private fun EmptyState(remaining: Int, indexed: Int) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (indexed == 0 && remaining > 0) {
                Text(
                    "Still indexing your gallery",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "$remaining photos remaining",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CircularProgressIndicator(modifier = Modifier.padding(top = 12.dp))
            } else {
                Text(
                    "No matches",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "Try a different query, or wait for indexing to finish.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
