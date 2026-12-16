package dev.herbert.ownclip

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.herbert.ownclip.ui.MainViewModel
import dev.herbert.ownclip.ui.OwnClipRoot
import dev.herbert.ownclip.ui.theme.OwnClipTheme

class MainActivity : ComponentActivity() {

    private var pendingShare by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) captureShare(intent)
        setContent {
            OwnClipTheme {
                val vm: MainViewModel = viewModel(factory = MainViewModel.factory(application))
                OwnClipRoot(
                    viewModel = vm,
                    pendingShare = pendingShare,
                    onShareConsumed = { pendingShare = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureShare(intent)
    }

    private fun captureShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        if (!intent.type.orEmpty().startsWith("text/")) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        if (!text.isNullOrBlank()) {
            pendingShare = text
        }
    }
}
