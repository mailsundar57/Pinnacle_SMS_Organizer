package com.pinnacle.smsorganizer.data.provider

import android.content.ContentValues
import android.content.Context
import android.provider.BlockedNumberContract

/**
 * Integrates with Android's system BlockedNumberContract when Pinnacle is the default SMS app.
 * Falls back safely to local Room blocking if the app is not currently the default SMS app.
 */
open class BlockedNumberHelper(private val context: Context?) {

    open fun blockInSystem(phoneNumber: String): Boolean {
        val ctx = context ?: return false
        if (phoneNumber.isBlank()) return false
        return try {
            if (!BlockedNumberContract.canCurrentUserBlockNumbers(ctx)) return false
            val values = ContentValues().apply {
                put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, phoneNumber)
            }
            ctx.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values) != null
        } catch (_: Exception) {
            false
        }
    }

    open fun unblockInSystem(phoneNumber: String): Boolean {
        val ctx = context ?: return false
        if (phoneNumber.isBlank()) return false
        return try {
            if (!BlockedNumberContract.canCurrentUserBlockNumbers(ctx)) return false
            BlockedNumberContract.unblock(ctx, phoneNumber) > 0
        } catch (_: Exception) {
            false
        }
    }
}
