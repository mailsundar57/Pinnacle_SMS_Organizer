package com.pinnacle.smsorganizer.ui.conversation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pinnacle.smsorganizer.data.model.MmsAttachment
import com.pinnacle.smsorganizer.data.model.SmsDeliveryStatus
import com.pinnacle.smsorganizer.data.model.SmsMessage
import com.pinnacle.smsorganizer.data.model.TransactionType
import com.pinnacle.smsorganizer.domain.classifier.DetectedEntityType
import com.pinnacle.smsorganizer.domain.classifier.MessageLinkExtractor
import com.pinnacle.smsorganizer.ui.theme.CategoryOtps
import com.pinnacle.smsorganizer.ui.theme.CategoryOtpsContainer
import com.pinnacle.smsorganizer.ui.theme.CategoryTransactions
import com.pinnacle.smsorganizer.ui.theme.CategoryTransactionsContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageBubble(
    message: SmsMessage,
    onRetry: ((SmsMessage) -> Unit)? = null,
    onLongPress: ((SmsMessage) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isOutbound = message.isFromMe

    val bubbleShape = if (isOutbound) {
        RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)
    } else {
        RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)
    }

    val bubbleColor = if (isOutbound) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }

    val textColor = if (isOutbound) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalAlignment = if (isOutbound) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .clip(bubbleShape)
                .background(bubbleColor)
                .combinedClickable(
                    onClick = {},
                    onLongClick = { onLongPress?.invoke(message) }
                )
                .padding(14.dp)
        ) {
            Column {
                // If message is an OTP: show prominent inline OTP action card
                message.otpInfo?.let { otp ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(CategoryOtpsContainer)
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = CategoryOtps,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "One-Time Password",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CategoryOtps
                                    )
                                }
                                Text(
                                    text = otp.code,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 20.sp,
                                    letterSpacing = 2.sp,
                                    color = Color(0xFFD84315)
                                )
                            }

                            ElevatedButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = ClipData.newPlainText("OTP", otp.code)
                                    clipboard.setPrimaryClip(clip)
                                    Toast.makeText(context, "OTP ${otp.code} copied", Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.elevatedButtonColors(
                                    containerColor = CategoryOtps,
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(imageVector = Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copy", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // If message is a transaction: show transaction details banner
                message.transactionInfo?.let { tx ->
                    if (tx.amount != null || tx.type != TransactionType.OTHER) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(CategoryTransactionsContainer)
                                .padding(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Payments,
                                    contentDescription = null,
                                    tint = CategoryTransactions,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "${tx.type.name}: ${tx.currency ?: "₹"}${tx.amount ?: ""}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = CategoryTransactions
                                    )
                                    if (tx.accountNumber != null || tx.balance != null) {
                                        val sub = buildString {
                                            if (tx.accountNumber != null) append("A/C: ${tx.accountNumber} ")
                                            if (tx.balance != null) append("• Bal: ${tx.currency ?: "₹"}${tx.balance}")
                                        }
                                        Text(text = sub, fontSize = 11.sp, color = CategoryTransactions.copy(alpha = 0.8f))
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }

                // MMS attachments (inline images + clickable media chips)
                if (message.attachments.isNotEmpty()) {
                    message.attachments.forEach { attachment ->
                        MmsAttachmentView(attachment = attachment)
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }

                // Main body text with clickable links, phones & emails (with scam-link confirmation)
                if (message.body.isNotBlank()) {
                    var pendingExternalUrl by remember { mutableStateOf<String?>(null) }
                    val entities = remember(message.body) { MessageLinkExtractor.extract(message.body) }
                    val linkColor = if (isOutbound) Color(0xFFBBDEFB) else MaterialTheme.colorScheme.primary

                    if (entities.isEmpty()) {
                        Text(
                            text = message.body,
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor,
                            lineHeight = 20.sp
                        )
                    } else {
                        val annotated = remember(message.body, entities, linkColor) {
                            buildAnnotatedString {
                                append(message.body)
                                entities.forEachIndexed { idx, entity ->
                                    addStyle(
                                        style = SpanStyle(
                                            color = linkColor,
                                            textDecoration = TextDecoration.Underline,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        start = entity.start,
                                        end = entity.end
                                    )
                                    addStringAnnotation(
                                        tag = "ENTITY",
                                        annotation = idx.toString(),
                                        start = entity.start,
                                        end = entity.end
                                    )
                                }
                            }
                        }

                        @Suppress("DEPRECATION")
                        ClickableText(
                            text = annotated,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                color = textColor,
                                lineHeight = 20.sp
                            ),
                            onClick = { offset ->
                                val idx = annotated.getStringAnnotations("ENTITY", offset, offset)
                                    .firstOrNull()?.item?.toIntOrNull()
                                val entity = idx?.let { entities.getOrNull(it) } ?: return@ClickableText
                                when (entity.type) {
                                    DetectedEntityType.URL -> pendingExternalUrl = entity.normalizedTarget
                                    DetectedEntityType.PHONE -> {
                                        try {
                                            context.startActivity(
                                                Intent(Intent.ACTION_DIAL, Uri.parse(entity.normalizedTarget))
                                            )
                                        } catch (_: Exception) {}
                                    }
                                    DetectedEntityType.EMAIL -> {
                                        try {
                                            context.startActivity(
                                                Intent(Intent.ACTION_SENDTO, Uri.parse(entity.normalizedTarget))
                                            )
                                        } catch (_: Exception) {}
                                    }
                                }
                            }
                        )
                    }

                    pendingExternalUrl?.let { targetUrl ->
                        val host = remember(targetUrl) { MessageLinkExtractor.extractHostForDisplay(targetUrl) }
                        AlertDialog(
                            onDismissRequest = { pendingExternalUrl = null },
                            title = { Text("Open external link?") },
                            text = {
                                Text(
                                    "You are about to open:\n$targetUrl\n\n" +
                                        "Domain: $host\n\n" +
                                        "Make sure you trust this sender before signing in or entering OTPs."
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    pendingExternalUrl = null
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "Could not open link", Toast.LENGTH_SHORT).show()
                                    }
                                }) { Text("Open") }
                            },
                            dismissButton = {
                                TextButton(onClick = { pendingExternalUrl = null }) { Text("Cancel") }
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Timestamp & delivery status ticks
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    if (message.isMms) {
                        Text(
                            text = "MMS • ",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.sp,
                            color = textColor.copy(alpha = 0.7f)
                        )
                    }
                    Text(
                        text = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(message.date)),
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.sp,
                        color = textColor.copy(alpha = 0.7f)
                    )
                    if (isOutbound) {
                        val statusBadge = when (message.deliveryStatus) {
                            SmsDeliveryStatus.SENDING -> " • Sending…"
                            SmsDeliveryStatus.SENT -> " ✓"
                            SmsDeliveryStatus.DELIVERED -> " ✓✓"
                            SmsDeliveryStatus.FAILED -> " !"
                            SmsDeliveryStatus.NONE -> ""
                        }
                        if (statusBadge.isNotEmpty()) {
                            Text(
                                text = statusBadge,
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = textColor.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }
        }

        if (isOutbound && message.deliveryStatus == SmsDeliveryStatus.FAILED) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = onRetry != null) { onRetry?.invoke(message) }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = "Failed to send",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (onRetry != null) "Failed to send • Tap to retry" else "Failed to send",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium
                )
                if (onRetry != null) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Retry",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MmsAttachmentView(attachment: MmsAttachment) {
    val context = LocalContext.current
    if (attachment.isImage) {
        val imageBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = attachment.contentUri) {
            value = withContext(Dispatchers.IO) {
                try {
                    val uri = Uri.parse(attachment.contentUri)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, bounds)
                    }
                    val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                    var sample = 1
                    while (maxDim / sample > 1080) sample *= 2
                    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                    context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, decodeOpts)?.asImageBitmap()
                    }
                } catch (_: Exception) {
                    null
                }
            }
        }

        val bmp = imageBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = attachment.fileName ?: "MMS photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { openAttachment(context, attachment) }
            )
            return
        }
    }

    AssistChip(
        onClick = { openAttachment(context, attachment) },
        label = {
            Text(
                text = attachment.fileName?.takeIf { it.isNotBlank() }
                    ?: attachment.contentType.substringBefore(';'),
                fontSize = 12.sp
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.AttachFile,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
        }
    )
}

private fun openAttachment(context: Context, attachment: MmsAttachment) {
    try {
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(attachment.contentUri), attachment.contentType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(viewIntent)
    } catch (_: Exception) {
        Toast.makeText(context, "No app available to open this attachment", Toast.LENGTH_SHORT).show()
    }
}
