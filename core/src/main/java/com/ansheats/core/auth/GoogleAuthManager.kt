package com.ansheats.core.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.ansheats.core.R
import com.ansheats.core.data.AnshEatsRepository
import com.ansheats.core.data.FirebaseBootstrap
import com.ansheats.core.model.UserProfile
import com.ansheats.core.theme.AnshEmerald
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
        if (Firebase.auth.currentUser != null) {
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
            } catch (credErr: androidx.credentials.exceptions.GetCredentialException) {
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
                else -> {
                    runCatching { GoogleIdTokenCredential.createFrom(cred.data).idToken }.getOrNull()
                }
            }

            if (token.isNullOrBlank()) {
                onAuthError("Selected account did not return a Google ID token. Check SHA-1 & OAuth client in Firebase Console.")
                return@launch
            }

            withTimeout(20_000L) {
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
            }
            if (Firebase.auth.currentUser != null) {
                onStatusUpdate("Signed in! Opening workspace...")
                onAuthSuccess()
            } else {
                onAuthError("Firebase authentication returned null user. Check Firebase Console -> Authentication -> Google.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In cancelled: ${e.message}", e)
            onAuthCancelled(
                "Sign-in cancelled or blocked by Google Play Services for ${context.packageName}. " +
                    "If you selected an account and it didn't proceed, register ${context.packageName} with SHA-1 " +
                    "42:E6:7E:58:4F:5C:15:0D:56:B9:6E:11:D9:B3:0C:40:89:69:0D:00 in Firebase Console → Project Settings."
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
    onSignOutComplete: () -> Unit = {}
) {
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
        try {
            CredentialManager.create(context)
        } catch (t: Throwable) {
            Log.w("Auth", "CredentialManager unavailable: ${t.message}")
            null
        }
    }

    var authTab by remember { mutableIntStateOf(0) } // 0 = Google, 1 = Email 6-Digit OTP + Password
    var isLoading by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var autoSignInJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    // Email + 6-digit OTP + Password Signup State
    var emailStep by remember { mutableIntStateOf(1) } // 1 = Email, 2 = 6-digit OTP, 3 = Password, 4 = Done!
    var signupEmail by remember { mutableStateOf("") }
    var otpInput by remember { mutableStateOf("") }
    var signupPassword by remember { mutableStateOf("") }
    var signupConfirmPassword by remember { mutableStateOf("") }
    var emailBusy by remember { mutableStateOf(false) }
    var emailFeedback by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(webClientId) {
        if (!isLoading) {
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
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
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
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = heroImageRes),
                contentDescription = "$appTitle welcome artwork",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .clip(RoundedCornerShape(24.dp)),
                contentScale = ContentScale.Crop
            )
            Spacer(modifier = Modifier.height(16.dp))
            Image(
                painter = painterResource(id = R.drawable.ic_ansheats_logo),
                contentDescription = "$appTitle emblem",
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(16.dp))
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = appTitle,
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = appSubtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = authTab == 0,
                    onClick = { authTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2)
                ) {
                    Text("Google Sign-In")
                }
                SegmentedButton(
                    selected = authTab == 1,
                    onClick = { authTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2)
                ) {
                    Text("Email OTP Signup")
                }
            }
            Spacer(modifier = Modifier.height(14.dp))

            if (authTab == 0) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.VerifiedUser,
                                contentDescription = "Verified Google sign-in",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.size(10.dp))
                            Text(
                                text = "Secure Google Account Sign-In",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Sign in with your Google Account to sync orders, KYC verification, masked calling, and live GPS updates.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = {
                                autoSignInJob?.cancel()
                                errorMessage = null
                                statusText = null
                                isLoading = true
                                onGoogleSignInClicked(
                                    context = context,
                                    credentialManager = credentialManager,
                                    clientId = webClientId,
                                    onStatusUpdate = { statusText = it },
                                    onAuthSuccess = {
                                        isLoading = false
                                        onAuthSuccess()
                                    },
                                    onAuthError = { msg ->
                                        isLoading = false
                                        statusText = null
                                        errorMessage = msg
                                    },
                                    scope = scope,
                                    onAuthCancelled = { msg ->
                                        isLoading = false
                                        statusText = null
                                        errorMessage = msg
                                    }
                                )
                            },
                            enabled = !isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("google_sign_in_button")
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(statusText ?: "Signing in...", fontWeight = FontWeight.Bold)
                            } else {
                                Text("Sign in with Google", fontWeight = FontWeight.Bold)
                            }
                        }

                        errorMessage?.let { err ->
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = err,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (emailStep == 4) Icons.Filled.CheckCircle else Icons.Filled.MarkEmailRead,
                                contentDescription = "Email OTP Signup",
                                tint = if (emailStep == 4) AnshEmerald else MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.size(10.dp))
                            Text(
                                text = when (emailStep) {
                                    1 -> "Step 1/3: Enter Your Email"
                                    2 -> "Step 2/3: Enter 6-Digit Email OTP"
                                    3 -> "Step 3/3: Create Password"
                                    else -> "Email Verified & Password Set ✅"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        when (emailStep) {
                            1 -> {
                                OutlinedTextField(
                                    value = signupEmail,
                                    onValueChange = { signupEmail = it },
                                    label = { Text("Email Address") },
                                    leadingIcon = { Icon(Icons.Filled.Email, contentDescription = "Email") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("email_signup_input")
                                )
                                Button(
                                    onClick = {
                                        emailFeedback = null
                                        emailBusy = true
                                        scope.launch {
                                            val res = EmailOtpManager.sendOtpEmail(signupEmail, appTitle)
                                            emailBusy = false
                                            res.onSuccess {
                                                emailStep = 2
                                                emailFeedback = "6-digit OTP sent to ${signupEmail.trim()} from AnshEats."
                                            }.onFailure {
                                                emailFeedback = it.localizedMessage ?: "Failed to send OTP"
                                            }
                                        }
                                    },
                                    enabled = !emailBusy,
                                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("send_email_otp_btn")
                                ) {
                                    if (emailBusy) {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Sending 6-Digit OTP...")
                                    } else {
                                        Text("Send 6-Digit OTP")
                                    }
                                }
                            }

                            2 -> {
                                Text(
                                    text = "Enter the 6-digit code sent to ${signupEmail.trim()}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedTextField(
                                    value = otpInput,
                                    onValueChange = { if (it.length <= 6) otpInput = it.filter { ch -> ch.isDigit() } },
                                    label = { Text("6-Digit OTP") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("email_otp_code_input")
                                )
                                Button(
                                    onClick = {
                                        emailFeedback = null
                                        EmailOtpManager.verifyOtp(signupEmail, otpInput)
                                            .onSuccess {
                                                emailStep = 3
                                                emailFeedback = "OTP verified! Now set your password."
                                            }
                                            .onFailure {
                                                emailFeedback = it.localizedMessage ?: "Invalid OTP"
                                            }
                                    },
                                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("verify_email_otp_btn")
                                ) {
                                    Text("Verify 6-Digit OTP")
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    TextButton(onClick = { emailStep = 1; emailFeedback = null }) { Text("Change Email") }
                                    TextButton(
                                        onClick = {
                                            emailBusy = true
                                            scope.launch {
                                                val res = EmailOtpManager.sendOtpEmail(signupEmail, appTitle)
                                                emailBusy = false
                                                res.onSuccess { emailFeedback = "New 6-digit OTP sent!" }
                                                    .onFailure { emailFeedback = it.localizedMessage ?: "Resend failed" }
                                            }
                                        },
                                        enabled = !emailBusy
                                    ) { Text("Resend OTP") }
                                }
                            }

                            3 -> {
                                OutlinedTextField(
                                    value = signupPassword,
                                    onValueChange = { signupPassword = it },
                                    label = { Text("Create Password (min 6 chars)") },
                                    leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = "Password") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("email_signup_password")
                                )
                                OutlinedTextField(
                                    value = signupConfirmPassword,
                                    onValueChange = { signupConfirmPassword = it },
                                    label = { Text("Confirm Password") },
                                    leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = "Confirm password") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        emailFeedback = null
                                        if (signupPassword != signupConfirmPassword) {
                                            emailFeedback = "Passwords do not match"
                                            return@Button
                                        }
                                        EmailOtpManager.saveVerifiedEmailAccount(context, signupEmail, signupPassword)
                                            .onSuccess {
                                                emailStep = 4
                                                emailFeedback = "Done ✅ Email ${signupEmail.trim()} & Password verified!"
                                            }
                                            .onFailure {
                                                emailFeedback = it.localizedMessage ?: "Failed to save password"
                                            }
                                    },
                                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("email_signup_done_btn")
                                ) {
                                    Text("Save Password & Done ✅")
                                }
                            }

                            else -> {
                                Surface(
                                    color = AnshEmerald.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Email (${signupEmail.trim()}) and Password verified ✅\nTap below to authorize your Google Cloud session and enter $appTitle.",
                                        color = AnshEmerald,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                                Button(
                                    onClick = {
                                        autoSignInJob?.cancel()
                                        errorMessage = null
                                        isLoading = true
                                        onGoogleSignInClicked(
                                            context = context,
                                            credentialManager = credentialManager,
                                            clientId = webClientId,
                                            onStatusUpdate = { statusText = it },
                                            onAuthSuccess = {
                                                isLoading = false
                                                onAuthSuccess()
                                            },
                                            onAuthError = { msg ->
                                                isLoading = false
                                                emailFeedback = msg
                                            },
                                            scope = scope,
                                            onAuthCancelled = { msg ->
                                                isLoading = false
                                                emailFeedback = msg
                                            }
                                        )
                                    },
                                    enabled = !isLoading,
                                    modifier = Modifier.fillMaxWidth().height(52.dp)
                                ) {
                                    if (isLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Text(statusText ?: "Entering $appTitle...")
                                    } else {
                                        Text("Continue to $appTitle ✅", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        emailFeedback?.let { msg ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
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
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = if (isAlreadyConfigured) {
                    "Enter your registered mobile number and account password to unlock your $appTitle workspace."
                } else {
                    "Bind your mobile number and create an account password for $appTitle access and masked call routing."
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
                Text("Switch Google Account")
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
            FirebaseBootstrap.readStringRes(context, "firestore_database_id", "")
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
                    FirebaseBootstrap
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
