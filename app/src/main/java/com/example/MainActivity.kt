package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.local.NexusDatabase
import com.example.data.local.PreferencesManager
import com.example.data.repository.FirestoreRepository
import com.example.data.repository.GeoRepository
import com.example.data.repository.NexusAiRepository
import com.example.ui.NexusViewModel
import com.example.ui.ai.NexusAiScreen
import com.example.ui.ar.ArNavigationScreen
import com.example.ui.auth.AuthScreen
import com.example.ui.earth.EarthIntelligenceScreen
import com.example.ui.hub.HubScreen
import com.example.ui.map.MapScreen
import com.example.ui.theme.NexusMapsTheme
import com.example.util.LocationAndSensorTracker
import com.example.util.configureAppCheck
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

const val ROUTE_MAP = "map"
const val ROUTE_EARTH = "earth"
const val ROUTE_AI = "ai"
const val ROUTE_AR = "ar"
const val ROUTE_HUB = "hub"

private data class NavDestinationItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val NAV_ITEMS = listOf(
    NavDestinationItem(ROUTE_MAP, "Map", Icons.Filled.Map, Icons.Outlined.Map, "nav_map"),
    NavDestinationItem(ROUTE_EARTH, "Earth", Icons.Filled.Public, Icons.Outlined.Public, "nav_earth"),
    NavDestinationItem(ROUTE_AI, "Nexus AI", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_ai"),
    NavDestinationItem(ROUTE_AR, "AR HUD", Icons.Filled.ViewInAr, Icons.Outlined.ViewInAr, "nav_ar"),
    NavDestinationItem(ROUTE_HUB, "Hub", Icons.Filled.Explore, Icons.Outlined.Explore, "nav_hub"),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            AppRoot()
        }
    }
}

@Composable
fun AppRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        NexusMapsTheme {
            AuthScreen(
                onAuthSuccess = { currentUser = Firebase.auth.currentUser }
            )
        }
    } else {
        val uid = user.uid
        key(uid) {
            NexusAuthenticatedApp(currentUserId = uid)
        }
    }
}

@Composable
fun NexusAuthenticatedApp(currentUserId: String) {
    val context = LocalContext.current
    val viewModel: NexusViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val firestoreDb = FirebaseFirestore.getInstance(databaseId)
                val roomDb = NexusDatabase.getInstance(app)
                val geoRepo = GeoRepository(roomDb.offlineDao())
                val firestoreRepo = FirestoreRepository(firestoreDb)
                val aiRepo = NexusAiRepository(geoRepo)
                val prefs = PreferencesManager(app)
                val tracker = LocationAndSensorTracker(app)
                NexusViewModel(
                    geoRepository = geoRepo,
                    firestoreRepository = firestoreRepo,
                    aiRepository = aiRepo,
                    preferencesManager = prefs,
                    locationTracker = tracker,
                    currentUserId = currentUserId,
                )
            }
        }
    )

    val settings by viewModel.localSettings.collectAsStateWithLifecycle()
    val statusToast by viewModel.statusToast.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_MAP

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.onLocationPermissionResult(granted)
    }

    LaunchedEffect(Unit) {
        val fineGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (fineGranted || coarseGranted) {
            viewModel.onLocationPermissionResult(true)
        }
    }

    LaunchedEffect(statusToast) {
        val msg = statusToast
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusToast()
        }
    }

    fun navigateToRoute(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    NexusMapsTheme(themePreference = settings.themePreference) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            windowInsets = WindowInsets.navigationBars,
                        ) {
                            NAV_ITEMS.forEach { item ->
                                val selected = currentRoute == item.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToRoute(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label,
                                        )
                                    },
                                    label = { Text(item.label) },
                                    modifier = Modifier.testTag(item.testTag),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (useRail) {
                        NavigationRail(
                            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                        ) {
                            NAV_ITEMS.forEach { item ->
                                val selected = currentRoute == item.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateToRoute(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label,
                                        )
                                    },
                                    label = { Text(item.label) },
                                    modifier = Modifier.testTag(item.testTag),
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_MAP,
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    ) {
                        composable(ROUTE_MAP) {
                            MapScreen(
                                viewModel = viewModel,
                                onOpenAr = { navigateToRoute(ROUTE_AR) },
                                onRequestLocationPermission = {
                                    locationPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                        )
                                    )
                                },
                            )
                        }
                        composable(ROUTE_EARTH) {
                            EarthIntelligenceScreen(
                                viewModel = viewModel,
                                onJumpToMap = { pt ->
                                    viewModel.updateMapViewport(pt, 12)
                                    navigateToRoute(ROUTE_MAP)
                                },
                            )
                        }
                        composable(ROUTE_AI) {
                            NexusAiScreen(
                                viewModel = viewModel,
                                onOpenPlaceOnMap = { place ->
                                    viewModel.selectPlace(place)
                                    navigateToRoute(ROUTE_MAP)
                                },
                                onNavigateToPlace = { place ->
                                    viewModel.navigateToPlace(place)
                                    navigateToRoute(ROUTE_MAP)
                                },
                            )
                        }
                        composable(ROUTE_AR) {
                            ArNavigationScreen(
                                viewModel = viewModel,
                                onBackToMap = { navigateToRoute(ROUTE_MAP) },
                            )
                        }
                        composable(ROUTE_HUB) {
                            HubScreen(
                                viewModel = viewModel,
                                onOpenPlaceOnMap = { place ->
                                    viewModel.selectPlace(place)
                                    navigateToRoute(ROUTE_MAP)
                                },
                                onJumpToCachedRoute = {
                                    navigateToRoute(ROUTE_MAP)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
