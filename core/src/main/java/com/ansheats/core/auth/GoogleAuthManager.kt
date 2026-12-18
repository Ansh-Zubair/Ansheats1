package com.ansheats.core.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.ansheats.core.R
import com.ansheats.core.data.AnshEatsRepository
import com.ansheats.core.model.UserProfile
import com.ansheats.core.theme.AnshEmerald
import com.ansheats.core.theme.MonoFontFamily
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager?,
    clientId: String,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (credentialManager == null || clientId.isBlank()) {
        onUnauthenticated()
        return
    }
    try {
        if (Firebase.auth.currentUser != null || EmailOtpManager.getActiveSession(context) != null) {
            onAuthSuccess()
            return
        }
    } catch (_: Throwable) {
        onUnauthenticated()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val googleIdOption = try {
        GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
    } catch (_: Throwable) {
        onUnauthenticated()
        return
    }
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = withTimeout(10_000L) {
                credentialManager.getCredential(activity, request).credential
            }
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                withTimeout(15_000L) {
                    Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                }
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager?,
    clientId: String,
    onStatusUpdate: (String) -> Unit = {},
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: (String) -> Unit = {}
) {
    val activity = context.findActivity() ?: run {
        onAuthError("Unable to launch Google Sign-In without an Activity context")
        return
    }
    if (credentialManager == null) {
        onAuthError("Google Credential Manager is unavailable on this device. Update Google Play Services.")
        return
    }
    if (clientId.isBlank()) {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
        return
    }

    scope.launch {
        try {
            onStatusUpdate("Opening Google account selector...")
            val cred = try {
                val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
                val req = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()
                credentialManager.getCredential(activity, req).credential
            } catch (cancelled: GetCredentialCancellationException) {
                throw cancelled
            } catch (credErr: GetCredentialException) {
                Log.w("Auth", "GetSignInWithGoogleOption failed (${credErr.javaClass.simpleName}), falling back to GetGoogleIdOption", credErr)
                val fallbackOpt = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(clientId)
                    .setAutoSelectEnabled(false)
                    .build()
                val fallbackReq = GetCredentialRequest.Builder().addCredentialOption(fallbackOpt).build()
                credentialManager.getCredential(activity, fallbackReq).credential
            }

            onStatusUpdate("Verifying Google token with Firebase...")
            val token = when {
                cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL ->
                    GoogleIdTokenCredential.createFrom(cred.data).idToken
                else -> runCatching { GoogleIdTokenCredential.createFrom(cred.data).idToken }.getOrNull()
            }

            if (token.isNullOrBlank()) {
                onAuthError("Selected account did not return a Google ID token. Check SHA-1 & OAuth consent screen in Google Cloud.")
                return@launch
            }

            withTimeout(20_000L) {
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
            }
            if (Firebase.auth.currentUser != null) {
                onStatusUpdate("Signed in! Opening workspace...")
                onAuthSuccess()
            } else {
                onAuthError("Firebase authentication returned null user. Enable Google Sign-In in Firebase Console -> Authentication.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In cancelled: ${e.message}", e)
            onAuthCancelled(
                "Google Sign-In cancelled or blocked for ${context.packageName}. " +
                    "Tap 'Setup Guide' below if your Gmail isn't a Test User or package SHA-1 isn't published yet — or use Login / Create with Email!"
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.e("Auth", "Google Sign-In failed", e)
            val raw = e.localizedMessage ?: e.javaClass.simpleName
            val friendly = when {
                raw.contains("10") || raw.contains("DEVELOPER_ERROR", ignoreCase = true) || raw.contains("28444") ->
                    "OAuth / SHA-1 mismatch for ${context.packageName}. Add SHA-1 42:E6:7E:58:4F:5C:15:0D:56:B9:6E:11:D9:B3:0C:40:89:69:0D:00 for ${context.packageName} in Firebase Console."
                raw.contains("16") ->
                    "Google Play Services could not fetch token ($raw). Check internet connection and try again."
                raw.contains("Timed out", ignoreCase = true) ->
                    "Sign-in timed out contacting Firebase. Check internet connection and retry."
                else -> raw
            }
            onAuthError(friendly)
        }
    }
}

fun signOut(
    credentialManager: CredentialManager?,
    scope: CoroutineScope,
    context: Context? = null,
    onSignOutComplete: () -> Unit = {}
) {
    if (context != null) {
        EmailOtpManager.signOutEmailSession(context)
    }
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager?.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                try {
                    Firebase.auth.signOut()
                } catch (_: Throwable) {
                }
                onSignOutComplete()
            }
        }
    }
}

@Composable
fun AnshEatsAuthScreen(
    appTitle: String,
    appSubtitle: String,
    heroImageRes: Int,
    webClientId: String,
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }

    // 0 = Login Account, 1 = Create Account (Email + 6-Digit OTP + Password), 2 = Google Sign-In ONLY
    var authTab by remember { mutableIntStateOf(if (EmailOtpManager.hasAnyRegisteredAccount(context)) 0 else 1) }
    var isGoogleLoading by remember { mutableStateOf(false) }
    var googleStatus by remember { mutableStateOf<String?>(null) }
    var googleError by remember { mutableStateOf<String?>(null) }
    var showGoogleSetupGuide by remember { mutableStateOf(false) }
    var autoSignInJob by remember { mutableStateOf<Job?>(null) }

    // Login Account State
    var loginEmail by remember { mutableStateOf("") }
    var loginPassword by remember { mutableStateOf("") }
    var loginPasswordVisible by remember { mutableStateOf(false) }
    var loginBusy by remember { mutableStateOf(false) }
    var loginFeedback by remember { mutableStateOf<String?>(null) }
    var loginError by remember { mutableStateOf<String?>(null) }
    // Forgot Password Subflow inside Login Tab
    var forgotMode by remember { mutableStateOf(false) }
    var forgotStep by remember { mutableIntStateOf(1) } // 1 = Email, 2 = 6-digit OTP, 3 = New Password
    var forgotOtp by remember { mutableStateOf("") }
    var forgotNewPassword by remember { mutableStateOf("") }

    // Create Account State (Email + 6-Digit OTP + Password — NO Google Authorize!)
    var createStep by remember { mutableIntStateOf(1) } // 1 = Name+Email, 2 = 6-digit OTP, 3 = Password
    var createName by remember { mutableStateOf("") }
    var createEmail by remember { mutableStateOf("") }
    var createOtp by remember { mutableStateOf("") }
    var createPassword by remember { mutableStateOf("") }
    var createConfirmPassword by remember { mutableStateOf("") }
    var createPasswordVisible by remember { mutableStateOf(false) }
    var createBusy by remember { mutableStateOf(false) }
    var createFeedback by remember { mutableStateOf<String?>(null) }
    var createError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(webClientId) {
        if (!isGoogleLoading) {
            autoSignInJob = scope.launch {
                attemptAutoSignIn(
                    context = context,
                    credentialManager = credentialManager,
                    clientId = webClientId,
                    onAuthSuccess = onAuthSuccess,
                    onUnauthenticated = {},
                    scope = this
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = heroImageRes),
                contentDescription = "$appTitle welcome artwork",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp)
                    .clip(RoundedCornerShape(24.dp)),
                contentScale = ContentScale.Crop
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_ansheats_logo),
                    contentDescription = "$appTitle emblem",
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = appTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = appSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.height(18.dp))

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = authTab == 0,
                    onClick = { authTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 3)
                ) {
                    Text("Login", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                SegmentedButton(
                    selected = authTab == 1,
                    onClick = { authTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 3)
                ) {
                    Text("Create", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                SegmentedButton(
                    selected = authTab == 2,
                    onClick = { authTab = 2 },
                    shape = SegmentedButtonDefaults.itemShape(2, 3)
                ) {
                    Text("Google", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(modifier = Modifier.height(14.dp))

            when (authTab) {
                // TAB 0: LOGIN ACCOUNT (Email + Password + Forgot Password via 6-Digit OTP)
                0 -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (!forgotMode) {
                                Text(
                                    text = "Login to $appTitle",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Enter your registered email and password.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedTextField(
                                    value = loginEmail,
                                    onValueChange = { loginEmail = it; loginError = null },
                                    label = { Text("Email Address") },
                                    leadingIcon = { Icon(Icons.Filled.Email, contentDescription = "Email") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("login_email_input")
                                )
                                OutlinedTextField(
                                    value = loginPassword,
                                    onValueChange = { loginPassword = it; loginError = null },
                                    label = { Text("Password") },
                                    leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = "Password") },
                                    trailingIcon = {
                                        IconButton(onClick = { loginPasswordVisible = !loginPasswordVisible }) {
                                            Icon(
                                                imageVector = if (loginPasswordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                contentDescription = "Toggle password visibility"
                                            )
                                        }
                                    },
                                    visualTransformation = if (loginPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("login_password_input")
                                )
                                Button(
                                    onClick = {
                                        loginError = null
                                        loginFeedback = null
                                        loginBusy = true
                                        EmailOtpManager.loginWithEmailPassword(context, loginEmail, loginPassword)
                                            .onSuccess {
                                                loginBusy = false
                                                onAuthSuccess()
                                            }
                                            .onFailure {
                                                loginBusy = false
                                                loginError = it.localizedMessage ?: "Login failed"
                                            }
                                    },
                                    enabled = !loginBusy,
                                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("login_submit_button")
                                ) {
                                    Text("Login Account", fontWeight = FontWeight.Bold)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    TextButton(onClick = {
                                        forgotMode = true
                                        forgotStep = 1
                                        loginError = null
                                        loginFeedback = null
                                    }) {
                                        Text("Forgot Password?")
                                    }
                                    TextButton(onClick = {
                                        createEmail = loginEmail
                                        authTab = 1
                                    }) {
                                        Text("Create Account →")
                                    }
                                }
                            } else {
                                Text(
                                    text = "Reset Password via 6-Digit OTP",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                when (forgotStep) {
                                    1 -> {
                                        OutlinedTextField(
                                            value = loginEmail,
                                            onValueChange = { loginEmail = it; loginError = null },
                                            label = { Text("Registered Email") },
                                            leadingIcon = { Icon(Icons.Filled.Email, contentDescription = "Email") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Button(
                                            onClick = {
                                                loginError = null
                                                loginBusy = true
                                                scope.launch {
                                                    val res = EmailOtpManager.sendOtpEmail(loginEmail, appTitle, purpose = "reset")
                                                    loginBusy = false
                                                    res.onSuccess {
                                                        forgotStep = 2
                                                        loginFeedback = "6-digit reset OTP sent to ${loginEmail.trim()}."
                                                    }.onFailure {
                                                        loginError = it.localizedMessage ?: "Failed to send OTP"
                                                    }
                                                }
                                            },
                                            enabled = !loginBusy,
                                            modifier = Modifier.fillMaxWidth().height(50.dp)
                                        ) {
                                            if (loginBusy) {
                                                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                                                Spacer(Modifier.width(8.dp))
                                                Text("Sending OTP...")
                                            } else {
                                                Text("Send 6-Digit Reset OTP")
                                            }
                                        }
                                    }

                                    2 -> {
                                        OutlinedTextField(
                                            value = forgotOtp,
                                            onValueChange = { if (it.length <= 6) forgotOtp = it.filter(Char::isDigit) },
                                            label = { Text("6-Digit OTP") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Button(
                                            onClick = {
                                                loginError = null
                                                EmailOtpManager.verifyOtp(loginEmail, forgotOtp)
                                                    .onSuccess {
                                                        forgotStep = 3
                                                        loginFeedback = "OTP verified! Enter your new password."
                                                    }
                                                    .onFailure {
                                                        loginError = it.localizedMessage ?: "Invalid OTP"
                                                    }
                                            },
                                            modifier = Modifier.fillMaxWidth().height(50.dp)
                                        ) {
                                            Text("Verify 6-Digit OTP")
                                        }
                                    }

                                    else -> {
                                        OutlinedTextField(
                                            value = forgotNewPassword,
                                            onValueChange = { forgotNewPassword = it },
                                            label = { Text("New Password (min 6 chars)") },
                                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = "New password") },
                                            visualTransformation = PasswordVisualTransformation(),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Button(
                                            onClick = {
                                                loginError = null
                                                EmailOtpManager.resetPasswordWithVerifiedEmail(context, loginEmail, forgotNewPassword)
                                                    .onSuccess {
                                                        forgotMode = false
                                                        onAuthSuccess()
                                                    }
                                                    .onFailure {
                                                        loginError = it.localizedMessage ?: "Reset failed"
                                                    }
                                            },
                                            modifier = Modifier.fillMaxWidth().height(50.dp)
                                        ) {
                                            Text("Save New Password & Login ✅", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                TextButton(onClick = { forgotMode = false; loginError = null; loginFeedback = null }) {
                                    Text("← Back to Login")
                                }
                            }

                            loginFeedback?.let { msg ->
                                Surface(color = AnshEmerald.copy(alpha = 0.14f), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(msg, color = AnshEmerald, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                                }
                            }
                            loginError?.let { err ->
                                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(err, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                                }
                            }
                        }
                    }
                }

                // TAB 1: CREATE ACCOUNT (Email + 6-Digit OTP + Password -> Done ✅, NO Google Popup!)
                1 -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.MarkEmailRead,
                                    contentDescription = "Create Email Account",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.size(10.dp))
                                Column {
                                    Text(
                                        text = when (createStep) {
                                            1 -> "Step 1/3 • Create Account"
                                            2 -> "Step 2/3 • Verify 6-Digit OTP"
                                            else -> "Step 3/3 • Set Password"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Syncs across Customer, Partner, Delivery & Admin — no Google popup!",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            LinearProgressIndicator(
                                progress = { createStep / 3f },
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
                            )

                            when (createStep) {
                                1 -> {
                                    OutlinedTextField(
                                        value = createName,
                                        onValueChange = { createName = it },
                                        label = { Text("Full Name") },
                                        leadingIcon = { Icon(Icons.Filled.Person, contentDescription = "Name") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("create_name_input")
                                    )
                                    OutlinedTextField(
                                        value = createEmail,
                                        onValueChange = { createEmail = it; createError = null },
                                        label = { Text("Email Address") },
                                        leadingIcon = { Icon(Icons.Filled.Email, contentDescription = "Email") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("email_signup_input")
                                    )
                                    Button(
                                        onClick = {
                                            createError = null
                                            createFeedback = null
                                            createBusy = true
                                            scope.launch {
                                                val res = EmailOtpManager.sendOtpEmail(createEmail, appTitle, purpose = "signup")
                                                createBusy = false
                                                res.onSuccess {
                                                    createStep = 2
                                                    createFeedback = "6-digit OTP sent to ${createEmail.trim()} from AnshEats."
                                                }.onFailure {
                                                    createError = it.localizedMessage ?: "Failed to send OTP"
                                                }
                                            }
                                        },
                                        enabled = !createBusy,
                                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("send_email_otp_btn")
                                    ) {
                                        if (createBusy) {
                                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                                            Spacer(Modifier.width(8.dp))
                                            Text("Sending 6-Digit OTP...")
                                        } else {
                                            Text("Send 6-Digit OTP", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                2 -> {
                                    Text(
                                        text = "Enter the 6-digit OTP sent to ${createEmail.trim()}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedTextField(
                                        value = createOtp,
                                        onValueChange = { if (it.length <= 6) createOtp = it.filter(Char::isDigit); createError = null },
                                        label = { Text("6-Digit OTP") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("email_otp_code_input")
                                    )
                                    Button(
                                        onClick = {
                                            createError = null
                                            EmailOtpManager.verifyOtp(createEmail, createOtp)
                                                .onSuccess {
                                                    createStep = 3
                                                    createFeedback = "OTP verified! Set your password to finish."
                                                }
                                                .onFailure {
                                                    createError = it.localizedMessage ?: "Invalid OTP"
                                                }
                                        },
                                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("verify_email_otp_btn")
                                    ) {
                                        Text("Verify 6-Digit OTP", fontWeight = FontWeight.Bold)
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        TextButton(onClick = { createStep = 1; createError = null; createFeedback = null }) {
                                            Text("Change Email")
                                        }
                                        TextButton(
                                            onClick = {
                                                createBusy = true
                                                createError = null
                                                scope.launch {
                                                    val res = EmailOtpManager.sendOtpEmail(createEmail, appTitle, purpose = "signup")
                                                    createBusy = false
                                                    res.onSuccess { createFeedback = "Fresh 6-digit OTP sent!" }
                                                        .onFailure { createError = it.localizedMessage ?: "Resend failed" }
                                                }
                                            },
                                            enabled = !createBusy
                                        ) { Text("Resend OTP") }
                                    }
                                }

                                else -> {
                                    Surface(
                                        color = AnshEmerald.copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Email Verified: ${createEmail.trim()} ✅",
                                            color = AnshEmerald,
                                            fontWeight = FontWeight.SemiBold,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                    OutlinedTextField(
                                        value = createPassword,
                                        onValueChange = { createPassword = it; createError = null },
                                        label = { Text("Create Password (min 6 chars)") },
                                        leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = "Password") },
                                        trailingIcon = {
                                            IconButton(onClick = { createPasswordVisible = !createPasswordVisible }) {
                                                Icon(
                                                    imageVector = if (createPasswordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                    contentDescription = "Toggle password"
                                                )
                                            }
                                        },
                                        visualTransformation = if (createPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("email_signup_password")
                                    )
                                    OutlinedTextField(
                                        value = createConfirmPassword,
                                        onValueChange = { createConfirmPassword = it; createError = null },
                                        label = { Text("Confirm Password") },
                                        leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = "Confirm password") },
                                        visualTransformation = if (createPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(
                                        onClick = {
                                            createError = null
                                            if (createPassword != createConfirmPassword) {
                                                createError = "Passwords do not match"
                                                return@Button
                                            }
                                            EmailOtpManager.createVerifiedAccount(
                                                context = context,
                                                email = createEmail,
                                                displayName = createName,
                                                password = createPassword
                                            ).onSuccess {
                                                onAuthSuccess()
                                            }.onFailure {
                                                createError = it.localizedMessage ?: "Failed to create account"
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("email_signup_done_btn")
                                    ) {
                                        Text("Create Account & Done ✅", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            createFeedback?.let { msg ->
                                Surface(color = AnshEmerald.copy(alpha = 0.14f), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(msg, color = AnshEmerald, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                                }
                            }
                            createError?.let { err ->
                                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(err, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                                }
                            }
                        }
                    }
                }

                // TAB 2: GOOGLE SIGN-IN ONLY
                else -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.VerifiedUser,
                                    contentDescription = "Google Sign-In Only",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.size(10.dp))
                                Text(
                                    text = "Google Cloud Sign-In",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "Use your Google Account for instant multi-device Cloud Firestore sync across Customer, Partner, Delivery & Admin.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = {
                                    autoSignInJob?.cancel()
                                    googleError = null
                                    googleStatus = null
                                    isGoogleLoading = true
                                    onGoogleSignInClicked(
                                        context = context,
                                        credentialManager = credentialManager,
                                        clientId = webClientId,
                                        onStatusUpdate = { googleStatus = it },
                                        onAuthSuccess = {
                                            isGoogleLoading = false
                                            onAuthSuccess()
                                        },
                                        onAuthError = { msg ->
                                            isGoogleLoading = false
                                            googleStatus = null
                                            googleError = msg
                                        },
                                        scope = scope,
                                        onAuthCancelled = { msg ->
                                            isGoogleLoading = false
                                            googleStatus = null
                                            googleError = msg
                                        }
                                    )
                                },
                                enabled = !isGoogleLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("google_sign_in_button")
                            ) {
                                if (isGoogleLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(googleStatus ?: "Signing in...", fontWeight = FontWeight.Bold)
                                } else {
                                    Text("Sign in with Google", fontWeight = FontWeight.Bold)
                                }
                            }

                            googleError?.let { err ->
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = err,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Button(
                                            onClick = { authTab = 1 },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Use Create Email (6-Digit OTP) Instead →", fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = { authTab = 0 },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Login with Email & Password →")
                                        }
                                    }
                                }
                            }

                            TextButton(
                                onClick = { showGoogleSetupGuide = !showGoogleSetupGuide },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Firebase & All-4-Apps Setup Guide")
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = if (showGoogleSetupGuide) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = "Toggle setup guide"
                                )
                            }

                            AnimatedVisibility(visible = showGoogleSetupGuide) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "1. Google Cloud Console → OAuth Consent Screen: Add your Gmail under Test Users OR click 'Publish App' so any Gmail works.",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Text(
                                            text = "2. Firebase Console (com-ansheats-c1ba8) → Add all 4 packages with this SHA-1:\n• com.ansheats (Customer)\n• com.ansheats.partner (Partner)\n• com.ansheats.delivery (Delivery)\n• com.ansheatsadmin (Admin)",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Text(
                                            text = "SHA-1: 42:E6:7E:58:4F:5C:15:0D:56:B9:6E:11:D9:B3:0C:40:89:69:0D:00",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = MonoFontFamily
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PhonePasswordSecurityScreen(
    appTitle: String,
    profile: UserProfile,
    repository: AnshEatsRepository,
    onVerified: () -> Unit,
    onSignOut: () -> Unit
) {
    val isAlreadyConfigured = profile.phone.isNotBlank() && profile.passwordHash.isNotBlank()
    var phone by remember(profile.phone) { mutableStateOf(profile.phone.ifBlank { "+91" }) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = if (isAlreadyConfigured) "$appTitle • Phone & Password Lock" else "$appTitle • Link Phone & Password",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (isAlreadyConfigured) {
                    "Enter your registered mobile number and account password to unlock your $appTitle workspace."
                } else {
                    "Bind your mobile number and create a workspace PIN/password for $appTitle access and masked call routing."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Phone Number (+91...)") },
                leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = "Phone number") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("phone_input")
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Account Password (min 6 chars)") },
                leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = "Password") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("password_input")
            )

            if (!isAlreadyConfigured) {
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = { Text("Confirm Password") },
                    leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = "Confirm password") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            errorMsg?.let { msg ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Button(
                onClick = {
                    errorMsg = null
                    if (phone.trim().length < 10) {
                        errorMsg = "Please enter a valid 10-digit phone number"
                        return@Button
                    }
                    if (password.length < 6) {
                        errorMsg = "Password must be at least 6 characters"
                        return@Button
                    }
                    if (!isAlreadyConfigured && password != confirmPassword) {
                        errorMsg = "Passwords do not match"
                        return@Button
                    }
                    loading = true
                    scope.launch {
                        val res = if (isAlreadyConfigured) {
                            repository.verifyPhoneAndPassword(phone, password).map { ok ->
                                if (!ok) throw IllegalArgumentException("Incorrect phone number or password")
                            }
                        } else {
                            repository.savePhoneAndPassword(phone, password)
                        }
                        loading = false
                        res.onSuccess { onVerified() }
                            .onFailure { errorMsg = it.localizedMessage ?: "Verification failed" }
                    }
                },
                enabled = !loading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("phone_password_submit")
            ) {
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Text(if (isAlreadyConfigured) "Verify & Continue" else "Save Phone & Password")
                }
            }

            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Switch Account")
            }
        }
    }
}

@Composable
fun FirebaseSetupPendingScreen(
    appTitle: String,
    heroImageRes: Int,
    onConfigured: () -> Unit
) {
    val context = LocalContext.current
    var jsonInput by remember { mutableStateOf("") }
    var dbIdInput by remember {
        mutableStateOf(
            com.ansheats.core.data.FirebaseBootstrap.readStringRes(context, "firestore_database_id", "")
        )
    }
    var error by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = heroImageRes),
                contentDescription = appTitle,
                modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(20.dp)),
                contentScale = ContentScale.Crop
            )
            Text(appTitle, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "This APK was compiled without app/google-services.json. Either install the pre-configured APK from AI Studio's src/ folder, or paste your Firebase google-services.json below to activate immediately.",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(14.dp)
                )
            }
            OutlinedTextField(
                value = dbIdInput,
                onValueChange = { dbIdInput = it },
                label = { Text("Firestore Database ID (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = jsonInput,
                onValueChange = { jsonInput = it },
                label = { Text("Paste google-services.json") },
                minLines = 4,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth()
            )
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Button(
                onClick = {
                    error = null
                    com.ansheats.core.data.FirebaseBootstrap
                        .saveRuntimeConfigFromJson(context, jsonInput, dbIdInput)
                        .onSuccess { onConfigured() }
                        .onFailure { error = it.localizedMessage ?: "Invalid JSON" }
                },
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Text("Activate Firebase & Launch $appTitle")
            }
        }
    }
}
