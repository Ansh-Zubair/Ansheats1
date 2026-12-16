package com.ansheats.delivery

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ansheats.core.data.AnshEatsRepository
import com.ansheats.core.model.CallAnalytics
import com.ansheats.core.model.DeliveryPartner
import com.ansheats.core.model.GigBooking
import com.ansheats.core.model.Order
import com.ansheats.core.model.PlatformConfig
import com.ansheats.core.model.SupportTicket
import com.ansheats.core.model.UiState
import com.ansheats.core.model.UserProfile
import com.ansheats.core.model.WithdrawalRequest
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DeliveryViewModel(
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
                emit(UiState.Error(root.message ?: "Failed to load delivery data"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val userProfile: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId).toUiState("DeliveryProfile")

    val deliveryPartner: StateFlow<UiState<DeliveryPartner?>> =
        repository.observeDeliveryPartner(currentUserId).toUiState("DeliveryPartner")

    val gigs: StateFlow<UiState<List<GigBooking>>> =
        repository.observeDriverGigs(currentUserId).toUiState("DeliveryGigs")

    val availableOrders: StateFlow<UiState<List<Order>>> =
        repository.observeAvailableOrdersForDriver().toUiState("DeliveryAvailOrders")

    val myOrders: StateFlow<UiState<List<Order>>> =
        repository.observeDriverOrders(currentUserId).toUiState("DeliveryMyOrders")

    val withdrawals: StateFlow<UiState<List<WithdrawalRequest>>> =
        repository.observeMyWithdrawals(currentUserId).toUiState("DeliveryWithdrawals")

    val tickets: StateFlow<UiState<List<SupportTicket>>> =
        repository.observeMyTickets(currentUserId).toUiState("DeliveryTickets")

    val callAnalytics: StateFlow<UiState<List<CallAnalytics>>> =
        repository.observeMyCallAnalytics(currentUserId).toUiState("DeliveryCalls")

    val platformConfig: StateFlow<PlatformConfig> =
        repository.observePlatformConfig()
            .catch { emit(PlatformConfig()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), PlatformConfig())

    init {
        viewModelScope.launch {
            repository.ensureUserProfile("DELIVERY")
        }
    }
}
