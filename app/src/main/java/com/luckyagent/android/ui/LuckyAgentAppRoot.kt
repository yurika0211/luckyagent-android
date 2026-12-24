package com.luckyagent.android.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.luckyagent.android.BuildConfig
import com.luckyagent.android.data.settings.AppearanceStore
import com.luckyagent.android.perf.PerfFrameTracker
import com.luckyagent.android.perf.PerfProbe
import com.luckyagent.android.ui.components.CloverVectorMark
import com.luckyagent.android.ui.components.CloverWallpaperBackdrop
import com.luckyagent.android.ui.components.EmptyState
import com.luckyagent.android.ui.components.LocalContentHorizontalInsets
import com.luckyagent.android.ui.components.LocalHasWallpaper
import com.luckyagent.android.ui.components.LocalOpenNavigationDrawer
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.cloverImageOutline
import com.luckyagent.android.ui.components.rememberAppearanceFile
import com.luckyagent.android.ui.components.rememberCloverHaptics
import com.luckyagent.android.ui.screens.ChatScreen
import com.luckyagent.android.ui.screens.FirstConnectionScreen
import com.luckyagent.android.ui.screens.FlutterPairing
import com.luckyagent.android.ui.screens.FlutterTaskHost
import com.luckyagent.android.ui.screens.LocalFlutterPresentation
import com.luckyagent.android.ui.screens.ShellTrial
import com.luckyagent.android.ui.screens.WorkspaceScreen
import com.luckyagent.android.ui.screens.appDestinationTitle
import com.luckyagent.android.ui.screens.computerNavDestinations
import com.luckyagent.android.ui.screens.decodeQrUri
import com.luckyagent.android.ui.screens.flutterPresentation
import com.luckyagent.android.ui.screens.needsConnectionSetup
import com.luckyagent.android.ui.theme.CloverColors
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.tabularDigits
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val AppNavRailWidth = 88.dp
/** Minimum comfortable width reserved for primary chat/content when side panes are fixed. */
internal val MinMainContentWidth = 420.dp

internal data class NavSpec(
    val dest: AppDestination,
    val label: String,
    val outlinedIcon: ImageVector,
    val filledIcon: ImageVector,
)

internal fun navDestinationIcon(spec: NavSpec, selected: Boolean): ImageVector =
    if (selected) spec.filledIcon else spec.outlinedIcon

internal val navItems = listOf(
    NavSpec(AppDestination.Chat, appDestinationTitle(AppDestination.Chat), Icons.Outlined.ChatBubbleOutline, Icons.Filled.ChatBubble),
    NavSpec(AppDestination.Cron, appDestinationTitle(AppDestination.Cron), Icons.Outlined.Schedule, Icons.Filled.Schedule),
    NavSpec(AppDestination.Gateways, appDestinationTitle(AppDestination.Gateways), Icons.Outlined.Hub, Icons.Filled.Hub),
    NavSpec(AppDestination.Plugins, appDestinationTitle(AppDestination.Plugins), Icons.Outlined.Widgets, Icons.Filled.Widgets),
    NavSpec(AppDestination.Skills, appDestinationTitle(AppDestination.Skills), Icons.Outlined.Extension, Icons.Filled.Extension),
    NavSpec(AppDestination.RuntimeConfig, appDestinationTitle(AppDestination.RuntimeConfig), Icons.Outlined.Code, Icons.Filled.Code),
    NavSpec(AppDestination.Settings, appDestinationTitle(AppDestination.Settings), Icons.Outlined.Settings, Icons.Filled.Settings),
)

private fun nav(dest: AppDestination) = navItems.first { it.dest == dest }

/**
 * Phone home is chat. Progress, traces, memory, and the background board grow
 * out of the current session card. Host controls — including the server config —
 * stay under one computer, not beside chat.
 */
private val computerNavItems = computerNavDestinations.map(::nav)

/** Returns a badge color when a page has a notable status, or null when things look normal. */
private fun badgeColor(dest: AppDestination, state: AppUiState, colors: CloverColors): Color? = when (dest) {
    AppDestination.Chat -> when {
        state.socketState == com.luckyagent.android.data.api.SocketState.Idle ||
            state.socketState == com.luckyagent.android.data.api.SocketState.Closed -> colors.danger
        state.socketState == com.luckyagent.android.data.api.SocketState.Reconnecting -> colors.warning
        else -> null
    }
    AppDestination.Gateways -> when {
        state.gatewaysError != null -> colors.danger
        state.gateways.isNotEmpty() && state.gateways.none { it.running } -> colors.warning
        else -> null
    }
    AppDestination.Cron -> when {
        state.cronError != null -> colors.danger
        else -> null
    }
    AppDestination.Settings -> when {
        state.healthOk == false -> colors.danger
        else -> null
    }
    AppDestination.Plugins -> when {
        state.pluginManager.loadError != null || state.pluginManager.operationError != null -> colors.danger
        state.pluginManager.restartRequired || state.pluginManager.plugins.any { !it.error.isNullOrBlank() } -> colors.warning
        else -> null
    }
    else -> null
}

internal fun isCompactNavigationOpen(
    useRail: Boolean,
    setupRequired: Boolean,
    destination: AppDestination,
    pagerPage: Int,
): Boolean = !useRail && !setupRequired && destination != AppDestination.Chat && pagerPage == 0

/** Every page except chat and device settings reads from the connected computer. */
private fun AppDestination.readsFromComputer(): Boolean =
    this != AppDestination.Chat && this != AppDestination.Settings

@Composable
private fun StandaloneComputerPage(dest: AppDestination, vm: AppViewModel) {
    val title = appDestinationTitle(dest)
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(eyebrow = "这台电脑", title = title, subtitle = "现在是独立聊天，不连电脑")
        EmptyState(
            title = "独立聊天模式下看不到$title",
            body = "${title}从已连接的电脑读取。切回电脑模式后会自动读取；两种模式的设置互不覆盖。",
            modifier = Modifier
                .windowInsetsPadding(LocalContentHorizontalInsets.current)
                .padding(16.dp)
                .navigationBarsPadding(),
            actionLabel = "切回电脑模式",
            onAction = {
                vm.useRuntimeConnection()
                // The mode switch is synchronous, so navigating again starts this page's read.
                vm.navigate(dest)
            },
            centered = true,
        )
    }
}

@Composable
fun LuckyAgentAppRoot(vm: AppViewModel) {
    val state by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val trial = remember(context) { ShellTrial(context.applicationContext) }
    val wallpaper = state.settings.chatBackgroundFile
        .takeIf { it == AppearanceStore.BACKGROUND_FILE }
        ?.let { AppearanceStore.file(context, it).isFile } == true
    CompositionLocalProvider(LocalFlutterPresentation provides state.settings.flutterPresentation(wallpaper)) {
        LuckyAgentLayout(vm, state, trial)
    }
}

@Composable
private fun LuckyAgentLayout(vm: AppViewModel, state: AppUiState, trial: ShellTrial) {
    val navigationPager = rememberPagerState(initialPage = 1, pageCount = { 2 })
    val compactNavigationDiagnosticsEnabled = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 700
    SideEffect {
        if (state.performanceDiagnosticsActive && compactNavigationDiagnosticsEnabled && navigationPager.isScrollInProgress) {
            PerfProbe.shared.bumpCounter("scroll.navigation_pager_recompositions")
        }
    }
    LaunchedEffect(state.performanceDiagnosticsActive, navigationPager) {
        if (!state.performanceDiagnosticsActive || !compactNavigationDiagnosticsEnabled) return@LaunchedEffect
        snapshotFlow { navigationPager.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (!scrolling) return@collect
                val tracker = PerfFrameTracker(
                    section = "scroll.navigation_pager",
                    extraAttributes = mapOf("pager" to "navigation"),
                    counterName = "scroll.navigation_pager_recompositions",
                )
                tracker.begin()
                while (navigationPager.isScrollInProgress) {
                    withFrameNanos { frameNanos -> tracker.frame(frameNanos) }
                }
                tracker.end()
            }
    }
    val scope = rememberCoroutineScope()
    val openNavigation: () -> Unit = remember(navigationPager, scope) {
        { scope.launch { navigationPager.animateScrollToPage(0) }; Unit }
    }
    val setupRequired = needsConnectionSetup(state.settings, state.computerLink)
    val guard = remember { NavigationGuard() }

    // Chat owns a continuous navigation/chat/sessions pager on compact layouts.
    // Other destinations reuse the same full-page navigation beside their content.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val breakpoints = resolveLayoutBreakpoints(
            windowWidthDp = maxWidth.value,
            railWidthDp = AppNavRailWidth.value,
            minMainWidthDp = MinMainContentWidth.value,
        )
        val useRail = breakpoints.useRail
        val navigationOpen = isCompactNavigationOpen(
            useRail = useRail,
            setupRequired = setupRequired,
            destination = state.destination,
            pagerPage = navigationPager.currentPage,
        )
        var drawerBackProgress by remember { mutableFloatStateOf(0f) }
        var screenBackProgress by remember { mutableFloatStateOf(0f) }

        LaunchedEffect(useRail) {
            if (useRail && navigationPager.currentPage != 1) {
                navigationPager.scrollToPage(1)
            }
        }
        LaunchedEffect(state.destination, navigationOpen) {
            if (!navigationOpen) drawerBackProgress = 0f
        }
        LaunchedEffect(state.destination, state.selectedTaskId, state.selectedBackgroundTaskId) {
            screenBackProgress = 0f
        }

        PredictiveBackHandler(enabled = navigationOpen) { progress ->
            try {
                progress.collect { event ->
                    drawerBackProgress = event.progress
                }
                scope.launch { navigationPager.animateScrollToPage(1) }
            } finally {
                drawerBackProgress = 0f
            }
        }
        PredictiveBackHandler(
            enabled = !setupRequired && !navigationOpen && canHandleSystemBack(
                destination = state.destination,
                selectedTaskId = state.selectedTaskId,
                selectedBackgroundTaskId = state.selectedBackgroundTaskId,
            ),
        ) { progress ->
            try {
                progress.collect { event ->
                    screenBackProgress = event.progress
                }
                vm.handleSystemBack()
            } finally {
                screenBackProgress = 0f
            }
        }

        AppScaffold(
            guard = guard,
            state = state,
            vm = vm,
            trial = trial,
            useRail = useRail,
            sessionPaneMode = breakpoints.sessionPaneMode,
            setupRequired = setupRequired,
            navigationOpen = navigationOpen,
            openNavigation = if (useRail) null else openNavigation,
            navigationPager = navigationPager,
            drawerBackProgress = drawerBackProgress,
            screenBackProgress = screenBackProgress,
        )
    }
}

// Both the compact pager and the wide rail can leave a page without pressing Back.
internal class NavigationGuard {
    var intercept: ((() -> Unit) -> Unit)? = null
    fun leave(next: () -> Unit) = intercept?.invoke(next) ?: next()
}

@Composable
private fun AppScaffold(
    guard: NavigationGuard,
    state: AppUiState,
    vm: AppViewModel,
    trial: ShellTrial,
    useRail: Boolean,
    sessionPaneMode: SessionPaneMode,
    setupRequired: Boolean,
    navigationOpen: Boolean,
    openNavigation: (() -> Unit)?,
    navigationPager: androidx.compose.foundation.pager.PagerState,
    drawerBackProgress: Float,
    screenBackProgress: Float,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberCloverHaptics()
    fun pairingVisit(): String = vm.ui.value.let { current ->
        "${current.taskConnection}:${current.settings.connectionMode}:${current.destination}:" +
            needsConnectionSetup(current.settings, current.computerLink)
    }
    var permissionVisit by rememberSaveable { mutableStateOf<String?>(null) }
    var galleryVisit by rememberSaveable { mutableStateOf<String?>(null) }
    var scanningVisit by rememberSaveable { mutableStateOf<String?>(null) }
    val cameraPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val expected = permissionVisit
        permissionVisit = null
        if (granted && expected == pairingVisit()) scanningVisit = expected
    }
    val qrImagePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val expected = galleryVisit
        galleryVisit = null
        if (uri == null || expected != pairingVisit()) return@rememberLauncherForActivityResult
        val text = runCatching { decodeQrUri(context, uri) }.getOrNull()
        if (text.isNullOrBlank()) {
            haptics.reject()
            vm.reportPairingScanFailed()
        } else {
            haptics.confirm()
            vm.applyPairingQr(text)
        }
    }
    val startPairingScan: () -> Unit = {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.CAMERA,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) scanningVisit = pairingVisit()
        else if (permissionVisit == null) {
            permissionVisit = pairingVisit()
            cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
        }
    }
    val pickPairingImage: () -> Unit = {
        if (galleryVisit == null) {
            galleryVisit = pairingVisit()
            qrImagePicker.launch(
                androidx.activity.result.PickVisualMediaRequest(
                    androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly,
                ),
            )
        }
    }
    val surfaceOpacity = com.luckyagent.android.ui.components.SurfaceOpacity(
        chrome = state.settings.chromeOpacity.coerceIn(0, 100) / 100f,
        card = state.settings.cardOpacity.coerceIn(0, 100) / 100f,
        drawer = state.settings.drawerOpacity.coerceIn(0, 100) / 100f,
    )
    val showRootSnackbar = setupRequired || state.destination != AppDestination.Chat
    val rootSnackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(showRootSnackbar, state.snackbarMessage) {
        if (!showRootSnackbar) return@LaunchedEffect
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        try {
            rootSnackbarHostState.showSnackbar(msg)
        } finally {
            vm.consumeSnackbar()
        }
    }
    val hasWallpaper = rememberAppearanceFile(
        state.settings.chatBackgroundFile,
        state.settings.chatBackgroundVersion,
    ) { ctx, name ->
        AppearanceStore.file(ctx, name).takeIf { it.exists() }
    } != null
    val contentHorizontalInsets = WindowInsets.safeDrawing.only(
        if (useRail && !setupRequired) WindowInsetsSides.End else WindowInsetsSides.Horizontal,
    )
    CompositionLocalProvider(
        LocalOpenNavigationDrawer provides openNavigation,
        com.luckyagent.android.ui.components.LocalSurfaceOpacity provides surfaceOpacity,
        LocalHasWallpaper provides hasWallpaper,
        LocalContentHorizontalInsets provides contentHorizontalInsets,
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { _ ->
            Box(Modifier.fillMaxSize()) {
            CloverWallpaperBackdrop(state.settings)
            Row(Modifier.fillMaxSize()) {
                if (useRail && !setupRequired) {
                    AppNavigationRail(
                        state = state,
                        vm = vm,
                        guard = guard,
                        trial = trial,
                        surfaceOpacity = surfaceOpacity,
                    )
                }
                Box(Modifier.weight(1f).fillMaxSize()) {
                    Box(Modifier.widthIn(max = 1440.dp).fillMaxSize()) {
                        if (setupRequired) {
                            if (trial.pairing) {
                                FlutterPairing(
                                    state = state,
                                    trial = trial,
                                    current = { vm.ui.value },
                                    onScan = startPairingScan,
                                    onPickQrImage = pickPairingImage,
                                    onSubmit = vm::submitFirstConnection,
                                    onRetry = { vm.verifyComputerConnection() },
                                    onUseStandalone = vm::useStandaloneConnection,
                                )
                            } else {
                                FirstConnectionScreen(
                                    state = state,
                                    onScan = startPairingScan,
                                    onPickQrImage = pickPairingImage,
                                    onSubmit = vm::submitFirstConnection,
                                    onRetry = { vm.verifyComputerConnection() },
                                    onUseStandalone = vm::useStandaloneConnection,
                                    onTryFlutter = if (BuildConfig.FLUTTER_TASK_DETAIL) ({ trial.updatePairing(true) }) else null,
                                )
                            }
                        } else {
                            AnimatedContent(
                                targetState = state.destination,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        if (screenBackProgress > 0f) {
                                            val s = 1f - screenBackProgress * 0.04f
                                            scaleX = s
                                            scaleY = s
                                            translationX = screenBackProgress * 20.dp.toPx()
                                        }
                                    },
                                transitionSpec = {
                                    (fadeIn(tween(180)) + slideInHorizontally(tween(180)) { it / 20 })
                                        .togetherWith(fadeOut(tween(140)))
                                        .using(SizeTransform(clip = false))
                                },
                                label = "dest-switch",
                            ) { destination ->
                                if (destination == AppDestination.Chat) {
                                    ChatScreen(
                                        state = state,
                                        vm = vm,
                                        railOccupied = useRail,
                                        sessionPaneMode = sessionPaneMode,
                                        onOpenSettings = { vm.navigate(AppDestination.Settings) },
                                        navigationContent = if (useRail) null else { onSelect, onClose ->
                                            AppNavigationMenu(
                                                state = state,
                                                trial = trial,
                                                onSelect = onSelect,
                                                onClose = onClose,
                                            )
                                        },
                                    )
                                } else if (useRail) {
                                    SecondaryDestinationContent(
                                        guard = guard,
                                        trial = trial,
                                        destination = destination,
                                        state = state,
                                        vm = vm,
                                        onScan = startPairingScan,
                                        onPickQrImage = pickPairingImage,
                                    )
                                } else {
                                    val focusManager = LocalFocusManager.current
                                    val keyboard = LocalSoftwareKeyboardController.current
                                    LaunchedEffect(navigationPager.settledPage, destination) {
                                        focusManager.clearFocus()
                                        keyboard?.hide()
                                    }
                                    HorizontalPager(
                                        state = navigationPager,
                                        modifier = Modifier.fillMaxSize(),
                                        beyondViewportPageCount = 1,
                                        // Feature pages own their drag gestures (blackboard, memory graph,
                                        // horizontal lists). Open navigation with the header button; its
                                        // full-page menu still supports swiping back to the feature page.
                                        userScrollEnabled = navigationPager.settledPage == 0,
                                    ) { page ->
                                        if (page == 0) {
                                            AppNavigationMenu(
                                                state = state,
                                                trial = trial,
                                                onSelect = { target ->
                                                    scope.launch {
                                                        navigationPager.scrollToPage(1)
                                                        guard.leave { vm.navigate(target) }
                                                    }
                                                },
                                                onClose = { scope.launch { navigationPager.animateScrollToPage(1) } },
                                                modifier = Modifier.graphicsLayer {
                                                    if (drawerBackProgress > 0f) {
                                                        val s = 1f - drawerBackProgress * 0.04f
                                                        scaleX = s
                                                        scaleY = s
                                                        translationX = drawerBackProgress * 20.dp.toPx()
                                                    }
                                                },
                                            )
                                        } else {
                                            SecondaryDestinationContent(
                                                guard = guard,
                                                trial = trial,
                                                destination = destination,
                                                state = state,
                                                vm = vm,
                                                navigationOpen = navigationOpen,
                                                onScan = startPairingScan,
                                                onPickQrImage = pickPairingImage,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (showRootSnackbar) {
                val colors = CloverTheme.colors
                SnackbarHost(
                    hostState = rootSnackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).union(contentHorizontalInsets))
                        .padding(16.dp),
                ) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = colors.surfaceElevated,
                        contentColor = colors.text,
                        actionColor = colors.accent,
                    )
                }
            }
            state.cronPopup?.let { popup ->
                CronPopupBanner(
                    title = popup.title,
                    body = popup.body,
                    onOpen = vm::openCronPopup,
                    onDismiss = vm::dismissCronPopup,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                        .padding(top = 8.dp),
                )
            }
            val activeScan = scanningVisit
            if (activeScan != null && activeScan == pairingVisit()) {
                com.luckyagent.android.ui.screens.PairingScannerDialog(
                    onDismiss = { scanningVisit = null },
                    onScanned = { text ->
                        scanningVisit = null
                        if (activeScan == pairingVisit()) {
                            haptics.confirm()
                            vm.applyPairingQr(text)
                        }
                    },
                )
            }
            }
        }
    }
}

@Composable
private fun SecondaryDestinationContent(
    guard: NavigationGuard,
    trial: ShellTrial,
    destination: AppDestination,
    state: AppUiState,
    vm: AppViewModel,
    navigationOpen: Boolean = false,
    onScan: () -> Unit,
    onPickQrImage: () -> Unit,
) {
    if (state.settings.connectionMode == "standalone" && destination.readsFromComputer()) {
        if (trial.navigation) {
            FlutterComputerPlaceholder(state, vm, trial)
        } else {
            StandaloneComputerPage(destination, vm)
        }
        return
    }
    WorkspaceScreen(
        guard = guard,
        state = state,
        vm = vm,
        onScan = onScan,
        onPickQrImage = onPickQrImage,
        visible = !navigationOpen,
    )
}

@Composable
private fun AppNavigationMenu(
    state: AppUiState,
    trial: ShellTrial,
    onSelect: (AppDestination) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (trial.navigation) {
        FlutterNavigation(
            state = state,
            trial = trial,
            rail = false,
            onSelect = onSelect,
            onClose = onClose,
            modifier = modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
        )
    } else {
        NavigationPage(
            state = state,
            onSelect = onSelect,
            onClose = onClose,
            modifier = modifier,
            onTryFlutter = if (BuildConfig.FLUTTER_TASK_DETAIL) ({ trial.updateNavigation(true) }) else null,
        )
    }
}

@Composable
private fun AppNavigationRail(
    state: AppUiState,
    vm: AppViewModel,
    guard: NavigationGuard,
    trial: ShellTrial,
    surfaceOpacity: com.luckyagent.android.ui.components.SurfaceOpacity,
) {
    Box(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = surfaceOpacity.drawer))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
            .fillMaxHeight(),
    ) {
        if (trial.navigation) {
            FlutterNavigation(
                state = state,
                trial = trial,
                rail = true,
                onSelect = { dest -> guard.leave { vm.navigate(dest) } },
                onClose = {},
                modifier = Modifier.width(AppNavRailWidth).fillMaxHeight(),
            )
        } else {
            NavigationRail(
                modifier = Modifier
                    .widthIn(min = AppNavRailWidth)
                    .width(AppNavRailWidth)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                containerColor = Color.Transparent,
            ) {
                Spacer(Modifier.height(16.dp))
                BrandMark(state.settings.avatarFile, state.settings.avatarVersion, size = 42.dp, corner = 14.dp)
                Spacer(Modifier.height(16.dp))
                RailDestination(nav(AppDestination.Chat), state, vm, guard)
                Text(
                    "这台电脑",
                    style = MaterialTheme.typography.labelSmall,
                    color = CloverTheme.colors.textTertiary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                computerNavItems.forEach { RailDestination(it, state, vm, guard) }
                Spacer(Modifier.height(12.dp))
                RailDestination(nav(AppDestination.Settings), state, vm, guard)
                if (BuildConfig.FLUTTER_TASK_DETAIL) {
                    IconButton(onClick = { trial.updateNavigation(true) }) {
                        Icon(Icons.Outlined.Apps, contentDescription = "试用 Flutter 导航")
                    }
                }
                Spacer(Modifier.height(12.dp))
                HostTelemetryMiniCard(
                    telemetry = state.hostTelemetry,
                    compact = true,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                )
            }
        }
    }
}

internal fun navigationComputerHost(address: String): String = runCatching {
    val uri = URI(address)
    val host = uri.host ?: return ""
    if (uri.port < 0) host else "$host:${uri.port}"
}.getOrDefault("")

@Composable
private fun FlutterNavigation(
    state: AppUiState,
    trial: ShellTrial,
    rail: Boolean,
    onSelect: (AppDestination) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val colors = CloverTheme.colors
    val avatarFile = state.settings.avatarFile
        .takeIf { it == AppearanceStore.AVATAR_FILE }
        ?.let { AppearanceStore.file(context, it) }
    val modified = avatarFile?.lastModified()
    val avatar by produceState<ByteArray?>(null, avatarFile, modified) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                avatarFile?.takeIf { it.length() in 1L..512L * 1024 }?.readBytes()
            }.getOrNull()
        }
    }
    val snapshot = mapOf(
        "page" to if (rail) "navigationRail" else "navigation",
        "selected" to state.destination.name,
        "items" to navItems.map { item ->
            mapOf(
                "target" to item.dest.name,
                "label" to item.label,
                "badge" to (badgeColor(item.dest, state, colors)?.toArgb()?.toLong()?.and(0xffffffffL) ?: 0L),
            )
        },
        "standalone" to (state.settings.connectionMode == "standalone"),
        "live" to com.luckyagent.android.ui.components.socketStateLive(state.socketState),
        "connection" to com.luckyagent.android.ui.components.socketStateLabel(
            state.socketState,
            responding = state.isResponding,
            addressMissing = state.settings.apiBase.isBlank(),
        ),
        "computer" to navigationComputerHost(state.settings.apiBase),
        "resources" to state.hostResourceLines.take(3),
    ).let { navigation -> avatar?.let { navigation + ("avatar" to it) } ?: navigation }
    FlutterTaskHost(
        snapshot = snapshot,
        modifier = modifier,
        onOpenResult = {},
        onFallback = { trial.updateNavigation(false) },
        onAction = { name, value ->
            if (trial.navigation) when (name) {
                "native" -> trial.updateNavigation(false)
                "closeNavigation" -> if (!rail) onClose()
                "navigate" -> navItems.singleOrNull { it.dest.name == value }?.let { onSelect(it.dest) }
            }
        },
    )
}

@Composable
private fun FlutterComputerPlaceholder(state: AppUiState, vm: AppViewModel, trial: ShellTrial) {
    val destination = state.destination
    val openNavigation = LocalOpenNavigationDrawer.current
    FlutterTaskHost(
        snapshot = mapOf(
            "page" to "standaloneComputer",
            "title" to appDestinationTitle(destination),
            "showNavigation" to (openNavigation != null),
        ),
        modifier = Modifier.fillMaxSize(),
        onOpenResult = {},
        onFallback = { trial.updateNavigation(false) },
        onAction = { name, _ ->
            val current = vm.ui.value
            if (trial.navigation && current.destination == destination &&
                current.settings.connectionMode == "standalone"
            ) when (name) {
                "native" -> trial.updateNavigation(false)
                "openNavigation" -> openNavigation?.invoke()
                "switchRuntime" -> {
                    vm.useRuntimeConnection()
                    vm.navigate(destination)
                }
            }
        },
    )
}

@Composable
private fun RailDestination(item: NavSpec, state: AppUiState, vm: AppViewModel, guard: NavigationGuard) {
    val badge = badgeColor(item.dest, state, CloverTheme.colors)
    val selected = state.destination == item.dest
    NavigationRailItem(
        selected = selected,
        onClick = { guard.leave { vm.navigate(item.dest) } },
        icon = {
            val iconView: @Composable () -> Unit = {
                Crossfade(
                    targetState = selected,
                    animationSpec = tween(160),
                    label = "rail-icon-${item.dest.name}",
                ) { isSelected ->
                    Icon(navDestinationIcon(item, isSelected), contentDescription = item.label)
                }
            }
            if (badge == null) iconView()
            else androidx.compose.material3.BadgedBox(badge = { androidx.compose.material3.Badge(containerColor = badge) }) {
                iconView()
            }
        },
        label = { Text(item.label, maxLines = 1) },
    )
}

@Composable
private fun NavigationPage(
    state: AppUiState,
    onSelect: (AppDestination) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onTryFlutter: (() -> Unit)? = null,
) {
    val colors = CloverTheme.colors
    val live = com.luckyagent.android.ui.components.socketStateLive(state.socketState)
    val drawerAlpha = state.settings.drawerOpacity.coerceIn(0, 100) / 100f
    Column(
        modifier
            .fillMaxSize()
            .background(colors.surfaceMuted.copy(alpha = drawerAlpha)),
    ) {
        // Keep the brand quiet and useful: the connection state sits in its own
        // compact surface so it reads as status instead of competing with nav.
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrandMark(state.settings.avatarFile, state.settings.avatarVersion, size = 38.dp, corner = 13.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("LuckyAgent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
                Text(
                    "本地客户端",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (onTryFlutter != null) {
                IconButton(onClick = onTryFlutter) {
                    Icon(Icons.Outlined.Apps, contentDescription = "试用 Flutter 导航")
                }
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Outlined.Close, contentDescription = "关闭导航", tint = colors.textSecondary)
            }
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(14.dp),
            color = colors.surface.copy(alpha = .58f),
            border = BorderStroke(1.dp, colors.border.copy(alpha = .55f)),
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (live) colors.leaf else colors.danger),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        com.luckyagent.android.ui.components.socketStateLabel(
                            state.socketState,
                            responding = state.isResponding,
                            addressMissing = state.settings.apiBase.isBlank(),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.text,
                    )
                    if (state.settings.apiBase.isNotBlank()) {
                        Text(
                            state.settings.apiBase,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = colors.textTertiary,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Column(
            Modifier
                .weight(1f)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 14.dp),
        ) {
            DrawerNavItem(nav(AppDestination.Chat), state, onSelect)
            Text(
                "这台电脑",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textTertiary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 6.dp),
            )
            computerNavItems.forEach { DrawerNavItem(it, state, onSelect) }
        }
        HostTelemetryMiniCard(
            telemetry = state.hostTelemetry,
            compact = false,
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
        HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = colors.border)
        Box(
            Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            DrawerNavItem(nav(AppDestination.Settings), state, onSelect)
        }
    }
}

@Composable
private fun HostTelemetryMiniCard(
    telemetry: HostTelemetry,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = CloverTheme.colors
    val dotColor = when (telemetry.rttTier) {
        HostRttTier.Good -> colors.success
        HostRttTier.Elevated -> colors.warning
        HostRttTier.Slow -> colors.danger
        HostRttTier.Unknown -> colors.textTertiary
    }
    if (compact) {
        Surface(
            modifier = modifier.semantics(mergeDescendants = true) {
                contentDescription = telemetry.rttLabel
            },
            shape = RoundedCornerShape(999.dp),
            color = colors.surface.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, colors.border.copy(alpha = 0.55f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = formatCompactRtt(telemetry.rttMs),
                    style = MaterialTheme.typography.labelSmall.tabularDigits(),
                    color = colors.textSecondary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
        return
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = colors.surface.copy(alpha = 0.58f),
        border = BorderStroke(1.dp, colors.border.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = "主机遥测",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = telemetry.rttLabel,
                    style = MaterialTheme.typography.labelSmall.tabularDigits(),
                    color = dotColor,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            telemetry.summaryLines.take(3).forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.labelSmall.tabularDigits(),
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun BrandMark(
    avatarFile: String,
    avatarVersion: Long,
    size: androidx.compose.ui.unit.Dp,
    corner: androidx.compose.ui.unit.Dp,
) {
    val context = LocalContext.current
    val colors = CloverTheme.colors
    val file = rememberAppearanceFile(avatarFile, avatarVersion, AppearanceStore::resolveAvatarFile)
    if (file != null) {
        AsyncImage(
            model = AppearanceStore.imageRequest(context, file, avatarVersion),
            contentDescription = "设置头像",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .cloverImageOutline(CircleShape),
        )
        return
    }
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(colors.accent),
        contentAlignment = Alignment.Center,
    ) {
        CloverVectorMark(
            size = size * 0.68f,
            monochromeTint = colors.onAccent,
        )
    }
}

@Composable
private fun DrawerNavItem(
    item: NavSpec,
    state: AppUiState,
    onSelect: (AppDestination) -> Unit,
) {
    val colors = CloverTheme.colors
    val badge = badgeColor(item.dest, state, colors)
    val selected = state.destination == item.dest
    NavigationDrawerItem(
        label = { Text(item.label) },
        icon = {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(CloverRadii.SegmentedInner))
                    .background(if (selected) colors.accent.copy(alpha = .12f) else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                Crossfade(
                    targetState = selected,
                    animationSpec = tween(160),
                    label = "drawer-icon-${item.dest.name}",
                ) { isSelected ->
                    Icon(navDestinationIcon(item, isSelected), contentDescription = null)
                }
            }
        },
        badge = badge?.let { color -> { Box(Modifier.size(8.dp).clip(CircleShape).background(color)) } },
        selected = selected,
        onClick = { onSelect(item.dest) },
        shape = RoundedCornerShape(CloverRadii.SegmentedOuter),
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = colors.accent.copy(alpha = .10f),
            unselectedContainerColor = Color.Transparent,
            selectedIconColor = colors.accent,
            unselectedIconColor = colors.textSecondary,
            selectedTextColor = colors.text,
            unselectedTextColor = colors.textSecondary,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(vertical = 2.dp),
    )
}

@Composable
private fun CronPopupBanner(
    title: String,
    body: String,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CloverTheme.colors
    Surface(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceElevated,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, colors.leaf.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title.ifBlank { "定时消息" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.text, maxLines = 1)
                Text(body, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 2)
            }
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    }
}
