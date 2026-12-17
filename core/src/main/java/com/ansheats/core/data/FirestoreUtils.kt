package com.ansheats.core.data

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(exception: Throwable, operationType: OperationType, path: String?): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val auth = try { FirebaseAuth.getInstance() } catch (_: Exception) { null }
    val currentUser = auth?.currentUser

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

object FirebaseBootstrap {
    @Volatile
    private var initialized = false

    fun ensureInitialized(
        context: Context,
        apiKey: String = "",
        appId: String = "",
        projectId: String = "",
        senderId: String = "",
        storageBucket: String = ""
    ) {
        if (initialized) return
        val appContext = context.applicationContext
        if (FirebaseApp.getApps(appContext).isNotEmpty()) {
            initialized = true
            return
        }
        if (apiKey.isNotBlank() && appId.isNotBlank() && projectId.isNotBlank()) {
            val options = FirebaseOptions.Builder()
                .setApiKey(apiKey)
                .setApplicationId(appId)
                .setProjectId(projectId)
                .setGcmSenderId(senderId)
                .setStorageBucket(storageBucket)
                .build()
            FirebaseApp.initializeApp(appContext, options)
        }
        initialized = true
    }

    fun readStringRes(context: Context, name: String, fallback: String = ""): String {
        val resId = context.resources.getIdentifier(name, "string", context.packageName)
        return if (resId != 0) context.getString(resId) else fallback
    }
}

object FirebaseFirestoreProvider {
    fun get(databaseId: String): FirebaseFirestore {
        require(databaseId.isNotBlank()) { "firestore_database_id must not be blank" }
        return FirebaseFirestore.getInstance(databaseId)
    }
}

object SecurityHashUtil {
    fun hashPassword(uid: String, password: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest("$uid:ansheats:$password".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
