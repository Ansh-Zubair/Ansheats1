package com.ansheats.core.calls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.ansheats.core.data.OperationType
import com.ansheats.core.data.handleFirestoreError
import com.ansheats.core.model.CallAnalytics
import com.ansheats.core.model.CallSession
import com.ansheats.core.model.PricingAndGeoCalculator
import com.ansheats.core.theme.AnshEmerald
import com.ansheats.core.theme.MonoFontFamily
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.io.File
import java.util.UUID

class WebRtcCallController(
    private val context: Context,
    private val db: FirebaseFirestore
) {
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var localAudioTrack: AudioTrack? = null
    private var recorder: MediaRecorder? = null
    private var activeRecordingFile: String = ""

    private fun ensureFactory() {
        if (factory != null) return
        try {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                    .createInitializationOptions()
            )
            factory = PeerConnectionFactory.builder().createPeerConnectionFactory()
        } catch (t: Throwable) {
            Log.w("WebRTC", "PeerConnectionFactory init warning: ${t.message}")
        }
    }

    fun startLocalRecording(sessionId: String): String {
        val dir = File(context.filesDir, "call_recordings").apply { mkdirs() }
        val file = File(dir, "call_$sessionId.m4a")
        return try {
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(96000)
            r.setOutputFile(file.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            activeRecordingFile = file.name
            file.name
        } catch (e: Exception) {
            Log.w("WebRTC", "Audio recording unavailable: ${e.message}")
            ""
        }
    }

    fun stopLocalRecording(): String {
        val fileName = activeRecordingFile
        try {
            recorder?.apply {
                stop()
                release()
            }
        } catch (_: Exception) {
        } finally {
            recorder = null
            activeRecordingFile = ""
        }
        return fileName
    }

    fun startWebRtcOffer(
        sessionId: String,
        onIceCandidateReady: (String) -> Unit,
        onOfferCreated: (String) -> Unit
    ) {
        ensureFactory()
        val f = factory ?: return
        val iceServers = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
        )
        val pc = f.createPeerConnection(
            PeerConnection.RTCConfiguration(iceServers),
            object : PeerConnection.Observer {
                override fun onIceCandidate(candidate: IceCandidate?) {
                    candidate?.let {
                        onIceCandidateReady("${it.sdpMid}|${it.sdpMLineIndex}|${it.sdp}")
                    }
                }
                override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
                override fun onIceConnectionChange(p0: PeerConnection.IceConnectionState?) {}
                override fun onIceConnectionReceivingChange(p0: Boolean) {}
                override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
                override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
                override fun onAddStream(p0: MediaStream?) {}
                override fun onRemoveStream(p0: MediaStream?) {}
                override fun onDataChannel(p0: DataChannel?) {}
                override fun onRenegotiationNeeded() {}
                override fun onAddTrack(p0: RtpReceiver?, p1: Array<out MediaStream>?) {}
            }
        )
        peerConnection = pc
        val audioSource = f.createAudioSource(MediaConstraints())
        localAudioTrack = f.createAudioTrack("ARDAMSa0", audioSource)
        pc?.addTrack(localAudioTrack)
        pc?.createOffer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc != null) {
                    pc.setLocalDescription(simpleSdpObserver(), desc)
                    onOfferCreated(desc.description)
                }
            }
            override fun onSetSuccess() {}
            override fun onCreateFailure(p0: String?) {}
            override fun onSetFailure(p0: String?) {}
        }, MediaConstraints())
    }

    fun answerWebRtcOffer(
        offerSdp: String,
        onIceCandidateReady: (String) -> Unit,
        onAnswerCreated: (String) -> Unit
    ) {
        ensureFactory()
        val f = factory ?: return
        val iceServers = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
        )
        val pc = f.createPeerConnection(
            PeerConnection.RTCConfiguration(iceServers),
            object : PeerConnection.Observer {
                override fun onIceCandidate(candidate: IceCandidate?) {
                    candidate?.let {
                        onIceCandidateReady("${it.sdpMid}|${it.sdpMLineIndex}|${it.sdp}")
                    }
                }
                override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
                override fun onIceConnectionChange(p0: PeerConnection.IceConnectionState?) {}
                override fun onIceConnectionReceivingChange(p0: Boolean) {}
                override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
                override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
                override fun onAddStream(p0: MediaStream?) {}
                override fun onRemoveStream(p0: MediaStream?) {}
                override fun onDataChannel(p0: DataChannel?) {}
                override fun onRenegotiationNeeded() {}
                override fun onAddTrack(p0: RtpReceiver?, p1: Array<out MediaStream>?) {}
            }
        )
        peerConnection = pc
        val audioSource = f.createAudioSource(MediaConstraints())
        localAudioTrack = f.createAudioTrack("ARDAMSa0", audioSource)
        pc?.addTrack(localAudioTrack)
        if (offerSdp.isNotBlank()) {
            pc?.setRemoteDescription(simpleSdpObserver(), SessionDescription(SessionDescription.Type.OFFER, offerSdp))
            pc?.createAnswer(object : SdpObserver {
                override fun onCreateSuccess(desc: SessionDescription?) {
                    if (desc != null) {
                        pc.setLocalDescription(simpleSdpObserver(), desc)
                        onAnswerCreated(desc.description)
                    }
                }
                override fun onSetSuccess() {}
                override fun onCreateFailure(p0: String?) {}
                override fun onSetFailure(p0: String?) {}
            }, MediaConstraints())
        }
    }

    fun applyRemoteAnswer(answerSdp: String) {
        if (answerSdp.isBlank()) return
        peerConnection?.setRemoteDescription(
            simpleSdpObserver(),
            SessionDescription(SessionDescription.Type.ANSWER, answerSdp)
        )
    }

    fun setMuted(muted: Boolean) {
        localAudioTrack?.setEnabled(!muted)
    }

    fun hangUp() {
        stopLocalRecording()
        try {
            localAudioTrack?.dispose()
            peerConnection?.close()
            peerConnection?.dispose()
        } catch (_: Exception) {
        }
        localAudioTrack = null
        peerConnection = null
    }

    private fun simpleSdpObserver() = object : SdpObserver {
        override fun onCreateSuccess(p0: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(p0: String?) {}
        override fun onSetFailure(p0: String?) {}
    }

    suspend fun createCallSession(
        orderId: String,
        callerUid: String,
        callerRole: String,
        calleeUid: String,
        calleeRole: String,
        callMode: String,
        virtualNumber: String
    ): Result<String> {
        val sessionId = "call_${UUID.randomUUID().toString().take(10).replace("-", "")}"
        return try {
            db.collection("callSessions").document(sessionId).set(
                mapOf(
                    "orderId" to orderId,
                    "callerUid" to callerUid,
                    "callerRole" to callerRole,
                    "calleeUid" to calleeUid,
                    "calleeRole" to calleeRole,
                    "callMode" to callMode,
                    "virtualNumber" to virtualNumber,
                    "status" to "RINGING",
                    "sdpOffer" to "",
                    "sdpAnswer" to "",
                    "callerIce" to emptyList<String>(),
                    "calleeIce" to emptyList<String>(),
                    "durationSec" to 0L,
                    "recordedLocal" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(sessionId)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "callSessions/$sessionId")
            Result.failure(e)
        }
    }

    suspend fun updateSessionStatus(sessionId: String, status: String, durationSec: Long = 0L, recorded: Boolean = false) {
        try {
            db.collection("callSessions").document(sessionId).update(
                mapOf(
                    "status" to status,
                    "durationSec" to durationSec,
                    "recordedLocal" to recorded,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "callSessions/$sessionId")
        }
    }

    suspend fun logCallAnalytics(
        session: CallSession,
        outcome: String,
        durationSec: Long,
        recordedFileName: String
    ) {
        val id = "ca_${session.id}_${System.currentTimeMillis()}"
        try {
            db.collection("callAnalytics").document(id).set(
                mapOf(
                    "sessionId" to session.id,
                    "orderId" to session.orderId,
                    "participantUids" to listOf(session.callerUid, session.calleeUid).distinct(),
                    "callerRole" to session.callerRole,
                    "calleeRole" to session.calleeRole,
                    "callMode" to session.callMode,
                    "virtualNumber" to session.virtualNumber,
                    "outcome" to outcome,
                    "durationSec" to durationSec,
                    "recordedFileName" to recordedFileName,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "callAnalytics/$id")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnshEatsCallSheet(
    orderId: String,
    callerRole: String,
    calleeUid: String,
    calleeRole: String,
    calleeLabel: String,
    existingVirtualNumber: String,
    db: FirebaseFirestore,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentUid = FirebaseAuth.getInstance().currentUser?.uid ?: ""
    val controller = remember(context, db) { WebRtcCallController(context, db) }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMicPermission = granted
    }

    var step by remember { mutableStateOf("CHOOSE") } // CHOOSE, FETCHING_VIRTUAL, CONFIRM_ALLOW, ACTIVE_CALL
    var selectedMode by remember { mutableStateOf("MASKED_VIRTUAL") }
    var virtualNumber by remember {
        mutableStateOf(
            existingVirtualNumber.ifBlank { PricingAndGeoCalculator.generateMaskedVirtualNumber(calleeUid + orderId) }
        )
    }
    var activeSessionId by remember { mutableStateOf<String?>(null) }
    var sessionState by remember { mutableStateOf<CallSession?>(null) }
    var isMuted by remember { mutableStateOf(false) }
    var isRecording by remember { mutableStateOf(false) }
    var recordedFile by remember { mutableStateOf("") }
    var callSeconds by remember { mutableIntStateOf(0) }
    var callError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { controller.hangUp() }
    }

    LaunchedEffect(activeSessionId) {
        val sid = activeSessionId ?: return@LaunchedEffect
        db.collection("callSessions").document(sid)
            .snapshots()
            .collect { snap ->
                val sess = snap.toObject(CallSession::class.java, ServerTimestampBehavior.ESTIMATE)
                sessionState = sess
                if (sess?.status == "ACCEPTED") {
                    if (sess.sdpAnswer.isNotBlank()) controller.applyRemoteAnswer(sess.sdpAnswer)
                    if (hasMicPermission && !isRecording) {
                        recordedFile = controller.startLocalRecording(sid)
                        isRecording = recordedFile.isNotBlank()
                    }
                } else if (sess?.status == "REJECTED" || sess?.status == "ENDED") {
                    val savedFile = controller.stopLocalRecording()
                    if (savedFile.isNotBlank()) recordedFile = savedFile
                    controller.hangUp()
                }
            }
    }

    LaunchedEffect(sessionState?.status) {
        if (sessionState?.status == "ACCEPTED") {
            while (sessionState?.status == "ACCEPTED") {
                delay(1000L)
                callSeconds++
            }
        }
    }

    fun beginCall(mode: String) {
        selectedMode = mode
        if (!hasMicPermission) {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        scope.launch {
            if (mode == "MASKED_VIRTUAL") {
                step = "FETCHING_VIRTUAL"
                delay(800L)
                virtualNumber = existingVirtualNumber.ifBlank {
                    PricingAndGeoCalculator.generateMaskedVirtualNumber(calleeUid + orderId)
                }
                step = "CONFIRM_ALLOW"
            } else {
                step = "CONFIRM_ALLOW"
            }
        }
    }

    fun confirmAndRing() {
        if (calleeUid.isBlank()) {
            callError = "Recipient has not joined this order yet."
            return
        }
        scope.launch {
            val res = controller.createCallSession(
                orderId = orderId,
                callerUid = currentUid,
                callerRole = callerRole,
                calleeUid = calleeUid,
                calleeRole = calleeRole,
                callMode = selectedMode,
                virtualNumber = virtualNumber
            )
            res.onSuccess { sid ->
                activeSessionId = sid
                step = "ACTIVE_CALL"
                controller.startWebRtcOffer(
                    sessionId = sid,
                    onIceCandidateReady = { ice ->
                        db.collection("callSessions").document(sid).update(
                            mapOf(
                                "callerIce" to FieldValue.arrayUnion(ice),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    },
                    onOfferCreated = { sdp ->
                        db.collection("callSessions").document(sid).update(
                            mapOf(
                                "sdpOffer" to sdp,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                )
            }.onFailure {
                callError = it.localizedMessage ?: "Failed to initiate call"
            }
        }
    }

    ModalBottomSheet(onDismissRequest = {
        activeSessionId?.let { sid ->
            scope.launch {
                val file = controller.stopLocalRecording().ifBlank { recordedFile }
                controller.updateSessionStatus(sid, "ENDED", callSeconds.toLong(), file.isNotBlank())
                sessionState?.let { controller.logCallAnalytics(it, "ENDED", callSeconds.toLong(), file) }
            }
        }
        controller.hangUp()
        onDismiss()
    }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Call $calleeLabel",
                style = MaterialTheme.typography.headlineSmall
            )

            callError?.let { err ->
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                    Text(err, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }

            when (step) {
                "CHOOSE" -> {
                    Text(
                        text = "Choose how to connect safely without exposing personal mobile numbers:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Card(
                        onClick = { beginCall("MASKED_VIRTUAL") },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("call_option_masked")
                    ) {
                        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Security, contentDescription = "Masked virtual number", tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Option 1: Free Masked Virtual Call", fontWeight = FontWeight.Bold)
                                Text(
                                    "Uses virtual +91 44 / +91 22 / +91 80 bridge • Real phone hidden • WebRTC + Recording",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }

                    Card(
                        onClick = { beginCall("WEBRTC_DIRECT") },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("call_option_webrtc")
                    ) {
                        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.GraphicEq, contentDescription = "WebRTC HD Call", tint = AnshEmerald)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Option 2: In-App WebRTC HD Audio", fontWeight = FontWeight.Bold)
                                Text(
                                    "Peer-to-peer WebRTC voice with automatic call recording & analytics",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }

                "FETCHING_VIRTUAL" -> {
                    Text(
                        text = "Getting protected virtual number for $calleeLabel...",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Allocating +91 44 / +91 22 / +91 80 bridge so personal numbers stay private.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                "CONFIRM_ALLOW" -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Protected Virtual Number", style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = virtualNumber,
                                style = MaterialTheme.typography.headlineSmall,
                                fontFamily = MonoFontFamily,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Calls are routed over WebRTC and recorded for safety & quality analytics.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { step = "CHOOSE" }, modifier = Modifier.weight(1f)) {
                            Text("Back")
                        }
                        Button(
                            onClick = { confirmAndRing() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("allow_call_button")
                        ) {
                            Icon(Icons.Filled.Call, contentDescription = "Allow and ring")
                            Spacer(Modifier.width(6.dp))
                            Text("Allow & Call")
                        }
                    }
                }

                "ACTIVE_CALL" -> {
                    val status = sessionState?.status ?: "RINGING"
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(
                                    when (status) {
                                        "ACCEPTED" -> AnshEmerald
                                        "REJECTED" -> MaterialTheme.colorScheme.error
                                        else -> MaterialTheme.colorScheme.primary
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Call, contentDescription = "Call status", tint = Color.White, modifier = Modifier.size(34.dp))
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = when (status) {
                                "RINGING" -> "Ringing $calleeLabel..."
                                "ACCEPTED" -> "Connected • %02d:%02d".format(callSeconds / 60, callSeconds % 60)
                                "REJECTED" -> "Call Rejected by $calleeLabel"
                                else -> "Call Ended"
                            },
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "$virtualNumber • WebRTC",
                            fontFamily = MonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (isRecording) {
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.FiberManualRecord, contentDescription = "Recording active", tint = Color.Red, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Recording Call Audio", style = MaterialTheme.typography.labelSmall, color = Color.Red)
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    isMuted = !isMuted
                                    controller.setMuted(isMuted)
                                }
                            ) {
                                Icon(if (isMuted) Icons.Filled.MicOff else Icons.Filled.Mic, contentDescription = "Toggle mute")
                                Spacer(Modifier.width(4.dp))
                                Text(if (isMuted) "Unmute" else "Mute")
                            }
                            Button(
                                onClick = {
                                    val sid = activeSessionId
                                    val savedFile = controller.stopLocalRecording().ifBlank { recordedFile }
                                    controller.hangUp()
                                    if (sid != null) {
                                        scope.launch {
                                            controller.updateSessionStatus(sid, "ENDED", callSeconds.toLong(), savedFile.isNotBlank())
                                            sessionState?.let { controller.logCallAnalytics(it, "COMPLETED", callSeconds.toLong(), savedFile) }
                                            onDismiss()
                                        }
                                    } else {
                                        onDismiss()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Filled.CallEnd, contentDescription = "End call")
                                Spacer(Modifier.width(6.dp))
                                Text("End Call")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun IncomingCallListenerOverlay(
    currentUid: String,
    db: FirebaseFirestore
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember(context, db) { WebRtcCallController(context, db) }
    var incomingSession by remember { mutableStateOf<CallSession?>(null) }
    var callSeconds by remember { mutableIntStateOf(0) }
    var isMuted by remember { mutableStateOf(false) }

    val hasMicPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    LaunchedEffect(currentUid) {
        if (currentUid.isBlank()) return@LaunchedEffect
        val firebaseSignedIn = runCatching { FirebaseAuth.getInstance().currentUser != null }.getOrDefault(false)
        if (!firebaseSignedIn) return@LaunchedEffect
        db.collection("callSessions")
            .whereEqualTo("calleeUid", currentUid)
            .snapshots()
            .catch { android.util.Log.w("Calls", "Incoming call listener paused: ${it.message}") }
            .collect { snap ->
                val list = snap.toObjects(CallSession::class.java, ServerTimestampBehavior.ESTIMATE)
                incomingSession = list.firstOrNull { it.status == "RINGING" || it.status == "ACCEPTED" }
            }
    }

    LaunchedEffect(incomingSession?.status) {
        if (incomingSession?.status == "ACCEPTED") {
            callSeconds = 0
            while (incomingSession?.status == "ACCEPTED") {
                delay(1000L)
                callSeconds++
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { controller.hangUp() }
    }

    incomingSession?.let { sess ->
        AlertDialog(
            onDismissRequest = {},
            title = {
                Text(
                    if (sess.status == "RINGING") "Incoming ${sess.callerRole} Call"
                    else "On Call • %02d:%02d".format(callSeconds / 60, callSeconds % 60)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Masked Bridge: ${sess.virtualNumber}", fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold)
                    Text("Order #${sess.orderId.takeLast(6)} • Mode: ${sess.callMode}")
                }
            },
            confirmButton = {
                if (sess.status == "RINGING") {
                    Button(
                        onClick = {
                            if (!hasMicPermission) micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            scope.launch {
                                controller.updateSessionStatus(sess.id, "ACCEPTED")
                                if (hasMicPermission) controller.startLocalRecording(sess.id)
                                controller.answerWebRtcOffer(
                                    offerSdp = sess.sdpOffer,
                                    onIceCandidateReady = { ice ->
                                        db.collection("callSessions").document(sess.id).update(
                                            mapOf("calleeIce" to FieldValue.arrayUnion(ice), "updatedAt" to FieldValue.serverTimestamp())
                                        )
                                    },
                                    onAnswerCreated = { sdp ->
                                        db.collection("callSessions").document(sess.id).update(
                                            mapOf("sdpAnswer" to sdp, "updatedAt" to FieldValue.serverTimestamp())
                                        )
                                    }
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AnshEmerald),
                        modifier = Modifier.testTag("accept_incoming_call_button")
                    ) {
                        Text("Accept")
                    }
                } else {
                    FilledTonalButton(onClick = {
                        isMuted = !isMuted
                        controller.setMuted(isMuted)
                    }) {
                        Text(if (isMuted) "Unmute" else "Mute")
                    }
                }
            },
            dismissButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val file = controller.stopLocalRecording()
                            controller.hangUp()
                            val nextStatus = if (sess.status == "RINGING") "REJECTED" else "ENDED"
                            controller.updateSessionStatus(sess.id, nextStatus, callSeconds.toLong(), file.isNotBlank())
                            controller.logCallAnalytics(sess, nextStatus, callSeconds.toLong(), file)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("reject_incoming_call_button")
                ) {
                    Text(if (sess.status == "RINGING") "Reject" else "End Call")
                }
            }
        )
    }
}

@Composable
fun CallAnalyticsSection(
    analytics: List<CallAnalytics>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var playingFile by remember { mutableStateOf<String?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            try {
                mediaPlayer?.release()
            } catch (_: Exception) {
            }
        }
    }

    val totalCalls = analytics.size
    val totalDuration = analytics.sumOf { it.durationSec }
    val recordedCount = analytics.count { it.recordedFileName.isNotBlank() }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricMiniCard("Total Calls", "$totalCalls", Modifier.weight(1f))
            MetricMiniCard("Talk Time", "${totalDuration}s", Modifier.weight(1f))
            MetricMiniCard("Recorded", "$recordedCount", Modifier.weight(1f))
        }

        if (analytics.isEmpty()) {
            Text(
                text = "No calls recorded yet. Masked virtual (+91 44/22/80) & WebRTC calls appear here with playback.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            analytics.forEach { logItem ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${logItem.callerRole} -> ${logItem.calleeRole}", fontWeight = FontWeight.Bold)
                            Text(
                                text = "${logItem.virtualNumber} • ${logItem.outcome} • ${logItem.durationSec}s",
                                fontFamily = MonoFontFamily,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        if (logItem.recordedFileName.isNotBlank()) {
                            val file = File(File(context.filesDir, "call_recordings"), logItem.recordedFileName)
                            if (file.exists()) {
                                val isThisPlaying = playingFile == logItem.recordedFileName
                                IconButton(
                                    onClick = {
                                        if (isThisPlaying) {
                                            mediaPlayer?.stop()
                                            mediaPlayer?.release()
                                            mediaPlayer = null
                                            playingFile = null
                                        } else {
                                            mediaPlayer?.release()
                                            mediaPlayer = MediaPlayer().apply {
                                                setAudioAttributes(
                                                    AudioAttributes.Builder()
                                                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                                        .build()
                                                )
                                                setDataSource(file.absolutePath)
                                                prepare()
                                                setOnCompletionListener { playingFile = null }
                                                start()
                                            }
                                            playingFile = logItem.recordedFileName
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (isThisPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                        contentDescription = "Play recorded call"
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

@Composable
private fun MetricMiniCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}
