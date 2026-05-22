package com.photomemory.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.photomemory.feature.faces.ui.ClusterDetailScreen
import com.photomemory.feature.faces.ui.FacesScreen
import com.photomemory.feature.gallery.ui.HomeScreen
import com.photomemory.feature.gallery.ui.PhotoDetailScreen
import com.photomemory.feature.indexing.ui.IndexingScreen

private sealed class Tab(val route: String, val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    data object Home : Tab("home", "Home", Icons.Outlined.Photo)
    data object Faces : Tab("faces", "People", Icons.Outlined.Face)
    data object Indexing : Tab("indexing", "Indexing", Icons.Outlined.Settings)
}

private val TABS = listOf(Tab.Home, Tab.Faces, Tab.Indexing)

@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showBottomBar = currentRoute in TABS.map { it.route }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    TABS.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.startDestinationId) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.title) },
                            label = { Text(tab.title) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Tab.Home.route,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            composable(Tab.Home.route) {
                HomeScreen(onPhotoClick = { id -> navController.navigate("photo/$id") })
            }
            composable(Tab.Faces.route) {
                FacesScreen(onClusterClick = { id -> navController.navigate("cluster/$id") })
            }
            composable(Tab.Indexing.route) {
                IndexingScreen()
            }
            composable(
                route = "photo/{photoId}",
                arguments = listOf(navArgument("photoId") { type = NavType.LongType }),
            ) {
                PhotoDetailScreen(onBack = { navController.popBackStack() })
            }
            composable(
                route = "cluster/{clusterId}",
                arguments = listOf(navArgument("clusterId") { type = NavType.LongType }),
            ) { backStackEntry ->
                val clusterId = backStackEntry.arguments?.getLong("clusterId") ?: return@composable
                ClusterDetailScreen(
                    clusterId = clusterId,
                    onBack = { navController.popBackStack() },
                    onPhotoClick = { id -> navController.navigate("photo/$id") },
                )
            }
        }
    }
}
