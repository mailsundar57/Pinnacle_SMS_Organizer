package com.pinnacle.smsorganizer.ui.conversation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.pinnacle.smsorganizer.data.model.SmsCategory
import com.pinnacle.smsorganizer.data.model.SmsMessage
import com.pinnacle.smsorganizer.data.provider.SmsSendResult
import com.pinnacle.smsorganizer.data.repository.SmsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ConversationUiState(
    val isLoading: Boolean = true,
    val threadId: Long = 0L,
    val address: String = "",
    val senderName: String? = null,
    val category: SmsCategory = SmsCategory.OTHER,
    val messages: List<SmsMessage> = emptyList(),
    val isRead: Boolean = true,
    val showCategoryDialog: Boolean = false,
    val hasSmsPermission: Boolean = true,
    val isDefaultSmsApp: Boolean = false,
    val isDemoMode: Boolean = false
) {
    val canSendSms: Boolean
        get() = isDefaultSmsApp && !isDemoMode

    val canDeleteSms: Boolean
        get() = isDefaultSmsApp && !isDemoMode
}

class ConversationViewModel(
    private val threadId: Long,
    private val address: String,
    private val repository: SmsRepository
) : ViewModel() {

    private val _showCategoryDialog = MutableStateFlow(false)

    val uiState: StateFlow<ConversationUiState> = combine(
        repository.getMessagesForThread(threadId),
        repository.isDemoModeEnabled(),
        _showCategoryDialog
    ) { messages, isDemo, showDialog ->
        val latest = messages.lastOrNull()
        val cat = latest?.category ?: SmsCategory.OTHER
        val name = latest?.senderName
        val isRead = messages.all { it.isRead }

        ConversationUiState(
            isLoading = false,
            threadId = threadId,
            address = address,
            senderName = name,
            category = cat,
            messages = messages,
            isRead = isRead,
            showCategoryDialog = showDialog,
            hasSmsPermission = repository.hasSmsPermission(),
            isDefaultSmsApp = repository.isDefaultSmsApp(),
            isDemoMode = isDemo
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ConversationUiState(
            threadId = threadId,
            address = address,
            hasSmsPermission = repository.hasSmsPermission(),
            isDefaultSmsApp = repository.isDefaultSmsApp()
        )
    )

    init {
        // Automatically mark thread as read when user opens conversation
        markAsRead()
    }

    fun markAsRead() {
        viewModelScope.launch {
            repository.markConversationRead(threadId, true)
        }
    }

    fun toggleReadStatus() {
        val current = uiState.value.isRead
        viewModelScope.launch {
            repository.markConversationRead(threadId, !current)
        }
    }

    fun openCategoryDialog() {
        _showCategoryDialog.value = true
    }

    fun dismissCategoryDialog() {
        _showCategoryDialog.value = false
    }

    fun changeCategory(category: SmsCategory) {
        viewModelScope.launch {
            repository.overrideCategory(address, category)
            _showCategoryDialog.value = false
        }
    }

    fun retryMessage(message: SmsMessage, onError: (String) -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.retrySms(message.id, message.address, message.body)
            if (result is SmsSendResult.Error) {
                onError(result.reason)
            }
        }
    }

    fun sendMessage(
        body: String,
        onQueued: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            when (val result = repository.sendSms(address, trimmed)) {
                is SmsSendResult.Queued -> onQueued()
                is SmsSendResult.Error -> onError(result.reason)
            }
        }
    }

    fun deleteMessage(messageId: Long, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val deleted = repository.deleteMessage(messageId)
            onResult(deleted)
        }
    }

    fun deleteConversation(onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val deleted = repository.deleteConversation(threadId)
            onResult(deleted)
        }
    }

    class Factory(
        private val threadId: Long,
        private val address: String,
        private val repository: SmsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ConversationViewModel(threadId, address, repository) as T
        }
    }
}
