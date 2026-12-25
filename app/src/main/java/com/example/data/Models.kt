package com.example.data

import android.util.Log
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

const val SHOP_NAME = "MOJ Workshop & Colony"

data class RiderSlot(
    val id: String,
    val displayName: String,
    val subtitle: String,
)

val DEFAULT_RIDER_SLOTS = listOf(
    RiderSlot(id = "rider_1", displayName = "Rider 1", subtitle = "Workshop Main Express"),
    RiderSlot(id = "rider_2", displayName = "Rider 2", subtitle = "Colony North Loop"),
    RiderSlot(id = "rider_3", displayName = "Rider 3", subtitle = "Colony South Loop"),
)

data class QuickMenuItem(
    val title: String,
    val priceRs: Int,
)

val QUICK_MENU_ITEMS = listOf(
    QuickMenuItem("Chicken Biryani", 450),
    QuickMenuItem("Beef Karahi (Half)", 1100),
    QuickMenuItem("Zinger Burger", 380),
    QuickMenuItem("Club Sandwich", 320),
    QuickMenuItem("Garlic Naan x2", 120),
    QuickMenuItem("Cold Drink 1.5L", 220),
)

enum class OrderStatus(val label: String, val stepIndex: Int) {
    NEW_ORDER("New Order", 0),
    ACCEPTED("Accepted", 1),
    ON_THE_WAY("On the Way", 2),
    DELIVERED("Delivered", 3),
    CANCELLED("Cancelled", -1);

    companion object {
        fun fromRaw(raw: String): OrderStatus =
            entries.firstOrNull { it.label.equals(raw, ignoreCase = true) || it.name == raw }
                ?: NEW_ORDER
    }
}

@Keep
@IgnoreExtraProperties
data class Rider(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val name: String = "",
    val whatsapp: String = "",
    val available: Boolean = true,
    val active: Boolean = true,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @ServerTimestamp val lastUpdated: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class DeliveryOrder(
    @DocumentId val id: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val phone: String = "",
    val address: String = "",
    val food: String = "",
    val total: Double = 0.0,
    val riderId: String = "rider_1",
    val riderName: String = "Rider 1",
    val riderOwnerId: String? = null,
    val status: String = OrderStatus.NEW_ORDER.label,
    val customerLat: Double? = null,
    val customerLng: Double? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedStatus: OrderStatus
        get() = OrderStatus.fromRaw(status)
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = try {
        FirebaseAuth.getInstance().currentUser
    } catch (_: Exception) {
        null
    }

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}
