package com.pinnacle.smsorganizer

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import com.pinnacle.smsorganizer.data.local.AppPreferences
import com.pinnacle.smsorganizer.data.local.SmsDatabase
import com.pinnacle.smsorganizer.data.provider.BlockedNumberHelper
import com.pinnacle.smsorganizer.data.provider.ContactReader
import com.pinnacle.smsorganizer.data.provider.MmsProviderReader
import com.pinnacle.smsorganizer.data.provider.SimSubscriptionReader
import com.pinnacle.smsorganizer.data.provider.SmsProviderReader
import com.pinnacle.smsorganizer.data.provider.SmsSender
import com.pinnacle.smsorganizer.data.receiver.SmsNotificationManager
import com.pinnacle.smsorganizer.data.repository.SmsRepository
import com.pinnacle.smsorganizer.data.repository.SmsRepositoryImpl
import com.pinnacle.smsorganizer.diagnostics.LocalCrashLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class PinnacleSmsApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var observerDebounceJob: Job? = null

    lateinit var database: SmsDatabase
        private set

    lateinit var preferences: AppPreferences
        private set

    lateinit var contactReader: ContactReader
        private set

    lateinit var simSubscriptionReader: SimSubscriptionReader
        private set

    lateinit var repository: SmsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        LocalCrashLogger.install(this)
        database = SmsDatabase.getInstance(this)
        preferences = AppPreferences(this)
        val smsProviderReader = SmsProviderReader(this)
        val mmsProviderReader = MmsProviderReader(this)
        contactReader = ContactReader(this)
        simSubscriptionReader = SimSubscriptionReader(this)
        val smsSender = SmsSender(this)
        val blockedNumberHelper = BlockedNumberHelper(this)

        repository = SmsRepositoryImpl(
            smsProviderReader = smsProviderReader,
            contactReader = contactReader,
            categoryOverrideDao = database.categoryOverrideDao(),
            threadStateDao = database.threadStateDao(),
            smsSender = smsSender,
            mmsProviderReader = mmsProviderReader,
            blockedSenderDao = database.blockedSenderDao(),
            blockedNumberHelper = blockedNumberHelper,
            messageClassificationDao = database.messageClassificationDao()
        )

        SmsNotificationManager.ensureChannels(this)
        registerSmsContentObserver()
    }

    private fun registerSmsContentObserver() {
        try {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    val impl = repository as? SmsRepositoryImpl
                    if (impl?.shouldSuppressExternalRefresh() == true) {
                        return
                    }
                    observerDebounceJob?.cancel()
                    observerDebounceJob = appScope.launch {
                        delay(250L)
                        repository.refresh()
                    }
                }
            }
            contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
            contentResolver.registerContentObserver(Telephony.Mms.CONTENT_URI, true, observer)
        } catch (_: SecurityException) {
            // Safe to ignore if SMS provider access is restricted.
        }
    }
}
