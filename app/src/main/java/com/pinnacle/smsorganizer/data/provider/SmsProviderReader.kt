package com.pinnacle.smsorganizer.data.provider

import android.app.role.RoleManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.pinnacle.smsorganizer.data.model.SmsDeliveryStatus

data class RawSms(
    val id: Long,
    val threadId: Long,
    val address: String,
    val date: Long,
    val body: String,
    val isRead: Boolean,
    val isFromMe: Boolean,
    val deliveryStatus: SmsDeliveryStatus = if (isFromMe) SmsDeliveryStatus.SENT else SmsDeliveryStatus.NONE
)

open class SmsProviderReader(private val context: Context?) {

    open fun hasReadSmsPermission(): Boolean {
        val ctx = context ?: return false
        return ContextCompat.checkSelfPermission(
            ctx,
            android.Manifest.permission.READ_SMS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    open fun isDefaultSmsApp(): Boolean {
        val ctx = context ?: return false
        val roleManager = ctx.getSystemService(RoleManager::class.java)
        if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_SMS)) {
            return roleManager.isRoleHeld(RoleManager.ROLE_SMS)
        }
        val defaultPackage = Telephony.Sms.getDefaultSmsPackage(ctx)
        return ctx.packageName.equals(defaultPackage, ignoreCase = true)
    }

    open fun queryAllMessages(): List<RawSms> {
        val ctx = context ?: return emptyList()
        if (!hasReadSmsPermission()) {
            return emptyList()
        }

        val messages = mutableListOf<RawSms>()
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.DATE,
            Telephony.Sms.BODY,
            Telephony.Sms.READ,
            Telephony.Sms.TYPE,
            Telephony.Sms.STATUS
        )

        val sortOrder = "${Telephony.Sms.DATE} DESC"

        try {
            val cursor: Cursor? = ctx.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
            )

            cursor?.use {
                val idIdx = it.getColumnIndex(Telephony.Sms._ID)
                val threadIdx = it.getColumnIndex(Telephony.Sms.THREAD_ID)
                val addrIdx = it.getColumnIndex(Telephony.Sms.ADDRESS)
                val dateIdx = it.getColumnIndex(Telephony.Sms.DATE)
                val bodyIdx = it.getColumnIndex(Telephony.Sms.BODY)
                val readIdx = it.getColumnIndex(Telephony.Sms.READ)
                val typeIdx = it.getColumnIndex(Telephony.Sms.TYPE)
                val statusIdx = it.getColumnIndex(Telephony.Sms.STATUS)

                while (it.moveToNext()) {
                    val id = if (idIdx != -1) it.getLong(idIdx) else 0L
                    val threadId = if (threadIdx != -1) it.getLong(threadIdx) else 0L
                    val address = if (addrIdx != -1) it.getString(addrIdx) ?: "" else ""
                    val date = if (dateIdx != -1) it.getLong(dateIdx) else 0L
                    val body = if (bodyIdx != -1) it.getString(bodyIdx) ?: "" else ""
                    val read = if (readIdx != -1) it.getInt(readIdx) == 1 else true
                    val type = if (typeIdx != -1) it.getInt(typeIdx) else Telephony.Sms.MESSAGE_TYPE_INBOX
                    val status = if (statusIdx != -1) it.getInt(statusIdx) else Telephony.Sms.STATUS_NONE
                    val isFromMe = isOutboundType(type)
                    val deliveryStatus = mapDeliveryStatus(type, status)

                    messages.add(
                        RawSms(
                            id = id,
                            threadId = threadId,
                            address = address,
                            date = date,
                            body = body,
                            isRead = read,
                            isFromMe = isFromMe,
                            deliveryStatus = deliveryStatus
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Guard against SecurityException or cursor query failures
        }

        return messages
    }

    open fun queryMessagesForThread(threadId: Long): List<RawSms> {
        val ctx = context ?: return emptyList()
        if (!hasReadSmsPermission()) {
            return emptyList()
        }

        val messages = mutableListOf<RawSms>()
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.DATE,
            Telephony.Sms.BODY,
            Telephony.Sms.READ,
            Telephony.Sms.TYPE,
            Telephony.Sms.STATUS
        )

        val selection = "${Telephony.Sms.THREAD_ID} = ?"
        val selectionArgs = arrayOf(threadId.toString())
        val sortOrder = "${Telephony.Sms.DATE} ASC"

        try {
            val cursor: Cursor? = ctx.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )

            cursor?.use {
                val idIdx = it.getColumnIndex(Telephony.Sms._ID)
                val threadIdx = it.getColumnIndex(Telephony.Sms.THREAD_ID)
                val addrIdx = it.getColumnIndex(Telephony.Sms.ADDRESS)
                val dateIdx = it.getColumnIndex(Telephony.Sms.DATE)
                val bodyIdx = it.getColumnIndex(Telephony.Sms.BODY)
                val readIdx = it.getColumnIndex(Telephony.Sms.READ)
                val typeIdx = it.getColumnIndex(Telephony.Sms.TYPE)
                val statusIdx = it.getColumnIndex(Telephony.Sms.STATUS)

                while (it.moveToNext()) {
                    val id = if (idIdx != -1) it.getLong(idIdx) else 0L
                    val tId = if (threadIdx != -1) it.getLong(threadIdx) else threadId
                    val address = if (addrIdx != -1) it.getString(addrIdx) ?: "" else ""
                    val date = if (dateIdx != -1) it.getLong(dateIdx) else 0L
                    val body = if (bodyIdx != -1) it.getString(bodyIdx) ?: "" else ""
                    val read = if (readIdx != -1) it.getInt(readIdx) == 1 else true
                    val type = if (typeIdx != -1) it.getInt(typeIdx) else Telephony.Sms.MESSAGE_TYPE_INBOX
                    val status = if (statusIdx != -1) it.getInt(statusIdx) else Telephony.Sms.STATUS_NONE
                    val isFromMe = isOutboundType(type)
                    val deliveryStatus = mapDeliveryStatus(type, status)

                    messages.add(
                        RawSms(
                            id = id,
                            threadId = tId,
                            address = address,
                            date = date,
                            body = body,
                            isRead = read,
                            isFromMe = isFromMe,
                            deliveryStatus = deliveryStatus
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Guard against SecurityException
        }

        return messages
    }

    open fun markAsReadInSystem(threadId: Long, isRead: Boolean): Boolean {
        val ctx = context ?: return false
        if (!isDefaultSmsApp()) {
            return false
        }

        return try {
            val values = ContentValues().apply {
                put(Telephony.Sms.READ, if (isRead) 1 else 0)
            }
            val selection = "${Telephony.Sms.THREAD_ID} = ?"
            val selectionArgs = arrayOf(threadId.toString())
            val rows = ctx.contentResolver.update(
                Telephony.Sms.CONTENT_URI,
                values,
                selection,
                selectionArgs
            )
            rows > 0
        } catch (_: Exception) {
            false
        }
    }

    open fun deleteMessage(messageId: Long): Boolean {
        val ctx = context ?: return false
        if (!isDefaultSmsApp() || messageId <= 0L) return false
        return try {
            val uri = ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, messageId)
            ctx.contentResolver.delete(uri, null, null) > 0
        } catch (_: Exception) {
            false
        }
    }

    open fun deleteThread(threadId: Long): Boolean {
        val ctx = context ?: return false
        if (!isDefaultSmsApp() || threadId <= 0L) return false
        return try {
            val rows = ctx.contentResolver.delete(
                Telephony.Sms.CONTENT_URI,
                "${Telephony.Sms.THREAD_ID} = ?",
                arrayOf(threadId.toString())
            )
            rows > 0
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        fun isOutboundType(type: Int): Boolean =
            type == Telephony.Sms.MESSAGE_TYPE_SENT ||
                type == Telephony.Sms.MESSAGE_TYPE_OUTBOX ||
                type == Telephony.Sms.MESSAGE_TYPE_QUEUED ||
                type == Telephony.Sms.MESSAGE_TYPE_FAILED

        fun mapDeliveryStatus(
            type: Int,
            status: Int = Telephony.Sms.STATUS_NONE
        ): SmsDeliveryStatus = when (type) {
            Telephony.Sms.MESSAGE_TYPE_SENT ->
                if (status == Telephony.Sms.STATUS_COMPLETE) SmsDeliveryStatus.DELIVERED else SmsDeliveryStatus.SENT
            Telephony.Sms.MESSAGE_TYPE_OUTBOX,
            Telephony.Sms.MESSAGE_TYPE_QUEUED -> SmsDeliveryStatus.SENDING
            Telephony.Sms.MESSAGE_TYPE_FAILED -> SmsDeliveryStatus.FAILED
            else -> SmsDeliveryStatus.NONE
        }
    }
}
