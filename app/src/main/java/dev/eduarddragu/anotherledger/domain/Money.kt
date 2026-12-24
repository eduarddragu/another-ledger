package dev.eduarddragu.anotherledger.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

/** Euro amounts as the phone's language writes them. */
object Money {
  fun format(cents: Long, locale: Locale = Locale.getDefault(), whole: Boolean = false): String =
    NumberFormat.getCurrencyInstance(locale)
      .apply {
        currency = Currency.getInstance("EUR")
        if (whole) maximumFractionDigits = 0
      }
      .format(BigDecimal.valueOf(cents, 2))

  /** A signed euro amount: "+" for positive, "-" for negative, plain for zero. */
  fun signed(cents: Long, locale: Locale = Locale.getDefault(), whole: Boolean = false): String =
    when {
      cents > 0 -> "+" + format(cents, locale, whole)
      cents < 0 -> "-" + format(cents.absoluteValue, locale, whole)
      else -> format(0, locale, whole)
    }

  private fun symbols(locale: Locale): DecimalFormatSymbols {
    val sample = format(123456, locale).filter { !it.isLetterOrDigit() && it != '€' && !it.isWhitespace() }
    return DecimalFormatSymbols(locale).apply {
      decimalSeparator = sample.lastOrNull() ?: '.'
      groupingSeparator = sample.firstOrNull()?.takeIf { sample.length > 1 } ?: ','
    }
  }

  /** A number of shares, up to four decimals, in the same language as [format]. */
  // Separators read off a formatted amount: with a mixed language and region (en-IT) Android's number and
  // currency formats disagree, and shares should read like the amounts beside them.
  fun shares(value: Double, locale: Locale = Locale.getDefault()): String = DecimalFormat("#,##0.####", symbols(locale)).format(value)

  /** A share (0 to 1) as a percentage: one decimal under 10 when it has one ("1.5%", "3%", "<0.1%"), whole above ("80%"). */
  fun sharePercent(share: Double, locale: Locale = Locale.getDefault()): String {
    val p = share * 100.0
    val tenth = Math.round(p * 10.0) / 10.0
    if (p > 0 && tenth == 0.0) return "<" + sharePercent(0.001, locale)
    return if (p.absoluteValue < 10.0 && tenth % 1.0 != 0.0) DecimalFormat("0.0", symbols(locale)).format(tenth) + "%" else "${p.roundToInt()}%"
  }

  /**
   * A target percentage (0 to 100) keeping one decimal whenever present ("33.3%", "99.6%", "90%"),
   * so decimal targets >= 10% are never silently rounded on display or edit.
   */
  fun targetPercent(percentValue: Double, locale: Locale = Locale.getDefault()): String {
    val tenth = Math.round(percentValue * 10.0) / 10.0
    return if (tenth % 1.0 != 0.0) DecimalFormat("0.0", symbols(locale)).format(tenth) + "%" else "${tenth.roundToInt()}%"
  }

  /** [part] of [whole] as a percentage with one decimal under 10 ("+4.2%", "-1.3%", "+18%"). */
  fun percent(part: Long, whole: Long, signed: Boolean = true, locale: Locale = Locale.getDefault()): String {
    if (whole == 0L) return "0%"
    val p = part * 100.0 / whole
    val prefix = if (signed && p > 0) "+" else ""
    return if (p.absoluteValue < 10.0) prefix + DecimalFormat("0.0", symbols(locale)).format(p) + "%" else "$prefix${p.roundToInt()}%"
  }

  /** A number of months without trailing ".0" ("6 months", "5.5 months"). */
  fun months(value: Double, locale: Locale = Locale.getDefault()): String {
    val rounded = Math.round(value * 10.0) / 10.0
    val text = if (rounded % 1.0 == 0.0) rounded.roundToInt().toString() else DecimalFormat("0.0", symbols(locale)).format(rounded)
    return if (rounded == 1.0) "$text month" else "$text months"
  }

  /** What was typed in an amount field ("12,50", "12.5", "1.234,56") as cents, or null. */
  fun parse(text: String): Long? {
    val t = text.trim().replace(" ", "").replace("€", "")
    if (t.isEmpty()) return null
    // The last separator is the decimal one when two digits or fewer follow it; any other is grouping.
    val last = t.lastIndexOfAny(charArrayOf(',', '.'))
    val decimal = last >= 0 && t.length - last - 1 in 1..2
    val digits = if (decimal) t.substring(0, last).filter { it.isDigit() } + "." + t.substring(last + 1) else t.filter { it.isDigit() }
    return runCatching { digits.toBigDecimalOrNull()?.movePointRight(2)?.setScale(0, RoundingMode.HALF_UP)?.longValueExact() }.getOrNull()
  }
}
