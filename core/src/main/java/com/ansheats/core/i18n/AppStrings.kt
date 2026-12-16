package com.ansheats.core.i18n

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ansheats_prefs")

enum class AppLanguage(val code: String, val nativeName: String) {
    ENGLISH("en", "English"),
    HINDI("hi", "हिन्दी"),
    PUNJABI("pa", "ਪੰਜਾਬੀ");

    companion object {
        fun fromCode(code: String): AppLanguage =
            entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}

class LanguageManager(private val context: Context) {
    private val key = stringPreferencesKey("app_language")

    val languageFlow: Flow<AppLanguage> = context.dataStore.data.map { prefs ->
        AppLanguage.fromCode(prefs[key] ?: "en")
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { prefs ->
            prefs[key] = language.code
        }
    }
}

data class LocalizedLabels(
    val explore: String,
    val cart: String,
    val orders: String,
    val support: String,
    val profile: String,
    val placeOrder: String,
    val freeUnder7Km: String,
    val noGstNote: String,
    val callNow: String,
    val languageLabel: String,
    val welcomeTagline: String
)

object AppStrings {
    fun forLang(lang: AppLanguage): LocalizedLabels = when (lang) {
        AppLanguage.ENGLISH -> LocalizedLabels(
            explore = "Explore",
            cart = "Cart",
            orders = "Orders",
            support = "Support",
            profile = "Account",
            placeOrder = "Place Order",
            freeUnder7Km = "FREE Delivery (< 7 km)",
            noGstNote = "Zero GST • Transparent Fees Only",
            callNow = "Call",
            languageLabel = "Language",
            welcomeTagline = "Fresh kitchens, real-time rider tracking, zero hidden GST."
        )
        AppLanguage.HINDI -> LocalizedLabels(
            explore = "खोजें",
            cart = "कार्ट",
            orders = "ऑर्डर",
            support = "सहायता",
            profile = "खाता",
            placeOrder = "ऑर्डर करें",
            freeUnder7Km = "मुफ़्त डिलीवरी (< 7 किमी)",
            noGstNote = "शून्य GST • केवल पारदर्शी शुल्क",
            callNow = "कॉल करें",
            languageLabel = "भाषा",
            welcomeTagline = "ताज़ा रसोई, लाइव राइडर ट्रैकिंग, बिना किसी छिपे GST के।"
        )
        AppLanguage.PUNJABI -> LocalizedLabels(
            explore = "ਖੋਜੋ",
            cart = "ਕਾਰਟ",
            orders = "ਆਰਡਰ",
            support = "ਸਹਾਇਤਾ",
            profile = "ਖਾਤਾ",
            placeOrder = "ਆਰਡਰ ਕਰੋ",
            freeUnder7Km = "ਮੁਫ਼ਤ ਡਿਲੀਵਰੀ (< 7 ਕਿ.ਮੀ.)",
            noGstNote = "ਜ਼ੀਰੋ GST • ਸਿਰਫ਼ ਪਾਰਦਰਸ਼ੀ ਫੀਸ",
            callNow = "ਕਾਲ ਕਰੋ",
            languageLabel = "ਭਾਸ਼ਾ",
            welcomeTagline = "ਤਾਜ਼ਾ ਰਸੋਈਆਂ, ਲਾਈਵ ਰਾਈਡਰ ਟਰੈਕਿੰਗ, ਬਿਨਾਂ ਕਿਸੇ ਲੁਕਵੇਂ GST ਦੇ।"
        )
    }
}
