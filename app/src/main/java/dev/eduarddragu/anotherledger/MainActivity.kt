package dev.eduarddragu.anotherledger

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import dev.eduarddragu.anotherledger.data.Importer
import dev.eduarddragu.anotherledger.data.Store
import dev.eduarddragu.anotherledger.theme.LedgerTheme
import dev.eduarddragu.anotherledger.ui.App
import dev.eduarddragu.anotherledger.widget.LedgerWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  private val openAddRequests = MutableStateFlow(0L)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    Store.init(applicationContext)
    Store.onChanged = { LedgerWidget.updateAll(applicationContext) }
    LedgerWidget.updateAll(applicationContext)
    if (savedInstanceState == null) handleIntent(intent)
    // The Surface sets the content color: without it, text outside a card is black in dark mode.
    setContent {
      LedgerTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          App(openAddRequests = openAddRequests)
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIntent(intent)
  }

  private fun handleIntent(intent: Intent?) {
    if (intent == null) return
    if (intent.getBooleanExtra(EXTRA_OPEN_ADD, false)) {
      intent.removeExtra(EXTRA_OPEN_ADD)
      openAddRequests.value = System.nanoTime()
      return
    }
    when (intent.action) {
      Intent.ACTION_SEND -> {
        val streamUri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        val rawText = intent.getStringExtra(Intent.EXTRA_TEXT)
        if (streamUri != null) {
          lifecycleScope.launch { Importer.importUri(this@MainActivity, streamUri) }
        } else if (!rawText.isNullOrBlank()) {
          lifecycleScope.launch { Importer.importText(rawText) }
        }
      }
      Intent.ACTION_VIEW -> {
        val uri = intent.data ?: return
        lifecycleScope.launch { Importer.importUri(this@MainActivity, uri) }
      }
    }
  }

  companion object {
    const val EXTRA_OPEN_ADD = "open_add"
  }
}
