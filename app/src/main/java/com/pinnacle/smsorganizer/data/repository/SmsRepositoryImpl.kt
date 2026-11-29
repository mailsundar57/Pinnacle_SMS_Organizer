package com.pinnacle.smsorganizer.data.repository

import com.pinnacle.smsorganizer.data.local.BlockedSenderDao
import com.pinnacle.smsorganizer.data.local.BlockedSenderEntity
import com.pinnacle.smsorganizer.data.local.CategoryOverrideDao
import com.pinnacle.smsorganizer.data.local.CategoryOverrideEntity
import com.pinnacle.smsorganizer.data.local.MessageClassificationDao
import com.pinnacle.smsorganizer.data.local.MessageClassificationEntity
import com.pinnacle.smsorganizer.data.local.ThreadStateDao
import com.pinnacle.smsorganizer.data.local.ThreadStateEntity
import com.pinnacle.smsorganizer.data.model.SmsCategory
import com.pinnacle.smsorganizer.data.model.SmsConversation
import com.pinnacle.smsorganizer.data.model.SmsMessage
import com.pinnacle.smsorganizer.data.provider.BlockedNumberHelper
import com.pinnacle.smsorganizer.data.provider.ContactReader
import com.pinnacle.smsorganizer.data.provider.MmsProviderReader
import com.pinnacle.smsorganizer.data.provider.SmsProviderReader
import com.pinnacle.smsorganizer.data.provider.SmsSendResult
import com.pinnacle.smsorganizer.data.provider.SmsSender
import com.pinnacle.smsorganizer.domain.classifier.OtpExtractor
import com.pinnacle.smsorganizer.domain.classifier.PhoneNumberNormalizer
import com.pinnacle.smsorganizer.domain.classifier.SmsClassifier
import com.pinnacle.smsorganizer.domain.classifier.TransactionExtractor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class SmsRepositoryImpl(
    private val smsProviderReader: SmsProviderReader,
    private val contactReader: ContactReader,
    private val categoryOverrideDao: CategoryOverrideDao,
    private val threadStateDao: ThreadStateDao,
    private val smsSender: SmsSender = SmsSender(null),
    private val mmsProviderReader: MmsProviderReader = MmsProviderReader(null),
    private val blockedSenderDao: BlockedSenderDao? = null,
    private val blockedNumberHelper: BlockedNumberHelper = BlockedNumberHelper(null),
    private val messageClassificationDao: MessageClassificationDao? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : SmsRepository {

    private val demoModeFlow = MutableStateFlow(false)
    private val refreshTrigger = MutableStateFlow(0L)

    private data class CacheKey(
        val refreshVersion: Long,
        val isDemo: Boolean,
        val hasPerm: Boolean
    )

    private val cacheLock = Any()
    private var cachedKey: CacheKey? = null
    private var cachedMessages: List<SmsMessage> = emptyList()

    @Volatile
    private var suppressObserverUntilMillis: Long = 0L

    fun shouldSuppressExternalRefresh(nowMillis: Long = System.currentTimeMillis()): Boolean {
        return nowMillis < suppressObserverUntilMillis
    }

    private fun markSelfWrite(windowMs: Long = 1000L) {
        suppressObserverUntilMillis = System.currentTimeMillis() + windowMs
    }

    override fun hasSmsPermission(): Boolean {
        return smsProviderReader.hasReadSmsPermission()
    }

    override fun isDefaultSmsApp(): Boolean {
        return smsProviderReader.isDefaultSmsApp()
    }

    override fun isDemoModeEnabled(): Flow<Boolean> = demoModeFlow

    override fun setDemoMode(enabled: Boolean) {
        demoModeFlow.value = enabled
    }

    override suspend fun refresh() {
        contactReader.clearCache()
        synchronized(cacheLock) {
            cachedKey = null
        }
        refreshTrigger.value = System.nanoTime()
    }

    private suspend fun getCachedOrLoadMessages(refreshVersion: Long, isDemo: Boolean): List<SmsMessage> {
        val hasPerm = smsProviderReader.hasReadSmsPermission()
        val key = CacheKey(refreshVersion, isDemo, hasPerm)
        synchronized(cacheLock) {
            if (cachedKey == key) {
                return cachedMessages
            }
        }
        val loaded = when {
            isDemo -> SampleDataProvider.getSampleMessages()
            !hasPerm -> emptyList()
            else -> fetchRealMessagesIncremental()
        }
        synchronized(cacheLock) {
            cachedKey = key
            cachedMessages = loaded
        }
        return loaded
    }

    override fun observeCategoryOverrides(): Flow<Map<String, SmsCategory>> {
        return categoryOverrideDao.observeAllOverrides().map { entities ->
            entities.associate {
                PhoneNumberNormalizer.canonicalKey(it.senderAddress) to SmsCategory.fromString(it.category)
            }
        }
    }

    override fun observeBlockedSenders(): Flow<List<BlockedSenderEntity>> {
        return blockedSenderDao?.observeAllBlocked() ?: flowOf(emptyList())
    }

    override fun getConversations(
        categoryFilter: SmsCategory?,
        searchQuery: String?,
        includeArchived: Boolean
    ): Flow<List<SmsConversation>> {
        return combine(
            categoryOverrideDao.observeAllOverrides(),
            threadStateDao.observeAllThreadStates(),
            observeBlockedSenders(),
            demoModeFlow,
            refreshTrigger
        ) { overrides, threadStates, blockedSenders, isDemo, refreshVersion ->
            val overrideMap = overrides.associate {
                PhoneNumberNormalizer.canonicalKey(it.senderAddress) to SmsCategory.fromString(it.category)
            }
            val threadStateMap = threadStates.associateBy { it.threadId }
            val blockedKeys = blockedSenders.map { it.canonicalKey }.toSet()

            // Reuse cached classified messages so override/pin/read changes don't re-query SQLite
            val rawMessages = getCachedOrLoadMessages(refreshVersion, isDemo)

            // Group into conversations
            val groupedByThread = rawMessages.groupBy { it.threadId }

            val conversations = groupedByThread.mapNotNull { (threadId, messages) ->
                val sortedMessages = messages.sortedByDescending { it.date }
                val latest = sortedMessages.first()
                val canonicalSender = PhoneNumberNormalizer.canonicalKey(latest.address)
                if (canonicalSender in blockedKeys) return@mapNotNull null

                val threadState = threadStateMap[threadId]
                val isArchived = threadState?.isArchived ?: false
                if (!includeArchived && isArchived) return@mapNotNull null

                // Bug 0.1 fix: Only apply local isReadOverride to messages received at or before updatedAt.
                val effectiveMessages = if (threadState?.isReadOverride != null) {
                    val overrideRead = threadState.isReadOverride
                    val overrideAt = threadState.updatedAt
                    sortedMessages.map { msg ->
                        if (msg.date <= overrideAt) msg.copy(isRead = overrideRead) else msg
                    }
                } else {
                    sortedMessages
                }

                val unreadCount = effectiveMessages.count { !it.isRead }
                val isRead = unreadCount == 0
                val isPinned = threadState?.isPinned ?: false
                val draftText = threadState?.draftText?.takeIf { it.isNotBlank() }

                val overrideCategory = overrideMap[canonicalSender]
                val finalCategory = SmsClassifier.classifyConversation(
                    messagesDescending = effectiveMessages,
                    address = latest.address,
                    userOverrideCategory = overrideCategory
                )

                SmsConversation(
                    threadId = threadId,
                    address = latest.address,
                    senderName = latest.senderName,
                    senderPhotoUri = latest.senderPhotoUri,
                    latestMessage = latest.copy(category = finalCategory, isRead = effectiveMessages.first().isRead),
                    messageCount = messages.size,
                    unreadCount = unreadCount,
                    isRead = isRead,
                    category = finalCategory,
                    isPinned = isPinned,
                    isArchived = isArchived,
                    draftText = draftText,
                    hasUserCategoryOverride = overrideCategory != null,
                    allBodiesLowercase = sortedMessages.map { it.body.lowercase() }
                )
            }

            // Apply category filter
            val filteredByCategory = if (categoryFilter != null) {
                conversations.filter { it.category == categoryFilter }
            } else {
                conversations
            }

            // Apply full-thread search query filter
            val filteredBySearch = if (!searchQuery.isNullOrBlank()) {
                filteredByCategory.filter { conv -> conv.matchesSearchQuery(searchQuery) }
            } else {
                filteredByCategory
            }

            // Pinned conversations first, then sorted by latest message date descending
            filteredBySearch.sortedWith(
                compareByDescending<SmsConversation> { it.isPinned }
                    .thenByDescending { it.latestMessage.date }
            )
        }.flowOn(ioDispatcher)
    }

    override fun getMessagesForThread(threadId: Long): Flow<List<SmsMessage>> {
        return combine(
            categoryOverrideDao.observeAllOverrides(),
            threadStateDao.observeAllThreadStates(),
            demoModeFlow,
            refreshTrigger
        ) { overrides, threadStates, isDemo, refreshVersion ->
            val overrideMap = overrides.associate {
                PhoneNumberNormalizer.canonicalKey(it.senderAddress) to SmsCategory.fromString(it.category)
            }
            val threadState = threadStates.firstOrNull { it.threadId == threadId }

            val messages = when {
                isDemo -> SampleDataProvider.getSampleThreadConversation(threadId)
                !hasSmsPermission() -> emptyList()
                else -> {
                    // Serve from warm in-memory classified cache to avoid redundant per-thread SQLite queries
                    val warmMessages = synchronized(cacheLock) {
                        if (cachedKey == CacheKey(refreshVersion, false, true)) cachedMessages else null
                    }
                    warmMessages?.filter { it.threadId == threadId }
                        ?: fetchRealThreadMessages(threadId, overrideMap)
                }
            }

            val overrideRead = threadState?.isReadOverride
            val overrideAt = threadState?.updatedAt ?: 0L

            messages.map { msg ->
                val override = overrideMap[PhoneNumberNormalizer.canonicalKey(msg.address)]
                val cat = override ?: msg.category
                val isRead = if (overrideRead != null && msg.date <= overrideAt) overrideRead else msg.isRead
                msg.copy(category = cat, isRead = isRead)
            }.sortedBy { it.date }
        }.flowOn(ioDispatcher)
    }

    override fun getOtps(): Flow<List<SmsMessage>> {
        return combine(
            demoModeFlow,
            refreshTrigger
        ) { isDemo, refreshVersion ->
            getCachedOrLoadMessages(refreshVersion, isDemo)
                .filter { it.otpInfo != null }
                .sortedByDescending { it.date }
        }.flowOn(ioDispatcher)
    }

    override suspend fun overrideCategory(senderAddress: String, category: SmsCategory) {
        withContext(ioDispatcher) {
            categoryOverrideDao.setOverride(
                CategoryOverrideEntity(
                    senderAddress = PhoneNumberNormalizer.canonicalKey(senderAddress),
                    category = category.name
                )
            )
        }
    }

    override suspend fun removeCategoryOverride(senderAddress: String) {
        withContext(ioDispatcher) {
            categoryOverrideDao.removeOverride(PhoneNumberNormalizer.canonicalKey(senderAddress))
        }
    }

    override suspend fun markConversationRead(threadId: Long, isRead: Boolean) {
        withContext(ioDispatcher) {
            if (isDefaultSmsApp()) {
                markSelfWrite()
                smsProviderReader.markAsReadInSystem(threadId, isRead)
            }

            val existing = threadStateDao.getThreadState(threadId)
            threadStateDao.setThreadState(
                ThreadStateEntity(
                    threadId = threadId,
                    isReadOverride = isRead,
                    isPinned = existing?.isPinned ?: false,
                    isArchived = existing?.isArchived ?: false,
                    draftText = existing?.draftText,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    override suspend fun markAllRead(threadIds: List<Long>) {
        withContext(ioDispatcher) {
            val now = System.currentTimeMillis()
            val isDefault = isDefaultSmsApp()
            if (isDefault && threadIds.isNotEmpty()) {
                markSelfWrite()
            }
            threadIds.distinct().forEach { threadId ->
                if (isDefault) {
                    smsProviderReader.markAsReadInSystem(threadId, true)
                }
                val existing = threadStateDao.getThreadState(threadId)
                threadStateDao.setThreadState(
                    ThreadStateEntity(
                        threadId = threadId,
                        isReadOverride = true,
                        isPinned = existing?.isPinned ?: false,
                        isArchived = existing?.isArchived ?: false,
                        draftText = existing?.draftText,
                        updatedAt = now
                    )
                )
            }
        }
    }

    override suspend fun togglePinConversation(threadId: Long, isPinned: Boolean) {
        withContext(ioDispatcher) {
            val existing = threadStateDao.getThreadState(threadId)
            threadStateDao.setThreadState(
                ThreadStateEntity(
                    threadId = threadId,
                    isReadOverride = existing?.isReadOverride,
                    isPinned = isPinned,
                    isArchived = existing?.isArchived ?: false,
                    draftText = existing?.draftText,
                    updatedAt = existing?.updatedAt ?: System.currentTimeMillis()
                )
            )
        }
    }

    override suspend fun setConversationArchived(threadId: Long, isArchived: Boolean) {
        withContext(ioDispatcher) {
            val existing = threadStateDao.getThreadState(threadId)
            threadStateDao.setThreadState(
                ThreadStateEntity(
                    threadId = threadId,
                    isReadOverride = existing?.isReadOverride,
                    isPinned = if (isArchived) false else (existing?.isPinned ?: false),
                    isArchived = isArchived,
                    draftText = existing?.draftText,
                    updatedAt = existing?.updatedAt ?: System.currentTimeMillis()
                )
            )
        }
    }

    override suspend fun saveDraft(threadId: Long, draftText: String?) {
        withContext(ioDispatcher) {
            val normalized = draftText?.trim()?.takeIf { it.isNotEmpty() }
            val existing = threadStateDao.getThreadState(threadId)
            threadStateDao.setThreadState(
                ThreadStateEntity(
                    threadId = threadId,
                    isReadOverride = existing?.isReadOverride,
                    isPinned = existing?.isPinned ?: false,
                    isArchived = existing?.isArchived ?: false,
                    draftText = normalized,
                    updatedAt = existing?.updatedAt ?: System.currentTimeMillis()
                )
            )
        }
    }

    override suspend fun getDraft(threadId: Long): String? {
        return withContext(ioDispatcher) {
            threadStateDao.getThreadState(threadId)?.draftText
        }
    }

    override suspend fun blockSender(address: String) {
        withContext(ioDispatcher) {
            val canonical = PhoneNumberNormalizer.canonicalKey(address)
            if (canonical.isEmpty()) return@withContext
            blockedSenderDao?.block(
                BlockedSenderEntity(
                    canonicalKey = canonical,
                    displayAddress = address.trim()
                )
            )
            if (isDefaultSmsApp() && PhoneNumberNormalizer.isNumericAddress(address)) {
                blockedNumberHelper.blockInSystem(address)
            }
        }
    }

    override suspend fun unblockSender(address: String) {
        withContext(ioDispatcher) {
            val canonical = PhoneNumberNormalizer.canonicalKey(address)
            if (canonical.isEmpty()) return@withContext
            blockedSenderDao?.unblock(canonical)
            if (isDefaultSmsApp() && PhoneNumberNormalizer.isNumericAddress(address)) {
                blockedNumberHelper.unblockInSystem(address)
            }
        }
    }

    override suspend fun sendSms(address: String, body: String, subscriptionId: Int?): SmsSendResult {
        return withContext(ioDispatcher) {
            val result = smsSender.sendSms(address, body, subscriptionId = subscriptionId)
            if (result is SmsSendResult.Queued) {
                refresh()
            }
            result
        }
    }

    override suspend fun retrySms(
        messageId: Long,
        address: String,
        body: String,
        subscriptionId: Int?
    ): SmsSendResult {
        return withContext(ioDispatcher) {
            val result = smsSender.sendSms(
                address,
                body,
                existingMessageId = messageId,
                subscriptionId = subscriptionId
            )
            if (result is SmsSendResult.Queued) {
                refresh()
            }
            result
        }
    }

    override suspend fun deleteMessage(messageId: Long): Boolean {
        return withContext(ioDispatcher) {
            val deleted = smsProviderReader.deleteMessage(messageId)
            if (deleted) {
                messageClassificationDao?.deleteById(messageId)
                refresh()
            }
            deleted
        }
    }

    override suspend fun deleteConversation(threadId: Long): Boolean {
        return withContext(ioDispatcher) {
            val deleted = smsProviderReader.deleteThread(threadId)
            if (deleted) {
                threadStateDao.removeThreadState(threadId)
                refresh()
            }
            deleted
        }
    }

    private suspend fun fetchRealMessagesIncremental(): List<SmsMessage> {
        val persistedMap = messageClassificationDao?.getAll()
            ?.associateBy { it.messageId }
            ?: emptyMap()
        val newlyClassified = mutableListOf<MessageClassificationEntity>()

        val rawSmsList = smsProviderReader.queryAllMessages()
        val smsMessages = rawSmsList.map { raw ->
            val contactInfo = if (SmsClassifier.isPhoneNumber(raw.address)) {
                contactReader.getContactInfo(raw.address)
            } else {
                null
            }

            val bodyHash = raw.body.hashCode()
            val cachedEntry = persistedMap[raw.id]
            val category = if (cachedEntry != null && cachedEntry.bodyHash == bodyHash) {
                SmsCategory.fromString(cachedEntry.category)
            } else {
                val computed = SmsClassifier.classify(
                    body = raw.body,
                    address = raw.address,
                    timestamp = raw.date,
                    userOverrideCategory = null
                )
                newlyClassified.add(
                    MessageClassificationEntity(
                        messageId = raw.id,
                        category = computed.name,
                        bodyHash = bodyHash
                    )
                )
                computed
            }

            // Only run regex OTP/Transaction extractors for messages classified in those categories
            val otpInfo = if (category == SmsCategory.OTPS) {
                OtpExtractor.extractOtp(raw.body, raw.address, raw.date)
            } else {
                null
            }
            val txInfo = if (category == SmsCategory.TRANSACTIONS) {
                TransactionExtractor.extractTransaction(raw.body)
            } else {
                null
            }

            SmsMessage(
                id = raw.id,
                threadId = raw.threadId,
                address = raw.address,
                senderName = contactInfo?.displayName,
                senderPhotoUri = contactInfo?.photoUri,
                body = raw.body,
                date = raw.date,
                isRead = raw.isRead,
                isFromMe = raw.isFromMe,
                deliveryStatus = raw.deliveryStatus,
                category = category,
                otpInfo = otpInfo,
                transactionInfo = txInfo
            )
        }

        if (newlyClassified.isNotEmpty() && messageClassificationDao != null) {
            newlyClassified.chunked(500).forEach { chunk ->
                messageClassificationDao.upsertAll(chunk)
            }
        }

        val mmsMessages = mmsProviderReader.queryAllMms().map { rawMms ->
            mapRawMms(rawMms, overrideCategory = null)
        }

        return (smsMessages + mmsMessages).sortedByDescending { it.date }
    }

    private fun fetchRealThreadMessages(
        threadId: Long,
        overrideMap: Map<String, SmsCategory>
    ): List<SmsMessage> {
        val rawList = smsProviderReader.queryMessagesForThread(threadId)
        val smsMessages = rawList.map { raw ->
            val contactInfo = if (SmsClassifier.isPhoneNumber(raw.address)) {
                contactReader.getContactInfo(raw.address)
            } else {
                null
            }

            val override = overrideMap[PhoneNumberNormalizer.canonicalKey(raw.address)]
            val category = SmsClassifier.classify(
                body = raw.body,
                address = raw.address,
                timestamp = raw.date,
                userOverrideCategory = override
            )
            val otpInfo = OtpExtractor.extractOtp(raw.body, raw.address, raw.date)
            val txInfo = TransactionExtractor.extractTransaction(raw.body)

            SmsMessage(
                id = raw.id,
                threadId = raw.threadId,
                address = raw.address,
                senderName = contactInfo?.displayName,
                senderPhotoUri = contactInfo?.photoUri,
                body = raw.body,
                date = raw.date,
                isRead = raw.isRead,
                isFromMe = raw.isFromMe,
                deliveryStatus = raw.deliveryStatus,
                category = category,
                otpInfo = otpInfo,
                transactionInfo = txInfo
            )
        }

        val mmsMessages = mmsProviderReader.queryMmsForThread(threadId).map { rawMms ->
            val override = overrideMap[PhoneNumberNormalizer.canonicalKey(rawMms.address)]
            mapRawMms(rawMms, overrideCategory = override)
        }

        return (smsMessages + mmsMessages).sortedBy { it.date }
    }

    private fun mapRawMms(
        rawMms: com.pinnacle.smsorganizer.data.provider.RawMms,
        overrideCategory: SmsCategory?
    ): SmsMessage {
        val contactInfo = if (SmsClassifier.isPhoneNumber(rawMms.address)) {
            contactReader.getContactInfo(rawMms.address)
        } else {
            null
        }
        val category = SmsClassifier.classify(
            body = rawMms.body,
            address = rawMms.address,
            timestamp = rawMms.dateMillis,
            userOverrideCategory = overrideCategory
        )
        return SmsMessage(
            // Use negative ID namespace so MMS IDs never collide with Telephony.Sms._ID keys
            id = -rawMms.mmsId.coerceAtLeast(1L),
            threadId = rawMms.threadId,
            address = rawMms.address,
            senderName = contactInfo?.displayName,
            senderPhotoUri = contactInfo?.photoUri,
            body = rawMms.body,
            date = rawMms.dateMillis,
            isRead = rawMms.isRead,
            isFromMe = rawMms.isFromMe,
            deliveryStatus = rawMms.deliveryStatus,
            isMms = true,
            attachments = rawMms.attachments,
            participants = rawMms.participants,
            category = category,
            otpInfo = OtpExtractor.extractOtp(rawMms.body, rawMms.address, rawMms.dateMillis),
            transactionInfo = TransactionExtractor.extractTransaction(rawMms.body)
        )
    }
}
