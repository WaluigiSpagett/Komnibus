package app.komnibus.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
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
@Serializable data object GlobalSearchRoute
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
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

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
            launchSingleTop = true
        }
    }

    val content: @Composable () -> Unit = {
        NavHost(
            navController = navController,
            startDestination = HomeRoute,
            enterTransition = { fadeIn(animationSpec = tween(130)) },
            exitTransition = { fadeOut(animationSpec = tween(100)) },
            popEnterTransition = { fadeIn(animationSpec = tween(120)) },
            popExitTransition = { fadeOut(animationSpec = tween(100)) },
        ) {
            composable<HomeRoute> {
                HomeScreen(
                    onOpenExtensions = { navigateTopLevel(ExtensionsRoute) },
                    onOpenGuides = { navigateTopLevel(GuidesRoute) },
                    onOpenPullList = { navigateTopLevel(PullListRoute) },
                    onOpenGlobalSearch = { navController.navigate(GlobalSearchRoute) },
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
                )
            }
            composable<GlobalSearchRoute> {
                GlobalSearchScreen(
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
                LibraryScreen(
                    onOpenExtensions = { navigateTopLevel(ExtensionsRoute) },
                    onOpenWorkDetail = { sourceId, workKey ->
                        navController.navigate(WorkDetailRoute(sourceId, workKey))
                    },
                    onOpenMigrationHub = {
                        navController.navigate(LibraryMigrationHubRoute)
                    },
                )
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
}
