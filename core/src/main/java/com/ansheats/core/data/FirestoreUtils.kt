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
    private const val PREFS_NAME = "ansheats_firebase_runtime"

    fun ensureInitialized(
        context: Context,
        apiKey: String = "",
        appId: String = "",
        projectId: String = "",
        senderId: String = "",
        storageBucket: String = ""
    ) {
        if (initialized && isFirebaseReady(context)) return
        val appContext = context.applicationContext
        try {
            if (FirebaseApp.getApps(appContext).isNotEmpty()) {
                initialized = true
                return
            }
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val resolvedKey = apiKey.ifBlank { prefs.getString("apiKey", "") ?: "" }
            val resolvedAppId = appId.ifBlank { prefs.getString("appId", "") ?: "" }
            val resolvedProject = projectId.ifBlank { prefs.getString("projectId", "") ?: "" }
            val resolvedSender = senderId.ifBlank { prefs.getString("senderId", "") ?: "" }
            val resolvedBucket = storageBucket.ifBlank { prefs.getString("storageBucket", "") ?: "" }

            if (resolvedKey.isNotBlank() && resolvedAppId.isNotBlank() && resolvedProject.isNotBlank()) {
                val optionsBuilder = FirebaseOptions.Builder()
                    .setApiKey(resolvedKey)
                    .setApplicationId(resolvedAppId)
                    .setProjectId(resolvedProject)
                if (resolvedSender.isNotBlank()) optionsBuilder.setGcmSenderId(resolvedSender)
                if (resolvedBucket.isNotBlank()) optionsBuilder.setStorageBucket(resolvedBucket)
                FirebaseApp.initializeApp(appContext, optionsBuilder.build())
                initialized = true
            }
        } catch (t: Throwable) {
            Log.e("FirebaseBootstrap", "Safe init fallback: ${t.message}", t)
        }
    }

    fun isFirebaseReady(context: Context): Boolean {
        return try {
            FirebaseApp.getApps(context.applicationContext).isNotEmpty()
        } catch (_: Throwable) {
            false
        }
    }

    fun readStringRes(context: Context, name: String, fallback: String = ""): String {
        return try {
            val resId = context.resources.getIdentifier(name, "string", context.packageName)
            val value = if (resId != 0) context.getString(resId) else ""
            value.ifBlank { fallback }
        } catch (_: Throwable) {
            fallback
        }
    }

    fun readWebClientId(context: Context): String {
        val fromRes = readStringRes(context, "default_web_client_id", "")
        if (fromRes.isNotBlank()) return fromRes
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("webClientId", "") ?: ""
    }

    fun getFirestore(context: Context): FirebaseFirestore {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val fromRes = readStringRes(context, "firestore_database_id", "")
        val dbId = fromRes.ifBlank { prefs.getString("databaseId", "") ?: "" }
        return if (dbId.isNotBlank() && dbId != "(default)") {
            FirebaseFirestore.getInstance(dbId)
        } else {
            FirebaseFirestore.getInstance()
        }
    }

    fun saveRuntimeConfigFromJson(context: Context, jsonText: String, databaseId: String = ""): Result<Unit> {
        return try {
            val root = JSONObject(jsonText.trim())
            val info = root.getJSONObject("project_info")
            val projectId = info.getString("project_id")
            val senderId = info.optString("project_number", "")
            val bucket = info.optString("storage_bucket", "")
            val client = root.getJSONArray("client").getJSONObject(0)
            val appId = client.getJSONObject("client_info").getString("mobilesdk_app_id")
            val apiKey = client.getJSONArray("api_key").getJSONObject(0).getString("current_key")
            var webClientId = ""
            val oauths = client.optJSONArray("oauth_client")
            if (oauths != null) {
                for (i in 0 until oauths.length()) {
                    val o = oauths.getJSONObject(i)
                    if (o.optInt("client_type") == 3) {
                        webClientId = o.optString("client_id", "")
                        break
                    }
                }
            }
            val appContext = context.applicationContext
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString("apiKey", apiKey)
                .putString("appId", appId)
                .putString("projectId", projectId)
                .putString("senderId", senderId)
                .putString("storageBucket", bucket)
                .putString("webClientId", webClientId)
                .apply {
                    if (databaseId.isNotBlank()) putString("databaseId", databaseId.trim())
                }
                .apply()
            ensureInitialized(appContext, apiKey, appId, projectId, senderId, bucket)
            if (isFirebaseReady(appContext)) Result.success(Unit)
            else Result.failure(IllegalStateException("Could not initialize FirebaseApp from JSON"))
        } catch (t: Throwable) {
            Result.failure(IllegalArgumentException("Invalid google-services.json: ${t.localizedMessage ?: "parse error"}"))
        }
    }
}

object FirebaseFirestoreProvider {
    fun get(databaseId: String): FirebaseFirestore {
        return if (databaseId.isNotBlank() && databaseId != "(default)") {
            FirebaseFirestore.getInstance(databaseId)
        } else {
            FirebaseFirestore.getInstance()
        }
    }
}

object SecurityHashUtil {
    fun hashPassword(uid: String, password: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest("$uid:ansheats:$password".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
