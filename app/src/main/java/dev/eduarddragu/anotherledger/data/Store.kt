package dev.eduarddragu.anotherledger.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import dev.eduarddragu.anotherledger.domain.Ledger
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/** The ledger as one JSON file in the app's files, as the reminder app's store. Loaded once per process. */
object Store {
  const val MAX_BACKUP_BYTES = 20 * 1024 * 1024L
  private val json = Json { ignoreUnknownKeys = true }
  private val prettyJson = Json { ignoreUnknownKeys = true; prettyPrint = true }
  @OptIn(ExperimentalCoroutinesApi::class)
  private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
  private lateinit var file: AtomicFile
  private lateinit var dir: File
  private val state = MutableStateFlow(Ledger())
  val ledger: StateFlow<Ledger> = state

  private val previousState = MutableStateFlow<File?>(null)
  /** The newest copy kept by [replace], to go back to. */
  val previous: StateFlow<File?> = previousState

  /** Whether an unreadable ledger.json was set aside and nothing has replaced it yet: the app must not pass for a new one. */
  fun lost(): Boolean = state.value == Ledger() && dir.list().orEmpty().any { it.startsWith("ledger.broken-") }

  /** Optional hook called whenever the ledger changes (used to refresh the home screen widget). */
  @Volatile
  var onChanged: (() -> Unit)? = null

  fun init(context: Context) {
    if (::file.isInitialized) return
    dir = context.filesDir
    val path = File(dir, "ledger.json")
    file = AtomicFile(path)
    previousState.value = safetyCopies().firstOrNull()
    if (!path.exists()) return
    state.value =
      runCatching { json.decodeFromString(Ledger.serializer(), file.readFully().decodeToString()) }
        .getOrElse { error ->
          // Set the unreadable file aside (moved, or every start would copy it again) instead of overwriting it with the next save.
          Log.e("Store", "ledger.json unreadable, starting empty", error)
          if (!path.renameTo(File(dir, "ledger.broken-${System.currentTimeMillis()}.json"))) Log.e("Store", "couldn't keep the unreadable file")
          Ledger()
        }
  }

  fun update(change: (Ledger) -> Ledger) {
    val snapshot =
      synchronized(this) {
        val new = change(state.value)
        if (new == state.value) return
        state.value = new
        new
      }
    // Persist on a serialized IO thread so edits never stall the UI frame while staying strictly ordered.
    writer.launch { write(snapshot) }
    onChanged?.invoke()
  }

  /** Serialises the current ledger as indented JSON for manual SAF export. */
  fun exportJson(snapshot: Ledger = state.value): String = prettyJson.encodeToString(Ledger.serializer(), snapshot)

  /** Parses and validates a JSON backup file before restoring. */
  fun decodeBackup(text: String): Ledger {
    require(text.length <= MAX_BACKUP_BYTES) { "Backup file is too large." }
    return runCatching { json.decodeFromString(Ledger.serializer(), text).also { it.requireReadable() } }
      .getOrElse { throw IllegalArgumentException("Not a readable ledger backup.", it) }
  }

  /**
   * Replaces the ledger with [restored], first keeping a safety copy of the current data in
   * filesDir (up to 5 safety snapshots kept).
   */
  fun replace(restored: Ledger) {
    val previous =
      synchronized(this) {
        val old = state.value
        state.value = restored
        old
      }
    writer.launch {
      // An empty ledger isn't worth going back to, and its copy would hide the one that is.
      if (previous != Ledger()) runCatching {
        val safety = File(dir, "before-restore-${System.currentTimeMillis()}.json")
        safety.writeText(json.encodeToString(Ledger.serializer(), previous))
        previousState.value = safety
        safetyCopies().drop(5).forEach { it.delete() }
      }.onFailure { Log.w("Store", "couldn't keep safety copy before restore", it) }
      write(restored)
    }
    onChanged?.invoke()
  }

  /** The copies kept by [replace], newest first. */
  private fun safetyCopies(): List<File> =
    dir.listFiles { _, name -> name.startsWith("before-restore-") && name.endsWith(".json") }.orEmpty().sortedByDescending { it.name }

  private fun write(snapshot: Ledger) {
    val out = file.startWrite()
    try {
      out.write(json.encodeToString(Ledger.serializer(), snapshot).encodeToByteArray())
      file.finishWrite(out)
    } catch (e: Exception) {
      file.failWrite(out)
      Log.e("Store", "failed to save ledger.json", e)
    }
  }
}
