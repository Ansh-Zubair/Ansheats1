package com.ansheats.core.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Signature-protected ContentProvider embedded in all 4 AnshEats APKs
 * (`com.ansheats`, `com.ansheats.partner`, `com.ansheats.delivery`, `com.ansheatsadmin`)
 * so accounts created via Email + 6-Digit OTP and all orders, KYC, menu items,
 * users, gigs, tickets & config sync automatically across all 4 apps on the device
 * without requiring Google Sign-In.
 */
class AnshEatsWorkspaceProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = context?.applicationContext ?: return Bundle()
        return when (method) {
            METHOD_GET_ACCOUNTS -> {
                val prefs = ctx.getSharedPreferences(PREF_EMAIL_AUTH, Context.MODE_PRIVATE)
                Bundle().apply {
                    putString(KEY_ACCOUNTS_JSON, prefs.getString(KEY_ACCOUNTS_JSON, "[]") ?: "[]")
                    putLong(KEY_ACCOUNTS_VERSION, prefs.getLong(KEY_ACCOUNTS_VERSION, 0L))
                }
            }

            METHOD_PUT_ACCOUNTS -> {
                val incomingJson = extras?.getString(KEY_ACCOUNTS_JSON)
                val incomingVersion = extras?.getLong(KEY_ACCOUNTS_VERSION, 0L) ?: 0L
                val prefs = ctx.getSharedPreferences(PREF_EMAIL_AUTH, Context.MODE_PRIVATE)
                val currentVersion = prefs.getLong(KEY_ACCOUNTS_VERSION, 0L)
                if (!incomingJson.isNullOrBlank() && incomingVersion > currentVersion) {
                    prefs.edit()
                        .putString(KEY_ACCOUNTS_JSON, incomingJson)
                        .putLong(KEY_ACCOUNTS_VERSION, incomingVersion)
                        .apply()
                }
                Bundle().apply { putBoolean("ok", true) }
            }

            METHOD_GET_WORKSPACE -> {
                val prefs = ctx.getSharedPreferences(PREF_WORKSPACE, Context.MODE_PRIVATE)
                val version = prefs.getLong(KEY_WORKSPACE_VERSION, 0L)
                val payload = AnshEatsWorkspaceSync.exportWorkspaceBundleJson(prefs)
                Bundle().apply {
                    putString(KEY_WORKSPACE_JSON, payload)
                    putLong(KEY_WORKSPACE_VERSION, version)
                }
            }

            METHOD_PUT_WORKSPACE -> {
                val incomingJson = extras?.getString(KEY_WORKSPACE_JSON)
                val incomingVersion = extras?.getLong(KEY_WORKSPACE_VERSION, 0L) ?: 0L
                val prefs = ctx.getSharedPreferences(PREF_WORKSPACE, Context.MODE_PRIVATE)
                val currentVersion = prefs.getLong(KEY_WORKSPACE_VERSION, 0L)
                if (!incomingJson.isNullOrBlank() && incomingVersion > currentVersion) {
                    AnshEatsWorkspaceSync.importWorkspaceBundleJson(prefs, incomingJson, incomingVersion)
                    LocalEmailSessionStore.reloadIfInitialized(ctx)
                }
                Bundle().apply { putBoolean("ok", true) }
            }

            else -> Bundle()
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        const val PREF_EMAIL_AUTH = "ansheats_email_auth"
        const val PREF_WORKSPACE = "ansheats_local_workspace"

        const val METHOD_GET_ACCOUNTS = "get_accounts"
        const val METHOD_PUT_ACCOUNTS = "put_accounts"
        const val METHOD_GET_WORKSPACE = "get_workspace"
        const val METHOD_PUT_WORKSPACE = "put_workspace"

        const val KEY_ACCOUNTS_JSON = "accounts_json"
        const val KEY_ACCOUNTS_VERSION = "accounts_version"
        const val KEY_WORKSPACE_JSON = "workspace_json"
        const val KEY_WORKSPACE_VERSION = "workspace_version"
    }
}

object AnshEatsWorkspaceSync {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val ALL_PACKAGES = listOf(
        "com.ansheats",
        "com.ansheats.partner",
        "com.ansheats.delivery",
        "com.ansheatsadmin"
    )

    private val WORKSPACE_KEYS = listOf(
        "users",
        "restaurants",
        "menuItems",
        "drivers",
        "gigs",
        "orders",
        "tickets",
        "withdrawals",
        "platform_config"
    )

    private fun isProviderAvailable(context: Context, authority: String): Boolean {
        return runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveContentProvider(authority, PackageManager.ComponentInfoFlags.of(0L)) != null
            } else {
                @Suppress("DEPRECATION")
                pm.resolveContentProvider(authority, 0) != null
            }
        }.getOrDefault(false)
    }

    private fun siblingUris(context: Context): List<Uri> {
        val ownPkg = context.packageName
        return ALL_PACKAGES
            .filter { it != ownPkg }
            .mapNotNull { pkg ->
                val authority = "$pkg.ansheats.workspace"
                if (isProviderAvailable(context, authority)) {
                    Uri.parse("content://$authority")
                } else {
                    null
                }
            }
    }

    fun exportWorkspaceBundleJson(prefs: android.content.SharedPreferences): String {
        val obj = JSONObject()
        WORKSPACE_KEYS.forEach { key ->
            prefs.getString(key, null)?.let { value ->
                obj.put(key, value)
            }
        }
        return obj.toString()
    }

    fun importWorkspaceBundleJson(
        prefs: android.content.SharedPreferences,
        bundleJson: String,
        version: Long
    ) {
        val obj = runCatching { JSONObject(bundleJson) }.getOrNull() ?: return
        prefs.edit().apply {
            WORKSPACE_KEYS.forEach { key ->
                if (obj.has(key)) {
                    putString(key, obj.optString(key))
                }
            }
            putLong(AnshEatsWorkspaceProvider.KEY_WORKSPACE_VERSION, version)
        }.apply()
    }

    fun pushAccountsAsync(context: Context, accountsJson: String, version: Long) {
        val appCtx = context.applicationContext
        ioScope.launch {
            val payload = Bundle().apply {
                putString(AnshEatsWorkspaceProvider.KEY_ACCOUNTS_JSON, accountsJson)
                putLong(AnshEatsWorkspaceProvider.KEY_ACCOUNTS_VERSION, version)
            }
            siblingUris(appCtx).forEach { uri ->
                runCatching {
                    appCtx.contentResolver.call(uri, AnshEatsWorkspaceProvider.METHOD_PUT_ACCOUNTS, null, payload)
                }
            }
        }
    }

    fun pullLatestAccountsIfNewer(context: Context) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(AnshEatsWorkspaceProvider.PREF_EMAIL_AUTH, Context.MODE_PRIVATE)
        var bestVersion = prefs.getLong(AnshEatsWorkspaceProvider.KEY_ACCOUNTS_VERSION, 0L)
        var bestJson: String? = null
        siblingUris(appCtx).forEach { uri ->
            runCatching {
                val res = appCtx.contentResolver.call(uri, AnshEatsWorkspaceProvider.METHOD_GET_ACCOUNTS, null, null)
                if (res != null) {
                    val v = res.getLong(AnshEatsWorkspaceProvider.KEY_ACCOUNTS_VERSION, 0L)
                    val j = res.getString(AnshEatsWorkspaceProvider.KEY_ACCOUNTS_JSON)
                    if (!j.isNullOrBlank() && j != "[]" && v > bestVersion) {
                        bestVersion = v
                        bestJson = j
                    }
                }
            }
        }
        val winner = bestJson ?: return
        prefs.edit()
            .putString(AnshEatsWorkspaceProvider.KEY_ACCOUNTS_JSON, winner)
            .putLong(AnshEatsWorkspaceProvider.KEY_ACCOUNTS_VERSION, bestVersion)
            .apply()
    }

    fun pushWorkspaceAsync(context: Context, prefs: android.content.SharedPreferences, version: Long) {
        val appCtx = context.applicationContext
        val json = exportWorkspaceBundleJson(prefs)
        ioScope.launch {
            val payload = Bundle().apply {
                putString(AnshEatsWorkspaceProvider.KEY_WORKSPACE_JSON, json)
                putLong(AnshEatsWorkspaceProvider.KEY_WORKSPACE_VERSION, version)
            }
            siblingUris(appCtx).forEach { uri ->
                runCatching {
                    appCtx.contentResolver.call(uri, AnshEatsWorkspaceProvider.METHOD_PUT_WORKSPACE, null, payload)
                }
            }
        }
    }

    fun pullLatestWorkspaceIfNewer(context: Context): Boolean {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(AnshEatsWorkspaceProvider.PREF_WORKSPACE, Context.MODE_PRIVATE)
        var bestVersion = prefs.getLong(AnshEatsWorkspaceProvider.KEY_WORKSPACE_VERSION, 0L)
        var bestJson: String? = null
        siblingUris(appCtx).forEach { uri ->
            runCatching {
                val res = appCtx.contentResolver.call(uri, AnshEatsWorkspaceProvider.METHOD_GET_WORKSPACE, null, null)
                if (res != null) {
                    val v = res.getLong(AnshEatsWorkspaceProvider.KEY_WORKSPACE_VERSION, 0L)
                    val j = res.getString(AnshEatsWorkspaceProvider.KEY_WORKSPACE_JSON)
                    if (!j.isNullOrBlank() && v > bestVersion) {
                        bestVersion = v
                        bestJson = j
                    }
                }
            }
        }
        val winner = bestJson ?: return false
        importWorkspaceBundleJson(prefs, winner, bestVersion)
        return true
    }
}
