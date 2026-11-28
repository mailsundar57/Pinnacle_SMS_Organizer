package com.pinnacle.smsorganizer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.rememberNavController
import com.pinnacle.smsorganizer.data.local.ThemeMode
import com.pinnacle.smsorganizer.ui.navigation.Screen
import com.pinnacle.smsorganizer.ui.navigation.SmsOrganizerNavGraph
import com.pinnacle.smsorganizer.ui.theme.PinnacleSMSOrganizerTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val pendingDeepLink = MutableStateFlow<Pair<Long, String>?>(null)

    override fun onResume() {
        super.onResume()
        (application as? PinnacleSmsApp)?.repository?.let { repository ->
            lifecycleScope.launch { repository.refresh() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractDeepLink(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        extractDeepLink(intent)

        val app = application as PinnacleSmsApp

        setContent {
            val userSettings by app.preferences.settings.collectAsState()
            val darkTheme = when (userSettings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            PinnacleSMSOrganizerTheme(darkTheme = darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val navController = rememberNavController()
                    val deepLink by pendingDeepLink.collectAsState()

                    LaunchedEffect(deepLink) {
                        deepLink?.let { (threadId, address) ->
                            navController.navigate(Screen.Conversation.createRoute(threadId, address)) {
                                launchSingleTop = true
                            }
                            pendingDeepLink.value = null
                        }
                    }

                    SmsOrganizerNavGraph(navController = navController)
                }
            }
        }
    }

    private fun extractDeepLink(intent: Intent?) {
        val threadId = intent?.getLongExtra(EXTRA_THREAD_ID, -1L) ?: -1L
        val address = intent?.getStringExtra(EXTRA_ADDRESS).orEmpty()
        if (threadId > 0L && address.isNotBlank()) {
            pendingDeepLink.value = threadId to address
        }
    }

    companion object {
        const val EXTRA_THREAD_ID = "extra_thread_id"
        const val EXTRA_ADDRESS = "extra_address"
    }
}
