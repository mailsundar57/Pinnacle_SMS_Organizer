package com.pinnacle.smsorganizer.ui.compose

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.pinnacle.smsorganizer.PinnacleSmsApp
import com.pinnacle.smsorganizer.data.provider.SmsSendResult
import com.pinnacle.smsorganizer.data.provider.SmsSender
import com.pinnacle.smsorganizer.data.provider.SmsUriParser
import com.pinnacle.smsorganizer.ui.theme.PinnacleSMSOrganizerTheme
import kotlinx.coroutines.launch

class ComposeSmsActivity : ComponentActivity() {

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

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
                            label = { Text("To (Phone number)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        OutlinedTextField(
                            value = messageBody,
                            onValueChange = { messageBody = it },
                            label = { Text("Message") },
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
                            Spacer(modifier = Modifier.height(8.dp))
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
            finish()
        } else {
            Toast.makeText(this, firstError ?: "Failed to send SMS.", Toast.LENGTH_LONG).show()
        }
    }
}
