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
import dev.herbert.ownclip.core.ShareIntent
import dev.herbert.ownclip.ui.MainViewModel
import dev.herbert.ownclip.ui.OwnClipRoot
import dev.herbert.ownclip.ui.theme.OwnClipTheme

class MainActivity : ComponentActivity() {

    private var pendingShare by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState != null) {
            pendingShare = savedInstanceState.getString(KEY_PENDING_SHARE)
        } else {
            captureShare(intent)
        }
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

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingShare?.let { outState.putString(KEY_PENDING_SHARE, it) }
    }

    private fun captureShare(intent: Intent?) {
        val text = ShareIntent.extractText(
            action = intent?.action,
            type = intent?.type,
            textExtra = intent?.getStringExtra(Intent.EXTRA_TEXT),
            charExtra = intent?.getCharSequenceExtra(Intent.EXTRA_TEXT),
        )
        if (text != null) {
            pendingShare = text
        }
    }

    companion object {
        private const val KEY_PENDING_SHARE = "pending_share"
    }
}
