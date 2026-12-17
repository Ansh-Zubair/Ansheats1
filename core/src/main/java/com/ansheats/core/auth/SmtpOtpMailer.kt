package com.ansheats.core.auth

import android.content.Context
import android.util.Base64
import com.ansheats.core.BuildConfig
import com.ansheats.core.data.SecurityHashUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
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

object EmailOtpManager {
    private data class PendingOtp(
        val code: String,
        val expiresAtMs: Long,
        var attempts: Int = 0
    )

    private val pendingOtps = ConcurrentHashMap<String, PendingOtp>()
    private val random = SecureRandom()
    private const val PREFS = "ansheats_email_auth"

    fun generateSixDigitOtp(): String {
        val code = 100000 + random.nextInt(900000)
        return code.toString()
    }

    suspend fun sendOtpEmail(
        recipientEmail: String,
        appTitle: String,
        config: SmtpConfig = SmtpConfig()
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanEmail = recipientEmail.trim().lowercase()
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid email address"))
        }
        if (!config.isConfigured()) {
            return@withContext Result.failure(
                IllegalStateException("SMTP credentials not configured. Set SMTP_USERNAME and SMTP_PASSWORD in AI Studio Secrets.")
            )
        }

        val otp = generateSixDigitOtp()
        try {
            sendViaSmtpSsl(
                config = config,
                toEmail = cleanEmail,
                subject = "$otp is your $appTitle verification OTP",
                htmlBody = """
                    <html><body style="font-family:sans-serif;padding:20px;color:#1E1416;">
                      <h2 style="color:#D92B3A;">$appTitle Email Verification</h2>
                      <p>Use this 6-digit OTP to complete your $appTitle email signup:</p>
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
            ?: return Result.failure(IllegalStateException("No active OTP found. Tap Send OTP first."))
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

    fun saveVerifiedEmailAccount(context: Context, email: String, password: String): Result<Unit> {
        val cleanEmail = email.trim().lowercase()
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("Password must be at least 6 characters"))
        }
        val hash = SecurityHashUtil.hashPassword(cleanEmail, password)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("verified_email", cleanEmail)
            .putString("email_password_hash", hash)
            .putBoolean("email_otp_verified", true)
            .apply()
        return Result.success(Unit)
    }

    fun getVerifiedEmail(context: Context): String? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return if (prefs.getBoolean("email_otp_verified", false)) {
            prefs.getString("verified_email", null)
        } else null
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
