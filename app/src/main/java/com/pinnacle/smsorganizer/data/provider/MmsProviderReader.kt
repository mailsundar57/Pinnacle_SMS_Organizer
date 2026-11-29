package com.pinnacle.smsorganizer.data.provider

import android.content.Context
import android.net.Uri
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.pinnacle.smsorganizer.data.model.MmsAttachment
import com.pinnacle.smsorganizer.data.model.SmsDeliveryStatus

data class RawMms(
    val mmsId: Long,
    val threadId: Long,
    val address: String,
    val participants: List<String>,
    val dateMillis: Long,
    val body: String,
    val isRead: Boolean,
    val isFromMe: Boolean,
    val deliveryStatus: SmsDeliveryStatus,
    val attachments: List<MmsAttachment>
)

/**
 * Reads existing MMS messages, group participants, text parts, and media attachments
 * from Android's Telephony.Mms content provider using official public APIs.
 */
open class MmsProviderReader(private val context: Context?) {

    private companion object {
        const val ADDR_TYPE_FROM = 137
        const val ADDR_TYPE_TO = 151
        const val ADDR_TYPE_CC = 130
        const val INSERT_ADDRESS_TOKEN = "insert-address-token"
    }

    open fun hasReadSmsPermission(): Boolean {
        val ctx = context ?: return false
        return ContextCompat.checkSelfPermission(
            ctx,
            android.Manifest.permission.READ_SMS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    open fun queryAllMms(limit: Int = 500): List<RawMms> {
        val ctx = context ?: return emptyList()
        if (!hasReadSmsPermission()) return emptyList()
        return queryMmsInternal(ctx, selection = null, selectionArgs = null, limit = limit)
    }

    open fun queryMmsForThread(threadId: Long): List<RawMms> {
        val ctx = context ?: return emptyList()
        if (!hasReadSmsPermission()) return emptyList()
        return queryMmsInternal(
            ctx,
            selection = "${Telephony.Mms.THREAD_ID} = ?",
            selectionArgs = arrayOf(threadId.toString()),
            limit = 500
        )
    }

    private fun queryMmsInternal(
        ctx: Context,
        selection: String?,
        selectionArgs: Array<String>?,
        limit: Int
    ): List<RawMms> {
        val results = mutableListOf<RawMms>()
        val projection = arrayOf(
            Telephony.Mms._ID,
            Telephony.Mms.THREAD_ID,
            Telephony.Mms.DATE,
            Telephony.Mms.READ,
            Telephony.Mms.MESSAGE_BOX,
            Telephony.Mms.SUBJECT
        )

        try {
            ctx.contentResolver.query(
                Telephony.Mms.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${Telephony.Mms.DATE} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(Telephony.Mms._ID)
                val threadIdx = cursor.getColumnIndex(Telephony.Mms.THREAD_ID)
                val dateIdx = cursor.getColumnIndex(Telephony.Mms.DATE)
                val readIdx = cursor.getColumnIndex(Telephony.Mms.READ)
                val boxIdx = cursor.getColumnIndex(Telephony.Mms.MESSAGE_BOX)
                val subIdx = cursor.getColumnIndex(Telephony.Mms.SUBJECT)

                while (cursor.moveToNext() && results.size < limit) {
                    val mmsId = if (idIdx != -1) cursor.getLong(idIdx) else continue
                    val threadId = if (threadIdx != -1) cursor.getLong(threadIdx) else 0L
                    // Telephony.Mms.DATE is stored in seconds since epoch
                    val rawDate = if (dateIdx != -1) cursor.getLong(dateIdx) else 0L
                    val dateMillis = if (rawDate < 10_000_000_000L) rawDate * 1000L else rawDate
                    val isRead = if (readIdx != -1) cursor.getInt(readIdx) == 1 else true
                    val msgBox = if (boxIdx != -1) cursor.getInt(boxIdx) else Telephony.Mms.MESSAGE_BOX_INBOX
                    val subject = if (subIdx != -1) cursor.getString(subIdx).orEmpty() else ""

                    val isFromMe = msgBox == Telephony.Mms.MESSAGE_BOX_SENT ||
                        msgBox == Telephony.Mms.MESSAGE_BOX_OUTBOX ||
                        msgBox == Telephony.Mms.MESSAGE_BOX_FAILED
                    val status = when (msgBox) {
                        Telephony.Mms.MESSAGE_BOX_SENT -> SmsDeliveryStatus.SENT
                        Telephony.Mms.MESSAGE_BOX_OUTBOX -> SmsDeliveryStatus.SENDING
                        Telephony.Mms.MESSAGE_BOX_FAILED -> SmsDeliveryStatus.FAILED
                        else -> SmsDeliveryStatus.NONE
                    }

                    val (primaryAddress, participants) = loadAddresses(ctx, mmsId, isFromMe)
                    val (partText, attachments) = loadParts(ctx, mmsId)

                    val combinedBody = buildString {
                        if (subject.isNotBlank()) {
                            append(subject.trim())
                            if (partText.isNotBlank()) append("\n")
                        }
                        append(partText)
                        if (isBlank() && attachments.isNotEmpty()) {
                            val first = attachments.first()
                            append(
                                when {
                                    first.isImage -> "[Photo]"
                                    first.contentType.startsWith("video/", true) -> "[Video]"
                                    first.contentType.startsWith("audio/", true) -> "[Audio]"
                                    else -> "[Attachment]"
                                }
                            )
                        }
                    }

                    if (primaryAddress.isNotBlank() || combinedBody.isNotBlank() || attachments.isNotEmpty()) {
                        results.add(
                            RawMms(
                                mmsId = mmsId,
                                threadId = threadId,
                                address = primaryAddress.ifBlank { "MMS" },
                                participants = participants,
                                dateMillis = dateMillis,
                                body = combinedBody,
                                isRead = isRead,
                                isFromMe = isFromMe,
                                deliveryStatus = status,
                                attachments = attachments
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            // SecurityException or OEM MMS provider quirk
        }
        return results
    }

    private fun loadAddresses(ctx: Context, mmsId: Long, isFromMe: Boolean): Pair<String, List<String>> {
        val uri = Uri.parse("content://mms/$mmsId/addr")
        val projection = arrayOf(Telephony.Mms.Addr.ADDRESS, Telephony.Mms.Addr.TYPE)
        var fromAddress = ""
        val allParticipants = mutableListOf<String>()

        try {
            ctx.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                val addrIdx = cursor.getColumnIndex(Telephony.Mms.Addr.ADDRESS)
                val typeIdx = cursor.getColumnIndex(Telephony.Mms.Addr.TYPE)
                while (cursor.moveToNext()) {
                    val addr = if (addrIdx != -1) cursor.getString(addrIdx)?.trim().orEmpty() else ""
                    val type = if (typeIdx != -1) cursor.getInt(typeIdx) else 0
                    if (addr.isBlank() || addr.equals(INSERT_ADDRESS_TOKEN, ignoreCase = true)) continue
                    if (type == ADDR_TYPE_FROM) {
                        fromAddress = addr
                    }
                    if (type == ADDR_TYPE_FROM || type == ADDR_TYPE_TO || type == ADDR_TYPE_CC) {
                        if (addr !in allParticipants) allParticipants.add(addr)
                    }
                }
            }
        } catch (_: Exception) {
            // Ignore address query errors
        }

        val primary = if (isFromMe) {
            allParticipants.firstOrNull { it != fromAddress } ?: fromAddress
        } else {
            fromAddress.ifBlank { allParticipants.firstOrNull().orEmpty() }
        }
        return primary to allParticipants
    }

    private fun loadParts(ctx: Context, mmsId: Long): Pair<String, List<MmsAttachment>> {
        val uri = Uri.parse("content://mms/$mmsId/part")
        val projection = arrayOf(
            Telephony.Mms.Part._ID,
            Telephony.Mms.Part.CONTENT_TYPE,
            Telephony.Mms.Part.TEXT,
            Telephony.Mms.Part.NAME
        )
        val textParts = mutableListOf<String>()
        val attachments = mutableListOf<MmsAttachment>()

        try {
            ctx.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(Telephony.Mms.Part._ID)
                val ctIdx = cursor.getColumnIndex(Telephony.Mms.Part.CONTENT_TYPE)
                val textIdx = cursor.getColumnIndex(Telephony.Mms.Part.TEXT)
                val nameIdx = cursor.getColumnIndex(Telephony.Mms.Part.NAME)

                while (cursor.moveToNext()) {
                    val partId = if (idIdx != -1) cursor.getLong(idIdx) else continue
                    val ct = if (ctIdx != -1) cursor.getString(ctIdx).orEmpty() else ""
                    val text = if (textIdx != -1) cursor.getString(textIdx) else null
                    val name = if (nameIdx != -1) cursor.getString(nameIdx) else null

                    when {
                        ct.equals("text/plain", ignoreCase = true) -> {
                            val content = text ?: readPartTextStream(ctx, partId)
                            if (!content.isNullOrBlank()) {
                                textParts.add(content.trim())
                            }
                        }
                        ct.equals("application/smil", ignoreCase = true) -> {
                            // SMIL layout metadata — not a user attachment
                        }
                        ct.isNotBlank() -> {
                            attachments.add(
                                MmsAttachment(
                                    partId = partId,
                                    contentUri = "content://mms/part/$partId",
                                    contentType = ct,
                                    fileName = name
                                )
                            )
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Ignore part query errors
        }

        return textParts.joinToString("\n") to attachments
    }

    private fun readPartTextStream(ctx: Context, partId: Long): String? {
        return try {
            val partUri = Uri.parse("content://mms/part/$partId")
            ctx.contentResolver.openInputStream(partUri)?.bufferedReader()?.use { it.readText() }
        } catch (_: Exception) {
            null
        }
    }
}
