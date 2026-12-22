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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luckyagent.android.data.settings.AppearanceStore
import com.luckyagent.android.ui.components.CloverWallpaperBackdrop
import com.luckyagent.android.ui.components.EmptyState
import com.luckyagent.android.ui.components.LocalOpenNavigationDrawer
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.rememberAppearanceFile
import com.luckyagent.android.ui.screens.ChatScreen
import com.luckyagent.android.ui.screens.ComputerLink
import com.luckyagent.android.ui.screens.FirstConnectionScreen
import com.luckyagent.android.ui.screens.appDestinationTitle
import com.luckyagent.android.ui.screens.computerNavDestinations
import com.luckyagent.android.ui.screens.needsConnectionSetup
import com.luckyagent.android.ui.screens.BackgroundScreen
import com.luckyagent.android.ui.screens.CronScreen
import com.luckyagent.android.ui.screens.GatewaysScreen
import com.luckyagent.android.ui.screens.MemoryScreen
import com.luckyagent.android.ui.screens.RuntimeConfigScreen
import com.luckyagent.android.ui.screens.SettingsScreen
import com.luckyagent.android.ui.screens.decodeQrUri
import com.luckyagent.android.ui.screens.SkillsScreen
import com.luckyagent.android.ui.screens.PluginsScreen
import com.luckyagent.android.ui.screens.TasksScreen
import com.luckyagent.android.ui.screens.TrajectoryScreen
import com.luckyagent.android.ui.theme.CloverColors
import com.luckyagent.android.ui.theme.CloverTheme
import kotlinx.coroutines.launch

internal val AppNavRailWidth = 88.dp
/** Minimum comfortable width reserved for primary chat/content when side panes are fixed. */
internal val MinMainContentWidth = 420.dp

private data class NavSpec(
    val dest: AppDestination,
    val label: String,
    val icon: ImageVector,
)

private val navItems = listOf(
    NavSpec(AppDestination.Chat, appDestinationTitle(AppDestination.Chat), Icons.Outlined.ChatBubbleOutline),
    NavSpec(AppDestination.Cron, appDestinationTitle(AppDestination.Cron), Icons.Outlined.Schedule),
    NavSpec(AppDestination.Gateways, appDestinationTitle(AppDestination.Gateways), Icons.Outlined.Hub),
    NavSpec(AppDestination.Plugins, appDestinationTitle(AppDestination.Plugins), Icons.Outlined.Widgets),
    NavSpec(AppDestination.Skills, appDestinationTitle(AppDestination.Skills), Icons.Outlined.Extension),
    NavSpec(AppDestination.RuntimeConfig, appDestinationTitle(AppDestination.RuntimeConfig), Icons.Outlined.Code),
    NavSpec(AppDestination.Settings, appDestinationTitle(AppDestination.Settings), Icons.Outlined.Settings),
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
    val state by vm.ui.collectAsStateWithLifecycle()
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
    val navigationOpen = !setupRequired && state.destination != AppDestination.Chat && navigationPager.currentPage == 0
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

    // Chat owns a continuous navigation/chat/sessions pager on compact layouts.
    // Other destinations reuse the same full-page navigation beside their content.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp && maxWidth >= (AppNavRailWidth + MinMainContentWidth)

        if (useRail) {
            // The first connection replaces every page, including the wide rail.
            AppScaffold(
                state = state,
                vm = vm,
                useRail = true,
                openNavigation = null,
            )
        } else if (setupRequired || state.destination == AppDestination.Chat) {
            AppScaffold(
                state = state,
                vm = vm,
                useRail = false,
                openNavigation = openNavigation,
                navigationContent = { onSelect, onClose ->
                    NavigationPage(state = state, onSelect = onSelect, onClose = onClose)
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
                    NavigationPage(
                        state = state,
                        onSelect = { destination ->
                            scope.launch {
                                navigationPager.scrollToPage(1)
                                vm.navigate(destination)
                            }
                        },
                        onClose = { scope.launch { navigationPager.animateScrollToPage(1) } },
                    )
                } else {
                    AppScaffold(
                        state = state,
                        vm = vm,
                        useRail = false,
                        openNavigation = openNavigation,
                    )
                }
            }
        }
    }
}

@Composable
private fun AppScaffold(
    state: AppUiState,
    vm: AppViewModel,
    useRail: Boolean,
    openNavigation: (() -> Unit)?,
    navigationContent: (@Composable (onSelect: (AppDestination) -> Unit, onClose: () -> Unit) -> Unit)? = null,
) {
    val context = LocalContext.current
    var scanningPairing by remember { mutableStateOf(false) }
    val cameraPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted -> scanningPairing = granted }
    val qrImagePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching { decodeQrUri(context, uri) }.getOrNull()
        if (text.isNullOrBlank()) vm.reportPairingScanFailed()
        else vm.applyPairingQr(text)
    }
    val startPairingScan = {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.CAMERA,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) scanningPairing = true
        else cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
    }
    val surfaceOpacity = com.luckyagent.android.ui.components.SurfaceOpacity(
        chrome = state.settings.chromeOpacity.coerceIn(0, 100) / 100f,
        card = state.settings.cardOpacity.coerceIn(0, 100) / 100f,
        drawer = state.settings.drawerOpacity.coerceIn(0, 100) / 100f,
    )
    val showRootSnackbar = needsConnectionSetup(state.settings, state.computerLink) ||
        state.destination != AppDestination.Chat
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
    CompositionLocalProvider(
        LocalOpenNavigationDrawer provides openNavigation,
        com.luckyagent.android.ui.components.LocalSurfaceOpacity provides surfaceOpacity,
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { _ ->
            Box(Modifier.fillMaxSize()) {
            CloverWallpaperBackdrop(state.settings)
            Row(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                if (useRail && !needsConnectionSetup(state.settings, state.computerLink)) {
                    NavigationRail(
                        modifier = Modifier
                            .width(AppNavRailWidth)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = surfaceOpacity.drawer),
                    ) {
                        Spacer(Modifier.height(16.dp))
                        BrandMark(state.settings.avatarFile, state.settings.avatarVersion, size = 42.dp, corner = 14.dp)
                        Spacer(Modifier.height(16.dp))
                        RailDestination(nav(AppDestination.Chat), state, vm)
                        Text(
                            "这台电脑",
                            style = MaterialTheme.typography.labelSmall,
                            color = CloverTheme.colors.textTertiary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                        )
                        computerNavItems.forEach { RailDestination(it, state, vm) }
                        Spacer(Modifier.height(12.dp))
                        RailDestination(nav(AppDestination.Settings), state, vm)
                    }
                }
                Box(Modifier.weight(1f).fillMaxSize()) {
                    Box(Modifier.widthIn(max = 1440.dp).fillMaxSize()) {
                        if (needsConnectionSetup(state.settings, state.computerLink)) {
                            FirstConnectionScreen(
                                state = state,
                                onScan = startPairingScan,
                                onPickQrImage = {
                                    qrImagePicker.launch(
                                        androidx.activity.result.PickVisualMediaRequest(
                                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly,
                                        ),
                                    )
                                },
                                onSubmit = vm::submitFirstConnection,
                                onRetry = { vm.verifyComputerConnection() },
                                onUseStandalone = vm::useStandaloneConnection,
                            )
                        } else if (state.settings.connectionMode == "standalone" && state.destination.readsFromComputer()) {
                            StandaloneComputerPage(state.destination, vm)
                        } else when (state.destination) {
                            AppDestination.Chat -> ChatScreen(
                                state = state,
                                vm = vm,
                                railOccupied = useRail,
                                onOpenSettings = { vm.navigate(AppDestination.Settings) },
                                navigationContent = navigationContent,
                            )
                            AppDestination.Tasks -> TasksScreen(state = state, vm = vm)
                            AppDestination.Background -> BackgroundScreen(state = state, vm = vm)
                            AppDestination.Cron -> CronScreen(state = state, vm = vm)
                            AppDestination.Trajectory -> TrajectoryScreen(state = state, vm = vm)
                            AppDestination.Gateways -> GatewaysScreen(state = state, vm = vm)
                            AppDestination.Skills -> SkillsScreen(state = state, vm = vm)
                            AppDestination.Plugins -> PluginsScreen(state = state, vm = vm)
                            AppDestination.Memory -> MemoryScreen(state = state, vm = vm)
                            AppDestination.RuntimeConfig -> RuntimeConfigScreen(
                                state = state,
                                vm = vm,
                                onBack = { vm.navigate(AppDestination.Chat) },
                            )
                            AppDestination.Settings -> SettingsScreen(
                                state = state,
                                vm = vm,
                                onBack = { vm.navigate(AppDestination.Chat) },
                                onScan = startPairingScan,
                                onPickQrImage = {
                                    qrImagePicker.launch(
                                        androidx.activity.result.PickVisualMediaRequest(
                                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly,
                                        ),
                                    )
                                },
                            )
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
                        .windowInsetsPadding(WindowInsets.safeDrawing)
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
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(top = 8.dp),
                )
            }
            if (scanningPairing) {
                com.luckyagent.android.ui.screens.PairingScannerDialog(
                    onDismiss = { scanningPairing = false },
                    onScanned = { text ->
                        scanningPairing = false
                        vm.applyPairingQr(text)
                    },
                )
            }
            }
        }
    }
}

@Composable
private fun RailDestination(item: NavSpec, state: AppUiState, vm: AppViewModel) {
    val badge = badgeColor(item.dest, state, CloverTheme.colors)
    NavigationRailItem(
        selected = state.destination == item.dest,
        onClick = { vm.navigate(item.dest) },
        icon = {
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
) {
    val colors = CloverTheme.colors
    val live = com.luckyagent.android.ui.components.socketStateLive(state.socketState)
    val drawerAlpha = state.settings.drawerOpacity.coerceIn(0, 100) / 100f
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.surfaceMuted.copy(alpha = drawerAlpha))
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
            IconButton(onClick = onClose) {
                Icon(Icons.Outlined.Close, contentDescription = "关闭导航", tint = colors.textSecondary)
            }
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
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
                            style = MaterialTheme.typography.labelSmall,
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
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            state.hostResourceLines.take(3).forEach { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = colors.border)
        Box(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            DrawerNavItem(nav(AppDestination.Settings), state, onSelect)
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
            modifier = Modifier.size(size).clip(CircleShape),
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
        Text(
            "✣",
            color = colors.onAccent,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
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
    NavigationDrawerItem(
        label = { Text(item.label) },
        icon = {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (state.destination == item.dest) colors.accent.copy(alpha = .12f) else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(item.icon, contentDescription = null)
            }
        },
        badge = badge?.let { color -> { Box(Modifier.size(8.dp).clip(CircleShape).background(color)) } },
        selected = state.destination == item.dest,
        onClick = { onSelect(item.dest) },
        shape = RoundedCornerShape(14.dp),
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
