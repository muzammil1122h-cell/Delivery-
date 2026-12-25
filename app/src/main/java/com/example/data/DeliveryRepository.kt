package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class DeliveryRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to continue.")
    }

    // --- Riders ---

    fun observeActiveRiders(): Flow<List<Rider>> = flow {
        val uid = requireUserId()
        val path = "riders"
        emitAll(
            db.collection(path)
                .whereEqualTo("active", true)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Rider::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeRider(riderId: String): Flow<Rider?> = flow {
        val uid = requireUserId()
        val safeId = riderId.ifBlank { "rider_1" }
        val path = "riders/$safeId"
        emitAll(
            db.collection("riders").document(safeId)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        Rider::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveRiderProfile(
        riderSlot: RiderSlot,
        whatsapp: String,
        available: Boolean
    ): Result<Unit> {
        val path = "riders/${riderSlot.id}"
        return try {
            val uid = requireUserId()
            val cleanWa = whatsapp.trim()
            require(cleanWa.length in 7..20 && cleanWa.matches(Regex("^[+]?[0-9\\s\\-]+$"))) {
                "Enter a valid WhatsApp number with country code (7-20 digits)."
            }
            val docRef = db.collection("riders").document(riderSlot.id)
            val existing = docRef.get().await()
            if (existing.exists()) {
                val existingOwner = existing.getString("ownerId")
                if (!existingOwner.isNullOrBlank() && existingOwner != uid) {
                    return Result.failure(
                        IllegalStateException("${riderSlot.displayName} is already registered by another account.")
                    )
                }
                docRef.update(
                    mapOf(
                        "name" to riderSlot.displayName,
                        "whatsapp" to cleanWa,
                        "available" to available,
                        "active" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                val payload = mapOf(
                    "ownerId" to uid,
                    "name" to riderSlot.displayName,
                    "whatsapp" to cleanWa,
                    "available" to available,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateRiderAvailability(riderId: String, available: Boolean): Result<Unit> {
        val path = "riders/$riderId"
        return try {
            requireUserId()
            require(riderId.isNotBlank()) { "Rider ID cannot be blank." }
            db.collection("riders").document(riderId).update(
                mapOf(
                    "available" to available,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun pushRiderLocation(
        riderId: String,
        latitude: Double,
        longitude: Double
    ): Result<Unit> {
        val path = "riders/$riderId"
        return try {
            requireUserId()
            require(latitude in -90.0..90.0 && longitude in -180.0..180.0) {
                "Invalid GPS coordinates."
            }
            db.collection("riders").document(riderId).update(
                mapOf(
                    "latitude" to latitude,
                    "longitude" to longitude,
                    "lastUpdated" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "available" to true,
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Orders ---

    fun observeCustomerOrders(userId: String): Flow<List<DeliveryOrder>> = flow {
        val uid = requireUserId()
        if (uid != userId) return@flow
        val path = "orders"
        emitAll(
            db.collection(path)
                .whereEqualTo("customerId", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DeliveryOrder::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAssignedRiderOrders(riderOwnerUid: String): Flow<List<DeliveryOrder>> = flow {
        val uid = requireUserId()
        if (uid != riderOwnerUid) return@flow
        val path = "orders"
        emitAll(
            db.collection(path)
                .whereEqualTo("riderOwnerId", riderOwnerUid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DeliveryOrder::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeOrder(orderId: String): Flow<DeliveryOrder?> = flow {
        val uid = requireUserId()
        if (orderId.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "orders/$orderId"
        emitAll(
            db.collection("orders").document(orderId)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        DeliveryOrder::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun placeOrder(
        customerName: String,
        phone: String,
        address: String,
        food: String,
        total: Double,
        riderSlot: RiderSlot,
        assignedRider: Rider?,
        customerLocation: GeoPointData?,
    ): Result<String> {
        var docPath = "orders"
        return try {
            val uid = requireUserId()
            val cleanName = customerName.trim()
            val cleanPhone = phone.trim()
            val cleanAddress = address.trim()
            val cleanFood = food.trim()

            require(cleanName.length in 1..80) { "Customer name must be 1-80 characters." }
            require(cleanPhone.length in 7..20) { "Enter a valid mobile number (7-20 characters)." }
            require(cleanAddress.length in 3..240) { "Enter a complete delivery address." }
            require(cleanFood.length in 2..400) { "Describe your food items." }
            require(total in 0.0..1_000_000.0) { "Total amount must be between Rs 0 and 1,000,000." }

            val docRef = db.collection("orders").document()
            docPath = docRef.path

            val rawMap = linkedMapOf<String, Any?>(
                "customerId" to uid,
                "customerName" to cleanName,
                "phone" to cleanPhone,
                "address" to cleanAddress,
                "food" to cleanFood,
                "total" to total,
                "riderId" to riderSlot.id,
                "riderName" to riderSlot.displayName,
                "riderOwnerId" to assignedRider?.ownerId?.takeIf { it.isNotBlank() },
                "status" to OrderStatus.NEW_ORDER.label,
                "customerLat" to customerLocation?.latitude?.takeIf { it in -90.0..90.0 },
                "customerLng" to customerLocation?.longitude?.takeIf { it in -180.0..180.0 },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            // Strip null optional keys so Firestore rules (!('field' in data) || ...) pass cleanly
            @Suppress("UNCHECKED_CAST")
            val payload = rawMap.filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateOrderStatus(orderId: String, newStatus: OrderStatus): Result<Unit> {
        val path = "orders/$orderId"
        return try {
            requireUserId()
            require(orderId.isNotBlank()) { "Order ID cannot be blank." }
            db.collection("orders").document(orderId).update(
                mapOf(
                    "status" to newStatus.label,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun cancelOrder(orderId: String): Result<Unit> =
        updateOrderStatus(orderId, OrderStatus.CANCELLED)
}
