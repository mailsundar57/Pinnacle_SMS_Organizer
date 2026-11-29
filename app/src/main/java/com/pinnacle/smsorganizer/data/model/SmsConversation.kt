package com.pinnacle.smsorganizer.data.model

data class SmsConversation(
    val threadId: Long,
    val address: String,
    val senderName: String? = null,
    val senderPhotoUri: String? = null,
    val latestMessage: SmsMessage,
    val messageCount: Int = 1,
    val unreadCount: Int = 0,
    val isRead: Boolean = true,
    val category: SmsCategory = SmsCategory.OTHER,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val draftText: String? = null,
    val hasUserCategoryOverride: Boolean = false,
    val allBodiesLowercase: List<String> = emptyList()
) {
    val displayTitle: String
        get() = senderName?.takeIf { it.isNotBlank() } ?: address

    fun matchesSearchQuery(query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        return address.lowercase().contains(q) ||
            (senderName?.lowercase()?.contains(q) == true) ||
            latestMessage.body.lowercase().contains(q) ||
            allBodiesLowercase.any { it.contains(q) }
    }
}
