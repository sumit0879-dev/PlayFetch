package com.sumit.playfetch.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.sumit.playfetch.ui.home.HomeScreen
import com.sumit.playfetch.ui.home.HomeViewModel
import com.sumit.playfetch.ui.queue.QueueScreen
import com.sumit.playfetch.ui.queue.QueueViewModel
import com.sumit.playfetch.ui.search.SearchScreen
import com.sumit.playfetch.ui.search.SearchViewModel
import com.sumit.playfetch.ui.settings.SettingsScreen
import com.sumit.playfetch.ui.settings.SettingsViewModel
import kotlinx.coroutines.launch

enum class PlayFetchTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    HOME("home", "Fetch", Icons.Default.Home),
    SEARCH("search", "Search", Icons.Default.Search),
    QUEUE("queue", "Downloads", Icons.Default.Download),
    SETTINGS("settings", "Settings", Icons.Default.Settings)
}

@Composable
fun PlayFetchApp(
    sharedUrlText: String?,
    onSharedUrlConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val homeViewModel: HomeViewModel = hiltViewModel()
    val searchViewModel: SearchViewModel = hiltViewModel()
    val queueViewModel: QueueViewModel = hiltViewModel()
    val settingsViewModel: SettingsViewModel = hiltViewModel()

    val queueState by queueViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(sharedUrlText) {
        if (!sharedUrlText.isNullOrBlank()) {
            navController.navigate(PlayFetchTab.HOME.route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            homeViewModel.inspectSharedOrExternalUrl(sharedUrlText)
            onSharedUrlConsumed()
        }
    }

    val showMessage: (String) -> Unit = { message ->
        scope.launch {
            snackbarHostState.showSnackbar(message)
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar {
                PlayFetchTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentRoute == tab.route,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            if (tab == PlayFetchTab.QUEUE && queueState.activeCount > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge { Text(queueState.activeCount.toString()) }
                                    }
                                ) {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            } else {
                                Icon(tab.icon, contentDescription = tab.label)
                            }
                        },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = PlayFetchTab.HOME.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(PlayFetchTab.HOME.route) {
                HomeScreen(
                    viewModel = homeViewModel,
                    onNavigateToQueue = {
                        navController.navigate(PlayFetchTab.QUEUE.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onShowMessage = showMessage
                )
            }

            composable(PlayFetchTab.SEARCH.route) {
                SearchScreen(
                    viewModel = searchViewModel,
                    onInspectUrlInHome = { url ->
                        navController.navigate(PlayFetchTab.HOME.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                        homeViewModel.inspectSharedOrExternalUrl(url)
                    },
                    onShowMessage = showMessage
                )
            }

            composable(PlayFetchTab.QUEUE.route) {
                QueueScreen(
                    viewModel = queueViewModel,
                    onShowMessage = showMessage
                )
            }

            composable(PlayFetchTab.SETTINGS.route) {
                SettingsScreen(viewModel = settingsViewModel)
            }
        }
    }
}
