package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ansheats.core.data.AnshEatsRepository
import com.ansheats.core.model.CallAnalytics
import com.ansheats.core.model.CartItem
import com.ansheats.core.model.MenuItem
import com.ansheats.core.model.Order
import com.ansheats.core.model.PlatformConfig
import com.ansheats.core.model.Restaurant
import com.ansheats.core.model.SupportTicket
import com.ansheats.core.model.UiState
import com.ansheats.core.model.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class CustomerViewModel(
    val repository: AnshEatsRepository,
    val currentUserId: String
) : ViewModel() {

    private fun <T> Flow<T>.toUiState(tag: String): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(tag, "Stream error", root)
                emit(UiState.Error(root.message ?: "Failed to load data"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val userProfile: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId).toUiState("CustProfile")

    val restaurants: StateFlow<UiState<List<Restaurant>>> =
        repository.observeApprovedRestaurants().toUiState("CustRestaurants")

    val orders: StateFlow<UiState<List<Order>>> =
        repository.observeCustomerOrders(currentUserId).toUiState("CustOrders")

    val tickets: StateFlow<UiState<List<SupportTicket>>> =
        repository.observeMyTickets(currentUserId).toUiState("CustTickets")

    val callAnalytics: StateFlow<UiState<List<CallAnalytics>>> =
        repository.observeMyCallAnalytics(currentUserId).toUiState("CustCalls")

    val platformConfig: StateFlow<PlatformConfig> =
        repository.observePlatformConfig()
            .catch { emit(PlatformConfig()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), PlatformConfig())

    private val _selectedRestaurant = MutableStateFlow<Restaurant?>(null)
    val selectedRestaurant: StateFlow<Restaurant?> = _selectedRestaurant.asStateFlow()

    val selectedMenu: StateFlow<UiState<List<MenuItem>>> = _selectedRestaurant
        .flatMapLatest { rest ->
            if (rest == null) flowOf(emptyList())
            else repository.observeAvailableMenuItems(rest.id)
        }
        .toUiState("CustMenu")

    private val _cartRestaurant = MutableStateFlow<Restaurant?>(null)
    val cartRestaurant: StateFlow<Restaurant?> = _cartRestaurant.asStateFlow()

    private val _cartItems = MutableStateFlow<List<CartItem>>(emptyList())
    val cartItems: StateFlow<List<CartItem>> = _cartItems.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureUserProfile("CUSTOMER")
        }
    }

    fun selectRestaurant(restaurant: Restaurant?) {
        _selectedRestaurant.value = restaurant
    }

    fun addToCart(restaurant: Restaurant, item: MenuItem) {
        val currentRest = _cartRestaurant.value
        val existing = if (currentRest?.id == restaurant.id) _cartItems.value else emptyList()
        _cartRestaurant.value = restaurant
        val match = existing.firstOrNull { it.menuItem.id == item.id }
        _cartItems.value = if (match == null) {
            existing + CartItem(item, 1)
        } else {
            existing.map { if (it.menuItem.id == item.id) it.copy(quantity = it.quantity + 1) else it }
        }
    }

    fun updateCartQuantity(itemId: String, delta: Int) {
        val updated = _cartItems.value.mapNotNull { cart ->
            if (cart.menuItem.id == itemId) {
                val q = cart.quantity + delta
                if (q <= 0) null else cart.copy(quantity = q)
            } else cart
        }
        _cartItems.value = updated
        if (updated.isEmpty()) _cartRestaurant.value = null
    }

    fun clearCart() {
        _cartItems.value = emptyList()
        _cartRestaurant.value = null
    }
}
