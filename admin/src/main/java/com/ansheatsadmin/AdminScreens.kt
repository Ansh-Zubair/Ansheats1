package com.ansheatsadmin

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.ansheats.core.auth.PhonePasswordSecurityScreen
import com.ansheats.core.auth.signOut
import com.ansheats.core.data.AnshEatsRepository
import com.ansheats.core.i18n.AppLanguage
import com.ansheats.core.i18n.LanguageManager
import com.ansheats.core.model.CallAnalytics
import com.ansheats.core.model.DeliveryPartner
import com.ansheats.core.model.Order
import com.ansheats.core.model.PlatformConfig
import com.ansheats.core.model.Restaurant
import com.ansheats.core.model.SupportTicket
import com.ansheats.core.model.UiState
import com.ansheats.core.model.UserProfile
import com.ansheats.core.model.WithdrawalRequest
import com.ansheats.core.theme.AnshCrimson
import com.ansheats.core.theme.AnshEmerald
import com.ansheats.core.theme.AnshSaffron
import com.ansheats.core.theme.MonoFontFamily
import com.ansheats.core.ui.AnshEatsLoadingScreen
import com.ansheats.core.ui.AnshEatsProfileErrorScreen
import com.ansheats.core.ui.DeepOrderTimelineCard
import com.ansheats.core.ui.LanguageSelectorDialog
import kotlinx.coroutines.launch

private enum class AdminTab { OVERVIEW, KYC, USERS, ORDERS, DESK }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminAppScreen(
    viewModel: AdminViewModel,
    languageManager: LanguageManager
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }

    val profileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val configState by viewModel.platformConfig.collectAsStateWithLifecycle()
    val restaurantsState by viewModel.allRestaurants.collectAsStateWithLifecycle()
    val driversState by viewModel.allDeliveryPartners.collectAsStateWithLifecycle()
    val usersState by viewModel.allUsers.collectAsStateWithLifecycle()
    val ordersState by viewModel.allOrders.collectAsStateWithLifecycle()
    val ticketsState by viewModel.allTickets.collectAsStateWithLifecycle()
    val withdrawalsState by viewModel.allWithdrawals.collectAsStateWithLifecycle()
    val callAnalyticsState by viewModel.allCallAnalytics.collectAsStateWithLifecycle()
    val currentLanguage by languageManager.languageFlow.collectAsStateWithLifecycle(initialValue = AppLanguage.ENGLISH)

    val isEmailOnlySession = remember { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser == null }
    var phoneVerifiedInSession by remember { mutableStateOf(isEmailOnlySession) }
    var activeTab by remember { mutableStateOf(AdminTab.OVERVIEW) }
    var showLangDialog by remember { mutableStateOf(false) }
    var editingUser by remember { mutableStateOf<UserProfile?>(null) }
    var selectedOrderForTimeline by remember { mutableStateOf<Order?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    val profile = (profileState as? UiState.Success)?.data
    if (profileState is UiState.Loading) {
        AnshEatsLoadingScreen(
            title = "AnshEats Admin",
            subtitle = "Loading God-Mode database & controls...",
            onSignOut = { signOut(credentialManager, scope, context = context) }
        )
        return
    }
    if (profileState is UiState.Error) {
        AnshEatsProfileErrorScreen(
            title = "AnshEats Admin",
            errorMessage = (profileState as UiState.Error).message,
            onRetry = {
                scope.launch { viewModel.repository.ensureUserProfile("CUSTOMER") }
                viewModel.retryAdminBootstrap()
            },
            onSignOut = { signOut(credentialManager, scope, context = context) }
        )
        return
    }
    if (profile != null && !isEmailOnlySession && (!phoneVerifiedInSession || profile.phone.isBlank() || profile.passwordHash.isBlank())) {
        PhonePasswordSecurityScreen(
            appTitle = "AnshEats Admin",
            profile = profile,
            repository = viewModel.repository,
            onVerified = { phoneVerifiedInSession = true },
            onSignOut = { signOut(credentialManager, scope, context = context) }
        )
        return
    }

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

    editingUser?.let { target ->
        AdminEditUserDialog(
            user = target,
            onSave = { name, phone, role, wallet, status ->
                scope.launch {
                    viewModel.repository.adminUpdateUser(target.id, name, phone, role, wallet, status)
                        .onSuccess {
                            editingUser = null
                            snackbarHostState.showSnackbar("User updated in Firestore.")
                        }
                        .onFailure {
                            snackbarHostState.showSnackbar(it.localizedMessage ?: "Failed to update user")
                        }
                }
            },
            onDismiss = { editingUser = null }
        )
    }

    selectedOrderForTimeline?.let { ord ->
        AlertDialog(
            onDismissRequest = { selectedOrderForTimeline = null },
            title = { Text("Order #${ord.id.takeLast(6).uppercase()}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    DeepOrderTimelineCard(order = ord, showOtpToRiderOrPartner = true)
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedOrderForTimeline = null }) { Text("Close") }
            }
        )
    }

    val restaurants = (restaurantsState as? UiState.Success)?.data ?: emptyList()
    val drivers = (driversState as? UiState.Success)?.data ?: emptyList()
    val users = (usersState as? UiState.Success)?.data ?: emptyList()
    val orders = (ordersState as? UiState.Success)?.data ?: emptyList()
    val tickets = (ticketsState as? UiState.Success)?.data ?: emptyList()
    val withdrawals = (withdrawalsState as? UiState.Success)?.data ?: emptyList()
    val calls = (callAnalyticsState as? UiState.Success)?.data ?: emptyList()
    val config = (configState as? UiState.Success)?.data ?: PlatformConfig()

    val adminError = listOfNotNull(
        (usersState as? UiState.Error)?.message,
        (ordersState as? UiState.Error)?.message,
        (ticketsState as? UiState.Error)?.message
    ).firstOrNull()

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("AnshEats Admin", fontWeight = FontWeight.Bold)
                        Text(
                            profile?.email ?: "God-Mode Control",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showLangDialog = true }, modifier = Modifier.testTag("admin_language_btn")) {
                        Icon(Icons.Filled.Language, contentDescription = "Language")
                    }
                    IconButton(onClick = { signOut(credentialManager, scope, context = context) }, modifier = Modifier.testTag("admin_signout_btn")) {
                        Icon(Icons.Filled.Logout, contentDescription = "Sign out")
                    }
                }
            )
        },
        bottomBar = {
            BoxWithConstraints {
                if (maxWidth < 640.dp) {
                    AdminBottomNav(activeTab) { activeTab = it }
                }
            }
        }
    ) { padding ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(padding)) {
            val wide = maxWidth >= 640.dp
            Row(modifier = Modifier.fillMaxSize()) {
                if (wide) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        AdminTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                icon = { Icon(tab.icon(), contentDescription = tab.label()) },
                                label = { Text(tab.label()) }
                            )
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    Column(modifier = Modifier.fillMaxSize().widthIn(max = 920.dp)) {
                        if (adminError != null) {
                            Card(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Filled.AdminPanelSettings, contentDescription = "Admin status")
                                        Text("Admin Authorization Required", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    }
                                    Text(
                                        "God-Mode reads require an authorized admin account (ajexo471@gmail.com or an approved entry in /admins). Error: $adminError",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { viewModel.retryAdminBootstrap() }) { Text("Retry Admin Access") }
                                        OutlinedButton(onClick = { signOut(credentialManager, scope, context = context) }) { Text("Switch Account") }
                                    }
                                }
                            }
                        }

                        when (activeTab) {
                            AdminTab.OVERVIEW -> AdminOverviewAndConfigTab(
                                restaurants = restaurants,
                                drivers = drivers,
                                users = users,
                                orders = orders,
                                tickets = tickets,
                                withdrawals = withdrawals,
                                calls = calls,
                                config = config,
                                repository = viewModel.repository,
                                onMessage = { scope.launch { snackbarHostState.showSnackbar(it) } }
                            )
                            AdminTab.KYC -> AdminKycTab(
                                restaurants = restaurants,
                                drivers = drivers,
                                repository = viewModel.repository,
                                onMessage = { scope.launch { snackbarHostState.showSnackbar(it) } }
                            )
                            AdminTab.USERS -> AdminUsersTab(
                                users = users,
                                onEditUser = { editingUser = it }
                            )
                            AdminTab.ORDERS -> AdminOrdersTab(
                                orders = orders,
                                repository = viewModel.repository,
                                onViewTimeline = { selectedOrderForTimeline = it },
                                onMessage = { scope.launch { snackbarHostState.showSnackbar(it) } }
                            )
                            AdminTab.DESK -> AdminSupportPayoutsCallsTab(
                                tickets = tickets,
                                withdrawals = withdrawals,
                                calls = calls,
                                repository = viewModel.repository,
                                onMessage = { scope.launch { snackbarHostState.showSnackbar(it) } }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun AdminTab.label(): String = when (this) {
    AdminTab.OVERVIEW -> "Overview"
    AdminTab.KYC -> "KYC"
    AdminTab.USERS -> "Users"
    AdminTab.ORDERS -> "Orders"
    AdminTab.DESK -> "Support"
}

private fun AdminTab.icon() = when (this) {
    AdminTab.OVERVIEW -> Icons.Filled.Dashboard
    AdminTab.KYC -> Icons.Filled.VerifiedUser
    AdminTab.USERS -> Icons.Filled.Group
    AdminTab.ORDERS -> Icons.Filled.ReceiptLong
    AdminTab.DESK -> Icons.Filled.SupportAgent
}

@Composable
private fun AdminBottomNav(active: AdminTab, onSelect: (AdminTab) -> Unit) {
    NavigationBar {
        AdminTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = active == tab,
                onClick = { onSelect(tab) },
                icon = { Icon(tab.icon(), contentDescription = tab.label()) },
                label = { Text(tab.label()) },
                modifier = Modifier.testTag("admin_nav_${tab.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun AdminOverviewAndConfigTab(
    restaurants: List<Restaurant>,
    drivers: List<DeliveryPartner>,
    users: List<UserProfile>,
    orders: List<Order>,
    tickets: List<SupportTicket>,
    withdrawals: List<WithdrawalRequest>,
    calls: List<CallAnalytics>,
    config: PlatformConfig,
    repository: AnshEatsRepository,
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var platformFee by remember(config) { mutableStateOf(config.platformFee.toString()) }
    var supplyFee by remember(config) { mutableStateOf(config.supplyFee.toString()) }
    var donateFee by remember(config) { mutableStateOf(config.donateFeeDefault.toString()) }
    var freeKm by remember(config) { mutableStateOf(config.freeDeliveryMaxKm.toString()) }
    var distBase by remember(config) { mutableStateOf(config.distanceFeeBase.toString()) }
    var distPerKm by remember(config) { mutableStateOf(config.distanceFeePerKm.toString()) }
    var nightHour by remember(config) { mutableStateOf(config.nightFareStartHourIst.toString()) }
    var nightBonus by remember(config) { mutableStateOf(config.nightFareBonus.toString()) }
    var kmBelow by remember(config) { mutableStateOf(config.kmBonusBelow7.toString()) }
    var kmAbove by remember(config) { mutableStateOf(config.kmBonusAbove7.toString()) }
    var custPhone by remember(config) { mutableStateOf(config.customerSupportPhone) }
    var partPhone by remember(config) { mutableStateOf(config.partnerSupportPhone) }

    val pendingKyc = restaurants.count { it.kycStatus == "PENDING" } + drivers.count { it.kycStatus == "PENDING" }
    val pendingOrders = orders.count { it.status !in listOf("DELIVERED", "CANCELLED") }
    val openTickets = tickets.count { it.status != "RESOLVED" }
    val pendingPayouts = withdrawals.count { it.status == "REQUESTED" }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("God-Mode Live Metrics", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricBox("Users", users.size.toString(), Modifier.weight(1f))
                MetricBox("Pending KYC", pendingKyc.toString(), Modifier.weight(1f))
                MetricBox("Active Orders", pendingOrders.toString(), Modifier.weight(1f))
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricBox("Open Tickets", openTickets.toString(), Modifier.weight(1f))
                MetricBox("Payouts Due", pendingPayouts.toString(), Modifier.weight(1f))
                MetricBox("Call Logs", calls.size.toString(), Modifier.weight(1f))
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Platform Fees, 7km Free Rule, Night Fare & Support", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Zero GST enforced platform-wide. Edit live rules below:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumField("Platform Fee (₹)", platformFee, { platformFee = it }, Modifier.weight(1f))
                        NumField("Supply Fee (₹)", supplyFee, { supplyFee = it }, Modifier.weight(1f))
                        NumField("Donate Few (₹)", donateFee, { donateFee = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumField("Free Del < KM", freeKm, { freeKm = it }, Modifier.weight(1f))
                        NumField("Dist Base ≥7km", distBase, { distBase = it }, Modifier.weight(1f))
                        NumField("Per Extra KM", distPerKm, { distPerKm = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumField("Night Hr (IST)", nightHour, { nightHour = it }, Modifier.weight(1f))
                        NumField("Night Bonus (₹)", nightBonus, { nightBonus = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumField("KM Bonus <7km", kmBelow, { kmBelow = it }, Modifier.weight(1f))
                        NumField("KM Bonus ≥7km", kmAbove, { kmAbove = it }, Modifier.weight(1f))
                    }
                    OutlinedTextField(
                        value = custPhone,
                        onValueChange = { custPhone = it },
                        label = { Text("Customer & Delivery Support Number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = partPhone,
                        onValueChange = { partPhone = it },
                        label = { Text("Restaurant Partner WhatsApp/Call Number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val updated = PlatformConfig(
                                platformFee = platformFee.toDoubleOrNull() ?: config.platformFee,
                                supplyFee = supplyFee.toDoubleOrNull() ?: config.supplyFee,
                                donateFeeDefault = donateFee.toDoubleOrNull() ?: config.donateFeeDefault,
                                freeDeliveryMaxKm = freeKm.toDoubleOrNull() ?: config.freeDeliveryMaxKm,
                                distanceFeeBase = distBase.toDoubleOrNull() ?: config.distanceFeeBase,
                                distanceFeePerKm = distPerKm.toDoubleOrNull() ?: config.distanceFeePerKm,
                                nightFareStartHourIst = nightHour.toLongOrNull() ?: config.nightFareStartHourIst,
                                nightFareBonus = nightBonus.toDoubleOrNull() ?: config.nightFareBonus,
                                kmBonusBelow7 = kmBelow.toDoubleOrNull() ?: config.kmBonusBelow7,
                                kmBonusAbove7 = kmAbove.toDoubleOrNull() ?: config.kmBonusAbove7,
                                customerSupportPhone = custPhone.trim(),
                                partnerSupportPhone = partPhone.trim()
                            )
                            scope.launch {
                                repository.savePlatformConfig(updated)
                                    .onSuccess { onMessage("Platform rules saved to Firestore!") }
                                    .onFailure { onMessage(it.localizedMessage ?: "Save failed") }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("admin_save_config_btn")
                    ) {
                        Text("Save Global Rules")
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBox(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NumField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier
    )
}

@Composable
private fun AdminKycTab(
    restaurants: List<Restaurant>,
    drivers: List<DeliveryPartner>,
    repository: AnshEatsRepository,
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var subTab by remember { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            SegmentedButton(
                selected = subTab == 0,
                onClick = { subTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2)
            ) { Text("Restaurants (${restaurants.size})") }
            SegmentedButton(
                selected = subTab == 1,
                onClick = { subTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2)
            ) { Text("Delivery Riders (${drivers.size})") }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (subTab == 0) {
                items(restaurants, key = { it.id }) { rest ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(rest.name.ifBlank { "Unnamed Kitchen" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                KycStatusChip(rest.kycStatus)
                            }
                            Text("${rest.cuisine} • ${rest.address}", style = MaterialTheme.typography.bodySmall)
                            Text("PAN: ${rest.kycPan} • FSSAI: ${rest.kycFssai} • GSTIN: ${rest.kycGstin.ifBlank { "N/A" }}", fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall)
                            Text("Bank: ${rest.kycBankAccount} • IFSC: ${rest.kycIfsc}", fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall)
                            if (rest.kycShopPhotoUri.isNotBlank()) {
                                AsyncImage(
                                    model = rest.kycShopPhotoUri,
                                    contentDescription = "Restaurant shop photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(10.dp))
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            repository.adminUpdateRestaurantKyc(rest.id, "APPROVED")
                                                .onSuccess { onMessage("${rest.name} APPROVED") }
                                                .onFailure { onMessage(it.localizedMessage ?: "Failed") }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AnshEmerald),
                                    modifier = Modifier.weight(1f)
                                ) { Text("Approve") }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            repository.adminUpdateRestaurantKyc(rest.id, "REJECTED")
                                                .onSuccess { onMessage("${rest.name} REJECTED") }
                                                .onFailure { onMessage(it.localizedMessage ?: "Failed") }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Reject") }
                            }
                        }
                    }
                }
            } else {
                items(drivers, key = { it.id }) { drv ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(drv.fullName.ifBlank { "Unnamed Rider" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                KycStatusChip(drv.kycStatus)
                            }
                            Text("${drv.vehicleType} (${drv.vehicleNumber}) • ${if (drv.onlineStatus) "ONLINE" else "OFFLINE"} • Slot: ${drv.activeGigSlot.ifBlank { "None" }}", style = MaterialTheme.typography.bodySmall)
                            Text("Aadhaar: ${drv.kycAadhaar} • DL: ${drv.kycLicense} • RC: ${drv.kycRcNumber}", fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall)
                            Text("UPI/Bank: ${drv.kycBankUpi} • Earnings: ₹${drv.totalEarnings.toInt()} • Bal: ₹${drv.withdrawableBalance.toInt()}", fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall)
                            if (drv.kycPhotoUri.isNotBlank()) {
                                AsyncImage(
                                    model = drv.kycPhotoUri,
                                    contentDescription = "Rider photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(10.dp))
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            repository.adminUpdateDeliveryKyc(drv.id, "APPROVED")
                                                .onSuccess { onMessage("${drv.fullName} APPROVED") }
                                                .onFailure { onMessage(it.localizedMessage ?: "Failed") }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AnshEmerald),
                                    modifier = Modifier.weight(1f)
                                ) { Text("Approve") }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            repository.adminUpdateDeliveryKyc(drv.id, "REJECTED")
                                                .onSuccess { onMessage("${drv.fullName} REJECTED") }
                                                .onFailure { onMessage(it.localizedMessage ?: "Failed") }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Reject") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KycStatusChip(status: String) {
    val color = when (status) {
        "APPROVED" -> AnshEmerald
        "REJECTED" -> AnshCrimson
        else -> AnshSaffron
    }
    Surface(color = color.copy(alpha = 0.16f), shape = RoundedCornerShape(8.dp)) {
        Text(status, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Composable
private fun AdminUsersTab(
    users: List<UserProfile>,
    onEditUser: (UserProfile) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(users, query) {
        if (query.isBlank()) users
        else users.filter {
            it.displayName.contains(query, ignoreCase = true) ||
                it.email.contains(query, ignoreCase = true) ||
                it.phone.contains(query, ignoreCase = true) ||
                it.role.contains(query, ignoreCase = true)
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search users by name, email, phone or role") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("admin_user_search")
            )
        }
        items(filtered, key = { it.id }) { u ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(u.displayName.ifBlank { "Unnamed User" }, fontWeight = FontWeight.Bold)
                        Text(u.email, style = MaterialTheme.typography.bodySmall)
                        Text("Phone: ${u.phone.ifBlank { "Not set" }} • Role: ${u.role} • Status: ${u.accountStatus}", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily)
                        Text("AnshEats Money: ₹%.2f".format(u.walletBalance), color = AnshEmerald, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                    IconButton(onClick = { onEditUser(u) }, modifier = Modifier.testTag("admin_edit_user_${u.id}")) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit user")
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminEditUserDialog(
    user: UserProfile,
    onSave: (displayName: String, phone: String, role: String, walletBalance: Double, accountStatus: String) -> Unit,
    onDismiss: () -> Unit
) {
    var displayName by remember { mutableStateOf(user.displayName) }
    var phone by remember { mutableStateOf(user.phone) }
    var role by remember { mutableStateOf(user.role) }
    var wallet by remember { mutableStateOf(user.walletBalance.toString()) }
    var status by remember { mutableStateOf(user.accountStatus) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit User Account") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(user.email, style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily)
                OutlinedTextField(value = displayName, onValueChange = { displayName = it }, label = { Text("Display Name") }, singleLine = true)
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number") }, singleLine = true)
                OutlinedTextField(
                    value = wallet,
                    onValueChange = { wallet = it },
                    label = { Text("AnshEats Money Wallet (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                Text("Role", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("CUSTOMER", "PARTNER", "DELIVERY", "ADMIN")) { r ->
                        FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r) })
                    }
                }
                Text("Account Status", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = status == "ACTIVE", onClick = { status = "ACTIVE" }, label = { Text("ACTIVE") })
                    FilterChip(selected = status == "SUSPENDED", onClick = { status = "SUSPENDED" }, label = { Text("SUSPENDED") })
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(displayName, phone, role, wallet.toDoubleOrNull() ?: user.walletBalance, status)
            }) { Text("Save Changes") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AdminOrdersTab(
    orders: List<Order>,
    repository: AnshEatsRepository,
    onViewTimeline: (Order) -> Unit,
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var filterStatus by remember { mutableStateOf("ALL") }
    val filtered = remember(orders, filterStatus) {
        when (filterStatus) {
            "ACTIVE" -> orders.filter { it.status !in listOf("DELIVERED", "CANCELLED") }
            "UTR_PENDING" -> orders.filter { it.paymentStatus == "PENDING_VERIFICATION" }
            else -> orders
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = filterStatus == "ALL", onClick = { filterStatus = "ALL" }, label = { Text("All (${orders.size})") })
                FilterChip(selected = filterStatus == "ACTIVE", onClick = { filterStatus = "ACTIVE" }, label = { Text("Live") })
                FilterChip(selected = filterStatus == "UTR_PENDING", onClick = { filterStatus = "UTR_PENDING" }, label = { Text("UTR Check") })
            }
        }
        items(filtered, key = { it.id }) { order ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${order.restaurantName} -> ${order.customerName}", fontWeight = FontWeight.Bold)
                        Text("₹%.2f".format(order.grandTotal), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                    Text("Order #${order.id.takeLast(6).uppercase()} • ${order.status} • OTP ${order.pickupOtp}", fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall)
                    Text("Items: ${order.itemsSummary}", style = MaterialTheme.typography.bodySmall)
                    Text("Dist: ${order.distanceKm}km • Pay: ${order.paymentMethod} (${order.paymentStatus}) • UTR: ${order.utrReference.ifBlank { "N/A" }}", style = MaterialTheme.typography.labelSmall)
                    if (order.paymentStatus == "PENDING_VERIFICATION") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        repository.verifyManualPayment(order.id, "VERIFIED")
                                            .onSuccess { onMessage("UTR verified for #${order.id.takeLast(6)}") }
                                            .onFailure { onMessage(it.localizedMessage ?: "Failed") }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AnshEmerald),
                                modifier = Modifier.weight(1f)
                            ) { Text("Verify UTR") }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        repository.verifyManualPayment(order.id, "REJECTED")
                                            .onSuccess { onMessage("UTR rejected") }
                                            .onFailure { onMessage(it.localizedMessage ?: "Failed") }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Reject UTR") }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onViewTimeline(order) }, modifier = Modifier.weight(1f)) {
                            Text("Deep Timeline")
                        }
                        if (order.status != "DELIVERED" && order.status != "CANCELLED") {
                            Button(
                                onClick = {
                                    scope.launch {
                                        val next = when (order.status) {
                                            "PLACED" -> "ACCEPTED"
                                            "ACCEPTED" -> "PREPARING"
                                            "PREPARING" -> "READY_FOR_PICKUP"
                                            "READY_FOR_PICKUP" -> "PICKED_UP"
                                            "DRIVER_ASSIGNED", "REACHED_RESTAURANT", "PICKING_ORDER" -> "PICKED_UP"
                                            "PICKED_UP" -> "ON_THE_WAY"
                                            else -> "DELIVERED"
                                        }
                                        repository.updateOrderStatus(order, next, "Admin override -> $next")
                                            .onSuccess { onMessage("Order updated to $next") }
                                            .onFailure { onMessage(it.localizedMessage ?: "Failed") }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Advance Status") }
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        repository.updateOrderStatus(order, "CANCELLED", "Cancelled by Admin")
                                            .onSuccess { onMessage("Order cancelled") }
                                            .onFailure { onMessage(it.localizedMessage ?: "Failed") }
                                    }
                                }
                            ) { Text("Cancel") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminSupportPayoutsCallsTab(
    tickets: List<SupportTicket>,
    withdrawals: List<WithdrawalRequest>,
    calls: List<CallAnalytics>,
    repository: AnshEatsRepository,
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var subTab by remember { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            SegmentedButton(selected = subTab == 0, onClick = { subTab = 0 }, shape = SegmentedButtonDefaults.itemShape(0, 3)) {
                Text("Tickets (${tickets.size})")
            }
            SegmentedButton(selected = subTab == 1, onClick = { subTab = 1 }, shape = SegmentedButtonDefaults.itemShape(1, 3)) {
                Text("Payouts (${withdrawals.size})")
            }
            SegmentedButton(selected = subTab == 2, onClick = { subTab = 2 }, shape = SegmentedButtonDefaults.itemShape(2, 3)) {
                Text("Calls (${calls.size})")
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (subTab) {
                0 -> items(tickets, key = { it.id }) { t ->
                    var replyText by remember(t.id, t.adminReply) { mutableStateOf(t.adminReply) }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(t.subject, fontWeight = FontWeight.Bold)
                                KycStatusChip(t.status)
                            }
                            Text("${t.appRole} • ${t.userName} (${t.userPhone}) • Helpline: ${t.supportChannel}", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily)
                            Text(t.message, style = MaterialTheme.typography.bodyMedium)
                            OutlinedTextField(
                                value = replyText,
                                onValueChange = { replyText = it },
                                label = { Text("Admin Resolution Reply") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            repository.adminReplyTicket(t.id, "IN_PROGRESS", replyText)
                                                .onSuccess { onMessage("Ticket marked In Progress") }
                                                .onFailure { onMessage(it.localizedMessage ?: "Failed") }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("In Progress") }
                                Button(
                                    onClick = {
                                        scope.launch {
                                            repository.adminReplyTicket(t.id, "RESOLVED", replyText)
                                                .onSuccess { onMessage("Ticket resolved!") }
                                                .onFailure { onMessage(it.localizedMessage ?: "Failed") }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AnshEmerald),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.CheckCircle, contentDescription = "Resolve")
                                    Spacer(Modifier.width(4.dp))
                                    Text("Resolve")
                                }
                            }
                        }
                    }
                }
                1 -> items(withdrawals, key = { it.id }) { w ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("₹%.2f • ${w.role}".format(w.amount), fontWeight = FontWeight.Bold)
                                KycStatusChip(w.status)
                            }
                            Text("User: ${w.userUid.take(10)}... • Dest: ${w.upiOrBank}", fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall)
                            Text("Includes KM Bonus ₹${w.kmBonusAmount.toInt()} • Night Bonus ₹${w.nightFareAmount.toInt()}", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            repository.adminUpdateWithdrawal(w.id, "PROCESSING")
                                                .onSuccess { onMessage("Marked Processing") }
                                                .onFailure { onMessage(it.localizedMessage ?: "Failed") }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Processing") }
                                Button(
                                    onClick = {
                                        scope.launch {
                                            repository.adminUpdateWithdrawal(w.id, "PAID")
                                                .onSuccess { onMessage("Withdrawal marked PAID") }
                                                .onFailure { onMessage(it.localizedMessage ?: "Failed") }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AnshEmerald),
                                    modifier = Modifier.weight(1f)
                                ) { Text("Mark Paid") }
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            repository.adminUpdateWithdrawal(w.id, "REJECTED")
                                                .onSuccess { onMessage("Withdrawal Rejected") }
                                                .onFailure { onMessage(it.localizedMessage ?: "Failed") }
                                        }
                                    }
                                ) { Text("Reject") }
                            }
                        }
                    }
                }
                else -> items(calls, key = { it.id }) { c ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Filled.Call, contentDescription = "Call log", tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("${c.callerRole} -> ${c.calleeRole} (${c.callMode})", fontWeight = FontWeight.Bold)
                                Text("Virtual: ${c.virtualNumber} • Outcome: ${c.outcome} • ${c.durationSec}s", fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall)
                                if (c.recordedFileName.isNotBlank()) {
                                    Text("Recording: ${c.recordedFileName}", color = AnshEmerald, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
