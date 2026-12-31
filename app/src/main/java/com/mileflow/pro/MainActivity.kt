package com.mileflow.pro

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.mileflow.pro.ui.theme.MileFlowProTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val pendingSharedImageUri = MutableStateFlow<Uri?>(null)

    private val viewModel: MileFlowViewModel by viewModels {
        val db = AppDatabase.getInstance(applicationContext)
        val repository = MileFlowRepository(
            expenseDao = db.expenseDao(),
            earningsDao = db.earningsDao(),
            mileageLogDao = db.mileageLogDao(),
            appSettingsDao = db.appSettingsDao(),
            receiptStore = ReceiptStore(applicationContext)
        )
        MileFlowViewModel.factory(repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractSharedImageUri(intent)?.let { pendingSharedImageUri.value = it }
        enableEdgeToEdge()
        setContent {
            MileFlowProTheme {
                val sharedUri by pendingSharedImageUri.collectAsState()
                MileFlowDashboardScreen(
                    viewModel = viewModel,
                    sharedImageUri = sharedUri,
                    onConsumeSharedImage = { pendingSharedImageUri.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedImageUri(intent)?.let { pendingSharedImageUri.value = it }
    }

    private fun extractSharedImageUri(intent: Intent?): Uri? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val type = intent.type ?: return null
        if (!type.startsWith("image/")) return null

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
    }
}
