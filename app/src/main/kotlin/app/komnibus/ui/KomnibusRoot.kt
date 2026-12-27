package app.komnibus.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.window.core.layout.WindowWidthSizeClass
import app.komnibus.security.AppLockPolicy
import app.komnibus.core.model.AppVisualStyle
import app.komnibus.core.ui.theme.LocalKomnibusIsDark
import app.komnibus.core.ui.theme.LocalKomnibusStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.komnibus.feature.extensions.ExtensionsScreen
import app.komnibus.feature.extensions.SourceBrowseScreen
import app.komnibus.feature.extensions.WebViewSessionScreen
import app.komnibus.feature.guides.GuideDetailScreen
import app.komnibus.feature.guides.GuidesScreen
import app.komnibus.feature.home.GlobalSearchScreen
import app.komnibus.feature.home.HomeScreen
import app.komnibus.feature.library.LibraryMigrationHubScreen
import app.komnibus.feature.library.LibraryScreen
import app.komnibus.feature.library.MigrateSingleWorkScreen
import app.komnibus.feature.pulllist.PullListScreen
import app.komnibus.feature.reader.ReaderScreen
import app.komnibus.feature.workdetail.WorkDetailScreen
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object LibraryRoute
@Serializable data object PullListRoute
@Serializable data object GuidesRoute
@Serializable data object ExtensionsRoute
@Serializable data class GlobalSearchRoute(val initialQuery: String = "")
@Serializable data object LibraryMigrationHubRoute

@Serializable
data class MigrateWorkRoute(
    val workId: String,
)

@Serializable
data class SourceBrowseRoute(
    val sourceId: String,
)

@Serializable
data class WebViewSessionRoute(
    val url: String,
    val title: String = "",
)

@Serializable
data class GuideDetailRoute(
    val guideId: String,
)

@Serializable
data class WorkDetailRoute(
    val sourceId: String,
    val workKey: String,
)

@Serializable
data class ReaderRoute(
    val sourceId: String,
    val workId: String,
    val entryId: String,
    val entryKey: String,
    val title: String = "",
    val guideId: String? = null,
    val guideItemId: String? = null,
    val workKey: String? = null,
    val workTitle: String? = null,
    val coverUrl: String? = null,
    val initialPageIndex: Int? = null,
    val highlightNoteId: String? = null,
)

private enum class TopLevelDestination(
    val route: Any,
    val label: String,
    val icon: ImageVector,
) {
    HOME(HomeRoute, "Home", Icons.Rounded.Home),
    LIBRARY(LibraryRoute, "Library", Icons.Rounded.CollectionsBookmark),
    PULL_LIST(PullListRoute, "Pull List", Icons.Rounded.CalendarMonth),
    GUIDES(GuidesRoute, "Guides", Icons.Rounded.Map),
    EXTENSIONS(ExtensionsRoute, "Sources", Icons.Rounded.Extension),
}

@Composable
fun KomnibusRoot(
    pendingPartyInviteUri: String? = null,
    onConsumePartyInvite: () -> Unit = {},
    eInkModeEnabled: Boolean = false,
    isAppLocked: Boolean = false,
    appLockPinHash: String? = null,
    hiddenShelvesUnlocked: Boolean = false,
    onRequestAppUnlockBiometric: (onError: (String) -> Unit) -> Unit = {},
    onUnlockAppWithPin: () -> Unit = {},
    onRequestUnlockHiddenShelves: (onFallbackPin: (String) -> Unit) -> Unit = {},
    onUnlockHiddenShelvesWithPin: () -> Unit = {},
    onRelockHiddenShelves: () -> Unit = {},
    onReaderClosed: () -> Unit = {},
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isExpandedWidth = currentWindowAdaptiveInfo().windowSizeClass.windowWidthSizeClass == WindowWidthSizeClass.EXPANDED
    var selectedDualPaneWork by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showHiddenShelfPinDialog by remember { mutableStateOf(false) }

    val isFullScreenRoute = currentDestination?.hasRoute<ReaderRoute>() == true ||
        currentDestination?.hasRoute<WorkDetailRoute>() == true ||
        currentDestination?.hasRoute<GuideDetailRoute>() == true ||
        currentDestination?.hasRoute<SourceBrowseRoute>() == true ||
        currentDestination?.hasRoute<WebViewSessionRoute>() == true ||
        currentDestination?.hasRoute<GlobalSearchRoute>() == true ||
        currentDestination?.hasRoute<LibraryMigrationHubRoute>() == true ||
        currentDestination?.hasRoute<MigrateWorkRoute>() == true

    fun navigateTopLevel(route: Any) {
        if (currentDestination?.hasRoute(route::class) == true) return
        if (route == HomeRoute && navController.popBackStack<HomeRoute>(inclusive = false)) {
            return
        }
        navController.navigate(route) {
            popUpTo<HomeRoute> {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val content: @Composable () -> Unit = {
        NavHost(
            navController = navController,
            startDestination = HomeRoute,
            enterTransition = { if (eInkModeEnabled) EnterTransition.None else fadeIn(animationSpec = tween(130)) },
            exitTransition = { if (eInkModeEnabled) ExitTransition.None else fadeOut(animationSpec = tween(100)) },
            popEnterTransition = { if (eInkModeEnabled) EnterTransition.None else fadeIn(animationSpec = tween(120)) },
            popExitTransition = { if (eInkModeEnabled) ExitTransition.None else fadeOut(animationSpec = tween(100)) },
        ) {
            composable<HomeRoute> {
                HomeScreen(
                    onOpenExtensions = { navigateTopLevel(ExtensionsRoute) },
                    onOpenGuides = { navigateTopLevel(GuidesRoute) },
                    onOpenPullList = { navigateTopLevel(PullListRoute) },
                    onOpenGlobalSearch = { navController.navigate(GlobalSearchRoute()) },
                    onOpenGuideDetail = { guideId ->
                        navController.navigate(GuideDetailRoute(guideId))
                    },
                    onOpenWorkDetail = { sourceId, workKey ->
                        navController.navigate(WorkDetailRoute(sourceId, workKey))
                    },
                    onResumeEntry = { sourceId, workId, entryId, entryKey, title, guideId, guideItemId, coverUrl ->
                        navController.navigate(
                            ReaderRoute(
                                sourceId = sourceId,
                                workId = workId,
                                entryId = entryId,
                                entryKey = entryKey,
                                title = title,
                                guideId = guideId,
                                guideItemId = guideItemId,
                                coverUrl = coverUrl,
                            ),
                        )
                    },
                    onOpenReaderAtNote = { sourceId, workId, entryId, entryKey, title, pageIndex, noteId ->
                        navController.navigate(
                            ReaderRoute(
                                sourceId = sourceId,
                                workId = workId,
                                entryId = entryId,
                                entryKey = entryKey,
                                title = title,
                                initialPageIndex = pageIndex,
                                highlightNoteId = noteId,
                            ),
                        )
                    },
                    pendingPartyInviteUri = pendingPartyInviteUri,
                    onConsumePartyInvite = onConsumePartyInvite,
                    hiddenShelvesUnlocked = hiddenShelvesUnlocked,
                    onRelockHiddenShelves = onRelockHiddenShelves,
                )
            }
            composable<GlobalSearchRoute> { entry ->
                val args = entry.toRoute<GlobalSearchRoute>()
                GlobalSearchScreen(
                    initialQuery = args.initialQuery,
                    hiddenShelvesUnlocked = hiddenShelvesUnlocked,
                    onBack = { navController.popBackStack() },
                    onOpenWorkDetail = { sourceId, workKey ->
                        navController.navigate(WorkDetailRoute(sourceId, workKey))
                    },
                    onOpenGuideDetail = { guideId ->
                        navController.navigate(GuideDetailRoute(guideId))
                    },
                )
            }
            composable<LibraryRoute> {
                val requestUnlockHidden: () -> Unit = {
                    onRequestUnlockHiddenShelves {
                        if (!appLockPinHash.isNullOrBlank()) {
                            showHiddenShelfPinDialog = true
                        }
                    }
                }
                if (isExpandedWidth) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.weight(0.45f).fillMaxHeight()) {
                            LibraryScreen(
                                onOpenExtensions = { navigateTopLevel(ExtensionsRoute) },
                                onOpenWorkDetail = { sourceId, workKey ->
                                    selectedDualPaneWork = sourceId to workKey
                                },
                                onOpenMigrationHub = {
                                    navController.navigate(LibraryMigrationHubRoute)
                                },
                                hiddenShelvesUnlocked = hiddenShelvesUnlocked,
                                onRequestUnlockHiddenShelves = requestUnlockHidden,
                                onRelockHiddenShelves = onRelockHiddenShelves,
                            )
                        }
                        VerticalDivider()
                        Box(
                            modifier = Modifier.weight(0.55f).fillMaxHeight(),
                            contentAlignment = Alignment.Center,
                        ) {
                            val activeSelection = selectedDualPaneWork
                            if (activeSelection != null) {
                                key(activeSelection.first, activeSelection.second) {
                                    WorkDetailScreen(
                                        sourceId = activeSelection.first,
                                        workKey = activeSelection.second,
                                        onBack = { selectedDualPaneWork = null },
                                        onMigrateWork = { workId ->
                                            navController.navigate(MigrateWorkRoute(workId))
                                        },
                                        onOpenWork = { sId, wKey ->
                                            selectedDualPaneWork = sId to wKey
                                        },
                                        onOpenGuide = { gId ->
                                            navController.navigate(GuideDetailRoute(gId))
                                        },
                                        onSearchTagGlobally = { q ->
                                            navController.navigate(GlobalSearchRoute(q))
                                        },
                                        hiddenShelvesUnlocked = hiddenShelvesUnlocked,
                                        onOpenReader = { sourceId, workId, entryId, entryKey, title ->
                                            navController.navigate(
                                                ReaderRoute(
                                                    sourceId = sourceId,
                                                    workId = workId,
                                                    entryId = entryId,
                                                    entryKey = entryKey,
                                                    title = title,
                                                ),
                                            )
                                        },
                                        onOpenReaderAtNote = { sourceId, workId, entryId, entryKey, title, pageIndex, noteId ->
                                            navController.navigate(
                                                ReaderRoute(
                                                    sourceId = sourceId,
                                                    workId = workId,
                                                    entryId = entryId,
                                                    entryKey = entryKey,
                                                    title = title,
                                                    initialPageIndex = pageIndex,
                                                    highlightNoteId = noteId,
                                                ),
                                            )
                                        },
                                    )
                                }
                            } else {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(24.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CollectionsBookmark,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(48.dp),
                                    )
                                    Text(
                                        text = "Select a comic to inspect details",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    LibraryScreen(
                        onOpenExtensions = { navigateTopLevel(ExtensionsRoute) },
                        onOpenWorkDetail = { sourceId, workKey ->
                            navController.navigate(WorkDetailRoute(sourceId, workKey))
                        },
                        onOpenMigrationHub = {
                            navController.navigate(LibraryMigrationHubRoute)
                        },
                        hiddenShelvesUnlocked = hiddenShelvesUnlocked,
                        onRequestUnlockHiddenShelves = requestUnlockHidden,
                        onRelockHiddenShelves = onRelockHiddenShelves,
                    )
                }
            }
            composable<LibraryMigrationHubRoute> {
                LibraryMigrationHubScreen(
                    onBack = { navController.popBackStack() },
                    onMigrateWork = { workId ->
                        navController.navigate(MigrateWorkRoute(workId))
                    },
                    onOpenExtensions = { navigateTopLevel(ExtensionsRoute) },
                )
            }
            composable<MigrateWorkRoute> { entry ->
                val args = entry.toRoute<MigrateWorkRoute>()
                MigrateSingleWorkScreen(
                    workId = args.workId,
                    onBack = { navController.popBackStack() },
                    onMigrated = { newSourceId, newWorkKey ->
                        navController.navigate(WorkDetailRoute(newSourceId, newWorkKey)) {
                            popUpTo<MigrateWorkRoute> { inclusive = true }
                        }
                    },
                    onOpenExtensions = { navigateTopLevel(ExtensionsRoute) },
                )
            }
            composable<PullListRoute> {
                PullListScreen(
                    onOpenExtensions = { navigateTopLevel(ExtensionsRoute) },
                    onOpenWorkDetail = { sourceId, workKey ->
                        navController.navigate(WorkDetailRoute(sourceId, workKey))
                    },
                )
            }
            composable<GuidesRoute> {
                GuidesScreen(
                    onOpenExtensions = { navigateTopLevel(ExtensionsRoute) },
                    onOpenGuideDetail = { guideId ->
                        navController.navigate(GuideDetailRoute(guideId))
                    },
                )
            }
            composable<GuideDetailRoute> { entry ->
                val args = entry.toRoute<GuideDetailRoute>()
                GuideDetailScreen(
                    guideId = args.guideId,
                    onBack = { navController.popBackStack() },
                    onOpenWorkDetail = { sourceId, workKey ->
                        navController.navigate(WorkDetailRoute(sourceId, workKey))
                    },
                    onOpenReader = { sourceId, workId, entryId, entryKey, title, guideId, guideItemId, workKey, workTitle, coverUrl ->
                        navController.navigate(
                            ReaderRoute(
                                sourceId = sourceId,
                                workId = workId,
                                entryId = entryId,
                                entryKey = entryKey,
                                title = title,
                                guideId = guideId,
                                guideItemId = guideItemId,
                                workKey = workKey,
                                workTitle = workTitle,
                                coverUrl = coverUrl,
                            ),
                        )
                    },
                )
            }
            composable<ExtensionsRoute> {
                ExtensionsScreen(
                    onOpenWorkDetail = { sourceId, workKey ->
                        navController.navigate(WorkDetailRoute(sourceId, workKey))
                    },
                    onOpenSourceBrowse = { sourceId ->
                        navController.navigate(SourceBrowseRoute(sourceId))
                    },
                )
            }
            composable<SourceBrowseRoute> { entry ->
                val args = entry.toRoute<SourceBrowseRoute>()
                SourceBrowseScreen(
                    sourceId = args.sourceId,
                    onBack = { navController.popBackStack() },
                    onOpenWorkDetail = { sourceId, workKey ->
                        navController.navigate(WorkDetailRoute(sourceId, workKey))
                    },
                    onOpenWebView = { url, title ->
                        navController.navigate(WebViewSessionRoute(url, title))
                    },
                )
            }
            composable<WebViewSessionRoute> { entry ->
                val args = entry.toRoute<WebViewSessionRoute>()
                WebViewSessionScreen(
                    url = args.url,
                    title = args.title,
                    onDone = { navController.popBackStack() },
                )
            }
            composable<WorkDetailRoute> { entry ->
                val args = entry.toRoute<WorkDetailRoute>()
                WorkDetailScreen(
                    sourceId = args.sourceId,
                    workKey = args.workKey,
                    onBack = { navController.popBackStack() },
                    onMigrateWork = { workId ->
                        navController.navigate(MigrateWorkRoute(workId))
                    },
                    onOpenWork = { sId, wKey ->
                        navController.navigate(WorkDetailRoute(sId, wKey))
                    },
                    onOpenGuide = { gId ->
                        navController.navigate(GuideDetailRoute(gId))
                    },
                    onSearchTagGlobally = { q ->
                        navController.navigate(GlobalSearchRoute(q))
                    },
                    hiddenShelvesUnlocked = hiddenShelvesUnlocked,
                    onOpenReader = { sourceId, workId, entryId, entryKey, title ->
                        navController.navigate(
                            ReaderRoute(
                                sourceId = sourceId,
                                workId = workId,
                                entryId = entryId,
                                entryKey = entryKey,
                                title = title,
                            ),
                        )
                    },
                    onOpenReaderAtNote = { sourceId, workId, entryId, entryKey, title, pageIndex, noteId ->
                        navController.navigate(
                            ReaderRoute(
                                sourceId = sourceId,
                                workId = workId,
                                entryId = entryId,
                                entryKey = entryKey,
                                title = title,
                                initialPageIndex = pageIndex,
                                highlightNoteId = noteId,
                            ),
                        )
                    },
                )
            }
            composable<ReaderRoute> { entry ->
                val args = entry.toRoute<ReaderRoute>()
                ReaderScreen(
                    sourceId = args.sourceId,
                    workId = args.workId,
                    entryId = args.entryId,
                    entryKey = args.entryKey,
                    title = args.title,
                    guideId = args.guideId,
                    guideItemId = args.guideItemId,
                    workKey = args.workKey,
                    workTitle = args.workTitle,
                    coverUrl = args.coverUrl,
                    initialPageIndex = args.initialPageIndex,
                    highlightNoteId = args.highlightNoteId,
                    onReaderClosed = onReaderClosed,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }

    val adaptiveLayoutType = if (isFullScreenRoute) {
        NavigationSuiteType.None
    } else {
        NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfo())
    }

    val isHero = LocalKomnibusStyle.current == AppVisualStyle.COMIC_HERO
    val isDark = LocalKomnibusIsDark.current
    val navItemColors = NavigationSuiteDefaults.itemColors(
        navigationBarItemColors = NavigationBarItemDefaults.colors(
            selectedIconColor = if (isHero && !isDark) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = if (isHero && !isDark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        navigationRailItemColors = NavigationRailItemDefaults.colors(
            selectedIconColor = if (isHero && !isDark) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = if (isHero && !isDark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        navigationDrawerItemColors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = if (isHero && !isDark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
            selectedIconColor = if (isHero && !isDark) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTextColor = if (isHero && !isDark) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    )
    val navSuiteColors = NavigationSuiteDefaults.colors(
        navigationBarContainerColor = MaterialTheme.colorScheme.surface,
        navigationRailContainerColor = MaterialTheme.colorScheme.surface,
        navigationDrawerContainerColor = MaterialTheme.colorScheme.surface,
    )

    Box(modifier = Modifier.fillMaxSize()) {
        NavigationSuiteScaffold(
            layoutType = adaptiveLayoutType,
            navigationSuiteColors = navSuiteColors,
            navigationSuiteItems = {
                TopLevelDestination.entries.forEach { dest ->
                    val selected = currentDestination?.hasRoute(dest.route::class) == true
                    item(
                        selected = selected,
                        onClick = { navigateTopLevel(dest.route) },
                        colors = navItemColors,
                        icon = { Icon(dest.icon, contentDescription = dest.label) },
                        label = {
                            Text(
                                text = if (isHero) dest.label.uppercase() else dest.label,
                                fontWeight = if (selected || isHero) FontWeight.Bold else FontWeight.Normal,
                                fontSize = if (isHero) 11.sp else 12.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            },
        ) {
            content()
        }

        if (isAppLocked) {
            BackHandler(enabled = true) {}
            var lockMessage by remember { mutableStateOf<String?>(null) }
            var pinAttempt by remember { mutableStateOf("") }
            val blockInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .clickable(interactionSource = blockInteraction, indication = null) {},
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(56.dp),
                    )
                    Text(
                        text = "Komnibus Locked",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                    )
                    if (!lockMessage.isNullOrBlank()) {
                        Text(
                            text = lockMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Button(
                        onClick = {
                            onRequestAppUnlockBiometric { err -> lockMessage = err }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Unlock with Biometrics / Device Lock")
                    }
                    if (!appLockPinHash.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(
                            value = pinAttempt,
                            onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pinAttempt = it },
                            label = { Text("Backup PIN") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            enabled = pinAttempt.length >= 4,
                            onClick = {
                                if (AppLockPolicy.verifyPin(pinAttempt, appLockPinHash)) {
                                    pinAttempt = ""
                                    lockMessage = null
                                    onUnlockAppWithPin()
                                } else {
                                    lockMessage = "Incorrect PIN"
                                    pinAttempt = ""
                                }
                            },
                        ) {
                            Text("Unlock with PIN")
                        }
                    }
                }
            }
        }

        if (showHiddenShelfPinDialog && !appLockPinHash.isNullOrBlank()) {
            var pinInput by remember { mutableStateOf("") }
            var pinError by remember { mutableStateOf<String?>(null) }
            AlertDialog(
                onDismissRequest = { showHiddenShelfPinDialog = false },
                title = { Text("Unlock Hidden Shelves") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pinInput = it },
                            label = { Text("Backup PIN") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (!pinError.isNullOrBlank()) {
                            Text(pinError.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        enabled = pinInput.length >= 4,
                        onClick = {
                            if (AppLockPolicy.verifyPin(pinInput, appLockPinHash)) {
                                showHiddenShelfPinDialog = false
                                onUnlockHiddenShelvesWithPin()
                            } else {
                                pinError = "Incorrect PIN"
                                pinInput = ""
                            }
                        },
                    ) {
                        Text("Unlock")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showHiddenShelfPinDialog = false }) { Text("Cancel") }
                },
            )
        }
    }
}
