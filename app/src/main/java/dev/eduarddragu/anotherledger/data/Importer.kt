package dev.eduarddragu.anotherledger.data

import android.content.Context
import android.net.Uri
import dev.eduarddragu.anotherledger.domain.TradeRepublic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** Feedback posted after importing a Trade Republic CSV (via picker or Android Share sheet). */
data class ImportNotice(
  val id: Long,
  val message: String,
  val reviewCount: Int,
)

/** Shared Trade Republic CSV importer used by both the file picker and ACTION_SEND share intents. */
object Importer {
  private val noticeState = MutableStateFlow<ImportNotice?>(null)
  val notice: StateFlow<ImportNotice?> = noticeState

  fun dismiss(id: Long) {
    if (noticeState.value?.id == id) noticeState.value = null
  }

  suspend fun importUri(context: Context, uri: Uri): ImportNotice {
    val text =
      withContext(Dispatchers.IO) {
        runCatching {
          context.contentResolver.openInputStream(uri)?.use { stream ->
            val bytes = stream.readBytes()
            require(bytes.size <= Store.MAX_BACKUP_BYTES) { "This file is too large." }
            bytes.decodeToString()
          } ?: error("Couldn't open this file.")
        }
      }
    return text.fold(
      onSuccess = { importText(it) },
      onFailure = { post(it.message ?: "Couldn't read this file.", 0) },
    )
  }

  suspend fun importText(text: String): ImportNotice =
    withContext(Dispatchers.IO) {
      runCatching {
        val export = TradeRepublic.parse(text)
        var added = 0
        var review = 0
        Store.update { current ->
          val res = current.importDetailed(export)
          added = res.added
          review = res.newReview
          res.ledger
        }
        val skipped = if (export.skipped > 0) " ${export.skipped} skipped." else ""
        val rev = if (review > 0) " $review to review." else ""
        val msg =
          if (added == 0) "Nothing new in this file.$skipped"
          else "$added new ${if (added == 1) "row" else "rows"} imported.$rev$skipped"
        post(msg, review)
      }.getOrElse { post(it.message ?: "Couldn't read this file.", 0) }
    }

  private fun post(message: String, reviewCount: Int): ImportNotice {
    val n = ImportNotice(System.nanoTime(), message, reviewCount)
    noticeState.value = n
    return n
  }
}
