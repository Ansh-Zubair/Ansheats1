package com.ansheats.core.data

import android.content.Context
import com.ansheats.core.auth.EmailOtpManager
import com.ansheats.core.model.CallAnalytics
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
import com.google.firebase.Timestamp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date
import java.util.UUID

/**
 * On-device persistent workspace store used automatically whenever the user signs in
 * via normal Email Login or Create Account (Email + 6-Digit OTP + Password) without
 * invoking Google Sign-In. Google-authenticated users continue using live Cloud Firestore.
 */
class LocalEmailSessionStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ansheats_local_workspace", Context.MODE_PRIVATE)
    private val appContext = context.applicationContext

    private val usersFlow = MutableStateFlow<List<UserProfile>>(emptyList())
    private val restaurantsFlow = MutableStateFlow<List<Restaurant>>(emptyList())
    private val menuItemsFlow = MutableStateFlow<List<MenuItem>>(emptyList())
    private val driversFlow = MutableStateFlow<List<DeliveryPartner>>(emptyList())
    private val gigsFlow = MutableStateFlow<List<GigBooking>>(emptyList())
    private val ordersFlow = MutableStateFlow<List<Order>>(emptyList())
    private val ticketsFlow = MutableStateFlow<List<SupportTicket>>(emptyList())
    private val withdrawalsFlow = MutableStateFlow<List<WithdrawalRequest>>(emptyList())
    private val configFlow = MutableStateFlow(PlatformConfig())
    private val callAnalyticsFlow = MutableStateFlow<List<CallAnalytics>>(emptyList())

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        AnshEatsWorkspaceSync.pullLatestWorkspaceIfNewer(appContext)
        loadAll()
        syncScope.launch {
            while (isActive) {
                delay(2_500L)
                if (EmailOtpManager.getActiveSession(appContext) != null) {
                    if (AnshEatsWorkspaceSync.pullLatestWorkspaceIfNewer(appContext)) {
                        loadAll()
                    }
                }
            }
        }
    }

    fun reloadAllFromPrefs() {
        loadAll()
    }

    private fun loadAll() {
        usersFlow.value = parseArray("users") { o ->
            UserProfile(
                id = o.optString("id"),
                userId = o.optString("userId"),
                email = o.optString("email"),
                displayName = o.optString("displayName"),
                phone = o.optString("phone"),
                passwordHash = o.optString("passwordHash"),
                role = o.optString("role", "CUSTOMER"),
                walletBalance = o.optDouble("walletBalance", 0.0),
                language = o.optString("language", "en"),
                accountStatus = o.optString("accountStatus", "ACTIVE"),
                createdAt = Timestamp(Date(o.optLong("createdMs", System.currentTimeMillis())))
            )
        }
        restaurantsFlow.value = parseArray("restaurants") { o ->
            Restaurant(
                id = o.optString("id"),
                ownerUid = o.optString("ownerUid"),
                name = o.optString("name"),
                cuisine = o.optString("cuisine"),
                description = o.optString("description"),
                address = o.optString("address"),
                lat = o.optDouble("lat", 30.7333),
                lng = o.optDouble("lng", 76.7794),
                phone = o.optString("phone"),
                virtualNumber = o.optString("virtualNumber"),
                kycPan = o.optString("kycPan"),
                kycFssai = o.optString("kycFssai"),
                kycGstin = o.optString("kycGstin"),
                kycBankAccount = o.optString("kycBankAccount"),
                kycIfsc = o.optString("kycIfsc"),
                kycShopPhotoUri = o.optString("kycShopPhotoUri"),
                kycStatus = o.optString("kycStatus", "PENDING"),
                openStatus = o.optBoolean("openStatus", true),
                rating = o.optDouble("rating", 4.6),
                prepTimeMins = o.optLong("prepTimeMins", 25L)
            )
        }
        menuItemsFlow.value = parseArray("menuItems") { o ->
            MenuItem(
                id = o.optString("id"),
                ownerUid = o.optString("ownerUid"),
                restaurantId = o.optString("restaurantId"),
                name = o.optString("name"),
                description = o.optString("description"),
                category = o.optString("category", "Mains"),
                price = o.optDouble("price", 0.0),
                veg = o.optBoolean("veg", true),
                available = o.optBoolean("available", true),
                prepMins = o.optLong("prepMins", 15L)
            )
        }
        driversFlow.value = parseArray("drivers") { o ->
            DeliveryPartner(
                id = o.optString("id"),
                driverUid = o.optString("driverUid"),
                fullName = o.optString("fullName"),
                phone = o.optString("phone"),
                vehicleType = o.optString("vehicleType", "BIKE"),
                vehicleNumber = o.optString("vehicleNumber"),
                kycAadhaar = o.optString("kycAadhaar"),
                kycLicense = o.optString("kycLicense"),
                kycRcNumber = o.optString("kycRcNumber"),
                kycBankUpi = o.optString("kycBankUpi"),
                kycPhotoUri = o.optString("kycPhotoUri"),
                kycStatus = o.optString("kycStatus", "PENDING"),
                onlineStatus = o.optBoolean("onlineStatus", false),
                activeGigSlot = o.optString("activeGigSlot"),
                activeGigEndEpochMs = o.optLong("activeGigEndEpochMs", 0L),
                currentLat = o.optDouble("currentLat", 30.7333),
                currentLng = o.optDouble("currentLng", 76.7794),
                currentHeading = o.optDouble("currentHeading", 0.0),
                virtualNumber = o.optString("virtualNumber"),
                totalEarnings = o.optDouble("totalEarnings", 0.0),
                withdrawableBalance = o.optDouble("withdrawableBalance", 0.0),
                totalDeliveries = o.optLong("totalDeliveries", 0L)
            )
        }
        gigsFlow.value = parseArray("gigs") { o ->
            GigBooking(
                id = o.optString("id"),
                driverUid = o.optString("driverUid"),
                slotLabel = o.optString("slotLabel"),
                dateKey = o.optString("dateKey"),
                startHourIst = o.optLong("startHourIst", 8L),
                endHourIst = o.optLong("endHourIst", 10L),
                endEpochMs = o.optLong("endEpochMs", 0L),
                nightFareEligible = o.optBoolean("nightFareEligible", false),
                status = o.optString("status", "BOOKED")
            )
        }
        ordersFlow.value = parseArray("orders") { o ->
            val timelineList = mutableListOf<Map<String, Any>>()
            val tArr = o.optJSONArray("timeline")
            if (tArr != null) {
                for (i in 0 until tArr.length()) {
                    val item = tArr.optJSONObject(i) ?: continue
                    timelineList.add(
                        mapOf(
                            "status" to item.optString("status"),
                            "label" to item.optString("label"),
                            "timeEpochMs" to item.optLong("timeEpochMs", 0L)
                        )
                    )
                }
            }
            Order(
                id = o.optString("id"),
                customerUid = o.optString("customerUid"),
                restaurantId = o.optString("restaurantId"),
                restaurantOwnerUid = o.optString("restaurantOwnerUid"),
                restaurantName = o.optString("restaurantName"),
                restaurantAddress = o.optString("restaurantAddress"),
                restaurantLat = o.optDouble("restaurantLat", 30.7333),
                restaurantLng = o.optDouble("restaurantLng", 76.7794),
                restaurantVirtualPhone = o.optString("restaurantVirtualPhone"),
                driverUid = o.optString("driverUid"),
                driverName = o.optString("driverName"),
                driverVirtualPhone = o.optString("driverVirtualPhone"),
                customerName = o.optString("customerName"),
                customerAddress = o.optString("customerAddress"),
                customerLat = o.optDouble("customerLat", 30.73),
                customerLng = o.optDouble("customerLng", 76.77),
                customerVirtualPhone = o.optString("customerVirtualPhone"),
                itemsSummary = o.optString("itemsSummary"),
                itemTotal = o.optDouble("itemTotal", 0.0),
                platformFee = o.optDouble("platformFee", 9.0),
                supplyFee = o.optDouble("supplyFee", 12.0),
                donateFee = o.optDouble("donateFee", 3.0),
                distanceKm = o.optDouble("distanceKm", 0.0),
                deliveryFee = o.optDouble("deliveryFee", 0.0),
                nightFareBonus = o.optDouble("nightFareBonus", 0.0),
                kmBonus = o.optDouble("kmBonus", 0.0),
                grandTotal = o.optDouble("grandTotal", 0.0),
                paymentMethod = o.optString("paymentMethod", "COD"),
                paymentStatus = o.optString("paymentStatus", "PENDING"),
                utrReference = o.optString("utrReference"),
                status = o.optString("status", "PLACED"),
                pickupOtp = o.optString("pickupOtp", "0000"),
                riderLat = o.optDouble("riderLat", 30.7333),
                riderLng = o.optDouble("riderLng", 76.7794),
                riderHeading = o.optDouble("riderHeading", 0.0),
                drivingMode = o.optString("drivingMode", "GPS"),
                timeline = timelineList,
                createdAt = Timestamp(Date(o.optLong("createdMs", System.currentTimeMillis())))
            )
        }
        ticketsFlow.value = parseArray("tickets") { o ->
            SupportTicket(
                id = o.optString("id"),
                userUid = o.optString("userUid"),
                userName = o.optString("userName"),
                userPhone = o.optString("userPhone"),
                appRole = o.optString("appRole", "CUSTOMER"),
                orderId = o.optString("orderId"),
                subject = o.optString("subject"),
                message = o.optString("message"),
                status = o.optString("status", "OPEN"),
                adminReply = o.optString("adminReply"),
                supportChannel = o.optString("supportChannel"),
                createdAt = Timestamp(Date(o.optLong("createdMs", System.currentTimeMillis())))
            )
        }
        withdrawalsFlow.value = parseArray("withdrawals") { o ->
            WithdrawalRequest(
                id = o.optString("id"),
                userUid = o.optString("userUid"),
                role = o.optString("role", "DELIVERY"),
                amount = o.optDouble("amount", 0.0),
                kmBonusAmount = o.optDouble("kmBonusAmount", 0.0),
                nightFareAmount = o.optDouble("nightFareAmount", 0.0),
                upiOrBank = o.optString("upiOrBank"),
                status = o.optString("status", "REQUESTED"),
                createdAt = Timestamp(Date(o.optLong("createdMs", System.currentTimeMillis())))
            )
        }
        val cfgRaw = prefs.getString("platform_config", null)
        if (!cfgRaw.isNullOrBlank()) {
            runCatching { JSONObject(cfgRaw) }.getOrNull()?.let { c ->
                configFlow.value = PlatformConfig(
                    platformFee = c.optDouble("platformFee", 9.0),
                    supplyFee = c.optDouble("supplyFee", 12.0),
                    donateFeeDefault = c.optDouble("donateFeeDefault", 3.0),
                    freeDeliveryMaxKm = c.optDouble("freeDeliveryMaxKm", 7.0),
                    distanceFeeBase = c.optDouble("distanceFeeBase", 25.0),
                    distanceFeePerKm = c.optDouble("distanceFeePerKm", 7.0),
                    nightFareStartHourIst = c.optLong("nightFareStartHourIst", 22L),
                    nightFareBonus = c.optDouble("nightFareBonus", 35.0),
                    kmBonusBelow7 = c.optDouble("kmBonusBelow7", 20.0),
                    kmBonusAbove7 = c.optDouble("kmBonusAbove7", 45.0),
                    customerSupportPhone = c.optString("customerSupportPhone", "+91-1800-267-4328"),
                    partnerSupportPhone = c.optString("partnerSupportPhone", "+91-1800-267-7278")
                )
            }
        }
    }

    private fun <T> parseArray(key: String, mapper: (JSONObject) -> T): List<T> {
        val raw = prefs.getString(key, "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        val list = ArrayList<T>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            runCatching { mapper(obj) }.getOrNull()?.let { list.add(it) }
        }
        return list
    }

    private fun markDirtyAndPushWorkspace() {
        val version = System.currentTimeMillis()
        prefs.edit().putLong(AnshEatsWorkspaceProvider.KEY_WORKSPACE_VERSION, version).apply()
        AnshEatsWorkspaceSync.pushWorkspaceAsync(appContext, prefs, version)
    }

    private fun <T> saveArray(key: String, list: List<T>, toJson: (T) -> JSONObject) {
        val arr = JSONArray()
        list.forEach { arr.put(toJson(it)) }
        prefs.edit().putString(key, arr.toString()).apply()
        markDirtyAndPushWorkspace()
    }

    private fun saveUsers(list: List<UserProfile>) {
        usersFlow.value = list
        saveArray("users", list) { u ->
            JSONObject().apply {
                put("id", u.id)
                put("userId", u.userId)
                put("email", u.email)
                put("displayName", u.displayName)
                put("phone", u.phone)
                put("passwordHash", u.passwordHash)
                put("role", u.role)
                put("walletBalance", u.walletBalance)
                put("language", u.language)
                put("accountStatus", u.accountStatus)
                put("createdMs", (u.createdAt?.toDate()?.time ?: System.currentTimeMillis()))
            }
        }
    }

    private fun saveRestaurants(list: List<Restaurant>) {
        restaurantsFlow.value = list
        saveArray("restaurants", list) { r ->
            JSONObject().apply {
                put("id", r.id)
                put("ownerUid", r.ownerUid)
                put("name", r.name)
                put("cuisine", r.cuisine)
                put("description", r.description)
                put("address", r.address)
                put("lat", r.lat)
                put("lng", r.lng)
                put("phone", r.phone)
                put("virtualNumber", r.virtualNumber)
                put("kycPan", r.kycPan)
                put("kycFssai", r.kycFssai)
                put("kycGstin", r.kycGstin)
                put("kycBankAccount", r.kycBankAccount)
                put("kycIfsc", r.kycIfsc)
                put("kycShopPhotoUri", r.kycShopPhotoUri)
                put("kycStatus", r.kycStatus)
                put("openStatus", r.openStatus)
                put("rating", r.rating)
                put("prepTimeMins", r.prepTimeMins)
            }
        }
    }

    private fun saveMenuItems(list: List<MenuItem>) {
        menuItemsFlow.value = list
        saveArray("menuItems", list) { m ->
            JSONObject().apply {
                put("id", m.id)
                put("ownerUid", m.ownerUid)
                put("restaurantId", m.restaurantId)
                put("name", m.name)
                put("description", m.description)
                put("category", m.category)
                put("price", m.price)
                put("veg", m.veg)
                put("available", m.available)
                put("prepMins", m.prepMins)
            }
        }
    }

    private fun saveDrivers(list: List<DeliveryPartner>) {
        driversFlow.value = list
        saveArray("drivers", list) { d ->
            JSONObject().apply {
                put("id", d.id)
                put("driverUid", d.driverUid)
                put("fullName", d.fullName)
                put("phone", d.phone)
                put("vehicleType", d.vehicleType)
                put("vehicleNumber", d.vehicleNumber)
                put("kycAadhaar", d.kycAadhaar)
                put("kycLicense", d.kycLicense)
                put("kycRcNumber", d.kycRcNumber)
                put("kycBankUpi", d.kycBankUpi)
                put("kycPhotoUri", d.kycPhotoUri)
                put("kycStatus", d.kycStatus)
                put("onlineStatus", d.onlineStatus)
                put("activeGigSlot", d.activeGigSlot)
                put("activeGigEndEpochMs", d.activeGigEndEpochMs)
                put("currentLat", d.currentLat)
                put("currentLng", d.currentLng)
                put("currentHeading", d.currentHeading)
                put("virtualNumber", d.virtualNumber)
                put("totalEarnings", d.totalEarnings)
                put("withdrawableBalance", d.withdrawableBalance)
                put("totalDeliveries", d.totalDeliveries)
            }
        }
    }

    private fun saveGigs(list: List<GigBooking>) {
        gigsFlow.value = list
        saveArray("gigs", list) { g ->
            JSONObject().apply {
                put("id", g.id)
                put("driverUid", g.driverUid)
                put("slotLabel", g.slotLabel)
                put("dateKey", g.dateKey)
                put("startHourIst", g.startHourIst)
                put("endHourIst", g.endHourIst)
                put("endEpochMs", g.endEpochMs)
                put("nightFareEligible", g.nightFareEligible)
                put("status", g.status)
            }
        }
    }

    private fun saveOrders(list: List<Order>) {
        ordersFlow.value = list
        saveArray("orders", list) { o ->
            JSONObject().apply {
                put("id", o.id)
                put("customerUid", o.customerUid)
                put("restaurantId", o.restaurantId)
                put("restaurantOwnerUid", o.restaurantOwnerUid)
                put("restaurantName", o.restaurantName)
                put("restaurantAddress", o.restaurantAddress)
                put("restaurantLat", o.restaurantLat)
                put("restaurantLng", o.restaurantLng)
                put("restaurantVirtualPhone", o.restaurantVirtualPhone)
                put("driverUid", o.driverUid)
                put("driverName", o.driverName)
                put("driverVirtualPhone", o.driverVirtualPhone)
                put("customerName", o.customerName)
                put("customerAddress", o.customerAddress)
                put("customerLat", o.customerLat)
                put("customerLng", o.customerLng)
                put("customerVirtualPhone", o.customerVirtualPhone)
                put("itemsSummary", o.itemsSummary)
                put("itemTotal", o.itemTotal)
                put("platformFee", o.platformFee)
                put("supplyFee", o.supplyFee)
                put("donateFee", o.donateFee)
                put("distanceKm", o.distanceKm)
                put("deliveryFee", o.deliveryFee)
                put("nightFareBonus", o.nightFareBonus)
                put("kmBonus", o.kmBonus)
                put("grandTotal", o.grandTotal)
                put("paymentMethod", o.paymentMethod)
                put("paymentStatus", o.paymentStatus)
                put("utrReference", o.utrReference)
                put("status", o.status)
                put("pickupOtp", o.pickupOtp)
                put("riderLat", o.riderLat)
                put("riderLng", o.riderLng)
                put("riderHeading", o.riderHeading)
                put("drivingMode", o.drivingMode)
                put("createdMs", (o.createdAt?.toDate()?.time ?: System.currentTimeMillis()))
                val tArr = JSONArray()
                o.timeline.forEach { t ->
                    tArr.put(
                        JSONObject().apply {
                            put("status", t["status"]?.toString() ?: "")
                            put("label", t["label"]?.toString() ?: "")
                            put("timeEpochMs", (t["timeEpochMs"] as? Number)?.toLong() ?: 0L)
                        }
                    )
                }
                put("timeline", tArr)
            }
        }
    }

    private fun saveTickets(list: List<SupportTicket>) {
        ticketsFlow.value = list
        saveArray("tickets", list) { t ->
            JSONObject().apply {
                put("id", t.id)
                put("userUid", t.userUid)
                put("userName", t.userName)
                put("userPhone", t.userPhone)
                put("appRole", t.appRole)
                put("orderId", t.orderId)
                put("subject", t.subject)
                put("message", t.message)
                put("status", t.status)
                put("adminReply", t.adminReply)
                put("supportChannel", t.supportChannel)
                put("createdMs", (t.createdAt?.toDate()?.time ?: System.currentTimeMillis()))
            }
        }
    }

    private fun saveWithdrawals(list: List<WithdrawalRequest>) {
        withdrawalsFlow.value = list
        saveArray("withdrawals", list) { w ->
            JSONObject().apply {
                put("id", w.id)
                put("userUid", w.userUid)
                put("role", w.role)
                put("amount", w.amount)
                put("kmBonusAmount", w.kmBonusAmount)
                put("nightFareAmount", w.nightFareAmount)
                put("upiOrBank", w.upiOrBank)
                put("status", w.status)
                put("createdMs", (w.createdAt?.toDate()?.time ?: System.currentTimeMillis()))
            }
        }
    }

    private fun currentEmailUid(): String =
        EmailOtpManager.getActiveSession(appContext)?.uid
            ?: throw IllegalStateException("Please Login or Create Account first")

    // --- Operations ---

    fun observeUserProfile(uid: String): Flow<UserProfile?> =
        usersFlow.map { list -> list.firstOrNull { it.userId == uid || it.id == uid } }

    fun ensureUserProfile(role: String): Result<UserProfile> {
        AnshEatsWorkspaceSync.pullLatestWorkspaceIfNewer(appContext).let { if (it) loadAll() }
        val session = EmailOtpManager.getActiveSession(appContext)
            ?: return Result.failure(IllegalStateException("Not signed in"))
        val existing = usersFlow.value.firstOrNull { it.userId == session.uid }
        if (existing != null) return Result.success(existing)
        val safeRole = when {
            role == "ADMIN" -> "ADMIN"
            session.email.equals("ajexo471@gmail.com", ignoreCase = true) -> "ADMIN"
            else -> role
        }
        val created = UserProfile(
            id = session.uid,
            userId = session.uid,
            email = session.email,
            displayName = session.displayName,
            phone = "",
            passwordHash = SecurityHashUtil.hashPassword(session.uid, "email_verified"),
            role = safeRole,
            walletBalance = 0.0,
            language = "en",
            accountStatus = "ACTIVE",
            createdAt = Timestamp.now()
        )
        saveUsers(usersFlow.value + created)
        return Result.success(created)
    }

    fun ensureAdminRecord(): Result<Unit> {
        val session = EmailOtpManager.getActiveSession(appContext)
            ?: return Result.failure(IllegalStateException("Not signed in"))
        val existing = usersFlow.value.firstOrNull { it.userId == session.uid }
        if (existing == null) {
            ensureUserProfile("ADMIN")
        } else if (existing.role != "ADMIN") {
            saveUsers(usersFlow.value.map { if (it.userId == session.uid) it.copy(role = "ADMIN") else it })
        }
        return Result.success(Unit)
    }

    fun savePhoneAndPassword(phone: String, password: String): Result<Unit> {
        val uid = currentEmailUid()
        require(phone.trim().length in 8..20) { "Enter a valid phone number (8-20 digits)" }
        require(password.length >= 6) { "Password must be at least 6 characters" }
        val hash = SecurityHashUtil.hashPassword(uid, password)
        saveUsers(
            usersFlow.value.map {
                if (it.userId == uid) it.copy(phone = phone.trim(), passwordHash = hash) else it
            }
        )
        return Result.success(Unit)
    }

    fun verifyPhoneAndPassword(phone: String, password: String): Result<Boolean> {
        val uid = currentEmailUid()
        val profile = usersFlow.value.firstOrNull { it.userId == uid }
            ?: return Result.failure(IllegalStateException("Profile missing"))
        val expected = SecurityHashUtil.hashPassword(uid, password)
        return Result.success(profile.phone.trim() == phone.trim() && profile.passwordHash == expected)
    }

    fun updateLanguagePreference(langCode: String): Result<Unit> {
        val uid = currentEmailUid()
        saveUsers(usersFlow.value.map { if (it.userId == uid) it.copy(language = langCode) else it })
        return Result.success(Unit)
    }

    fun topUpAnshEatsMoney(amount: Double): Result<Unit> {
        val uid = currentEmailUid()
        require(amount > 0 && amount <= 50000) { "Invalid top-up amount" }
        saveUsers(usersFlow.value.map { if (it.userId == uid) it.copy(walletBalance = it.walletBalance + amount) else it })
        return Result.success(Unit)
    }

    fun observePlatformConfig(): Flow<PlatformConfig> = configFlow

    fun savePlatformConfig(config: PlatformConfig): Result<Unit> {
        configFlow.value = config
        val json = JSONObject().apply {
            put("platformFee", config.platformFee)
            put("supplyFee", config.supplyFee)
            put("donateFeeDefault", config.donateFeeDefault)
            put("freeDeliveryMaxKm", config.freeDeliveryMaxKm)
            put("distanceFeeBase", config.distanceFeeBase)
            put("distanceFeePerKm", config.distanceFeePerKm)
            put("nightFareStartHourIst", config.nightFareStartHourIst)
            put("nightFareBonus", config.nightFareBonus)
            put("kmBonusBelow7", config.kmBonusBelow7)
            put("kmBonusAbove7", config.kmBonusAbove7)
            put("customerSupportPhone", config.customerSupportPhone)
            put("partnerSupportPhone", config.partnerSupportPhone)
        }
        prefs.edit().putString("platform_config", json.toString()).apply()
        markDirtyAndPushWorkspace()
        return Result.success(Unit)
    }

    fun observeApprovedRestaurants(): Flow<List<Restaurant>> =
        restaurantsFlow.map { list -> list.filter { it.kycStatus == "APPROVED" } }

    fun observePartnerRestaurants(ownerUid: String): Flow<List<Restaurant>> =
        restaurantsFlow.map { list -> list.filter { it.ownerUid == ownerUid } }

    fun observeAllRestaurants(): Flow<List<Restaurant>> = restaurantsFlow

    fun submitRestaurantKyc(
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
        val uid = currentEmailUid()
        val restaurantId = "rest_$uid"
        val existing = restaurantsFlow.value.firstOrNull { it.id == restaurantId }
        val updated = (existing ?: Restaurant(
            id = restaurantId,
            ownerUid = uid,
            virtualNumber = PricingAndGeoCalculator.generateMaskedVirtualNumber(uid),
            kycStatus = "PENDING",
            openStatus = true
        )).copy(
            name = name.trim(),
            cuisine = cuisine.trim(),
            description = description.trim(),
            address = address.trim(),
            lat = lat,
            lng = lng,
            phone = phone.trim(),
            kycPan = kycPan.trim().uppercase(),
            kycFssai = kycFssai.trim(),
            kycGstin = kycGstin.trim().uppercase(),
            kycBankAccount = kycBankAccount.trim(),
            kycIfsc = kycIfsc.trim().uppercase(),
            kycShopPhotoUri = kycShopPhotoUri
        )
        saveRestaurants(restaurantsFlow.value.filterNot { it.id == restaurantId } + updated)
        return Result.success(restaurantId)
    }

    fun toggleRestaurantOpen(restaurantId: String, openStatus: Boolean): Result<Unit> {
        saveRestaurants(restaurantsFlow.value.map { if (it.id == restaurantId) it.copy(openStatus = openStatus) else it })
        return Result.success(Unit)
    }

    fun adminUpdateRestaurantKyc(restaurantId: String, kycStatus: String): Result<Unit> {
        saveRestaurants(restaurantsFlow.value.map { if (it.id == restaurantId) it.copy(kycStatus = kycStatus) else it })
        return Result.success(Unit)
    }

    fun observeAvailableMenuItems(restaurantId: String): Flow<List<MenuItem>> =
        menuItemsFlow.map { list -> list.filter { it.restaurantId == restaurantId && it.available } }

    fun observePartnerMenuItems(restaurantId: String, ownerUid: String): Flow<List<MenuItem>> =
        menuItemsFlow.map { list -> list.filter { it.restaurantId == restaurantId && it.ownerUid == ownerUid } }

    fun addMenuItem(
        restaurantId: String,
        name: String,
        description: String,
        category: String,
        price: Double,
        veg: Boolean,
        prepMins: Long
    ): Result<Unit> {
        val uid = currentEmailUid()
        val item = MenuItem(
            id = "menu_${UUID.randomUUID().toString().take(10).replace("-", "")}",
            ownerUid = uid,
            restaurantId = restaurantId,
            name = name.trim(),
            description = description.trim(),
            category = category.trim(),
            price = price,
            veg = veg,
            available = true,
            prepMins = prepMins.coerceIn(1L, 120L)
        )
        saveMenuItems(menuItemsFlow.value + item)
        return Result.success(Unit)
    }

    fun toggleMenuItemAvailability(itemId: String, available: Boolean): Result<Unit> {
        saveMenuItems(menuItemsFlow.value.map { if (it.id == itemId) it.copy(available = available) else it })
        return Result.success(Unit)
    }

    fun observeDeliveryPartner(driverUid: String): Flow<DeliveryPartner?> =
        driversFlow.map { list -> list.firstOrNull { it.driverUid == driverUid } }

    fun observeAllDeliveryPartners(): Flow<List<DeliveryPartner>> = driversFlow

    fun submitDeliveryKyc(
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
        val uid = currentEmailUid()
        val existing = driversFlow.value.firstOrNull { it.driverUid == uid }
        val updated = (existing ?: DeliveryPartner(
            id = uid,
            driverUid = uid,
            kycStatus = "PENDING",
            virtualNumber = PricingAndGeoCalculator.generateMaskedVirtualNumber(uid)
        )).copy(
            fullName = fullName.trim(),
            phone = phone.trim(),
            vehicleType = vehicleType,
            vehicleNumber = vehicleNumber.trim().uppercase(),
            kycAadhaar = kycAadhaar.trim(),
            kycLicense = kycLicense.trim().uppercase(),
            kycRcNumber = kycRcNumber.trim().uppercase(),
            kycBankUpi = kycBankUpi.trim(),
            kycPhotoUri = kycPhotoUri
        )
        saveDrivers(driversFlow.value.filterNot { it.driverUid == uid } + updated)
        return Result.success(Unit)
    }

    fun adminUpdateDeliveryKyc(driverUid: String, kycStatus: String): Result<Unit> {
        saveDrivers(driversFlow.value.map { if (it.driverUid == driverUid) it.copy(kycStatus = kycStatus) else it })
        return Result.success(Unit)
    }

    fun observeDriverGigs(driverUid: String): Flow<List<GigBooking>> =
        gigsFlow.map { list -> list.filter { it.driverUid == driverUid } }

    fun bookGigSlot(
        slotLabel: String,
        dateKey: String,
        startHourIst: Long,
        endHourIst: Long,
        endEpochMs: Long,
        nightFareEligible: Boolean
    ): Result<Unit> {
        val uid = currentEmailUid()
        val gigId = "gig_${dateKey}_${startHourIst}_${endHourIst}".replace("-", "_")
        val booking = GigBooking(
            id = gigId,
            driverUid = uid,
            slotLabel = slotLabel,
            dateKey = dateKey,
            startHourIst = startHourIst,
            endHourIst = endHourIst,
            endEpochMs = endEpochMs,
            nightFareEligible = nightFareEligible,
            status = "ACTIVE"
        )
        saveGigs(gigsFlow.value.filterNot { it.id == gigId } + booking)
        saveDrivers(
            driversFlow.value.map {
                if (it.driverUid == uid) it.copy(activeGigSlot = slotLabel, activeGigEndEpochMs = endEpochMs, onlineStatus = true)
                else it
            }
        )
        return Result.success(Unit)
    }

    fun setDriverOnlineStatus(online: Boolean): Result<Unit> {
        val uid = currentEmailUid()
        saveDrivers(driversFlow.value.map { if (it.driverUid == uid) it.copy(onlineStatus = online) else it })
        return Result.success(Unit)
    }

    fun updateDriverTelemetry(lat: Double, lng: Double, heading: Double): Result<Unit> {
        val uid = currentEmailUid()
        saveDrivers(
            driversFlow.value.map {
                if (it.driverUid == uid) it.copy(currentLat = lat, currentLng = lng, currentHeading = heading) else it
            }
        )
        return Result.success(Unit)
    }

    fun placeOrder(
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
        val uid = currentEmailUid()
        val orderId = "ord_${UUID.randomUUID().toString().take(12).replace("-", "")}"
        val distanceKm = PricingAndGeoCalculator.haversineKm(restaurant.lat, restaurant.lng, customerLat, customerLng)
        val deliveryFee = PricingAndGeoCalculator.calculateDeliveryFee(distanceKm, config)
        val kmBonus = PricingAndGeoCalculator.calculateKmBonus(distanceKm, config)
        val nightBonus = if (PricingAndGeoCalculator.isNightFareActiveIst(config.nightFareStartHourIst.toInt())) config.nightFareBonus else 0.0
        val grandTotal = itemTotal + config.platformFee + config.supplyFee + donateFee + deliveryFee

        val paymentStatus = when (paymentMethod) {
            "COD" -> "PAID_COD"
            "ONLINE_MANUAL" -> "PENDING_VERIFICATION"
            "ANSHEATS_MONEY" -> {
                val user = usersFlow.value.firstOrNull { it.userId == uid }
                val bal = user?.walletBalance ?: 0.0
                if (bal < grandTotal) {
                    return Result.failure(IllegalArgumentException("Insufficient AnshEats Money balance (₹$bal)"))
                }
                saveUsers(usersFlow.value.map { if (it.userId == uid) it.copy(walletBalance = bal - grandTotal) else it })
                "VERIFIED"
            }
            else -> "PENDING"
        }

        val order = Order(
            id = orderId,
            customerUid = uid,
            restaurantId = restaurant.id,
            restaurantOwnerUid = restaurant.ownerUid,
            restaurantName = restaurant.name,
            restaurantAddress = restaurant.address,
            restaurantLat = restaurant.lat,
            restaurantLng = restaurant.lng,
            restaurantVirtualPhone = restaurant.virtualNumber.ifBlank { PricingAndGeoCalculator.generateMaskedVirtualNumber(restaurant.id) },
            customerName = customerName.trim(),
            customerAddress = customerAddress.trim(),
            customerLat = customerLat,
            customerLng = customerLng,
            customerVirtualPhone = PricingAndGeoCalculator.generateMaskedVirtualNumber(uid),
            itemsSummary = itemsSummary.trim(),
            itemTotal = itemTotal,
            platformFee = config.platformFee,
            supplyFee = config.supplyFee,
            donateFee = donateFee,
            distanceKm = distanceKm,
            deliveryFee = deliveryFee,
            nightFareBonus = nightBonus,
            kmBonus = kmBonus,
            grandTotal = grandTotal,
            paymentMethod = paymentMethod,
            paymentStatus = paymentStatus,
            utrReference = utrReference.trim(),
            status = "PLACED",
            pickupOtp = PricingAndGeoCalculator.generatePickupOtp(),
            riderLat = restaurant.lat,
            riderLng = restaurant.lng,
            timeline = listOf(mapOf("status" to "PLACED", "label" to "Order Placed (No GST • Transparent Fees)", "timeEpochMs" to System.currentTimeMillis())),
            createdAt = Timestamp.now()
        )
        saveOrders(listOf(order) + ordersFlow.value)
        return Result.success(orderId)
    }

    fun observeCustomerOrders(uid: String): Flow<List<Order>> =
        ordersFlow.map { list -> list.filter { it.customerUid == uid } }

    fun observeRestaurantOrders(ownerUid: String): Flow<List<Order>> =
        ordersFlow.map { list -> list.filter { it.restaurantOwnerUid == ownerUid } }

    fun observeAvailableOrdersForDriver(): Flow<List<Order>> =
        ordersFlow.map { list -> list.filter { it.driverUid.isBlank() && it.status in listOf("ACCEPTED", "PREPARING", "READY_FOR_PICKUP") } }

    fun observeDriverOrders(driverUid: String): Flow<List<Order>> =
        ordersFlow.map { list -> list.filter { it.driverUid == driverUid } }

    fun observeAllOrders(): Flow<List<Order>> = ordersFlow

    fun updateOrderStatus(order: Order, newStatus: String, timelineLabel: String): Result<Unit> {
        val nextTimeline = (order.timeline + mapOf("status" to newStatus, "label" to timelineLabel, "timeEpochMs" to System.currentTimeMillis())).takeLast(24)
        saveOrders(ordersFlow.value.map { if (it.id == order.id) it.copy(status = newStatus, timeline = nextTimeline) else it })
        return Result.success(Unit)
    }

    fun claimOrderAsDriver(order: Order, partner: DeliveryPartner): Result<Unit> {
        val uid = currentEmailUid()
        val nextTimeline = (order.timeline + mapOf("status" to "DRIVER_ASSIGNED", "label" to "Rider ${partner.fullName} assigned", "timeEpochMs" to System.currentTimeMillis())).takeLast(24)
        saveOrders(
            ordersFlow.value.map {
                if (it.id == order.id) {
                    it.copy(
                        driverUid = uid,
                        driverName = partner.fullName,
                        driverVirtualPhone = partner.virtualNumber.ifBlank { PricingAndGeoCalculator.generateMaskedVirtualNumber(uid) },
                        status = "DRIVER_ASSIGNED",
                        riderLat = partner.currentLat,
                        riderLng = partner.currentLng,
                        riderHeading = partner.currentHeading,
                        drivingMode = "GPS",
                        timeline = nextTimeline
                    )
                } else it
            }
        )
        return Result.success(Unit)
    }

    fun verifyPickupOtpAndPickOrder(order: Order, enteredOtp: String): Result<Unit> {
        if (enteredOtp.trim() != order.pickupOtp.trim()) {
            return Result.failure(IllegalArgumentException("Incorrect 4-digit Pickup OTP"))
        }
        return updateOrderStatus(order, "PICKED_UP", "Pickup OTP verified • Picked your order")
    }

    fun completeOrderDelivery(order: Order): Result<Unit> {
        val uid = currentEmailUid()
        val payout = 30.0 + order.deliveryFee + order.kmBonus + order.nightFareBonus
        val nextTimeline = (order.timeline + mapOf("status" to "DELIVERED", "label" to "Delivered • Earned ₹${payout.toInt()}", "timeEpochMs" to System.currentTimeMillis())).takeLast(24)
        saveOrders(
            ordersFlow.value.map {
                if (it.id == order.id) it.copy(status = "DELIVERED", riderLat = order.customerLat, riderLng = order.customerLng, timeline = nextTimeline)
                else it
            }
        )
        saveDrivers(
            driversFlow.value.map {
                if (it.driverUid == uid) {
                    it.copy(
                        totalEarnings = it.totalEarnings + payout,
                        withdrawableBalance = it.withdrawableBalance + payout,
                        totalDeliveries = it.totalDeliveries + 1L
                    )
                } else it
            }
        )
        return Result.success(Unit)
    }

    fun updateOrderLiveCoordinates(orderId: String, lat: Double, lng: Double, heading: Double, drivingMode: String): Result<Unit> {
        saveOrders(
            ordersFlow.value.map {
                if (it.id == orderId) it.copy(riderLat = lat, riderLng = lng, riderHeading = heading, drivingMode = drivingMode)
                else it
            }
        )
        return Result.success(Unit)
    }

    fun verifyManualPayment(orderId: String, status: String): Result<Unit> {
        saveOrders(ordersFlow.value.map { if (it.id == orderId) it.copy(paymentStatus = status) else it })
        return Result.success(Unit)
    }

    fun observeMyTickets(uid: String): Flow<List<SupportTicket>> =
        ticketsFlow.map { list -> list.filter { it.userUid == uid } }

    fun observeAllTickets(): Flow<List<SupportTicket>> = ticketsFlow

    fun createSupportTicket(
        userName: String,
        userPhone: String,
        appRole: String,
        orderId: String,
        subject: String,
        message: String,
        supportChannel: String
    ): Result<Unit> {
        val uid = currentEmailUid()
        val t = SupportTicket(
            id = "tkt_${UUID.randomUUID().toString().take(10).replace("-", "")}",
            userUid = uid,
            userName = userName.ifBlank { "AnshEats User" },
            userPhone = userPhone,
            appRole = appRole,
            orderId = orderId,
            subject = subject.trim(),
            message = message.trim(),
            status = "OPEN",
            supportChannel = supportChannel,
            createdAt = Timestamp.now()
        )
        saveTickets(listOf(t) + ticketsFlow.value)
        return Result.success(Unit)
    }

    fun adminReplyTicket(ticketId: String, status: String, reply: String): Result<Unit> {
        saveTickets(ticketsFlow.value.map { if (it.id == ticketId) it.copy(status = status, adminReply = reply.trim()) else it })
        return Result.success(Unit)
    }

    fun observeMyWithdrawals(uid: String): Flow<List<WithdrawalRequest>> =
        withdrawalsFlow.map { list -> list.filter { it.userUid == uid } }

    fun observeAllWithdrawals(): Flow<List<WithdrawalRequest>> = withdrawalsFlow

    fun requestWithdrawal(
        role: String,
        amount: Double,
        kmBonusAmount: Double,
        nightFareAmount: Double,
        upiOrBank: String
    ): Result<Unit> {
        val uid = currentEmailUid()
        require(amount > 0) { "Amount must be positive" }
        if (role == "DELIVERY") {
            val driver = driversFlow.value.firstOrNull { it.driverUid == uid }
            val avail = driver?.withdrawableBalance ?: 0.0
            if (avail < amount) return Result.failure(IllegalArgumentException("Available balance is ₹$avail"))
            saveDrivers(driversFlow.value.map { if (it.driverUid == uid) it.copy(withdrawableBalance = avail - amount) else it })
        }
        val req = WithdrawalRequest(
            id = "wd_${UUID.randomUUID().toString().take(10).replace("-", "")}",
            userUid = uid,
            role = role,
            amount = amount,
            kmBonusAmount = kmBonusAmount,
            nightFareAmount = nightFareAmount,
            upiOrBank = upiOrBank.trim(),
            status = "REQUESTED",
            createdAt = Timestamp.now()
        )
        saveWithdrawals(listOf(req) + withdrawalsFlow.value)
        return Result.success(Unit)
    }

    fun adminUpdateWithdrawal(id: String, status: String): Result<Unit> {
        saveWithdrawals(withdrawalsFlow.value.map { if (it.id == id) it.copy(status = status) else it })
        return Result.success(Unit)
    }

    fun observeAllUsers(): Flow<List<UserProfile>> = usersFlow

    fun adminUpdateUser(
        targetUid: String,
        displayName: String,
        phone: String,
        role: String,
        walletBalance: Double,
        accountStatus: String
    ): Result<Unit> {
        saveUsers(
            usersFlow.value.map {
                if (it.userId == targetUid) {
                    it.copy(
                        displayName = displayName.trim(),
                        phone = phone.trim(),
                        role = role,
                        walletBalance = walletBalance,
                        accountStatus = accountStatus
                    )
                } else it
            }
        )
        return Result.success(Unit)
    }

    fun observeMyCallAnalytics(uid: String): Flow<List<CallAnalytics>> =
        callAnalyticsFlow.map { list -> list.filter { uid in it.participantUids } }

    fun observeAllCallAnalytics(): Flow<List<CallAnalytics>> = callAnalyticsFlow

    companion object {
        @Volatile
        private var INSTANCE: LocalEmailSessionStore? = null

        fun getInstance(context: Context): LocalEmailSessionStore {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: LocalEmailSessionStore(context.applicationContext).also { INSTANCE = it }
            }
        }

        fun reloadIfInitialized(context: Context) {
            INSTANCE?.reloadAllFromPrefs()
        }
    }
}
