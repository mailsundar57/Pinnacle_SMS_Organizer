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
    val draftText: String = "",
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
    private val _draftText = MutableStateFlow("")

    val uiState: StateFlow<ConversationUiState> = combine(
        repository.getMessagesForThread(threadId),
        repository.isDemoModeEnabled(),
        _showCategoryDialog,
        _draftText
    ) { messages, isDemo, showDialog, draft ->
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
            draftText = draft,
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
        // Automatically mark thread as read when user opens conversation and load saved draft
        markAsRead()
        viewModelScope.launch {
            val savedDraft = repository.getDraft(threadId)
            if (!savedDraft.isNullOrBlank()) {
                _draftText.value = savedDraft
            }
        }
    }

    fun onDraftChanged(text: String) {
        _draftText.value = text
        viewModelScope.launch {
            repository.saveDraft(threadId, text)
        }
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

    fun retryMessage(message: SmsMessage, subscriptionId: Int? = null, onError: (String) -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.retrySms(message.id, message.address, message.body, subscriptionId)
            if (result is SmsSendResult.Error) {
                onError(result.reason)
            }
        }
    }

    fun sendMessage(
        body: String,
        subscriptionId: Int? = null,
        onQueued: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            when (val result = repository.sendSms(address, trimmed, subscriptionId)) {
                is SmsSendResult.Queued -> {
                    _draftText.value = ""
                    repository.saveDraft(threadId, null)
                    onQueued()
                }
                is SmsSendResult.Error -> onError(result.reason)
            }
        }
    }

    fun archiveConversation(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.setConversationArchived(threadId, true)
            onDone()
        }
    }

    fun blockSender(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.blockSender(address)
            onDone()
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
