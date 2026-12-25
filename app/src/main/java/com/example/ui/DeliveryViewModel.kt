package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DEFAULT_RIDER_SLOTS
import com.example.data.DeliveryOrder
import com.example.data.DeliveryRepository
import com.example.data.GeoPointData
import com.example.data.LocationHelper
import com.example.data.OrderStatus
import com.example.data.Rider
import com.example.data.RiderSlot
import com.example.data.SHOP_NAME
import com.example.data.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface DeliveryEvent {
    data class ShowMessage(val message: String, val isError: Boolean = false) : DeliveryEvent
    data class OrderPlaced(
        val orderId: String,
        val whatsappPhone: String?,
        val whatsappMessage: String,
    ) : DeliveryEvent
}

class DeliveryViewModel(
    private val repository: DeliveryRepository,
    val currentUserId: String,
) : ViewModel() {

    val activeRidersState: StateFlow<UiState<List<Rider>>> = repository.observeActiveRiders()
        .map<List<Rider>, UiState<List<Rider>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing active riders", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load riders"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val customerOrdersState: StateFlow<UiState<List<DeliveryOrder>>> =
        repository.observeCustomerOrders(currentUserId)
            .map<List<DeliveryOrder>, UiState<List<DeliveryOrder>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing customer orders", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load your orders"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    val assignedRiderOrdersState: StateFlow<UiState<List<DeliveryOrder>>> =
        repository.observeAssignedRiderOrders(currentUserId)
            .map<List<DeliveryOrder>, UiState<List<DeliveryOrder>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing assigned rider orders", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load rider deliveries"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    private val _events = MutableSharedFlow<DeliveryEvent>()
    val events: SharedFlow<DeliveryEvent> = _events.asSharedFlow()

    private val _isPlacingOrder = MutableStateFlow(false)
    val isPlacingOrder: StateFlow<Boolean> = _isPlacingOrder.asStateFlow()

    private val _isSavingRider = MutableStateFlow(false)
    val isSavingRider: StateFlow<Boolean> = _isSavingRider.asStateFlow()

    private val _isGpsBroadcasting = MutableStateFlow(false)
    val isGpsBroadcasting: StateFlow<Boolean> = _isGpsBroadcasting.asStateFlow()

    private val _broadcastingRiderId = MutableStateFlow<String?>(null)
    val broadcastingRiderId: StateFlow<String?> = _broadcastingRiderId.asStateFlow()

    private val _lastRiderLocation = MutableStateFlow<GeoPointData?>(null)
    val lastRiderLocation: StateFlow<GeoPointData?> = _lastRiderLocation.asStateFlow()

    private var gpsJob: Job? = null

    fun observeOrderById(orderId: String): StateFlow<UiState<DeliveryOrder?>> =
        repository.observeOrder(orderId)
            .map<DeliveryOrder?, UiState<DeliveryOrder?>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing order $orderId", rootError)
                emit(UiState.Error(rootError.message ?: "Unable to track order"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    fun observeRiderById(riderId: String): StateFlow<UiState<Rider?>> =
        repository.observeRider(riderId)
            .map<Rider?, UiState<Rider?>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing rider $riderId", rootError)
                emit(UiState.Error(rootError.message ?: "Unable to track rider"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    fun placeOrder(
        customerName: String,
        phone: String,
        address: String,
        food: String,
        totalText: String,
        riderSlot: RiderSlot,
        assignedRider: Rider?,
        customerLocation: GeoPointData?,
    ) {
        val parsedTotal = totalText.trim().replace(",", "").toDoubleOrNull()
        if (customerName.isBlank()) {
            emitError("Please enter your name.")
            return
        }
        if (phone.trim().length < 7) {
            emitError("Please enter a valid mobile number.")
            return
        }
        if (address.trim().length < 3) {
            emitError("Please enter a complete delivery address.")
            return
        }
        if (food.trim().length < 2) {
            emitError("Please enter the food items you want to order.")
            return
        }
        if (parsedTotal == null || parsedTotal < 0.0) {
            emitError("Please enter a valid total amount in Rs.")
            return
        }

        viewModelScope.launch {
            _isPlacingOrder.value = true
            val result = repository.placeOrder(
                customerName = customerName,
                phone = phone,
                address = address,
                food = food,
                total = parsedTotal,
                riderSlot = riderSlot,
                assignedRider = assignedRider,
                customerLocation = customerLocation,
            )
            _isPlacingOrder.value = false
            result.onSuccess { orderId ->
                val totalDisplay = if (parsedTotal % 1.0 == 0.0) parsedTotal.toInt().toString() else parsedTotal.toString()
                val msg = buildString {
                    appendLine("NEW FOOD ORDER")
                    appendLine("Shop: $SHOP_NAME")
                    appendLine("Order: $orderId")
                    appendLine("Customer: ${customerName.trim()}")
                    appendLine("Phone: ${phone.trim()}")
                    appendLine("Address: ${address.trim()}")
                    appendLine("Food: ${food.trim()}")
                    appendLine("Total: Rs $totalDisplay")
                    appendLine("Rider: ${riderSlot.displayName}")
                    append("Open rider app to accept and start delivery.")
                }
                _events.emit(
                    DeliveryEvent.OrderPlaced(
                        orderId = orderId,
                        whatsappPhone = assignedRider?.whatsapp?.takeIf { it.isNotBlank() },
                        whatsappMessage = msg
                    )
                )
            }.onFailure { err ->
                emitError(err.localizedMessage ?: "Failed to place order. Please try again.")
            }
        }
    }

    fun registerOrUpdateRider(
        slot: RiderSlot,
        whatsapp: String,
        available: Boolean,
    ) {
        if (whatsapp.trim().length < 7) {
            emitError("Enter a valid WhatsApp number with country code (e.g., 923001234567).")
            return
        }
        viewModelScope.launch {
            _isSavingRider.value = true
            val result = repository.saveRiderProfile(slot, whatsapp, available)
            _isSavingRider.value = false
            result.onSuccess {
                _events.emit(DeliveryEvent.ShowMessage("${slot.displayName} saved and active."))
            }.onFailure { err ->
                emitError(err.localizedMessage ?: "Could not save rider profile.")
            }
        }
    }

    fun setRiderAvailability(riderId: String, available: Boolean) {
        viewModelScope.launch {
            val result = repository.updateRiderAvailability(riderId, available)
            result.onFailure { err ->
                emitError(err.localizedMessage ?: "Could not update availability.")
            }
        }
    }

    fun updateOrderStatus(orderId: String, riderId: String?, newStatus: OrderStatus) {
        viewModelScope.launch {
            val result = repository.updateOrderStatus(orderId, newStatus)
            result.onSuccess {
                if (newStatus == OrderStatus.DELIVERED && !riderId.isNullOrBlank()) {
                    repository.updateRiderAvailability(riderId, true)
                }
                _events.emit(DeliveryEvent.ShowMessage("Order updated to ${newStatus.label}."))
            }.onFailure { err ->
                emitError(err.localizedMessage ?: "Could not update order status.")
            }
        }
    }

    fun cancelOrder(orderId: String) {
        viewModelScope.launch {
            val result = repository.cancelOrder(orderId)
            result.onSuccess {
                _events.emit(DeliveryEvent.ShowMessage("Order cancelled."))
            }.onFailure { err ->
                emitError(err.localizedMessage ?: "Could not cancel order.")
            }
        }
    }

    fun startLiveLocationBroadcast(context: Context, riderSlot: RiderSlot) {
        if (_isGpsBroadcasting.value) return
        val appContext = context.applicationContext
        _isGpsBroadcasting.value = true
        _broadcastingRiderId.value = riderSlot.id
        gpsJob?.cancel()
        gpsJob = viewModelScope.launch {
            // Immediate fix first so customers see the pin right away
            val initialFix = LocationHelper.getCurrentLocation(appContext)
            if (initialFix != null) {
                _lastRiderLocation.value = initialFix
                repository.pushRiderLocation(riderSlot.id, initialFix.latitude, initialFix.longitude)
                    .onFailure { err ->
                        emitError(err.localizedMessage ?: "Save your rider profile first before sharing GPS.")
                    }
            }
            LocationHelper.observeLocationUpdates(appContext)
                .catch { error ->
                    if (error is CancellationException) throw error
                    Log.w(TAG, "GPS stream stopped", error)
                    _isGpsBroadcasting.value = false
                    _broadcastingRiderId.value = null
                    emitError(error.localizedMessage ?: "GPS updates unavailable.")
                }
                .collect { point ->
                    _lastRiderLocation.value = point
                    repository.pushRiderLocation(riderSlot.id, point.latitude, point.longitude)
                        .onFailure { err ->
                            Log.w(TAG, "Failed pushing GPS point", err)
                        }
                }
        }
        viewModelScope.launch {
            _events.emit(DeliveryEvent.ShowMessage("Live GPS broadcast started for ${riderSlot.displayName}."))
        }
    }

    fun stopLiveLocationBroadcast() {
        gpsJob?.cancel()
        gpsJob = null
        _isGpsBroadcasting.value = false
        _broadcastingRiderId.value = null
        viewModelScope.launch {
            _events.emit(DeliveryEvent.ShowMessage("Live GPS broadcast stopped."))
        }
    }

    fun findSlot(riderId: String): RiderSlot =
        DEFAULT_RIDER_SLOTS.firstOrNull { it.id == riderId } ?: DEFAULT_RIDER_SLOTS.first()

    private fun emitError(message: String) {
        viewModelScope.launch {
            _events.emit(DeliveryEvent.ShowMessage(message, isError = true))
        }
    }

    override fun onCleared() {
        super.onCleared()
        gpsJob?.cancel()
    }

    private companion object {
        const val TAG = "DeliveryVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
