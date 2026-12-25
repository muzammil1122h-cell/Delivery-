package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.DEFAULT_RIDER_SLOTS
import com.example.data.DeliveryOrder
import com.example.data.GeoPointData
import com.example.data.LocationHelper
import com.example.data.OrderStatus
import com.example.data.Rider
import com.example.data.RiderSlot
import com.example.data.UiState
import com.example.ui.components.CompactActionButton
import com.example.ui.components.ErrorBanner
import com.example.ui.components.LivePulseDot
import com.example.ui.components.MonoBadge
import com.example.ui.components.StatusBadge
import com.example.ui.components.formatOrderTime
import com.example.ui.components.formatRs
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.WhatsAppGreen
import java.util.Locale

@Composable
fun RiderScreen(
    currentUserId: String,
    activeRidersState: UiState<List<Rider>>,
    assignedOrdersState: UiState<List<DeliveryOrder>>,
    isSavingRider: Boolean,
    isGpsBroadcasting: Boolean,
    broadcastingRiderId: String?,
    lastRiderLocation: GeoPointData?,
    onRegisterRider: (RiderSlot, String, Boolean) -> Unit,
    onToggleAvailability: (String, Boolean) -> Unit,
    onStartGps: (RiderSlot) -> Unit,
    onStopGps: () -> Unit,
    onUpdateOrderStatus: (String, String?, OrderStatus) -> Unit,
    onOpenTracking: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    val activeRidersMap = remember(activeRidersState) {
        when (activeRidersState) {
            is UiState.Success -> activeRidersState.data.associateBy { it.id }
            else -> emptyMap()
        }
    }

    var selectedSlotId by rememberSaveable { mutableStateOf(DEFAULT_RIDER_SLOTS.first().id) }
    var whatsapp by rememberSaveable { mutableStateOf("") }
    var available by rememberSaveable { mutableStateOf(true) }

    val selectedSlot = DEFAULT_RIDER_SLOTS.firstOrNull { it.id == selectedSlotId }
        ?: DEFAULT_RIDER_SLOTS.first()
    val existingRiderDoc = activeRidersMap[selectedSlot.id]
    val ownedByMe = existingRiderDoc == null || existingRiderDoc.ownerId == currentUserId

    LaunchedEffect(existingRiderDoc?.id, existingRiderDoc?.whatsapp, existingRiderDoc?.available) {
        if (existingRiderDoc != null && existingRiderDoc.ownerId == currentUserId) {
            whatsapp = existingRiderDoc.whatsapp
            available = existingRiderDoc.available
        }
    }

    val gpsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            onStartGps(selectedSlot)
        }
    }

    val onStartGpsClick: () -> Unit = {
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (hasFine || hasCoarse) {
            onStartGps(selectedSlot)
        } else {
            gpsPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Rider Registration Card
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.TwoWheeler,
                                    contentDescription = "Rider profile",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.rider_dashboard_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Register your rider slot & WhatsApp dispatch",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Slot Picker Chips
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DEFAULT_RIDER_SLOTS.forEach { slot ->
                                val selected = selectedSlotId == slot.id
                                FilterChip(
                                    selected = selected,
                                    onClick = { selectedSlotId = slot.id },
                                    label = {
                                        Text(
                                            text = slot.displayName,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("rider_slot_${slot.id}")
                                )
                            }
                        }

                        if (!ownedByMe) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "${selectedSlot.displayName} is already registered to another Google account. Select another slot.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = whatsapp,
                            onValueChange = { whatsapp = it },
                            label = { Text("WhatsApp Number (with country code)") },
                            placeholder = { Text("923001234567") },
                            leadingIcon = { Icon(Icons.Rounded.Chat, contentDescription = null) },
                            singleLine = true,
                            enabled = ownedByMe,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("rider_whatsapp_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Available for deliveries",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (available) "Shown as online to customers" else "Paused",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = available,
                                enabled = ownedByMe,
                                onCheckedChange = { checked ->
                                    available = checked
                                    if (existingRiderDoc != null && existingRiderDoc.ownerId == currentUserId) {
                                        onToggleAvailability(selectedSlot.id, checked)
                                    }
                                },
                                modifier = Modifier.testTag("rider_availability_switch")
                            )
                        }

                        Button(
                            onClick = { onRegisterRider(selectedSlot, whatsapp, available) },
                            enabled = ownedByMe && !isSavingRider,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("save_rider_button")
                        ) {
                            if (isSavingRider) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Saving...")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Save,
                                    contentDescription = "Save Rider Profile",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.register_rider), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }

            // Live GPS Broadcast Card
            item {
                val activeHere = isGpsBroadcasting && broadcastingRiderId == selectedSlot.id
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = if (activeHere)
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                    else
                        MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = if (activeHere) 1.5.dp else 1.dp,
                        color = if (activeHere)
                            MaterialTheme.colorScheme.tertiary
                        else
                            MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (activeHere) {
                                LivePulseDot(color = MaterialTheme.colorScheme.tertiary)
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.GpsOff,
                                    contentDescription = "GPS inactive",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (activeHere) "Broadcasting Live GPS" else "Live GPS Tracking",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (activeHere) {
                                        "Updating ${selectedSlot.displayName} every 10m move"
                                    } else {
                                        "Share real-time location with waiting customers"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        val displayLoc = lastRiderLocation
                            ?: existingRiderDoc?.let { r ->
                                if (r.latitude != null && r.longitude != null)
                                    GeoPointData(r.latitude, r.longitude)
                                else null
                            }

                        displayLoc?.let { loc ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.GpsFixed,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%.5f, %.5f", loc.latitude, loc.longitude),
                                            fontFamily = JetBrainsMono,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    existingRiderDoc?.lastUpdated?.let { ts ->
                                        Text(
                                            text = formatOrderTime(ts),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        if (activeHere) {
                            OutlinedButton(
                                onClick = onStopGps,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("stop_gps_button")
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = "Stop GPS", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.stop_live_location), style = MaterialTheme.typography.labelLarge)
                            }
                        } else {
                            Button(
                                onClick = onStartGpsClick,
                                enabled = ownedByMe && existingRiderDoc != null,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                    contentColor = MaterialTheme.colorScheme.onTertiary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("start_gps_button")
                            ) {
                                Icon(Icons.Rounded.GpsFixed, contentDescription = "Start GPS", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.start_live_location), style = MaterialTheme.typography.labelLarge)
                            }
                            if (existingRiderDoc == null) {
                                Text(
                                    text = "Save your rider profile above first to enable GPS sharing.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            // Assigned Orders Header
            item {
                Text(
                    text = "Assigned Deliveries",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            when (assignedOrdersState) {
                UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                is UiState.Error -> {
                    item { ErrorBanner(message = assignedOrdersState.message) }
                }

                is UiState.Success -> {
                    val orders = assignedOrdersState.data
                    if (orders.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.empty_rider_orders_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(R.string.empty_rider_orders_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    } else {
                        items(orders, key = { it.id }) { order ->
                            RiderOrderCard(
                                order = order,
                                onUpdateStatus = { nextStatus ->
                                    onUpdateOrderStatus(order.id, order.riderId, nextStatus)
                                },
                                onCall = { LocationHelper.launchDialer(context, order.phone) },
                                onWhatsApp = {
                                    LocationHelper.launchWhatsApp(
                                        context = context,
                                        phoneRaw = order.phone,
                                        message = "Hi ${order.customerName}, I'm ${order.riderName} from MOJ Workshop & Colony delivering your order (${order.food})."
                                    )
                                },
                                onNavigate = {
                                    val lat = order.customerLat
                                    val lng = order.customerLng
                                    if (lat != null && lng != null) {
                                        LocationHelper.launchExternalMaps(context, lat, lng, order.address)
                                    } else {
                                        onOpenTracking(order.id)
                                    }
                                },
                                onOpenTracking = { onOpenTracking(order.id) }
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun RiderOrderCard(
    order: DeliveryOrder,
    onUpdateStatus: (OrderStatus) -> Unit,
    onCall: () -> Unit,
    onWhatsApp: () -> Unit,
    onNavigate: () -> Unit,
    onOpenTracking: () -> Unit,
) {
    val status = order.parsedStatus
    Surface(
        onClick = onOpenTracking,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rider_order_${order.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MonoBadge(text = "#${order.id.take(6).uppercase()}")
                    Text(
                        text = formatRs(order.total),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                StatusBadge(status = status)
            }

            Text(
                text = order.food,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(16.dp)
                )
                Column {
                    Text(
                        text = "${order.customerName} • ${order.phone}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = order.address,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Contact Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompactActionButton(
                    icon = Icons.Rounded.Call,
                    label = "Call",
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    onClick = onCall,
                    testTag = "rider_call_${order.id}",
                    modifier = Modifier.weight(1f)
                )
                CompactActionButton(
                    icon = Icons.Rounded.Chat,
                    label = "WhatsApp",
                    containerColor = WhatsAppGreen,
                    contentColor = Color.White,
                    onClick = onWhatsApp,
                    testTag = "rider_whatsapp_${order.id}",
                    modifier = Modifier.weight(1f)
                )
                CompactActionButton(
                    icon = Icons.Rounded.Map,
                    label = "Map",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    onClick = onNavigate,
                    testTag = "rider_map_${order.id}",
                    modifier = Modifier.weight(1f)
                )
            }

            // Status Workflow CTA
            if (status != OrderStatus.DELIVERED && status != OrderStatus.CANCELLED) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (status == OrderStatus.NEW_ORDER) {
                        Button(
                            onClick = { onUpdateStatus(OrderStatus.ACCEPTED) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("accept_order_${order.id}")
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Accept Order", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (status == OrderStatus.NEW_ORDER || status == OrderStatus.ACCEPTED) {
                        Button(
                            onClick = { onUpdateStatus(OrderStatus.ON_THE_WAY) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("start_delivery_${order.id}")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Start Delivery", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (status == OrderStatus.ON_THE_WAY || status == OrderStatus.ACCEPTED) {
                        Button(
                            onClick = { onUpdateStatus(OrderStatus.DELIVERED) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("mark_delivered_${order.id}")
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Delivered", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}
