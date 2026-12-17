package com.ansheats.core.data

import android.content.Context
import com.ansheats.core.model.CallAnalytics
import com.ansheats.core.model.CallSession
import com.ansheats.core.model.DeliveryPartner
import com.ansheats.core.model.GigBooking
import com.ansheats.core.model.MenuItem
import com.ansheats.core.model.Order
import com.ansheats.core.model.PlatformConfig
import com.ansheats.core.model.PricingAndGeoCalculator
import com.ansheats.core.model.Restaurant
import com.ansheats.core.model.SupportTicket
import com.ansheats.core.model.UserProfile
import com.ansheats.core.model.WithdrawalRequest
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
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
import java.util.UUID

class AnshEatsRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val appContext: Context? = null
) {
    private val localStore: LocalEmailSessionStore?
        get() = if (auth.currentUser == null && appContext != null) LocalEmailSessionStore.getInstance(appContext) else null

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun <T> Flow<T>.guardFirestoreErrors(operation: OperationType, path: String, uid: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val toLog = firestoreError ?: (error as? Exception)
            if (toLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(toLog, operation, path)
            }
            throw error
        }

    // --- User Profile & Auth Credentials ---

    fun observeUserProfile(uid: String): Flow<UserProfile?> = flow {
        localStore?.let { store ->
            emitAll(store.observeUserProfile(uid))
            return@flow
        }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { it.toObject(UserProfile::class.java, ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(OperationType.GET, path, uid)
        )
    }

    suspend fun ensureUserProfile(role: String): Result<UserProfile> {
        localStore?.let { return it.ensureUserProfile(role) }
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
        val uid = user.uid
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(UserProfile::class.java, ServerTimestampBehavior.ESTIMATE)!!
                Result.success(existing)
            } else {
                val safeRole = if (role == "ADMIN") "CUSTOMER" else role
                val payload = mapOf(
                    "userId" to uid,
                    "email" to (user.email ?: ""),
                    "displayName" to (user.displayName?.takeIf { it.isNotBlank() } ?: "AnshEats User"),
                    "phone" to "",
                    "passwordHash" to "",
                    "role" to safeRole,
                    "walletBalance" to 0.0,
                    "language" to "en",
                    "accountStatus" to "ACTIVE",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                val created = docRef.get().await().toObject(UserProfile::class.java, ServerTimestampBehavior.ESTIMATE)
                    ?: UserProfile(id = uid, userId = uid, email = user.email ?: "", displayName = user.displayName ?: "AnshEats User", role = safeRole)
                Result.success(created)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun ensureAdminRecord(): Result<Unit> {
        if (localStore != null) return Result.success(Unit)
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "admins/${user.uid}"
        return try {
            val doc = db.collection("admins").document(user.uid)
            if (!doc.get().await().exists()) {
                doc.set(
                    mapOf(
                        "email" to (user.email ?: ""),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun savePhoneAndPassword(phone: String, password: String): Result<Unit> {
        localStore?.let { return it.savePhoneAndPassword(phone, password) }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            require(phone.trim().length in 8..20) { "Enter a valid phone number (8-20 digits)" }
            require(password.length >= 6) { "Password must be at least 6 characters" }
            val hash = SecurityHashUtil.hashPassword(uid, password)
            db.collection("users").document(uid).update(
                mapOf(
                    "phone" to phone.trim(),
                    "passwordHash" to hash,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun verifyPhoneAndPassword(phone: String, password: String): Result<Boolean> {
        localStore?.let { return it.verifyPhoneAndPassword(phone, password) }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val snap = db.collection("users").document(uid).get().await()
            val profile = snap.toObject(UserProfile::class.java)
                ?: return Result.failure(IllegalStateException("Profile missing"))
            val expectedHash = SecurityHashUtil.hashPassword(uid, password)
            val ok = profile.phone.trim() == phone.trim() && profile.passwordHash == expectedHash
            Result.success(ok)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun updateLanguagePreference(langCode: String): Result<Unit> {
        localStore?.let { return it.updateLanguagePreference(langCode) }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "language" to langCode,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun topUpAnshEatsMoney(amount: Double): Result<Unit> {
        localStore?.let { return it.topUpAnshEatsMoney(amount) }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            require(amount > 0 && amount <= 50000) { "Invalid top-up amount" }
            db.collection("users").document(uid).update(
                mapOf(
                    "walletBalance" to FieldValue.increment(amount),
                    "updatedAt" to FieldValue.serverTimestamp()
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

    // --- Platform Config ---

    fun observePlatformConfig(): Flow<PlatformConfig> = flow {
        localStore?.let { store ->
            emitAll(store.observePlatformConfig())
            return@flow
        }
        val uid = requireUserId()
        val path = "appConfig/platform"
        emitAll(
            db.collection("appConfig").document("platform")
                .snapshots()
                .map { snap ->
                    snap.toObject(PlatformConfig::class.java, ServerTimestampBehavior.ESTIMATE)
                        ?: PlatformConfig()
                }
                .guardFirestoreErrors(OperationType.GET, path, uid)
        )
    }

    suspend fun savePlatformConfig(config: PlatformConfig): Result<Unit> {
        localStore?.let { return it.savePlatformConfig(config) }
        val path = "appConfig/platform"
        return try {
            requireUserId()
            val payload = mapOf(
                "platformFee" to config.platformFee,
                "supplyFee" to config.supplyFee,
                "donateFeeDefault" to config.donateFeeDefault,
                "freeDeliveryMaxKm" to config.freeDeliveryMaxKm,
                "distanceFeeBase" to config.distanceFeeBase,
                "distanceFeePerKm" to config.distanceFeePerKm,
                "nightFareStartHourIst" to config.nightFareStartHourIst,
                "nightFareBonus" to config.nightFareBonus,
                "kmBonusBelow7" to config.kmBonusBelow7,
                "kmBonusAbove7" to config.kmBonusAbove7,
                "customerSupportPhone" to config.customerSupportPhone,
                "partnerSupportPhone" to config.partnerSupportPhone,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("appConfig").document("platform").set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- Restaurants & Menus ---

    fun observeApprovedRestaurants(): Flow<List<Restaurant>> = flow {
        localStore?.let { store ->
            emitAll(store.observeApprovedRestaurants())
            return@flow
        }
        val uid = requireUserId()
        val path = "restaurants"
        emitAll(
            db.collection("restaurants")
                .whereEqualTo("kycStatus", "APPROVED")
                .snapshots()
                .map { it.toObjects(Restaurant::class.java, ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observePartnerRestaurants(ownerUid: String): Flow<List<Restaurant>> = flow {
        localStore?.let { store ->
            emitAll(store.observePartnerRestaurants(ownerUid))
            return@flow
        }
        val path = "restaurants"
        emitAll(
            db.collection("restaurants")
                .whereEqualTo("ownerUid", ownerUid)
                .snapshots()
                .map { it.toObjects(Restaurant::class.java, ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(OperationType.LIST, path, ownerUid)
        )
    }

    fun observeAllRestaurants(): Flow<List<Restaurant>> = flow {
        localStore?.let { store ->
            emitAll(store.observeAllRestaurants())
            return@flow
        }
        val uid = requireUserId()
        val path = "restaurants"
        emitAll(
            db.collection("restaurants")
                .snapshots()
                .map { it.toObjects(Restaurant::class.java, ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun submitRestaurantKyc(
        name: String,
        cuisine: String,
        description: String,
        address: String,
        lat: Double,
        lng: Double,
        phone: String,
        kycPan: String,
        kycFssai: String,
        kycGstin: String,
        kycBankAccount: String,
        kycIfsc: String,
        kycShopPhotoUri: String
    ): Result<String> {
        localStore?.let {
            return it.submitRestaurantKyc(name, cuisine, description, address, lat, lng, phone, kycPan, kycFssai, kycGstin, kycBankAccount, kycIfsc, kycShopPhotoUri)
        }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val restaurantId = "rest_$uid"
        val path = "restaurants/$restaurantId"
        return try {
            val docRef = db.collection("restaurants").document(restaurantId)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "name" to name.trim(),
                        "cuisine" to cuisine.trim(),
                        "description" to description.trim(),
                        "address" to address.trim(),
                        "lat" to lat,
                        "lng" to lng,
                        "phone" to phone.trim(),
                        "kycPan" to kycPan.trim().uppercase(),
                        "kycFssai" to kycFssai.trim(),
                        "kycGstin" to kycGstin.trim().uppercase(),
                        "kycBankAccount" to kycBankAccount.trim(),
                        "kycIfsc" to kycIfsc.trim().uppercase(),
                        "kycShopPhotoUri" to kycShopPhotoUri,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val payload = mapOf(
                    "ownerUid" to uid,
                    "name" to name.trim(),
                    "cuisine" to cuisine.trim(),
                    "description" to description.trim(),
                    "address" to address.trim(),
                    "lat" to lat,
                    "lng" to lng,
                    "phone" to phone.trim(),
                    "virtualNumber" to PricingAndGeoCalculator.generateMaskedVirtualNumber(uid),
                    "kycPan" to kycPan.trim().uppercase(),
                    "kycFssai" to kycFssai.trim(),
                    "kycGstin" to kycGstin.trim().uppercase(),
                    "kycBankAccount" to kycBankAccount.trim(),
                    "kycIfsc" to kycIfsc.trim().uppercase(),
                    "kycShopPhotoUri" to kycShopPhotoUri,
                    "kycStatus" to "PENDING",
                    "openStatus" to true,
                    "rating" to 4.6,
                    "prepTimeMins" to 25L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(restaurantId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleRestaurantOpen(restaurantId: String, openStatus: Boolean): Result<Unit> {
        localStore?.let { return it.toggleRestaurantOpen(restaurantId, openStatus) }
        val path = "restaurants/$restaurantId"
        return try {
            requireUserId()
            db.collection("restaurants").document(restaurantId).update(
                mapOf("openStatus" to openStatus, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminUpdateRestaurantKyc(restaurantId: String, kycStatus: String): Result<Unit> {
        localStore?.let { return it.adminUpdateRestaurantKyc(restaurantId, kycStatus) }
        val path = "restaurants/$restaurantId"
        return try {
            requireUserId()
            db.collection("restaurants").document(restaurantId).update(
                mapOf("kycStatus" to kycStatus, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeAvailableMenuItems(restaurantId: String): Flow<List<MenuItem>> = flow {
        localStore?.let { store ->
            emitAll(store.observeAvailableMenuItems(restaurantId))
            return@flow
        }
        val uid = requireUserId()
        val path = "restaurants/$restaurantId/menuItems"
        emitAll(
            db.collection("restaurants").document(restaurantId).collection("menuItems")
                .whereEqualTo("available", true)
                .snapshots()
                .map { it.toObjects(MenuItem::class.java, ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observePartnerMenuItems(restaurantId: String, ownerUid: String): Flow<List<MenuItem>> = flow {
        localStore?.let { store ->
            emitAll(store.observePartnerMenuItems(restaurantId, ownerUid))
            return@flow
        }
        val path = "restaurants/$restaurantId/menuItems"
        emitAll(
            db.collection("restaurants").document(restaurantId).collection("menuItems")
                .whereEqualTo("ownerUid", ownerUid)
                .snapshots()
                .map { it.toObjects(MenuItem::class.java, ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(OperationType.LIST, path, ownerUid)
        )
    }

    suspend fun addMenuItem(
        restaurantId: String,
        name: String,
        description: String,
        category: String,
        price: Double,
        veg: Boolean,
        prepMins: Long
    ): Result<Unit> {
        localStore?.let { return it.addMenuItem(restaurantId, name, description, category, price, veg, prepMins) }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "restaurants/$restaurantId/menuItems"
        return try {
            val docRef = db.collection("restaurants").document(restaurantId).collection("menuItems").document()
            docRef.set(
                mapOf(
                    "ownerUid" to uid,
                    "restaurantId" to restaurantId,
                    "name" to name.trim(),
                    "description" to description.trim(),
                    "category" to category.trim(),
                    "price" to price,
                    "veg" to veg,
                    "available" to true,
                    "prepMins" to prepMins.coerceIn(1L, 120L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleMenuItemAvailability(restaurantId: String, itemId: String, available: Boolean): Result<Unit> {
        localStore?.let { return it.toggleMenuItemAvailability(itemId, available) }
        val path = "restaurants/$restaurantId/menuItems/$itemId"
        return try {
            requireUserId()
            db.collection("restaurants").document(restaurantId).collection("menuItems").document(itemId)
                .update(mapOf("available" to available, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Delivery Partners & Gigs ---

    fun observeDeliveryPartner(driverUid: String): Flow<DeliveryPartner?> = flow {
        localStore?.let { store ->
            emitAll(store.observeDeliveryPartner(driverUid))
            return@flow
        }
        val path = "deliveryPartners/$driverUid"
        emitAll(
            db.collection("deliveryPartners").document(driverUid)
                .snapshots()
                .map { it.toObject(DeliveryPartner::class.java, ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(OperationType.GET, path, driverUid)
        )
    }

    fun observeAllDeliveryPartners(): Flow<List<DeliveryPartner>> = flow {
        localStore?.let { store ->
            emitAll(store.observeAllDeliveryPartners())
            return@flow
        }
        val uid = requireUserId()
        val path = "deliveryPartners"
        emitAll(
            db.collection("deliveryPartners")
                .snapshots()
                .map { it.toObjects(DeliveryPartner::class.java, ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun submitDeliveryKyc(
        fullName: String,
        phone: String,
        vehicleType: String,
        vehicleNumber: String,
        kycAadhaar: String,
        kycLicense: String,
        kycRcNumber: String,
        kycBankUpi: String,
        kycPhotoUri: String
    ): Result<Unit> {
        localStore?.let {
            return it.submitDeliveryKyc(fullName, phone, vehicleType, vehicleNumber, kycAadhaar, kycLicense, kycRcNumber, kycBankUpi, kycPhotoUri)
        }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "deliveryPartners/$uid"
        return try {
            val docRef = db.collection("deliveryPartners").document(uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf(
                        "fullName" to fullName.trim(),
                        "phone" to phone.trim(),
                        "vehicleType" to vehicleType,
                        "vehicleNumber" to vehicleNumber.trim().uppercase(),
                        "kycAadhaar" to kycAadhaar.trim(),
                        "kycLicense" to kycLicense.trim().uppercase(),
                        "kycRcNumber" to kycRcNumber.trim().uppercase(),
                        "kycBankUpi" to kycBankUpi.trim(),
                        "kycPhotoUri" to kycPhotoUri,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "driverUid" to uid,
                        "fullName" to fullName.trim(),
                        "phone" to phone.trim(),
                        "vehicleType" to vehicleType,
                        "vehicleNumber" to vehicleNumber.trim().uppercase(),
                        "kycAadhaar" to kycAadhaar.trim(),
                        "kycLicense" to kycLicense.trim().uppercase(),
                        "kycRcNumber" to kycRcNumber.trim().uppercase(),
                        "kycBankUpi" to kycBankUpi.trim(),
                        "kycPhotoUri" to kycPhotoUri,
                        "kycStatus" to "PENDING",
                        "onlineStatus" to false,
                        "activeGigSlot" to "",
                        "activeGigEndEpochMs" to 0L,
                        "currentLat" to 30.7333,
                        "currentLng" to 76.7794,
                        "currentHeading" to 0.0,
                        "virtualNumber" to PricingAndGeoCalculator.generateMaskedVirtualNumber(uid),
                        "totalEarnings" to 0.0,
                        "withdrawableBalance" to 0.0,
                        "totalDeliveries" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun adminUpdateDeliveryKyc(driverUid: String, kycStatus: String): Result<Unit> {
        localStore?.let { return it.adminUpdateDeliveryKyc(driverUid, kycStatus) }
        val path = "deliveryPartners/$driverUid"
        return try {
            requireUserId()
            db.collection("deliveryPartners").document(driverUid).update(
                mapOf("kycStatus" to kycStatus, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeDriverGigs(driverUid: String): Flow<List<GigBooking>> = flow {
        localStore?.let { store ->
            emitAll(store.observeDriverGigs(driverUid))
            return@flow
        }
        val path = "deliveryPartners/$driverUid/gigs"
        emitAll(
            db.collection("deliveryPartners").document(driverUid).collection("gigs")
                .snapshots()
                .map { it.toObjects(GigBooking::class.java, ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(OperationType.LIST, path, driverUid)
        )
    }

    suspend fun bookGigSlot(
        slotLabel: String,
        dateKey: String,
        startHourIst: Long,
        endHourIst: Long,
        endEpochMs: Long,
        nightFareEligible: Boolean
    ): Result<Unit> {
        localStore?.let { return it.bookGigSlot(slotLabel, dateKey, startHourIst, endHourIst, endEpochMs, nightFareEligible) }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val gigId = "gig_${dateKey}_${startHourIst}_${endHourIst}".replace("-", "_")
        val path = "deliveryPartners/$uid/gigs/$gigId"
        return try {
            db.collection("deliveryPartners").document(uid).collection("gigs").document(gigId)
                .set(
                    mapOf(
                        "driverUid" to uid,
                        "slotLabel" to slotLabel,
                        "dateKey" to dateKey,
                        "startHourIst" to startHourIst,
                        "endHourIst" to endHourIst,
                        "endEpochMs" to endEpochMs,
                        "nightFareEligible" to nightFareEligible,
                        "status" to "ACTIVE",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            db.collection("deliveryPartners").document(uid).update(
                mapOf(
                    "activeGigSlot" to slotLabel,
                    "activeGigEndEpochMs" to endEpochMs,
                    "onlineStatus" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun setDriverOnlineStatus(online: Boolean): Result<Unit> {
        localStore?.let { return it.setDriverOnlineStatus(online) }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "deliveryPartners/$uid"
        return try {
            db.collection("deliveryPartners").document(uid).update(
                mapOf(
                    "onlineStatus" to online,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun updateDriverTelemetry(lat: Double, lng: Double, heading: Double): Result<Unit> {
        localStore?.let { return it.updateDriverTelemetry(lat, lng, heading) }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "deliveryPartners/$uid"
        return try {
            db.collection("deliveryPartners").document(uid).update(
                mapOf(
                    "currentLat" to lat,
                    "currentLng" to lng,
                    "currentHeading" to heading,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    // --- Orders & Live Tracking ---

    suspend fun placeOrder(
        restaurant: Restaurant,
        customerName: String,
        customerAddress: String,
        customerLat: Double,
        customerLng: Double,
        itemsSummary: String,
        itemTotal: Double,
        donateFee: Double,
        paymentMethod: String,
        utrReference: String,
        config: PlatformConfig
    ): Result<String> {
        localStore?.let {
            return it.placeOrder(restaurant, customerName, customerAddress, customerLat, customerLng, itemsSummary, itemTotal, donateFee, paymentMethod, utrReference, config)
        }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val orderId = "ord_${UUID.randomUUID().toString().take(12).replace("-", "")}"
        val path = "orders/$orderId"
        return try {
            val distanceKm = PricingAndGeoCalculator.haversineKm(restaurant.lat, restaurant.lng, customerLat, customerLng)
            val deliveryFee = PricingAndGeoCalculator.calculateDeliveryFee(distanceKm, config)
            val kmBonus = PricingAndGeoCalculator.calculateKmBonus(distanceKm, config)
            val nightBonus = if (PricingAndGeoCalculator.isNightFareActiveIst(config.nightFareStartHourIst.toInt())) config.nightFareBonus else 0.0
            val grandTotal = itemTotal + config.platformFee + config.supplyFee + donateFee + deliveryFee

            val paymentStatus = when (paymentMethod) {
                "COD" -> "PAID_COD"
                "ONLINE_MANUAL" -> "PENDING_VERIFICATION"
                "ANSHEATS_MONEY" -> {
                    val userSnap = db.collection("users").document(uid).get().await()
                    val balance = userSnap.getDouble("walletBalance") ?: 0.0
                    require(balance >= grandTotal) { "Insufficient AnshEats Money balance (₹$balance)" }
                    db.collection("users").document(uid).update(
                        mapOf(
                            "walletBalance" to FieldValue.increment(-grandTotal),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    "VERIFIED"
                }
                else -> "PENDING"
            }

            val otp = PricingAndGeoCalculator.generatePickupOtp()
            val initialTimeline = listOf(
                mapOf(
                    "status" to "PLACED",
                    "label" to "Order Placed (No GST • Transparent Fees)",
                    "timeEpochMs" to System.currentTimeMillis()
                )
            )

            db.collection("orders").document(orderId).set(
                mapOf(
                    "customerUid" to uid,
                    "restaurantId" to restaurant.id,
                    "restaurantOwnerUid" to restaurant.ownerUid,
                    "restaurantName" to restaurant.name,
                    "restaurantAddress" to restaurant.address,
                    "restaurantLat" to restaurant.lat,
                    "restaurantLng" to restaurant.lng,
                    "restaurantVirtualPhone" to restaurant.virtualNumber.ifBlank {
                        PricingAndGeoCalculator.generateMaskedVirtualNumber(restaurant.id)
                    },
                    "driverUid" to "",
                    "driverName" to "",
                    "driverVirtualPhone" to "",
                    "customerName" to customerName.trim(),
                    "customerAddress" to customerAddress.trim(),
                    "customerLat" to customerLat,
                    "customerLng" to customerLng,
                    "customerVirtualPhone" to PricingAndGeoCalculator.generateMaskedVirtualNumber(uid),
                    "itemsSummary" to itemsSummary.trim(),
                    "itemTotal" to itemTotal,
                    "platformFee" to config.platformFee,
                    "supplyFee" to config.supplyFee,
                    "donateFee" to donateFee,
                    "distanceKm" to distanceKm,
                    "deliveryFee" to deliveryFee,
                    "nightFareBonus" to nightBonus,
                    "kmBonus" to kmBonus,
                    "grandTotal" to grandTotal,
                    "paymentMethod" to paymentMethod,
                    "paymentStatus" to paymentStatus,
                    "utrReference" to utrReference.trim(),
                    "status" to "PLACED",
                    "pickupOtp" to otp,
                    "riderLat" to restaurant.lat,
                    "riderLng" to restaurant.lng,
                    "riderHeading" to 0.0,
                    "drivingMode" to "GPS",
                    "timeline" to initialTimeline,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(orderId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeCustomerOrders(uid: String): Flow<List<Order>> = flow {
        localStore?.let { store ->
            emitAll(store.observeCustomerOrders(uid))
            return@flow
        }
        val path = "orders"
        emitAll(
            db.collection("orders")
                .whereEqualTo("customerUid", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Order::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeRestaurantOrders(ownerUid: String): Flow<List<Order>> = flow {
        localStore?.let { store ->
            emitAll(store.observeRestaurantOrders(ownerUid))
            return@flow
        }
        val path = "orders"
        emitAll(
            db.collection("orders")
                .whereEqualTo("restaurantOwnerUid", ownerUid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Order::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, path, ownerUid)
        )
    }

    fun observeAvailableOrdersForDriver(): Flow<List<Order>> = flow {
        localStore?.let { store ->
            emitAll(store.observeAvailableOrdersForDriver())
            return@flow
        }
        val uid = requireUserId()
        val path = "orders"
        emitAll(
            db.collection("orders")
                .whereEqualTo("driverUid", "")
                .whereIn("status", listOf("ACCEPTED", "PREPARING", "READY_FOR_PICKUP"))
                .snapshots()
                .map { snap ->
                    snap.toObjects(Order::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeDriverOrders(driverUid: String): Flow<List<Order>> = flow {
        localStore?.let { store ->
            emitAll(store.observeDriverOrders(driverUid))
            return@flow
        }
        val path = "orders"
        emitAll(
            db.collection("orders")
                .whereEqualTo("driverUid", driverUid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Order::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, path, driverUid)
        )
    }

    fun observeAllOrders(): Flow<List<Order>> = flow {
        localStore?.let { store ->
            emitAll(store.observeAllOrders())
            return@flow
        }
        val uid = requireUserId()
        val path = "orders"
        emitAll(
            db.collection("orders")
                .snapshots()
                .map { snap ->
                    snap.toObjects(Order::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun updateOrderStatus(order: Order, newStatus: String, timelineLabel: String): Result<Unit> {
        localStore?.let { return it.updateOrderStatus(order, newStatus, timelineLabel) }
        val path = "orders/${order.id}"
        return try {
            requireUserId()
            val updatedTimeline = (order.timeline + mapOf(
                "status" to newStatus,
                "label" to timelineLabel,
                "timeEpochMs" to System.currentTimeMillis()
            )).takeLast(24)
            db.collection("orders").document(order.id).update(
                mapOf(
                    "status" to newStatus,
                    "timeline" to updatedTimeline,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun claimOrderAsDriver(order: Order, partner: DeliveryPartner): Result<Unit> {
        localStore?.let { return it.claimOrderAsDriver(order, partner) }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "orders/${order.id}"
        return try {
            val updatedTimeline = (order.timeline + mapOf(
                "status" to "DRIVER_ASSIGNED",
                "label" to "Rider ${partner.fullName} assigned",
                "timeEpochMs" to System.currentTimeMillis()
            )).takeLast(24)
            db.collection("orders").document(order.id).update(
                mapOf(
                    "driverUid" to uid,
                    "driverName" to partner.fullName,
                    "driverVirtualPhone" to partner.virtualNumber.ifBlank {
                        PricingAndGeoCalculator.generateMaskedVirtualNumber(uid)
                    },
                    "status" to "DRIVER_ASSIGNED",
                    "riderLat" to partner.currentLat,
                    "riderLng" to partner.currentLng,
                    "riderHeading" to partner.currentHeading,
                    "drivingMode" to "GPS",
                    "timeline" to updatedTimeline,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun verifyPickupOtpAndPickOrder(order: Order, enteredOtp: String): Result<Unit> {
        localStore?.let { return it.verifyPickupOtpAndPickOrder(order, enteredOtp) }
        val path = "orders/${order.id}"
        return try {
            requireUserId()
            require(enteredOtp.trim() == order.pickupOtp.trim()) { "Incorrect 4-digit Pickup OTP" }
            val updatedTimeline = (order.timeline + mapOf(
                "status" to "PICKED_UP",
                "label" to "Pickup OTP verified • Picked your order",
                "timeEpochMs" to System.currentTimeMillis()
            )).takeLast(24)
            db.collection("orders").document(order.id).update(
                mapOf(
                    "status" to "PICKED_UP",
                    "timeline" to updatedTimeline,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun completeOrderDelivery(order: Order): Result<Unit> {
        localStore?.let { return it.completeOrderDelivery(order) }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "orders/${order.id}"
        return try {
            val payout = 30.0 + order.deliveryFee + order.kmBonus + order.nightFareBonus
            val updatedTimeline = (order.timeline + mapOf(
                "status" to "DELIVERED",
                "label" to "Delivered • Earned ₹${payout.toInt()} (incl. KM & Night bonuses)",
                "timeEpochMs" to System.currentTimeMillis()
            )).takeLast(24)
            db.collection("orders").document(order.id).update(
                mapOf(
                    "status" to "DELIVERED",
                    "riderLat" to order.customerLat,
                    "riderLng" to order.customerLng,
                    "timeline" to updatedTimeline,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("deliveryPartners").document(uid).update(
                mapOf(
                    "totalEarnings" to FieldValue.increment(payout),
                    "withdrawableBalance" to FieldValue.increment(payout),
                    "totalDeliveries" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun updateOrderLiveCoordinates(
        orderId: String,
        lat: Double,
        lng: Double,
        heading: Double,
        drivingMode: String
    ): Result<Unit> {
        localStore?.let { return it.updateOrderLiveCoordinates(orderId, lat, lng, heading, drivingMode) }
        val path = "orders/$orderId"
        return try {
            requireUserId()
            db.collection("orders").document(orderId).update(
                mapOf(
                    "riderLat" to lat,
                    "riderLng" to lng,
                    "riderHeading" to heading,
                    "drivingMode" to drivingMode,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun verifyManualPayment(orderId: String, status: String): Result<Unit> {
        localStore?.let { return it.verifyManualPayment(orderId, status) }
        val path = "orders/$orderId"
        return try {
            requireUserId()
            db.collection("orders").document(orderId).update(
                mapOf("paymentStatus" to status, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Support Tickets ---

    fun observeMyTickets(uid: String): Flow<List<SupportTicket>> = flow {
        localStore?.let { store ->
            emitAll(store.observeMyTickets(uid))
            return@flow
        }
        val path = "supportTickets"
        emitAll(
            db.collection("supportTickets")
                .whereEqualTo("userUid", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SupportTicket::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeAllTickets(): Flow<List<SupportTicket>> = flow {
        localStore?.let { store ->
            emitAll(store.observeAllTickets())
            return@flow
        }
        val uid = requireUserId()
        val path = "supportTickets"
        emitAll(
            db.collection("supportTickets")
                .snapshots()
                .map { snap ->
                    snap.toObjects(SupportTicket::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun createSupportTicket(
        userName: String,
        userPhone: String,
        appRole: String,
        orderId: String,
        subject: String,
        message: String,
        supportChannel: String
    ): Result<Unit> {
        localStore?.let { return it.createSupportTicket(userName, userPhone, appRole, orderId, subject, message, supportChannel) }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "supportTickets"
        return try {
            db.collection("supportTickets").document().set(
                mapOf(
                    "userUid" to uid,
                    "userName" to userName.ifBlank { "AnshEats User" },
                    "userPhone" to userPhone,
                    "appRole" to appRole,
                    "orderId" to orderId,
                    "subject" to subject.trim(),
                    "message" to message.trim(),
                    "status" to "OPEN",
                    "adminReply" to "",
                    "supportChannel" to supportChannel,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminReplyTicket(ticketId: String, status: String, reply: String): Result<Unit> {
        localStore?.let { return it.adminReplyTicket(ticketId, status, reply) }
        val path = "supportTickets/$ticketId"
        return try {
            requireUserId()
            db.collection("supportTickets").document(ticketId).update(
                mapOf(
                    "status" to status,
                    "adminReply" to reply.trim(),
                    "updatedAt" to FieldValue.serverTimestamp()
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

    // --- Withdrawals ---

    fun observeMyWithdrawals(uid: String): Flow<List<WithdrawalRequest>> = flow {
        localStore?.let { store ->
            emitAll(store.observeMyWithdrawals(uid))
            return@flow
        }
        val path = "withdrawals"
        emitAll(
            db.collection("withdrawals")
                .whereEqualTo("userUid", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(WithdrawalRequest::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeAllWithdrawals(): Flow<List<WithdrawalRequest>> = flow {
        localStore?.let { store ->
            emitAll(store.observeAllWithdrawals())
            return@flow
        }
        val uid = requireUserId()
        val path = "withdrawals"
        emitAll(
            db.collection("withdrawals")
                .snapshots()
                .map { snap ->
                    snap.toObjects(WithdrawalRequest::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun requestWithdrawal(
        role: String,
        amount: Double,
        kmBonusAmount: Double,
        nightFareAmount: Double,
        upiOrBank: String
    ): Result<Unit> {
        localStore?.let { return it.requestWithdrawal(role, amount, kmBonusAmount, nightFareAmount, upiOrBank) }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "withdrawals"
        return try {
            require(amount > 0) { "Amount must be positive" }
            if (role == "DELIVERY") {
                val snap = db.collection("deliveryPartners").document(uid).get().await()
                val avail = snap.getDouble("withdrawableBalance") ?: 0.0
                require(avail >= amount) { "Available balance is ₹$avail" }
                db.collection("deliveryPartners").document(uid).update(
                    mapOf(
                        "withdrawableBalance" to FieldValue.increment(-amount),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            db.collection("withdrawals").document().set(
                mapOf(
                    "userUid" to uid,
                    "role" to role,
                    "amount" to amount,
                    "kmBonusAmount" to kmBonusAmount,
                    "nightFareAmount" to nightFareAmount,
                    "upiOrBank" to upiOrBank.trim(),
                    "status" to "REQUESTED",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminUpdateWithdrawal(id: String, status: String): Result<Unit> {
        localStore?.let { return it.adminUpdateWithdrawal(id, status) }
        val path = "withdrawals/$id"
        return try {
            requireUserId()
            db.collection("withdrawals").document(id).update(
                mapOf("status" to status, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Admin User Management ---

    fun observeAllUsers(): Flow<List<UserProfile>> = flow {
        localStore?.let { store ->
            emitAll(store.observeAllUsers())
            return@flow
        }
        val uid = requireUserId()
        val path = "users"
        emitAll(
            db.collection("users")
                .snapshots()
                .map { it.toObjects(UserProfile::class.java, ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun adminUpdateUser(
        targetUid: String,
        displayName: String,
        phone: String,
        role: String,
        walletBalance: Double,
        accountStatus: String
    ): Result<Unit> {
        localStore?.let { return it.adminUpdateUser(targetUid, displayName, phone, role, walletBalance, accountStatus) }
        val path = "users/$targetUid"
        return try {
            requireUserId()
            db.collection("users").document(targetUid).update(
                mapOf(
                    "displayName" to displayName.trim(),
                    "phone" to phone.trim(),
                    "role" to role,
                    "walletBalance" to walletBalance,
                    "accountStatus" to accountStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    // --- Call Sessions & Analytics ---

    fun observeIncomingCalls(uid: String): Flow<List<CallSession>> = flow {
        val path = "callSessions"
        emitAll(
            db.collection("callSessions")
                .whereEqualTo("calleeUid", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CallSession::class.java, ServerTimestampBehavior.ESTIMATE)
                        .filter { it.status == "RINGING" || it.status == "ACCEPTED" }
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeCallSession(sessionId: String): Flow<CallSession?> = flow {
        val uid = requireUserId()
        val path = "callSessions/$sessionId"
        emitAll(
            db.collection("callSessions").document(sessionId)
                .snapshots()
                .map { it.toObject(CallSession::class.java, ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(OperationType.GET, path, uid)
        )
    }

    fun observeMyCallAnalytics(uid: String): Flow<List<CallAnalytics>> = flow {
        localStore?.let { store ->
            emitAll(store.observeMyCallAnalytics(uid))
            return@flow
        }
        val path = "callAnalytics"
        emitAll(
            db.collection("callAnalytics")
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CallAnalytics::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeAllCallAnalytics(): Flow<List<CallAnalytics>> = flow {
        localStore?.let { store ->
            emitAll(store.observeAllCallAnalytics())
            return@flow
        }
        val uid = requireUserId()
        val path = "callAnalytics"
        emitAll(
            db.collection("callAnalytics")
                .snapshots()
                .map { snap ->
                    snap.toObjects(CallAnalytics::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }
}
