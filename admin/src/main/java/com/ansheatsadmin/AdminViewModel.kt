package com.ansheatsadmin

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ansheats.core.data.AnshEatsRepository
import com.ansheats.core.model.CallAnalytics
import com.ansheats.core.model.DeliveryPartner
import com.ansheats.core.model.Order
import com.ansheats.core.model.PlatformConfig
import com.ansheats.core.model.Restaurant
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

class AdminViewModel(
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
                Log.w(tag, "Admin stream error", root)
                emit(UiState.Error(root.message ?: "Admin query failed"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val userProfile: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId).toUiState("AdminProfile")

    val platformConfig: StateFlow<UiState<PlatformConfig>> =
        repository.observePlatformConfig().toUiState("AdminConfig")

    val allRestaurants: StateFlow<UiState<List<Restaurant>>> =
        repository.observeAllRestaurants().toUiState("AdminRestaurants")

    val allDeliveryPartners: StateFlow<UiState<List<DeliveryPartner>>> =
        repository.observeAllDeliveryPartners().toUiState("AdminDrivers")

    val allUsers: StateFlow<UiState<List<UserProfile>>> =
        repository.observeAllUsers().toUiState("AdminUsers")

    val allOrders: StateFlow<UiState<List<Order>>> =
        repository.observeAllOrders().toUiState("AdminOrders")

    val allTickets: StateFlow<UiState<List<SupportTicket>>> =
        repository.observeAllTickets().toUiState("AdminTickets")

    val allWithdrawals: StateFlow<UiState<List<WithdrawalRequest>>> =
        repository.observeAllWithdrawals().toUiState("AdminWithdrawals")

    val allCallAnalytics: StateFlow<UiState<List<CallAnalytics>>> =
        repository.observeAllCallAnalytics().toUiState("AdminCalls")

    init {
        viewModelScope.launch {
            repository.ensureUserProfile("CUSTOMER")
            repository.ensureAdminRecord()
        }
    }

    fun retryAdminBootstrap() {
        viewModelScope.launch {
            repository.ensureAdminRecord()
        }
    }
}
