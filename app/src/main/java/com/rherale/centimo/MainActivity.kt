package com.rherale.centimo

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.rherale.centimo.ui.AppNavHost
import com.rherale.centimo.ui.AppViewModel
import com.rherale.centimo.ui.theme.CentimoTheme
import com.rherale.centimo.widget.CentimoHomeWidgetProvider

class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
        setContent {
            CentimoTheme {
                AppNavHost(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getStringExtra(CentimoHomeWidgetProvider.EXTRA_QUICK_ACTION) == CentimoHomeWidgetProvider.ACTION_SCAN_CAMERA) {
            intent.removeExtra(CentimoHomeWidgetProvider.EXTRA_QUICK_ACTION)
            viewModel.triggerQuickScanFromWidget()
            return
        }

        val uris = mutableListOf<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                extractStreamUri(intent)?.let { uris += it }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                uris += extractStreamUris(intent)
            }
        }
        if (uris.isNotEmpty()) {
            viewModel.importSharedUris(uris)
            intent.action = null
        }
    }

    @Suppress("DEPRECATION")
    private fun extractStreamUri(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

    @Suppress("DEPRECATION")
    private fun extractStreamUris(intent: Intent): List<Uri> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        }
}
