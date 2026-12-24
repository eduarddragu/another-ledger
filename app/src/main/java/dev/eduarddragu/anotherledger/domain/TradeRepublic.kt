package dev.eduarddragu.anotherledger.domain

import java.math.RoundingMode
import java.time.LocalDate

/** What a Trade Republic CSV export holds for this app. */
data class TrExport(val entries: List<Entry>, val trades: List<Trade>, val skipped: Int)

/**
 * Reads Trade Republic's transaction export (Profile, Documents, export as CSV). Ported from vitae: CASH
 * rows become entries, TRADING rows and DELIVERY/FREE_RECEIPT rewards become trades, so no row is
 * counted twice. Amounts go straight from text to cents, never through a Double.
 */
object TradeRepublic {
  fun parse(text: String): TrExport {
    val rows = Csv.parse(text)
    require(rows.size >= 2) { "This file has no rows." }
    val header = rows.first().withIndex().associate { (i, name) -> name.trim() to i }
    val missing = listOf("date", "category", "type", "amount").filter { it !in header }
    require(missing.isEmpty()) { "Not a Trade Republic export: no ${missing.joinToString()} column." }
    fun List<String>.col(name: String) = header[name]?.let { getOrNull(it) }?.trim().orEmpty()

    val entries = mutableListOf<Entry>()
    val trades = mutableListOf<Trade>()
    var skipped = 0
    rows.drop(1).forEachIndexed { index, row ->
      if (row.all { it.isBlank() }) return@forEachIndexed
      val date = runCatching { LocalDate.parse(row.col("date")) }.getOrNull()
      // Nothing here converts currencies: a non-EUR row would be silently mispriced, so it's left out.
      val currency = row.col("currency").uppercase()
      if (date == null || (currency.isNotEmpty() && currency != "EUR")) {
        skipped++
        return@forEachIndexed
      }
      val id = "tr-" + row.col("transaction_id").ifEmpty { "$date-$index" }
      val category = row.col("category").uppercase()
      val type = row.col("type").uppercase()
      when {
        category == "CASH" -> cash(id, date, type, row.col("amount"), row.col("fee"), row.col("tax"), row.col("mcc_code"), label(type, row.col("counterparty_name"), row.col("description"), row.col("name")))?.let(entries::add) ?: skipped++
        category == "TRADING" || (category == "DELIVERY" && type == "FREE_RECEIPT") -> {
          val kind = when {
            category == "DELIVERY" -> TradeKind.REWARD
            type == "BUY" -> TradeKind.BUY
            type == "SELL" -> TradeKind.SELL
            else -> null
          }
          val shares = row.col("shares").toDoubleOrNull()?.let { kotlin.math.abs(it) } ?: 0.0
          val cents = cents(row.col("amount"))?.let { kotlin.math.abs(it) } ?: 0
          if (kind == null || shares == 0.0 || (kind != TradeKind.REWARD && cents == 0L)) skipped++
          else trades += Trade(id, date.toString(), kind, row.col("symbol"), row.col("name"), shares, cents, kotlin.math.abs(cents(row.col("fee")) ?: 0))
        }
        else -> skipped++ // a kind of row this app doesn't read (a corporate action): said in the import message, not swallowed
      }
    }
    return TrExport(entries, trades, skipped)
  }

  private fun cash(id: String, date: LocalDate, type: String, amount: String, fee: String, tax: String, mcc: String, counterparty: String): Entry? {
    // A saveback funds a buy that's already its own TRADING row: as income it would count the money twice.
    if (type == "BENEFITS_SAVEBACK") return null
    // A few rows carry a zero amount: the card fee has its value in the fee column, as a magnitude; TAX and
    // TAX_OPTIMIZATION rows in the tax column, signed (tax taken, or given back against a loss).
    val value = cents(amount)?.takeIf { it != 0L } ?: cents(fee)?.takeIf { it != 0L }?.let { -kotlin.math.abs(it) } ?: cents(tax)
    if (value == null || value == 0L) return null
    val (category, known) = classify(type, mcc)
    return Entry(id, date.toString(), value, category, counterparty, Source.TRADE_REPUBLIC, review = !known)
  }

  /** The category of a cash row, and whether a rule placed it (false: an unknown MCC fell back to Other). */
  fun classify(type: String, mcc: String): Pair<Category, Boolean> =
    when {
      type == "CARD_TRANSACTION" || type == "CARD_TRANSACTION_INTERNATIONAL" -> MCC[mcc]?.let { it to true } ?: (Category.OTHER to false)
      type.startsWith("TRANSFER_") -> Category.TRANSFER to true
      type == "DIVIDEND" || type == "INTEREST_PAYMENT" -> Category.INCOME to true
      "FEE" in type || type.startsWith("TAX") -> Category.FEES to true
      else -> Category.OTHER to false
    }

  /**
   * A row's name: the counterparty when there is one, else a plain name by type. Descriptions without a
   * counterparty end in ids ("Staking Reward for : <uuid>", "Cash Dividend for ISIN <isin>"), so they're
   * used only with the ids taken out. Trade Republic appends a literal "null" to many names and pads them.
   */
  fun label(type: String, counterparty: String, description: String, name: String): String {
    val raw =
      counterparty.ifBlank {
        when {
          type == "DIVIDEND" -> "Dividend" + if (name.isNotBlank()) ", $name" else ""
          type == "INTEREST_PAYMENT" -> "Interest"
          type == "TAX" && description.startsWith("Staking Reward") -> "Tax on staking rewards"
          else -> description.replace(Regex("\\s*(for\\s*:?\\s*)?([0-9a-f]{8}-[0-9a-f-]{27,}|[A-Z]{2}[A-Z0-9]{9}[0-9])\\b.*"), "")
        }
      }
    return raw.trim().removeSuffix("null").split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").take(60)
  }

  /** "-12.5" to -1250; null for text that isn't a number. */
  fun cents(text: String): Long? = text.toBigDecimalOrNull()?.movePointRight(2)?.setScale(0, RoundingMode.HALF_UP)?.longValueExact()

  /** Merchant category codes as they occur in Trade Republic card rows. Unknown codes land in Other, marked for review. */
  private val MCC =
    mapOf(
      "5411" to Category.GROCERIES, "5499" to Category.GROCERIES, "5441" to Category.GROCERIES, "5462" to Category.GROCERIES,
      "5812" to Category.DINING, "5814" to Category.DINING, "5813" to Category.DINING,
      "5542" to Category.TRANSPORT, "5541" to Category.TRANSPORT, "5983" to Category.TRANSPORT, "4111" to Category.TRANSPORT,
      "4789" to Category.TRANSPORT, "7523" to Category.TRANSPORT, "7538" to Category.TRANSPORT,
      "8099" to Category.HEALTH, "8011" to Category.HEALTH, "8071" to Category.HEALTH, "5912" to Category.HEALTH, "7941" to Category.HEALTH,
      "7230" to Category.PERSONAL_CARE, "7298" to Category.PERSONAL_CARE, "5977" to Category.PERSONAL_CARE,
      "5999" to Category.SHOPPING, "5331" to Category.SHOPPING, "5311" to Category.SHOPPING, "5310" to Category.SHOPPING,
      "5399" to Category.SHOPPING, "5945" to Category.SHOPPING, "5691" to Category.SHOPPING, "5651" to Category.SHOPPING,
      "5621" to Category.SHOPPING, "5655" to Category.SHOPPING, "5719" to Category.SHOPPING, "5712" to Category.SHOPPING,
      "5722" to Category.SHOPPING, "5944" to Category.SHOPPING, "5947" to Category.SHOPPING, "5941" to Category.SHOPPING,
      "5992" to Category.SHOPPING, "5262" to Category.SHOPPING, "0763" to Category.SHOPPING,
      "7372" to Category.SUBSCRIPTIONS, "5734" to Category.SUBSCRIPTIONS, "5818" to Category.SUBSCRIPTIONS, "4899" to Category.SUBSCRIPTIONS,
      "7832" to Category.ENTERTAINMENT, "7999" to Category.ENTERTAINMENT, "7991" to Category.ENTERTAINMENT,
      "5816" to Category.GAMES, "7993" to Category.GAMES, "7994" to Category.GAMES,
      "5921" to Category.GROCERIES, // wine and spirits
      "4784" to Category.CAR, // tolls
      "5942" to Category.SHOPPING, "5699" to Category.SHOPPING, // books, apparel
      "7922" to Category.ENTERTAINMENT, // theatre and concert tickets
      "7011" to Category.TRAVEL, "4722" to Category.TRAVEL, "3830" to Category.TRAVEL, // hotels, travel agencies, one lodging chain code
      "4900" to Category.UTILITIES,
      "6300" to Category.INSURANCE,
      "8299" to Category.EDUCATION,
      "9399" to Category.FEES,
      // Money transfer services: mostly paying people, which is spending. As a transfer it would vanish from the month.
      "4829" to Category.OTHER,
    )
}

/** RFC 4180 CSV: quoted fields may hold commas, doubled quotes and line breaks. */
object Csv {
  fun parse(text: String): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var i = 0
    val s = text.removePrefix("\uFEFF")
    while (i < s.length) {
      val c = s[i]
      when {
        quoted && c == '"' && s.getOrNull(i + 1) == '"' -> field.append('"').also { i++ }
        c == '"' -> quoted = !quoted
        quoted -> field.append(c)
        c == ',' -> row += field.toString().also { field.clear() }
        c == '\n' || c == '\r' -> {
          if (c == '\r' && s.getOrNull(i + 1) == '\n') i++
          row += field.toString().also { field.clear() }
          rows += row
          row = mutableListOf()
        }
        else -> field.append(c)
      }
      i++
    }
    if (field.isNotEmpty() || row.isNotEmpty()) rows += row + field.toString()
    return rows
  }
}

