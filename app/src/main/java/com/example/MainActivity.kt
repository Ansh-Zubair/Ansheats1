package com.example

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
import com.example.ui.CustomerAppScreen
import com.example.ui.CustomerViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val webClientId = remember(context) {
        FirebaseBootstrap.readStringRes(context, "default_web_client_id")
    }

    val user = currentUser
    if (user == null) {
        AnshEatsAuthScreen(
            appTitle = "AnshEats",
            appSubtitle = "Order from verified kitchens • Free delivery under 7 km • Zero GST",
            heroImageRes = CoreR.drawable.img_hero_food_banner,
            webClientId = webClientId,
            onAuthSuccess = {}
        )
    } else {
        key(user.uid) {
            val vm: CustomerViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val dbId = FirebaseBootstrap.readStringRes(app, "firestore_database_id", "(default)")
                        val db = FirebaseFirestore.getInstance(dbId)
                        CustomerViewModel(AnshEatsRepository(db), user.uid)
                    }
                }
            )
            val db = remember(context) {
                FirebaseFirestore.getInstance(
                    FirebaseBootstrap.readStringRes(context, "firestore_database_id", "(default)")
                )
            }
            val langMgr = remember(context) { LanguageManager(context.applicationContext) }
            CustomerAppScreen(viewModel = vm, db = db, languageManager = langMgr)
        }
    }
}
