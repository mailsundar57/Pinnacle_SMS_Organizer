package com.pinnacle.smsorganizer.data.provider

import android.Manifest
import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.pinnacle.smsorganizer.data.receiver.SmsSendResultReceiver
import java.net.URLDecoder

sealed class SmsSendResult {
    data class Queued(val messageUri: Uri?) : SmsSendResult()
    data class Error(val reason: String) : SmsSendResult()
}

/**
 * Pure helper for parsing recipient addresses from sms:/smsto:/mms:/mmsto: URIs and raw inputs.
 */
object SmsUriParser {
    private val supportedSchemes = setOf("sms", "smsto", "mms", "mmsto")

    fun parseRecipientsFromUri(uriString: String?): List<String> {
        if (uriString.isNullOrBlank()) return emptyList()
        val colonIndex = uriString.indexOf(':')
        if (colonIndex <= 0) return emptyList()
        val scheme = uriString.substring(0, colonIndex).lowercase()
        if (scheme !in supportedSchemes) return emptyList()

        val afterScheme = uriString.substring(colonIndex + 1)
        val withoutQuery = afterScheme.substringBefore('?')
        val cleaned = withoutQuery.trimStart('/')
        val decoded = try {
            // Preserve literal '+' in international phone numbers (URLDecoder turns '+' into space)
            URLDecoder.decode(cleaned.replace("+", "%2B"), "UTF-8")
        } catch (_: Exception) {
            cleaned
        }
        return parseRecipients(decoded)
    }

    fun parseRecipients(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }
}

/**
 * Thread-safe tracker for multipart SMS send outcomes.
 * A message is marked SENT only when all parts succeed, and FAILED as soon as any part fails.
 */
object MultipartSendTracker {
    enum class Outcome {
        PENDING,
        ALL_SENT,
        FAILED
    }

    private data class TrackState(
        val totalParts: Int,
        var completedParts: Int = 0,
        var hasFailure: Boolean = false
    )

    private val states = mutableMapOf<String, TrackState>()

    @Synchronized
    fun register(messageKey: String, totalParts: Int) {
        if (totalParts <= 1) return
        states[messageKey] = TrackState(totalParts = totalParts)
    }

    @Synchronized
    fun recordPartResult(messageKey: String, totalParts: Int, success: Boolean): Outcome {
        if (totalParts <= 1) {
            return if (success) Outcome.ALL_SENT else Outcome.FAILED
        }
        val state = states.getOrPut(messageKey) { TrackState(totalParts = totalParts) }
        state.completedParts += 1
        if (!success) {
            state.hasFailure = true
        }
        return when {
            state.hasFailure -> {
                if (state.completedParts >= state.totalParts) {
                    states.remove(messageKey)
                }
                Outcome.FAILED
            }
            state.completedParts >= state.totalParts -> {
                states.remove(messageKey)
                Outcome.ALL_SENT
            }
            else -> Outcome.PENDING
        }
    }

    @Synchronized
    fun clear() {
        states.clear()
    }
}

/**
 * Centralized SMS sending helper using official Android Telephony APIs.
 * Shared by ComposeSmsActivity, HeadlessSmsSendService, and ConversationScreen inline reply/retry.
 */
open class SmsSender(private val context: Context?) {

    open fun sendSms(
        phoneNumber: String,
        text: String,
        existingMessageId: Long? = null,
        subscriptionId: Int? = null
    ): SmsSendResult {
        val ctx = context ?: return SmsSendResult.Error("Context unavailable.")
        val recipient = phoneNumber.trim()
        val body = text.trim()
        if (recipient.isEmpty() || body.isEmpty()) {
            return SmsSendResult.Error("Recipient and message body are required.")
        }
        val roleManager = ctx.getSystemService(RoleManager::class.java)
        val isDefault = if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_SMS)) {
            roleManager.isRoleHeld(RoleManager.ROLE_SMS)
        } else {
            Telephony.Sms.getDefaultSmsPackage(ctx) == ctx.packageName
        }
        if (!isDefault) {
            return SmsSendResult.Error("Set Pinnacle as the default SMS app before sending.")
        }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return SmsSendResult.Error("SMS sending permission is not granted.")
        }

        return try {
            val baseSmsManager: SmsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ctx.applicationContext.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            val smsManager: SmsManager = if (subscriptionId != null && subscriptionId > 0 &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            ) {
                baseSmsManager.createForSubscriptionId(subscriptionId)
            } else {
                baseSmsManager
            }

            val now = System.currentTimeMillis()
            val messageUri: Uri? = if (existingMessageId != null && existingMessageId > 0L) {
                val uri = ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, existingMessageId)
                ctx.contentResolver.update(
                    uri,
                    ContentValues().apply {
                        put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_OUTBOX)
                        put(Telephony.Sms.DATE, now)
                    },
                    null,
                    null
                )
                uri
            } else {
                ctx.contentResolver.insert(
                    Telephony.Sms.Outbox.CONTENT_URI,
                    ContentValues().apply {
                        put(Telephony.Sms.ADDRESS, recipient)
                        put(Telephony.Sms.BODY, body)
                        put(Telephony.Sms.DATE, now)
                        put(Telephony.Sms.READ, 1)
                        put(Telephony.Sms.SEEN, 1)
                        put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_OUTBOX)
                        put(
                            Telephony.Sms.THREAD_ID,
                            Telephony.Threads.getOrCreateThreadId(ctx, recipient)
                        )
                    }
                )
            }

            val parts = smsManager.divideMessage(body)
            val totalParts = parts.size.coerceAtLeast(1)
            val messageKey = messageUri?.toString() ?: "sms_${now}_${recipient.hashCode()}"
            MultipartSendTracker.register(messageKey, totalParts)

            val baseRequestCode = (messageUri?.lastPathSegment?.hashCode() ?: now.toInt()) and 0x0FFFFFFF

            fun createPartPendingIntent(partIndex: Int): PendingIntent {
                val sentIntent = Intent(ctx, SmsSendResultReceiver::class.java).apply {
                    action = SmsSendResultReceiver.ACTION_SENT
                    data = messageUri
                    putExtra(SmsSendResultReceiver.EXTRA_MESSAGE_KEY, messageKey)
                    putExtra(SmsSendResultReceiver.EXTRA_PART_COUNT, totalParts)
                    putExtra(SmsSendResultReceiver.EXTRA_PART_INDEX, partIndex)
                }
                return PendingIntent.getBroadcast(
                    ctx,
                    baseRequestCode + partIndex,
                    sentIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            fun createDeliveryPendingIntent(partIndex: Int): PendingIntent {
                val deliveredIntent = Intent(ctx, SmsSendResultReceiver::class.java).apply {
                    action = SmsSendResultReceiver.ACTION_DELIVERED
                    data = messageUri
                }
                return PendingIntent.getBroadcast(
                    ctx,
                    baseRequestCode + 1000 + partIndex,
                    deliveredIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            if (totalParts == 1) {
                smsManager.sendTextMessage(
                    recipient,
                    null,
                    body,
                    createPartPendingIntent(0),
                    createDeliveryPendingIntent(0)
                )
            } else {
                val sentIntents = ArrayList<PendingIntent>(totalParts).apply {
                    for (i in 0 until totalParts) {
                        add(createPartPendingIntent(i))
                    }
                }
                val deliveryIntents = ArrayList<PendingIntent>(totalParts).apply {
                    for (i in 0 until totalParts) {
                        add(createDeliveryPendingIntent(i))
                    }
                }
                smsManager.sendMultipartTextMessage(recipient, null, parts, sentIntents, deliveryIntents)
            }

            SmsSendResult.Queued(messageUri)
        } catch (e: SecurityException) {
            SmsSendResult.Error("SMS sending permission denied.")
        } catch (e: Exception) {
            SmsSendResult.Error("Failed to send SMS: ${e.localizedMessage ?: "Unknown error"}")
        }
    }
}
