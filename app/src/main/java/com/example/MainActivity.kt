package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeliveryDining
import androidx.compose.material.icons.outlined.Fastfood
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.DeliveryDining
import androidx.compose.material.icons.rounded.Fastfood
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.DeliveryRepository
import com.example.data.LocationHelper
import com.example.data.OrderStatus
import com.example.data.SHOP_NAME
import com.example.data.UiState
import com.example.ui.DeliveryEvent
import com.example.ui.DeliveryViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.components.ProfileBottomSheet
import com.example.ui.screens.OrderScreen
import com.example.ui.screens.OrdersScreen
import com.example.ui.screens.RiderScreen
import com.example.ui.screens.TrackingScreen
import com.example.ui.theme.MojDeliveryTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MojDeliveryTheme {
                MojDeliveryApp()
            }
        }
    }
}

private enum class AppTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    ORDER("order", R.string.nav_order, Icons.Rounded.Fastfood, Icons.Outlined.Fastfood),
    ORDERS("orders", R.string.nav_orders, Icons.Rounded.ReceiptLong, Icons.Outlined.ReceiptLong),
    RIDER("rider", R.string.nav_rider, Icons.Rounded.DeliveryDining, Icons.Outlined.DeliveryDining),
}

@Composable
private fun MojDeliveryApp() {
    var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedDeliveryShell(user = user)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedDeliveryShell(user: FirebaseUser) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: DeliveryViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                DeliveryViewModel(DeliveryRepository(db), user.uid)
            }
        }
    )

    val activeRidersState by viewModel.activeRidersState.collectAsStateWithLifecycle()
    val customerOrdersState by viewModel.customerOrdersState.collectAsStateWithLifecycle()
    val assignedOrdersState by viewModel.assignedRiderOrdersState.collectAsStateWithLifecycle()
    val isPlacingOrder by viewModel.isPlacingOrder.collectAsStateWithLifecycle()
    val isSavingRider by viewModel.isSavingRider.collectAsStateWithLifecycle()
    val isGpsBroadcasting by viewModel.isGpsBroadcasting.collectAsStateWithLifecycle()
    val broadcastingRiderId by viewModel.broadcastingRiderId.collectAsStateWithLifecycle()
    val lastRiderLocation by viewModel.lastRiderLocation.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(AppTab.ORDER) }
    var trackingOrderId by rememberSaveable { mutableStateOf<String?>(null) }
    var showProfileSheet by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is DeliveryEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
                is DeliveryEvent.OrderPlaced -> {
                    snackbarHostState.showSnackbar("Order placed! Opening live tracking.")
                    if (!event.whatsappPhone.isNullOrBlank()) {
                        LocationHelper.launchWhatsApp(
                            context = context,
                            phoneRaw = event.whatsappPhone,
                            message = event.whatsappMessage
                        )
                    }
                    trackingOrderId = event.orderId
                    currentTab = AppTab.ORDERS
                }
            }
        }
    }

    val activeCustomerOrderCount = (customerOrdersState as? UiState.Success)?.data?.count {
        it.parsedStatus != OrderStatus.DELIVERED && it.parsedStatus != OrderStatus.CANCELLED
    } ?: 0
    val activeRiderOrderCount = (assignedOrdersState as? UiState.Success)?.data?.count {
        it.parsedStatus != OrderStatus.DELIVERED && it.parsedStatus != OrderStatus.CANCELLED
    } ?: 0

    // If tracking a specific order, show full-screen TrackingScreen with back navigation
    val trackedId = trackingOrderId
    if (trackedId != null) {
        TrackingScreen(
            orderId = trackedId,
            viewModel = viewModel,
            onBack = { trackingOrderId = null }
        )
        return
    }

    // Back from secondary tabs returns to Order tab
    if (currentTab != AppTab.ORDER) {
        BackHandler { currentTab = AppTab.ORDER }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                        shape = MaterialTheme.shapes.medium
                    )
                }
            },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = when (currentTab) {
                                AppTab.ORDER -> SHOP_NAME
                                AppTab.ORDERS -> "My Orders"
                                AppTab.RIDER -> stringResource(R.string.rider_dashboard_title)
                            },
                            style = MaterialTheme.typography.headlineSmall
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = { showProfileSheet = true },
                            modifier = Modifier.testTag("profile_button")
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    val initial = user.displayName?.firstOrNull()?.uppercase()
                                    if (initial != null) {
                                        Text(
                                            text = initial,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.AccountCircle,
                                            contentDescription = "Account profile",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            val badgeCount = when (tab) {
                                AppTab.ORDERS -> activeCustomerOrderCount
                                AppTab.RIDER -> activeRiderOrderCount
                                AppTab.ORDER -> 0
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (badgeCount > 0) {
                                                Badge(
                                                    containerColor = MaterialTheme.colorScheme.primary,
                                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                                ) {
                                                    Text("$badgeCount")
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    }
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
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
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.size(12.dp))
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("rail_${tab.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (currentTab) {
                        AppTab.ORDER -> OrderScreen(
                            defaultCustomerName = user.displayName.orEmpty(),
                            activeRidersState = activeRidersState,
                            isPlacingOrder = isPlacingOrder,
                            onPlaceOrder = { name, phone, address, food, total, slot, rider, loc ->
                                viewModel.placeOrder(name, phone, address, food, total, slot, rider, loc)
                            }
                        )
                        AppTab.ORDERS -> OrdersScreen(
                            ordersState = customerOrdersState,
                            onOrderClick = { id -> trackingOrderId = id },
                            onGoToOrder = { currentTab = AppTab.ORDER }
                        )
                        AppTab.RIDER -> RiderScreen(
                            currentUserId = user.uid,
                            activeRidersState = activeRidersState,
                            assignedOrdersState = assignedOrdersState,
                            isSavingRider = isSavingRider,
                            isGpsBroadcasting = isGpsBroadcasting,
                            broadcastingRiderId = broadcastingRiderId,
                            lastRiderLocation = lastRiderLocation,
                            onRegisterRider = { slot, wa, avail ->
                                viewModel.registerOrUpdateRider(slot, wa, avail)
                            },
                            onToggleAvailability = { riderId, avail ->
                                viewModel.setRiderAvailability(riderId, avail)
                            },
                            onStartGps = { slot ->
                                viewModel.startLiveLocationBroadcast(context, slot)
                            },
                            onStopGps = { viewModel.stopLiveLocationBroadcast() },
                            onUpdateOrderStatus = { orderId, riderId, nextStatus ->
                                viewModel.updateOrderStatus(orderId, riderId, nextStatus)
                            },
                            onOpenTracking = { id -> trackingOrderId = id }
                        )
                    }
                }
            }
        }
    }

    if (showProfileSheet) {
        ProfileBottomSheet(
            user = user,
            customerOrderCount = (customerOrdersState as? UiState.Success)?.data?.size ?: 0,
            riderOrderCount = (assignedOrdersState as? UiState.Success)?.data?.size ?: 0,
            onDismiss = { showProfileSheet = false },
            onSignOut = {
                showProfileSheet = false
                viewModel.stopLiveLocationBroadcast()
                signOutUser(credentialManager = credentialManager, scope = scope)
            }
        )
    }
}
