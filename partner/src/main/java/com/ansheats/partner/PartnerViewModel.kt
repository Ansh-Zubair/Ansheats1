package com.ansheats.partner

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ansheats.core.data.AnshEatsRepository
import com.ansheats.core.model.CallAnalytics
import com.ansheats.core.model.MenuItem
import com.ansheats.core.model.Order
import com.ansheats.core.model.Restaurant
import com.ansheats.core.model.SupportTicket
import com.ansheats.core.model.UiState
import com.ansheats.core.model.UserProfile
import com.ansheats.core.model.WithdrawalRequest
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class PartnerViewModel(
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
                emit(UiState.Error(root.message ?: "Failed to load partner data"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val userProfile: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId).toUiState("PartnerProfile")

    val partnerRestaurants: StateFlow<UiState<List<Restaurant>>> =
        repository.observePartnerRestaurants(currentUserId).toUiState("PartnerRests")

    val menuItems: StateFlow<UiState<List<MenuItem>>> = partnerRestaurants
        .flatMapLatest { state ->
            val first = (state as? UiState.Success)?.data?.firstOrNull()
            if (first == null) flowOf(emptyList())
            else repository.observePartnerMenuItems(first.id, currentUserId)
        }
        .toUiState("PartnerMenu")

    val orders: StateFlow<UiState<List<Order>>> =
        repository.observeRestaurantOrders(currentUserId).toUiState("PartnerOrders")

    val tickets: StateFlow<UiState<List<SupportTicket>>> =
        repository.observeMyTickets(currentUserId).toUiState("PartnerTickets")

    val callAnalytics: StateFlow<UiState<List<CallAnalytics>>> =
        repository.observeMyCallAnalytics(currentUserId).toUiState("PartnerCalls")

    val withdrawals: StateFlow<UiState<List<WithdrawalRequest>>> =
        repository.observeMyWithdrawals(currentUserId).toUiState("PartnerWithdrawals")

    init {
        viewModelScope.launch {
            repository.ensureUserProfile("PARTNER")
        }
    }
}
