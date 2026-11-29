package com.pinnacle.smsorganizer.data.provider

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.pinnacle.smsorganizer.domain.classifier.PhoneNumberNormalizer
import java.util.concurrent.ConcurrentHashMap

data class ContactInfo(
    val displayName: String,
    val photoUri: String? = null
)

data class ContactSearchResult(
    val displayName: String,
    val phoneNumber: String,
    val photoUri: String? = null
)

open class ContactReader(private val context: Context?) {

    private val contactCache = ConcurrentHashMap<String, ContactInfo>()
    private val missingCache = ConcurrentHashMap.newKeySet<String>()

    open fun hasContactsPermission(): Boolean {
        val ctx = context ?: return false
        return ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    open fun getContactName(phoneNumber: String): String? {
        return getContactInfo(phoneNumber)?.displayName
    }

    open fun getContactInfo(phoneNumber: String): ContactInfo? {
        val ctx = context ?: return null
        if (phoneNumber.isBlank()) return null

        val key = PhoneNumberNormalizer.canonicalKey(phoneNumber)
        if (key.isEmpty()) return null
        contactCache[key]?.let { return it }
        if (key in missingCache) return null

        if (!hasContactsPermission()) {
            return null
        }

        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber)
            )
            val projection = arrayOf(
                ContactsContract.PhoneLookup.DISPLAY_NAME,
                ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI
            )
            val cursor: Cursor? = ctx.contentResolver.query(uri, projection, null, null, null)

            cursor?.use {
                if (it.moveToFirst()) {
                    val nameIndex = it.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
                    val photoIndex = it.getColumnIndex(ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI)
                    val name = if (nameIndex != -1) it.getString(nameIndex) else null
                    val photoUri = if (photoIndex != -1) it.getString(photoIndex) else null
                    if (!name.isNullOrBlank()) {
                        val info = ContactInfo(displayName = name, photoUri = photoUri)
                        contactCache[key] = info
                        return info
                    }
                }
            }
            missingCache.add(key)
            null
        } catch (_: Exception) {
            null
        }
    }

    open fun searchContacts(query: String, limit: Int = 12): List<ContactSearchResult> {
        val ctx = context ?: return emptyList()
        val trimmed = query.trim()
        if (trimmed.isEmpty() || !hasContactsPermission()) return emptyList()

        val results = mutableListOf<ContactSearchResult>()
        val seenKeys = mutableSetOf<String>()
        val uri = Uri.withAppendedPath(
            ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI,
            Uri.encode(trimmed)
        )
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI
        )

        try {
            ctx.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val photoIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI)

                while (cursor.moveToNext() && results.size < limit) {
                    val name = if (nameIdx != -1) cursor.getString(nameIdx).orEmpty() else ""
                    val number = if (numIdx != -1) cursor.getString(numIdx).orEmpty() else ""
                    val photo = if (photoIdx != -1) cursor.getString(photoIdx) else null
                    val dedupeKey = "${name.lowercase()}_${PhoneNumberNormalizer.canonicalKey(number)}"
                    if (number.isNotBlank() && seenKeys.add(dedupeKey)) {
                        results.add(
                            ContactSearchResult(
                                displayName = name.ifBlank { number },
                                phoneNumber = number,
                                photoUri = photo
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            // Permission revoked or contacts provider unavailable
        }
        return results
    }

    open fun clearCache() {
        contactCache.clear()
        missingCache.clear()
    }
}
