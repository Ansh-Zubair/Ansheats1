package com.ansheats.core.auth

import android.content.Context
import android.util.Base64
import com.ansheats.core.BuildConfig
import com.ansheats.core.data.AnshEatsWorkspaceSync
import com.ansheats.core.data.SecurityHashUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class SmtpConfig(
    val host: String = "smtp.gmail.com",
    val port: Int = 465,
    val useSsl: Boolean = true,
    val useTls: Boolean = false,
    val username: String = BuildConfig.SMTP_USERNAME,
    val password: String = BuildConfig.SMTP_PASSWORD,
    val fromName: String = "AnshEats",
    val fromEmail: String = "noreply@ansheats.free.nf"
) {
    fun isConfigured(): Boolean {
        val u = username.trim()
        val p = password.trim()
        return u.isNotBlank() &&
            p.isNotBlank() &&
            u != "MY_SMTP_USERNAME" &&
            p != "MY_SMTP_APP_PASSWORD"
    }
}

data class EmailSession(
    val uid: String,
    val email: String,
    val displayName: String
)

object EmailOtpManager {
    private data class PendingOtp(
        val code: String,
        val expiresAtMs: Long,
        var attempts: Int = 0
    )

    private val pendingOtps = ConcurrentHashMap<String, PendingOtp>()
    private val random = SecureRandom()
    private const val PREFS = "ansheats_email_auth"
    private const val KEY_ACCOUNTS = "accounts_json"
    private const val KEY_ACTIVE_UID = "active_uid"
    private const val KEY_ACTIVE_EMAIL = "active_email"
    private const val KEY_ACTIVE_NAME = "active_name"

    private val sessionState = MutableStateFlow<EmailSession?>(null)
    @Volatile
    private var sessionLoaded = false

    fun generateSixDigitOtp(): String {
        val code = 100000 + random.nextInt(900000)
        return code.toString()
    }

    fun deterministicUidForEmail(email: String): String {
        val clean = email.trim().lowercase()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("ansheats_email:$clean".toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(20)
        return "email_$hex"
    }

    private fun ensureLoaded(context: Context) {
        if (sessionLoaded) return
        synchronized(this) {
            if (sessionLoaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val uid = prefs.getString(KEY_ACTIVE_UID, null)
            val email = prefs.getString(KEY_ACTIVE_EMAIL, null)
            val name = prefs.getString(KEY_ACTIVE_NAME, null)
            sessionState.value = if (!uid.isNullOrBlank() && !email.isNullOrBlank()) {
                EmailSession(uid = uid, email = email, displayName = name ?: email.substringBefore("@"))
            } else {
                null
            }
            sessionLoaded = true
        }
    }

    fun observeActiveSession(context: Context): Flow<EmailSession?> {
        ensureLoaded(context)
        return sessionState.asStateFlow()
    }

    fun getActiveSession(context: Context): EmailSession? {
        ensureLoaded(context)
        return sessionState.value
    }

    private fun setActiveSession(context: Context, session: EmailSession?) {
        ensureLoaded(context)
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().apply {
            if (session == null) {
                remove(KEY_ACTIVE_UID)
                remove(KEY_ACTIVE_EMAIL)
                remove(KEY_ACTIVE_NAME)
            } else {
                putString(KEY_ACTIVE_UID, session.uid)
                putString(KEY_ACTIVE_EMAIL, session.email)
                putString(KEY_ACTIVE_NAME, session.displayName)
            }
        }.apply()
        sessionState.value = session
    }

    fun signOutEmailSession(context: Context) {
        setActiveSession(context, null)
    }

    private fun loadAccountsArray(context: Context): JSONArray {
        AnshEatsWorkspaceSync.pullLatestAccountsIfNewer(context)
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ACCOUNTS, "[]") ?: "[]"
        return runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
    }

    private fun saveAccountsArray(context: Context, array: JSONArray) {
        val version = System.currentTimeMillis()
        val json = array.toString()
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_ACCOUNTS, json)
            .putLong("accounts_version", version)
            .apply()
        AnshEatsWorkspaceSync.pushAccountsAsync(context, json, version)
    }

    fun hasAnyRegisteredAccount(context: Context): Boolean = loadAccountsArray(context).length() > 0

    fun isAccountRegistered(context: Context, email: String): Boolean {
        val clean = email.trim().lowercase()
        val arr = loadAccountsArray(context)
        for (i in 0 until arr.length()) {
            if (arr.optJSONObject(i)?.optString("email") == clean) return true
        }
        return false
    }

    suspend fun sendOtpEmail(
        recipientEmail: String,
        appTitle: String,
        purpose: String = "signup",
        config: SmtpConfig = SmtpConfig()
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanEmail = recipientEmail.trim().lowercase()
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid email address"))
        }
        if (!config.isConfigured()) {
            return@withContext Result.failure(
                IllegalStateException("SMTP credentials not configured. Set SMTP_USERNAME and SMTP_PASSWORD in Secrets.")
            )
        }

        val otp = generateSixDigitOtp()
        val titleLabel = if (purpose == "reset") "Password Reset" else "Email Verification"
        val actionLabel = if (purpose == "reset") "reset your $appTitle password" else "complete your $appTitle account setup"
        try {
            sendViaSmtpSsl(
                config = config,
                toEmail = cleanEmail,
                subject = "$otp is your $appTitle verification OTP",
                htmlBody = """
                    <html><body style="font-family:sans-serif;padding:20px;color:#1E1416;">
                      <h2 style="color:#D92B3A;">$appTitle $titleLabel</h2>
                      <p>Use this 6-digit OTP to $actionLabel:</p>
                      <div style="font-size:32px;font-weight:bold;letter-spacing:6px;padding:14px 20px;background:#FFFBF8;border:1px solid #E2D5D3;border-radius:10px;display:inline-block;">
                        $otp
                      </div>
                      <p style="margin-top:16px;color:#6B5B5E;">This OTP expires in 10 minutes. Never share it with anyone.</p>
                    </body></html>
                """.trimIndent()
            )
            pendingOtps[cleanEmail] = PendingOtp(
                code = otp,
                expiresAtMs = System.currentTimeMillis() + 10 * 60_000L
            )
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(IllegalStateException("SMTP send failed: ${t.localizedMessage ?: "connection error"}"))
        }
    }

    fun verifyOtp(email: String, enteredCode: String): Result<Unit> {
        val cleanEmail = email.trim().lowercase()
        val entry = pendingOtps[cleanEmail]
            ?: return Result.failure(IllegalStateException("No active OTP found. Tap Send 6-Digit OTP first."))
        if (System.currentTimeMillis() > entry.expiresAtMs) {
            pendingOtps.remove(cleanEmail)
            return Result.failure(IllegalStateException("OTP expired. Please request a new 6-digit OTP."))
        }
        entry.attempts++
        if (entry.attempts > 5) {
            pendingOtps.remove(cleanEmail)
            return Result.failure(IllegalStateException("Too many wrong attempts. Request a new OTP."))
        }
        return if (entry.code == enteredCode.trim()) {
            pendingOtps.remove(cleanEmail)
            Result.success(Unit)
        } else {
            Result.failure(IllegalArgumentException("Incorrect 6-digit OTP"))
        }
    }

    fun createVerifiedAccount(
        context: Context,
        email: String,
        displayName: String,
        password: String
    ): Result<EmailSession> {
        val cleanEmail = email.trim().lowercase()
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            return Result.failure(IllegalArgumentException("Enter a valid email address"))
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("Password must be at least 6 characters"))
        }
        val uid = deterministicUidForEmail(cleanEmail)
        val name = displayName.trim().ifBlank { cleanEmail.substringBefore("@") }
        val hash = SecurityHashUtil.hashPassword(cleanEmail, password)

        val arr = loadAccountsArray(context)
        val next = JSONArray()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optString("email") != cleanEmail) {
                next.put(obj)
            }
        }
        next.put(
            JSONObject().apply {
                put("uid", uid)
                put("email", cleanEmail)
                put("displayName", name)
                put("passwordHash", hash)
            }
        )
        saveAccountsArray(context, next)

        val session = EmailSession(uid = uid, email = cleanEmail, displayName = name)
        setActiveSession(context, session)
        return Result.success(session)
    }

    fun loginWithEmailPassword(
        context: Context,
        email: String,
        password: String
    ): Result<EmailSession> {
        val cleanEmail = email.trim().lowercase()
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            return Result.failure(IllegalArgumentException("Enter a valid email address"))
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("Enter your password (at least 6 characters)"))
        }
        val arr = loadAccountsArray(context)
        var matchedObj: JSONObject? = null
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optString("email") == cleanEmail) {
                matchedObj = obj
                break
            }
        }
        if (matchedObj == null) {
            // Legacy single-account prefs compatibility
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (prefs.getString("verified_email", null) == cleanEmail &&
                prefs.getString("email_password_hash", null) == SecurityHashUtil.hashPassword(cleanEmail, password)
            ) {
                val name = cleanEmail.substringBefore("@")
                return createVerifiedAccount(context, cleanEmail, name, password)
            }
            return Result.failure(IllegalStateException("Account not found. Tap 'Create' to verify your email with OTP first."))
        }
        val expectedHash = SecurityHashUtil.hashPassword(cleanEmail, password)
        if (matchedObj.optString("passwordHash") != expectedHash) {
            return Result.failure(IllegalArgumentException("Incorrect password. Use Forgot Password? to reset via OTP."))
        }
        val session = EmailSession(
            uid = matchedObj.optString("uid").ifBlank { deterministicUidForEmail(cleanEmail) },
            email = cleanEmail,
            displayName = matchedObj.optString("displayName").ifBlank { cleanEmail.substringBefore("@") }
        )
        setActiveSession(context, session)
        return Result.success(session)
    }

    fun resetPasswordWithVerifiedEmail(
        context: Context,
        email: String,
        newPassword: String
    ): Result<EmailSession> {
        val cleanEmail = email.trim().lowercase()
        val arr = loadAccountsArray(context)
        var existingName = cleanEmail.substringBefore("@")
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optString("email") == cleanEmail) {
                existingName = obj.optString("displayName").ifBlank { existingName }
                break
            }
        }
        return createVerifiedAccount(context, cleanEmail, existingName, newPassword)
    }

    private fun sendViaSmtpSsl(
        config: SmtpConfig,
        toEmail: String,
        subject: String,
        htmlBody: String
    ) {
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        (factory.createSocket(config.host, config.port) as SSLSocket).use { socket ->
            socket.soTimeout = 15_000
            socket.startHandshake()
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))

            expectCode(reader, 220)
            sendCmd(writer, reader, "EHLO ansheats.app", 250)
            sendCmd(writer, reader, "AUTH LOGIN", 334)
            sendCmd(writer, reader, b64(config.username.trim()), 334)
            sendCmd(writer, reader, b64(config.password.trim()), 235)
            sendCmd(writer, reader, "MAIL FROM:<${config.username.trim()}>", 250)
            sendCmd(writer, reader, "RCPT TO:<$toEmail>", 250)
            sendCmd(writer, reader, "DATA", 354)

            val safeFromHeader = "${config.fromName} <${config.fromEmail}>"
            val payload = buildString {
                append("From: ").append(safeFromHeader).append("\r\n")
                append("Reply-To: ").append(config.fromEmail).append("\r\n")
                append("To: <").append(toEmail).append(">\r\n")
                append("Subject: ").append(subject).append("\r\n")
                append("MIME-Version: 1.0\r\n")
                append("Content-Type: text/html; charset=UTF-8\r\n")
                append("\r\n")
                append(htmlBody).append("\r\n")
                append(".\r\n")
            }
            writer.write(payload)
            writer.flush()
            expectCode(reader, 250)
            sendCmd(writer, reader, "QUIT", 221)
        }
    }

    private fun b64(text: String): String =
        Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    private fun sendCmd(writer: BufferedWriter, reader: BufferedReader, cmd: String, expected: Int) {
        writer.write(cmd)
        writer.write("\r\n")
        writer.flush()
        expectCode(reader, expected)
    }

    private fun expectCode(reader: BufferedReader, expected: Int) {
        val lines = mutableListOf<String>()
        while (true) {
            val line = reader.readLine() ?: throw IllegalStateException("SMTP server closed connection")
            lines.add(line)
            if (line.length >= 4 && line[3] == ' ') break
            if (line.length < 4) break
        }
        val last = lines.lastOrNull() ?: ""
        val code = last.take(3).toIntOrNull() ?: -1
        if (code != expected) {
            throw IllegalStateException("SMTP error ($code): $last")
        }
    }
}
