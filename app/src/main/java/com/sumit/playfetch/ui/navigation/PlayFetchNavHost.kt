package com.sumit.playfetch.ui.navigation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
    onSharedUrlConsumed: () -> Unit,
    onRequestAppPermissions: () -> Unit,
    hasRequiredPermissions: () -> Boolean,
    permissionTriggerVersion: Int
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val homeViewModel: HomeViewModel = hiltViewModel()
    val searchViewModel: SearchViewModel = hiltViewModel()
    val queueViewModel: QueueViewModel = hiltViewModel()
    val settingsViewModel: SettingsViewModel = hiltViewModel()

    val queueState by queueViewModel.uiState.collectAsStateWithLifecycle()
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()

    val permissionsGranted = remember(permissionTriggerVersion) { hasRequiredPermissions() }

    val onboardingFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        settingsViewModel.onFolderSelected(uri)
    }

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

    if (!settings.onboardingCompleted) {
        SetupPermissionsDialog(
            permissionsGranted = permissionsGranted,
            folderDisplayName = settings.folderDisplayName,
            onRequestPermissions = onRequestAppPermissions,
            onChooseFolder = { onboardingFolderLauncher.launch(null) },
            onContinue = settingsViewModel::completeOnboarding
        )
    }
}

@Composable
private fun SetupPermissionsDialog(
    permissionsGranted: Boolean,
    folderDisplayName: String,
    onRequestPermissions: () -> Unit,
    onChooseFolder: () -> Unit,
    onContinue: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onContinue,
        title = {
            Text(
                text = "Welcome to PlayFetch",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Grant media & notification permissions and pick where PlayFetch should save your videos and playlists.",
                    style = MaterialTheme.typography.bodyMedium
                )

                Surface(
                    tonalElevation = 2.dp,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (permissionsGranted) Icons.Default.CheckCircle else Icons.Default.Notifications,
                                contentDescription = null,
                                tint = if (permissionsGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (permissionsGranted) "Permissions granted" else "Media & Notifications",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (!permissionsGranted) {
                            OutlinedButton(
                                onClick = onRequestPermissions,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Allow Permissions")
                            }
                        }
                    }
                }

                Surface(
                    tonalElevation = 2.dp,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Save Folder: $folderDisplayName",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        OutlinedButton(
                            onClick = onChooseFolder,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Choose Custom Folder")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onContinue) {
                Text("Get Started")
            }
        },
        dismissButton = {
            TextButton(onClick = onContinue) {
                Text("Use Default")
            }
        }
    )
}
