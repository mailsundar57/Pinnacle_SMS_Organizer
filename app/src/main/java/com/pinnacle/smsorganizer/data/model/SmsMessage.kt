package com.pinnacle.smsorganizer.data.model

enum class SmsDeliveryStatus {
    NONE,
    SENDING,
    SENT,
    DELIVERED,
    FAILED
}

data class MmsAttachment(
    val partId: Long,
    val contentUri: String,
    val contentType: String,
    val fileName: String? = null
) {
    val isImage: Boolean
        get() = contentType.startsWith("image/", ignoreCase = true)
}

data class SmsMessage(
    val id: Long,
    val threadId: Long,
    val address: String,
    val senderName: String? = null,
    val senderPhotoUri: String? = null,
    val body: String,
    val date: Long,
    val isRead: Boolean = true,
    val isFromMe: Boolean = false,
    val deliveryStatus: SmsDeliveryStatus = SmsDeliveryStatus.NONE,
    val isMms: Boolean = false,
    val attachments: List<MmsAttachment> = emptyList(),
    val participants: List<String> = emptyList(),
    val category: SmsCategory = SmsCategory.OTHER,
    val otpInfo: OtpInfo? = null,
    val transactionInfo: TransactionInfo? = null
)
