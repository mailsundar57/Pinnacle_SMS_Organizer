package com.pinnacle.smsorganizer.data.receiver

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.IBinder
import com.pinnacle.smsorganizer.PinnacleSmsApp
import com.pinnacle.smsorganizer.data.provider.SmsSender
import com.pinnacle.smsorganizer.data.provider.SmsUriParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Android requires this manifest route for SMS-role eligibility.
 * MMS delivery is intentionally unsupported; no message data is processed here.
 */
class RequiredSmsRoleWapPushReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Deliberately ignored: this app supports SMS only.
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
