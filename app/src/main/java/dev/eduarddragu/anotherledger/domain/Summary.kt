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
)

fun Ledger.summary(month: YearMonth, today: LocalDate = LocalDate.now()): MonthSummary {
  val entries = entriesIn(month)
  val until = minOf(month.atEndOfMonth(), today)
  val byCategory = entries.filter { it.category.spending && it.day <= until }.groupBy { it.category }.mapValues { (_, list) -> -list.sumOf { it.cents } }.filterValues { it > 0 }.toList().sortedByDescending { it.second }
  val prefix = "$month-"
  val invested = trades.filter { it.date.startsWith(prefix) }.sumOf { if (it.kind == TradeKind.SELL) -it.cents else if (it.kind == TradeKind.BUY) it.cents else 0 }
  return MonthSummary(
    month,
    spent = spent(month, until),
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
  -entriesIn(month).filter { it.category.spending && it.day <= until }.sumOf { it.cents }.coerceAtMost(0)

/**
 * How [month] compares with the one before: by the same day of the month while [month] is the current
 * one (half a December against a whole November says nothing), whole months otherwise. Positive is more.
 */
fun Ledger.versusLastMonth(month: YearMonth, today: LocalDate): Long {
  val previous = month.minusMonths(1)
  return if (YearMonth.from(today) == month) spent(month, today) - spent(previous, previous.atDay(today.dayOfMonth.coerceAtMost(previous.lengthOfMonth())))
  else spent(month) - spent(previous)
}

/** Average spending of the last [n] whole months before [month] that have any, or null with none. */
fun Ledger.averageSpent(month: YearMonth, n: Int = 3): Long? {
  val earliest = earliestTrackedMonth() ?: return null
  val months = (1..12L).map { month.minusMonths(it) }.filter { it >= earliest }.map { spent(it) }.filter { it > 0 }.take(n)
  return if (months.isEmpty()) null else months.sum() / months.size
}

/** How many months of spending the emergency fund covers, to one decimal; null without a balance or a history. */
fun Ledger.emergencyMonths(month: YearMonth): Double? {
  val fund = latest(Pot.EMERGENCY).sumOf { it.cents }
  val average = averageSpent(month) ?: return null
  if (fund == 0L) return null
  return Math.round(fund * 10.0 / average) / 10.0
}
