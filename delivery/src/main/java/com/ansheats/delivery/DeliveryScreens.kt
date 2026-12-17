package com.ansheats.delivery

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NightlightRound
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.ansheats.core.R as CoreR
import com.ansheats.core.auth.PhonePasswordSecurityScreen
import com.ansheats.core.auth.signOut
import com.ansheats.core.calls.AnshEatsCallSheet
import com.ansheats.core.calls.CallAnalyticsSection
import com.ansheats.core.calls.IncomingCallListenerOverlay
import com.ansheats.core.i18n.AppLanguage
import com.ansheats.core.i18n.LanguageManager
import com.ansheats.core.location.LeafletLiveRouteMap
import com.ansheats.core.location.ManualBikeSteeringControl
import com.ansheats.core.location.rememberDeviceGpsState
import com.ansheats.core.model.DeliveryPartner
import com.ansheats.core.model.GigBooking
import com.ansheats.core.model.Order
import com.ansheats.core.model.PlatformConfig
import com.ansheats.core.model.PricingAndGeoCalculator
import com.ansheats.core.model.UiState
import com.ansheats.core.theme.AnshEmerald
import com.ansheats.core.theme.MonoFontFamily
import com.ansheats.core.ui.AnshEatsLoadingScreen
import com.ansheats.core.ui.AnshEatsProfileErrorScreen
import com.ansheats.core.ui.DeepOrderTimelineCard
import com.ansheats.core.ui.LanguageSelectorDialog
import com.ansheats.core.ui.SupportCenterPanel
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.cos
import kotlin.math.sin

private enum class DeliveryTab { RADAR, GIGS, WALLET, SUPPORT }

private data class GigSlotTemplate(val label: String, val startHourIst: Long, val endHourIst: Long, val nightSurge: Boolean)

private val GIG_SLOTS = listOf(
    GigSlotTemplate("08:00 AM - 10:00 AM", 8L, 10L, false),
    GigSlotTemplate("10:00 AM - 12:00 PM", 10L, 12L, false),
    GigSlotTemplate("12:00 PM - 02:00 PM", 12L, 14L, false),
    GigSlotTemplate("02:00 PM - 04:00 PM", 14L, 16L, false),
    GigSlotTemplate("04:00 PM - 07:00 PM", 16L, 19L, false),
    GigSlotTemplate("07:00 PM - 10:00 PM", 19L, 22L, false),
    GigSlotTemplate("10:00 PM - 01:00 AM (Night Fare)", 22L, 25L, true)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeliveryAppScreen(
    viewModel: DeliveryViewModel,
    db: FirebaseFirestore,
    languageManager: LanguageManager
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }

    val profileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val partnerState by viewModel.deliveryPartner.collectAsStateWithLifecycle()
    val gigsState by viewModel.gigs.collectAsStateWithLifecycle()
    val availOrdersState by viewModel.availableOrders.collectAsStateWithLifecycle()
    val myOrdersState by viewModel.myOrders.collectAsStateWithLifecycle()
    val withdrawalsState by viewModel.withdrawals.collectAsStateWithLifecycle()
    val ticketsState by viewModel.tickets.collectAsStateWithLifecycle()
    val callAnalyticsState by viewModel.callAnalytics.collectAsStateWithLifecycle()
    val config by viewModel.platformConfig.collectAsStateWithLifecycle()
    val currentLanguage by languageManager.languageFlow.collectAsStateWithLifecycle(initialValue = AppLanguage.ENGLISH)

    val (gpsState, requestGps) = rememberDeviceGpsState(active = true)
    val isEmailOnlySession = remember { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser == null }
    var phoneVerifiedInSession by remember { mutableStateOf(isEmailOnlySession) }
    var activeTab by remember { mutableStateOf(DeliveryTab.RADAR) }
    var showKycEditor by remember { mutableStateOf(false) }
    var showLangDialog by remember { mutableStateOf(false) }
    var callTarget by remember { mutableStateOf<Pair<Order, Pair<String, String>>?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    val profile = (profileState as? UiState.Success)?.data
    val partner = (partnerState as? UiState.Success)?.data

    // Auto-offline watcher when booked gig expires
    LaunchedEffect(partner?.onlineStatus, partner?.activeGigEndEpochMs) {
        if (partner != null && partner.onlineStatus && partner.activeGigEndEpochMs > 0L) {
            while (true) {
                if (System.currentTimeMillis() > partner.activeGigEndEpochMs) {
                    viewModel.repository.setDriverOnlineStatus(false)
                    snackbarHostState.showSnackbar("Booked gig ended — automatically switched Offline.")
                    break
                }
                delay(15_000L)
            }
        }
    }

    if (profileState is UiState.Loading || partnerState is UiState.Loading) {
        AnshEatsLoadingScreen(
            title = "AnshEats Delivery Partner",
            subtitle = "Loading rider profile & gig schedule...",
            onSignOut = { signOut(credentialManager, scope, context = context) }
        )
        return
    }
    val deliveryInitError = (profileState as? UiState.Error)?.message ?: (partnerState as? UiState.Error)?.message
    if (deliveryInitError != null) {
        AnshEatsProfileErrorScreen(
            title = "AnshEats Delivery Partner",
            errorMessage = deliveryInitError,
            onRetry = { scope.launch { viewModel.repository.ensureUserProfile("DELIVERY") } },
            onSignOut = { signOut(credentialManager, scope, context = context) }
        )
        return
    }
    if (profile != null && !isEmailOnlySession && (!phoneVerifiedInSession || profile.phone.isBlank() || profile.passwordHash.isBlank())) {
        PhonePasswordSecurityScreen(
            appTitle = "AnshEats Delivery Partner",
            profile = profile,
            repository = viewModel.repository,
            onVerified = { phoneVerifiedInSession = true },
            onSignOut = { signOut(credentialManager, scope, context = context) }
        )
        return
    }

    IncomingCallListenerOverlay(currentUid = viewModel.currentUserId, db = db)

    if (showLangDialog) {
        LanguageSelectorDialog(
            current = currentLanguage,
            onSelect = { lang ->
                scope.launch {
                    languageManager.setLanguage(lang)
                    viewModel.repository.updateLanguagePreference(lang.code)
                }
            },
            onDismiss = { showLangDialog = false }
        )
    }

    callTarget?.let { (ord, target) ->
        val (uid, role) = target
        AnshEatsCallSheet(
            orderId = ord.id,
            callerRole = "DELIVERY",
            calleeUid = uid,
            calleeRole = role,
            calleeLabel = if (role == "CUSTOMER") ord.customerName else ord.restaurantName,
            existingVirtualNumber = if (role == "CUSTOMER") ord.customerVirtualPhone else ord.restaurantVirtualPhone,
            db = db,
            onDismiss = { callTarget = null }
        )
    }

    if (partner == null || showKycEditor) {
        if (partner != null) BackHandler { showKycEditor = false }
        DeliveryKycWizardScreen(
            existing = partner,
            defaultName = profile?.displayName ?: "",
            defaultPhone = profile?.phone ?: "",
            onSubmit = { name, phone, vType, vNum, aadhaar, dl, rc, upi, photo ->
                scope.launch {
                    viewModel.repository.submitDeliveryKyc(name, phone, vType, vNum, aadhaar, dl, rc, upi, photo)
                        .onSuccess {
                            showKycEditor = false
                            snackbarHostState.showSnackbar("Rider KYC submitted for Admin verification!")
                        }.onFailure {
                            snackbarHostState.showSnackbar(it.localizedMessage ?: "KYC submission failed")
                        }
                }
            },
            onCancel = if (partner != null) ({ showKycEditor = false }) else null,
            onSignOut = { signOut(credentialManager, scope, context = context) }
        )
        return
    }

    val nightFareActive = PricingAndGeoCalculator.isNightFareActiveIst(config.nightFareStartHourIst.toInt())

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 840.dp
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(partner.fullName, fontWeight = FontWeight.Bold)
                            Text(
                                text = "KYC: ${partner.kycStatus} • ${if (partner.onlineStatus) "ONLINE (${partner.activeGigSlot})" else "OFFLINE"}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily
                            )
                        }
                    },
                    actions = {
                        Switch(
                            checked = partner.onlineStatus,
                            onCheckedChange = { goOnline ->
                                scope.launch {
                                    if (goOnline && (partner.activeGigEndEpochMs <= System.currentTimeMillis())) {
                                        snackbarHostState.showSnackbar("Book an active Gig slot first before going Online!")
                                        activeTab = DeliveryTab.GIGS
                                    } else {
                                        viewModel.repository.setDriverOnlineStatus(goOnline)
                                    }
                                }
                            }
                        )
                        IconButton(onClick = { showLangDialog = true }) {
                            Icon(Icons.Filled.Language, contentDescription = "Language")
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = activeTab == DeliveryTab.RADAR,
                            onClick = { activeTab = DeliveryTab.RADAR },
                            icon = { Icon(Icons.Filled.DirectionsBike, contentDescription = "Deliveries") },
                            label = { Text("Deliveries") }
                        )
                        NavigationBarItem(
                            selected = activeTab == DeliveryTab.GIGS,
                            onClick = { activeTab = DeliveryTab.GIGS },
                            icon = { Icon(Icons.Filled.CalendarMonth, contentDescription = "Gigs") },
                            label = { Text("Book Gigs") }
                        )
                        NavigationBarItem(
                            selected = activeTab == DeliveryTab.WALLET,
                            onClick = { activeTab = DeliveryTab.WALLET },
                            icon = { Icon(Icons.Filled.AccountBalanceWallet, contentDescription = "Wallet") },
                            label = { Text("Earnings") }
                        )
                        NavigationBarItem(
                            selected = activeTab == DeliveryTab.SUPPORT,
                            onClick = { activeTab = DeliveryTab.SUPPORT },
                            icon = { Icon(Icons.Filled.SupportAgent, contentDescription = "Support") },
                            label = { Text("Support") }
                        )
                    }
                }
            }
        ) { padding ->
            Row(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (useRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        DeliveryTab.entries.forEach { tab ->
                            val (icon, title) = when (tab) {
                                DeliveryTab.RADAR -> Icons.Filled.DirectionsBike to "Deliveries"
                                DeliveryTab.GIGS -> Icons.Filled.CalendarMonth to "Gigs"
                                DeliveryTab.WALLET -> Icons.Filled.AccountBalanceWallet to "Earnings"
                                DeliveryTab.SUPPORT -> Icons.Filled.SupportAgent to "Support"
                            }
                            NavigationRailItem(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                icon = { Icon(icon, contentDescription = title) },
                                label = { Text(title) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    val mod = Modifier.widthIn(max = 720.dp).fillMaxSize()
                    when (activeTab) {
                        DeliveryTab.RADAR -> DeliveryRadarAndActiveScreen(
                            partner = partner,
                            availOrdersState = availOrdersState,
                            myOrdersState = myOrdersState,
                            nightFareActive = nightFareActive,
                            config = config,
                            gpsLat = gpsState.lat,
                            gpsLng = gpsState.lng,
                            gpsBearing = gpsState.bearing,
                            hasGpsFix = gpsState.hasFix,
                            onRequestGps = requestGps,
                            repository = viewModel.repository,
                            onCallParty = { ord, uid, role -> callTarget = ord to (uid to role) },
                            onSnackbar = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                            modifier = mod
                        )
                        DeliveryTab.GIGS -> GigBookingScreen(
                            partner = partner,
                            gigs = (gigsState as? UiState.Success)?.data ?: emptyList(),
                            nightFareActive = nightFareActive,
                            config = config,
                            onBookSlot = { slot ->
                                scope.launch {
                                    val tz = TimeZone.getTimeZone("Asia/Kolkata")
                                    val cal = Calendar.getInstance(tz)
                                    val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }.format(Date())
                                    val endCal = (cal.clone() as Calendar).apply {
                                        if (slot.endHourIst >= 24L) {
                                            add(Calendar.DAY_OF_MONTH, 1)
                                            set(Calendar.HOUR_OF_DAY, (slot.endHourIst - 24L).toInt())
                                        } else {
                                            set(Calendar.HOUR_OF_DAY, slot.endHourIst.toInt())
                                        }
                                        set(Calendar.MINUTE, 0)
                                        set(Calendar.SECOND, 0)
                                    }
                                    val endEpoch = maxOf(endCal.timeInMillis, System.currentTimeMillis() + 2 * 3600_000L)
                                    viewModel.repository.bookGigSlot(
                                        slotLabel = slot.label,
                                        dateKey = dateKey,
                                        startHourIst = slot.startHourIst,
                                        endHourIst = if (slot.endHourIst >= 24L) 24L else slot.endHourIst,
                                        endEpochMs = endEpoch,
                                        nightFareEligible = slot.nightSurge
                                    ).onSuccess {
                                        snackbarHostState.showSnackbar("Gig booked: ${slot.label}. You are now ONLINE!")
                                    }.onFailure {
                                        snackbarHostState.showSnackbar(it.localizedMessage ?: "Gig booking failed")
                                    }
                                }
                            },
                            modifier = mod
                        )
                        DeliveryTab.WALLET -> DeliveryWalletScreen(
                            partner = partner,
                            withdrawals = (withdrawalsState as? UiState.Success)?.data ?: emptyList(),
                            config = config,
                            onWithdraw = { amt, upi ->
                                scope.launch {
                                    viewModel.repository.requestWithdrawal(
                                        role = "DELIVERY",
                                        amount = amt,
                                        kmBonusAmount = config.kmBonusBelow7,
                                        nightFareAmount = if (nightFareActive) config.nightFareBonus else 0.0,
                                        upiOrBank = upi
                                    ).onSuccess {
                                        snackbarHostState.showSnackbar("Withdrawal ₹$amt requested!")
                                    }.onFailure {
                                        snackbarHostState.showSnackbar(it.localizedMessage ?: "Withdrawal failed")
                                    }
                                }
                            },
                            modifier = mod
                        )
                        DeliveryTab.SUPPORT -> LazyColumn(
                            modifier = mod,
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            item {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Rider Profile & KYC (${partner.kycStatus})", style = MaterialTheme.typography.titleMedium)
                                        Text("Vehicle: ${partner.vehicleType} (${partner.vehicleNumber})")
                                        Text("Aadhaar: ${partner.kycAadhaar} • DL: ${partner.kycLicense}")
                                        OutlinedButton(onClick = { showKycEditor = true }, modifier = Modifier.fillMaxWidth()) {
                                            Text("Edit Rider KYC & Photo")
                                        }
                                        Button(onClick = { signOut(credentialManager, scope, context = context) }, modifier = Modifier.fillMaxWidth()) {
                                            Text("Sign Out")
                                        }
                                    }
                                }
                            }
                            item {
                                SupportCenterPanel(
                                    appRole = "DELIVERY",
                                    userName = partner.fullName,
                                    userPhone = partner.phone,
                                    tickets = (ticketsState as? UiState.Success)?.data ?: emptyList(),
                                    repository = viewModel.repository
                                )
                            }
                            item { Text("Call Recording & Analytics", style = MaterialTheme.typography.titleLarge) }
                            item { CallAnalyticsSection(analytics = (callAnalyticsState as? UiState.Success)?.data ?: emptyList()) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeliveryKycWizardScreen(
    existing: DeliveryPartner?,
    defaultName: String,
    defaultPhone: String,
    onSubmit: (String, String, String, String, String, String, String, String, String) -> Unit,
    onCancel: (() -> Unit)?,
    onSignOut: () -> Unit
) {
    var step by remember { mutableIntStateOf(1) } // 6-step real Rider KYC!
    var fullName by remember(existing) { mutableStateOf(existing?.fullName ?: defaultName) }
    var phone by remember(existing) { mutableStateOf(existing?.phone ?: defaultPhone) }
    var vehicleType by remember(existing) { mutableStateOf(existing?.vehicleType ?: "BIKE") }
    var vehicleNumber by remember(existing) { mutableStateOf(existing?.vehicleNumber ?: "") }
    var aadhaar by remember(existing) { mutableStateOf(existing?.kycAadhaar ?: "") }
    var dl by remember(existing) { mutableStateOf(existing?.kycLicense ?: "") }
    var rc by remember(existing) { mutableStateOf(existing?.kycRcNumber ?: "") }
    var upi by remember(existing) { mutableStateOf(existing?.kycBankUpi ?: "") }
    var photoUri by remember(existing) { mutableStateOf(existing?.kycPhotoUri ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) photoUri = uri.toString()
    }

    if (step > 1) BackHandler { step-- }

    Box(modifier = Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(16.dp))
            Image(
                painter = painterResource(id = CoreR.drawable.img_delivery_rider),
                contentDescription = "Delivery rider onboarding",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(155.dp).clip(RoundedCornerShape(20.dp))
            )
            Text("Rider Safety KYC • Step $step of 6", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            LinearProgressIndicator(progress = { step / 6f }, modifier = Modifier.fillMaxWidth())

            when (step) {
                1 -> {
                    Text("1. Rider Personal Details", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = fullName, onValueChange = { fullName = it }, label = { Text("Full Legal Name*") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Mobile Number (+91...)*") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                }
                2 -> {
                    Text("2. Aadhaar / Government ID", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = aadhaar, onValueChange = { aadhaar = it }, label = { Text("12-Digit Aadhaar Number*") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                }
                3 -> {
                    Text("3. Driving License Verification", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = dl, onValueChange = { dl = it.uppercase() }, label = { Text("Driving License Number*") }, modifier = Modifier.fillMaxWidth())
                }
                4 -> {
                    Text("4. Vehicle & RC Details", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("BIKE", "SCOOTER", "EV").forEach { vt ->
                            FilterChip(selected = vehicleType == vt, onClick = { vehicleType = vt }, label = { Text(vt) })
                        }
                    }
                    OutlinedTextField(value = vehicleNumber, onValueChange = { vehicleNumber = it.uppercase() }, label = { Text("Vehicle Registration Plate (e.g. PB01AB1234)*") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = rc, onValueChange = { rc = it.uppercase() }, label = { Text("RC Number") }, modifier = Modifier.fillMaxWidth())
                }
                5 -> {
                    Text("5. Payout Bank / UPI", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = upi, onValueChange = { upi = it }, label = { Text("UPI ID or Bank Account for Withdrawals*") }, modifier = Modifier.fillMaxWidth())
                }
                6 -> {
                    Text("6. Rider Selfie / Vehicle Photo", style = MaterialTheme.typography.titleMedium)
                    Button(
                        onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.PhotoCamera, contentDescription = "Pick rider photo")
                        Spacer(Modifier.width(8.dp))
                        Text(if (photoUri.isBlank()) "Select Rider Photo (Photo Picker)" else "Change Rider Photo")
                    }
                    if (photoUri.isNotBlank()) {
                        AsyncImage(
                            model = photoUri,
                            contentDescription = "Rider photo",
                            modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.Crop
                        )
                    }
                }
            }

            error?.let {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(10.dp)) {
                    Text(it, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(10.dp))
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                if (step > 1) {
                    OutlinedButton(onClick = { step--; error = null }, modifier = Modifier.weight(1f)) { Text("Back") }
                } else if (onCancel != null) {
                    OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Cancel") }
                }
                Button(
                    onClick = {
                        error = null
                        when (step) {
                            1 -> if (fullName.trim().length < 2 || phone.trim().length < 8) error = "Enter valid name & phone" else step = 2
                            2 -> if (aadhaar.trim().length < 6) error = "Enter valid Aadhaar" else step = 3
                            3 -> if (dl.trim().length < 5) error = "Enter valid Driving License" else step = 4
                            4 -> if (vehicleNumber.trim().length < 4) error = "Enter vehicle number" else step = 5
                            5 -> if (upi.trim().length < 3) error = "Enter payout UPI/Bank" else step = 6
                            6 -> onSubmit(fullName, phone, vehicleType, vehicleNumber, aadhaar, dl, rc, upi, photoUri)
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("delivery_kyc_next")
                ) {
                    Text(if (step < 6) "Next" else "Submit Rider KYC")
                }
            }
            TextButton(onClick = onSignOut, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Switch Account") }
        }
    }
}

@Composable
private fun DeliveryRadarAndActiveScreen(
    partner: DeliveryPartner,
    availOrdersState: UiState<List<Order>>,
    myOrdersState: UiState<List<Order>>,
    nightFareActive: Boolean,
    config: PlatformConfig,
    gpsLat: Double,
    gpsLng: Double,
    gpsBearing: Double,
    hasGpsFix: Boolean,
    onRequestGps: () -> Unit,
    repository: com.ansheats.core.data.AnshEatsRepository,
    onCallParty: (Order, String, String) -> Unit,
    onSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val myActiveOrder = (myOrdersState as? UiState.Success)?.data
        ?.firstOrNull { it.status !in listOf("DELIVERED", "CANCELLED") }

    var drivingMode by remember { mutableStateOf("GPS") } // GPS or MANUAL_BIKE
    var manualLat by remember(myActiveOrder?.id) { mutableDoubleStateOf(myActiveOrder?.riderLat ?: gpsLat) }
    var manualLng by remember(myActiveOrder?.id) { mutableDoubleStateOf(myActiveOrder?.riderLng ?: gpsLng) }
    var manualHeading by remember(myActiveOrder?.id) { mutableDoubleStateOf(myActiveOrder?.riderHeading ?: 0.0) }
    var otpInput by remember { mutableStateOf("") }

    // Push Live GPS automatically when GPS mode is active
    LaunchedEffect(drivingMode, gpsLat, gpsLng, hasGpsFix, myActiveOrder?.id) {
        if (drivingMode == "GPS" && hasGpsFix && myActiveOrder != null) {
            repository.updateOrderLiveCoordinates(myActiveOrder.id, gpsLat, gpsLng, gpsBearing, "GPS")
            repository.updateDriverTelemetry(gpsLat, gpsLng, gpsBearing)
        }
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (nightFareActive) {
            item {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.NightlightRound, contentDescription = "Night fare")
                        Spacer(Modifier.width(8.dp))
                        Text("Night Fare Surge Active (10 PM+ IST): +₹${config.nightFareBonus.toInt()}/order", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (myActiveOrder != null) {
            val activeLat = if (drivingMode == "GPS" && hasGpsFix) gpsLat else manualLat
            val activeLng = if (drivingMode == "GPS" && hasGpsFix) gpsLng else manualLng
            val activeHeading = if (drivingMode == "GPS" && hasGpsFix) gpsBearing else manualHeading

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Active Delivery #${myActiveOrder.id.takeLast(6)}", style = MaterialTheme.typography.titleLarge)
                        Text("${myActiveOrder.restaurantName} -> ${myActiveOrder.customerName} (${myActiveOrder.distanceKm} km)")
                        Text("KM Bonus: ₹${myActiveOrder.kmBonus.toInt()} • Night Bonus: ₹${myActiveOrder.nightFareBonus.toInt()}", color = AnshEmerald, fontWeight = FontWeight.SemiBold)

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = drivingMode == "GPS",
                                onClick = {
                                    drivingMode = "GPS"
                                    onRequestGps()
                                },
                                label = { Text("Live GPS Mode") },
                                leadingIcon = { Icon(Icons.Filled.GpsFixed, contentDescription = "Live GPS") }
                            )
                            FilterChip(
                                selected = drivingMode == "MANUAL_BIKE",
                                onClick = { drivingMode = "MANUAL_BIKE" },
                                label = { Text("Manual Bike Steering") },
                                leadingIcon = { Icon(Icons.Filled.DirectionsBike, contentDescription = "Manual Bike") }
                            )
                        }

                        LeafletLiveRouteMap(
                            restaurantLat = myActiveOrder.restaurantLat,
                            restaurantLng = myActiveOrder.restaurantLng,
                            restaurantName = myActiveOrder.restaurantName,
                            customerLat = myActiveOrder.customerLat,
                            customerLng = myActiveOrder.customerLng,
                            customerName = myActiveOrder.customerName,
                            riderLat = activeLat,
                            riderLng = activeLng,
                            riderHeading = activeHeading,
                            modifier = Modifier.height(230.dp)
                        )

                        if (drivingMode == "MANUAL_BIKE") {
                            ManualBikeSteeringControl(
                                headingDegrees = manualHeading,
                                onHeadingChanged = { newAngle ->
                                    manualHeading = newAngle
                                    scope.launch {
                                        repository.updateOrderLiveCoordinates(myActiveOrder.id, manualLat, manualLng, newAngle, "MANUAL_BIKE")
                                    }
                                },
                                onAdvanceBikeStep = { angle ->
                                    val rad = Math.toRadians(angle)
                                    val stepDeg = 0.0012 // steady forward speed; wheel affects angle only
                                    manualLat += stepDeg * cos(rad)
                                    manualLng += stepDeg * sin(rad)
                                    scope.launch {
                                        repository.updateOrderLiveCoordinates(myActiveOrder.id, manualLat, manualLng, angle, "MANUAL_BIKE")
                                        repository.updateDriverTelemetry(manualLat, manualLng, angle)
                                    }
                                }
                            )
                        }

                        DeepOrderTimelineCard(order = myActiveOrder, showOtpToRiderOrPartner = false)

                        when (myActiveOrder.status) {
                            "DRIVER_ASSIGNED" -> Button(
                                onClick = {
                                    scope.launch {
                                        repository.updateOrderStatus(myActiveOrder, "REACHED_RESTAURANT", "Rider Reached Restaurant")
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("reached_restaurant_button")
                            ) { Text("Reached Restaurant") }

                            "REACHED_RESTAURANT" -> Button(
                                onClick = {
                                    scope.launch {
                                        repository.updateOrderStatus(myActiveOrder, "PICKING_ORDER", "Picking Order • Enter Pickup OTP")
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("picking_order_button")
                            ) { Text("Picking Order") }

                            "PICKING_ORDER" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = otpInput,
                                    onValueChange = { otpInput = it },
                                    label = { Text("Enter 4-Digit Pickup OTP from Kitchen") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("pickup_otp_input")
                                )
                                Button(
                                    onClick = {
                                        scope.launch {
                                            repository.verifyPickupOtpAndPickOrder(myActiveOrder, otpInput)
                                                .onSuccess {
                                                    otpInput = ""
                                                    onSnackbar("Pickup OTP verified! Order picked up.")
                                                }
                                                .onFailure { onSnackbar(it.localizedMessage ?: "Invalid OTP") }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().testTag("verify_otp_button")
                                ) { Text("Verify Pickup OTP & Pick Order") }
                            }

                            "PICKED_UP" -> Button(
                                onClick = {
                                    scope.launch {
                                        repository.updateOrderStatus(myActiveOrder, "ON_THE_WAY", "Rider On The Way with Live GPS")
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("on_the_way_button")
                            ) { Text("Start Ride (On The Way)") }

                            "ON_THE_WAY" -> Button(
                                onClick = {
                                    scope.launch {
                                        repository.completeOrderDelivery(myActiveOrder)
                                            .onSuccess { onSnackbar("Order delivered & earnings credited!") }
                                            .onFailure { onSnackbar(it.localizedMessage ?: "Error completing delivery") }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("complete_delivery_button")
                            ) { Text("Mark Delivered & Credit Payout") }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { onCallParty(myActiveOrder, myActiveOrder.customerUid, "CUSTOMER") },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Call, contentDescription = "Call customer")
                                Spacer(Modifier.width(4.dp))
                                Text("Call Customer")
                            }
                            OutlinedButton(
                                onClick = { onCallParty(myActiveOrder, myActiveOrder.restaurantOwnerUid, "PARTNER") },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Call, contentDescription = "Call kitchen")
                                Spacer(Modifier.width(4.dp))
                                Text("Call Kitchen")
                            }
                        }
                    }
                }
            }
        } else {
            item { Text("Available Delivery Radar", style = MaterialTheme.typography.titleLarge) }
            when (availOrdersState) {
                is UiState.Loading -> item { Text("Scanning nearby orders...") }
                is UiState.Error -> item { Text(availOrdersState.message, color = MaterialTheme.colorScheme.error) }
                is UiState.Success -> {
                    if (availOrdersState.data.isEmpty()) {
                        item {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(20.dp)) {
                                    Text("No unassigned orders right now", style = MaterialTheme.typography.titleMedium)
                                    Text("Book an active gig and stay Online to claim orders immediately as kitchens accept them.")
                                }
                            }
                        }
                    } else {
                        items(availOrdersState.data, key = { it.id }) { ord ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("${ord.restaurantName} -> ${ord.customerAddress}", fontWeight = FontWeight.Bold)
                                    Text("${ord.distanceKm} km • Payout: ₹${(30 + ord.deliveryFee + ord.kmBonus + ord.nightFareBonus).toInt()}")
                                    Button(
                                        onClick = {
                                            if (!partner.onlineStatus) {
                                                onSnackbar("Book a gig and go Online before accepting deliveries!")
                                            } else {
                                                scope.launch {
                                                    repository.claimOrderAsDriver(ord, partner)
                                                        .onSuccess { onSnackbar("Order claimed! Head to ${ord.restaurantName}") }
                                                        .onFailure { onSnackbar(it.localizedMessage ?: "Failed to claim") }
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("Accept Delivery") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GigBookingScreen(
    partner: DeliveryPartner,
    gigs: List<GigBooking>,
    nightFareActive: Boolean,
    config: PlatformConfig,
    onBookSlot: (GigSlotTemplate) -> Unit,
    modifier: Modifier = Modifier
) {
    val bookedLabels = gigs.map { it.slotLabel }.toSet()
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Book Delivery Gigs (IST)", style = MaterialTheme.typography.titleLarge)
                    Text("You go Online during your booked gig window and automatically go Offline when the gig ends.")
                    Text(
                        text = if (nightFareActive) "Night Fare ACTIVE now (10 PM+ IST): +₹${config.nightFareBonus.toInt()}/order"
                        else "Night Fare starts at 10:00 PM IST (+₹${config.nightFareBonus.toInt()}/order)",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        items(GIG_SLOTS) { slot ->
            val alreadyBooked = slot.label in bookedLabels || partner.activeGigSlot == slot.label
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(slot.label, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (slot.nightSurge) "Includes Night Fare Surge (+₹${config.nightFareBonus.toInt()})" else "Standard + KM Bonus",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (slot.nightSurge) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = { onBookSlot(slot) },
                        enabled = !alreadyBooked
                    ) {
                        Text(if (alreadyBooked) "Active" else "Book Gig")
                    }
                }
            }
        }
    }
}

@Composable
private fun DeliveryWalletScreen(
    partner: DeliveryPartner,
    withdrawals: List<com.ansheats.core.model.WithdrawalRequest>,
    config: PlatformConfig,
    onWithdraw: (Double, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var upi by remember(partner.kycBankUpi) { mutableStateOf(partner.kycBankUpi) }
    var amountStr by remember { mutableStateOf("100") }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Card(modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = AnshEmerald.copy(alpha = 0.14f))) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Withdrawable", style = MaterialTheme.typography.labelSmall)
                        Text("₹%.2f".format(partner.withdrawableBalance), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    }
                }
                Card(modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Total Earned", style = MaterialTheme.typography.labelSmall)
                        Text("₹%.2f".format(partner.totalEarnings), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("KM Bonus Structure", fontWeight = FontWeight.Bold)
                    Text("Below 7 km fast delivery bonus: +₹${config.kmBonusBelow7.toInt()}")
                    Text("7 km or above long-distance bonus: +₹${config.kmBonusAbove7.toInt()}")
                    Text("Night Fare bonus (10 PM IST onwards): +₹${config.nightFareBonus.toInt()}")
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Withdraw to UPI / Bank", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = amountStr, onValueChange = { amountStr = it }, label = { Text("Amount (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = upi, onValueChange = { upi = it }, label = { Text("UPI ID / Bank") }, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            val amt = amountStr.toDoubleOrNull() ?: 0.0
                            if (amt > 0 && upi.isNotBlank()) onWithdraw(amt, upi)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Withdraw Earnings") }
                }
            }
        }
        items(withdrawals, key = { it.id }) { w ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("₹%.2f -> ${w.upiOrBank}".format(w.amount))
                    Text(w.status, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
