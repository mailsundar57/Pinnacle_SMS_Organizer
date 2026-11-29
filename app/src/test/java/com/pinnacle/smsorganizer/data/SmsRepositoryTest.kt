package com.pinnacle.smsorganizer.data

import com.pinnacle.smsorganizer.data.local.BlockedSenderDao
import com.pinnacle.smsorganizer.data.local.BlockedSenderEntity
import com.pinnacle.smsorganizer.data.local.CategoryOverrideDao
import com.pinnacle.smsorganizer.data.local.CategoryOverrideEntity
import com.pinnacle.smsorganizer.data.local.MessageClassificationDao
import com.pinnacle.smsorganizer.data.local.MessageClassificationEntity
import com.pinnacle.smsorganizer.data.local.ThreadStateDao
import com.pinnacle.smsorganizer.data.local.ThreadStateEntity
import com.pinnacle.smsorganizer.data.model.MmsAttachment
import com.pinnacle.smsorganizer.data.model.SmsCategory
import com.pinnacle.smsorganizer.data.model.SmsDeliveryStatus
import com.pinnacle.smsorganizer.data.provider.ContactInfo
import com.pinnacle.smsorganizer.data.provider.ContactReader
import com.pinnacle.smsorganizer.data.provider.MmsProviderReader
import com.pinnacle.smsorganizer.data.provider.RawMms
import com.pinnacle.smsorganizer.data.provider.RawSms
import com.pinnacle.smsorganizer.data.provider.SmsProviderReader
import com.pinnacle.smsorganizer.data.provider.SmsSendResult
import com.pinnacle.smsorganizer.data.provider.SmsSender
import com.pinnacle.smsorganizer.data.repository.SmsRepositoryImpl
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FakeCategoryOverrideDao : CategoryOverrideDao {
    private val overrides = MutableStateFlow<List<CategoryOverrideEntity>>(emptyList())

    override fun observeAllOverrides(): Flow<List<CategoryOverrideEntity>> = overrides

    override suspend fun getAllOverrides(): List<CategoryOverrideEntity> = overrides.value

    override suspend fun getOverrideForSender(senderAddress: String): CategoryOverrideEntity? {
        return overrides.value.firstOrNull { it.senderAddress.equals(senderAddress, ignoreCase = true) }
    }

    override suspend fun setOverride(override: CategoryOverrideEntity) {
        val current = overrides.value.filterNot { it.senderAddress.equals(override.senderAddress, ignoreCase = true) }
        overrides.value = current + override
    }

    override suspend fun removeOverride(senderAddress: String) {
        overrides.value = overrides.value.filterNot { it.senderAddress.equals(senderAddress, ignoreCase = true) }
    }

    override suspend fun clearAllOverrides() {
        overrides.value = emptyList()
    }
}

class FakeThreadStateDao : ThreadStateDao {
    private val states = MutableStateFlow<List<ThreadStateEntity>>(emptyList())

    override fun observeAllThreadStates(): Flow<List<ThreadStateEntity>> = states

    override suspend fun getAllThreadStates(): List<ThreadStateEntity> = states.value

    override suspend fun getThreadState(threadId: Long): ThreadStateEntity? {
        return states.value.firstOrNull { it.threadId == threadId }
    }

    override suspend fun setThreadState(state: ThreadStateEntity) {
        val current = states.value.filterNot { it.threadId == state.threadId }
        states.value = current + state
    }

    override suspend fun updateReadStatus(threadId: Long, isRead: Boolean, updatedAt: Long): Int {
        val existing = getThreadState(threadId)
        val newState = ThreadStateEntity(threadId, isReadOverride = isRead, isPinned = existing?.isPinned ?: false, updatedAt = updatedAt)
        setThreadState(newState)
        return 1
    }

    override suspend fun updatePinnedStatus(threadId: Long, isPinned: Boolean, updatedAt: Long): Int {
        val existing = getThreadState(threadId)
        val newState = ThreadStateEntity(threadId, isReadOverride = existing?.isReadOverride, isPinned = isPinned, updatedAt = updatedAt)
        setThreadState(newState)
        return 1
    }

    override suspend fun removeThreadState(threadId: Long) {
        states.value = states.value.filterNot { it.threadId == threadId }
    }
}

class FakeSmsProviderReader(
    private var hasPerm: Boolean = true,
    private var isDefault: Boolean = true,
    private val rawMessages: MutableList<RawSms> = mutableListOf()
) : SmsProviderReader(null) {

    var queryAllCount: Int = 0
        private set
    var queryThreadCount: Int = 0
        private set

    override fun hasReadSmsPermission(): Boolean = hasPerm
    override fun isDefaultSmsApp(): Boolean = isDefault
    override fun queryAllMessages(): List<RawSms> {
        queryAllCount += 1
        return if (hasPerm) rawMessages else emptyList()
    }
    override fun queryMessagesForThread(threadId: Long): List<RawSms> {
        queryThreadCount += 1
        return if (hasPerm) rawMessages.filter { it.threadId == threadId } else emptyList()
    }

    override fun markAsReadInSystem(threadId: Long, isRead: Boolean): Boolean {
        if (!isDefault) return false
        val idx = rawMessages.indexOfFirst { it.threadId == threadId }
        if (idx != -1) {
            rawMessages[idx] = rawMessages[idx].copy(isRead = isRead)
            return true
        }
        return false
    }

    override fun deleteMessage(messageId: Long): Boolean {
        if (!isDefault) return false
        return rawMessages.removeAll { it.id == messageId }
    }

    override fun deleteThread(threadId: Long): Boolean {
        if (!isDefault) return false
        return rawMessages.removeAll { it.threadId == threadId }
    }

    fun setMessages(messages: List<RawSms>) {
        rawMessages.clear()
        rawMessages.addAll(messages)
    }

    fun setPermission(granted: Boolean) {
        hasPerm = granted
    }

    fun setDefaultSmsApp(defaultApp: Boolean) {
        isDefault = defaultApp
    }
}

class FakeBlockedSenderDao : BlockedSenderDao {
    private val blocked = MutableStateFlow<List<BlockedSenderEntity>>(emptyList())

    override fun observeAllBlocked(): Flow<List<BlockedSenderEntity>> = blocked
    override suspend fun getAllBlocked(): List<BlockedSenderEntity> = blocked.value
    override suspend fun block(entity: BlockedSenderEntity) {
        blocked.value = blocked.value.filterNot { it.canonicalKey == entity.canonicalKey } + entity
    }
    override suspend fun unblock(canonicalKey: String) {
        blocked.value = blocked.value.filterNot { it.canonicalKey == canonicalKey }
    }
}

class FakeMessageClassificationDao : MessageClassificationDao {
    private val map = mutableMapOf<Long, MessageClassificationEntity>()
    var upsertCallCount: Int = 0
        private set

    override suspend fun getAll(): List<MessageClassificationEntity> = map.values.toList()
    override suspend fun upsertAll(entries: List<MessageClassificationEntity>) {
        upsertCallCount += 1
        entries.forEach { map[it.messageId] = it }
    }
    override suspend fun deleteById(messageId: Long) {
        map.remove(messageId)
    }
    override suspend fun clearAll() {
        map.clear()
    }
}

class FakeSmsSender : SmsSender(null) {
    data class Call(val address: String, val body: String, val existingMessageId: Long?, val subscriptionId: Int?)
    val calls = mutableListOf<Call>()
    var nextResult: SmsSendResult = SmsSendResult.Queued(null)

    override fun sendSms(
        phoneNumber: String,
        text: String,
        existingMessageId: Long?,
        subscriptionId: Int?
    ): SmsSendResult {
        calls.add(Call(phoneNumber, text, existingMessageId, subscriptionId))
        return nextResult
    }
}

class FakeMmsProviderReader(
    private val mmsMessages: MutableList<RawMms> = mutableListOf()
) : MmsProviderReader(null) {
    fun setMmsMessages(items: List<RawMms>) {
        mmsMessages.clear()
        mmsMessages.addAll(items)
    }

    override fun queryAllMms(limit: Int): List<RawMms> = mmsMessages.take(limit)
    override fun queryMmsForThread(threadId: Long): List<RawMms> =
        mmsMessages.filter { it.threadId == threadId }
}

class FakeContactReader : ContactReader(null) {
    private val contacts = mutableMapOf<String, ContactInfo>()

    fun addContact(phone: String, name: String, photoUri: String? = null) {
        contacts[com.pinnacle.smsorganizer.domain.classifier.PhoneNumberNormalizer.canonicalKey(phone)] =
            ContactInfo(displayName = name, photoUri = photoUri)
    }

    override fun getContactInfo(phoneNumber: String): ContactInfo? =
        contacts[com.pinnacle.smsorganizer.domain.classifier.PhoneNumberNormalizer.canonicalKey(phoneNumber)]

    override fun getContactName(phoneNumber: String): String? = getContactInfo(phoneNumber)?.displayName
}

@OptIn(ExperimentalCoroutinesApi::class)
class SmsRepositoryTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var categoryOverrideDao: FakeCategoryOverrideDao
    private lateinit var threadStateDao: FakeThreadStateDao
    private lateinit var blockedSenderDao: FakeBlockedSenderDao
    private lateinit var classificationDao: FakeMessageClassificationDao
    private lateinit var fakeSmsReader: FakeSmsProviderReader
    private lateinit var fakeMmsReader: FakeMmsProviderReader
    private lateinit var fakeContactReader: FakeContactReader
    private lateinit var fakeSmsSender: FakeSmsSender
    private lateinit var repository: SmsRepositoryImpl

    @Before
    fun setup() {
        categoryOverrideDao = FakeCategoryOverrideDao()
        threadStateDao = FakeThreadStateDao()
        blockedSenderDao = FakeBlockedSenderDao()
        classificationDao = FakeMessageClassificationDao()
        fakeSmsReader = FakeSmsProviderReader()
        fakeMmsReader = FakeMmsProviderReader()
        fakeContactReader = FakeContactReader()
        fakeSmsSender = FakeSmsSender()

        repository = SmsRepositoryImpl(
            smsProviderReader = fakeSmsReader,
            contactReader = fakeContactReader,
            categoryOverrideDao = categoryOverrideDao,
            threadStateDao = threadStateDao,
            smsSender = fakeSmsSender,
            mmsProviderReader = fakeMmsReader,
            blockedSenderDao = blockedSenderDao,
            messageClassificationDao = classificationDao,
            ioDispatcher = testDispatcher
        )
    }

    @Test
    fun testGetConversations_WithClassification() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        val testData = listOf(
            RawSms(1, 101, "GOOGLE", now - 1000, "G-123456 is your Google verification code", false, false),
            RawSms(2, 201, "HDFCBK", now - 2000, "Rs. 500 debited from A/C XX1234 at CAFE", true, false),
            RawSms(3, 301, "+1234567890", now - 3000, "Hey, are you coming to lunch?", true, false),
            RawSms(4, 401, "DOMINOS", now - 4000, "Flat 50% off on all pizzas! Shop now.", true, false)
        )
        fakeSmsReader.setMessages(testData)
        fakeContactReader.addContact("+1234567890", "Alice")

        val conversations = repository.getConversations().first()
        assertEquals(4, conversations.size)

        val otpConv = conversations.first { it.threadId == 101L }
        assertEquals(SmsCategory.OTPS, otpConv.category)

        val txConv = conversations.first { it.threadId == 201L }
        assertEquals(SmsCategory.TRANSACTIONS, txConv.category)

        val personalConv = conversations.first { it.threadId == 301L }
        assertEquals(SmsCategory.PERSONAL, personalConv.category)
        assertEquals("Alice", personalConv.senderName)

        val promoConv = conversations.first { it.threadId == 401L }
        assertEquals(SmsCategory.PROMOTIONS, promoConv.category)
    }

    @Test
    fun testUserCategoryOverride_OverridesClassifier() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        val testData = listOf(
            RawSms(1, 401, "DOMINOS", now, "Flat 50% off on pizza! Order now.", true, false)
        )
        fakeSmsReader.setMessages(testData)

        // Default classification: PROMOTIONS
        val initialConv = repository.getConversations().first().first()
        assertEquals(SmsCategory.PROMOTIONS, initialConv.category)

        // User overrides DOMINOS to PERSONAL
        repository.overrideCategory("DOMINOS", SmsCategory.PERSONAL)

        val updatedConv = repository.getConversations().first().first()
        assertEquals(SmsCategory.PERSONAL, updatedConv.category)
        assertTrue(updatedConv.hasUserCategoryOverride)
    }

    @Test
    fun testUserCategoryOverride_MatchesNormalizedPhoneVariants() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        fakeSmsReader.setMessages(
            listOf(RawSms(1, 405, "+91 98765 43210", now, "Hey there!", true, false))
        )
        fakeContactReader.addContact("09876543210", "Rahul", "content://contacts/photo/1")

        // Override using local 10-digit variant
        repository.overrideCategory("98765-43210", SmsCategory.TRANSACTIONS)

        val conv = repository.getConversations().first().first()
        assertEquals(SmsCategory.TRANSACTIONS, conv.category)
        assertEquals("Rahul", conv.senderName)
        assertEquals("content://contacts/photo/1", conv.senderPhotoUri)
    }

    @Test
    fun testMarkConversationRead_UpdatesLocalState() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        val testData = listOf(
            RawSms(1, 101, "GOOGLE", now, "G-123456 is your code", isRead = false, isFromMe = false)
        )
        fakeSmsReader.setMessages(testData)

        val initialConv = repository.getConversations().first().first()
        assertFalse(initialConv.isRead)

        // Mark as read
        repository.markConversationRead(101L, isRead = true)

        val updatedConv = repository.getConversations().first().first()
        assertTrue(updatedConv.isRead)
        assertEquals(0, updatedConv.unreadCount)
    }

    @Test
    fun testPinConversation_AppearsFirst() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        val testData = listOf(
            RawSms(1, 101, "GOOGLE", now, "Code 1", true, false),
            RawSms(2, 201, "HDFCBK", now - 5000, "Debit 2", true, false)
        )
        fakeSmsReader.setMessages(testData)

        // Initially 101 is newer so it's first
        var conversations = repository.getConversations().first()
        assertEquals(101L, conversations[0].threadId)

        // Pin 201
        repository.togglePinConversation(201L, isPinned = true)

        conversations = repository.getConversations().first()
        assertEquals(201L, conversations[0].threadId)
        assertTrue(conversations[0].isPinned)
    }

    @Test
    fun testCategoryFilter_ReturnsOnlyMatching() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        val testData = listOf(
            RawSms(1, 101, "GOOGLE", now, "G-123456 is your OTP code", false, false),
            RawSms(2, 201, "HDFCBK", now, "Rs 100 debited", true, false)
        )
        fakeSmsReader.setMessages(testData)

        val otpConversations = repository.getConversations(categoryFilter = SmsCategory.OTPS).first()
        assertEquals(1, otpConversations.size)
        assertEquals(101L, otpConversations[0].threadId)

        val txConversations = repository.getConversations(categoryFilter = SmsCategory.TRANSACTIONS).first()
        assertEquals(1, txConversations.size)
        assertEquals(201L, txConversations[0].threadId)
    }

    @Test
    fun testSearchQuery_MatchesSenderAndBody() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        val testData = listOf(
            RawSms(1, 101, "GOOGLE", now, "G-123456 is your code", false, false),
            RawSms(2, 201, "HDFCBK", now, "Coffee purchase Rs 200", true, false)
        )
        fakeSmsReader.setMessages(testData)

        val searchResult1 = repository.getConversations(searchQuery = "coffee").first()
        assertEquals(1, searchResult1.size)
        assertEquals(201L, searchResult1[0].threadId)

        val searchResult2 = repository.getConversations(searchQuery = "google").first()
        assertEquals(1, searchResult2.size)
        assertEquals(101L, searchResult2[0].threadId)
    }

    @Test
    fun testReadOnlyMode_ReadsMessagesWhenReadPermissionGrantedWithoutDefaultRole() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        fakeSmsReader.setPermission(true)
        fakeSmsReader.setDefaultSmsApp(false)
        fakeSmsReader.setMessages(
            listOf(
                RawSms(1, 701, "GOOGLE", now, "G-654321 is your Google verification code", isRead = false, isFromMe = false)
            )
        )

        assertTrue("READ_SMS alone should enable read-only mode", repository.hasSmsPermission())
        assertFalse("App should report non-default status", repository.isDefaultSmsApp())

        val conversations = repository.getConversations().first()
        assertEquals(1, conversations.size)
        assertEquals(701L, conversations.first().threadId)

        // Local read state should still work via Room even when not default SMS app
        repository.markConversationRead(701L, isRead = true)
        val updated = repository.getConversations().first().first()
        assertTrue(updated.isRead)
    }

    @Test
    fun testNoFakeSampleData_WhenPermissionDeniedAndDemoModeOff() = runTest(testDispatcher) {
        fakeSmsReader.setPermission(false)

        // Bug 0.2 fix: Must NOT silently show fake sample data unless demo mode is explicitly enabled
        val realConversations = repository.getConversations().first()
        assertTrue("Should return empty when permission is denied and demo mode is off", realConversations.isEmpty())

        repository.setDemoMode(true)
        val demoConversations = repository.getConversations().first()
        assertTrue("Should return sample conversations when demo mode is enabled", demoConversations.isNotEmpty())
    }

    @Test
    fun testNewMessageAfterMarkRead_ShowsAsUnread() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        val olderMsg = RawSms(1, 601, "+15551230000", now - 60_000L, "Older message", isRead = false, isFromMe = false)
        fakeSmsReader.setMessages(listOf(olderMsg))

        // Open/mark conversation as read at ~now
        repository.markConversationRead(601L, isRead = true)
        val afterRead = repository.getConversations().first().first()
        assertTrue(afterRead.isRead)
        assertEquals(0, afterRead.unreadCount)

        // New unread message arrives strictly AFTER the read override timestamp
        val newerMsg = RawSms(2, 601, "+15551230000", System.currentTimeMillis() + 5_000L, "Are you there?", isRead = false, isFromMe = false)
        fakeSmsReader.setMessages(listOf(olderMsg, newerMsg))
        repository.refresh()

        val afterNewArrival = repository.getConversations().first().first()
        assertFalse("New arrival after mark-read must appear unread", afterNewArrival.isRead)
        assertEquals(1, afterNewArrival.unreadCount)
    }

    @Test
    fun testConversationCategory_StableForBankWithExpiredOtpAndTransactions() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        val twoHoursAgo = now - 2 * 60 * 60 * 1000L
        fakeSmsReader.setMessages(
            listOf(
                RawSms(1, 602, "VK-HDFCBK", twoHoursAgo, "Rs. 500 debited from A/C XX1234", true, false),
                RawSms(2, 602, "VK-HDFCBK", twoHoursAgo + 1000L, "Rs. 1,200 debited from A/C XX1234", true, false),
                // Expired OTP (30 mins ago, 10 min validity) is newest message, but thread stays TRANSACTIONS
                RawSms(3, 602, "VK-HDFCBK", now - 30 * 60 * 1000L, "Your OTP for HDFC Bank is 492019. Valid for 10 mins.", true, false)
            )
        )

        val conv = repository.getConversations().first().first()
        assertEquals(SmsCategory.TRANSACTIONS, conv.category)

        // Dedicated OTP tab still surfaces the OTP message directly
        val otps = repository.getOtps().first()
        assertEquals(1, otps.size)
        assertEquals("492019", otps.first().otpInfo?.code)
    }

    @Test
    fun testSelfWriteSuppression_ActivatesOnSystemMarkRead() = runTest(testDispatcher) {
        fakeSmsReader.setDefaultSmsApp(true)
        assertFalse(repository.shouldSuppressExternalRefresh())

        repository.markConversationRead(101L, isRead = true)
        assertTrue(repository.shouldSuppressExternalRefresh())
    }

    @Test
    fun testDeliveryStatusPropagatedToThreadMessages() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        fakeSmsReader.setMessages(
            listOf(
                RawSms(1, 500, "+15551234567", now - 2000, "Sending...", true, true, SmsDeliveryStatus.SENDING),
                RawSms(2, 500, "+15551234567", now - 1000, "Failed msg", true, true, SmsDeliveryStatus.FAILED),
                RawSms(3, 500, "+15551234567", now, "Delivered", true, true, SmsDeliveryStatus.SENT)
            )
        )

        val msgs = repository.getMessagesForThread(500L).first()
        assertEquals(3, msgs.size)
        assertEquals(SmsDeliveryStatus.SENDING, msgs[0].deliveryStatus)
        assertEquals(SmsDeliveryStatus.FAILED, msgs[1].deliveryStatus)
        assertEquals(SmsDeliveryStatus.SENT, msgs[2].deliveryStatus)
    }

    @Test
    fun testSendAndRetrySms_DelegatesToSmsSender() = runTest(testDispatcher) {
        val sendResult = repository.sendSms("+15551234567", "Hello there")
        assertTrue(sendResult is SmsSendResult.Queued)
        assertEquals(1, fakeSmsSender.calls.size)
        assertEquals(null, fakeSmsSender.calls[0].existingMessageId)

        val retryResult = repository.retrySms(99L, "+15551234567", "Failed msg")
        assertTrue(retryResult is SmsSendResult.Queued)
        assertEquals(2, fakeSmsSender.calls.size)
        assertEquals(99L, fakeSmsSender.calls[1].existingMessageId)
    }

    @Test
    fun testDeleteMessageAndConversation_CleansUpThreadState() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        fakeSmsReader.setMessages(
            listOf(
                RawSms(1, 700, "+15550001111", now - 1000, "First", true, false),
                RawSms(2, 700, "+15550001111", now, "Second", true, false)
            )
        )
        repository.togglePinConversation(700L, true)
        assertNotNull(threadStateDao.getThreadState(700L))

        assertTrue(repository.deleteMessage(1L))
        assertEquals(1, repository.getMessagesForThread(700L).first().size)

        assertTrue(repository.deleteConversation(700L))
        assertTrue(repository.getMessagesForThread(700L).first().isEmpty())
        assertEquals(null, threadStateDao.getThreadState(700L))
    }

    @Test
    fun testCaching_AvoidsRedundantProviderQueriesOnOverrideAndPin() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        fakeSmsReader.setMessages(
            listOf(RawSms(1, 800, "HDFCBK", now, "Rs. 500 debited from A/C XX1234", true, false))
        )

        repository.getConversations().first()
        assertEquals(1, fakeSmsReader.queryAllCount)

        // Category override & pin should reuse cached classified messages without re-querying SQLite
        repository.overrideCategory("HDFCBK", SmsCategory.PERSONAL)
        repository.togglePinConversation(800L, true)
        val updated = repository.getConversations().first()
        assertEquals(1, fakeSmsReader.queryAllCount)
        assertEquals(SmsCategory.PERSONAL, updated.first().category)
        assertTrue(updated.first().isPinned)

        // Explicit refresh invalidates cache and re-queries
        repository.refresh()
        repository.getConversations().first()
        assertEquals(2, fakeSmsReader.queryAllCount)
    }

    @Test
    fun testFullThreadSearch_MatchesOlderMessageInThread() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        fakeSmsReader.setMessages(
            listOf(
                RawSms(1, 900, "+15550009999", now - 5000, "Here is the invoice #INV-9988 for your laptop", true, false),
                RawSms(2, 900, "+15550009999", now, "Thanks!", true, true)
            )
        )

        val results = repository.getConversations(searchQuery = "INV-9988").first()
        assertEquals(1, results.size)
        assertEquals(900L, results[0].threadId)
    }

    @Test
    fun testLargeInbox_2000MessagesGroupedAndSearchable() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        val messages = (1..2000).map { i ->
            val threadId = (i % 200).toLong() + 1L
            RawSms(
                id = i.toLong(),
                threadId = threadId,
                address = "+1555000${threadId.toString().padStart(4, '0')}",
                date = now - (2000 - i) * 1000L,
                body = if (i == 42) "Unique needle token XYZ-777" else "Regular message #$i",
                isRead = i % 3 != 0,
                isFromMe = i % 2 == 0
            )
        }
        fakeSmsReader.setMessages(messages)

        val all = repository.getConversations().first()
        assertEquals(200, all.size)

        val search = repository.getConversations(searchQuery = "XYZ-777").first()
        assertEquals(1, search.size)
    }

    @Test
    fun testMmsMergedWithSmsWithoutIdCollision() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        fakeSmsReader.setMessages(
            listOf(RawSms(1, 555, "+14155551234", now - 5000, "Sending you the photo", true, false))
        )
        fakeMmsReader.setMmsMessages(
            listOf(
                RawMms(
                    mmsId = 1, // Same numeric ID as SMS, must not collide!
                    threadId = 555,
                    address = "+14155551234",
                    participants = listOf("+14155551234", "+14155559999"),
                    dateMillis = now,
                    body = "Beach sunset photo",
                    isRead = false,
                    isFromMe = false,
                    deliveryStatus = SmsDeliveryStatus.NONE,
                    attachments = listOf(MmsAttachment(10, "content://mms/part/10", "image/jpeg", "sunset.jpg"))
                )
            )
        )

        val threadMsgs = repository.getMessagesForThread(555L).first()
        assertEquals(2, threadMsgs.size)
        assertEquals(1L, threadMsgs[0].id)
        assertEquals(-1L, threadMsgs[1].id)
        assertTrue(threadMsgs[1].isMms)
        assertEquals(1, threadMsgs[1].attachments.size)
        assertTrue(threadMsgs[1].attachments.first().isImage)

        val search = repository.getConversations(searchQuery = "sunset").first()
        assertEquals(1, search.size)
        assertEquals(555L, search.first().threadId)
    }

    @Test
    fun testArchiveDraftBlockAndMarkAllRead() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        fakeSmsReader.setMessages(
            listOf(
                RawSms(1, 11, "+91 98765 43210", now - 2000, "Hey!", false, false),
                RawSms(2, 12, "SPAM-CO", now - 1000, "Buy now!", false, false)
            )
        )

        // Save draft on thread 11
        repository.saveDraft(11L, "See you soon")
        assertEquals("See you soon", repository.getDraft(11L))
        assertEquals("See you soon", repository.getConversations().first().first { it.threadId == 11L }.draftText)

        // Archive thread 11: hidden from default inbox, visible when includeArchived = true
        repository.setConversationArchived(11L, true)
        assertEquals(1, repository.getConversations(includeArchived = false).first().size)
        assertEquals(2, repository.getConversations(includeArchived = true).first().size)
        repository.setConversationArchived(11L, false)

        // Block SPAM-CO: hidden from both active and archived inbox
        repository.blockSender("spam-co")
        assertEquals(1, repository.getConversations(includeArchived = true).first().size)

        // Unblock restores it
        repository.unblockSender("SPAM-CO")
        assertEquals(2, repository.getConversations(includeArchived = true).first().size)

        // Mark all read clears unread count across both threads
        repository.markAllRead(listOf(11L, 12L))
        val allAfterRead = repository.getConversations().first()
        assertTrue(allAfterRead.all { it.isRead && it.unreadCount == 0 })
    }

    @Test
    fun testPersistentClassificationCache_SkipsReclassificationAndServesThreadFromWarmCache() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        fakeSmsReader.setMessages(
            listOf(
                RawSms(1, 50, "HDFCBK", now - 2000, "Rs. 500 debited from A/C XX1234", true, false),
                RawSms(2, 50, "HDFCBK", now - 1000, "Rs. 700 debited from A/C XX1234", true, false)
            )
        )

        // First load classifies and persists both entries
        repository.getConversations().first()
        assertEquals(1, classificationDao.upsertCallCount)

        // Opening thread 50 reuses warm in-memory cache (0 per-thread SQLite queries!)
        val threadMsgs = repository.getMessagesForThread(50L).first()
        assertEquals(2, threadMsgs.size)
        assertEquals(0, fakeSmsReader.queryThreadCount)

        // Refresh with no new messages: Room cache hits for all messages, so 0 new upserts!
        repository.refresh()
        repository.getConversations().first()
        assertEquals(1, classificationDao.upsertCallCount)
    }
}
