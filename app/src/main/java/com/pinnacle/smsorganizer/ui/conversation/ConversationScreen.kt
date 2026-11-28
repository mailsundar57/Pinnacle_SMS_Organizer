package com.pinnacle.smsorganizer.ui.conversation

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pinnacle.smsorganizer.data.model.SmsMessage
import com.pinnacle.smsorganizer.domain.classifier.SmsSegmentCalculator
import com.pinnacle.smsorganizer.ui.components.CategoryBadge
import com.pinnacle.smsorganizer.ui.components.CategoryOverrideDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(
    viewModel: ConversationViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var showMenu by remember { mutableStateOf(false) }
    var draftText by remember { mutableStateOf("") }
    var messagePendingDelete by remember { mutableStateOf<SmsMessage?>(null) }
    var showDeleteThreadDialog by remember { mutableStateOf(false) }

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
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            InlineReplyBar(
                draftText = draftText,
                onDraftChanged = { draftText = it },
                onSend = {
                    val toSend = draftText
                    viewModel.sendMessage(
                        body = toSend,
                        onQueued = {
                            draftText = ""
                            Toast.makeText(context, "SMS queued for sending.", Toast.LENGTH_SHORT).show()
                        },
                        onError = { reason ->
                            Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
                        }
                    )
                }
            )
        },
        modifier = modifier
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (state.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.messages, key = { it.id }) { message ->
                        MessageBubble(
                            message = message,
                            onRetry = { failedMessage ->
                                viewModel.retryMessage(failedMessage) { reason ->
                                    Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
                                }
                            },
                            onLongPressDelete = { msg ->
                                messagePendingDelete = msg
                            }
                        )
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
}

@Composable
private fun InlineReplyBar(
    draftText: String,
    onDraftChanged: (String) -> Unit,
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
