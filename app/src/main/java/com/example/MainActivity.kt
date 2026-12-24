package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.local.AppThemeMode
import com.example.data.local.SessionPreferences
import com.example.data.local.cashier.CashierDatabase
import com.example.data.local.cashier.CashierLocalRepository
import com.example.data.repository.FirestoreWarehouseRepository
import com.example.ui.ApotekViewModel
import com.example.ui.CashierViewModel
import com.example.ui.components.ShareAndSyncSheet
import com.example.ui.components.WarehouseBadge
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CashierScreen
import com.example.ui.screens.ExpiryMonitorScreen
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.PbfSuppliersScreen
import com.example.ui.screens.RestockWatchScreen
import com.example.ui.screens.WarehouseLogScreen
import com.example.ui.theme.ApotekKuTheme
import com.example.ui.theme.ApotekStatusColors
import com.example.util.configureAppCheck
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
private sealed interface WarehouseRoute {
    @Serializable data object Inventory : WarehouseRoute
    @Serializable data object Suppliers : WarehouseRoute
    @Serializable data object Restock : WarehouseRoute
    @Serializable data object Expiry : WarehouseRoute
    @Serializable data object Mutations : WarehouseRoute
    @Serializable data object Cashier : WarehouseRoute
}

private fun NavDestination?.warehouseTabIndex(): Int = when {
    this == null -> 0
    hasRoute<WarehouseRoute.Inventory>() -> 0
    hasRoute<WarehouseRoute.Suppliers>() -> 1
    hasRoute<WarehouseRoute.Restock>() -> 2
    hasRoute<WarehouseRoute.Expiry>() -> 3
    hasRoute<WarehouseRoute.Mutations>() -> 4
    hasRoute<WarehouseRoute.Cashier>() -> 5
    else -> 0
}

private data class WarehouseTabItem(
    val route: WarehouseRoute,
    val label: String,
    val iconRes: Int,
    val badgeCount: Int = 0,
    val testTag: String
)

private fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            val sessionPrefs = remember(applicationContext) {
                SessionPreferences(applicationContext)
            }
            val themeMode by sessionPrefs.themeMode.collectAsStateWithLifecycle(
                initialValue = AppThemeMode.SYSTEM
            )
            val systemDark = isSystemInDarkTheme()
            val isDarkTheme = when (themeMode) {
                AppThemeMode.SYSTEM -> systemDark
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }
            val scope = rememberCoroutineScope()
            val view = LocalView.current

            if (!view.isInEditMode) {
                DisposableEffect(view, isDarkTheme) {
                    val controller = WindowCompat.getInsetsController(window, view)
                    val wantLightIcons = !isDarkTheme
                    if (controller.isAppearanceLightStatusBars != wantLightIcons) {
                        controller.isAppearanceLightStatusBars = wantLightIcons
                    }
                    if (controller.isAppearanceLightNavigationBars != wantLightIcons) {
                        controller.isAppearanceLightNavigationBars = wantLightIcons
                    }
                    onDispose {}
                }
            }

            ApotekKuTheme(darkTheme = isDarkTheme) {
                AppRoot(
                    sessionPrefs = sessionPrefs,
                    themeMode = themeMode,
                    isDarkTheme = isDarkTheme,
                    onSelectThemeMode = { nextMode ->
                        scope.launch { sessionPrefs.setThemeMode(nextMode) }
                    }
                )
            }
        }
    }
}

@Composable
private fun AppRoot(
    sessionPrefs: SessionPreferences,
    themeMode: AppThemeMode,
    isDarkTheme: Boolean,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    auth: FirebaseAuth = Firebase.auth
) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            val appContext = LocalContext.current.applicationContext
            val configuredDb = remember(user.uid, appContext) {
                FirestoreWarehouseRepository.createConfiguredFirestore(appContext)
            }
            val sharedRepo = remember(user.uid, sessionPrefs, configuredDb) {
                FirestoreWarehouseRepository(
                    db = configuredDb,
                    sessionPrefs = sessionPrefs
                )
            }
            val updateManager = remember(user.uid, appContext, configuredDb) {
                com.example.update.AppUpdateManager(
                    context = appContext,
                    firestore = configuredDb
                )
            }
            val displayName = remember(user.displayName, user.email) {
                user.displayName
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: user.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
                    ?: "Petugas Gudang"
            }
            val viewModel: ApotekViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        ApotekViewModel(
                            repository = sharedRepo,
                            currentUserId = user.uid,
                            currentUserName = displayName,
                            currentUserEmail = user.email.orEmpty(),
                            appContext = app.applicationContext
                        )
                    }
                }
            )
            val cashierViewModel: CashierViewModel = viewModel(
                key = "${user.uid}_cashier",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val cashierDao = CashierDatabase.getInstance(app).cashierDao()
                        CashierViewModel(
                            localRepository = CashierLocalRepository(
                                dao = cashierDao,
                                pendingQueueStore = com.example.data.local.cashier.SharedPreferencesPendingQueueStore(app)
                            ),
                            warehouseRepository = sharedRepo,
                            currentUserId = user.uid,
                            currentUserName = displayName
                        )
                    }
                }
            )
            WarehouseAppShell(
                viewModel = viewModel,
                cashierViewModel = cashierViewModel,
                updateManager = updateManager,
                themeMode = themeMode,
                isDarkTheme = isDarkTheme,
                onSelectThemeMode = onSelectThemeMode
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WarehouseAppShell(
    viewModel: ApotekViewModel,
    cashierViewModel: CashierViewModel,
    updateManager: com.example.update.AppUpdateManager,
    themeMode: AppThemeMode,
    isDarkTheme: Boolean,
    onSelectThemeMode: (AppThemeMode) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val cashierState by cashierViewModel.uiState.collectAsStateWithLifecycle()
    val updateState by updateManager.state.collectAsStateWithLifecycle()
    val showUpdateSheet by updateManager.isSheetVisible.collectAsStateWithLifecycle()
    val updateScope = rememberCoroutineScope()
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isOnCashier = currentDestination?.hasRoute<WarehouseRoute.Cashier>() == true
    var showShareAndSyncSheet by remember { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        updateManager.checkForUpdates(manual = false)
    }

    LaunchedEffect(
        uiState.activeWarehouse?.id,
        uiState.activeWarehouse?.name,
        uiState.activeWarehouse?.memberUids,
        uiState.medicines
    ) {
        val wh = uiState.activeWarehouse
        if (wh != null) {
            cashierViewModel.updateWarehouseContext(
                warehouseId = wh.id,
                warehouseName = wh.name,
                memberUids = wh.memberUids,
                medicines = uiState.medicines
            )
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    LaunchedEffect(cashierState.statusMessage) {
        val msg = cashierState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            cashierViewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(cashierState.errorMessage) {
        val msg = cashierState.errorMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            cashierViewModel.clearErrorMessage()
        }
    }

    val lowStockCount = uiState.lowStockMedicines.size
    val expiryAlertCount = uiState.expiredBatchCount + uiState.criticalBatchCount
    val totalAlerts = lowStockCount + expiryAlertCount

    val inventoryTabLabel = stringResource(R.string.nav_inventory)
    val pbfTabLabel = stringResource(R.string.nav_pbf)
    val restockTabLabel = stringResource(R.string.nav_restock)
    val tabs = remember(lowStockCount, expiryAlertCount, inventoryTabLabel, pbfTabLabel, restockTabLabel) {
        listOf(
            WarehouseTabItem(
                route = WarehouseRoute.Inventory,
                label = inventoryTabLabel,
                iconRes = R.drawable.ic_inventory,
                testTag = "nav_tab_inventory"
            ),
            WarehouseTabItem(
                route = WarehouseRoute.Suppliers,
                label = pbfTabLabel,
                iconRes = R.drawable.ic_pbf_sources,
                testTag = "nav_tab_pbf"
            ),
            WarehouseTabItem(
                route = WarehouseRoute.Restock,
                label = restockTabLabel,
                iconRes = R.drawable.ic_restock_list,
                badgeCount = lowStockCount,
                testTag = "nav_tab_restock"
            ),
            WarehouseTabItem(
                route = WarehouseRoute.Expiry,
                label = "Kadaluarsa",
                iconRes = R.drawable.ic_event_busy,
                badgeCount = expiryAlertCount,
                testTag = "nav_tab_expiry"
            ),
            WarehouseTabItem(
                route = WarehouseRoute.Mutations,
                label = "Mutasi",
                iconRes = R.drawable.ic_swap_vert,
                testTag = "nav_tab_mutations"
            )
        )
    }

    fun navigateToTab(route: WarehouseRoute) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 680.dp

        Scaffold(
            contentWindowInsets = WindowInsets.statusBars,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                Column {
                    TopAppBar(
                        navigationIcon = {
                            if (isOnCashier) {
                                IconButton(
                                    onClick = { navController.popBackStack() },
                                    modifier = Modifier.testTag("topbar_back_from_cashier")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Kembali ke gudang"
                                    )
                                }
                            }
                        },
                        title = {
                            if (isOnCashier) {
                                Column {
                                    Text(
                                        text = stringResource(R.string.nav_cashier),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(R.string.cashier_offline_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                Column {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.app_name),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        WarehouseBadge()
                                    }
                                    val warehouseSubtitle = uiState.activeWarehouse?.let { wh ->
                                        "${wh.name} • ${wh.memberUids.size} perangkat"
                                    } ?: stringResource(R.string.tagline_realtime)
                                    Text(
                                        text = warehouseSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        },
                        actions = {
                            if (!isOnCashier) {
                                IconButton(
                                    onClick = {
                                        navController.navigate(WarehouseRoute.Cashier) {
                                            launchSingleTop = true
                                        }
                                    },
                                    modifier = Modifier.testTag("topbar_cashier_button")
                                ) {
                                    BadgedBox(
                                        badge = {
                                            if (cashierState.pendingSaleCount > 0) {
                                                Badge(
                                                    containerColor = ApotekStatusColors.Warning,
                                                    contentColor = MaterialTheme.colorScheme.surface
                                                ) {
                                                    Text(cashierState.pendingSaleCount.toString())
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_point_of_sale),
                                            contentDescription = "Buka Kasir Offline"
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = {
                                    val nextMode = if (isDarkTheme) AppThemeMode.LIGHT else AppThemeMode.DARK
                                    onSelectThemeMode(nextMode)
                                    viewModel.showMessage(
                                        if (nextMode == AppThemeMode.DARK) "Tema gelap aktif" else "Tema terang aktif"
                                    )
                                },
                                modifier = Modifier.testTag("topbar_theme_toggle_button")
                            ) {
                                Icon(
                                    painter = painterResource(
                                        if (isDarkTheme) R.drawable.ic_light_mode else R.drawable.ic_dark_mode
                                    ),
                                    contentDescription = if (isDarkTheme) "Beralih ke tema terang" else "Beralih ke tema gelap"
                                )
                            }
                            if (!isOnCashier) {
                                IconButton(
                                    onClick = { showShareAndSyncSheet = true },
                                    modifier = Modifier.testTag("topbar_share_sync_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = "Bagikan APK & sinkron realtime"
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.triggerManualAlertCheck() },
                                    modifier = Modifier.testTag("topbar_alert_button")
                                ) {
                                    BadgedBox(
                                        badge = {
                                            if (totalAlerts > 0) {
                                                Badge { Text(totalAlerts.toString()) }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Notifications,
                                            contentDescription = "Cek notifikasi stok & kadaluarsa"
                                        )
                                    }
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                        )
                    )
                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                    )
                }
            },
            bottomBar = {
                if (!useNavRail && !isOnCashier) {
                    Column {
                        HorizontalDivider(
                            thickness = 0.6.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        )
                        NavigationBar(
                            windowInsets = WindowInsets.navigationBars,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            tonalElevation = 0.dp
                        ) {
                            tabs.forEach { tab ->
                                val selected = currentDestination?.hasRoute(tab.route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTab(tab.route) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    icon = {
                                        BadgedBox(
                                            badge = {
                                                if (tab.badgeCount > 0) {
                                                    Badge { Text(tab.badgeCount.toString()) }
                                                }
                                            }
                                        ) {
                                            Icon(
                                                painter = painterResource(tab.iconRes),
                                                contentDescription = tab.label
                                            )
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail && !isOnCashier) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Spacer(Modifier.width(4.dp))
                        tabs.forEach { tab ->
                            val selected = currentDestination?.hasRoute(tab.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (tab.badgeCount > 0) {
                                                Badge { Text(tab.badgeCount.toString()) }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            painter = painterResource(tab.iconRes),
                                            contentDescription = tab.label
                                        )
                                    }
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        NavigationRailItem(
                            selected = false,
                            onClick = {
                                navController.navigate(WarehouseRoute.Cashier) {
                                    launchSingleTop = true
                                }
                            },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (cashierState.pendingSaleCount > 0) {
                                            Badge(
                                                containerColor = ApotekStatusColors.Warning,
                                                contentColor = MaterialTheme.colorScheme.surface
                                            ) {
                                                Text(cashierState.pendingSaleCount.toString())
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_point_of_sale),
                                        contentDescription = stringResource(R.string.nav_cashier)
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.nav_cashier)) },
                            modifier = Modifier.testTag("nav_rail_cashier")
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    val syncError = uiState.syncError
                    if (syncError != null && !isOnCashier) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            shape = MaterialTheme.shapes.medium,
                            color = ApotekStatusColors.DangerBg
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Warning,
                                        contentDescription = null,
                                        tint = ApotekStatusColors.Danger
                                    )
                                    Text(
                                        text = syncError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ApotekStatusColors.Danger,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(onClick = { viewModel.retrySync() }) {
                                    Text("Coba Lagi", color = ApotekStatusColors.Danger)
                                }
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        val transitionSpec = tween<androidx.compose.ui.unit.IntOffset>(
                            durationMillis = 190,
                            easing = FastOutSlowInEasing
                        )
                        val fadeInSpec = tween<Float>(
                            durationMillis = 190,
                            easing = FastOutSlowInEasing
                        )
                        val fadeOutSpec = tween<Float>(
                            durationMillis = 140,
                            easing = FastOutSlowInEasing
                        )
                        NavHost(
                            navController = navController,
                            startDestination = WarehouseRoute.Inventory,
                            enterTransition = {
                                val fromIndex = initialState.destination.warehouseTabIndex()
                                val toIndex = targetState.destination.warehouseTabIndex()
                                val forward = toIndex >= fromIndex
                                fadeIn(animationSpec = fadeInSpec) + slideInHorizontally(
                                    animationSpec = transitionSpec,
                                    initialOffsetX = { fullWidth ->
                                        if (forward) fullWidth / 16 else -fullWidth / 16
                                    }
                                )
                            },
                            exitTransition = {
                                val fromIndex = initialState.destination.warehouseTabIndex()
                                val toIndex = targetState.destination.warehouseTabIndex()
                                val forward = toIndex >= fromIndex
                                fadeOut(animationSpec = fadeOutSpec) + slideOutHorizontally(
                                    animationSpec = transitionSpec,
                                    targetOffsetX = { fullWidth ->
                                        if (forward) -fullWidth / 24 else fullWidth / 24
                                    }
                                )
                            },
                            popEnterTransition = {
                                fadeIn(animationSpec = fadeInSpec) + slideInHorizontally(
                                    animationSpec = transitionSpec,
                                    initialOffsetX = { fullWidth -> -fullWidth / 16 }
                                )
                            },
                            popExitTransition = {
                                fadeOut(animationSpec = fadeOutSpec) + slideOutHorizontally(
                                    animationSpec = transitionSpec,
                                    targetOffsetX = { fullWidth -> fullWidth / 24 }
                                )
                            }
                        ) {
                            composable<WarehouseRoute.Inventory> {
                                InventoryScreen(
                                    medicines = uiState.medicines,
                                    displayItems = uiState.medicineDisplayItems,
                                    availableSuppliers = uiState.availableSuppliers,
                                    lowStockCount = lowStockCount,
                                    totalUnits = uiState.totalUnitsInWarehouse,
                                    totalValuation = uiState.totalWarehouseValuation,
                                    pendingScanResult = uiState.pendingScanResult,
                                    invoiceScanState = uiState.invoiceScanState,
                                    packageScanState = uiState.packageScanState,
                                    onScanBarcode = { code, quickOut ->
                                        viewModel.handleWarehouseBarcodeScan(code, quickOut)
                                    },
                                    onClearPendingScan = viewModel::clearPendingScanResult,
                                    onAnalyzeInvoicePhoto = viewModel::analyzeInvoicePhoto,
                                    onAnalyzeInvoicePhotos = viewModel::analyzeInvoicePhotos,
                                    onAppendInvoicePhotos = viewModel::appendInvoicePhotos,
                                    onRetryInvoiceScan = viewModel::retryLastInvoicePhoto,
                                    onConfirmInvoiceIntake = { inv, sup, lines ->
                                        val metaEntries = lines
                                            .filter { it.included && it.quantity > 0 && it.invoiceItemName.isNotBlank() }
                                            .map { line ->
                                                val normalizedName = com.example.util.MedicineMatcher
                                                    .formatCleanDisplayName(line.invoiceItemName)
                                                com.example.data.local.cashier.InvoicePbfDiscountMeta(
                                                    medicineId = if (line.forceCreateNew) null else line.matchedMedicineId,
                                                    medicineName = normalizedName,
                                                    hnaPerUnit = line.hnaPerUnit,
                                                    discountPercent = line.discountPercent,
                                                    supplierName = sup,
                                                    retailUnitsPerPack = if (!line.conversionApplied && line.retailUnitsPerPack > 1) {
                                                        line.retailUnitsPerPack
                                                    } else {
                                                        1
                                                    },
                                                    retailUnitName = line.retailUnitName.trim().ifBlank { "Strip" },
                                                    updateDiscountMeta = !line.skipPbfDiscountUpdate
                                                )
                                            }
                                        viewModel.confirmInvoiceIntake(inv, sup, lines) {
                                            cashierViewModel.recordInvoiceDiscountMetadata(metaEntries)
                                        }
                                    },
                                    onResetInvoiceScan = viewModel::resetInvoiceScanState,
                                    onAnalyzePackagePhoto = viewModel::analyzePackagePhoto,
                                    onAnalyzeSecondPackageSide = viewModel::analyzeSecondPackageSide,
                                    onResetPackageScan = viewModel::resetPackageScanState,
                                    onSaveMedicine = viewModel::saveMedicine,
                                    onSaveMedicineWithDiscountMeta = { med, meta ->
                                        viewModel.saveMedicine(med) { saved ->
                                            if (meta != null) {
                                                if (meta.status == com.example.data.local.cashier.PbfDiscountStatus.UNRECORDED) {
                                                    if (meta.updateDiscountMeta) {
                                                        cashierViewModel.updatePbfDiscountStatus(
                                                            medicineId = saved.id,
                                                            status = com.example.data.local.cashier.PbfDiscountStatus.UNRECORDED,
                                                            discountPercent = 0.0
                                                        )
                                                    }
                                                    if (meta.retailUnitsPerPack > 1) {
                                                        cashierViewModel.recordInvoiceDiscountMetadata(
                                                            entries = listOf(
                                                                meta.copy(
                                                                    medicineId = saved.id,
                                                                    medicineName = com.example.util.MedicineMatcher
                                                                        .formatCleanDisplayName(saved.name),
                                                                    updateDiscountMeta = false
                                                                )
                                                            ),
                                                            syncToCloud = false
                                                        )
                                                    }
                                                } else {
                                                    cashierViewModel.recordInvoiceDiscountMetadata(
                                                        entries = listOf(
                                                            meta.copy(
                                                                medicineId = saved.id,
                                                                medicineName = com.example.util.MedicineMatcher
                                                                    .formatCleanDisplayName(saved.name)
                                                            )
                                                        ),
                                                        syncToCloud = true
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    onAdjustStock = viewModel::adjustStock,
                                    onDeleteMedicine = viewModel::deleteMedicine,
                                    onCheckAlertsNow = viewModel::triggerManualAlertCheck,
                                    onOpenRestockWatch = { navigateToTab(WarehouseRoute.Restock) },
                                    isBatchSaving = uiState.isBatchSaving,
                                    onCommitStockOpname = viewModel::commitStockOpname,
                                    onCommitMultiItemOut = viewModel::commitMultiItemOut,
                                    cashierProductsById = remember(cashierState.products) {
                                        cashierState.products.associateBy { it.medicineId }
                                    },
                                    onUpdateCashierPricingAndRetail = { medicineId, buyDisc, includeTax, marginPct, sellPrice, hasCustomSell, unitsPerPack, retailUnit, retailPrice, hasCustomRetail ->
                                        cashierViewModel.updateProductPricingAndRetail(
                                            medicineId = medicineId,
                                            buyDiscountPercent = buyDisc,
                                            includeTax11 = includeTax,
                                            marginPercent = marginPct,
                                            sellPrice = sellPrice,
                                            hasCustomSellPrice = hasCustomSell,
                                            unitsPerPack = unitsPerPack,
                                            retailUnitName = retailUnit,
                                            retailSellPrice = retailPrice,
                                            hasCustomRetailPrice = hasCustomRetail,
                                            fallbackMedicine = uiState.medicines.firstOrNull { it.id == medicineId }
                                        )
                                    },
                                    onUpdatePbfDiscountStatus = cashierViewModel::updatePbfDiscountStatus
                                )
                            }
                            composable<WarehouseRoute.Suppliers> {
                                PbfSuppliersScreen(
                                    pbfGroups = uiState.pbfMedicineItems,
                                    pbfOptions = uiState.pbfFilterOptions,
                                    distinctPbfCount = uiState.distinctPbfCount,
                                    multiPbfMedicineCount = uiState.multiPbfMedicineCount,
                                    medicines = uiState.medicines,
                                    invoiceArchives = uiState.invoiceArchives,
                                    priceComparisons = uiState.pbfPriceComparisons,
                                    warehouseName = uiState.activeWarehouse?.name.orEmpty(),
                                    onShowMessage = viewModel::showMessage
                                )
                            }
                            composable<WarehouseRoute.Restock> {
                                RestockWatchScreen(
                                    medicines = uiState.lowStockMedicines,
                                    pbfGroups = uiState.pbfMedicineItems,
                                    allMedicines = uiState.medicines,
                                    warehouseName = uiState.activeWarehouse?.name.orEmpty(),
                                    onShowMessage = viewModel::showMessage
                                )
                            }
                            composable<WarehouseRoute.Expiry> {
                                ExpiryMonitorScreen(
                                    batchItems = uiState.batchExpiryItems,
                                    expiredCount = uiState.expiredBatchCount,
                                    criticalCount = uiState.criticalBatchCount,
                                    warningCount = uiState.warningBatchCount,
                                    safeCount = uiState.safeBatchCount,
                                    pbfGroups = uiState.pbfMedicineItems,
                                    onWithdrawBatch = viewModel::withdrawExpiredBatch
                                )
                            }
                            composable<WarehouseRoute.Mutations> {
                                WarehouseLogScreen(
                                    categoryStats = uiState.categoryStats,
                                    movements = uiState.stockMovements,
                                    autoNotifyEnabled = uiState.autoNotifyEnabled,
                                    themeMode = themeMode,
                                    warehouseName = uiState.activeWarehouse?.name,
                                    memberCount = uiState.activeWarehouse?.memberUids?.size ?: 1,
                                    isCleaningMovements = uiState.isCleaningMovements,
                                    onToggleAutoNotify = viewModel::toggleAutoNotification,
                                    onSelectThemeMode = onSelectThemeMode,
                                    onTriggerAlertCheck = viewModel::triggerManualAlertCheck,
                                    onOpenShareAndSync = { showShareAndSyncSheet = true },
                                    onCleanupOldMovements = viewModel::cleanupOldMovements,
                                    medicines = uiState.medicines,
                                    batchExpiryItems = uiState.batchExpiryItems,
                                    invoiceArchives = uiState.invoiceArchives,
                                    priceComparisons = uiState.pbfPriceComparisons,
                                    onShowMessage = viewModel::showMessage
                                )
                            }
                            composable<WarehouseRoute.Cashier> {
                                CashierScreen(
                                    uiState = cashierState,
                                    onBack = { navController.popBackStack() },
                                    onAddProduct = cashierViewModel::addProductToCart,
                                    onScanBarcode = cashierViewModel::addByBarcode,
                                    onIncrementCartItem = cashierViewModel::incrementCartItem,
                                    onDecrementCartItem = cashierViewModel::decrementCartItem,
                                    onRemoveCartItem = cashierViewModel::removeCartItem,
                                    onClearCart = cashierViewModel::clearCart,
                                    onCompleteSale = { method, discount, paid, note ->
                                        cashierViewModel.completeSale(method, discount, paid, note)
                                    },
                                    onDismissReceipt = cashierViewModel::dismissReceipt,
                                    onVoidPendingSale = cashierViewModel::voidPendingSale,
                                    onSyncCloseShift = {
                                        cashierViewModel.syncCloseShiftToWarehouse()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showShareAndSyncSheet) {
        ShareAndSyncSheet(
            warehouse = uiState.activeWarehouse,
            currentUserId = uiState.currentUserId,
            currentUserName = uiState.currentUserName,
            currentUserEmail = uiState.currentUserEmail,
            isJoiningWarehouse = uiState.isJoiningWarehouse,
            isSharingApk = uiState.isSharingApk,
            onShareApk = viewModel::shareApkToOtherDevice,
            onJoinByCode = { code ->
                viewModel.joinWarehouseByInviteCode(code) {
                    showShareAndSyncSheet = false
                }
            },
            onSwitchToPersonal = {
                viewModel.switchToPersonalWarehouse()
                showShareAndSyncSheet = false
            },
            onShowMessage = viewModel::showMessage,
            onDismiss = { showShareAndSyncSheet = false },
            onExportPricingBackup = cashierViewModel::exportPricingBackupJson,
            onImportPricingBackup = cashierViewModel::importPricingBackupJson,
            updateState = updateState,
            onCheckForUpdates = {
                updateScope.launch {
                    updateManager.checkForUpdates(manual = true) { msg ->
                        viewModel.showMessage(msg)
                    }
                }
            },
            onShowUpdateSheet = { updateManager.showSheet() }
        )
    }

    if (showUpdateSheet) {
        com.example.ui.components.AppUpdateBottomSheet(
            state = updateState,
            onStartDownload = { release ->
                updateManager.startDownload(updateScope, release)
            },
            onCancelDownload = updateManager::cancelDownload,
            onDismiss = updateManager::dismissSheet,
            onOpenDownloadedApk = {
                val opened = updateManager.openDownloadedApk()
                if (!opened) {
                    viewModel.showMessage("Tidak dapat membuka folder Unduhan atau browser.")
                }
            },
            onOpenInBrowser = { url ->
                val opened = updateManager.openInBrowser(url)
                if (!opened) {
                    viewModel.showMessage("Link unduhan APK tidak valid.")
                }
            }
        )
    }
}
