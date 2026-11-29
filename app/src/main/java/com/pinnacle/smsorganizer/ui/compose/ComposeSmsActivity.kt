package com.pinnacle.smsorganizer.ui.compose

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Telephony
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.pinnacle.smsorganizer.PinnacleSmsApp
import com.pinnacle.smsorganizer.data.provider.ContactSearchResult
import com.pinnacle.smsorganizer.data.provider.SmsSendResult
import com.pinnacle.smsorganizer.data.provider.SmsSender
import com.pinnacle.smsorganizer.data.provider.SmsUriParser
import com.pinnacle.smsorganizer.domain.classifier.SmsSegmentCalculator
import com.pinnacle.smsorganizer.ui.theme.PinnacleSMSOrganizerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ComposeSmsActivity : ComponentActivity() {

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as? PinnacleSmsApp

        // Parse recipient and message body from intent
        var initialRecipient = SmsUriParser.parseRecipientsFromUri(intent?.dataString)
            .joinToString(", ")
        var initialBody = ""

        if (intent?.hasExtra("address") == true) {
            initialRecipient = intent.getStringExtra("address") ?: initialRecipient
        }
        if (intent?.hasExtra(Intent.EXTRA_TEXT) == true) {
            initialBody = intent.getStringExtra(Intent.EXTRA_TEXT) ?: ""
        }
        if (intent?.hasExtra("sms_body") == true) {
            initialBody = intent.getStringExtra("sms_body") ?: initialBody
        }

        setContent {
            PinnacleSMSOrganizerTheme {
                var recipient by remember { mutableStateOf(initialRecipient) }
                var messageBody by remember { mutableStateOf(initialBody) }
                var hasContactsPerm by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(
                            this,
                            Manifest.permission.READ_CONTACTS
                        ) == PackageManager.PERMISSION_GRANTED
                    )
                }
                var suggestions by remember { mutableStateOf<List<ContactSearchResult>>(emptyList()) }

                val contactsPermLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    hasContactsPerm = granted
                    if (granted) {
                        app?.let { lifecycleScope.launch { it.repository.refresh() } }
                    }
                }

                val pickPhoneLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    val uri = result.data?.data ?: return@rememberLauncherForActivityResult
                    val projection = arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    try {
                        contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val number = cursor.getString(0)
                                if (!number.isNullOrBlank()) {
                                    recipient = number
                                    suggestions = emptyList()
                                }
                            }
                        }
                    } catch (_: Exception) {
                        Toast.makeText(this, "Could not read selected contact", Toast.LENGTH_SHORT).show()
                    }
                }

                LaunchedEffect(recipient, hasContactsPerm) {
                    val query = recipient.substringAfterLast(',').substringAfterLast(';').trim()
                    suggestions = if (hasContactsPerm && query.length >= 2) {
                        withContext(Dispatchers.IO) {
                            app?.contactReader?.searchContacts(query) ?: emptyList()
                        }
                    } else {
                        emptyList()
                    }
                }

                val segmentInfo = remember(messageBody) { SmsSegmentCalculator.calculate(messageBody) }

                Scaffold(
                    topBar = {
                        TopAppBar(
                            navigationIcon = {
                                IconButton(onClick = { finish() }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back"
                                    )
                                }
                            },
                            title = { Text("New Message") }
                        )
                    }
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(16.dp)
                    ) {
                        OutlinedTextField(
                            value = recipient,
                            onValueChange = { recipient = it },
                            label = { Text("To (Name or phone number)") },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(onClick = {
                                    val pickIntent = Intent(
                                        Intent.ACTION_PICK,
                                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                                    )
                                    pickPhoneLauncher.launch(pickIntent)
                                }) {
                                    Icon(
                                        imageVector = Icons.Default.Contacts,
                                        contentDescription = "Pick contact"
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )

                        if (!hasContactsPerm) {
                            TextButton(
                                onClick = { contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS) }
                            ) {
                                Text("Enable contact suggestions (optional)")
                            }
                        }

                        if (suggestions.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 200.dp)
                            ) {
                                LazyColumn {
                                    items(suggestions) { item ->
                                        ListItem(
                                            headlineContent = { Text(item.displayName) },
                                            supportingContent = { Text(item.phoneNumber) },
                                            leadingContent = {
                                                Icon(Icons.Default.Person, contentDescription = null)
                                            },
                                            modifier = Modifier.clickable {
                                                recipient = item.phoneNumber
                                                suggestions = emptyList()
                                            }
                                        )
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        OutlinedTextField(
                            value = messageBody,
                            onValueChange = { messageBody = it },
                            label = { Text("Message") },
                            supportingText = if (messageBody.isNotEmpty()) {
                                {
                                    val encoding = if (segmentInfo.isUnicode) "Unicode" else "GSM"
                                    Text(
                                        "${segmentInfo.remainingInCurrentSegment} left • " +
                                            "${segmentInfo.segmentCount} SMS ($encoding)"
                                    )
                                }
                            } else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Button(
                            onClick = {
                                sendSms(recipient, messageBody)
                            },
                            enabled = recipient.isNotBlank() && messageBody.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            Icon(imageVector = Icons.AutoMirrored.Filled.Send, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Send SMS")
                        }
                    }
                }
            }
        }
    }

    private fun sendSms(phoneNumber: String, text: String) {
        val recipients = SmsUriParser.parseRecipients(phoneNumber)
        if (recipients.isEmpty() || text.isBlank()) return

        val sender = SmsSender(applicationContext)
        var firstError: String? = null
        var queuedCount = 0
        recipients.forEach { recipient ->
            when (val result = sender.sendSms(recipient, text)) {
                is SmsSendResult.Queued -> queuedCount += 1
                is SmsSendResult.Error -> if (firstError == null) firstError = result.reason
            }
        }

        if (queuedCount > 0) {
            (application as? PinnacleSmsApp)?.repository?.let { repo ->
                lifecycleScope.launch { repo.refresh() }
            }
            Toast.makeText(this, "SMS queued for sending.", Toast.LENGTH_SHORT).show()
            if (recipients.size == 1) {
                try {
                    val target = recipients.first()
                    val threadId = Telephony.Threads.getOrCreateThreadId(this, target)
                    startActivity(
                        Intent(this, com.pinnacle.smsorganizer.MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            putExtra(com.pinnacle.smsorganizer.MainActivity.EXTRA_THREAD_ID, threadId)
                            putExtra(com.pinnacle.smsorganizer.MainActivity.EXTRA_ADDRESS, target)
                        }
                    )
                } catch (_: Exception) {
                    // Fallback: just close compose screen
                }
            }
            finish()
        } else {
            Toast.makeText(this, firstError ?: "Failed to send SMS.", Toast.LENGTH_LONG).show()
        }
    }
}
