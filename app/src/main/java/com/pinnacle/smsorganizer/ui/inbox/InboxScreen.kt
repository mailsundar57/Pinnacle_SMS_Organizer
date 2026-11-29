package com.pinnacle.smsorganizer.ui.inbox

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pinnacle.smsorganizer.PinnacleSmsApp
import com.pinnacle.smsorganizer.data.model.SmsCategory
import com.pinnacle.smsorganizer.diagnostics.SmsHandlerDiagnostics
import com.pinnacle.smsorganizer.domain.classifier.MonthlyTransactionSummary
import com.pinnacle.smsorganizer.domain.classifier.TransactionSummaryCalculator
import com.pinnacle.smsorganizer.ui.components.CategoryOverrideDialog
import com.pinnacle.smsorganizer.ui.components.DefaultSmsAppBanner
import com.pinnacle.smsorganizer.ui.components.EmptyStateView
import com.pinnacle.smsorganizer.ui.components.PermissionPrompt
import com.pinnacle.smsorganizer.ui.otp.OtpCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    viewModel: InboxViewModel,
    onRequestDefaultSms: () -> Unit,
    onRequestReadOnlyPermission: () -> Unit,
    onNavigateToConversation: (threadId: Long, address: String) -> Unit,
    onComposeNew: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var threadPendingDelete by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var senderPendingBlock by remember { mutableStateOf<Pair<String, String>?>(null) }

    Scaffold(
        floatingActionButton = {
            if (state.hasSmsPermission || state.isDemoMode) {
                FloatingActionButton(onClick = onComposeNew) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "New message"
                    )
                }
            }
        },
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                TopAppBar(
                    title = {
                        if (state.isSearchActive) {
                            OutlinedTextField(
                                value = state.searchQuery,
                                onValueChange = viewModel::onSearchQueryChanged,
                                placeholder = { Text("Search sender or message...") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 8.dp),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent
                                ),
                                shape = RoundedCornerShape(24.dp),
                                trailingIcon = {
                                    if (state.searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                                            Icon(imageVector = Icons.Default.Close, contentDescription = "Clear")
                                        }
                                    }
                                }
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (state.showArchived) "Archived" else "SMS Organizer",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )

                                if (state.isDemoMode) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.tertiaryContainer)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "Demo",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                    }
                                }
                            }
                        }
                    },
                    actions = {
                        if (state.isSearchActive) {
                            IconButton(onClick = { viewModel.setSearchActive(false) }) {
                                Icon(imageVector = Icons.Default.Close, contentDescription = "Close Search")
                            }
                        } else {
                            IconButton(onClick = { viewModel.setSearchActive(true) }) {
                                Icon(imageVector = Icons.Default.Search, contentDescription = "Search")
                            }

                            IconButton(onClick = viewModel::refresh) {
                                Icon(imageVector = Icons.Default.Refresh, contentDescription = "Refresh")
                            }

                            Box {
                                IconButton(onClick = { showMenu = true }) {
                                    Icon(imageVector = Icons.Default.MoreVert, contentDescription = "More")
                                }
                                DropdownMenu(
                                    expanded = showMenu,
                                    onDismissRequest = { showMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Mark all read") },
                                        onClick = {
                                            showMenu = false
                                            viewModel.markAllVisibleRead()
                                            Toast.makeText(context, "Marked visible conversations as read", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (state.showArchived) "Back to Inbox" else "Archived conversations") },
                                        onClick = {
                                            showMenu = false
                                            viewModel.toggleShowArchived()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (state.isDemoMode) "Disable Demo Mode" else "Enable Demo Mode") },
                                        onClick = {
                                            showMenu = false
                                            viewModel.toggleDemoMode()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Settings") },
                                        onClick = {
                                            showMenu = false
                                            onOpenSettings()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("SMS handler diagnostics") },
                                        onClick = {
                                            showMenu = false
                                            showDiagnostics = true
                                        }
                                    )
                                    if (!state.isDefaultSmsApp) {
                                        DropdownMenuItem(
                                            text = { Text("Set as Default SMS App") },
                                            onClick = {
                                                showMenu = false
                                                onRequestDefaultSms()
                                            }
                                        )
                                    } else {
                                        DropdownMenuItem(
                                            text = { Text("Review SMS permissions") },
                                            onClick = {
                                                showMenu = false
                                                onRequestDefaultSms()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )

                val tabs = listOf(
                    CategoryTabItem(null, "All", state.tabUnreadCounts[null] ?: 0),
                    CategoryTabItem(SmsCategory.PERSONAL, "Personal", state.tabUnreadCounts[SmsCategory.PERSONAL] ?: 0),
                    CategoryTabItem(SmsCategory.TRANSACTIONS, "Transactions", state.tabUnreadCounts[SmsCategory.TRANSACTIONS] ?: 0),
                    CategoryTabItem(SmsCategory.OTPS, "OTPs", state.tabUnreadCounts[SmsCategory.OTPS] ?: 0),
                    CategoryTabItem(SmsCategory.PROMOTIONS, "Promotions", state.tabUnreadCounts[SmsCategory.PROMOTIONS] ?: 0),
                    CategoryTabItem(SmsCategory.OTHER, "Other", state.tabUnreadCounts[SmsCategory.OTHER] ?: 0)
                )

                CategoryTabs(
                    selectedCategory = state.selectedCategory,
                    tabs = tabs,
                    onTabSelected = viewModel::selectCategory
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                if (state.hasSmsPermission) {
                    DefaultSmsAppBanner(
                        isDefaultSmsApp = state.isDefaultSmsApp,
                        onSetAsDefault = onRequestDefaultSms
                    )
                }
            }
        },
        modifier = modifier
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                state.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }

                !state.hasSmsPermission && !state.isDemoMode -> {
                    PermissionPrompt(
                        isDefaultSmsApp = state.isDefaultSmsApp,
                        onRequestDefaultSms = onRequestDefaultSms,
                        onRequestReadOnlyPermission = onRequestReadOnlyPermission,
                        onEnableDemoMode = viewModel::enableDemoMode
                    )
                }

                state.selectedCategory == SmsCategory.OTPS && !state.showArchived -> {
                    val app = context.applicationContext as? PinnacleSmsApp
                    val userSettings by (app?.preferences?.settings
                        ?: kotlinx.coroutines.flow.flowOf(com.pinnacle.smsorganizer.data.local.UserSettings()))
                        .collectAsState(initial = com.pinnacle.smsorganizer.data.local.UserSettings())
                    val visibleOtps = if (userSettings.hideExpiredOtps) {
                        state.recentOtps.filter { it.otpInfo?.isExpired() == false }
                    } else {
                        state.recentOtps
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            FilterChip(
                                selected = userSettings.hideExpiredOtps,
                                onClick = {
                                    app?.preferences?.setHideExpiredOtps(!userSettings.hideExpiredOtps)
                                },
                                label = { Text("Hide expired OTPs") }
                            )
                        }

                        if (visibleOtps.isEmpty()) {
                            EmptyStateView(
                                category = SmsCategory.OTPS,
                                isSearchActive = state.isSearchActive
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                items(visibleOtps, key = { it.id }) { otpMessage ->
                                    OtpCard(
                                        message = otpMessage,
                                        modifier = Modifier.padding(bottom = 12.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                state.conversations.isEmpty() -> {
                    EmptyStateView(
                        category = state.selectedCategory,
                        isSearchActive = state.isSearchActive
                    )
                }

                else -> {
                    val txSummaries = remember(state.selectedCategory, state.conversations) {
                        if (state.selectedCategory == SmsCategory.TRANSACTIONS && !state.showArchived) {
                            TransactionSummaryCalculator.summarizeConversationsCurrentMonth(state.conversations)
                        } else {
                            emptyList()
                        }
                    }

                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (txSummaries.isNotEmpty()) {
                            item(key = "monthly_tx_summary") {
                                MonthlyTransactionSummaryCard(summaries = txSummaries)
                            }
                        }
                        items(state.conversations, key = { it.threadId }) { conversation ->
                            ConversationItem(
                                conversation = conversation,
                                onClick = {
                                    onNavigateToConversation(conversation.threadId, conversation.address)
                                },
                                onToggleRead = {
                                    viewModel.markConversationRead(conversation.threadId, !conversation.isRead)
                                },
                                onTogglePin = {
                                    viewModel.togglePin(conversation.threadId, conversation.isPinned)
                                },
                                onChangeCategory = {
                                    viewModel.openCategoryOverride(conversation.address, conversation.category)
                                },
                                onToggleArchive = {
                                    viewModel.setArchived(conversation.threadId, !conversation.isArchived)
                                    Toast.makeText(
                                        context,
                                        if (conversation.isArchived) "Unarchived" else "Archived",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onBlock = {
                                    senderPendingBlock = conversation.address to conversation.displayTitle
                                },
                                onDelete = if (state.isDefaultSmsApp && !state.isDemoMode) {
                                    { threadPendingDelete = conversation.threadId to conversation.displayTitle }
                                } else null
                            )
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                                thickness = 0.5.dp,
                                modifier = Modifier.padding(start = 74.dp)
                            )
                        }
                    }
                }
            }

            state.senderForOverride?.let { (address, category) ->
                CategoryOverrideDialog(
                    senderAddress = address,
                    currentCategory = category,
                    onCategorySelected = viewModel::applyCategoryOverride,
                    onDismissRequest = viewModel::dismissCategoryOverride
                )
            }
        }
    }

    if (showDiagnostics) {
        val report = SmsHandlerDiagnostics.inspect(context).toDisplayText()
        AlertDialog(
            onDismissRequest = { showDiagnostics = false },
            title = { Text("SMS handler diagnostics") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(report, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { showDiagnostics = false }) { Text("Close") }
            }
        )
    }

    threadPendingDelete?.let { (threadId, title) ->
        AlertDialog(
            onDismissRequest = { threadPendingDelete = null },
            title = { Text("Delete conversation?") },
            text = { Text("All messages with $title will be permanently deleted from your device.") },
            confirmButton = {
                TextButton(onClick = {
                    threadPendingDelete = null
                    viewModel.deleteConversation(threadId) { deleted ->
                        Toast.makeText(
                            context,
                            if (deleted) "Conversation deleted" else "Could not delete conversation",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { threadPendingDelete = null }) { Text("Cancel") }
            }
        )
    }

    senderPendingBlock?.let { (address, title) ->
        AlertDialog(
            onDismissRequest = { senderPendingBlock = null },
            title = { Text("Block $title?") },
            text = { Text("Conversations from this sender will be hidden from your inbox. You can unblock them anytime in Settings.") },
            confirmButton = {
                TextButton(onClick = {
                    senderPendingBlock = null
                    viewModel.blockSender(address)
                    Toast.makeText(context, "Sender blocked", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Block", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { senderPendingBlock = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun MonthlyTransactionSummaryCard(summaries: List<MonthlyTransactionSummary>) {
    val primary = summaries.firstOrNull() ?: return
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "This Month's Summary (${primary.transactionCount} recent alerts)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Spent / Debited",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f)
                    )
                    Text(
                        text = "${primary.currency}${"%.2f".format(primary.totalDebited)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Received / Credited",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f)
                    )
                    Text(
                        text = "${primary.currency}${"%.2f".format(primary.totalCredited)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
