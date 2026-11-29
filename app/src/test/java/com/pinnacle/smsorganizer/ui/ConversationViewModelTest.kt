package com.pinnacle.smsorganizer.ui

import com.pinnacle.smsorganizer.data.FakeCategoryOverrideDao
import com.pinnacle.smsorganizer.data.FakeContactReader
import com.pinnacle.smsorganizer.data.FakeSmsProviderReader
import com.pinnacle.smsorganizer.data.FakeSmsSender
import com.pinnacle.smsorganizer.data.FakeThreadStateDao
import com.pinnacle.smsorganizer.data.model.SmsCategory
import com.pinnacle.smsorganizer.data.model.SmsDeliveryStatus
import com.pinnacle.smsorganizer.data.provider.RawSms
import com.pinnacle.smsorganizer.data.provider.SmsSendResult
import com.pinnacle.smsorganizer.data.repository.SmsRepositoryImpl
import com.pinnacle.smsorganizer.ui.conversation.ConversationViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeSmsReader: FakeSmsProviderReader
    private lateinit var fakeSmsSender: FakeSmsSender
    private lateinit var repository: SmsRepositoryImpl
    private lateinit var viewModel: ConversationViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        fakeSmsReader = FakeSmsProviderReader()
        fakeSmsSender = FakeSmsSender()
        val now = System.currentTimeMillis()
        fakeSmsReader.setMessages(
            listOf(
                RawSms(101, 55, "+15559990000", now - 2000, "Hey!", isRead = false, isFromMe = false),
                RawSms(102, 55, "+15559990000", now - 1000, "Failed reply", isRead = true, isFromMe = true, deliveryStatus = SmsDeliveryStatus.FAILED)
            )
        )
        repository = SmsRepositoryImpl(
            smsProviderReader = fakeSmsReader,
            contactReader = FakeContactReader(),
            categoryOverrideDao = FakeCategoryOverrideDao(),
            threadStateDao = FakeThreadStateDao(),
            smsSender = fakeSmsSender,
            ioDispatcher = testDispatcher
        )
        viewModel = ConversationViewModel(55L, "+15559990000", repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun init_marksConversationAsReadAndLoadsMessages() = runTest(testDispatcher) {
        val collectJob = launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(2, state.messages.size)
        assertTrue(state.isRead)
        assertTrue(state.canSendSms)
        assertTrue(state.canDeleteSms)

        collectJob.cancel()
    }

    @Test
    fun readOnlyAndDemoMode_disableSendingAndDeleting() = runTest(testDispatcher) {
        val collectJob = launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        fakeSmsReader.setDefaultSmsApp(false)
        repository.refresh()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.canSendSms)
        assertFalse(viewModel.uiState.value.canDeleteSms)

        fakeSmsReader.setDefaultSmsApp(true)
        repository.setDemoMode(true)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.canSendSms)

        collectJob.cancel()
    }

    @Test
    fun sendMessage_ignoresBlankAndReportsQueuedOrError() = runTest(testDispatcher) {
        var queued = false
        var errorMsg: String? = null

        viewModel.sendMessage("   ", onQueued = { queued = true }, onError = { errorMsg = it })
        advanceUntilIdle()
        assertFalse(queued)
        assertEquals(0, fakeSmsSender.calls.size)

        viewModel.sendMessage("Hello!", onQueued = { queued = true }, onError = { errorMsg = it })
        advanceUntilIdle()
        assertTrue(queued)
        assertEquals(1, fakeSmsSender.calls.size)
        assertEquals("Hello!", fakeSmsSender.calls[0].body)

        fakeSmsSender.nextResult = SmsSendResult.Error("Permission denied")
        viewModel.sendMessage("Second", onError = { errorMsg = it })
        advanceUntilIdle()
        assertEquals("Permission denied", errorMsg)
    }

    @Test
    fun deleteMessageAndChangeCategory_updateState() = runTest(testDispatcher) {
        val collectJob = launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.changeCategory(SmsCategory.TRANSACTIONS)
        advanceUntilIdle()
        assertEquals(SmsCategory.TRANSACTIONS, viewModel.uiState.value.category)

        var deleted = false
        viewModel.deleteMessage(102L) { deleted = it }
        advanceUntilIdle()
        assertTrue(deleted)
        assertEquals(1, viewModel.uiState.value.messages.size)
        assertEquals(101L, viewModel.uiState.value.messages[0].id)

        collectJob.cancel()
    }
}
