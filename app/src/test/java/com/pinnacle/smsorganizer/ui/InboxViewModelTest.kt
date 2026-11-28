package com.pinnacle.smsorganizer.ui

import com.pinnacle.smsorganizer.data.FakeCategoryOverrideDao
import com.pinnacle.smsorganizer.data.FakeContactReader
import com.pinnacle.smsorganizer.data.FakeSmsProviderReader
import com.pinnacle.smsorganizer.data.FakeSmsSender
import com.pinnacle.smsorganizer.data.FakeThreadStateDao
import com.pinnacle.smsorganizer.data.model.SmsCategory
import com.pinnacle.smsorganizer.data.provider.RawSms
import com.pinnacle.smsorganizer.data.repository.SmsRepositoryImpl
import com.pinnacle.smsorganizer.ui.inbox.InboxViewModel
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InboxViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeSmsReader: FakeSmsProviderReader
    private lateinit var repository: SmsRepositoryImpl
    private lateinit var viewModel: InboxViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        fakeSmsReader = FakeSmsProviderReader()
        val now = System.currentTimeMillis()
        fakeSmsReader.setMessages(
            listOf(
                RawSms(1, 10, "GOOGLE", now - 1000, "G-123456 is your Google verification code", false, false),
                RawSms(2, 20, "HDFCBK", now - 2000, "Rs. 500 debited from A/C XX1234", false, false),
                RawSms(3, 30, "+15550001234", now - 3000, "Hey, see you at dinner!", true, false)
            )
        )
        repository = SmsRepositoryImpl(
            smsProviderReader = fakeSmsReader,
            contactReader = FakeContactReader(),
            categoryOverrideDao = FakeCategoryOverrideDao(),
            threadStateDao = FakeThreadStateDao(),
            smsSender = FakeSmsSender(),
            ioDispatcher = testDispatcher
        )
        viewModel = InboxViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun uiState_computesUnreadCountsAndFiltersByCategoryAndSearch() = runTest(testDispatcher) {
        val collectJob = launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        val initial = viewModel.uiState.value
        assertFalse(initial.isLoading)
        assertEquals(3, initial.conversations.size)
        assertEquals(2, initial.tabUnreadCounts[null])
        assertEquals(1, initial.tabUnreadCounts[SmsCategory.OTPS])
        assertEquals(1, initial.tabUnreadCounts[SmsCategory.TRANSACTIONS])
        assertEquals(0, initial.tabUnreadCounts[SmsCategory.PERSONAL])

        viewModel.selectCategory(SmsCategory.TRANSACTIONS)
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.conversations.size)
        assertEquals(20L, viewModel.uiState.value.conversations[0].threadId)

        viewModel.selectCategory(null)
        viewModel.onSearchQueryChanged("dinner")
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.conversations.size)
        assertEquals(30L, viewModel.uiState.value.conversations[0].threadId)

        collectJob.cancel()
    }

    @Test
    fun categoryOverrideDialog_appliesAndDismisses() = runTest(testDispatcher) {
        val collectJob = launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.openCategoryOverride("HDFCBK", SmsCategory.TRANSACTIONS)
        advanceUntilIdle()
        assertEquals("HDFCBK" to SmsCategory.TRANSACTIONS, viewModel.uiState.value.senderForOverride)

        viewModel.applyCategoryOverride(SmsCategory.PERSONAL)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.senderForOverride)
        val hdfc = viewModel.uiState.value.conversations.first { it.threadId == 20L }
        assertEquals(SmsCategory.PERSONAL, hdfc.category)

        collectJob.cancel()
    }

    @Test
    fun deleteConversation_removesThreadFromInbox() = runTest(testDispatcher) {
        val collectJob = launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        var deletedResult = false
        viewModel.deleteConversation(20L) { deletedResult = it }
        advanceUntilIdle()

        assertTrue(deletedResult)
        assertEquals(2, viewModel.uiState.value.conversations.size)
        assertTrue(viewModel.uiState.value.conversations.none { it.threadId == 20L })

        collectJob.cancel()
    }
}
