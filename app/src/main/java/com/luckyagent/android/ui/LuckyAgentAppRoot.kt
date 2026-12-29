package com.luckyagent.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import com.luckyagent.android.perf.PerfFrameTracker
import com.luckyagent.android.perf.PerfProbe
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Schedule
import androidx.activity.compose.BackHandler
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luckyagent.android.BuildConfig
import com.luckyagent.android.data.settings.AppearanceStore
import com.luckyagent.android.ui.components.EmptyState
import com.luckyagent.android.ui.components.LocalOpenNavigationDrawer
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.screens.ChatScreen
import com.luckyagent.android.ui.screens.ComputerLink
import com.luckyagent.android.ui.screens.FirstConnectionScreen
import com.luckyagent.android.ui.screens.FlutterPairing
import com.luckyagent.android.ui.screens.FlutterTaskHost
import com.luckyagent.android.ui.screens.LocalFlutterPresentation
import com.luckyagent.android.ui.screens.ShellTrial
import com.luckyagent.android.ui.screens.computerNavDestinations
import com.luckyagent.android.ui.screens.LocalSessionTools
import com.luckyagent.android.ui.screens.SessionTool
import com.luckyagent.android.ui.screens.SessionToolSheet
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Storage
import com.luckyagent.android.ui.screens.needsConnectionSetup
import com.luckyagent.android.ui.screens.WorkspaceScreen
import com.luckyagent.android.ui.screens.decodeQrUri
import com.luckyagent.android.ui.screens.flutterPresentation
import com.luckyagent.android.ui.components.CloverFrames
import com.luckyagent.android.ui.components.CloverMark
import com.luckyagent.android.ui.components.LocalCloverLaunch
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val AppNavRailWidth = 88.dp
/** Minimum comfortable width reserved for primary chat/content when side panes are fixed. */
internal val MinMainContentWidth = 420.dp

private data class NavSpec(
    val dest: AppDestination,
    val label: String,
    val icon: ImageVector,
)

private val navItems = listOf(
    NavSpec(AppDestination.Chat, "聊天", Icons.Outlined.ChatBubbleOutline),
    NavSpec(AppDestination.Cron, "定时", Icons.Outlined.Schedule),
    NavSpec(AppDestination.Gateways, "渠道", Icons.Outlined.Hub),
    NavSpec(AppDestination.Plugins, "插件", Icons.Outlined.Widgets),
    NavSpec(AppDestination.Skills, "技能", Icons.AutoMirrored.Outlined.MenuBook),
    NavSpec(AppDestination.RuntimeConfig, "服务器配置", Icons.Outlined.Code),
    NavSpec(AppDestination.Settings, "基础设置", Icons.Outlined.Settings),
)

private fun nav(dest: AppDestination) = navItems.first { it.dest == dest }

private val computerNavItems = computerNavDestinations
    .filterNot { it == AppDestination.Gateways || it == AppDestination.RuntimeConfig }
    .map(::nav)
private val sessionDestinations = listOf(
    NavSpec(AppDestination.Tasks, "任务", Icons.Outlined.Checklist),
    NavSpec(AppDestination.Background, "后台黑板", Icons.Outlined.Storage),
    NavSpec(AppDestination.Trajectory, "执行轨迹", Icons.Outlined.Timeline),
    NavSpec(AppDestination.Memory, "记忆", Icons.Outlined.AccountTree),
)

/** Returns a badge color when a page has a notable status, or null when things look normal. */
@Composable
private fun badgeColor(dest: AppDestination, state: AppUiState): Color? = when (dest) {
    AppDestination.Chat -> when {
        state.socketState == com.luckyagent.android.data.api.SocketState.Idle ||
            state.socketState == com.luckyagent.android.data.api.SocketState.Closed -> CloverTheme.colors.danger
        state.socketState == com.luckyagent.android.data.api.SocketState.Reconnecting -> CloverTheme.colors.warning
        else -> null
    }
    AppDestination.Gateways -> when {
        state.gatewaysError != null -> CloverTheme.colors.danger
        state.gateways.isNotEmpty() && state.gateways.none { it.running } -> CloverTheme.colors.warning
        else -> null
    }
    AppDestination.Cron -> when {
        state.cronError != null -> CloverTheme.colors.danger
        else -> null
    }
    AppDestination.Settings -> when {
        state.healthOk == false -> CloverTheme.colors.danger
        else -> null
    }
    AppDestination.Plugins -> when {
        state.pluginManager.loadError != null || state.pluginManager.operationError != null -> CloverTheme.colors.danger
        state.pluginManager.restartRequired || state.pluginManager.plugins.any { !it.error.isNullOrBlank() } -> CloverTheme.colors.warning
        else -> null
    }
    else -> null
}

/** Every page except chat and device settings reads from the connected computer. */
private fun AppDestination.readsFromComputer(): Boolean =
    this != AppDestination.Chat && this != AppDestination.Settings

private fun computerPageTitle(dest: AppDestination): String = when (dest) {
    AppDestination.Tasks -> "任务"
    AppDestination.Background -> "后台任务"
    AppDestination.Cron -> "定时任务"
    AppDestination.Trajectory -> "轨迹"
    AppDestination.Gateways -> "渠道"
    AppDestination.Skills -> "技能"
    AppDestination.Plugins -> "插件"
    AppDestination.Memory -> "记忆"
    AppDestination.RuntimeConfig -> "服务器配置"
    AppDestination.Chat -> "聊天"
    AppDestination.Settings -> "基础设置"
}

/**
 * Standalone chat does not read from the computer (see AppViewModel.navigate), so a
 * computer page would otherwise claim it has nothing. Say why and offer the switch.
 */
@Composable
private fun StandaloneComputerPage(dest: AppDestination, vm: AppViewModel) {
    val title = computerPageTitle(dest)
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(eyebrow = "这台电脑", title = title, subtitle = "现在是独立聊天，不连电脑")
        EmptyState(
            title = "独立聊天模式下看不到$title",
            body = "${title}从已连接的电脑读取。切回电脑模式后会自动读取；两种模式的设置互不覆盖。",
            modifier = Modifier.padding(16.dp),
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
    val state by vm.shellUi.collectAsStateWithLifecycle()
    val launchedAt = rememberSaveable { android.os.SystemClock.elapsedRealtime() }
    if (!state.settingsReady) {
        Box(Modifier.fillMaxSize().background(CloverTheme.colors.bg)) {
            if (state.settingsLoadFailed) {
                EmptyState(
                    title = "无法读取本机设置",
                    body = "请重新打开应用后再试。",
                    centered = true,
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CloverFrames(size = 108.dp, launchAt = launchedAt)
                }
            }
        }
        return
    }
    val context = LocalContext.current
    val trial = remember(context) { ShellTrial(context.applicationContext) }
    val wallpaper = state.settings.chatBackgroundFile
        .takeIf { it == AppearanceStore.BACKGROUND_FILE }
        ?.let { com.luckyagent.android.ui.components.rememberAppearanceImageRequest(it, version = state.settings.chatBackgroundVersion) != null } == true
    var tool by remember(state.taskConnection, state.settings.sessionId) { mutableStateOf<SessionTool?>(null) }
    CompositionLocalProvider(
        LocalCloverLaunch provides launchedAt,
        LocalFlutterPresentation provides state.settings.flutterPresentation(wallpaper),
        com.luckyagent.android.ui.components.LocalHasWallpaper provides wallpaper,
        LocalSessionTools provides { tool = it },
    ) {
        LuckyAgentLayout(vm, state, trial)
        tool?.let { SessionToolSheet(it, vm) { tool = null } }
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
        val useRail = maxWidth >= 700.dp && maxWidth >= (AppNavRailWidth + MinMainContentWidth)
        val navigationOpen = !useRail && !setupRequired &&
            state.destination != AppDestination.Chat && navigationPager.currentPage == 0
        BackHandler(enabled = navigationOpen) {
            scope.launch { navigationPager.animateScrollToPage(1) }
        }
        BackHandler(
            enabled = !setupRequired && !navigationOpen && (
                state.destination != AppDestination.Chat ||
                    state.selectedTaskId != null ||
                    state.selectedBackgroundTaskId != null
                ),
        ) {
            vm.handleSystemBack()
        }

        if (useRail) {
            // The first connection replaces every page, including the wide rail.
            AppScaffold(
                guard = guard,
                state = state,
                vm = vm,
                trial = trial,
                useRail = true,
                openNavigation = null,
            )
        } else if (setupRequired || state.destination == AppDestination.Chat) {
            AppScaffold(
                guard = guard,
                state = state,
                vm = vm,
                trial = trial,
                useRail = false,
                openNavigation = openNavigation,
                navigationContent = { onSelect, onClose ->
                    AppNavigationMenu(state, trial, onSelect, onClose)
                },
            )
        } else {
            val focusManager = LocalFocusManager.current
            val keyboard = LocalSoftwareKeyboardController.current
            LaunchedEffect(navigationPager.settledPage, state.destination) {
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
                        onSelect = { destination ->
                            scope.launch {
                                navigationPager.scrollToPage(1)
                                guard.leave { vm.navigate(destination) }
                            }
                        },
                        onClose = { scope.launch { navigationPager.animateScrollToPage(1) } },
                    )
                } else {
                    AppScaffold(
                        guard = guard,
                        state = state,
                        vm = vm,
                        trial = trial,
                        useRail = false,
                        openNavigation = openNavigation,
                        workspaceVisible = !navigationOpen,
                    )
                }
            }
        }
    }
}

// Both the compact pager and the wide rail can leave a page without pressing Back.
internal class NavigationGuard {
    var intercept: ((() -> Unit) -> Unit)? = null
    fun leave(next: () -> Unit) = intercept?.invoke(next) ?: next()
}

@Composable
private fun ChatRoute(
    vm: AppViewModel,
    railOccupied: Boolean,
    onOpenSettings: () -> Unit,
    navigationContent: (@Composable (onSelect: (AppDestination) -> Unit, onClose: () -> Unit) -> Unit)?,
) {
    val state by vm.ui.collectAsStateWithLifecycle()
    ChatScreen(state, vm, railOccupied, onOpenSettings, navigationContent)
}

@Composable
private fun AppScaffold(
    guard: NavigationGuard,
    state: AppUiState,
    vm: AppViewModel,
    trial: ShellTrial,
    useRail: Boolean,
    openNavigation: (() -> Unit)?,
    workspaceVisible: Boolean = true,
    navigationContent: (@Composable (onSelect: (AppDestination) -> Unit, onClose: () -> Unit) -> Unit)? = null,
) {
    val context = LocalContext.current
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
        if (text.isNullOrBlank()) vm.reportPairingScanFailed()
        else vm.applyPairingQr(text)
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
    CompositionLocalProvider(
        LocalOpenNavigationDrawer provides openNavigation,
        com.luckyagent.android.ui.components.LocalSurfaceOpacity provides surfaceOpacity,
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { _ ->
            Box(Modifier.fillMaxSize()) {
            WallpaperLayer(state.settings)
            Row(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                if (useRail && !needsConnectionSetup(state.settings, state.computerLink)) {
                    AppNavigationRail(state, vm, guard, trial)
                }
                Box(Modifier.weight(1f).fillMaxSize()) {
                    Box(Modifier.widthIn(max = 1440.dp).fillMaxSize()) {
                        if (needsConnectionSetup(state.settings, state.computerLink)) {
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
                        } else if (state.settings.connectionMode == "standalone" && state.destination.readsFromComputer()) {
                            if (trial.navigation) {
                                FlutterComputerPlaceholder(state, vm, trial)
                            } else {
                                StandaloneComputerPage(state.destination, vm)
                            }
                        } else when (state.destination) {
                            AppDestination.Chat -> ChatRoute(
                                vm = vm,
                                railOccupied = useRail,
                                onOpenSettings = { vm.navigate(AppDestination.Settings) },
                                navigationContent = navigationContent,
                            )
                            AppDestination.Cron, AppDestination.Gateways, AppDestination.Skills,
                            AppDestination.Plugins, AppDestination.RuntimeConfig,
                            AppDestination.Tasks, AppDestination.Background, AppDestination.Memory,
                            AppDestination.Trajectory, AppDestination.Settings -> WorkspaceScreen(
                                guard = guard,
                                state = state,
                                vm = vm,
                                onScan = startPairingScan,
                                onPickQrImage = pickPairingImage,
                                visible = workspaceVisible,
                            )
                        }
                    }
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
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(top = 8.dp),
                )
            }
            val activeScan = scanningVisit
            if (activeScan != null && activeScan == pairingVisit()) {
                com.luckyagent.android.ui.screens.PairingScannerDialog(
                    onDismiss = { scanningVisit = null },
                    onScanned = { text ->
                        scanningVisit = null
                        if (activeScan == pairingVisit()) vm.applyPairingQr(text)
                    },
                )
            }
            }
        }
    }
}

@Composable
private fun WallpaperLayer(settings: com.luckyagent.android.data.settings.ClientSettings) {
    val model = com.luckyagent.android.ui.components.rememberAppearanceImageRequest(settings.chatBackgroundFile, version = settings.chatBackgroundVersion)
    if (model == null) {
        Box(Modifier.fillMaxSize().background(CloverTheme.colors.bg))
        return
    }
    AsyncImage(
        model = model,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
    Box(Modifier.fillMaxSize().background(CloverTheme.colors.surface.copy(alpha = settings.chatBackgroundDim.coerceIn(0, 70) / 100f)))
}

@Composable
private fun AppNavigationMenu(
    state: AppUiState,
    trial: ShellTrial,
    onSelect: (AppDestination) -> Unit,
    onClose: () -> Unit,
) {
    if (trial.navigation) {
        FlutterNavigation(
            state = state,
            trial = trial,
            rail = false,
            onSelect = onSelect,
            onClose = onClose,
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
        )
    } else {
        NavigationPage(
            state = state,
            onSelect = onSelect,
            onClose = onClose,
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
) {
    val modifier = Modifier.width(AppNavRailWidth).fillMaxHeight()
    if (trial.navigation) {
        FlutterNavigation(
            state = state,
            trial = trial,
            rail = true,
            onSelect = { dest -> guard.leave { vm.navigate(dest) } },
            onClose = {},
            modifier = modifier,
        )
        return
    }
    NavigationRail(
        modifier = modifier.verticalScroll(rememberScrollState()),
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(
            alpha = state.settings.drawerOpacity.coerceIn(0, 100) / 100f,
        ),
    ) {
        Spacer(Modifier.height(16.dp))
        BrandMark(state.settings.avatarFile, size = 42.dp)
        Spacer(Modifier.height(16.dp))
        RailDestination(nav(AppDestination.Chat), state, vm, guard)
        val openTool = LocalSessionTools.current
        if (state.destination == AppDestination.Chat) {
            IconButton(onClick = { openTool(SessionTool.Details) }) { Icon(Icons.Outlined.Info, "会话详情") }
        }
        if (state.settings.connectionMode != "standalone") {
            IconButton(onClick = { openTool(SessionTool.Models) }) { Icon(Icons.Outlined.Tune, "模型管理") }
        }
        (computerNavItems + sessionDestinations).forEach { RailDestination(it, state, vm, guard) }
        Spacer(Modifier.height(12.dp))
        RailDestination(nav(AppDestination.Settings), state, vm, guard)
        if (BuildConfig.FLUTTER_TASK_DETAIL) {
            IconButton(onClick = { trial.updateNavigation(true) }) {
                Icon(Icons.Outlined.Apps, contentDescription = "试用 Flutter 导航")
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
                "badge" to (badgeColor(item.dest, state)?.toArgb()?.toLong()?.and(0xffffffffL) ?: 0L),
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
            "title" to computerPageTitle(destination),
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
    NavigationRailItem(
        selected = state.destination == item.dest,
        onClick = { guard.leave { vm.navigate(item.dest) } },
        icon = {
            val badge = badgeColor(item.dest, state)
            if (badge == null) Icon(item.icon, contentDescription = item.label)
            else androidx.compose.material3.BadgedBox(badge = { androidx.compose.material3.Badge(containerColor = badge) }) {
                Icon(item.icon, contentDescription = item.label)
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
    onTryFlutter: (() -> Unit)?,
) {
    val palette = CloverTheme.colors
    val live = com.luckyagent.android.ui.components.socketStateLive(state.socketState)
    val drawerAlpha = state.settings.drawerOpacity.coerceIn(0, 100) / 100f
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = drawerAlpha))
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        // Keep the brand quiet and useful: the connection state sits in its own
        // compact surface so it reads as status instead of competing with nav.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("LuckyAgent", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            if (onTryFlutter != null) {
                IconButton(onClick = onTryFlutter) {
                    Icon(Icons.Outlined.Apps, contentDescription = "试用 Flutter 导航")
                }
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Outlined.Close, contentDescription = "关闭导航")
            }
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(CloverRadii.Nested),
            color = MaterialTheme.colorScheme.surface.copy(alpha = .48f),
            tonalElevation = 0.dp,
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
                        .background(if (live) palette.success else palette.danger),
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
                    )
                }
            }
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 14.dp),
        ) {
            DrawerNavItem(nav(AppDestination.Chat), state, onSelect)
            val openTool = LocalSessionTools.current
            if (state.destination == AppDestination.Chat) {
                SessionToolItem("会话详情", Icons.Outlined.Info) { onClose(); openTool(SessionTool.Details) }
            }
            if (state.settings.connectionMode != "standalone") {
                SessionToolItem("模型管理", Icons.Outlined.Tune) { onClose(); openTool(SessionTool.Models) }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 12.dp))
            computerNavItems.forEach { DrawerNavItem(it, state, onSelect) }
            HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 12.dp))
            sessionDestinations.forEach { DrawerNavItem(it, state, onSelect) }
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            state.hostResourceLines.take(3).forEach { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textTertiary,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 20.dp))
        Box(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            DrawerNavItem(nav(AppDestination.Settings), state, onSelect)
        }
    }
}

@Composable
private fun BrandMark(avatarFile: String, size: androidx.compose.ui.unit.Dp) {
    val model = com.luckyagent.android.ui.components.rememberAppearanceImageRequest(avatarFile)
    if (model != null) {
        AsyncImage(
            model = model,
            contentDescription = "设置头像",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape),
        )
        return
    }
    CloverMark(size = size, animate = false, contentDescription = "LuckyAgent")
}

@Composable
private fun SessionToolItem(label: String, icon: ImageVector, open: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label) },
        icon = { Icon(icon, null, modifier = Modifier.size(24.dp)) },
        selected = false,
        onClick = open,
        modifier = Modifier.height(48.dp),
        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent),
    )
}

@Composable
private fun DrawerNavItem(
    item: NavSpec,
    state: AppUiState,
    onSelect: (AppDestination) -> Unit,
) {
    val palette = CloverTheme.colors
    val badge = badgeColor(item.dest, state)
    NavigationDrawerItem(
        label = { Text(item.label) },
        icon = { Icon(item.icon, contentDescription = null, modifier = Modifier.size(24.dp)) },
        badge = badge?.let { color -> { Box(Modifier.size(8.dp).clip(CircleShape).background(color)) } },
        selected = state.destination == item.dest,
        onClick = { onSelect(item.dest) },
        shape = RoundedCornerShape(CloverRadii.Nested),
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = palette.text.copy(alpha = .08f),
            unselectedContainerColor = Color.Transparent,
            selectedIconColor = palette.text,
            unselectedIconColor = palette.textSecondary,
            selectedTextColor = MaterialTheme.colorScheme.onSurface,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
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
    Surface(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(CloverRadii.Media),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, CloverTheme.colors.success.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title.ifBlank { "定时消息" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(body, style = MaterialTheme.typography.bodySmall, color = CloverTheme.colors.textSecondary, maxLines = 2)
            }
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    }
}
