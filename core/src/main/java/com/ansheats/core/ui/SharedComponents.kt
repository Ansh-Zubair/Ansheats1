package com.ansheats.core.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ansheats.core.R
import com.ansheats.core.data.AnshEatsRepository
import com.ansheats.core.i18n.AppLanguage
import com.ansheats.core.model.Order
import com.ansheats.core.model.SupportTicket
import com.ansheats.core.theme.AnshEmerald
import com.ansheats.core.theme.MonoFontFamily
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AnshEatsLoadingScreen(
    title: String = "AnshEats",
    subtitle: String = "Syncing live kitchens & telemetry...",
    onSignOut: (() -> Unit)? = null
) {
    val pulse by rememberInfiniteTransition(label = "logo_pulse").animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "scale"
    )
    var showEscape by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(5_000L)
        showEscape = true
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
            Image(
                painter = painterResource(id = R.drawable.ic_ansheats_logo),
                contentDescription = "AnshEats loading",
                modifier = Modifier
                    .size(96.dp)
                    .scale(pulse)
                    .clip(RoundedCornerShape(24.dp))
            )
            Spacer(Modifier.height(18.dp))
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            LinearProgressIndicator(modifier = Modifier.width(180.dp))
            if (showEscape && onSignOut != null) {
                Spacer(Modifier.height(20.dp))
                OutlinedButton(onClick = onSignOut) {
                    Text("Taking too long? Switch Account")
                }
            }
        }
    }
}

@Composable
fun AnshEatsProfileErrorScreen(
    title: String,
    errorMessage: String,
    onRetry: () -> Unit,
    onSignOut: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                    Text("Retry Connection")
                }
                OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) {
                    Text("Switch Google Account")
                }
            }
        }
    }
}

@Composable
fun FeeBreakdownCard(
    itemTotal: Double,
    platformFee: Double,
    supplyFee: Double,
    donateFee: Double,
    distanceKm: Double,
    deliveryFee: Double,
    grandTotal: Double,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Bill Summary", style = MaterialTheme.typography.titleMedium)
                Surface(color = AnshEmerald.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = "ZERO GST",
                        color = AnshEmerald,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            FeeRow("Item Total", "₹%.2f".format(itemTotal))
            FeeRow("Platform Fee", "₹%.2f".format(platformFee))
            FeeRow("Supply & Packaging Fee", "₹%.2f".format(supplyFee))
            FeeRow("Donate Few (AnshEats Care)", "₹%.2f".format(donateFee))
            FeeRow(
                "Delivery Fee (${distanceKm} km)",
                if (deliveryFee == 0.0) "FREE (< 7 km)" else "₹%.2f (≥ 7 km)".format(deliveryFee),
                highlight = deliveryFee == 0.0
            )
            FeeRow("GST", "₹0.00 (Not Applied)")
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Grand Total", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("₹%.2f".format(grandTotal), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun FeeRow(label: String, value: String, highlight: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium,
            color = if (highlight) AnshEmerald else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun DeepOrderTimelineCard(order: Order, showOtpToRiderOrPartner: Boolean, modifier: Modifier = Modifier) {
    val formatter = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    val allStages = listOf(
        "PLACED" to "Order Placed",
        "ACCEPTED" to "Restaurant Accepted",
        "PREPARING" to "Kitchen Preparing",
        "READY_FOR_PICKUP" to "Ready for Pickup",
        "DRIVER_ASSIGNED" to "Delivery Partner Assigned",
        "REACHED_RESTAURANT" to "Reached Restaurant",
        "PICKING_ORDER" to "Picking Order (Verify OTP)",
        "PICKED_UP" to "Picked Your Order",
        "ON_THE_WAY" to "On The Way (Live GPS)",
        "DELIVERED" to "Delivered"
    )
    val currentIndex = allStages.indexOfFirst { it.first == order.status }.coerceAtLeast(0)

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Deep Order Timeline", style = MaterialTheme.typography.titleMedium)
                if (showOtpToRiderOrPartner) {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(10.dp)) {
                        Text(
                            text = "Pickup OTP: ${order.pickupOtp}",
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            allStages.forEachIndexed { idx, (code, label) ->
                val done = idx <= currentIndex && order.status != "CANCELLED"
                val loggedEvent = order.timeline.lastOrNull { (it["status"] as? String) == code }
                val timeMs = (loggedEvent?.get("timeEpochMs") as? Number)?.toLong()
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(
                        imageVector = if (done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                        contentDescription = label,
                        tint = if (done) AnshEmerald else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = (loggedEvent?.get("label") as? String) ?: label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (idx == currentIndex) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.weight(1f)
                    )
                    if (timeMs != null && timeMs > 0) {
                        Text(
                            text = formatter.format(Date(timeMs)),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SupportCenterPanel(
    appRole: String,
    userName: String,
    userPhone: String,
    tickets: List<SupportTicket>,
    repository: AnshEatsRepository,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val supportPhone = if (appRole == "PARTNER") "+91 7657833029" else "+91 9779502674"
    val isPartner = appRole == "PARTNER"

    var subject by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var orderId by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isPartner) "Restaurant Partner Priority Desk" else "AnshEats 24x7 Support",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isPartner) "WhatsApp Call / Message Only: $supportPhone" else "Customer & Delivery Helpline: $supportPhone",
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.bodyLarge
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            val clean = supportPhone.replace(" ", "")
                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")))
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Call, contentDescription = "Call support")
                        Spacer(Modifier.width(6.dp))
                        Text("Call")
                    }
                    if (isPartner) {
                        OutlinedButton(
                            onClick = {
                                val waUrl = "https://wa.me/917657833029?text=Hello%20AnshEats%20Partner%20Support"
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(waUrl)))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "WhatsApp support")
                            Spacer(Modifier.width(6.dp))
                            Text("WhatsApp")
                        }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Raise Support Ticket", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Issue Subject") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ticket_subject_input")
                )
                OutlinedTextField(
                    value = orderId,
                    onValueChange = { orderId = it },
                    label = { Text("Order ID (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text("Describe your issue") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("ticket_message_input")
                )
                feedback?.let {
                    Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                }
                Button(
                    onClick = {
                        if (subject.trim().length < 2 || message.trim().length < 2) {
                            feedback = "Enter subject and message."
                            return@Button
                        }
                        scope.launch {
                            repository.createSupportTicket(
                                userName = userName,
                                userPhone = userPhone,
                                appRole = appRole,
                                orderId = orderId.trim(),
                                subject = subject,
                                message = message,
                                supportChannel = supportPhone
                            ).onSuccess {
                                subject = ""
                                message = ""
                                orderId = ""
                                feedback = "Ticket submitted to AnshEats Admin."
                            }.onFailure {
                                feedback = it.localizedMessage ?: "Failed to submit ticket"
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("submit_ticket_button")
                ) {
                    Text("Submit Ticket")
                }
            }
        }

        tickets.forEach { t ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(t.subject, fontWeight = FontWeight.Bold)
                        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp)) {
                            Text(t.status, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                        }
                    }
                    Text(t.message, style = MaterialTheme.typography.bodyMedium)
                    if (t.adminReply.isNotBlank()) {
                        Text("Admin Reply: ${t.adminReply}", color = AnshEmerald, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun LanguageSelectorDialog(
    current: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Language, contentDescription = "Language") },
        title = { Text("Select Language / भाषा चुनें") },
        text = {
            Column {
                AppLanguage.entries.forEach { lang ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = lang == current, onClick = { onSelect(lang); onDismiss() })
                        Spacer(Modifier.width(8.dp))
                        Text(lang.nativeName, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
