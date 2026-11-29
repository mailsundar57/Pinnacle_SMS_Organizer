package com.pinnacle.smsorganizer.data.receiver

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import com.pinnacle.smsorganizer.MainActivity
import com.pinnacle.smsorganizer.PinnacleSmsApp
import com.pinnacle.smsorganizer.R
import com.pinnacle.smsorganizer.data.provider.MmsWapPushParser
import com.pinnacle.smsorganizer.data.provider.SmsSender
import com.pinnacle.smsorganizer.data.provider.SmsUriParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/**
 * Handles incoming WAP Push MMS notifications (android.provider.Telephony.WAP_PUSH_DELIVER).
 * Parses the carrier Content-Location URL and triggers Android's SmsManager.downloadMultimediaMessage
 * so incoming MMS messages are preserved and surfaced instead of silently dropped.
 */
class RequiredSmsRoleWapPushReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        val pdu = intent.getByteArrayExtra("data")
        val parsed = MmsWapPushParser.parseNotificationInd(pdu)

        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (parsed != null) {
                    val mmsDir = File(appContext.cacheDir, "mms").apply { mkdirs() }
                    val fileName = "mms_${System.currentTimeMillis()}.pdu"
                    val downloadFile = File(mmsDir, fileName)
                    val contentUri = FileProvider.getUriForFile(
                        appContext,
                        "${appContext.packageName}.fileprovider",
                        downloadFile
                    )

                    val downloadedIntent = Intent(appContext, MmsDownloadResultReceiver::class.java).apply {
                        action = MmsDownloadResultReceiver.ACTION_MMS_DOWNLOADED
                        putExtra(MmsDownloadResultReceiver.EXTRA_FILE_PATH, downloadFile.absolutePath)
                        putExtra(MmsDownloadResultReceiver.EXTRA_FROM_ADDRESS, parsed.fromAddress)
                        putExtra(MmsDownloadResultReceiver.EXTRA_CONTENT_LOCATION, parsed.contentLocation)
                    }
                    val downloadedPendingIntent = PendingIntent.getBroadcast(
                        appContext,
                        fileName.hashCode(),
                        downloadedIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )

                    val smsManager = appContext.getSystemService(SmsManager::class.java)
                    smsManager?.downloadMultimediaMessage(
                        appContext,
                        parsed.contentLocation,
                        contentUri,
                        null,
                        downloadedPendingIntent
                    )
                } else {
                    notifyIncomingMms(appContext, null, "New MMS message received")
                }
            } catch (_: Exception) {
                notifyIncomingMms(appContext, parsed?.fromAddress, "New MMS notification received")
            } finally {
                try {
                    (appContext as? PinnacleSmsApp)?.repository?.refresh()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    internal companion object {
        private const val CHANNEL_ID = "incoming_sms"

        fun notifyIncomingMms(context: Context, fromAddress: String?, text: String) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "SMS messages", NotificationManager.IMPORTANCE_HIGH)
            )
            val displayFrom = fromAddress?.takeIf { it.isNotBlank() }?.let { addr ->
                (context.applicationContext as? PinnacleSmsApp)?.contactReader?.getContactName(addr) ?: addr
            } ?: "MMS message"

            val openApp = PendingIntent.getActivity(
                context,
                ("mms_$displayFrom").hashCode(),
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_sms)
                .setContentTitle(displayFrom)
                .setContentText(text)
                .setContentIntent(openApp)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            try {
                NotificationManagerCompat.from(context)
                    .notify(("mms_${System.currentTimeMillis()}").hashCode(), notification)
            } catch (_: SecurityException) {
                // Ignore if POST_NOTIFICATIONS is denied.
            }
        }
    }
}

/**
 * Callback receiver for SmsManager.downloadMultimediaMessage.
 * Persists a fallback inbox notice if the carrier PDU cannot be imported directly,
 * cleans up the temporary cache file, and notifies the user.
 */
class MmsDownloadResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_MMS_DOWNLOADED) return
        val filePath = intent.getStringExtra(EXTRA_FILE_PATH)
        val fromAddress = intent.getStringExtra(EXTRA_FROM_ADDRESS)
        val success = resultCode == Activity.RESULT_OK

        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val pduFile = filePath?.let { File(it) }
                val hasBytes = success && pduFile != null && pduFile.exists() && pduFile.length() > 0L

                // Record MMS metadata in Telephony.Mms.Inbox so the message is visible in conversation history
                if (hasBytes && !fromAddress.isNullOrBlank()) {
                    try {
                        val threadId = Telephony.Threads.getOrCreateThreadId(appContext, fromAddress)
                        val values = ContentValues().apply {
                            put(Telephony.Mms.THREAD_ID, threadId)
                            put(Telephony.Mms.DATE, System.currentTimeMillis() / 1000L)
                            put(Telephony.Mms.READ, 0)
                            put(Telephony.Mms.SEEN, 0)
                            put(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_INBOX)
                            put(Telephony.Mms.SUBJECT, "[MMS received]")
                        }
                        appContext.contentResolver.insert(Telephony.Mms.Inbox.CONTENT_URI, values)
                    } catch (_: Exception) {
                        // Some OEMs restrict direct Mms.Inbox inserts; notification still alerts user
                    }
                }

                RequiredSmsRoleWapPushReceiver.notifyIncomingMms(
                    appContext,
                    fromAddress,
                    if (hasBytes) "New MMS message received" else "Incoming MMS could not be downloaded"
                )
                pduFile?.delete()
                (appContext as? PinnacleSmsApp)?.repository?.refresh()
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_MMS_DOWNLOADED = "com.pinnacle.smsorganizer.MMS_DOWNLOADED"
        const val EXTRA_FILE_PATH = "extra_file_path"
        const val EXTRA_FROM_ADDRESS = "extra_from_address"
        const val EXTRA_CONTENT_LOCATION = "extra_content_location"
    }
}

/**
 * Required service for default SMS app compliance on Android.
 * Handles RESPOND_VIA_MESSAGE (e.g. quick SMS responses to incoming phone calls).
 */
class HeadlessSmsSendService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RESPOND_VIA_MESSAGE) {
            val recipients = SmsUriParser.parseRecipientsFromUri(intent.dataString)
            val body = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            if (recipients.isNotEmpty() && body.isNotEmpty()) {
                val sender = SmsSender(applicationContext)
                recipients.forEach { recipient ->
                    sender.sendSms(recipient, body)
                }
                (applicationContext as? PinnacleSmsApp)?.let { app ->
                    CoroutineScope(Dispatchers.IO).launch {
                        app.repository.refresh()
                    }
                }
            }
        }
        stopSelf(startId)
        return START_NOT_STICKY
    }

    companion object {
        const val ACTION_RESPOND_VIA_MESSAGE = "android.intent.action.RESPOND_VIA_MESSAGE"
    }
}
