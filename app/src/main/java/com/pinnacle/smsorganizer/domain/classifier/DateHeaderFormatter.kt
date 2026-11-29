package com.pinnacle.smsorganizer.domain.classifier

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Formats conversation date separator headers ("Today", "Yesterday", "EEE, MMM d", or "MMM d, yyyy").
 */
object DateHeaderFormatter {

    fun dayBucketKey(timestampMillis: Long): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMillis }
        return cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
    }

    fun formatDateHeader(
        timestampMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault()
    ): String {
        val msgCal = Calendar.getInstance().apply { timeInMillis = timestampMillis }
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }

        val sameYear = msgCal.get(Calendar.YEAR) == nowCal.get(Calendar.YEAR)
        val msgDay = msgCal.get(Calendar.DAY_OF_YEAR)
        val nowDay = nowCal.get(Calendar.DAY_OF_YEAR)

        if (sameYear && msgDay == nowDay) return "Today"

        val yesterdayCal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, -1)
        }
        if (msgCal.get(Calendar.YEAR) == yesterdayCal.get(Calendar.YEAR) &&
            msgCal.get(Calendar.DAY_OF_YEAR) == yesterdayCal.get(Calendar.DAY_OF_YEAR)
        ) {
            return "Yesterday"
        }

        val pattern = if (sameYear) "EEE, MMM d" else "MMM d, yyyy"
        return SimpleDateFormat(pattern, locale).format(Date(timestampMillis))
    }
}
