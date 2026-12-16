package com.ansheats.delivery

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ansheats.core.R as CoreR
import com.ansheats.core.auth.AnshEatsAuthScreen
import com.ansheats.core.auth.authStateFlow
import com.ansheats.core.data.AnshEatsRepository
import com.ansheats.core.data.FirebaseBootstrap
import com.ansheats.core.i18n.LanguageManager
import com.ansheats.core.theme.AnshEatsTheme
import com.ansheats.core.theme.AppBrandVariant
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FirebaseBootstrap.ensureInitialized(
            context = this,
            apiKey = getString(R.string.google_api_key),
            appId = getString(R.string.google_app_id),
            projectId = getString(R.string.project_id),
            senderId = getString(R.string.gcm_defaultSenderId),
            storageBucket = getString(R.string.google_storage_bucket)
        )
        enableEdgeToEdge()
        setContent {
            AnshEatsTheme(variant = AppBrandVariant.DELIVERY) {
                DeliveryRootNavigation()
            }
        }
    }
}

@Composable
private fun DeliveryRootNavigation() {
    val context = LocalContext.current
    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val webClientId = remember(context) { context.getString(R.string.default_web_client_id) }

    val user = currentUser
    if (user == null) {
        AnshEatsAuthScreen(
            appTitle = "AnshEats Delivery",
            appSubtitle = "Book gigs, live GPS or manual bike steering, KM bonuses & 10 PM night fare",
            heroImageRes = CoreR.drawable.img_delivery_rider,
            webClientId = webClientId,
            onAuthSuccess = {}
        )
    } else {
        key(user.uid) {
            val vm: DeliveryViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        DeliveryViewModel(AnshEatsRepository(db), user.uid)
                    }
                }
            )
            val db = remember(context) {
                FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
            }
            val langMgr = remember(context) { LanguageManager(context.applicationContext) }
            DeliveryAppScreen(viewModel = vm, db = db, languageManager = langMgr)
        }
    }
}
