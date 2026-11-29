package com.pinnacle.smsorganizer.domain.classifier

import com.pinnacle.smsorganizer.data.model.SmsConversation
import com.pinnacle.smsorganizer.data.model.SmsMessage
import com.pinnacle.smsorganizer.data.model.TransactionType
import java.util.Calendar

data class MonthlyTransactionSummary(
    val currency: String,
    val totalDebited: Double,
    val totalCredited: Double,
    val billCount: Int,
    val transactionCount: Int
)

/**
 * Pure on-device aggregator computing current-month debit/credit totals from transaction messages.
 */
object TransactionSummaryCalculator {

    fun summarizeCurrentMonth(
        messages: List<SmsMessage>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<MonthlyTransactionSummary> {
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val targetYear = nowCal.get(Calendar.YEAR)
        val targetMonth = nowCal.get(Calendar.MONTH)

        val currentMonthTx = messages.filter { msg ->
            val tx = msg.transactionInfo ?: return@filter false
            if (tx.amount == null && tx.type != TransactionType.BILL) return@filter false
            val cal = Calendar.getInstance().apply { timeInMillis = msg.date }
            cal.get(Calendar.YEAR) == targetYear && cal.get(Calendar.MONTH) == targetMonth
        }

        if (currentMonthTx.isEmpty()) return emptyList()

        return currentMonthTx
            .groupBy { it.transactionInfo?.currency?.takeIf { c -> c.isNotBlank() } ?: "₹" }
            .map { (currency, list) ->
                var debited = 0.0
                var credited = 0.0
                var bills = 0
                list.forEach { msg ->
                    val tx = msg.transactionInfo ?: return@forEach
                    val amount = tx.amount ?: 0.0
                    when (tx.type) {
                        TransactionType.DEBIT -> debited += amount
                        TransactionType.CREDIT, TransactionType.REFUND -> credited += amount
                        TransactionType.BILL -> bills += 1
                        else -> Unit
                    }
                }
                MonthlyTransactionSummary(
                    currency = currency,
                    totalDebited = debited,
                    totalCredited = credited,
                    billCount = bills,
                    transactionCount = list.size
                )
            }
            .sortedByDescending { it.transactionCount }
    }

    fun summarizeConversationsCurrentMonth(
        conversations: List<SmsConversation>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<MonthlyTransactionSummary> {
        return summarizeCurrentMonth(conversations.map { it.latestMessage }, nowMillis)
    }
}
