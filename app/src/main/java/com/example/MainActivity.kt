package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ansheats.core.R as CoreR
import com.ansheats.core.auth.AnshEatsAuthScreen
import com.ansheats.core.auth.EmailOtpManager
import com.ansheats.core.auth.FirebaseSetupPendingScreen
import com.ansheats.core.auth.authStateFlow
import com.ansheats.core.data.AnshEatsRepository
import com.ansheats.core.data.FirebaseBootstrap
import com.ansheats.core.i18n.LanguageManager
import com.ansheats.core.theme.AnshEatsTheme
import com.ansheats.core.theme.AppBrandVariant
import com.example.ui.CustomerAppScreen
import com.example.ui.CustomerViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FirebaseBootstrap.ensureInitialized(
            context = this,
            apiKey = FirebaseBootstrap.readStringRes(this, "google_api_key"),
            appId = FirebaseBootstrap.readStringRes(this, "google_app_id"),
            projectId = FirebaseBootstrap.readStringRes(this, "project_id"),
            senderId = FirebaseBootstrap.readStringRes(this, "gcm_defaultSenderId"),
            storageBucket = FirebaseBootstrap.readStringRes(this, "google_storage_bucket")
        )
        enableEdgeToEdge()
        setContent {
            AnshEatsTheme(variant = AppBrandVariant.CUSTOMER) {
                CustomerRootNavigation()
            }
        }
    }
}

@Composable
private fun CustomerRootNavigation() {
    val context = LocalContext.current
    var firebaseReady by remember { mutableStateOf(FirebaseBootstrap.isFirebaseReady(context)) }
    if (!firebaseReady) {
        FirebaseSetupPendingScreen(
            appTitle = "AnshEats",
            heroImageRes = CoreR.drawable.img_hero_food_banner,
            onConfigured = { firebaseReady = FirebaseBootstrap.isFirebaseReady(context) }
        )
        return
    }

    val auth = remember { Firebase.auth }
    var authRefreshTick by remember { mutableStateOf(0) }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val emailSession by EmailOtpManager.observeActiveSession(context)
        .collectAsStateWithLifecycle(initialValue = EmailOtpManager.getActiveSession(context))
    val webClientId = remember(context) { FirebaseBootstrap.readWebClientId(context) }

    val activeUid = currentUser?.uid
        ?: emailSession?.uid
        ?: remember(authRefreshTick) {
            runCatching { auth.currentUser?.uid }.getOrNull()
                ?: EmailOtpManager.getActiveSession(context)?.uid
        }
    if (activeUid == null) {
        AnshEatsAuthScreen(
            appTitle = "AnshEats",
            appSubtitle = "Order from verified kitchens • Free delivery under 7 km • Zero GST",
            heroImageRes = CoreR.drawable.img_hero_food_banner,
            webClientId = webClientId,
            onAuthSuccess = { authRefreshTick++ }
        )
    } else {
        key(activeUid) {
            val vm: CustomerViewModel = viewModel(
                key = activeUid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val db = FirebaseBootstrap.getFirestore(app)
                        CustomerViewModel(AnshEatsRepository(db, appContext = app), activeUid)
                    }
                }
            )
            val db = remember(context) { FirebaseBootstrap.getFirestore(context) }
            val langMgr = remember(context) { LanguageManager(context.applicationContext) }
            CustomerAppScreen(viewModel = vm, db = db, languageManager = langMgr)
        }
    }
}
