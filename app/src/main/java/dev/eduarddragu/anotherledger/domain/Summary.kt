package dev.eduarddragu.anotherledger.domain

import java.time.LocalDate
import java.time.YearMonth

/** One month on Home. Every amount is a positive number of cents. */
data class MonthSummary(
  val month: YearMonth,
  /** Spending up to today; what's dated later (a monthly rule's next date) is [upcoming]. */
  val spent: Long,
  /** Spending dated after today in this month: committed, not gone yet. */
  val upcoming: Long,
  val income: Long,
  /** Net buys on Trade Republic: buys minus sells, rewards are free. */
  val invested: Long,
  /** Spending categories up to today, biggest first; a category whose refunds outweigh it is left out. */
  val byCategory: List<Pair<Category, Long>>,
  val entries: List<Entry>,
  val toReview: Int,
) {
  /**
   * Whether the month has pay entered by hand (a monthly income rule, or a one-off): interest and dividends
   * from Trade Republic are income too, but a few cents of them would make every month look paid.
   */
  val paid: Boolean get() = entries.any { it.category == Category.INCOME && it.source == Source.MANUAL && it.cents > 0 }

  /** Income minus spending, what's still to come included: what the month adds to the pile (investing is saving, so it isn't taken off). */
  val saved: Long get() = income - spent - upcoming

  /** Saved as a share of income, 0 to 100 (negative when spending passed income); null with no pay. */
  val savingsRate: Int? get() = if (!paid || income <= 0) null else Math.round(saved * 100.0 / income).toInt()
}

fun Ledger.summary(month: YearMonth, today: LocalDate = LocalDate.now()): MonthSummary {
  val entries = entriesIn(month)
  val until = minOf(month.atEndOfMonth(), today)
  val byCategory = entries.filter { it.category.spending && it.day <= until }.groupBy { it.category }.mapValues { (_, list) -> -list.sumOf { it.cents } }.filterValues { it > 0 }.toList().sortedByDescending { it.second }
  val prefix = "$month-"
  val invested = trades.filter { it.date.startsWith(prefix) }.sumOf { if (it.kind == TradeKind.SELL) -it.cents else if (it.kind == TradeKind.BUY) it.cents else 0 }
  return MonthSummary(
    month,
    spent = entries.spentBy(until),
    upcoming = -entries.filter { it.category.spending && it.day > until }.sumOf { it.cents }.coerceAtMost(0),
    income = entries.filter { it.category == Category.INCOME }.sumOf { it.cents }.coerceAtLeast(0),
    invested = invested,
    byCategory = byCategory,
    entries = entries,
    toReview = entries.count { it.review },
  )
}

/** Spending in [month] up to and including [until] (the whole month by default, future dates too); refunds count against it. */
fun Ledger.spent(month: YearMonth, until: LocalDate = month.atEndOfMonth()): Long =
  entriesIn(month).spentBy(until)

private fun List<Entry>.spentBy(until: LocalDate): Long = -filter { it.category.spending && it.day <= until }.sumOf { it.cents }.coerceAtMost(0)

/** The last day the Trade Republic imports reach, or null without any. */
fun Ledger.importedUpTo(): LocalDate? = (entries.filter { it.source == Source.TRADE_REPUBLIC }.map { it.date } + trades.map { it.date }).maxOrNull()?.let(LocalDate::parse)

/**
 * The last day of [month] fit to compare: [today] at most, or the last imported day when that's earlier (the
 * days after it look free, they only aren't imported yet). Null when the imports haven't reached the month.
 */
fun Ledger.comparableUntil(month: YearMonth, today: LocalDate): LocalDate? {
  val end = minOf(month.atEndOfMonth(), today)
  return minOf(end, importedUpTo() ?: end).takeIf { it >= month.atDay(1) }
}

/**
 * How [month] compares with the one before, both up to the same day of the month (see [comparableUntil]: half a
 * December against a whole November says nothing), or whole when [month] is. Positive is more, null can't be told.
 */
fun Ledger.versusLastMonth(month: YearMonth, today: LocalDate): Long? {
  val until = comparableUntil(month, today) ?: return null
  val previous = month.minusMonths(1)
  val previousUntil = if (until == month.atEndOfMonth()) previous.atEndOfMonth() else previous.atDay(until.dayOfMonth.coerceAtMost(previous.lengthOfMonth()))
  return spent(month, until) - spent(previous, previousUntil)
}

/** Average spending of the last [n] whole months before [month] that have any, or null with none. */
fun Ledger.averageSpent(month: YearMonth, n: Int = 3): Long? {
  val earliest = earliestTrackedMonth() ?: return null
  val months = (1..12L).asSequence().map { month.minusMonths(it) }.filter { it >= earliest }.map { spent(it) }.filter { it > 0 }.take(n).toList()
  return if (months.isEmpty()) null else months.sum() / months.size
}

/** How many months of spending the emergency fund covers, to one decimal; null without a balance or a history. */
fun Ledger.emergencyMonths(month: YearMonth): Double? {
  val fund = latest(Pot.EMERGENCY).sumOf { it.cents }
  val average = averageSpent(month) ?: return null
  if (fund == 0L) return null
  return Math.round(fund * 10.0 / average) / 10.0
}
