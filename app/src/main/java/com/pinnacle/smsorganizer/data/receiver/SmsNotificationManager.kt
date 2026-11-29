package com.pinnacle.smsorganizer.data.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import com.pinnacle.smsorganizer.MainActivity
import com.pinnacle.smsorganizer.PinnacleSmsApp
import com.pinnacle.smsorganizer.R
import com.pinnacle.smsorganizer.data.model.SmsCategory
import com.pinnacle.smsorganizer.domain.classifier.OtpExtractor
import com.pinnacle.smsorganizer.domain.classifier.PhoneNumberNormalizer
import com.pinnacle.smsorganizer.domain.classifier.SmsClassifier

data class NotificationChannelSpec(
    val channelId: String,
    val name: String,
    val description: String,
    val importance: Int
)

/**
 * Pure helper mapping each SmsCategory to a dedicated Android NotificationChannel.
 * Promotions default to LOW importance (silent) while Personal & OTPs are HIGH priority.
 */
object NotificationChannelConfig {
    const val CHANNEL_PERSONAL = "sms_personal"
    const val CHANNEL_OTPS = "sms_otps"
    const val CHANNEL_TRANSACTIONS = "sms_transactions"
    const val CHANNEL_PROMOTIONS = "sms_promotions"
    const val CHANNEL_OTHER = "sms_other"

    fun specFor(category: SmsCategory): NotificationChannelSpec = when (category) {
        SmsCategory.PERSONAL -> NotificationChannelSpec(
            channelId = CHANNEL_PERSONAL,
            name = "Personal messages",
            description = "Messages from friends, family, and contacts",
            importance = NotificationManager.IMPORTANCE_HIGH
        )
        SmsCategory.OTPS -> NotificationChannelSpec(
            channelId = CHANNEL_OTPS,
            name = "OTP verification codes",
            description = "One-time passwords and login verification codes",
            importance = NotificationManager.IMPORTANCE_HIGH
        )
        SmsCategory.TRANSACTIONS -> NotificationChannelSpec(
            channelId = CHANNEL_TRANSACTIONS,
            name = "Transactions & banking",
            description = "Bank debits, credits, UPI, and bill alerts",
            importance = NotificationManager.IMPORTANCE_DEFAULT
        )
        SmsCategory.PROMOTIONS -> NotificationChannelSpec(
            channelId = CHANNEL_PROMOTIONS,
            name = "Promotions & offers",
            description = "Marketing offers and deals (silent by default)",
            importance = NotificationManager.IMPORTANCE_LOW
        )
        SmsCategory.OTHER -> NotificationChannelSpec(
            channelId = CHANNEL_OTHER,
            name = "Other messages",
            description = "General service alerts and updates",
            importance = NotificationManager.IMPORTANCE_DEFAULT
        )
    }

    fun allSpecs(): List<NotificationChannelSpec> = SmsCategory.entries.map(::specFor)
}

/**
 * Thread-safe ring buffer holding recent unread messages per thread for MessagingStyle notifications.
 */
object NotificationThreadHistory {
    data class Entry(
        val senderName: String,
        val body: String,
        val timestamp: Long
    )

    private const val MAX_MESSAGES_PER_THREAD = 5
    private val history = mutableMapOf<Long, ArrayDeque<Entry>>()

    @Synchronized
    fun append(threadId: Long, senderName: String, body: String, timestamp: Long): List<Entry> {
        val queue = history.getOrPut(threadId) { ArrayDeque() }
        queue.addLast(Entry(senderName, body, timestamp))
        while (queue.size > MAX_MESSAGES_PER_THREAD) {
            queue.removeFirst()
        }
        return queue.toList()
    }

    @Synchronized
    fun clear(threadId: Long) {
        history.remove(threadId)
    }

    @Synchronized
    fun clearAll() {
        history.clear()
    }
}

object SmsNotificationManager {

    const val KEY_DIRECT_REPLY = "key_direct_reply_text"

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        NotificationChannelConfig.allSpecs().forEach { spec ->
            val channel = NotificationChannel(spec.channelId, spec.name, spec.importance).apply {
                description = spec.description
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun showIncomingSmsNotification(
        context: Context,
        threadId: Long,
        address: String,
        body: String,
        timestamp: Long
    ) {
        val app = context.applicationContext as? PinnacleSmsApp
        val settings = app?.preferences?.settings?.value
        val category = SmsClassifier.classify(body = body, address = address, timestamp = timestamp)

        // Respect per-category mute setting (e.g. muted Promotions)
        if (settings != null && category in settings.mutedCategories) {
            return
        }

        ensureChannels(context)
        val channelSpec = NotificationChannelConfig.specFor(category)
        val notificationId = ActiveConversationTracker.notificationIdForThread(threadId)

        val contactName = app?.contactReader?.getContactName(address)
        val displayTitle = contactName?.takeIf { it.isNotBlank() } ?: address.ifBlank { "New message" }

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

        val mePerson = Person.Builder().setName("Me").build()
        val senderPerson = Person.Builder()
            .setName(displayTitle)
            .setKey(PhoneNumberNormalizer.canonicalKey(address))
            .build()

        val recentEntries = NotificationThreadHistory.append(threadId, displayTitle, body, timestamp)
        val messagingStyle = NotificationCompat.MessagingStyle(mePerson)
        recentEntries.forEach { entry ->
            messagingStyle.addMessage(entry.body, entry.timestamp, senderPerson)
        }

        val publicVersion = NotificationCompat.Builder(context, channelSpec.channelId)
            .setSmallIcon(R.drawable.ic_notification_sms)
            .setContentTitle("New ${category.title} message")
            .setContentText("Unlock to read")
            .build()

        val builder = NotificationCompat.Builder(context, channelSpec.channelId)
            .setSmallIcon(R.drawable.ic_notification_sms)
            .setContentTitle(displayTitle)
            .setContentText(body)
            .setStyle(messagingStyle)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setWhen(timestamp)
            .addAction(0, "Mark as Read", markReadPendingIntent)

        // Direct Reply from notification shade for replyable numeric phone numbers
        if (PhoneNumberNormalizer.isNumericAddress(address)) {
            val remoteInput = RemoteInput.Builder(KEY_DIRECT_REPLY)
                .setLabel("Reply to $displayTitle")
                .build()
            val replyIntent = Intent(context, SmsNotificationActionReceiver::class.java).apply {
                action = SmsNotificationActionReceiver.ACTION_DIRECT_REPLY
                putExtra(SmsNotificationActionReceiver.EXTRA_THREAD_ID, threadId)
                putExtra(SmsNotificationActionReceiver.EXTRA_ADDRESS, address)
                putExtra(SmsNotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            val replyPendingIntent = PendingIntent.getBroadcast(
                context,
                notificationId + 3,
                replyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            val replyAction = NotificationCompat.Action.Builder(0, "Reply", replyPendingIntent)
                .addRemoteInput(remoteInput)
                .setAllowGeneratedReplies(true)
                .build()
            builder.addAction(replyAction)
        }

        // One-tap Copy OTP action when an OTP code is detected
        val otpInfo = OtpExtractor.extractOtp(body, address, timestamp)
        if (otpInfo != null) {
            val copyOtpIntent = Intent(context, SmsNotificationActionReceiver::class.java).apply {
                action = SmsNotificationActionReceiver.ACTION_COPY_OTP
                putExtra(SmsNotificationActionReceiver.EXTRA_OTP_CODE, otpInfo.code)
                putExtra(SmsNotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
                putExtra(SmsNotificationActionReceiver.EXTRA_THREAD_ID, threadId)
            }
            val copyOtpPendingIntent = PendingIntent.getBroadcast(
                context,
                notificationId + 2,
                copyOtpIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Copy OTP", copyOtpPendingIntent)
        }

        if (settings?.hideNotificationContentOnLockScreen != false) {
            builder
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion)
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS can be denied independently of SMS permissions.
        }
    }
}
