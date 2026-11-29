package com.pinnacle.smsorganizer.ui.conversation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pinnacle.smsorganizer.PinnacleSmsApp
import com.pinnacle.smsorganizer.data.model.SmsMessage
import com.pinnacle.smsorganizer.data.provider.SimSubscription
import com.pinnacle.smsorganizer.data.receiver.ActiveConversationTracker
import com.pinnacle.smsorganizer.domain.classifier.DateHeaderFormatter
import com.pinnacle.smsorganizer.domain.classifier.PhoneNumberNormalizer
import com.pinnacle.smsorganizer.domain.classifier.SmsSegmentCalculator
import com.pinnacle.smsorganizer.ui.components.CategoryBadge
import com.pinnacle.smsorganizer.ui.components.CategoryOverrideDialog
import com.pinnacle.smsorganizer.ui.compose.ComposeSmsActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(
    viewModel: ConversationViewModel,
    onNavigateBack: () -> Unit,
    onRequestDefaultSms: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val app = context.applicationContext as? PinnacleSmsApp
    val activeSims = remember { app?.simSubscriptionReader?.getActiveSubscriptions().orEmpty() }
    var selectedSimIndex by remember { mutableStateOf(0) }
    val selectedSim: SimSubscription? = activeSims.getOrNull(selectedSimIndex)
    val listState = rememberLazyListState()
    var showMenu by remember { mutableStateOf(false) }
    var selectedMessageForActions by remember { mutableStateOf<SmsMessage?>(null) }
    var messageForDetails by remember { mutableStateOf<SmsMessage?>(null) }
    var messagePendingDelete by remember { mutableStateOf<SmsMessage?>(null) }
    var showDeleteThreadDialog by remember { mutableStateOf(false) }
    var showBlockDialog by remember { mutableStateOf(false) }
    var visibleMessageLimit by remember(state.threadId) { mutableStateOf(100) }

    // Track active thread & clear any pending notifications for this thread
    DisposableEffect(state.threadId) {
        ActiveConversationTracker.setActiveThread(state.threadId)
        ActiveConversationTracker.cancelNotificationForThread(context, state.threadId)
        onDispose {
            if (ActiveConversationTracker.getActiveThread() == state.threadId) {
                ActiveConversationTracker.setActiveThread(null)
            }
        }
    }

    // Scroll to bottom when messages are loaded
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.size - 1)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.senderName ?: state.address,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (state.senderName != null && state.senderName != state.address) {
                                Text(
                                    text = state.address,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        CategoryBadge(
                            category = state.category,
                            onClick = viewModel::openCategoryDialog
                        )
                    }
                },
                actions = {
                    if (PhoneNumberNormalizer.isNumericAddress(state.address)) {
                        IconButton(onClick = {
                            val dialUri = Uri.fromParts(
                                "tel",
                                PhoneNumberNormalizer.normalizeForDialing(state.address),
                                null
                            )
                            context.startActivity(Intent(Intent.ACTION_DIAL, dialUri))
                        }) {
                            Icon(
                                imageVector = Icons.Default.Phone,
                                contentDescription = "Call"
                            )
                        }
                    }

                    IconButton(onClick = viewModel::toggleReadStatus) {
                        Icon(
                            imageVector = Icons.Default.MarkEmailUnread,
                            contentDescription = if (state.isRead) "Mark Unread" else "Mark Read"
                        )
                    }

                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(imageVector = Icons.Default.MoreVert, contentDescription = "Menu")
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            if (state.senderName == null && PhoneNumberNormalizer.isNumericAddress(state.address)) {
                                DropdownMenuItem(
                                    text = { Text("Add to Contacts") },
                                    onClick = {
                                        showMenu = false
                                        val insertIntent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                                            type = ContactsContract.RawContacts.CONTENT_TYPE
                                            putExtra(ContactsContract.Intents.Insert.PHONE, state.address)
                                        }
                                        context.startActivity(insertIntent)
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(if (state.isRead) "Mark as Unread" else "Mark as Read") },
                                onClick = {
                                    showMenu = false
                                    viewModel.toggleReadStatus()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Change Category") },
                                onClick = {
                                    showMenu = false
                                    viewModel.openCategoryDialog()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Archive Conversation") },
                                onClick = {
                                    showMenu = false
                                    viewModel.archiveConversation {
                                        Toast.makeText(context, "Conversation archived", Toast.LENGTH_SHORT).show()
                                        onNavigateBack()
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Block Sender") },
                                onClick = {
                                    showMenu = false
                                    showBlockDialog = true
                                }
                            )
                            if (state.canDeleteSms) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Delete Conversation",
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        showDeleteThreadDialog = true
                                    }
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            if (state.canSendSms) {
                InlineReplyBar(
                    draftText = state.draftText,
                    onDraftChanged = viewModel::onDraftChanged,
                    activeSims = activeSims,
                    selectedSim = selectedSim,
                    onCycleSim = {
                        if (activeSims.isNotEmpty()) {
                            selectedSimIndex = (selectedSimIndex + 1) % activeSims.size
                        }
                    },
                    onSend = {
                        val toSend = state.draftText
                        viewModel.sendMessage(
                            body = toSend,
                            subscriptionId = selectedSim?.subscriptionId,
                            onQueued = {
                                Toast.makeText(context, "SMS queued for sending.", Toast.LENGTH_SHORT).show()
                            },
                            onError = { reason ->
                                Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
                            }
                        )
                    }
                )
            } else {
                ReadOnlyReplyBanner(
                    isDemoMode = state.isDemoMode,
                    onRequestDefaultSms = onRequestDefaultSms
                )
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
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "SMS permission is required to view this conversation.",
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = onRequestDefaultSms) {
                            Text("Grant SMS Access")
                        }
                    }
                }

                else -> {
                    val allMessages = state.messages
                    val hasOlder = allMessages.size > visibleMessageLimit
                    val visibleMessages = if (hasOlder) {
                        allMessages.takeLast(visibleMessageLimit)
                    } else {
                        allMessages
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (hasOlder) {
                            item(key = "load_older_header") {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                ) {
                                    TextButton(onClick = { visibleMessageLimit += 100 }) {
                                        Text("Load older messages (${allMessages.size - visibleMessages.size} more)")
                                    }
                                }
                            }
                        }
                        items(
                            count = visibleMessages.size,
                            key = { idx -> visibleMessages[idx].id }
                        ) { idx ->
                            val message = visibleMessages[idx]
                            val showDateHeader = idx == 0 ||
                                DateHeaderFormatter.dayBucketKey(visibleMessages[idx - 1].date) !=
                                DateHeaderFormatter.dayBucketKey(message.date)

                            if (showDateHeader) {
                                DateSeparatorHeader(timestampMillis = message.date)
                            }

                            MessageBubble(
                                message = message,
                                onRetry = if (state.canSendSms) {
                                    { failedMessage ->
                                        viewModel.retryMessage(
                                            failedMessage,
                                            subscriptionId = selectedSim?.subscriptionId
                                        ) { reason ->
                                            Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                } else null,
                                onLongPress = { msg ->
                                    selectedMessageForActions = msg
                                }
                            )
                        }
                    }
                }
            }

            if (state.showCategoryDialog) {
                CategoryOverrideDialog(
                    senderAddress = state.address,
                    currentCategory = state.category,
                    onCategorySelected = viewModel::changeCategory,
                    onDismissRequest = viewModel::dismissCategoryDialog
                )
            }
        }
    }

    // Message long-press action menu (Copy, Share, Details, Delete)
    selectedMessageForActions?.let { msg ->
        AlertDialog(
            onDismissRequest = { selectedMessageForActions = null },
            title = { Text("Message options") },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ListItem(
                        headlineContent = { Text("Copy text") },
                        leadingContent = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                        modifier = Modifier.clickable {
                            selectedMessageForActions = null
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("SMS", msg.body))
                            Toast.makeText(context, "Message copied", Toast.LENGTH_SHORT).show()
                        }
                    )
                    ListItem(
                        headlineContent = { Text("Forward") },
                        leadingContent = { Icon(Icons.AutoMirrored.Filled.Forward, contentDescription = null) },
                        modifier = Modifier.clickable {
                            selectedMessageForActions = null
                            context.startActivity(
                                Intent(context, ComposeSmsActivity::class.java).apply {
                                    putExtra(Intent.EXTRA_TEXT, msg.body)
                                }
                            )
                        }
                    )
                    ListItem(
                        headlineContent = { Text("Share") },
                        leadingContent = { Icon(Icons.Default.Share, contentDescription = null) },
                        modifier = Modifier.clickable {
                            selectedMessageForActions = null
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, msg.body)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Share message"))
                        }
                    )
                    ListItem(
                        headlineContent = { Text("Message details") },
                        leadingContent = { Icon(Icons.Default.Info, contentDescription = null) },
                        modifier = Modifier.clickable {
                            selectedMessageForActions = null
                            messageForDetails = msg
                        }
                    )
                    if (state.canDeleteSms) {
                        ListItem(
                            headlineContent = {
                                Text("Delete", color = MaterialTheme.colorScheme.error)
                            },
                            leadingContent = {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            modifier = Modifier.clickable {
                                selectedMessageForActions = null
                                messagePendingDelete = msg
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedMessageForActions = null }) { Text("Close") }
            }
        )
    }

    // Message details dialog
    messageForDetails?.let { msg ->
        val formattedTime = remember(msg.date) {
            SimpleDateFormat("MMM d, yyyy • h:mm:ss a", Locale.getDefault()).format(Date(msg.date))
        }
        AlertDialog(
            onDismissRequest = { messageForDetails = null },
            title = { Text("Message details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Type: ${if (msg.isFromMe) "Sent SMS" else "Received SMS"}")
                    Text("Address: ${msg.address}")
                    Text("Time: $formattedTime")
                    Text("Category: ${msg.category.title}")
                    if (msg.isFromMe) {
                        Text("Status: ${msg.deliveryStatus.name}")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { messageForDetails = null }) { Text("Close") }
            }
        )
    }

    messagePendingDelete?.let { msg ->
        AlertDialog(
            onDismissRequest = { messagePendingDelete = null },
            title = { Text("Delete message?") },
            text = { Text("This SMS message will be permanently deleted from your device.") },
            confirmButton = {
                TextButton(onClick = {
                    messagePendingDelete = null
                    viewModel.deleteMessage(msg.id) { deleted ->
                        Toast.makeText(
                            context,
                            if (deleted) "Message deleted" else "Could not delete message",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { messagePendingDelete = null }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteThreadDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteThreadDialog = false },
            title = { Text("Delete conversation?") },
            text = { Text("All messages in this conversation will be permanently deleted from your device.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteThreadDialog = false
                    viewModel.deleteConversation { deleted ->
                        Toast.makeText(
                            context,
                            if (deleted) "Conversation deleted" else "Could not delete conversation",
                            Toast.LENGTH_SHORT
                        ).show()
                        if (deleted) onNavigateBack()
                    }
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteThreadDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showBlockDialog) {
        AlertDialog(
            onDismissRequest = { showBlockDialog = false },
            title = { Text("Block sender?") },
            text = {
                Text(
                    "Messages from ${state.senderName ?: state.address} will be hidden from your inbox. " +
                        "You can unblock senders anytime in Settings."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showBlockDialog = false
                    viewModel.blockSender {
                        Toast.makeText(context, "Sender blocked", Toast.LENGTH_SHORT).show()
                        onNavigateBack()
                    }
                }) {
                    Text("Block", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBlockDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DateSeparatorHeader(timestampMillis: Long) {
    val label = remember(timestampMillis) { DateHeaderFormatter.formatDateHeader(timestampMillis) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun ReadOnlyReplyBanner(
    isDemoMode: Boolean,
    onRequestDefaultSms: () -> Unit
) {
    Surface(
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    text = if (isDemoMode) {
                        "Demo mode — Sending is disabled."
                    } else {
                        "Read-only mode — Set as default SMS app to reply."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (!isDemoMode) {
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(onClick = onRequestDefaultSms) {
                        Text("Set default")
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineReplyBar(
    draftText: String,
    onDraftChanged: (String) -> Unit,
    activeSims: List<SimSubscription> = emptyList(),
    selectedSim: SimSubscription? = null,
    onCycleSim: () -> Unit = {},
    onSend: () -> Unit
) {
    val segmentInfo = remember(draftText) { SmsSegmentCalculator.calculate(draftText) }

    Surface(
        tonalElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            if (activeSims.size > 1 && selectedSim != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AssistChip(
                        onClick = onCycleSim,
                        label = { Text(selectedSim.label, style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = {
                            Icon(Icons.Default.SimCard, contentDescription = "Switch SIM")
                        }
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = onDraftChanged,
                    placeholder = { Text("Text message") },
                    maxLines = 4,
                    shape = RoundedCornerShape(24.dp),
                    supportingText = if (draftText.isNotEmpty()) {
                        {
                            val encoding = if (segmentInfo.isUnicode) "Unicode" else "GSM"
                            Text(
                                "${segmentInfo.remainingInCurrentSegment} left • " +
                                    "${segmentInfo.segmentCount} SMS ($encoding)"
                            )
                        }
                    } else null,
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(8.dp))

                FilledIconButton(
                    onClick = onSend,
                    enabled = draftText.isNotBlank(),
                    modifier = Modifier.padding(bottom = if (draftText.isNotEmpty()) 20.dp else 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send SMS"
                    )
                }
            }
        }
    }
}
