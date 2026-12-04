package com.example.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.ListAlt
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.AppContainer
import com.example.R
import com.example.ui.dashboard.DashboardScreen
import com.example.ui.dashboard.DashboardViewModel
import com.example.ui.jobdetail.JobDetailScreen
import com.example.ui.jobdetail.JobDetailViewModel
import com.example.ui.jobform.JobFormScreen
import com.example.ui.jobform.JobFormViewModel
import com.example.ui.map.FleetMapScreen
import com.example.ui.map.FleetMapViewModel
import com.example.ui.people.PeopleScreen
import com.example.ui.people.PeopleViewModel
import com.example.ui.photoimport.PhotoImportScreen
import com.example.ui.photoimport.PhotoImportViewModel
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import kotlinx.serialization.Serializable

sealed interface Route {
    @Serializable data object Dashboard : Route
    @Serializable data object Map : Route
    @Serializable data object People : Route
    @Serializable data object Settings : Route
    @Serializable data class JobDetail(val jobId: Long) : Route
    @Serializable data class JobForm(
        val jobId: Long = -1L,
        val prefillClientName: String = "",
        val prefillClientPhone: String = "",
        val prefillPickupAddress: String = ""
    ) : Route
    @Serializable data object PhotoImport : Route
}

private data class TopLevelTab(
    val route: Route,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val topLevelTabs = listOf(
    TopLevelTab(
        route = Route.Dashboard,
        labelRes = R.string.nav_dashboard,
        selectedIcon = Icons.Filled.ListAlt,
        unselectedIcon = Icons.Outlined.ListAlt,
        testTag = "nav_dashboard"
    ),
    TopLevelTab(
        route = Route.Map,
        labelRes = R.string.nav_map,
        selectedIcon = Icons.Filled.Map,
        unselectedIcon = Icons.Outlined.Map,
        testTag = "nav_map"
    ),
    TopLevelTab(
        route = Route.People,
        labelRes = R.string.nav_people,
        selectedIcon = Icons.Filled.Groups,
        unselectedIcon = Icons.Outlined.Groups,
        testTag = "nav_people"
    ),
    TopLevelTab(
        route = Route.Settings,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings"
    )
)

@Composable
fun FieldFleetApp(
    container: AppContainer,
    deepLinkJobId: Long?,
    onDeepLinkConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    val isTopLevel = currentDestination == null ||
        currentDestination.hasRoute<Route.Dashboard>() ||
        currentDestination.hasRoute<Route.Map>() ||
        currentDestination.hasRoute<Route.People>() ||
        currentDestination.hasRoute<Route.Settings>()

    LaunchedEffect(deepLinkJobId) {
        if (deepLinkJobId != null && deepLinkJobId > 0L) {
            navController.navigate(Route.JobDetail(deepLinkJobId)) {
                launchSingleTop = true
            }
            onDeepLinkConsumed()
        }
    }

    fun navigateTopLevel(route: Route) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 700.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavRail && isTopLevel) {
                NavigationRail {
                    topLevelTabs.forEach { tab ->
                        val selected = currentDestination?.hasRoute(tab.route::class) == true
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateTopLevel(tab.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = stringResource(tab.labelRes)
                                )
                            },
                            label = { Text(stringResource(tab.labelRes)) },
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }

            Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (!useNavRail && isTopLevel) {
                        NavigationBar {
                            topLevelTabs.forEach { tab ->
                                val selected = currentDestination?.hasRoute(tab.route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(tab.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = Route.Dashboard
                    ) {
                        composable<Route.Dashboard> {
                            val vm: DashboardViewModel = viewModel(
                                factory = DashboardViewModel.factory(
                                    jobRepository = container.jobRepository,
                                    networkMonitor = container.networkMonitor
                                )
                            )
                            DashboardScreen(
                                viewModel = vm,
                                reminderScheduler = container.reminderScheduler,
                                onOpenJobDetail = { jobId -> navController.navigate(Route.JobDetail(jobId)) },
                                onOpenMap = { navigateTopLevel(Route.Map) },
                                onAddManual = { navController.navigate(Route.JobForm(-1L)) },
                                onAddFromPhoto = { navController.navigate(Route.PhotoImport) }
                            )
                        }

                        composable<Route.Map> {
                            val appContext = LocalContext.current.applicationContext
                            val vm: FleetMapViewModel = viewModel(
                                factory = FleetMapViewModel.factory(
                                    appContext = appContext,
                                    jobRepository = container.jobRepository,
                                    trafficRoutingRepository = container.trafficRoutingRepository,
                                    optimizedRouteStore = container.optimizedRouteStore,
                                    weatherService = container.rainViewerWeatherService,
                                    offlineTileRepository = container.offlineTileRepository,
                                    settingsRepository = container.settingsRepository,
                                    networkMonitor = container.networkMonitor
                                )
                            )
                            FleetMapScreen(
                                viewModel = vm,
                                onOpenJobDetail = { jobId -> navController.navigate(Route.JobDetail(jobId)) },
                                onOpenSettings = { navigateTopLevel(Route.Settings) }
                            )
                        }

                        composable<Route.People> {
                            val vm: PeopleViewModel = viewModel(
                                factory = PeopleViewModel.factory(
                                    peopleRepository = container.peopleRepository,
                                    jobRepository = container.jobRepository
                                )
                            )
                            PeopleScreen(
                                viewModel = vm,
                                onOpenJobDetail = { jobId -> navController.navigate(Route.JobDetail(jobId)) },
                                onAddMoveForClient = { name, phone, address ->
                                    navController.navigate(
                                        Route.JobForm(
                                            jobId = -1L,
                                            prefillClientName = name,
                                            prefillClientPhone = phone,
                                            prefillPickupAddress = address
                                        )
                                    )
                                }
                            )
                        }

                        composable<Route.Settings> {
                            val vm: SettingsViewModel = viewModel(
                                factory = SettingsViewModel.factory(
                                    settingsRepository = container.settingsRepository,
                                    jobRepository = container.jobRepository,
                                    geminiScheduleAnalyzer = container.geminiScheduleAnalyzer,
                                    trafficRoutingRepository = container.trafficRoutingRepository
                                )
                            )
                            SettingsScreen(
                                viewModel = vm,
                                reminderScheduler = container.reminderScheduler
                            )
                        }

                        composable<Route.JobDetail> { entry ->
                            val args = entry.toRoute<Route.JobDetail>()
                            val vm: JobDetailViewModel = viewModel(
                                factory = JobDetailViewModel.factory(
                                    jobId = args.jobId,
                                    jobRepository = container.jobRepository,
                                    peopleRepository = container.peopleRepository,
                                    trafficRoutingRepository = container.trafficRoutingRepository,
                                    imageStorageHelper = container.imageStorageHelper,
                                    geminiJobPhotoInspector = container.geminiJobPhotoInspector
                                )
                            )
                            JobDetailScreen(
                                viewModel = vm,
                                imageStorageHelper = container.imageStorageHelper,
                                onBack = { navController.popBackStack() },
                                onEdit = { id -> navController.navigate(Route.JobForm(id)) },
                                onOpenSettings = { navigateTopLevel(Route.Settings) }
                            )
                        }

                        composable<Route.JobForm> { entry ->
                            val args = entry.toRoute<Route.JobForm>()
                            val vm: JobFormViewModel = viewModel(
                                factory = JobFormViewModel.factory(
                                    editingJobId = args.jobId.takeIf { it > 0L },
                                    prefillClientName = args.prefillClientName,
                                    prefillClientPhone = args.prefillClientPhone,
                                    prefillPickupAddress = args.prefillPickupAddress,
                                    jobRepository = container.jobRepository,
                                    peopleRepository = container.peopleRepository,
                                    settingsRepository = container.settingsRepository
                                )
                            )
                            JobFormScreen(
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                                onSaved = {
                                    navController.popBackStack(Route.Dashboard, inclusive = false)
                                }
                            )
                        }

                        composable<Route.PhotoImport> {
                            val vm: PhotoImportViewModel = viewModel(
                                factory = PhotoImportViewModel.factory(
                                    imageStorageHelper = container.imageStorageHelper,
                                    geminiScheduleAnalyzer = container.geminiScheduleAnalyzer,
                                    jobRepository = container.jobRepository,
                                    settingsRepository = container.settingsRepository
                                )
                            )
                            PhotoImportScreen(
                                viewModel = vm,
                                imageStorageHelper = container.imageStorageHelper,
                                onBack = { navController.popBackStack() },
                                onOpenSettings = { navigateTopLevel(Route.Settings) },
                                onSavedToDashboard = {
                                    navController.popBackStack(Route.Dashboard, inclusive = false)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
