package dev.eduarddragu.anotherledger.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.eduarddragu.anotherledger.R
import dev.eduarddragu.anotherledger.data.Store
import dev.eduarddragu.anotherledger.domain.Ledger
import dev.eduarddragu.anotherledger.theme.Figure
import dev.eduarddragu.anotherledger.theme.danger
import dev.eduarddragu.anotherledger.ui.components.ButtonLabel
import dev.eduarddragu.anotherledger.ui.components.Hairline
import dev.eduarddragu.anotherledger.ui.components.PressCard
import dev.eduarddragu.anotherledger.ui.components.Screen
import dev.eduarddragu.anotherledger.ui.components.ScreenTitle
import dev.eduarddragu.anotherledger.ui.components.TextAction
import dev.eduarddragu.anotherledger.ui.components.cardOutline
import dev.eduarddragu.anotherledger.ui.components.rememberArrival
import dev.eduarddragu.anotherledger.ui.components.rise
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Trade Republic CSV import and manual JSON backup/restore via SAF. */
@Composable
fun BackupScreen(ledger: Ledger) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val snackbar = remember { SnackbarHostState() }
  val importTr = rememberImport()
  var pendingRestore by remember { mutableStateOf<Ledger?>(null) }
  val previous by Store.previous.collectAsStateWithLifecycle()
  val arrival = rememberArrival(2)
  val colors = MaterialTheme.colorScheme

  val exportLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
      if (uri == null) return@rememberLauncherForActivityResult
      scope.launch {
        val msg =
          withContext(Dispatchers.IO) {
            runCatching {
              val payload = Store.exportJson(ledger)
              context.contentResolver.openOutputStream(uri)?.use { it.write(payload.encodeToByteArray()) } ?: error("Couldn't write file.")
              "Backup exported."
            }.getOrElse { it.message ?: "Couldn't export backup." }
          }
        snackbar.showSnackbar(msg, duration = SnackbarDuration.Short)
      }
    }

  // Reads a backup off the main thread, then asks before replacing anything.
  fun restore(read: () -> ByteArray) {
    scope.launch {
      val result =
        withContext(Dispatchers.IO) {
          runCatching {
            val bytes = read()
            require(bytes.size <= Store.MAX_BACKUP_BYTES) { "Backup file is too large." }
            Store.decodeBackup(bytes.decodeToString())
          }
        }
      result.fold(
        onSuccess = { pendingRestore = it },
        onFailure = { snackbar.showSnackbar(it.message ?: "Not a valid ledger backup.", duration = SnackbarDuration.Long) },
      )
    }
  }

  val restoreLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) restore { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Couldn't open file.") }
    }

  Screen(
    snackbarHostState = snackbar,
    bottomBar = {
      OutlinedButton(
        onClick = { restoreLauncher.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
        shape = MaterialTheme.shapes.medium,
        border = cardOutline(),
        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
      ) { Text("Restore") }
      Button(
        onClick = { exportLauncher.launch("another-ledger-${LocalDate.now()}.json") },
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
      ) { ButtonLabel(R.drawable.ic_import, "Export JSON") }
    },
  ) {
    item(key = "title") {
      ScreenTitle("Import & Backup", "Trade Republic and backups.", Modifier.padding(bottom = 20.dp).rise(arrival[0], 16.dp))
    }

    item(key = "tr-import") {
      PressCard(onClick = null, onClickLabel = null, modifier = Modifier.rise(arrival[1], 16.dp).padding(bottom = 14.dp)) {
        Text("Trade Republic CSV", style = MaterialTheme.typography.titleLarge)
        Text(
          "Pick an exported CSV file here, or share it straight to (Another) Ledger from Trade Republic via Android's Share sheet. Re-imports keep your edits.",
          style = MaterialTheme.typography.bodyMedium,
          color = colors.onSurfaceVariant,
          modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(Modifier.height(14.dp))
        FilledTonalButton(
          onClick = importTr,
          shape = MaterialTheme.shapes.medium,
          colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.primaryContainer, contentColor = colors.primary),
          modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
        ) { ButtonLabel(R.drawable.ic_import, "Import TR CSV") }
      }
    }

    item(key = "summary") {
      PressCard(onClick = null, onClickLabel = null, modifier = Modifier.rise(arrival[1], 16.dp)) {
        Text("On this phone", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        CountRow("Entries", ledger.entries.size)
        CountRow("Monthly rules", ledger.rules.size)
        CountRow("Trades", ledger.trades.size)
        CountRow("Pot balances", ledger.balances.size)
        CountRow("Learned merchants", ledger.merchantCategories.size)
        Hairline(Modifier.padding(top = 12.dp, bottom = 10.dp))
        Text(
          "Export writes a plain JSON copy wherever you choose (Drive, local storage, Syncthing). Restore keeps a local safety snapshot before replacing anything.",
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
        )
        previous?.let { copy ->
          val at = copy.name.filter { it.isDigit() }.toLong() / 1000
          TextAction("Go back to the copy of ${formatPriceTime(at)}", { restore(copy::readBytes) }, vertical = 10.dp)
        }
      }
    }
  }

  pendingRestore?.let { candidate ->
    AlertDialog(
      onDismissRequest = { pendingRestore = null },
      title = { Text("Replace current ledger?", style = MaterialTheme.typography.titleLarge) },
      text = {
        Text(
          "This backup has ${candidate.entries.size} entries, ${candidate.rules.size} monthly rules, ${candidate.trades.size} trades and ${candidate.balances.size} pot balances. A safety copy of your current data will be kept on the phone.",
          style = MaterialTheme.typography.bodyMedium,
          color = colors.onSurfaceVariant,
        )
      },
      confirmButton = {
        TextButton(onClick = {
          Store.replace(candidate)
          pendingRestore = null
          scope.launch { snackbar.showSnackbar("Ledger restored.", duration = SnackbarDuration.Short) }
        }) { Text("Replace", color = danger) }
      },
      dismissButton = {
        TextButton(onClick = { pendingRestore = null }) { Text("Cancel", color = colors.onSurfaceVariant) }
      },
      shape = MaterialTheme.shapes.extraLarge,
    )
  }
}

@Composable
private fun CountRow(label: String, count: Int) {
  Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
    Text(count.toString(), style = Figure, color = MaterialTheme.colorScheme.onSurface)
  }
}
