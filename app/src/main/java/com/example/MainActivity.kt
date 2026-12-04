package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.settings.AppSettings
import com.example.ui.navigation.FieldFleetApp
import com.example.ui.theme.FieldFleetTheme

class MainActivity : ComponentActivity() {

    private var pendingDeepLinkJobId by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)

        val container = (application as FieldFleetApplication).container

        setContent {
            val settings by container.settingsRepository.settingsFlow
                .collectAsStateWithLifecycle(initialValue = AppSettings())

            FieldFleetTheme(themePreference = settings.themePreference) {
                FieldFleetApp(
                    container = container,
                    deepLinkJobId = pendingDeepLinkJobId,
                    onDeepLinkConsumed = { pendingDeepLinkJobId = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val jobId = intent?.getLongExtra(EXTRA_OPEN_JOB_ID, -1L) ?: -1L
        if (jobId > 0L) {
            pendingDeepLinkJobId = jobId
        }
    }

    companion object {
        const val EXTRA_OPEN_JOB_ID = "extra_open_job_id"
    }
}
