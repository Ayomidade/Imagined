package com.ayomidade.journal.android.ui.navigation

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MailLock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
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
import com.ayomidade.journal.android.backup.BackupHealthEvaluator
import com.ayomidade.journal.android.media.DefaultAvatar
import com.ayomidade.journal.android.media.ProfilePictureProcessor
import com.ayomidade.journal.android.media.ProfilePictureShortcut
import com.ayomidade.journal.android.media.RecordingSessionState
import com.ayomidade.journal.android.media.RecordingState
import com.ayomidade.journal.android.media.ShortcutPinResult
import com.ayomidade.journal.android.media.VoiceRecordingService
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.AttachmentType
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.MediaStorageStats
import com.ayomidade.journal.android.model.PinToggleResult
import com.ayomidade.journal.android.model.UserSettings
import com.ayomidade.journal.android.model.formatMedium
import com.ayomidade.journal.android.reminders.ReminderContract
import com.ayomidade.journal.android.security.BiometricAvailability
import com.ayomidade.journal.android.security.BiometricHelper
import com.ayomidade.journal.android.security.LockGateState
import com.ayomidade.journal.android.security.VaultState
import com.ayomidade.journal.android.ui.about.AboutScreen
import com.ayomidade.journal.android.ui.about.LicensesScreen
import com.ayomidade.journal.android.ui.backup.AutoBackupScreen
import com.ayomidade.journal.android.ui.backup.BackupFlowHost
import com.ayomidade.journal.android.ui.backup.BackupHealthScreen
import com.ayomidade.journal.android.ui.backup.BackupHealthViewModel
import com.ayomidade.journal.android.ui.backup.BackupViewModel
import com.ayomidade.journal.android.ui.calendar.CalendarScreen
import com.ayomidade.journal.android.ui.calendar.CalendarViewModel
import com.ayomidade.journal.android.ui.components.LocalProfilePicture
import com.ayomidade.journal.android.ui.components.VeloraEmblem
import com.ayomidade.journal.android.ui.components.VeloraGradientFab
import com.ayomidade.journal.android.ui.components.veloraAmbientBackground
import com.ayomidade.journal.android.ui.detail.EntryDetailScreen
import com.ayomidade.journal.android.ui.detail.EntryDetailViewModel
import com.ayomidade.journal.android.ui.editor.EditorScreen
import com.ayomidade.journal.android.ui.editor.EditorViewModel
import com.ayomidade.journal.android.ui.export.ExportScreen
import com.ayomidade.journal.android.ui.export.ExportViewModel
import com.ayomidade.journal.android.ui.home.HomeScreen
import com.ayomidade.journal.android.ui.home.HomeViewModel
import com.ayomidade.journal.android.ui.insights.InsightsScreen
import com.ayomidade.journal.android.ui.insights.InsightsTab
import com.ayomidade.journal.android.ui.insights.InsightsViewModel
import com.ayomidade.journal.android.ui.insights.WeeklyReviewScreen
import com.ayomidade.journal.android.ui.insights.WeeklyReviewViewModel
import com.ayomidade.journal.android.ui.insights.YearRecapShareScreen
import com.ayomidade.journal.android.ui.insights.YearReviewScreen
import com.ayomidade.journal.android.ui.insights.YearReviewViewModel
import com.ayomidade.journal.android.ui.letters.LetterComposerScreen
import com.ayomidade.journal.android.ui.letters.LetterComposerViewModel
import com.ayomidade.journal.android.ui.letters.LetterOpeningScreen
import com.ayomidade.journal.android.ui.letters.LetterOpeningViewModel
import com.ayomidade.journal.android.ui.letters.LettersScreen
import com.ayomidade.journal.android.ui.letters.LettersViewModel
import com.ayomidade.journal.android.ui.lock.ChangePinScreen
import com.ayomidade.journal.android.ui.lock.LockScreen
import com.ayomidade.journal.android.ui.lock.OnboardingScreen
import com.ayomidade.journal.android.ui.lock.PinSetupScreen
import com.ayomidade.journal.android.ui.lock.PostSetupRestoreScreen
import com.ayomidade.journal.android.ui.lock.VeloraSplashOverlay
import com.ayomidade.journal.android.ui.media.OngoingRecordingBanner
import com.ayomidade.journal.android.ui.media.PhotoViewerScreen
import com.ayomidade.journal.android.ui.media.RecoverVoiceNoteBanner
import com.ayomidade.journal.android.ui.media.VoiceRecorderSheet
import com.ayomidade.journal.android.ui.onboarding.OnboardingTourScreen
import com.ayomidade.journal.android.ui.privacy.PrivacyProofScreen
import com.ayomidade.journal.android.ui.reminders.ReminderSettingsScreen
import com.ayomidade.journal.android.ui.search.SearchScreen
import com.ayomidade.journal.android.ui.search.SearchViewModel
import com.ayomidade.journal.android.ui.security.DisablePersonalizedLearning
import com.ayomidade.journal.android.ui.security.LocalAllowScreenshots
import com.ayomidade.journal.android.ui.security.secureDialogProperties
import com.ayomidade.journal.android.ui.security.securePopupProperties
import com.ayomidade.journal.android.ui.settings.ProfilePictureCropScreen
import com.ayomidade.journal.android.ui.settings.SettingsScreen
import com.ayomidade.journal.android.ui.tags.TagsScreen
import com.ayomidade.journal.android.ui.tags.TagsViewModel
import com.ayomidade.journal.android.ui.templates.TemplatesScreen
import com.ayomidade.journal.android.ui.templates.TemplatesViewModel
import com.ayomidade.journal.android.ui.theme.LocalReducedMotion
import com.ayomidade.journal.android.ui.theme.VeloraTheme
import com.ayomidade.journal.android.ui.theme.shouldUseDarkTheme
import com.ayomidade.journal.android.ui.vault.VaultScreen
import com.ayomidade.journal.android.ui.vault.VaultViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VeloraApp(
    container: AppContainer,
    windowSizeClass: WindowSizeClass,
    onRequestBiometricUnlock: () -> Unit,
    onRequestBiometricEnable: (onVerified: () -> Unit) -> Unit,
    onRequestBiometricExport: (onVerified: () -> Unit) -> Unit = { _ -> },
    pendingDestination: String? = null,
    onConsumePendingDestination: () -> Unit = {},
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
    val calendarViewModel: CalendarViewModel = viewModel(
        factory = CalendarViewModel.factory(
            repositoryProvider = { container.journalRepository },
            attachmentRepositoryProvider = { container.attachmentRepository },
            settingsRepositoryProvider = { container.settingsRepository },
        ),
    )
    val searchViewModel: SearchViewModel = viewModel(
        factory = SearchViewModel.factory(
            repositoryProvider = { container.journalRepository },
            attachmentRepositoryProvider = { container.attachmentRepository },
        ),
    )

    val isLocked = gateState is LockGateState.Locked
    LaunchedEffect(isLocked) {
        if (isLocked) {
            container.onLocked()
            backupViewModel.onAppLocked()
            calendarViewModel.resetOnLock()
            searchViewModel.resetOnLock()
        }
    }

    val isGateVisible = gateState !is LockGateState.Unlocked
    val darkTheme = shouldUseDarkTheme(settings.themeMode)
    val isLowRamDevice = remember(context) {
        com.ayomidade.journal.android.perf.DevicePerformance.isLowRamDevice(context)
    }
    val effectiveLiteMode = settings.liteModeOverride ?: isLowRamDevice
    LaunchedEffect(effectiveLiteMode) {
        container.setLiteModeActive(effectiveLiteMode)
    }
    var splashDismissed by rememberSaveable { mutableStateOf(false) }
    val cachedProfilePicture by container.profilePictureStore.cachedBitmap.collectAsStateWithLifecycle()
    val profilePictureRevision by container.profilePictureStore.revision.collectAsStateWithLifecycle()
    val gateProfilePicture by produceState<Bitmap?>(
        initialValue = null,
        key1 = isGateVisible,
        key2 = profilePictureRevision,
    ) {
        value = if (isGateVisible) {
            withContext(Dispatchers.IO) {
                container.profilePictureStore.decodeFreshBitmapOrNull()
            }
        } else {
            null
        }
    }
    val activeProfilePicture = if (isGateVisible) gateProfilePicture else cachedProfilePicture

    VeloraTheme(
        darkTheme = if (isGateVisible) true else darkTheme,
        dynamicColor = if (isGateVisible) false else settings.dynamicColor,
        liteMode = effectiveLiteMode,
        appLanguage = settings.appLanguage,
    ) {
        CompositionLocalProvider(
            LocalAllowScreenshots provides settings.allowScreenshots,
            LocalProfilePicture provides activeProfilePicture,
        ) {
            DisablePersonalizedLearning {
                Box(modifier = Modifier.fillMaxSize()) {
            when (val current = gateState) {
                LockGateState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .veloraAmbientBackground(animated = false)
                            .safeDrawingPadding(),
                        contentAlignment = Alignment.Center,
                    ) {
                        VeloraEmblem(size = 112.dp, framed = false, decorative = true)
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
                        calendarViewModel = calendarViewModel,
                        searchViewModel = searchViewModel,
                        onRequestBiometricEnable = onRequestBiometricEnable,
                        onRequestBiometricExport = onRequestBiometricExport,
                        pendingDestination = pendingDestination,
                        onConsumePendingDestination = onConsumePendingDestination,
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

            if (!splashDismissed) {
                VeloraSplashOverlay(
                    isReady = gateState !is LockGateState.Loading,
                    onDismissed = { splashDismissed = true },
                )
            }
                }
            }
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
    calendarViewModel: CalendarViewModel,
    searchViewModel: SearchViewModel,
    onRequestBiometricEnable: (onVerified: () -> Unit) -> Unit,
    onRequestBiometricExport: (onVerified: () -> Unit) -> Unit,
    pendingDestination: String?,
    onConsumePendingDestination: () -> Unit,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val timelineListState = rememberLazyListState()
    val entryCount by container.journalRepository.observeEntryCount().collectAsStateWithLifecycle(0)
    val hiddenCount by container.journalRepository.observeHiddenEntryCount().collectAsStateWithLifecycle(0)
    val vaultState by container.privateVaultManager.state.collectAsStateWithLifecycle()
    val vaultUnlocked = vaultState is VaultState.Unlocked
    val isVaultConfigured = vaultState !is VaultState.NotConfigured
    var showVaultSetupRequiredDialog by remember { mutableStateOf(false) }

    val storageStats by container.attachmentRepository.observeStorageStats().collectAsStateWithLifecycle(
        MediaStorageStats(attachmentCount = 0, totalBytes = 0L),
    )
    val recordingState by container.voiceRecorderController.state.collectAsStateWithLifecycle()
    val isRecorderSheetVisible by container.voiceRecorderController.isSheetVisible.collectAsStateWithLifecycle()
    var showGlobalRecorderSheet by rememberSaveable { mutableStateOf(false) }
    var recoverableSession by remember { mutableStateOf<RecordingSessionState?>(null) }
    var isRecoveringAudio by remember { mutableStateOf(false) }
    val backupDestinations by container.backupDestinationRepository.observeAll()
        .collectAsStateWithLifecycle(emptyList())
    val backupHealth = remember(backupDestinations, settings.lastBackupAt) {
        BackupHealthEvaluator.evaluate(
            destinations = backupDestinations,
            lastManualBackupAt = settings.lastBackupAt,
            nowMillis = System.currentTimeMillis(),
        )
    }
    val hasSafetySnapshot by produceState(
        initialValue = false,
        key1 = settings.safetySnapshotAt,
    ) {
        value = if (settings.safetySnapshotAt == null) {
            false
        } else {
            withContext(Dispatchers.IO) {
                runCatching { container.backupManager.hasSafetySnapshot() }.getOrDefault(false)
            }
        }
    }

    val useRail = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact
    val isExpanded = windowSizeClass.widthSizeClass == WindowWidthSizeClass.Expanded
    val photoColumns = when (windowSizeClass.widthSizeClass) {
        WindowWidthSizeClass.Compact -> 2
        WindowWidthSizeClass.Medium -> 3
        else -> 4
    }
    val isHome = currentDestination?.hasRoute<HomeRoute>() != false
    val isCalendar = currentDestination?.hasRoute<CalendarRoute>() == true
    val isSearch = currentDestination?.hasRoute<SearchRoute>() == true
    val isSettings = currentDestination?.hasRoute<SettingsRoute>() == true
    val isTopLevel = isHome || isCalendar || isSearch || isSettings

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val hasCustomProfilePicture by container.profilePictureStore.hasPicture.collectAsStateWithLifecycle()
    var pendingCropBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isSavingCrop by remember { mutableStateOf(false) }
    var cropErrorRes by remember { mutableStateOf<Int?>(null) }

    val profilePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        container.appLockManager.isExternalPickerActive = false
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val decoded = withContext(Dispatchers.IO) {
                runCatching {
                    ProfilePictureProcessor.decodeSourceForCrop(
                        openStream = { context.contentResolver.openInputStream(uri) },
                    )
                }.getOrNull()
            }
            if (decoded == null) {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    message = context.getString(R.string.settings_your_picture_unreadable_error),
                    duration = SnackbarDuration.Short,
                )
            } else {
                cropErrorRes = null
                pendingCropBitmap = decoded
            }
        }
    }

    LaunchedEffect(Unit) {
        calendarViewModel.activate()
        searchViewModel.activate()
        withContext(Dispatchers.IO) {
            runCatching {
                container.profilePictureStore.loadIntoMemoryCache()
                container.attachmentRepository.purgeExpiredPendingDeletes()
                container.attachmentRepository.runOrphanCleanup()
                container.syncReminderMetadata()
            }
        }
        val orphanSession = withContext(Dispatchers.IO) {
            runCatching {
                container.mediaStore.audioSegmentStore.findRecoverableSession(
                    container.voiceRecorderController.activeSessionId,
                )
            }.getOrNull()
        }
        recoverableSession = orphanSession
    }

    LaunchedEffect(settings.pendingInitialTour, settings.hasSeenTour) {
        if (settings.pendingInitialTour && !settings.hasSeenTour) {
            navController.navigate(OnboardingTourRoute) {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(pendingDestination) {
        when (pendingDestination) {
            ReminderContract.DESTINATION_NEW_ENTRY -> {
                onConsumePendingDestination()
                navController.navigate(EditorRoute(entryId = null)) {
                    launchSingleTop = true
                }
            }
            ReminderContract.DESTINATION_SETTINGS -> {
                onConsumePendingDestination()
                navigateTopLevel(SettingsRoute)
            }
            ReminderContract.DESTINATION_BACKUP_HEALTH -> {
                onConsumePendingDestination()
                navController.navigate(BackupHealthRoute) {
                    launchSingleTop = true
                }
            }
            ReminderContract.DESTINATION_LETTERS -> {
                onConsumePendingDestination()
                navController.navigate(LettersRoute) {
                    launchSingleTop = true
                }
            }
            ReminderContract.DESTINATION_WEEKLY_REVIEW -> {
                onConsumePendingDestination()
                navController.navigate(WeeklyReviewRoute) {
                    launchSingleTop = true
                }
            }
            ReminderContract.DESTINATION_YEAR_RECAP -> {
                onConsumePendingDestination()
                val targetYear = com.ayomidade.journal.android.year.YearRecapCalculator.featuredReviewYear(
                    CalendarDate.today(),
                )
                navController.navigate(YearReviewRoute(year = targetYear)) {
                    launchSingleTop = true
                }
            }
            ReminderContract.DESTINATION_RECORDING -> {
                onConsumePendingDestination()
                showGlobalRecorderSheet = true
            }
            null -> Unit
        }
    }

    LaunchedEffect(hiddenCount) {
        container.privateVaultManager.refreshState(hiddenCount > 0)
    }

    LaunchedEffect(vaultUnlocked) {
        while (vaultUnlocked) {
            delay(5_000L)
            container.privateVaultManager.checkInactivityTimeout()
        }
    }

    val freeSpaceBytes by produceState(
        initialValue = -1L,
        key1 = storageStats,
        key2 = hasSafetySnapshot,
        key3 = isSettings,
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                container.attachmentRepository.getFreeSpaceBytes()
            }.getOrDefault(-1L)
        }
    }

    var viewerState by remember { mutableStateOf<Pair<List<Attachment>, Int>?>(null) }

    LaunchedEffect(vaultUnlocked) {
        if (!vaultUnlocked) {
            viewerState = null
        }
    }

    val homeViewModel: HomeViewModel = viewModel(
        factory = HomeViewModel.factory(
            repository = container.journalRepository,
            attachmentRepository = container.attachmentRepository,
            settingsRepository = container.settingsRepository,
            insightsRepository = container.insightsRepository,
            backupDestinationRepository = container.backupDestinationRepository,
            patternsRepository = container.patternsRepository,
        ),
    )

    fun showMessage(messageRes: Int) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = context.getString(messageRes),
                duration = SnackbarDuration.Short,
            )
        }
    }

    fun openSearchWithTag(tagName: String) {
        searchViewModel.openWithTag(tagName)
        navigateTopLevel(SearchRoute)
    }

    fun updateAndRescheduleReminders(block: suspend () -> Unit) {
        scope.launch {
            block()
            val updated = container.settingsRepository.settings.first()
            container.reminderScheduler.rescheduleAll(updated)
        }
    }

    fun updateAndSyncAutoBackup(block: suspend () -> Unit) {
        scope.launch {
            block()
            val updated = container.settingsRepository.settings.first()
            container.automaticBackupScheduler.sync(updated)
        }
    }

    fun togglePinWithFeedback(entryId: Long) {
        scope.launch {
            when (val result = container.journalRepository.togglePin(entryId)) {
                PinToggleResult.NotFound -> Unit
                PinToggleResult.LimitReached -> {
                    showMessage(R.string.pin_limit_reached)
                }
                PinToggleResult.Pinned -> {
                    searchViewModel.refreshIfActive()
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val action = snackbarHostState.showSnackbar(
                        message = context.getString(R.string.pin_added_snackbar),
                        actionLabel = context.getString(R.string.action_undo),
                        duration = SnackbarDuration.Short,
                    )
                    if (action == SnackbarResult.ActionPerformed) {
                        container.journalRepository.setPinnedAt(entryId, null)
                        searchViewModel.refreshIfActive()
                    }
                }
                is PinToggleResult.Unpinned -> {
                    searchViewModel.refreshIfActive()
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val action = snackbarHostState.showSnackbar(
                        message = context.getString(R.string.pin_removed_snackbar),
                        actionLabel = context.getString(R.string.action_undo),
                        duration = SnackbarDuration.Short,
                    )
                    if (action == SnackbarResult.ActionPerformed) {
                        container.journalRepository.setPinnedAt(entryId, result.previousPinnedAt)
                        searchViewModel.refreshIfActive()
                    }
                }
            }
        }
    }

    fun moveEntryVaultWithFeedback(entryId: Long, moveToVault: Boolean, popBack: Boolean) {
        if (moveToVault && vaultState is VaultState.NotConfigured) {
            showVaultSetupRequiredDialog = true
            return
        }
        scope.launch {
            container.voiceNotePlayer.stop()
            val updated = container.journalRepository.setEntryHidden(entryId, moveToVault)
            if (!updated) return@launch
            searchViewModel.refreshIfActive()
            if (moveToVault) {
                calendarViewModel.selectEntry(null)
                searchViewModel.selectEntry(null)
            }
            if (popBack) {
                navController.popBackStack()
            }
            showMessage(
                if (moveToVault) R.string.vault_moved_in_snackbar else R.string.vault_moved_out_snackbar,
            )
        }
    }

    if (showVaultSetupRequiredDialog) {
        AlertDialog(
            onDismissRequest = { showVaultSetupRequiredDialog = false },
            properties = secureDialogProperties(),
            title = { Text(stringResource(R.string.vault_setup_required_title)) },
            text = { Text(stringResource(R.string.vault_setup_required_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showVaultSetupRequiredDialog = false
                        navController.navigate(VaultRoute) {
                            launchSingleTop = true
                        }
                    },
                    modifier = Modifier.testTag("vault_setup_required_cta"),
                ) {
                    Text(stringResource(R.string.vault_setup_required_cta))
                }
            },
            dismissButton = {
                TextButton(onClick = { showVaultSetupRequiredDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    fun deleteEntryWithUndo(entryId: Long, popBackAfterDelete: Boolean) {
        scope.launch {
            container.voiceNotePlayer.stop()
            val snapshot = container.journalRepository.deleteEntry(entryId) ?: return@launch
            searchViewModel.refreshIfActive()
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
                searchViewModel.refreshIfActive()
                if (useRail) {
                    homeViewModel.selectEntry(restoredId)
                }
            } else {
                container.journalRepository.purgeDeletedEntryAttachments(snapshot)
            }
        }
    }

    fun removeAttachmentWithUndo(attachment: Attachment) {
        scope.launch {
            if (attachment.type == AttachmentType.AUDIO) {
                container.voiceNotePlayer.stop()
            }
            container.attachmentRepository.markPendingDelete(attachment.id)
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = context.getString(R.string.media_removed_snackbar),
                actionLabel = context.getString(R.string.action_undo),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                container.attachmentRepository.undoPendingDelete(attachment.id)
            } else {
                container.attachmentRepository.purgePendingDelete(attachment.id, attachment.uuid)
            }
        }
    }

    val reducedMotion = LocalReducedMotion.current
    val navItemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        selectedTextColor = MaterialTheme.colorScheme.onSurface,
        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val railItemColors = NavigationRailItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        selectedTextColor = MaterialTheme.colorScheme.onSurface,
        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(modifier = Modifier.fillMaxSize()) {
            if (useRail && isTopLevel) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxHeight(),
                    header = {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(top = 10.dp, bottom = 12.dp),
                        ) {
                            VeloraEmblem(size = 34.dp, framed = true, decorative = true)
                            Spacer(modifier = Modifier.height(14.dp))
                            var showRailFabMenu by remember { mutableStateOf(false) }
                            Box {
                                VeloraGradientFab(
                                    onClick = { showRailFabMenu = true },
                                    contentDescription = stringResource(R.string.fab_menu_open_cd),
                                    icon = Icons.Rounded.Edit,
                                    size = 54.dp,
                                    cornerRadius = 16.dp,
                                    modifier = Modifier.testTag("rail_new_entry_fab"),
                                )
                                DropdownMenu(
                                    expanded = showRailFabMenu,
                                    onDismissRequest = { showRailFabMenu = false },
                                    properties = securePopupProperties(),
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.fab_menu_new_entry)) },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                        onClick = {
                                            showRailFabMenu = false
                                            navController.navigate(EditorRoute(entryId = null))
                                        },
                                        modifier = Modifier.testTag("fab_menu_new_entry_rail"),
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.fab_menu_new_letter)) },
                                        leadingIcon = { Icon(Icons.Rounded.MailLock, contentDescription = null) },
                                        onClick = {
                                            showRailFabMenu = false
                                            navController.navigate(LetterComposerRoute)
                                        },
                                        modifier = Modifier.testTag("fab_menu_new_letter_rail"),
                                    )
                                }
                            }
                        }
                    },
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(modifier = Modifier.height(4.dp))
                        NavigationRailItem(
                            selected = isHome,
                            onClick = { navigateTopLevel(HomeRoute) },
                            icon = {
                                Icon(
                                    imageVector = if (isHome) Icons.Rounded.Book else Icons.Outlined.Book,
                                    contentDescription = null,
                                )
                            },
                            label = { Text(stringResource(R.string.nav_timeline), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = railItemColors,
                            modifier = Modifier.testTag("nav_rail_timeline"),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        NavigationRailItem(
                            selected = isCalendar,
                            onClick = { navigateTopLevel(CalendarRoute) },
                            icon = {
                                Icon(
                                    imageVector = if (isCalendar) Icons.Rounded.CalendarMonth else Icons.Outlined.CalendarMonth,
                                    contentDescription = null,
                                )
                            },
                            label = { Text(stringResource(R.string.nav_calendar), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = railItemColors,
                            modifier = Modifier.testTag("nav_rail_calendar"),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        NavigationRailItem(
                            selected = isSearch,
                            onClick = { navigateTopLevel(SearchRoute) },
                            icon = {
                                Icon(
                                    imageVector = if (isSearch) Icons.Rounded.Search else Icons.Outlined.Search,
                                    contentDescription = null,
                                )
                            },
                            label = { Text(stringResource(R.string.nav_search), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = railItemColors,
                            modifier = Modifier.testTag("nav_rail_search"),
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
                            label = { Text(stringResource(R.string.nav_settings), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = railItemColors,
                            modifier = Modifier.testTag("nav_rail_settings"),
                        )
                    }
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
                snackbarHost = {
                    if (viewerState == null) {
                        SnackbarHost(hostState = snackbarHostState)
                    }
                },
                floatingActionButton = {
                    if (!useRail && isHome) {
                        var showFabMenu by remember { mutableStateOf(false) }
                        Box {
                            VeloraGradientFab(
                                onClick = { showFabMenu = true },
                                contentDescription = stringResource(R.string.fab_menu_open_cd),
                                icon = Icons.Rounded.Edit,
                                modifier = Modifier.testTag("home_new_entry_fab"),
                            )
                            DropdownMenu(
                                expanded = showFabMenu,
                                onDismissRequest = { showFabMenu = false },
                                properties = securePopupProperties(),
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.fab_menu_new_entry)) },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                    onClick = {
                                        showFabMenu = false
                                        navController.navigate(EditorRoute(entryId = null))
                                    },
                                    modifier = Modifier.testTag("fab_menu_new_entry"),
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.fab_menu_new_letter)) },
                                    leadingIcon = { Icon(Icons.Rounded.MailLock, contentDescription = null) },
                                    onClick = {
                                        showFabMenu = false
                                        navController.navigate(LetterComposerRoute)
                                    },
                                    modifier = Modifier.testTag("fab_menu_new_letter"),
                                )
                            }
                        }
                    }
                },
                bottomBar = {
                    if (!useRail && isTopLevel) {
                        Column {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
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
                                    label = {
                                        Text(
                                            text = stringResource(R.string.nav_timeline),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    colors = navItemColors,
                                    modifier = Modifier.testTag("nav_bar_timeline"),
                                )
                                NavigationBarItem(
                                    selected = isCalendar,
                                    onClick = { navigateTopLevel(CalendarRoute) },
                                    icon = {
                                        Icon(
                                            imageVector = if (isCalendar) Icons.Rounded.CalendarMonth else Icons.Outlined.CalendarMonth,
                                            contentDescription = null,
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(R.string.nav_calendar),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    colors = navItemColors,
                                    modifier = Modifier.testTag("nav_bar_calendar"),
                                )
                                NavigationBarItem(
                                    selected = isSearch,
                                    onClick = { navigateTopLevel(SearchRoute) },
                                    icon = {
                                        Icon(
                                            imageVector = if (isSearch) Icons.Rounded.Search else Icons.Outlined.Search,
                                            contentDescription = null,
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(R.string.nav_search),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    colors = navItemColors,
                                    modifier = Modifier.testTag("nav_bar_search"),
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
                                    label = {
                                        Text(
                                            text = stringResource(R.string.nav_settings),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    colors = navItemColors,
                                    modifier = Modifier.testTag("nav_bar_settings"),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                val enterFade = if (reducedMotion) EnterTransition.None else fadeIn(tween(180))
                val exitFade = if (reducedMotion) ExitTransition.None else fadeOut(tween(150))
                val activeRec = recordingState as? RecordingState.Active
                val showOngoingBanner = activeRec != null && !isRecorderSheetVisible
                val pendingRecovery = recoverableSession
                val showRecoveryBanner = pendingRecovery != null && activeRec == null
                Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    if (showOngoingBanner && activeRec != null) {
                        OngoingRecordingBanner(
                            elapsedMs = activeRec.elapsedMs,
                            isPaused = activeRec.isPaused,
                            isWarning = activeRec.isWarning,
                            onReturn = { showGlobalRecorderSheet = true },
                            onStop = {
                                VoiceRecordingService.sendAction(context, VoiceRecordingService.ACTION_STOP)
                            },
                        )
                    }
                    if (showRecoveryBanner && pendingRecovery != null) {
                        RecoverVoiceNoteBanner(
                            isBusy = isRecoveringAudio,
                            onAttach = {
                                if (!isRecoveringAudio) {
                                    isRecoveringAudio = true
                                    scope.launch {
                                        try {
                                            container.attachmentRepository.recoverVoiceNoteSession(pendingRecovery)
                                            recoverableSession = null
                                            snackbarHostState.showSnackbar(
                                                context.getString(R.string.media_recording_recovered_snackbar),
                                            )
                                        } catch (_: Exception) {
                                            snackbarHostState.showSnackbar(
                                                context.getString(R.string.media_recorder_join_failed),
                                            )
                                        } finally {
                                            isRecoveringAudio = false
                                        }
                                    }
                                }
                            },
                            onDiscard = {
                                if (!isRecoveringAudio) {
                                    isRecoveringAudio = true
                                    scope.launch {
                                        runCatching {
                                            container.attachmentRepository.discardVoiceNoteSession(
                                                pendingRecovery.sessionId,
                                            )
                                        }
                                        recoverableSession = null
                                        isRecoveringAudio = false
                                    }
                                }
                            },
                        )
                    }
                    NavHost(
                        navController = navController,
                        startDestination = HomeRoute,
                        enterTransition = { enterFade },
                        exitTransition = { exitFade },
                        popEnterTransition = { enterFade },
                        popExitTransition = { exitFade },
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    ) {
                    composable<HomeRoute> {
                        HomeScreen(
                            viewModel = homeViewModel,
                            isTwoPane = useRail,
                            photoColumns = photoColumns,
                            bitmapCache = container.mediaBitmapCache,
                            voiceNotePlayer = container.voiceNotePlayer,
                            onOpenPhotoViewer = { photos, index -> viewerState = photos to index },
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
                            listState = timelineListState,
                            onTagClick = ::openSearchWithTag,
                            onTogglePinEntry = ::togglePinWithFeedback,
                            onWriteWithPrompt = { promptText ->
                                navController.navigate(EditorRoute(entryId = null, initialPrompt = promptText))
                            },
                            onOpenInsights = {
                                navController.navigate(InsightsRoute())
                            },
                            onOpenPatterns = {
                                navController.navigate(InsightsRoute(openPatterns = true))
                            },
                            onOpenWeeklyReview = {
                                navController.navigate(WeeklyReviewRoute)
                            },
                            onExportEntry = { entryId ->
                                navController.navigate(ExportRoute(singleEntryId = entryId))
                            },
                            onToggleHiddenEntry = { entryId, hide ->
                                moveEntryVaultWithFeedback(entryId, hide, popBack = false)
                            },
                            onOpenBackupHealth = {
                                navController.navigate(BackupHealthRoute)
                            },
                            onOpenLetters = {
                                navController.navigate(LettersRoute)
                            },
                            onOpenYearReview = { year ->
                                navController.navigate(YearReviewRoute(year = year))
                            },
                            onTakeTour = {
                                navController.navigate(OnboardingTourRoute) {
                                    launchSingleTop = true
                                }
                            },
                        )
                    }

                    composable<CalendarRoute> {
                        CalendarScreen(
                            viewModel = calendarViewModel,
                            isExpanded = isExpanded,
                            isWideLayout = useRail,
                            photoColumns = photoColumns,
                            bitmapCache = container.mediaBitmapCache,
                            voiceNotePlayer = container.voiceNotePlayer,
                            onOpenPhotoViewer = { photos, index -> viewerState = photos to index },
                            onOpenEntry = { entryId ->
                                navController.navigate(DetailRoute(entryId = entryId))
                            },
                            onWriteForDay = { date ->
                                navController.navigate(EditorRoute(entryId = null, initialDateIso = date.toIsoString()))
                            },
                            onEditEntry = { entryId ->
                                navController.navigate(EditorRoute(entryId = entryId))
                            },
                            onDeleteEntry = { entryId ->
                                calendarViewModel.selectEntry(null)
                                deleteEntryWithUndo(entryId, popBackAfterDelete = false)
                            },
                            onTagClick = ::openSearchWithTag,
                            onTogglePinEntry = ::togglePinWithFeedback,
                            onExportEntry = { entryId ->
                                navController.navigate(ExportRoute(singleEntryId = entryId))
                            },
                            onToggleHiddenEntry = { entryId, hide ->
                                moveEntryVaultWithFeedback(entryId, hide, popBack = false)
                            },
                        )
                    }

                    composable<SearchRoute> {
                        SearchScreen(
                            viewModel = searchViewModel,
                            isTwoPane = useRail,
                            photoColumns = photoColumns,
                            bitmapCache = container.mediaBitmapCache,
                            voiceNotePlayer = container.voiceNotePlayer,
                            onOpenPhotoViewer = { photos, index -> viewerState = photos to index },
                            onOpenEntry = { entryId ->
                                navController.navigate(DetailRoute(entryId = entryId))
                            },
                            onEditEntry = { entryId ->
                                navController.navigate(EditorRoute(entryId = entryId))
                            },
                            onDeleteEntry = { entryId ->
                                searchViewModel.selectEntry(null)
                                deleteEntryWithUndo(entryId, popBackAfterDelete = false)
                            },
                            onManageTags = {
                                navController.navigate(TagsRoute)
                            },
                            onTagClick = ::openSearchWithTag,
                            onTogglePinEntry = ::togglePinWithFeedback,
                            onExportEntry = { entryId ->
                                navController.navigate(ExportRoute(singleEntryId = entryId))
                            },
                            onToggleHiddenEntry = { entryId, hide ->
                                moveEntryVaultWithFeedback(entryId, hide, popBack = false)
                            },
                        )
                    }

                    composable<TagsRoute> {
                        val tagsViewModel: TagsViewModel = viewModel(
                            factory = TagsViewModel.factory(container.journalRepository),
                        )
                        TagsScreen(
                            viewModel = tagsViewModel,
                            onBack = { navController.popBackStack() },
                            onTagClick = ::openSearchWithTag,
                            onShowMessage = ::showMessage,
                        )
                    }

                    composable<InsightsRoute> { entry ->
                        val route = entry.toRoute<InsightsRoute>()
                        val initialTab = when {
                            route.openYear -> InsightsTab.YEAR
                            route.openPatterns -> InsightsTab.PATTERNS
                            else -> InsightsTab.OVERVIEW
                        }
                        val insightsViewModel: InsightsViewModel = viewModel(
                            key = "insights_${route.openPatterns}_${route.openYear}",
                            factory = InsightsViewModel.Factory(
                                insightsRepository = container.insightsRepository,
                                settingsRepository = container.settingsRepository,
                                patternsRepository = container.patternsRepository,
                                yearRecapRepository = container.yearRecapRepository,
                                initialTab = initialTab,
                            ),
                        )
                        InsightsScreen(
                            viewModel = insightsViewModel,
                            isWideLayout = useRail,
                            onBack = { navController.popBackStack() },
                            onTagClick = ::openSearchWithTag,
                            onOpenDay = { date ->
                                calendarViewModel.selectDate(date)
                                navigateTopLevel(CalendarRoute)
                            },
                            onOpenYearReview = { year ->
                                navController.navigate(YearReviewRoute(year = year))
                            },
                            onOpenShareCard = { year ->
                                navController.navigate(YearRecapShareRoute(year = year))
                            },
                        )
                    }

                    composable<YearReviewRoute> { entry ->
                        val route = entry.toRoute<YearReviewRoute>()
                        val yearReviewViewModel: YearReviewViewModel = viewModel(
                            key = "year_review_${route.year}",
                            factory = YearReviewViewModel.Factory(
                                repository = container.yearRecapRepository,
                                year = route.year,
                            ),
                        )
                        YearReviewScreen(
                            viewModel = yearReviewViewModel,
                            onBack = { navController.popBackStack() },
                            onOpenShareCard = { year ->
                                navController.navigate(YearRecapShareRoute(year = year))
                            },
                        )
                    }

                    composable<YearRecapShareRoute> { entry ->
                        val route = entry.toRoute<YearRecapShareRoute>()
                        val shareViewModel: YearReviewViewModel = viewModel(
                            key = "year_share_${route.year}",
                            factory = YearReviewViewModel.Factory(
                                repository = container.yearRecapRepository,
                                year = route.year,
                            ),
                        )
                        val isLowRamDevice = remember(context) {
                            com.ayomidade.journal.android.perf.DevicePerformance.isLowRamDevice(context)
                        }
                        val effectiveLiteMode = settings.liteModeOverride ?: isLowRamDevice
                        YearRecapShareScreen(
                            viewModel = shareViewModel,
                            isWideLayout = useRail,
                            isLiteMode = effectiveLiteMode,
                            hasSeenShareNotice = settings.hasSeenRecapShareNotice,
                            onMarkShareNoticeSeen = {
                                scope.launch {
                                    container.settingsRepository.markRecapShareNoticeSeen()
                                }
                            },
                            onSetExternalPickerActive = { active ->
                                container.appLockManager.isExternalPickerActive = active
                            },
                            onShowMessage = ::showMessage,
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable<WeeklyReviewRoute> {
                        val weeklyReviewViewModel: WeeklyReviewViewModel = viewModel(
                            factory = WeeklyReviewViewModel.Factory(
                                patternsRepository = container.patternsRepository,
                                settingsRepository = container.settingsRepository,
                            ),
                        )
                        WeeklyReviewScreen(
                            viewModel = weeklyReviewViewModel,
                            onBack = { navController.popBackStack() },
                            onWriteWithPrompt = { promptText ->
                                navController.navigate(EditorRoute(entryId = null, initialPrompt = promptText))
                            },
                        )
                    }

                    composable<TemplatesRoute> {
                        val templatesViewModel: TemplatesViewModel = viewModel(
                            factory = TemplatesViewModel.Factory(container.templateRepository),
                        )
                        TemplatesScreen(
                            viewModel = templatesViewModel,
                            onBack = { navController.popBackStack() },
                            onShowMessage = ::showMessage,
                        )
                    }

                    composable<RemindersRoute> {
                        ReminderSettingsScreen(
                            settings = settings,
                            onBack = { navController.popBackStack() },
                            onSetWritingReminderEnabled = { enabled ->
                                updateAndRescheduleReminders {
                                    container.settingsRepository.setWritingReminderEnabled(enabled)
                                }
                            },
                            onSetWritingReminderTime = { hour, minute ->
                                updateAndRescheduleReminders {
                                    container.settingsRepository.setWritingReminderTime(hour, minute)
                                }
                            },
                            onSetWritingReminderDays = { days ->
                                updateAndRescheduleReminders {
                                    container.settingsRepository.setWritingReminderDays(days)
                                }
                            },
                            onSetBackupReminderEnabled = { enabled ->
                                updateAndRescheduleReminders {
                                    container.settingsRepository.setBackupReminderEnabled(enabled)
                                }
                            },
                            onOpeningExternalSettings = {
                                container.appLockManager.isExternalPickerActive = true
                            },
                            onSetLetterNotificationTime = { hour, minute ->
                                scope.launch {
                                    container.settingsRepository.setLetterNotificationTime(hour, minute)
                                    val updated = container.settingsRepository.settings.first()
                                    val dates = container.journalRepository.getPendingLetterOpenDatesOnce().toSortedSet()
                                    container.settingsRepository.updateCachedLetterOpenDates(dates)
                                    container.reminderScheduler.scheduleLetterAlarm(
                                        openDatesIso = dates,
                                        lastNotifiedDateIso = updated.lastLetterNotificationDateIso,
                                        hour = updated.letterNotificationHour,
                                        minute = updated.letterNotificationMinute,
                                    )
                                }
                            },
                            onSetWeeklyReviewNotificationEnabled = { enabled ->
                                updateAndRescheduleReminders {
                                    container.settingsRepository.setWeeklyReviewNotificationEnabled(enabled)
                                }
                            },
                            onSetWeeklyReviewNotificationTime = { hour, minute ->
                                updateAndRescheduleReminders {
                                    container.settingsRepository.setWeeklyReviewNotificationTime(hour, minute)
                                }
                            },
                            onSetYearRecapNotificationEnabled = { enabled ->
                                updateAndRescheduleReminders {
                                    container.settingsRepository.setYearRecapNotificationEnabled(enabled)
                                }
                            },
                            onSetYearRecapNotificationTime = { hour, minute ->
                                updateAndRescheduleReminders {
                                    container.settingsRepository.setYearRecapNotificationTime(hour, minute)
                                }
                            },
                            onSetShowNotificationPortrait = { show ->
                                scope.launch {
                                    container.settingsRepository.setShowNotificationPortrait(show)
                                }
                            },
                        )
                    }

                    composable<DetailRoute> { entry ->
                        val route = entry.toRoute<DetailRoute>()
                        val detailViewModel: EntryDetailViewModel = viewModel(
                            key = "detail_${route.entryId}",
                            factory = EntryDetailViewModel.factory(
                                entryId = route.entryId,
                                repository = container.journalRepository,
                                attachmentRepository = container.attachmentRepository,
                            ),
                        )
                        EntryDetailScreen(
                            viewModel = detailViewModel,
                            bitmapCache = container.mediaBitmapCache,
                            voiceNotePlayer = container.voiceNotePlayer,
                            photoColumns = photoColumns,
                            onOpenPhotoViewer = { photos, index -> viewerState = photos to index },
                            onBack = { navController.popBackStack() },
                            onEdit = { entryId ->
                                navController.navigate(
                                    EditorRoute(entryId = entryId, isVaultEntry = route.fromVault),
                                )
                            },
                            onDelete = { entryId ->
                                deleteEntryWithUndo(entryId, popBackAfterDelete = true)
                            },
                            onTagClick = if (route.fromVault) ({}) else ::openSearchWithTag,
                            onTogglePin = if (route.fromVault) null else ::togglePinWithFeedback,
                            onExport = { entryId ->
                                navController.navigate(ExportRoute(singleEntryId = entryId))
                            },
                            onToggleHidden = { entryId, hide ->
                                moveEntryVaultWithFeedback(entryId, hide, popBack = true)
                            },
                            isVaultUnlocked = vaultUnlocked,
                            onVaultLocked = { navController.popBackStack() },
                        )
                    }

                    composable<EditorRoute> { entry ->
                        val route = entry.toRoute<EditorRoute>()
                        val initialDate = CalendarDate.parseOrNull(route.initialDateIso)
                        val editorViewModel: EditorViewModel = viewModel(
                            key = "editor_${route.entryId ?: "new"}_${route.isVaultEntry}_${route.initialDateIso.orEmpty()}_${route.initialPrompt.hashCode()}",
                            factory = EditorViewModel.factory(
                                entryId = route.entryId,
                                initialDate = initialDate,
                                repository = container.journalRepository,
                                attachmentRepository = container.attachmentRepository,
                                mediaStore = container.mediaStore,
                                applicationScope = container.applicationScope,
                                initialPrompt = route.initialPrompt,
                                templateRepository = container.templateRepository,
                                isVaultEntry = route.isVaultEntry,
                            ),
                        )
                        EditorScreen(
                            viewModel = editorViewModel,
                            bitmapCache = container.mediaBitmapCache,
                            mediaStore = container.mediaStore,
                            voiceNotePlayer = container.voiceNotePlayer,
                            voiceRecorderController = container.voiceRecorderController,
                            appLockManager = container.appLockManager,
                            photoColumns = photoColumns,
                            onOpenPhotoViewer = { photos, index -> viewerState = photos to index },
                            onRemoveAttachment = ::removeAttachmentWithUndo,
                            onShowMessage = ::showMessage,
                            onClose = { draftSaved ->
                                navController.popBackStack()
                                if (draftSaved) {
                                    showMessage(R.string.draft_saved_snackbar)
                                }
                            },
                            onSaved = { savedId ->
                                searchViewModel.refreshIfActive()
                                if (useRail && !route.isVaultEntry) {
                                    homeViewModel.selectEntry(savedId)
                                }
                                navController.popBackStack()
                                showMessage(R.string.entry_saved_snackbar)
                            },
                            onEmptySaveAttempt = {
                                showMessage(R.string.editor_empty_save_hint)
                            },
                            onDeleteExisting = { entryId ->
                                if (route.isVaultEntry) {
                                    navController.popBackStack(VaultRoute, inclusive = false)
                                } else {
                                    navController.popBackStack(HomeRoute, inclusive = false)
                                }
                                deleteEntryWithUndo(entryId, popBackAfterDelete = false)
                            },
                            onTogglePinExisting = if (route.isVaultEntry) null else ::togglePinWithFeedback,
                            onManageTemplates = { navController.navigate(TemplatesRoute) },
                            onToggleHiddenExisting = { entryId, hide ->
                                if (hide) {
                                    moveEntryVaultWithFeedback(entryId, true, popBack = false)
                                    if (vaultState !is VaultState.NotConfigured) {
                                        navController.popBackStack(HomeRoute, inclusive = false)
                                    }
                                } else {
                                    moveEntryVaultWithFeedback(entryId, false, popBack = false)
                                    if (route.isVaultEntry) {
                                        navController.popBackStack(VaultRoute, inclusive = false)
                                    }
                                }
                            },
                            isVaultUnlocked = vaultUnlocked,
                            onVaultLocked = { navController.popBackStack() },
                        )
                    }

                    composable<SettingsRoute> {
                        val isLowRamDevice = remember(context) {
                            com.ayomidade.journal.android.perf.DevicePerformance.isLowRamDevice(context)
                        }
                        val effectiveLiteMode = settings.liteModeOverride ?: isLowRamDevice
                        SettingsScreen(
                            settings = settings,
                            currentEntryCount = entryCount,
                            attachmentCount = storageStats.attachmentCount,
                            usedMediaBytes = storageStats.totalBytes,
                            freeSpaceBytes = freeSpaceBytes,
                            audioCount = storageStats.audioCount,
                            audioBytes = storageStats.audioBytes,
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
                            onDeleteSafetySnapshot = backupViewModel::promptDeleteSnapshot,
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
                            onSelectWeekStart = { weekStart ->
                                scope.launch {
                                    container.settingsRepository.setWeekStart(weekStart)
                                }
                            },
                            onOpenTags = { navController.navigate(TagsRoute) },
                            onOpenInsights = { navController.navigate(InsightsRoute()) },
                            onOpenReminders = { navController.navigate(RemindersRoute) },
                            onOpenTemplates = { navController.navigate(TemplatesRoute) },
                            onToggleShowPromptOfTheDay = { show ->
                                scope.launch {
                                    container.settingsRepository.setShowPromptOfTheDay(show)
                                }
                            },
                            onToggleShowOnThisDay = { show ->
                                scope.launch {
                                    container.settingsRepository.setShowOnThisDay(show)
                                }
                            },
                            onToggleShowStreaks = { show ->
                                scope.launch {
                                    container.settingsRepository.setShowStreaks(show)
                                }
                            },
                            isVaultConfigured = isVaultConfigured,
                            hasPendingHiddenEntries = hiddenCount > 0,
                            onOpenVault = { navController.navigate(VaultRoute) },
                            onOpenExport = { navController.navigate(ExportRoute()) },
                            onOpenAbout = { navController.navigate(AboutRoute) },
                            onOpenLicenses = { navController.navigate(LicensesRoute) },
                            backupHealth = backupHealth,
                            onOpenBackupHealth = { navController.navigate(BackupHealthRoute) },
                            onOpenAutoBackup = { navController.navigate(AutoBackupRoute) },
                            onOpenPrivacyProof = { navController.navigate(PrivacyProofRoute) },
                            onTogglePatternsEnabled = { enabled ->
                                scope.launch {
                                    container.settingsRepository.setPatternsEnabled(enabled)
                                }
                            },
                            onToggleWeeklyReviewEnabled = { enabled ->
                                scope.launch {
                                    container.settingsRepository.setWeeklyReviewEnabled(enabled)
                                }
                            },
                            onOpenWeeklyReview = { navController.navigate(WeeklyReviewRoute) },
                            onSelectAppLanguage = { language ->
                                scope.launch {
                                    container.settingsRepository.setAppLanguage(language)
                                    com.ayomidade.journal.android.i18n.LanguageManager.applyLanguage(context, language)
                                }
                            },
                            effectiveLiteMode = effectiveLiteMode,
                            isLowRamDevice = isLowRamDevice,
                            onToggleLiteMode = { enabled ->
                                scope.launch {
                                    container.settingsRepository.setLiteModeOverride(enabled)
                                }
                            },
                            hasCustomProfilePicture = hasCustomProfilePicture,
                            onUseDefaultProfilePicture = {
                                if (hasCustomProfilePicture) {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            container.profilePictureStore.remove()
                                        }
                                        container.settingsRepository.setProfilePictureMetadata(null, 0L)
                                        showMessage(R.string.settings_your_picture_removed_snackbar)
                                    }
                                }
                            },
                            onChooseProfilePicture = {
                                container.appLockManager.isExternalPickerActive = true
                                profilePhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            onRemoveProfilePicture = {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        container.profilePictureStore.remove()
                                    }
                                    container.settingsRepository.setProfilePictureMetadata(null, 0L)
                                    showMessage(R.string.settings_your_picture_removed_snackbar)
                                }
                            },
                            onAddPictureShortcut = {
                                scope.launch {
                                    val shortcutBitmap = withContext(Dispatchers.IO) {
                                        container.profilePictureStore.decodeFreshBitmapOrNull()
                                            ?: DefaultAvatar.renderDefaultMarkBitmap(
                                                context,
                                                ProfilePictureProcessor.OUTPUT_SIZE_PX,
                                            )
                                    }
                                    if (shortcutBitmap == null) {
                                        showMessage(R.string.settings_your_picture_shortcut_unsupported)
                                        return@launch
                                    }
                                    val result = ProfilePictureShortcut.requestPin(
                                        context = context,
                                        sourceBitmap = shortcutBitmap,
                                        label = context.getString(R.string.shortcut_label_velora),
                                    )
                                    when (result) {
                                        ShortcutPinResult.Requested ->
                                            showMessage(R.string.settings_your_picture_shortcut_added)
                                        ShortcutPinResult.Unsupported ->
                                            showMessage(R.string.settings_your_picture_shortcut_unsupported)
                                    }
                                }
                            },
                            onTakeTour = {
                                navController.navigate(OnboardingTourRoute) {
                                    launchSingleTop = true
                                }
                            },
                        )
                    }

                    composable<ChangePinRoute> {
                        ChangePinScreen(
                            onVerifyCurrentPin = container.appLockManager::verifyPinForSensitiveAction,
                            onSaveNewPin = container.appLockManager::changePin,
                            onCheckMatchesOtherPin = container.privateVaultManager::matchesVaultPin,
                            matchesOtherPinErrorRes = R.string.change_pin_matches_vault_error,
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

                    composable<VaultRoute> {
                        val vaultViewModel: VaultViewModel = viewModel(
                            factory = VaultViewModel.factory(
                                vaultManager = container.privateVaultManager,
                                journalRepository = container.journalRepository,
                                attachmentRepository = container.attachmentRepository,
                            ),
                        )
                        VaultScreen(
                            viewModel = vaultViewModel,
                            onMatchesMainPin = container.appLockManager::verifyCurrentPin,
                            onVerifyMainPinForWipe = container.appLockManager::verifyPinForSensitiveAction,
                            onGetMainLockoutRemainingMs = container.appLockManager::currentLockoutRemainingMs,
                            onBack = { navController.popBackStack() },
                            onOpenEntry = { entryId ->
                                navController.navigate(DetailRoute(entryId = entryId, fromVault = true))
                            },
                            onNewVaultEntry = {
                                navController.navigate(EditorRoute(entryId = null, isVaultEntry = true))
                            },
                            onRestoreFromBackup = {
                                backupViewModel.startRestore(isFreshInstall = false)
                            },
                            onShowMessage = ::showMessage,
                        )
                    }

                    composable<ExportRoute> { entry ->
                        val route = entry.toRoute<ExportRoute>()
                        val exportViewModel: ExportViewModel = viewModel(
                            key = "export_${route.singleEntryId ?: "all"}",
                            factory = ExportViewModel.factory(
                                singleEntryId = route.singleEntryId,
                                journalRepository = container.journalRepository,
                                exportManager = container.exportManager,
                            ),
                        )
                        ExportScreen(
                            viewModel = exportViewModel,
                            vaultUnlocked = vaultUnlocked,
                            hasHiddenEntries = hiddenCount > 0,
                            biometricAvailable = settings.biometricEnabled &&
                                biometricAvailability == BiometricAvailability.AVAILABLE,
                            onVerifyMainPin = container.appLockManager::verifyPinForSensitiveAction,
                            onGetMainLockoutRemainingMs = container.appLockManager::currentLockoutRemainingMs,
                            onRequestBiometricExport = onRequestBiometricExport,
                            onSetExternalPickerActive = { active ->
                                container.appLockManager.isExternalPickerActive = active
                            },
                            onBackupNow = backupViewModel::startExport,
                            onBack = { navController.popBackStack() },
                            onExportFinished = { count, skippedSealedLetters ->
                                navController.popBackStack()
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    val message = when {
                                        skippedSealedLetters == 1 -> context.getString(
                                            R.string.export_done_with_skipped_letters,
                                            count,
                                            skippedSealedLetters,
                                        )
                                        skippedSealedLetters > 1 -> context.getString(
                                            R.string.export_done_with_skipped_letters_plural,
                                            count,
                                            skippedSealedLetters,
                                        )
                                        else -> context.getString(R.string.export_success_snackbar, count)
                                    }
                                    snackbarHostState.showSnackbar(
                                        message = message,
                                        duration = SnackbarDuration.Short,
                                    )
                                }
                            },
                            onExportCancelled = {
                                showMessage(R.string.export_cancelled_snackbar)
                            },
                        )
                    }

                    composable<AboutRoute> {
                        AboutScreen(
                            onBack = { navController.popBackStack() },
                            onOpenLicenses = { navController.navigate(LicensesRoute) },
                        )
                    }

                    composable<LicensesRoute> {
                        LicensesScreen(
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable<BackupHealthRoute> {
                        val healthViewModel: BackupHealthViewModel = viewModel(
                            factory = BackupHealthViewModel.factory(
                                destinationRepository = container.backupDestinationRepository,
                                destinationManager = container.backupDestinationManager,
                                backupManager = container.backupManager,
                                settingsRepository = container.settingsRepository,
                                passphraseStore = container.backupPassphraseStore,
                            ),
                        )
                        BackupHealthScreen(
                            viewModel = healthViewModel,
                            appLockManager = container.appLockManager,
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable<AutoBackupRoute> {
                        val hasRememberedPassphrase by container.backupPassphraseStore.hasSavedPassphrase
                            .collectAsStateWithLifecycle()
                        AutoBackupScreen(
                            settings = settings,
                            hasDestinations = backupDestinations.isNotEmpty(),
                            hasRememberedPassphrase = hasRememberedPassphrase,
                            onToggleEnabled = { enabled ->
                                updateAndSyncAutoBackup {
                                    container.settingsRepository.setAutoBackupEnabled(enabled)
                                }
                            },
                            onSelectFrequency = { frequency ->
                                updateAndSyncAutoBackup {
                                    container.settingsRepository.setAutoBackupFrequency(frequency)
                                }
                            },
                            onChangeEntryInterval = { interval ->
                                updateAndSyncAutoBackup {
                                    container.settingsRepository.setAutoBackupEntryInterval(interval)
                                }
                            },
                            onToggleRequiresCharging = { requiresCharging ->
                                updateAndSyncAutoBackup {
                                    container.settingsRepository.setAutoBackupRequiresCharging(requiresCharging)
                                }
                            },
                            onSaveRememberedPassphrase = { chars ->
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        try {
                                            container.backupPassphraseStore.savePassphrase(chars)
                                        } finally {
                                            chars.fill('\u0000')
                                        }
                                    }
                                }
                            },
                            onClearRememberedPassphrase = {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        container.backupPassphraseStore.clearPassphrase()
                                    }
                                }
                            },
                            onOpenBackupHealth = {
                                navController.navigate(BackupHealthRoute) {
                                    launchSingleTop = true
                                }
                            },
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable<PrivacyProofRoute> {
                        PrivacyProofScreen(
                            allowScreenshots = settings.allowScreenshots,
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable<LettersRoute> {
                        val lettersViewModel: LettersViewModel = viewModel(
                            factory = LettersViewModel.factory(
                                repository = container.journalRepository,
                                settingsRepository = container.settingsRepository,
                            ),
                        )
                        LettersScreen(
                            viewModel = lettersViewModel,
                            onBack = { navController.popBackStack() },
                            onWriteLetter = {
                                navController.navigate(LetterComposerRoute)
                            },
                            onOpenReadyLetter = { entryId, openedEarly ->
                                navController.navigate(
                                    LetterOpeningRoute(entryId = entryId, openedEarly = openedEarly),
                                )
                            },
                            onOpenOpenedLetter = { entryId ->
                                navController.navigate(DetailRoute(entryId = entryId))
                            },
                        )
                    }

                    composable<LetterComposerRoute> {
                        val composerViewModel: LetterComposerViewModel = viewModel(
                            factory = LetterComposerViewModel.factory(
                                repository = container.journalRepository,
                                attachmentRepository = container.attachmentRepository,
                                settingsRepository = container.settingsRepository,
                                mediaStore = container.mediaStore,
                                applicationScope = container.applicationScope,
                            ),
                        )
                        LetterComposerScreen(
                            viewModel = composerViewModel,
                            bitmapCache = container.mediaBitmapCache,
                            mediaStore = container.mediaStore,
                            voiceNotePlayer = container.voiceNotePlayer,
                            voiceRecorderController = container.voiceRecorderController,
                            appLockManager = container.appLockManager,
                            photoColumns = photoColumns,
                            onOpenPhotoViewer = { photos, index -> viewerState = photos to index },
                            onRemoveAttachment = ::removeAttachmentWithUndo,
                            onShowMessage = ::showMessage,
                            onSealedFinished = { openDate ->
                                navController.popBackStack()
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    snackbarHostState.showSnackbar(
                                        message = context.getString(
                                            R.string.letter_composer_sealed_snackbar,
                                            openDate.formatMedium(),
                                        ),
                                        duration = SnackbarDuration.Short,
                                    )
                                }
                            },
                            onClose = { navController.popBackStack() },
                        )
                    }

                    composable<LetterOpeningRoute> { entry ->
                        val route = entry.toRoute<LetterOpeningRoute>()
                        val openingViewModel: LetterOpeningViewModel = viewModel(
                            key = "letter_opening_${route.entryId}_${route.openedEarly}",
                            factory = LetterOpeningViewModel.factory(
                                entryId = route.entryId,
                                openedEarly = route.openedEarly,
                                repository = container.journalRepository,
                                attachmentRepository = container.attachmentRepository,
                                settingsRepository = container.settingsRepository,
                            ),
                        )
                        LetterOpeningScreen(
                            viewModel = openingViewModel,
                            bitmapCache = container.mediaBitmapCache,
                            voiceNotePlayer = container.voiceNotePlayer,
                            photoColumns = photoColumns,
                            onOpenPhotoViewer = { photos, index -> viewerState = photos to index },
                            onWriteReply = { initialPrompt ->
                                navController.navigate(
                                    EditorRoute(entryId = null, initialPrompt = initialPrompt),
                                )
                            },
                            onWriteNewLetter = {
                                navController.navigate(LetterComposerRoute)
                            },
                            onDone = {
                                navController.popBackStack()
                            },
                        )
                    }

                    composable<OnboardingTourRoute> {
                        OnboardingTourScreen(
                            onSkip = {
                                scope.launch {
                                    container.settingsRepository.markTourCompletedOrSkipped()
                                    navController.popBackStack()
                                }
                            },
                            onFinishWriteFirstEntry = {
                                scope.launch {
                                    container.settingsRepository.markTourCompletedOrSkipped()
                                    navController.popBackStack()
                                    navController.navigate(EditorRoute(entryId = null)) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onOpenBackupHealth = {
                                navController.navigate(BackupHealthRoute) {
                                    launchSingleTop = true
                                }
                            },
                            onOpenPrivacyProof = {
                                navController.navigate(PrivacyProofRoute) {
                                    launchSingleTop = true
                                }
                            },
                        )
                    }
                }
            }
        }
        }

        // Handle recording completions/errors when no recorder sheet is open (e.g. stopped from notification,
        // hit 60-minute cap, or low-space stop while locked/in background).
        LaunchedEffect(recordingState, isRecorderSheetVisible) {
            if (isRecorderSheetVisible) return@LaunchedEffect
            when (val current = recordingState) {
                is RecordingState.Completed -> {
                    container.voiceRecorderController.consumeResult()
                    val msgRes = when {
                        current.lowSpaceStopped -> R.string.media_recorder_saved_low_space
                        current.reachedLimit -> R.string.media_recorder_saved_limit
                        current.wasInterrupted -> R.string.media_recorder_saved_interrupted
                        else -> null
                    }
                    container.applicationScope.launch {
                        try {
                            container.attachmentRepository.addVoiceNoteFromTempFile(
                                entryId = current.targetEntryId,
                                tempFile = current.file,
                                durationMs = current.durationMs,
                                isVaultNew = current.isVaultNew,
                                draftKeyOverride = current.targetDraftKey,
                            )
                            if (msgRes != null) {
                                snackbarHostState.showSnackbar(context.getString(msgRes))
                            }
                        } catch (_: Exception) {
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.media_recorder_error),
                            )
                        }
                    }
                }
                is RecordingState.JoinFailed -> {
                    container.voiceRecorderController.consumeResult()
                    recoverableSession = withContext(Dispatchers.IO) {
                        runCatching {
                            container.mediaStore.audioSegmentStore.readState(current.sessionId)
                        }.getOrNull()
                    }
                    snackbarHostState.showSnackbar(context.getString(R.string.media_recorder_join_failed))
                }
                is RecordingState.Error -> {
                    container.voiceRecorderController.consumeResult()
                    snackbarHostState.showSnackbar(
                        context.getString(
                            if (current.isLowSpace) R.string.media_low_space else R.string.media_recorder_error,
                        ),
                    )
                }
                else -> Unit
            }
        }

        var lastRecTargetEntryId by remember { mutableStateOf<Long?>(null) }
        var lastRecTargetDraftKey by remember { mutableStateOf(Draft.NEW_ENTRY_KEY) }
        var lastRecTargetIsVault by remember { mutableStateOf(false) }
        LaunchedEffect(recordingState) {
            when (val current = recordingState) {
                is RecordingState.Active -> {
                    lastRecTargetEntryId = current.targetEntryId
                    lastRecTargetDraftKey = current.targetDraftKey
                    lastRecTargetIsVault = current.isVaultNew
                }
                is RecordingState.Completed -> {
                    lastRecTargetEntryId = current.targetEntryId
                    lastRecTargetDraftKey = current.targetDraftKey
                    lastRecTargetIsVault = current.isVaultNew
                }
                else -> Unit
            }
        }

        if (showGlobalRecorderSheet) {
            VoiceRecorderSheet(
                controller = container.voiceRecorderController,
                targetEntryId = lastRecTargetEntryId,
                targetDraftKey = lastRecTargetDraftKey,
                isVaultNew = lastRecTargetIsVault,
                onCompleted = { file, durationMs, wasInterrupted, reachedLimit, lowSpaceStopped ->
                    showGlobalRecorderSheet = false
                    val targetEntryId = lastRecTargetEntryId
                    val targetDraftKey = lastRecTargetDraftKey
                    val isVault = lastRecTargetIsVault
                    val msgRes = when {
                        lowSpaceStopped -> R.string.media_recorder_saved_low_space
                        reachedLimit -> R.string.media_recorder_saved_limit
                        wasInterrupted -> R.string.media_recorder_saved_interrupted
                        else -> null
                    }
                    container.applicationScope.launch {
                        try {
                            container.attachmentRepository.addVoiceNoteFromTempFile(
                                entryId = targetEntryId,
                                tempFile = file,
                                durationMs = durationMs,
                                isVaultNew = isVault,
                                draftKeyOverride = targetDraftKey,
                            )
                            if (msgRes != null) {
                                snackbarHostState.showSnackbar(context.getString(msgRes))
                            }
                        } catch (_: Exception) {
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.media_recorder_error),
                            )
                        }
                    }
                },
                onError = { isLowSpace ->
                    showGlobalRecorderSheet = false
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            context.getString(
                                if (isLowSpace) R.string.media_low_space else R.string.media_recorder_error,
                            ),
                        )
                    }
                },
                onJoinFailed = { sessionId ->
                    showGlobalRecorderSheet = false
                    scope.launch {
                        recoverableSession = withContext(Dispatchers.IO) {
                            runCatching {
                                container.mediaStore.audioSegmentStore.readState(sessionId)
                            }.getOrNull()
                        }
                        snackbarHostState.showSnackbar(context.getString(R.string.media_recorder_join_failed))
                    }
                },
                onDismiss = { showGlobalRecorderSheet = false },
            )
        }

        val activeViewer = viewerState
        if (activeViewer != null) {
            val (photos, initialIndex) = activeViewer
            PhotoViewerScreen(
                photos = photos,
                initialIndex = initialIndex,
                bitmapCache = container.mediaBitmapCache,
                onDeletePhoto = { deleted ->
                    val deletedIdx = photos.indexOfFirst { it.id == deleted.id }
                    val remaining = photos.filterNot { it.id == deleted.id }
                    viewerState = if (remaining.isEmpty()) {
                        null
                    } else {
                        val nextIdx = if (deletedIdx >= 0) deletedIdx.coerceAtMost(remaining.lastIndex) else 0
                        remaining to nextIdx
                    }
                    removeAttachmentWithUndo(deleted)
                },
                onClose = { viewerState = null },
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding(),
            )
        }

        val cropSource = pendingCropBitmap
        if (cropSource != null) {
            ProfilePictureCropScreen(
                sourceBitmap = cropSource,
                isSaving = isSavingCrop,
                errorMessageRes = cropErrorRes,
                onCancel = {
                    if (!isSavingCrop) {
                        pendingCropBitmap = null
                        cropErrorRes = null
                    }
                },
                onSave = { panXFraction, panYFraction, zoom ->
                    if (!isSavingCrop) {
                        isSavingCrop = true
                        cropErrorRes = null
                        scope.launch {
                            val saved = withContext(Dispatchers.IO) {
                                runCatching {
                                    val cropped = ProfilePictureProcessor.cropToSquare256(
                                        source = cropSource,
                                        panXFraction = panXFraction,
                                        panYFraction = panYFraction,
                                        zoom = zoom,
                                    )
                                    val meta = container.profilePictureStore.save(
                                        bytes = cropped.bytes,
                                        updateMemoryCache = true,
                                    )
                                    meta
                                }.getOrNull()
                            }
                            isSavingCrop = false
                            if (saved == null) {
                                cropErrorRes = R.string.settings_your_picture_unreadable_error
                            } else {
                                container.settingsRepository.setProfilePictureMetadata(
                                    sha256 = saved.sha256,
                                    updatedAt = saved.updatedAt,
                                )
                                pendingCropBitmap = null
                                cropErrorRes = null
                                showMessage(R.string.settings_your_picture_saved_snackbar)
                            }
                        }
                    }
                },
            )
        }
    }
}

