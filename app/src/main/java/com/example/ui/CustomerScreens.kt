package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.ansheats.core.R
import com.ansheats.core.auth.PhonePasswordSecurityScreen
import com.ansheats.core.auth.signOut
import com.ansheats.core.calls.AnshEatsCallSheet
import com.ansheats.core.calls.CallAnalyticsSection
import com.ansheats.core.calls.IncomingCallListenerOverlay
import com.ansheats.core.i18n.AppLanguage
import com.ansheats.core.i18n.AppStrings
import com.ansheats.core.i18n.LanguageManager
import com.ansheats.core.location.LeafletLiveRouteMap
import com.ansheats.core.location.rememberDeviceGpsState
import com.ansheats.core.model.CallAnalytics
import com.ansheats.core.model.CartItem
import com.ansheats.core.model.MenuItem
import com.ansheats.core.model.Order
import com.ansheats.core.model.PlatformConfig
import com.ansheats.core.model.PricingAndGeoCalculator
import com.ansheats.core.model.Restaurant
import com.ansheats.core.model.SupportTicket
import com.ansheats.core.model.UiState
import com.ansheats.core.model.UserProfile
import com.ansheats.core.theme.AnshEmerald
import com.ansheats.core.theme.MonoFontFamily
import com.ansheats.core.ui.AnshEatsLoadingScreen
import com.ansheats.core.ui.AnshEatsProfileErrorScreen
import com.ansheats.core.ui.DeepOrderTimelineCard
import com.ansheats.core.ui.FeeBreakdownCard
import com.ansheats.core.ui.LanguageSelectorDialog
import com.ansheats.core.ui.SupportCenterPanel
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private enum class CustomerTab(val index: Int) {
    EXPLORE(0), CART(1), ORDERS(2), SUPPORT(3), PROFILE(4)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerAppScreen(
    viewModel: CustomerViewModel,
    db: FirebaseFirestore,
    languageManager: LanguageManager
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }

    val profileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val restaurantsState by viewModel.restaurants.collectAsStateWithLifecycle()
    val ordersState by viewModel.orders.collectAsStateWithLifecycle()
    val ticketsState by viewModel.tickets.collectAsStateWithLifecycle()
    val callAnalyticsState by viewModel.callAnalytics.collectAsStateWithLifecycle()
    val config by viewModel.platformConfig.collectAsStateWithLifecycle()
    val selectedRestaurant by viewModel.selectedRestaurant.collectAsStateWithLifecycle()
    val menuState by viewModel.selectedMenu.collectAsStateWithLifecycle()
    val cartItems by viewModel.cartItems.collectAsStateWithLifecycle()
    val cartRestaurant by viewModel.cartRestaurant.collectAsStateWithLifecycle()
    val currentLanguage by languageManager.languageFlow.collectAsStateWithLifecycle(initialValue = AppLanguage.ENGLISH)
    val labels = remember(currentLanguage) { AppStrings.forLang(currentLanguage) }

    val (gpsState, requestGpsPermission) = rememberDeviceGpsState(active = true)
    val isEmailOnlySession = remember { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser == null }
    var phoneVerifiedInSession by remember { mutableStateOf(isEmailOnlySession) }
    var activeTab by remember { mutableStateOf(CustomerTab.EXPLORE) }
    var trackedOrderId by remember { mutableStateOf<String?>(null) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val profile = (profileState as? UiState.Success)?.data
    if (profileState is UiState.Loading) {
        AnshEatsLoadingScreen(
            title = "AnshEats",
            subtitle = "Connecting to live partner kitchens...",
            onSignOut = { signOut(credentialManager, scope, context = context) }
        )
        return
    }
    if (profileState is UiState.Error) {
        AnshEatsProfileErrorScreen(
            title = "AnshEats",
            errorMessage = (profileState as UiState.Error).message,
            onRetry = { scope.launch { viewModel.repository.ensureUserProfile("CUSTOMER") } },
            onSignOut = { signOut(credentialManager, scope, context = context) }
        )
        return
    }
    if (profile != null && !isEmailOnlySession && (!phoneVerifiedInSession || profile.phone.isBlank() || profile.passwordHash.isBlank())) {
        PhonePasswordSecurityScreen(
            appTitle = "AnshEats",
            profile = profile,
            repository = viewModel.repository,
            onVerified = { phoneVerifiedInSession = true },
            onSignOut = { signOut(credentialManager, scope, context = context) }
        )
        return
    }

    IncomingCallListenerOverlay(currentUid = viewModel.currentUserId, db = db)

    if (showLanguageDialog) {
        LanguageSelectorDialog(
            current = currentLanguage,
            onSelect = { lang ->
                scope.launch {
                    languageManager.setLanguage(lang)
                    viewModel.repository.updateLanguagePreference(lang.code)
                }
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

    val cartCount = cartItems.sumOf { it.quantity }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 840.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("AnshEats", fontWeight = FontWeight.Bold)
                            Text(
                                text = if (gpsState.hasFix) "Live GPS • ${"%.4f".format(gpsState.lat)}, ${"%.4f".format(gpsState.lng)}" else labels.noGstNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { showLanguageDialog = true }) {
                            Icon(Icons.Filled.Language, contentDescription = labels.languageLabel)
                        }
                        if (!gpsState.permissionGranted) {
                            IconButton(onClick = requestGpsPermission) {
                                Icon(Icons.Filled.GpsFixed, contentDescription = "Enable GPS", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail && selectedRestaurant == null && trackedOrderId == null) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = activeTab == CustomerTab.EXPLORE,
                            onClick = { activeTab = CustomerTab.EXPLORE },
                            icon = { Icon(Icons.Filled.Home, contentDescription = labels.explore) },
                            label = { Text(labels.explore) }
                        )
                        NavigationBarItem(
                            selected = activeTab == CustomerTab.CART,
                            onClick = { activeTab = CustomerTab.CART },
                            icon = {
                                BadgedBox(badge = { if (cartCount > 0) Badge { Text("$cartCount") } }) {
                                    Icon(Icons.Filled.ShoppingCart, contentDescription = labels.cart)
                                }
                            },
                            label = { Text(labels.cart) }
                        )
                        NavigationBarItem(
                            selected = activeTab == CustomerTab.ORDERS,
                            onClick = { activeTab = CustomerTab.ORDERS },
                            icon = { Icon(Icons.Filled.ReceiptLong, contentDescription = labels.orders) },
                            label = { Text(labels.orders) }
                        )
                        NavigationBarItem(
                            selected = activeTab == CustomerTab.SUPPORT,
                            onClick = { activeTab = CustomerTab.SUPPORT },
                            icon = { Icon(Icons.Filled.SupportAgent, contentDescription = labels.support) },
                            label = { Text(labels.support) }
                        )
                        NavigationBarItem(
                            selected = activeTab == CustomerTab.PROFILE,
                            onClick = { activeTab = CustomerTab.PROFILE },
                            icon = { Icon(Icons.Filled.Person, contentDescription = labels.profile) },
                            label = { Text(labels.profile) }
                        )
                    }
                }
            }
        ) { padding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                if (useRail && selectedRestaurant == null && trackedOrderId == null) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        CustomerTab.entries.forEach { tab ->
                            val (icon, title) = when (tab) {
                                CustomerTab.EXPLORE -> Icons.Filled.Home to labels.explore
                                CustomerTab.CART -> Icons.Filled.ShoppingCart to labels.cart
                                CustomerTab.ORDERS -> Icons.Filled.ReceiptLong to labels.orders
                                CustomerTab.SUPPORT -> Icons.Filled.SupportAgent to labels.support
                                CustomerTab.PROFILE -> Icons.Filled.Person to labels.profile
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

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val contentModifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxSize()

                    val activeTrackedOrder = (ordersState as? UiState.Success)?.data?.firstOrNull { it.id == trackedOrderId }

                    when {
                        activeTrackedOrder != null -> {
                            BackHandler { trackedOrderId = null }
                            OrderTrackingDetailScreen(
                                order = activeTrackedOrder,
                                db = db,
                                onBack = { trackedOrderId = null },
                                modifier = contentModifier
                            )
                        }
                        selectedRestaurant != null -> {
                            BackHandler { viewModel.selectRestaurant(null) }
                            RestaurantMenuScreen(
                                restaurant = selectedRestaurant!!,
                                menuState = menuState,
                                cartItems = cartItems,
                                cartRestaurantId = cartRestaurant?.id,
                                userLat = gpsState.lat,
                                userLng = gpsState.lng,
                                onAdd = { viewModel.addToCart(selectedRestaurant!!, it) },
                                onIncDec = { id, d -> viewModel.updateCartQuantity(id, d) },
                                onGoToCart = {
                                    viewModel.selectRestaurant(null)
                                    activeTab = CustomerTab.CART
                                },
                                onBack = { viewModel.selectRestaurant(null) },
                                modifier = contentModifier
                            )
                        }
                        else -> when (activeTab) {
                            CustomerTab.EXPLORE -> ExploreScreen(
                                tagline = labels.welcomeTagline,
                                restaurantsState = restaurantsState,
                                userLat = gpsState.lat,
                                userLng = gpsState.lng,
                                hasGpsFix = gpsState.hasFix,
                                onEnableGps = requestGpsPermission,
                                onSelectRestaurant = { viewModel.selectRestaurant(it) },
                                modifier = contentModifier
                            )
                            CustomerTab.CART -> CartCheckoutScreen(
                                profile = profile,
                                cartRestaurant = cartRestaurant,
                                cartItems = cartItems,
                                userLat = gpsState.lat,
                                userLng = gpsState.lng,
                                config = config,
                                onUpdateQty = { id, d -> viewModel.updateCartQuantity(id, d) },
                                onTopUpWallet = { amt ->
                                    scope.launch {
                                        viewModel.repository.topUpAnshEatsMoney(amt)
                                            .onSuccess { snackbarHostState.showSnackbar("₹${amt.toInt()} added to AnshEats Money") }
                                            .onFailure { snackbarHostState.showSnackbar(it.localizedMessage ?: "Top-up failed") }
                                    }
                                },
                                onPlaceOrder = { address, donate, method, utr ->
                                    val rest = cartRestaurant ?: return@CartCheckoutScreen
                                    val total = cartItems.sumOf { it.menuItem.price * it.quantity }
                                    val summary = cartItems.joinToString(", ") { "${it.quantity}x ${it.menuItem.name}" }
                                    scope.launch {
                                        viewModel.repository.placeOrder(
                                            restaurant = rest,
                                            customerName = profile?.displayName ?: "Customer",
                                            customerAddress = address,
                                            customerLat = gpsState.lat,
                                            customerLng = gpsState.lng,
                                            itemsSummary = summary,
                                            itemTotal = total,
                                            donateFee = if (donate) config.donateFeeDefault else 0.0,
                                            paymentMethod = method,
                                            utrReference = utr,
                                            config = config
                                        ).onSuccess { orderId ->
                                            viewModel.clearCart()
                                            activeTab = CustomerTab.ORDERS
                                            trackedOrderId = orderId
                                            snackbarHostState.showSnackbar("Order placed successfully!")
                                        }.onFailure {
                                            snackbarHostState.showSnackbar(it.localizedMessage ?: "Order failed")
                                        }
                                    }
                                },
                                modifier = contentModifier
                            )
                            CustomerTab.ORDERS -> CustomerOrdersListScreen(
                                ordersState = ordersState,
                                onTrackOrder = { trackedOrderId = it.id },
                                modifier = contentModifier
                            )
                            CustomerTab.SUPPORT -> LazyColumn(
                                modifier = contentModifier,
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                item {
                                    SupportCenterPanel(
                                        appRole = "CUSTOMER",
                                        userName = profile?.displayName ?: "Customer",
                                        userPhone = profile?.phone ?: "",
                                        tickets = (ticketsState as? UiState.Success)?.data ?: emptyList(),
                                        repository = viewModel.repository
                                    )
                                }
                                item {
                                    Text("Call Recording & Analytics", style = MaterialTheme.typography.titleLarge)
                                }
                                item {
                                    CallAnalyticsSection(
                                        analytics = (callAnalyticsState as? UiState.Success)?.data ?: emptyList()
                                    )
                                }
                            }
                            CustomerTab.PROFILE -> CustomerProfileScreen(
                                profile = profile,
                                currentLanguage = currentLanguage,
                                onOpenLanguage = { showLanguageDialog = true },
                                onTopUpWallet = { amt ->
                                    scope.launch {
                                        viewModel.repository.topUpAnshEatsMoney(amt)
                                            .onSuccess { snackbarHostState.showSnackbar("AnshEats Money topped up by ₹${amt.toInt()}") }
                                    }
                                },
                                onSignOut = { signOut(credentialManager, scope, context = context) },
                                modifier = contentModifier
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExploreScreen(
    tagline: String,
    restaurantsState: UiState<List<Restaurant>>,
    userLat: Double,
    userLng: Double,
    hasGpsFix: Boolean,
    onEnableGps: () -> Unit,
    onSelectRestaurant: (Restaurant) -> Unit,
    modifier: Modifier = Modifier
) {
    var search by remember { mutableStateOf("") }
    var selectedCuisine by remember { mutableStateOf("All") }
    val cuisines = listOf("All", "North Indian", "Biryani", "Pizza", "South Indian", "Street Food")

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp)
                    .clip(RoundedCornerShape(22.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_hero_food_banner),
                    contentDescription = "AnshEats gourmet spread",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp)
                ) {
                    Text(
                        text = "FREE Delivery under 7 km • Zero GST",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = tagline,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search kitchens or cuisines...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("restaurant_search_input")
                )
                FilledTonalButton(onClick = onEnableGps, modifier = Modifier.height(54.dp)) {
                    Icon(Icons.Filled.GpsFixed, contentDescription = "GPS")
                    Spacer(Modifier.width(4.dp))
                    Text(if (hasGpsFix) "GPS On" else "Detect")
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(cuisines) { chip ->
                    FilterChip(
                        selected = selectedCuisine == chip,
                        onClick = { selectedCuisine = chip },
                        label = { Text(chip) }
                    )
                }
            }
        }

        when (restaurantsState) {
            is UiState.Loading -> item { Text("Loading live verified restaurants...") }
            is UiState.Error -> item {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(14.dp)) {
                    Text(restaurantsState.message, modifier = Modifier.padding(14.dp))
                }
            }
            is UiState.Success -> {
                val filtered = restaurantsState.data.filter { r ->
                    (search.isBlank() || r.name.contains(search, true) || r.cuisine.contains(search, true)) &&
                        (selectedCuisine == "All" || r.cuisine.contains(selectedCuisine, true))
                }
                if (filtered.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Filled.Fastfood, contentDescription = "No kitchens", modifier = Modifier.size(42.dp))
                                Spacer(Modifier.height(8.dp))
                                Text("No verified partner kitchens live yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Restaurants onboarded in AnshEats Partner and approved in AnshEats Admin appear here in real time.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { rest ->
                        val km = PricingAndGeoCalculator.haversineKm(userLat, userLng, rest.lat, rest.lng)
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectRestaurant(rest) }
                                .testTag("restaurant_card_${rest.id}"),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(rest.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                                    Surface(color = AnshEmerald, shape = RoundedCornerShape(8.dp)) {
                                        Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text("${rest.rating}", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                                            Icon(Icons.Filled.Star, contentDescription = "Rating", tint = Color.White, modifier = Modifier.size(12.dp))
                                        }
                                    }
                                }
                                Text(rest.cuisine, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${km} km • ${rest.prepTimeMins} mins", fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        text = if (km < 7.0) "FREE DELIVERY" else "Distance Fee applies",
                                        color = if (km < 7.0) AnshEmerald else MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelLarge
                                    )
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
private fun RestaurantMenuScreen(
    restaurant: Restaurant,
    menuState: UiState<List<MenuItem>>,
    cartItems: List<CartItem>,
    cartRestaurantId: String?,
    userLat: Double,
    userLng: Double,
    onAdd: (MenuItem) -> Unit,
    onIncDec: (String, Int) -> Unit,
    onGoToCart: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val km = PricingAndGeoCalculator.haversineKm(userLat, userLng, restaurant.lat, restaurant.lng)
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(restaurant.name, style = MaterialTheme.typography.titleLarge)
                Text("${restaurant.cuisine} • $km km away", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (cartItems.isNotEmpty() && cartRestaurantId == restaurant.id) {
                Button(onClick = onGoToCart) {
                    Text("Cart (${cartItems.sumOf { it.quantity }})")
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (menuState) {
                is UiState.Loading -> item { Text("Loading dishes...") }
                is UiState.Error -> item { Text(menuState.message, color = MaterialTheme.colorScheme.error) }
                is UiState.Success -> {
                    if (menuState.data.isEmpty()) {
                        item { Text("This kitchen hasn't published menu items yet.") }
                    } else {
                        items(menuState.data, key = { it.id }) { item ->
                            val qty = if (cartRestaurantId == restaurant.id) {
                                cartItems.firstOrNull { it.menuItem.id == item.id }?.quantity ?: 0
                            } else 0
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (item.veg) "VEG • ${item.category}" else "NON-VEG • ${item.category}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (item.veg) AnshEmerald else MaterialTheme.colorScheme.primary
                                        )
                                        Text(item.name, style = MaterialTheme.typography.titleMedium)
                                        if (item.description.isNotBlank()) {
                                            Text(item.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Text("₹%.0f".format(item.price), fontWeight = FontWeight.Bold)
                                    }
                                    if (qty == 0) {
                                        FilledTonalButton(
                                            onClick = { onAdd(item) },
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Text("ADD")
                                        }
                                    } else {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(onClick = { onIncDec(item.id, -1) }) {
                                                Icon(Icons.Filled.Remove, contentDescription = "Decrease")
                                            }
                                            Text("$qty", fontWeight = FontWeight.Bold)
                                            IconButton(onClick = { onIncDec(item.id, 1) }) {
                                                Icon(Icons.Filled.Add, contentDescription = "Increase")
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
}

@Composable
private fun CartCheckoutScreen(
    profile: UserProfile?,
    cartRestaurant: Restaurant?,
    cartItems: List<CartItem>,
    userLat: Double,
    userLng: Double,
    config: PlatformConfig,
    onUpdateQty: (String, Int) -> Unit,
    onTopUpWallet: (Double) -> Unit,
    onPlaceOrder: (String, Boolean, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (cartRestaurant == null || cartItems.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text("Your cart is empty. Browse live kitchens in Explore!", style = MaterialTheme.typography.bodyLarge)
        }
        return
    }

    var address by remember { mutableStateOf("Sector 22-B, Chandigarh (GPS Verified)") }
    var donateChecked by remember { mutableStateOf(true) }
    var paymentMethod by remember { mutableStateOf("COD") }
    var utrReference by remember { mutableStateOf("") }
    var showTopUpDialog by remember { mutableStateOf(false) }

    val itemTotal = cartItems.sumOf { it.menuItem.price * it.quantity }
    val distanceKm = PricingAndGeoCalculator.haversineKm(cartRestaurant.lat, cartRestaurant.lng, userLat, userLng)
    val deliveryFee = PricingAndGeoCalculator.calculateDeliveryFee(distanceKm, config)
    val donateFee = if (donateChecked) config.donateFeeDefault else 0.0
    val grandTotal = itemTotal + config.platformFee + config.supplyFee + donateFee + deliveryFee

    if (showTopUpDialog) {
        var amountStr by remember { mutableStateOf("500") }
        AlertDialog(
            onDismissRequest = { showTopUpDialog = false },
            title = { Text("Add AnshEats Money") },
            text = {
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it },
                    label = { Text("Top-up Amount (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val amt = amountStr.toDoubleOrNull() ?: 0.0
                    if (amt > 0) onTopUpWallet(amt)
                    showTopUpDialog = false
                }) { Text("Add Money") }
            },
            dismissButton = { TextButton(onClick = { showTopUpDialog = false }) { Text("Cancel") } }
        )
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Ordering from ${cartRestaurant.name}", style = MaterialTheme.typography.titleLarge)
        }
        items(cartItems, key = { it.menuItem.id }) { cart ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(cart.menuItem.name, fontWeight = FontWeight.SemiBold)
                        Text("₹%.0f each".format(cart.menuItem.price), style = MaterialTheme.typography.bodyMedium)
                    }
                    IconButton(onClick = { onUpdateQty(cart.menuItem.id, -1) }) {
                        Icon(Icons.Filled.Remove, contentDescription = "Remove one")
                    }
                    Text("${cart.quantity}", fontWeight = FontWeight.Bold)
                    IconButton(onClick = { onUpdateQty(cart.menuItem.id, 1) }) {
                        Icon(Icons.Filled.Add, contentDescription = "Add one")
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text("Delivery Address") },
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = donateChecked, onCheckedChange = { donateChecked = it })
                Text("Donate Few (₹${config.donateFeeDefault.toInt()}) for community meals")
            }
        }
        item {
            FeeBreakdownCard(
                itemTotal = itemTotal,
                platformFee = config.platformFee,
                supplyFee = config.supplyFee,
                donateFee = donateFee,
                distanceKm = distanceKm,
                deliveryFee = deliveryFee,
                grandTotal = grandTotal
            )
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Payment Method", style = MaterialTheme.typography.titleMedium)
                    PaymentOptionRow("COD", "Cash on Delivery (Pay rider at doorstep)", paymentMethod) { paymentMethod = it }
                    PaymentOptionRow("ONLINE_MANUAL", "Online UPI / Bank (Manual UTR Verification)", paymentMethod) { paymentMethod = it }
                    PaymentOptionRow(
                        "ANSHEATS_MONEY",
                        "AnshEats Money (Balance: ₹%.2f)".format(profile?.walletBalance ?: 0.0),
                        paymentMethod
                    ) { paymentMethod = it }

                    if (paymentMethod == "ONLINE_MANUAL") {
                        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(12.dp)) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Pay ₹%.2f to UPI ID: ansheats.pay@icici".format(grandTotal), fontWeight = FontWeight.Bold)
                                Text("Enter your 12-digit UTR / Ref ID below for verification:", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        OutlinedTextField(
                            value = utrReference,
                            onValueChange = { utrReference = it },
                            label = { Text("UTR / Transaction Reference ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("utr_input")
                        )
                    } else if (paymentMethod == "ANSHEATS_MONEY") {
                        OutlinedButton(onClick = { showTopUpDialog = true }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.AccountBalanceWallet, contentDescription = "Top up")
                            Spacer(Modifier.width(6.dp))
                            Text("Top-up AnshEats Money")
                        }
                    }
                }
            }
        }
        item {
            Button(
                onClick = {
                    if (paymentMethod == "ONLINE_MANUAL" && utrReference.trim().length < 6) return@Button
                    onPlaceOrder(address, donateChecked, paymentMethod, utrReference)
                },
                enabled = address.isNotBlank() && (paymentMethod != "ONLINE_MANUAL" || utrReference.trim().length >= 6),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("place_order_button")
            ) {
                Text("Place Order • ₹%.2f".format(grandTotal), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PaymentOptionRow(id: String, label: String, selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect(id) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected == id, onClick = { onSelect(id) })
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CustomerOrdersListScreen(
    ordersState: UiState<List<Order>>,
    onTrackOrder: (Order) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("Your Orders & Live Tracking", style = MaterialTheme.typography.titleLarge) }
        when (ordersState) {
            is UiState.Loading -> item { Text("Loading your orders...") }
            is UiState.Error -> item { Text(ordersState.message, color = MaterialTheme.colorScheme.error) }
            is UiState.Success -> {
                if (ordersState.data.isEmpty()) {
                    item { Text("No orders placed yet. Order from Explore to track live!") }
                } else {
                    items(ordersState.data, key = { it.id }) { ord ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onTrackOrder(ord) }
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(ord.restaurantName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp)) {
                                        Text(ord.status, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                    }
                                }
                                Text(ord.itemsSummary, style = MaterialTheme.typography.bodyMedium)
                                Text("Total ₹%.2f • ${ord.paymentMethod} (${ord.paymentStatus})".format(ord.grandTotal), style = MaterialTheme.typography.bodyMedium)
                                Button(onClick = { onTrackOrder(ord) }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Track Live Map & Timeline")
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
private fun OrderTrackingDetailScreen(
    order: Order,
    db: FirebaseFirestore,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var callTarget by remember { mutableStateOf<Triple<String, String, String>?>(null) } // uid, role, label

    callTarget?.let { (uid, role, label) ->
        AnshEatsCallSheet(
            orderId = order.id,
            callerRole = "CUSTOMER",
            calleeUid = uid,
            calleeRole = role,
            calleeLabel = label,
            existingVirtualNumber = if (role == "PARTNER") order.restaurantVirtualPhone else order.driverVirtualPhone,
            db = db,
            onDismiss = { callTarget = null }
        )
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to orders")
                }
                Column {
                    Text("Order #${order.id.takeLast(6)} • ${order.status}", style = MaterialTheme.typography.titleLarge)
                    Text("${order.restaurantName} • ${order.distanceKm} km", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        item {
            LeafletLiveRouteMap(
                restaurantLat = order.restaurantLat,
                restaurantLng = order.restaurantLng,
                restaurantName = order.restaurantName,
                customerLat = order.customerLat,
                customerLng = order.customerLng,
                customerName = order.customerName,
                riderLat = order.riderLat,
                riderLng = order.riderLng,
                riderHeading = order.riderHeading,
                modifier = Modifier.height(260.dp)
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        callTarget = Triple(order.restaurantOwnerUid, "PARTNER", order.restaurantName)
                    },
                    modifier = Modifier.weight(1f).testTag("call_restaurant_button")
                ) {
                    Icon(Icons.Filled.Call, contentDescription = "Call Restaurant")
                    Spacer(Modifier.width(6.dp))
                    Text("Call Kitchen")
                }
                FilledTonalButton(
                    onClick = {
                        callTarget = Triple(order.driverUid, "DELIVERY", order.driverName.ifBlank { "Delivery Partner" })
                    },
                    enabled = order.driverUid.isNotBlank(),
                    modifier = Modifier.weight(1f).testTag("call_driver_button")
                ) {
                    Icon(Icons.Filled.Call, contentDescription = "Call Rider")
                    Spacer(Modifier.width(6.dp))
                    Text(if (order.driverUid.isBlank()) "No Rider Yet" else "Call Rider")
                }
            }
        }
        item {
            DeepOrderTimelineCard(order = order, showOtpToRiderOrPartner = false)
        }
        item {
            FeeBreakdownCard(
                itemTotal = order.itemTotal,
                platformFee = order.platformFee,
                supplyFee = order.supplyFee,
                donateFee = order.donateFee,
                distanceKm = order.distanceKm,
                deliveryFee = order.deliveryFee,
                grandTotal = order.grandTotal
            )
        }
    }
}

@Composable
private fun CustomerProfileScreen(
    profile: UserProfile?,
    currentLanguage: AppLanguage,
    onOpenLanguage: () -> Unit,
    onTopUpWallet: (Double) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(profile?.displayName ?: "AnshEats Customer", style = MaterialTheme.typography.titleLarge)
                    Text(profile?.email ?: "", style = MaterialTheme.typography.bodyMedium)
                    Text("Phone: ${profile?.phone?.ifBlank { "Not linked" } ?: ""}", fontFamily = MonoFontFamily)
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("AnshEats Money", style = MaterialTheme.typography.labelLarge)
                        Text("₹%.2f".format(profile?.walletBalance ?: 0.0), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    }
                    Button(onClick = { onTopUpWallet(250.0) }) {
                        Text("+ ₹250")
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = onOpenLanguage, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Language, contentDescription = "Language")
                Spacer(Modifier.width(8.dp))
                Text("App Language: ${currentLanguage.nativeName}")
            }
        }
        item {
            Button(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) {
                Text("Sign Out")
            }
        }
    }
}
