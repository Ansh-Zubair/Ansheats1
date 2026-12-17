package com.ansheats.partner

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.getValue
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
import com.ansheats.core.location.rememberDeviceGpsState
import com.ansheats.core.model.MenuItem
import com.ansheats.core.model.Order
import com.ansheats.core.model.Restaurant
import com.ansheats.core.model.UiState
import com.ansheats.core.theme.AnshEmerald
import com.ansheats.core.theme.MonoFontFamily
import com.ansheats.core.ui.AnshEatsLoadingScreen
import com.ansheats.core.ui.AnshEatsProfileErrorScreen
import com.ansheats.core.ui.DeepOrderTimelineCard
import com.ansheats.core.ui.LanguageSelectorDialog
import com.ansheats.core.ui.SupportCenterPanel
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private enum class PartnerTab { ORDERS, MENU, PAYOUTS, SUPPORT_KYC }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PartnerAppScreen(
    viewModel: PartnerViewModel,
    db: FirebaseFirestore,
    languageManager: LanguageManager
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }

    val profileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val restState by viewModel.partnerRestaurants.collectAsStateWithLifecycle()
    val menuState by viewModel.menuItems.collectAsStateWithLifecycle()
    val ordersState by viewModel.orders.collectAsStateWithLifecycle()
    val ticketsState by viewModel.tickets.collectAsStateWithLifecycle()
    val callAnalyticsState by viewModel.callAnalytics.collectAsStateWithLifecycle()
    val withdrawalsState by viewModel.withdrawals.collectAsStateWithLifecycle()
    val currentLanguage by languageManager.languageFlow.collectAsStateWithLifecycle(initialValue = AppLanguage.ENGLISH)

    val isEmailOnlySession = remember { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser == null }
    var phoneVerifiedInSession by remember { mutableStateOf(isEmailOnlySession) }
    var activeTab by remember { mutableStateOf(PartnerTab.ORDERS) }
    var showKycEditor by remember { mutableStateOf(false) }
    var showLangDialog by remember { mutableStateOf(false) }
    var callTarget by remember { mutableStateOf<Pair<Order, Pair<String, String>>?>(null) } // Order to (uid, role)
    val snackbarHostState = remember { SnackbarHostState() }

    val profile = (profileState as? UiState.Success)?.data
    if (profileState is UiState.Loading || restState is UiState.Loading) {
        AnshEatsLoadingScreen(
            title = "AnshEats Partner",
            subtitle = "Loading your kitchen dashboard & KYC...",
            onSignOut = { signOut(credentialManager, scope, context = context) }
        )
        return
    }
    val partnerInitError = (profileState as? UiState.Error)?.message ?: (restState as? UiState.Error)?.message
    if (partnerInitError != null) {
        AnshEatsProfileErrorScreen(
            title = "AnshEats Partner",
            errorMessage = partnerInitError,
            onRetry = { scope.launch { viewModel.repository.ensureUserProfile("PARTNER") } },
            onSignOut = { signOut(credentialManager, scope, context = context) }
        )
        return
    }
    if (profile != null && !isEmailOnlySession && (!phoneVerifiedInSession || profile.phone.isBlank() || profile.passwordHash.isBlank())) {
        PhonePasswordSecurityScreen(
            appTitle = "AnshEats Partner",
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
            callerRole = "PARTNER",
            calleeUid = uid,
            calleeRole = role,
            calleeLabel = if (role == "DELIVERY") ord.driverName.ifBlank { "Delivery Rider" } else ord.customerName,
            existingVirtualNumber = if (role == "DELIVERY") ord.driverVirtualPhone else ord.customerVirtualPhone,
            db = db,
            onDismiss = { callTarget = null }
        )
    }

    val restaurant = (restState as? UiState.Success)?.data?.firstOrNull()
    if (restaurant == null || showKycEditor) {
        if (restaurant != null) BackHandler { showKycEditor = false }
        PartnerKycWizardScreen(
            existing = restaurant,
            defaultPhone = profile?.phone ?: "",
            onSubmit = { name, cuisine, desc, addr, lat, lng, phone, pan, fssai, gstin, bank, ifsc, photoUri ->
                scope.launch {
                    viewModel.repository.submitRestaurantKyc(
                        name, cuisine, desc, addr, lat, lng, phone, pan, fssai, gstin, bank, ifsc, photoUri
                    ).onSuccess {
                        showKycEditor = false
                        snackbarHostState.showSnackbar("Restaurant KYC submitted for Admin verification!")
                    }.onFailure {
                        snackbarHostState.showSnackbar(it.localizedMessage ?: "KYC submission failed")
                    }
                }
            },
            onCancel = if (restaurant != null) ({ showKycEditor = false }) else null,
            onSignOut = { signOut(credentialManager, scope, context = context) }
        )
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 840.dp
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(restaurant.name, fontWeight = FontWeight.Bold)
                            Text(
                                text = "KYC: ${restaurant.kycStatus} • ${restaurant.virtualNumber}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily
                            )
                        }
                    },
                    actions = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (restaurant.openStatus) "OPEN" else "CLOSED", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            Switch(
                                checked = restaurant.openStatus,
                                onCheckedChange = { open ->
                                    scope.launch { viewModel.repository.toggleRestaurantOpen(restaurant.id, open) }
                                }
                            )
                            IconButton(onClick = { showLangDialog = true }) {
                                Icon(Icons.Filled.Language, contentDescription = "Language")
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = activeTab == PartnerTab.ORDERS,
                            onClick = { activeTab = PartnerTab.ORDERS },
                            icon = { Icon(Icons.Filled.ReceiptLong, contentDescription = "Orders") },
                            label = { Text("Orders") }
                        )
                        NavigationBarItem(
                            selected = activeTab == PartnerTab.MENU,
                            onClick = { activeTab = PartnerTab.MENU },
                            icon = { Icon(Icons.Filled.RestaurantMenu, contentDescription = "Menu") },
                            label = { Text("Menu") }
                        )
                        NavigationBarItem(
                            selected = activeTab == PartnerTab.PAYOUTS,
                            onClick = { activeTab = PartnerTab.PAYOUTS },
                            icon = { Icon(Icons.Filled.AccountBalanceWallet, contentDescription = "Payouts") },
                            label = { Text("Payouts") }
                        )
                        NavigationBarItem(
                            selected = activeTab == PartnerTab.SUPPORT_KYC,
                            onClick = { activeTab = PartnerTab.SUPPORT_KYC },
                            icon = { Icon(Icons.Filled.SupportAgent, contentDescription = "KYC & Help") },
                            label = { Text("KYC & Help") }
                        )
                    }
                }
            }
        ) { padding ->
            Row(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (useRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        PartnerTab.entries.forEach { tab ->
                            val (icon, title) = when (tab) {
                                PartnerTab.ORDERS -> Icons.Filled.ReceiptLong to "Orders"
                                PartnerTab.MENU -> Icons.Filled.RestaurantMenu to "Menu"
                                PartnerTab.PAYOUTS -> Icons.Filled.AccountBalanceWallet to "Payouts"
                                PartnerTab.SUPPORT_KYC -> Icons.Filled.SupportAgent to "KYC & Help"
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
                        PartnerTab.ORDERS -> PartnerOrdersDashboard(
                            restaurant = restaurant,
                            ordersState = ordersState,
                            onAdvanceStatus = { ord, status, label ->
                                scope.launch { viewModel.repository.updateOrderStatus(ord, status, label) }
                            },
                            onVerifyPayment = { ordId ->
                                scope.launch { viewModel.repository.verifyManualPayment(ordId, "VERIFIED") }
                            },
                            onCallParty = { ord, uid, role -> callTarget = ord to (uid to role) },
                            modifier = mod
                        )
                        PartnerTab.MENU -> PartnerMenuManager(
                            restaurant = restaurant,
                            menuState = menuState,
                            onAddDish = { name, desc, cat, price, veg, mins ->
                                scope.launch {
                                    viewModel.repository.addMenuItem(restaurant.id, name, desc, cat, price, veg, mins)
                                        .onSuccess { snackbarHostState.showSnackbar("Dish added to live menu") }
                                }
                            },
                            onToggleDish = { item ->
                                scope.launch { viewModel.repository.toggleMenuItemAvailability(restaurant.id, item.id, !item.available) }
                            },
                            modifier = mod
                        )
                        PartnerTab.PAYOUTS -> PartnerPayoutsAndCalls(
                            orders = (ordersState as? UiState.Success)?.data ?: emptyList(),
                            withdrawals = (withdrawalsState as? UiState.Success)?.data ?: emptyList(),
                            callAnalytics = (callAnalyticsState as? UiState.Success)?.data ?: emptyList(),
                            defaultUpi = restaurant.kycBankAccount,
                            onRequestWithdrawal = { amt, upi ->
                                scope.launch {
                                    viewModel.repository.requestWithdrawal("PARTNER", amt, 0.0, 0.0, upi)
                                        .onSuccess { snackbarHostState.showSnackbar("Withdrawal requested!") }
                                }
                            },
                            modifier = mod
                        )
                        PartnerTab.SUPPORT_KYC -> LazyColumn(
                            modifier = mod,
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            item {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.VerifiedUser, contentDescription = "KYC", tint = MaterialTheme.colorScheme.primary)
                                            Spacer(Modifier.width(8.dp))
                                            Text("KYC Status: ${restaurant.kycStatus}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        }
                                        Text("PAN: ${restaurant.kycPan} • FSSAI: ${restaurant.kycFssai}")
                                        if (restaurant.kycGstin.isNotBlank()) Text("GSTIN: ${restaurant.kycGstin}")
                                        OutlinedButton(onClick = { showKycEditor = true }, modifier = Modifier.fillMaxWidth()) {
                                            Text("Update KYC & Shop Photo")
                                        }
                                        Button(onClick = { signOut(credentialManager, scope, context = context) }, modifier = Modifier.fillMaxWidth()) {
                                            Text("Sign Out")
                                        }
                                    }
                                }
                            }
                            item {
                                SupportCenterPanel(
                                    appRole = "PARTNER",
                                    userName = restaurant.name,
                                    userPhone = restaurant.phone,
                                    tickets = (ticketsState as? UiState.Success)?.data ?: emptyList(),
                                    repository = viewModel.repository
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PartnerKycWizardScreen(
    existing: Restaurant?,
    defaultPhone: String,
    onSubmit: (String, String, String, String, Double, Double, String, String, String, String, String, String, String) -> Unit,
    onCancel: (() -> Unit)?,
    onSignOut: () -> Unit
) {
    val (gps, reqGps) = rememberDeviceGpsState(active = true)
    var step by remember { mutableIntStateOf(1) } // 6-step real KYC flow!
    var name by remember(existing) { mutableStateOf(existing?.name ?: "") }
    var cuisine by remember(existing) { mutableStateOf(existing?.cuisine ?: "North Indian, Biryani") }
    var description by remember(existing) { mutableStateOf(existing?.description ?: "") }
    var address by remember(existing) { mutableStateOf(existing?.address ?: "") }
    var phone by remember(existing) { mutableStateOf(existing?.phone ?: defaultPhone) }
    var pan by remember(existing) { mutableStateOf(existing?.kycPan ?: "") }
    var fssai by remember(existing) { mutableStateOf(existing?.kycFssai ?: "") }
    var gstin by remember(existing) { mutableStateOf(existing?.kycGstin ?: "") }
    var bankAccount by remember(existing) { mutableStateOf(existing?.kycBankAccount ?: "") }
    var ifsc by remember(existing) { mutableStateOf(existing?.kycIfsc ?: "") }
    var photoUri by remember(existing) { mutableStateOf(existing?.kycShopPhotoUri ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) photoUri = uri.toString()
    }

    if (step > 1) {
        BackHandler { step-- }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(20.dp))
            Image(
                painter = painterResource(id = CoreR.drawable.img_partner_kitchen),
                contentDescription = "Partner kitchen",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(20.dp))
            )
            Text("Partner KYC Onboarding • Step $step of 6", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            LinearProgressIndicator(progress = { step / 6f }, modifier = Modifier.fillMaxWidth())

            when (step) {
                1 -> {
                    Text("1. Kitchen Identity & Cuisine", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Restaurant / Cloud Kitchen Name*") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = cuisine, onValueChange = { cuisine = it }, label = { Text("Cuisines (e.g. North Indian, Pizza)*") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Short Kitchen Description") }, modifier = Modifier.fillMaxWidth())
                }
                2 -> {
                    Text("2. Location & Contact Verification", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Full Kitchen Address*") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Kitchen Phone (+91...)*") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                    FilledTonalButton(onClick = reqGps, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.GpsFixed, contentDescription = "GPS")
                        Spacer(Modifier.width(6.dp))
                        Text(if (gps.hasFix) "GPS Locked: ${"%.4f".format(gps.lat)}, ${"%.4f".format(gps.lng)}" else "Lock Live Kitchen GPS")
                    }
                }
                3 -> {
                    Text("3. PAN Card Verification", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = pan, onValueChange = { pan = it.uppercase() }, label = { Text("Business / Owner PAN Number (e.g. ABCDE1234F)*") }, modifier = Modifier.fillMaxWidth())
                }
                4 -> {
                    Text("4. FSSAI License & Optional GSTIN", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = fssai, onValueChange = { fssai = it }, label = { Text("14-Digit FSSAI License Number*") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = gstin, onValueChange = { gstin = it.uppercase() }, label = { Text("GSTIN Number (Optional — if you have)") }, modifier = Modifier.fillMaxWidth())
                }
                5 -> {
                    Text("5. Bank / Settlement Account", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = bankAccount, onValueChange = { bankAccount = it }, label = { Text("Bank Account / UPI ID*") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = ifsc, onValueChange = { ifsc = it.uppercase() }, label = { Text("IFSC Code*") }, modifier = Modifier.fillMaxWidth())
                }
                6 -> {
                    Text("6. Shop Photo & Final KYC Submit", style = MaterialTheme.typography.titleMedium)
                    Button(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.PhotoCamera, contentDescription = "Pick shop photo")
                        Spacer(Modifier.width(8.dp))
                        Text(if (photoUri.isBlank()) "Upload Shop Front Photo (Photo Picker)" else "Change Shop Photo")
                    }
                    if (photoUri.isNotBlank()) {
                        AsyncImage(
                            model = photoUri,
                            contentDescription = "Selected shop photo",
                            modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Review Summary", fontWeight = FontWeight.Bold)
                            Text("$name • $cuisine")
                            Text("PAN: $pan • FSSAI: $fssai")
                            if (gstin.isNotBlank()) Text("GSTIN: $gstin")
                        }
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
                            1 -> if (name.trim().length < 2 || cuisine.trim().length < 2) error = "Enter kitchen name & cuisine" else step = 2
                            2 -> if (address.trim().length < 3 || phone.trim().length < 8) error = "Enter address & valid phone" else step = 3
                            3 -> if (pan.trim().length < 5) error = "Enter valid PAN card number" else step = 4
                            4 -> if (fssai.trim().length < 5) error = "Enter valid FSSAI number" else step = 5
                            5 -> if (bankAccount.trim().length < 4 || ifsc.trim().length < 4) error = "Enter bank/UPI & IFSC" else step = 6
                            6 -> onSubmit(name, cuisine, description, address, gps.lat, gps.lng, phone, pan, fssai, gstin, bankAccount, ifsc, photoUri)
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("partner_kyc_next")
                ) {
                    Text(if (step < 6) "Next" else "Submit KYC")
                }
            }
            TextButton(onClick = onSignOut, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Switch Account")
            }
        }
    }
}

@Composable
private fun PartnerOrdersDashboard(
    restaurant: Restaurant,
    ordersState: UiState<List<Order>>,
    onAdvanceStatus: (Order, String, String) -> Unit,
    onVerifyPayment: (String) -> Unit,
    onCallParty: (Order, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Live Kitchen Orders", style = MaterialTheme.typography.titleLarge)
                    Text("Show Pickup OTP to Delivery Rider upon arrival. Support WhatsApp/Call: +91 7657833029")
                }
            }
        }
        when (ordersState) {
            is UiState.Loading -> item { Text("Listening for live orders...") }
            is UiState.Error -> item { Text(ordersState.message, color = MaterialTheme.colorScheme.error) }
            is UiState.Success -> {
                if (ordersState.data.isEmpty()) {
                    item { Text("No orders yet for ${restaurant.name}. Make sure Admin has approved your KYC.") }
                } else {
                    items(ordersState.data, key = { it.id }) { ord ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Order #${ord.id.takeLast(6)} • ${ord.customerName}", fontWeight = FontWeight.Bold)
                                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp)) {
                                        Text(ord.status, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                    }
                                }
                                Text(ord.itemsSummary)
                                Text("Total: ₹%.2f • ${ord.paymentMethod} (${ord.paymentStatus})".format(ord.grandTotal))
                                if (ord.utrReference.isNotBlank()) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                        Text("UTR: ${ord.utrReference}", fontFamily = MonoFontFamily)
                                        if (ord.paymentStatus == "PENDING_VERIFICATION") {
                                            FilledTonalButton(onClick = { onVerifyPayment(ord.id) }) {
                                                Text("Verify UTR")
                                            }
                                        }
                                    }
                                }
                                DeepOrderTimelineCard(order = ord, showOtpToRiderOrPartner = true)

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    when (ord.status) {
                                        "PLACED" -> Button(
                                            onClick = { onAdvanceStatus(ord, "ACCEPTED", "Restaurant Accepted") },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Accept Order") }
                                        "ACCEPTED" -> Button(
                                            onClick = { onAdvanceStatus(ord, "PREPARING", "Kitchen Preparing") },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Start Preparing") }
                                        "PREPARING" -> Button(
                                            onClick = { onAdvanceStatus(ord, "READY_FOR_PICKUP", "Food Ready • Share OTP ${ord.pickupOtp}") },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Mark Ready (OTP ${ord.pickupOtp})") }
                                    }
                                    OutlinedButton(onClick = { onCallParty(ord, ord.customerUid, "CUSTOMER") }) {
                                        Icon(Icons.Filled.Call, contentDescription = "Call customer")
                                        Spacer(Modifier.width(4.dp))
                                        Text("Customer")
                                    }
                                    if (ord.driverUid.isNotBlank()) {
                                        OutlinedButton(onClick = { onCallParty(ord, ord.driverUid, "DELIVERY") }) {
                                            Icon(Icons.Filled.Call, contentDescription = "Call rider")
                                            Spacer(Modifier.width(4.dp))
                                            Text("Rider")
                                        }
                                    }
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
private fun PartnerMenuManager(
    restaurant: Restaurant,
    menuState: UiState<List<MenuItem>>,
    onAddDish: (String, String, String, Double, Boolean, Long) -> Unit,
    onToggleDish: (MenuItem) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddDialog by remember { mutableStateOf(false) }
    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("North Indian") }
        var priceStr by remember { mutableStateOf("220") }
        var veg by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Dish to ${restaurant.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Dish Name*") }, singleLine = true)
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category*") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
                    OutlinedTextField(value = priceStr, onValueChange = { priceStr = it }, label = { Text("Price (₹)*") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = veg, onCheckedChange = { veg = it })
                        Spacer(Modifier.width(8.dp))
                        Text(if (veg) "Pure Veg" else "Non-Veg")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val p = priceStr.toDoubleOrNull() ?: 0.0
                    if (name.trim().length >= 2 && p >= 1) {
                        onAddDish(name, desc, category, p, veg, 15L)
                        showAddDialog = false
                    }
                }) { Text("Save Dish") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Kitchen Menu", style = MaterialTheme.typography.titleLarge)
                Button(onClick = { showAddDialog = true }, modifier = Modifier.testTag("add_dish_button")) {
                    Icon(Icons.Filled.Add, contentDescription = "Add dish")
                    Spacer(Modifier.width(4.dp))
                    Text("Add Dish")
                }
            }
        }
        when (menuState) {
            is UiState.Loading -> item { Text("Loading dishes...") }
            is UiState.Error -> item { Text(menuState.message, color = MaterialTheme.colorScheme.error) }
            is UiState.Success -> {
                if (menuState.data.isEmpty()) {
                    item { Text("No dishes added yet. Tap Add Dish to publish items to Customers.") }
                } else {
                    items(menuState.data, key = { it.id }) { item ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, fontWeight = FontWeight.Bold)
                                    Text("${item.category} • ₹%.0f • ${if (item.veg) "VEG" else "NON-VEG"}".format(item.price))
                                }
                                Switch(checked = item.available, onCheckedChange = { onToggleDish(item) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PartnerPayoutsAndCalls(
    orders: List<Order>,
    withdrawals: List<com.ansheats.core.model.WithdrawalRequest>,
    callAnalytics: List<com.ansheats.core.model.CallAnalytics>,
    defaultUpi: String,
    onRequestWithdrawal: (Double, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val totalDeliveredRevenue = orders.filter { it.status == "DELIVERED" }.sumOf { it.itemTotal }
    var upi by remember(defaultUpi) { mutableStateOf(defaultUpi) }
    var amountStr by remember { mutableStateOf("500") }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = AnshEmerald.copy(alpha = 0.14f))) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Delivered Order Sales", style = MaterialTheme.typography.labelLarge)
                    Text("₹%.2f".format(totalDeliveredRevenue), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Request Settlement Withdrawal", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = amountStr, onValueChange = { amountStr = it }, label = { Text("Amount (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = upi, onValueChange = { upi = it }, label = { Text("Bank Account / UPI") }, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            val amt = amountStr.toDoubleOrNull() ?: 0.0
                            if (amt > 0 && upi.isNotBlank()) onRequestWithdrawal(amt, upi)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Withdraw Funds") }
                }
            }
        }
        items(withdrawals, key = { it.id }) { w ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("₹%.2f to ${w.upiOrBank}".format(w.amount))
                    Text(w.status, fontWeight = FontWeight.Bold)
                }
            }
        }
        item { Text("Call Recording & Analytics", style = MaterialTheme.typography.titleLarge) }
        item { CallAnalyticsSection(analytics = callAnalytics) }
    }
}
