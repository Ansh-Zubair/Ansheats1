package com.ansheats.core.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val phone: String = "",
    val passwordHash: String = "",
    val role: String = "CUSTOMER",
    val walletBalance: Double = 0.0,
    val language: String = "en",
    val accountStatus: String = "ACTIVE",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Restaurant(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val name: String = "",
    val cuisine: String = "",
    val description: String = "",
    val address: String = "",
    val lat: Double = 30.7333,
    val lng: Double = 76.7794,
    val phone: String = "",
    val virtualNumber: String = "",
    val kycPan: String = "",
    val kycFssai: String = "",
    val kycGstin: String = "",
    val kycBankAccount: String = "",
    val kycIfsc: String = "",
    val kycShopPhotoUri: String = "",
    val kycStatus: String = "PENDING",
    val openStatus: Boolean = true,
    val rating: Double = 4.6,
    val prepTimeMins: Long = 25L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MenuItem(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val restaurantId: String = "",
    val name: String = "",
    val description: String = "",
    val category: String = "Mains",
    val price: Double = 0.0,
    val veg: Boolean = true,
    val available: Boolean = true,
    val prepMins: Long = 15L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DeliveryPartner(
    @DocumentId val id: String = "",
    val driverUid: String = "",
    val fullName: String = "",
    val phone: String = "",
    val vehicleType: String = "BIKE",
    val vehicleNumber: String = "",
    val kycAadhaar: String = "",
    val kycLicense: String = "",
    val kycRcNumber: String = "",
    val kycBankUpi: String = "",
    val kycPhotoUri: String = "",
    val kycStatus: String = "PENDING",
    val onlineStatus: Boolean = false,
    val activeGigSlot: String = "",
    val activeGigEndEpochMs: Long = 0L,
    val currentLat: Double = 30.7333,
    val currentLng: Double = 76.7794,
    val currentHeading: Double = 0.0,
    val virtualNumber: String = "",
    val totalEarnings: Double = 0.0,
    val withdrawableBalance: Double = 0.0,
    val totalDeliveries: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GigBooking(
    @DocumentId val id: String = "",
    val driverUid: String = "",
    val slotLabel: String = "",
    val dateKey: String = "",
    val startHourIst: Long = 8L,
    val endHourIst: Long = 10L,
    val endEpochMs: Long = 0L,
    val nightFareEligible: Boolean = false,
    val status: String = "BOOKED",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Order(
    @DocumentId val id: String = "",
    val customerUid: String = "",
    val restaurantId: String = "",
    val restaurantOwnerUid: String = "",
    val restaurantName: String = "",
    val restaurantAddress: String = "",
    val restaurantLat: Double = 30.7333,
    val restaurantLng: Double = 76.7794,
    val restaurantVirtualPhone: String = "",
    val driverUid: String = "",
    val driverName: String = "",
    val driverVirtualPhone: String = "",
    val customerName: String = "",
    val customerAddress: String = "",
    val customerLat: Double = 30.7300,
    val customerLng: Double = 76.7700,
    val customerVirtualPhone: String = "",
    val itemsSummary: String = "",
    val itemTotal: Double = 0.0,
    val platformFee: Double = 9.0,
    val supplyFee: Double = 12.0,
    val donateFee: Double = 3.0,
    val distanceKm: Double = 0.0,
    val deliveryFee: Double = 0.0,
    val nightFareBonus: Double = 0.0,
    val kmBonus: Double = 0.0,
    val grandTotal: Double = 0.0,
    val paymentMethod: String = "COD",
    val paymentStatus: String = "PENDING",
    val utrReference: String = "",
    val status: String = "PLACED",
    val pickupOtp: String = "0000",
    val riderLat: Double = 30.7333,
    val riderLng: Double = 76.7794,
    val riderHeading: Double = 0.0,
    val drivingMode: String = "GPS",
    val timeline: List<Map<String, Any>> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallSession(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val callerUid: String = "",
    val callerRole: String = "",
    val calleeUid: String = "",
    val calleeRole: String = "",
    val callMode: String = "MASKED_VIRTUAL",
    val virtualNumber: String = "",
    val status: String = "RINGING",
    val sdpOffer: String = "",
    val sdpAnswer: String = "",
    val callerIce: List<String> = emptyList(),
    val calleeIce: List<String> = emptyList(),
    val durationSec: Long = 0L,
    val recordedLocal: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallAnalytics(
    @DocumentId val id: String = "",
    val sessionId: String = "",
    val orderId: String = "",
    val participantUids: List<String> = emptyList(),
    val callerRole: String = "",
    val calleeRole: String = "",
    val callMode: String = "",
    val virtualNumber: String = "",
    val outcome: String = "",
    val durationSec: Long = 0L,
    val recordedFileName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SupportTicket(
    @DocumentId val id: String = "",
    val userUid: String = "",
    val userName: String = "",
    val userPhone: String = "",
    val appRole: String = "CUSTOMER",
    val orderId: String = "",
    val subject: String = "",
    val message: String = "",
    val status: String = "OPEN",
    val adminReply: String = "",
    val supportChannel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WithdrawalRequest(
    @DocumentId val id: String = "",
    val userUid: String = "",
    val role: String = "DELIVERY",
    val amount: Double = 0.0,
    val kmBonusAmount: Double = 0.0,
    val nightFareAmount: Double = 0.0,
    val upiOrBank: String = "",
    val status: String = "REQUESTED",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PlatformConfig(
    @DocumentId val id: String = "platform",
    val platformFee: Double = 9.0,
    val supplyFee: Double = 12.0,
    val donateFeeDefault: Double = 3.0,
    val freeDeliveryMaxKm: Double = 7.0,
    val distanceFeeBase: Double = 25.0,
    val distanceFeePerKm: Double = 8.0,
    val nightFareStartHourIst: Long = 22L,
    val nightFareBonus: Double = 25.0,
    val kmBonusBelow7: Double = 8.0,
    val kmBonusAbove7: Double = 18.0,
    val customerSupportPhone: String = "+91 9779502674",
    val partnerSupportPhone: String = "+91 7657833029",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class CartItem(
    val menuItem: MenuItem,
    val quantity: Int
)

object PricingAndGeoCalculator {
    fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLng / 2) * sin(dLng / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return ((r * c) * 100.0).roundToInt() / 100.0
    }

    fun calculateDeliveryFee(distanceKm: Double, config: PlatformConfig): Double {
        if (distanceKm < config.freeDeliveryMaxKm) return 0.0
        val extraKm = (distanceKm - config.freeDeliveryMaxKm).coerceAtLeast(0.0)
        return ((config.distanceFeeBase + extraKm * config.distanceFeePerKm) * 100.0).roundToInt() / 100.0
    }

    fun calculateKmBonus(distanceKm: Double, config: PlatformConfig): Double {
        return if (distanceKm < config.freeDeliveryMaxKm) config.kmBonusBelow7 else config.kmBonusAbove7
    }

    fun isNightFareActiveIst(startHourIst: Int = 22): Boolean {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"))
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        return hour >= startHourIst || hour < 6
    }

    fun currentIstHour(): Int {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"))
        return cal.get(Calendar.HOUR_OF_DAY)
    }

    fun generateMaskedVirtualNumber(seed: String = ""): String {
        val prefixes = listOf("+91 44", "+91 22", "+91 80")
        val hash = (seed.hashCode().let { if (it == Int.MIN_VALUE) 0 else kotlin.math.abs(it) } + (System.nanoTime() % 10000).toInt())
        val prefix = prefixes[hash % prefixes.size]
        val partA = 4100 + (hash % 5800)
        val partB = 1000 + ((hash / 7) % 8999)
        return "$prefix $partA $partB"
    }

    fun generatePickupOtp(): String = ((1000..9999).random()).toString()
}
