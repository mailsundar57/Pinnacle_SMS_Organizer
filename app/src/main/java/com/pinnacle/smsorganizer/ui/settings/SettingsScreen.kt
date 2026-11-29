package com.pinnacle.smsorganizer.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.pinnacle.smsorganizer.PinnacleSmsApp
import com.pinnacle.smsorganizer.data.local.AppPreferences
import com.pinnacle.smsorganizer.data.local.SettingsBackupCodec
import com.pinnacle.smsorganizer.data.local.SettingsBackupPayload
import com.pinnacle.smsorganizer.data.local.ThemeMode
import com.pinnacle.smsorganizer.data.model.SmsCategory
import com.pinnacle.smsorganizer.diagnostics.LocalCrashLogger
import com.pinnacle.smsorganizer.diagnostics.SmsHandlerDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val app = context.applicationContext as? PinnacleSmsApp
    val scope = rememberCoroutineScope()
    val settings by preferences.settings.collectAsState()
    var showThemeDialog by remember { mutableStateOf(false) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var showBlockedDialog by remember { mutableStateOf(false) }
    var showCrashLogDialog by remember { mutableStateOf(false) }
    val blockedSenders by (app?.repository?.observeBlockedSenders()
        ?: kotlinx.coroutines.flow.flowOf(emptyList())).collectAsState(initial = emptyList())
    var contactsGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CONTACTS
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        contactsGranted = granted
        if (granted) {
            app?.let { scope.launch { it.repository.refresh() } }
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri == null || app == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val overrides = app.database.categoryOverrideDao().getAllOverrides()
                        .associate { it.senderAddress to SmsCategory.fromString(it.category) }
                    val blocked = app.database.blockedSenderDao().getAllBlocked().map { it.displayAddress }
                    val payload = SettingsBackupPayload(
                        themeMode = settings.themeMode,
                        hideNotificationContentOnLockScreen = settings.hideNotificationContentOnLockScreen,
                        hideExpiredOtps = settings.hideExpiredOtps,
                        mutedCategories = settings.mutedCategories,
                        categoryOverrides = overrides,
                        blockedSenders = blocked
                    )
                    val encoded = SettingsBackupCodec.encode(payload)
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(encoded) }
                    true
                } catch (_: Exception) {
                    false
                }
            }
            Toast.makeText(
                context,
                if (ok) "Settings & rules exported (no SMS content included)" else "Export failed",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null || app == null) return@rememberLauncherForActivityResult
        scope.launch {
            val imported = withContext(Dispatchers.IO) {
                try {
                    val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: return@withContext false
                    val payload = SettingsBackupCodec.decode(raw) ?: return@withContext false
                    preferences.setThemeMode(payload.themeMode)
                    preferences.setHideNotificationContentOnLockScreen(payload.hideNotificationContentOnLockScreen)
                    preferences.setHideExpiredOtps(payload.hideExpiredOtps)
                    preferences.setMutedCategories(payload.mutedCategories)
                    payload.categoryOverrides.forEach { (sender, category) ->
                        app.repository.overrideCategory(sender, category)
                    }
                    payload.blockedSenders.forEach { sender ->
                        app.repository.blockSender(sender)
                    }
                    true
                } catch (_: Exception) {
                    false
                }
            }
            Toast.makeText(
                context,
                if (imported) "Settings & rules restored" else "Invalid backup file",
                Toast.LENGTH_LONG
            ).show()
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
                title = { Text("Settings", fontWeight = FontWeight.Bold) }
            )
        },
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
        ) {
            SectionHeader("Appearance")
            ListItem(
                headlineContent = { Text("Theme") },
                supportingContent = {
                    Text(
                        when (settings.themeMode) {
                            ThemeMode.SYSTEM -> "Follow system"
                            ThemeMode.LIGHT -> "Light"
                            ThemeMode.DARK -> "Dark"
                        }
                    )
                },
                leadingContent = {
                    Icon(Icons.Default.Palette, contentDescription = null)
                },
                modifier = Modifier.clickable { showThemeDialog = true }
            )

            HorizontalDivider()

            SectionHeader("Contacts")
            ListItem(
                headlineContent = { Text("Contact names & photos") },
                supportingContent = {
                    Text(
                        if (contactsGranted) {
                            "Enabled — personal conversations show saved contact names and avatars on-device."
                        } else {
                            "Optional — tap to grant READ_CONTACTS for names, avatars, and recipient autocomplete."
                        }
                    )
                },
                leadingContent = {
                    Icon(Icons.Default.Contacts, contentDescription = null)
                },
                trailingContent = {
                    if (contactsGranted) {
                        Text(
                            text = "Enabled",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        TextButton(
                            onClick = {
                                contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                            }
                        ) {
                            Text("Enable")
                        }
                    }
                }
            )

            HorizontalDivider()

            SectionHeader("Notifications & Privacy")
            ListItem(
                headlineContent = { Text("Hide content on lock screen") },
                supportingContent = {
                    Text("Conceal sender and OTP/message text in lock-screen notifications")
                },
                leadingContent = {
                    Icon(Icons.Default.Lock, contentDescription = null)
                },
                trailingContent = {
                    Switch(
                        checked = settings.hideNotificationContentOnLockScreen,
                        onCheckedChange = { preferences.setHideNotificationContentOnLockScreen(it) }
                    )
                }
            )
            SmsCategory.entries.forEach { category ->
                val isEnabled = category !in settings.mutedCategories
                ListItem(
                    headlineContent = { Text("${category.title} notifications") },
                    supportingContent = {
                        Text(if (isEnabled) "Notify on new ${category.title.lowercase()} SMS" else "Muted")
                    },
                    leadingContent = {
                        Icon(Icons.Default.Notifications, contentDescription = null)
                    },
                    trailingContent = {
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { enabled ->
                                preferences.setCategoryMuted(category, muted = !enabled)
                            }
                        )
                    }
                )
            }

            ListItem(
                headlineContent = { Text("Blocked senders") },
                supportingContent = {
                    Text(
                        if (blockedSenders.isEmpty()) "No blocked senders"
                        else "${blockedSenders.size} blocked sender(s) — tap to manage"
                    )
                },
                leadingContent = {
                    Icon(Icons.Default.Block, contentDescription = null)
                },
                modifier = Modifier.clickable { showBlockedDialog = true }
            )

            HorizontalDivider()

            SectionHeader("Backup & Restore (Settings Only)")
            ListItem(
                headlineContent = { Text("Export settings & rules") },
                supportingContent = { Text("Save theme, category overrides, and blocked list locally (no SMS text)") },
                leadingContent = { Icon(Icons.Default.Upload, contentDescription = null) },
                modifier = Modifier.clickable {
                    exportBackupLauncher.launch("pinnacle-sms-settings.txt")
                }
            )
            ListItem(
                headlineContent = { Text("Import settings & rules") },
                supportingContent = { Text("Restore previously exported preferences and category rules") },
                leadingContent = { Icon(Icons.Default.Download, contentDescription = null) },
                modifier = Modifier.clickable {
                    importBackupLauncher.launch(arrayOf("text/plain", "*/*"))
                }
            )

            HorizontalDivider()

            SectionHeader("About & Diagnostics")
            ListItem(
                headlineContent = { Text("SMS handler diagnostics") },
                supportingContent = { Text("Inspect default SMS role, permissions, and manifest checks") },
                leadingContent = {
                    Icon(Icons.Default.BugReport, contentDescription = null)
                },
                modifier = Modifier.clickable { showDiagnosticsDialog = true }
            )
            ListItem(
                headlineContent = { Text("Local crash log") },
                supportingContent = { Text("View or share sanitized crash traces for offline bug reports") },
                leadingContent = {
                    Icon(Icons.Default.BugReport, contentDescription = null)
                },
                modifier = Modifier.clickable { showCrashLogDialog = true }
            )
            ListItem(
                headlineContent = { Text("Privacy & Scope") },
                supportingContent = {
                    Text(
                        "100% on-device classification with zero internet permission or analytics. " +
                            "Supports SMS sending/receiving and viewing/receiving MMS. Sending MMS and RCS chat are not supported. Licensed under Apache-2.0."
                    )
                },
                leadingContent = {
                    Icon(Icons.Default.PrivacyTip, contentDescription = null)
                }
            )
        }
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Choose theme") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        val label = when (mode) {
                            ThemeMode.SYSTEM -> "Follow system"
                            ThemeMode.LIGHT -> "Light"
                            ThemeMode.DARK -> "Dark"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    preferences.setThemeMode(mode)
                                    showThemeDialog = false
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            RadioButton(
                                selected = settings.themeMode == mode,
                                onClick = {
                                    preferences.setThemeMode(mode)
                                    showThemeDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text("Close") }
            }
        )
    }

    if (showDiagnosticsDialog) {
        val report = remember { SmsHandlerDiagnostics.inspect(context).toDisplayText() }
        AlertDialog(
            onDismissRequest = { showDiagnosticsDialog = false },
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
                TextButton(onClick = { showDiagnosticsDialog = false }) { Text("Close") }
            }
        )
    }

    if (showBlockedDialog) {
        AlertDialog(
            onDismissRequest = { showBlockedDialog = false },
            title = { Text("Blocked senders") },
            text = {
                if (blockedSenders.isEmpty()) {
                    Text("You haven't blocked any senders yet.")
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        blockedSenders.forEach { blocked ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Text(
                                    text = blocked.displayAddress,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = {
                                    app?.let {
                                        scope.launch { it.repository.unblockSender(blocked.displayAddress) }
                                    }
                                }) {
                                    Text("Unblock")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBlockedDialog = false }) { Text("Close") }
            }
        )
    }

    if (showCrashLogDialog) {
        val logText = remember(showCrashLogDialog) { LocalCrashLogger.readLog(context) }
        AlertDialog(
            onDismissRequest = { showCrashLogDialog = false },
            title = { Text("Local crash log") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = logText.ifBlank { "No crashes recorded on this device." },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                if (logText.isNotBlank()) {
                    TextButton(onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Pinnacle SMS Organizer Crash Log")
                            putExtra(Intent.EXTRA_TEXT, logText)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share crash log"))
                    }) { Text("Share") }
                } else {
                    TextButton(onClick = { showCrashLogDialog = false }) { Text("Close") }
                }
            },
            dismissButton = {
                if (logText.isNotBlank()) {
                    TextButton(onClick = {
                        LocalCrashLogger.clearLog(context)
                        showCrashLogDialog = false
                        Toast.makeText(context, "Crash log cleared", Toast.LENGTH_SHORT).show()
                    }) { Text("Clear") }
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}
