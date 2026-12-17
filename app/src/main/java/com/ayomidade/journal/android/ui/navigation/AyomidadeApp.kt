package com.ayomidade.journal.android.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.ayomidade.journal.android.AppContainer
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.model.UserSettings
import com.ayomidade.journal.android.security.BiometricAvailability
import com.ayomidade.journal.android.security.BiometricHelper
import com.ayomidade.journal.android.security.LockGateState
import com.ayomidade.journal.android.ui.backup.BackupFlowHost
import com.ayomidade.journal.android.ui.backup.BackupViewModel
import com.ayomidade.journal.android.ui.components.BrandMark
import com.ayomidade.journal.android.ui.detail.EntryDetailScreen
import com.ayomidade.journal.android.ui.detail.EntryDetailViewModel
import com.ayomidade.journal.android.ui.editor.EditorScreen
import com.ayomidade.journal.android.ui.editor.EditorViewModel
import com.ayomidade.journal.android.ui.home.HomeScreen
import com.ayomidade.journal.android.ui.home.HomeViewModel
import com.ayomidade.journal.android.ui.lock.ChangePinScreen
import com.ayomidade.journal.android.ui.lock.LockScreen
import com.ayomidade.journal.android.ui.lock.OnboardingScreen
import com.ayomidade.journal.android.ui.lock.PinSetupScreen
import com.ayomidade.journal.android.ui.lock.PostSetupRestoreScreen
import com.ayomidade.journal.android.ui.settings.SettingsScreen
import com.ayomidade.journal.android.ui.theme.AyomidadeTheme
import com.ayomidade.journal.android.ui.theme.BrandInk
import com.ayomidade.journal.android.ui.theme.shouldUseDarkTheme
import kotlinx.coroutines.launch

@Composable
fun AyomidadeApp(
    container: AppContainer,
    windowSizeClass: WindowSizeClass,
    onRequestBiometricUnlock: () -> Unit,
    onRequestBiometricEnable: (onVerified: () -> Unit) -> Unit,
) {
    val gateState by container.appLockManager.gateState.collectAsStateWithLifecycle()
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(
        initialValue = UserSettings(),
    )
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val biometricAvailability = remember(context, gateState) {
        BiometricHelper.checkAvailability(context)
    }
    val backupViewModel: BackupViewModel = viewModel(
        factory = BackupViewModel.factory { container.backupManager },
    )

    val isGateVisible = gateState !is LockGateState.Unlocked
    val darkTheme = shouldUseDarkTheme(settings.themeMode)

    AyomidadeTheme(
        darkTheme = if (isGateVisible) true else darkTheme,
        dynamicColor = if (isGateVisible) false else settings.dynamicColor,
    ) {
        when (val current = gateState) {
            LockGateState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BrandInk)
                        .safeDrawingPadding(),
                    contentAlignment = Alignment.Center,
                ) {
                    BrandMark(size = 84.dp, framed = false, decorative = true)
                }
            }
            LockGateState.Onboarding -> {
                OnboardingScreen(
                    onContinue = container.appLockManager::proceedToPinSetup,
                )
            }
            LockGateState.SetupPin -> {
                PinSetupScreen(
                    onCreatePin = container.appLockManager::createInitialPin,
                )
            }
            LockGateState.PostSetupRestore -> {
                PostSetupRestoreScreen(
                    onStartWriting = container.appLockManager::finishOnboardingRestore,
                    onRestoreFromBackup = { backupViewModel.startRestore(isFreshInstall = true) },
                )
            }
            is LockGateState.Locked -> {
                LockScreen(
                    state = current,
                    biometricAvailable = settings.biometricEnabled &&
                        biometricAvailability == BiometricAvailability.AVAILABLE,
                    onSubmitPin = container.appLockManager::verifyPinForUnlock,
                    onRefreshLockout = container.appLockManager::refreshLockoutCountdown,
                    onRequestBiometric = onRequestBiometricUnlock,
                )
            }
            LockGateState.Unlocked -> {
                UnlockedJournalShell(
                    container = container,
                    settings = settings,
                    biometricAvailability = biometricAvailability,
                    windowSizeClass = windowSizeClass,
                    snackbarHostState = snackbarHostState,
                    backupViewModel = backupViewModel,
                    onRequestBiometricEnable = onRequestBiometricEnable,
                )
            }
        }

        if (gateState is LockGateState.Unlocked || gateState is LockGateState.PostSetupRestore) {
            BackupFlowHost(
                viewModel = backupViewModel,
                appLockManager = container.appLockManager,
                onShowSnackbar = { messageRes, showUndoAction ->
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val result = snackbarHostState.showSnackbar(
                            message = context.getString(messageRes),
                            actionLabel = if (showUndoAction) context.getString(R.string.action_undo) else null,
                            duration = if (showUndoAction) SnackbarDuration.Long else SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            val snapshotAt = settings.safetySnapshotAt
                            if (snapshotAt != null) {
                                backupViewModel.promptUndoRestore(snapshotAt, settings.safetySnapshotEntryCount)
                            } else {
                                backupViewModel.onConfirmUndoRestore()
                            }
                        }
                    }
                },
                onOnboardingRestoreCompleted = container.appLockManager::finishOnboardingRestore,
            )
        }
    }
}

@Composable
private fun UnlockedJournalShell(
    container: AppContainer,
    settings: UserSettings,
    biometricAvailability: BiometricAvailability,
    windowSizeClass: WindowSizeClass,
    snackbarHostState: SnackbarHostState,
    backupViewModel: BackupViewModel,
    onRequestBiometricEnable: (onVerified: () -> Unit) -> Unit,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val entryCount by container.journalRepository.observeEntryCount().collectAsStateWithLifecycle(0)
    val hasSafetySnapshot = remember(settings.safetySnapshotAt) {
        settings.safetySnapshotAt != null && container.backupManager.hasSafetySnapshot()
    }

    val useRail = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact
    val isHome = currentDestination?.hasRoute<HomeRoute>() != false
    val isSettings = currentDestination?.hasRoute<SettingsRoute>() == true
    val isTopLevel = isHome || isSettings

    val homeViewModel: HomeViewModel = viewModel(
        factory = HomeViewModel.factory(container.journalRepository, container.settingsRepository),
    )

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun deleteEntryWithUndo(entryId: Long, popBackAfterDelete: Boolean) {
        scope.launch {
            val snapshot = container.journalRepository.deleteEntry(entryId) ?: return@launch
            if (popBackAfterDelete) {
                navController.popBackStack()
            }
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = context.getString(R.string.entry_deleted_snackbar),
                actionLabel = context.getString(R.string.action_undo),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                val restoredId = container.journalRepository.restoreEntry(snapshot)
                if (useRail) {
                    homeViewModel.selectEntry(restoredId)
                }
            }
        }
    }

    val navItemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedTextColor = MaterialTheme.colorScheme.onSurface,
        indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val railItemColors = NavigationRailItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedTextColor = MaterialTheme.colorScheme.onSurface,
        indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Row(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (useRail && isTopLevel) {
            NavigationRail(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxHeight(),
                header = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                    ) {
                        FloatingActionButton(
                            onClick = { navController.navigate(EditorRoute(entryId = null)) },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary,
                            modifier = Modifier.testTag("rail_new_entry_fab"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.action_write_entry),
                            )
                        }
                    }
                },
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                NavigationRailItem(
                    selected = isHome,
                    onClick = { navigateTopLevel(HomeRoute) },
                    icon = {
                        Icon(
                            imageVector = if (isHome) Icons.Rounded.Book else Icons.Outlined.Book,
                            contentDescription = null,
                        )
                    },
                    label = { Text(stringResource(R.string.nav_journal)) },
                    colors = railItemColors,
                    modifier = Modifier.testTag("nav_rail_journal"),
                )
                Spacer(modifier = Modifier.height(4.dp))
                NavigationRailItem(
                    selected = isSettings,
                    onClick = { navigateTopLevel(SettingsRoute) },
                    icon = {
                        Icon(
                            imageVector = if (isSettings) Icons.Rounded.Settings else Icons.Outlined.Settings,
                            contentDescription = null,
                        )
                    },
                    label = { Text(stringResource(R.string.nav_settings)) },
                    colors = railItemColors,
                    modifier = Modifier.testTag("nav_rail_settings"),
                )
                Spacer(modifier = Modifier.weight(1f))
                IconButton(
                    onClick = container.appLockManager::lockIfUnlocked,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(bottom = 12.dp)
                        .testTag("nav_rail_lock"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = stringResource(R.string.action_lock_now),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        Scaffold(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            floatingActionButton = {
                if (!useRail && isHome) {
                    FloatingActionButton(
                        onClick = { navController.navigate(EditorRoute(entryId = null)) },
                        shape = RoundedCornerShape(18.dp),
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary,
                        modifier = Modifier.testTag("home_new_entry_fab"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.action_write_entry),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            },
            bottomBar = {
                if (!useRail && isTopLevel) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 0.dp,
                    ) {
                        NavigationBarItem(
                            selected = isHome,
                            onClick = { navigateTopLevel(HomeRoute) },
                            icon = {
                                Icon(
                                    imageVector = if (isHome) Icons.Rounded.Book else Icons.Outlined.Book,
                                    contentDescription = null,
                                )
                            },
                            label = { Text(stringResource(R.string.nav_journal)) },
                            colors = navItemColors,
                            modifier = Modifier.testTag("nav_bar_journal"),
                        )
                        NavigationBarItem(
                            selected = isSettings,
                            onClick = { navigateTopLevel(SettingsRoute) },
                            icon = {
                                Icon(
                                    imageVector = if (isSettings) Icons.Rounded.Settings else Icons.Outlined.Settings,
                                    contentDescription = null,
                                )
                            },
                            label = { Text(stringResource(R.string.nav_settings)) },
                            colors = navItemColors,
                            modifier = Modifier.testTag("nav_bar_settings"),
                        )
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = HomeRoute,
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            ) {
                composable<HomeRoute> {
                    HomeScreen(
                        viewModel = homeViewModel,
                        isTwoPane = useRail,
                        onOpenEntry = { entryId ->
                            navController.navigate(DetailRoute(entryId = entryId))
                        },
                        onNewEntry = {
                            navController.navigate(EditorRoute(entryId = null))
                        },
                        onResumeDraft = { draft ->
                            navController.navigate(EditorRoute(entryId = draft.entryId))
                        },
                        onEditEntry = { entryId ->
                            navController.navigate(EditorRoute(entryId = entryId))
                        },
                        onDeleteEntry = { entryId ->
                            deleteEntryWithUndo(entryId, popBackAfterDelete = false)
                        },
                        onBackupNow = backupViewModel::startExport,
                        onLockNow = container.appLockManager::lockIfUnlocked,
                    )
                }

                composable<DetailRoute> { entry ->
                    val route = entry.toRoute<DetailRoute>()
                    val detailViewModel: EntryDetailViewModel = viewModel(
                        key = "detail_${route.entryId}",
                        factory = EntryDetailViewModel.factory(route.entryId, container.journalRepository),
                    )
                    EntryDetailScreen(
                        viewModel = detailViewModel,
                        onBack = { navController.popBackStack() },
                        onEdit = { entryId -> navController.navigate(EditorRoute(entryId = entryId)) },
                        onDelete = { entryId ->
                            deleteEntryWithUndo(entryId, popBackAfterDelete = true)
                        },
                    )
                }

                composable<EditorRoute> { entry ->
                    val route = entry.toRoute<EditorRoute>()
                    val editorViewModel: EditorViewModel = viewModel(
                        key = "editor_${route.entryId ?: "new"}",
                        factory = EditorViewModel.factory(
                            entryId = route.entryId,
                            repository = container.journalRepository,
                            applicationScope = container.applicationScope,
                        ),
                    )
                    EditorScreen(
                        viewModel = editorViewModel,
                        onClose = { draftSaved ->
                            navController.popBackStack()
                            if (draftSaved) {
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        message = context.getString(R.string.draft_saved_snackbar),
                                        duration = SnackbarDuration.Short,
                                    )
                                }
                            }
                        },
                        onSaved = { savedId ->
                            if (useRail) {
                                homeViewModel.selectEntry(savedId)
                            }
                            navController.popBackStack()
                        },
                        onEmptySaveAttempt = {
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    message = context.getString(R.string.editor_empty_save_hint),
                                    duration = SnackbarDuration.Short,
                                )
                            }
                        },
                        onDeleteExisting = { entryId ->
                            // Return directly to Home after deleting from the editor.
                            navController.popBackStack(HomeRoute, inclusive = false)
                            deleteEntryWithUndo(entryId, popBackAfterDelete = false)
                        },
                    )
                }

                composable<SettingsRoute> {
                    SettingsScreen(
                        settings = settings,
                        currentEntryCount = entryCount,
                        hasSafetySnapshot = hasSafetySnapshot,
                        biometricAvailability = biometricAvailability,
                        isWideLayout = useRail,
                        onBackupNow = backupViewModel::startExport,
                        onRestoreFromBackup = { backupViewModel.startRestore(isFreshInstall = false) },
                        onUndoRestore = {
                            val snapshotAt = settings.safetySnapshotAt
                            if (snapshotAt != null) {
                                backupViewModel.promptUndoRestore(snapshotAt, settings.safetySnapshotEntryCount)
                            }
                        },
                        onToggleBiometric = { enable ->
                            if (enable) {
                                onRequestBiometricEnable {
                                    scope.launch {
                                        container.settingsRepository.setBiometricEnabled(true)
                                    }
                                }
                            } else {
                                scope.launch {
                                    container.settingsRepository.setBiometricEnabled(false)
                                }
                            }
                        },
                        onChangePin = { navController.navigate(ChangePinRoute) },
                        onToggleAllowScreenshots = { allowed ->
                            scope.launch {
                                container.settingsRepository.setAllowScreenshots(allowed)
                            }
                        },
                        onLockNow = container.appLockManager::lockIfUnlocked,
                        onSelectThemeMode = { mode ->
                            scope.launch {
                                container.settingsRepository.setThemeMode(mode)
                            }
                        },
                        onToggleDynamicColor = { enabled ->
                            scope.launch {
                                container.settingsRepository.setDynamicColor(enabled)
                            }
                        },
                    )
                }

                composable<ChangePinRoute> {
                    ChangePinScreen(
                        onVerifyCurrentPin = container.appLockManager::verifyCurrentPin,
                        onSaveNewPin = container.appLockManager::changePin,
                        onBack = { navController.popBackStack() },
                        onSuccess = {
                            navController.popBackStack()
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    message = context.getString(R.string.change_pin_success),
                                    duration = SnackbarDuration.Short,
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}
