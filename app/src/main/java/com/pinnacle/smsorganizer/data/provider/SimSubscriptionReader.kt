package com.pinnacle.smsorganizer.data.provider

import android.content.Context
import android.telephony.SubscriptionManager

data class SimSubscription(
    val subscriptionId: Int,
    val slotIndex: Int,
    val displayName: String,
    val carrierName: String
) {
    val label: String
        get() = "SIM ${slotIndex + 1} (${displayName.ifBlank { carrierName.ifBlank { "Mobile" } }})"
}

/**
 * Reads active SIM subscriptions for Dual-SIM sending support.
 * Gracefully returns an empty list if READ_PHONE_STATE is not granted or single-SIM device.
 */
open class SimSubscriptionReader(private val context: Context?) {

    @Suppress("MissingPermission")
    open fun getActiveSubscriptions(): List<SimSubscription> {
        val ctx = context ?: return emptyList()
        return try {
            val manager = ctx.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
            val list = manager.activeSubscriptionInfoList.orEmpty()
            list.map { info ->
                SimSubscription(
                    subscriptionId = info.subscriptionId,
                    slotIndex = info.simSlotIndex,
                    displayName = info.displayName?.toString().orEmpty(),
                    carrierName = info.carrierName?.toString().orEmpty()
                )
            }.sortedBy { it.slotIndex }
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }
}
