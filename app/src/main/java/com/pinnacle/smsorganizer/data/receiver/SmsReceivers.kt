package com.pinnacle.smsorganizer.data.receiver

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.provider.Telephony
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.pinnacle.smsorganizer.MainActivity
import com.pinnacle.smsorganizer.PinnacleSmsApp
import com.pinnacle.smsorganizer.R
import com.pinnacle.smsorganizer.data.provider.MultipartSendTracker
import com.pinnacle.smsorganizer.domain.classifier.OtpExtractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Receiver for android.provider.Telephony.SMS_DELIVER.
 * Called exclusively by Android when Pinnacle SMS Organizer holds RoleManager.ROLE_SMS.
 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val address = messages.first().originatingAddress.orEmpty()
        val body = messages.joinToString(separator = "") { it.messageBody.orEmpty() }
        val receivedAt = messages.first().timestampMillis

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val threadId = Telephony.Threads.getOrCreateThreadId(appContext, address)
                val isCurrentlyOpen = ActiveConversationTracker.isThreadActive(threadId)
                val values = ContentValues().apply {
                    put(Telephony.Sms.ADDRESS, address)
                    put(Telephony.Sms.BODY, body)
                    put(Telephony.Sms.DATE, receivedAt)
                    put(Telephony.Sms.DATE_SENT, receivedAt)
                    put(Telephony.Sms.READ, if (isCurrentlyOpen) 1 else 0)
                    put(Telephony.Sms.SEEN, if (isCurrentlyOpen) 1 else 0)
                    put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
                    put(Telephony.Sms.THREAD_ID, threadId)
                }
                appContext.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
                if (!isCurrentlyOpen) {
                    showNotification(appContext, threadId, address, body, receivedAt)
                }
            } catch (_: SecurityException) {
                // Can occur if the user revoked SMS access while the app was backgrounded.
            } catch (_: IllegalArgumentException) {
                // Ignore malformed carrier broadcasts rather than crashing the receiver.
            } finally {
                try {
                    (appContext as? PinnacleSmsApp)?.repository?.refresh()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    private fun showNotification(
        context: Context,
        threadId: Long,
        address: String,
        body: String,
        id: Long
    ) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "SMS messages",
                NotificationManager.IMPORTANCE_HIGH
            )
        )
        val notificationId = ActiveConversationTracker.notificationIdForThread(threadId)
        val openConversationIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_THREAD_ID, threadId)
            putExtra(MainActivity.EXTRA_ADDRESS, address)
        }
        val openApp = PendingIntent.getActivity(
            context,
            notificationId,
            openConversationIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val markReadIntent = Intent(context, SmsNotificationActionReceiver::class.java).apply {
            action = SmsNotificationActionReceiver.ACTION_MARK_READ
            putExtra(SmsNotificationActionReceiver.EXTRA_THREAD_ID, threadId)
            putExtra(SmsNotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val markReadPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId + 1,
            markReadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hideOnLockScreen = (context.applicationContext as? PinnacleSmsApp)
            ?.preferences?.settings?.value?.hideNotificationContentOnLockScreen ?: true

        val contactName = (context.applicationContext as? PinnacleSmsApp)
            ?.contactReader?.getContactName(address)
        val displayTitle = contactName?.takeIf { it.isNotBlank() } ?: address.ifBlank { "New message" }

        val publicVersion = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_sms)
            .setContentTitle("New SMS message")
            .setContentText("Unlock to read")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_sms)
            .setContentTitle(displayTitle)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(0, "Mark as Read", markReadPendingIntent)

        if (hideOnLockScreen) {
            builder
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion)
        }

        val otpInfo = OtpExtractor.extractOtp(body, address, id)
        if (otpInfo != null) {
            val copyOtpIntent = Intent(context, SmsNotificationActionReceiver::class.java).apply {
                action = SmsNotificationActionReceiver.ACTION_COPY_OTP
                putExtra(SmsNotificationActionReceiver.EXTRA_OTP_CODE, otpInfo.code)
                putExtra(SmsNotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            val copyOtpPendingIntent = PendingIntent.getBroadcast(
                context,
                notificationId + 2,
                copyOtpIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Copy OTP", copyOtpPendingIntent)
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS can be denied independently of SMS permissions.
        }
    }

    private companion object {
        const val CHANNEL_ID = "incoming_sms"
    }
}

/**
 * Receiver for android.provider.Telephony.SMS_RECEIVED.
 * Refreshes the inbox live in Read-Only mode when Pinnacle is NOT the default SMS app.
 */
class SmsObservedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val roleManager = context.getSystemService(RoleManager::class.java)
        if (roleManager?.isRoleHeld(RoleManager.ROLE_SMS) == true) {
            // SmsReceiver already handles SMS_DELIVER and refreshes when default.
            return
        }
        val app = context.applicationContext as? PinnacleSmsApp ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.repository.refresh()
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class SmsNotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        when (intent.action) {
            ACTION_MARK_READ -> {
                val threadId = intent.getLongExtra(EXTRA_THREAD_ID, -1L)
                if (threadId > 0L) {
                    val pendingResult = goAsync()
                    val appContext = context.applicationContext
                    CoroutineScope(Dispatchers.IO).launch {
                        try {
                            (appContext as? PinnacleSmsApp)?.repository?.markConversationRead(threadId, true)
                        } finally {
                            pendingResult.finish()
                        }
                    }
                }
                if (notificationId != -1) {
                    NotificationManagerCompat.from(context).cancel(notificationId)
                }
            }
            ACTION_COPY_OTP -> {
                val otpCode = intent.getStringExtra(EXTRA_OTP_CODE)
                if (!otpCode.isNullOrBlank()) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = ClipData.newPlainText("OTP", otpCode)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        clip.description.extras = PersistableBundle().apply {
                            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                        }
                    }
                    clipboard.setPrimaryClip(clip)
                    Toast.makeText(context, "OTP copied to clipboard", Toast.LENGTH_SHORT).show()
                }
                if (notificationId != -1) {
                    NotificationManagerCompat.from(context).cancel(notificationId)
                }
            }
        }
    }

    companion object {
        const val ACTION_MARK_READ = "com.pinnacle.smsorganizer.ACTION_MARK_READ"
        const val ACTION_COPY_OTP = "com.pinnacle.smsorganizer.ACTION_COPY_OTP"
        const val EXTRA_THREAD_ID = "extra_thread_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_OTP_CODE = "extra_otp_code"
    }
}

class SmsSendResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_DELIVERED) {
            if (resultCode == Activity.RESULT_OK) {
                val pendingResult = goAsync()
                val appContext = context.applicationContext
                val messageUri = intent.data
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        messageUri?.let { uri ->
                            try {
                                appContext.contentResolver.update(
                                    uri,
                                    ContentValues().apply {
                                        put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_COMPLETE)
                                    },
                                    null,
                                    null
                                )
                            } catch (_: SecurityException) {
                                // Ignore if role was revoked
                            }
                        }
                        (appContext as? PinnacleSmsApp)?.repository?.refresh()
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            return
        }
        if (intent.action != ACTION_SENT) return

        val partSuccess = resultCode == Activity.RESULT_OK
        val messageKey = intent.getStringExtra(EXTRA_MESSAGE_KEY)
            ?: intent.dataString
            ?: "unknown_${System.currentTimeMillis()}"
        val totalParts = intent.getIntExtra(EXTRA_PART_COUNT, 1).coerceAtLeast(1)

        val outcome = MultipartSendTracker.recordPartResult(messageKey, totalParts, partSuccess)
        if (outcome == MultipartSendTracker.Outcome.PENDING) {
            return
        }

        val status = if (outcome == MultipartSendTracker.Outcome.ALL_SENT) {
            Telephony.Sms.MESSAGE_TYPE_SENT
        } else {
            Telephony.Sms.MESSAGE_TYPE_FAILED
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val messageUri = intent.data

        Toast.makeText(
            appContext,
            if (status == Telephony.Sms.MESSAGE_TYPE_SENT) "SMS sent" else "SMS failed to send",
            Toast.LENGTH_LONG
        ).show()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                messageUri?.let { uri ->
                    try {
                        appContext.contentResolver.update(
                            uri,
                            ContentValues().apply {
                                put(Telephony.Sms.TYPE, status)
                                put(Telephony.Sms.DATE, System.currentTimeMillis())
                            },
                            null,
                            null
                        )
                    } catch (_: SecurityException) {
                        // Ignore if default SMS role was revoked mid-send.
                    }
                }
                (appContext as? PinnacleSmsApp)?.repository?.refresh()
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_SENT = "com.pinnacle.smsorganizer.SMS_SENT"
        const val ACTION_DELIVERED = "com.pinnacle.smsorganizer.SMS_DELIVERED"
        const val EXTRA_MESSAGE_KEY = "extra_message_key"
        const val EXTRA_PART_COUNT = "extra_part_count"
        const val EXTRA_PART_INDEX = "extra_part_index"
    }
}
