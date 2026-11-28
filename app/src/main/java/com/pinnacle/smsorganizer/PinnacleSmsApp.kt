package com.pinnacle.smsorganizer

import android.app.Application
import com.pinnacle.smsorganizer.data.local.AppPreferences
import com.pinnacle.smsorganizer.data.local.SmsDatabase
import com.pinnacle.smsorganizer.data.provider.ContactReader
import com.pinnacle.smsorganizer.data.provider.SmsProviderReader
import com.pinnacle.smsorganizer.data.provider.SmsSender
import com.pinnacle.smsorganizer.data.repository.SmsRepository
import com.pinnacle.smsorganizer.data.repository.SmsRepositoryImpl

class PinnacleSmsApp : Application() {

    lateinit var database: SmsDatabase
        private set

    lateinit var preferences: AppPreferences
        private set

    lateinit var repository: SmsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        database = SmsDatabase.getInstance(this)
        preferences = AppPreferences(this)
        val smsProviderReader = SmsProviderReader(this)
        val contactReader = ContactReader(this)
        val smsSender = SmsSender(this)

        repository = SmsRepositoryImpl(
            smsProviderReader = smsProviderReader,
            contactReader = contactReader,
            categoryOverrideDao = database.categoryOverrideDao(),
            threadStateDao = database.threadStateDao(),
            smsSender = smsSender
        )
    }
}
