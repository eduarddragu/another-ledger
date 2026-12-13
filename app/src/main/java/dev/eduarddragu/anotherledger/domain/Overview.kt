package dev.eduarddragu.anotherledger.domain

import java.time.YearMonth

/** A position still held: its shares and what they cost, in cents, at average cost. */
data class Holding(val isin: String, val name: String, val shares: Double, val cents: Long)

/**
 * The positions still held, biggest cost first. Average cost: each sale takes its share of the cost
 * away, so a sale with a gain doesn't eat into what's left (buys minus sells would). Rewards come in at
 * no cost. Not what they're worth today (no prices yet).
 */
fun Ledger.holdings(): List<Holding> {
  val held = LinkedHashMap<String, Pair<Double, Double>>() // isin to shares, cost in cents
  val names = HashMap<String, String>()
  // Process buys and rewards before sells on the same date so reverse-ordered exports never drop a sell.
  for (t in trades.sortedWith(compareBy<Trade> { it.date }.thenBy { if (it.kind == TradeKind.SELL) 1 else 0 })) {
    if (t.name.isNotBlank()) names[t.isin] = t.name
    val (shares, cost) = held[t.isin] ?: (0.0 to 0.0)
    held[t.isin] =
      if (t.kind == TradeKind.SELL) {
        if (shares <= 0.0) shares to cost
        else (shares - t.shares).coerceAtLeast(0.0) to cost * (1 - (t.shares / shares).coerceAtMost(1.0))
      } else shares + t.shares to cost + t.cents
  }
  // Below a millionth of a share is rounding left by fractional sells, not a position.
  return held.filter { it.value.first > 1e-6 }.map { (isin, v) -> Holding(isin, names[isin] ?: isin, v.first, Math.round(v.second)) }.sortedByDescending { it.cents }
}

fun Ledger.investedAtCost(): Long = holdings().sumOf { it.cents }

/** What [h] is worth at its last price, or null without one. */
fun Ledger.value(h: Holding): Long? = prices[h.isin]?.let { Math.round(h.shares * it.cents) }

/** The positions at their last price, each at cost where there's none yet. */
fun Ledger.investedNow(): Long = holdings().sumOf { value(it) ?: it.cents }

/**
 * One position in the whole: what it's worth now ([value], at cost without a price), its [share] of all
 * the investments (0 to 1), its [target] share if one is set, and [gap]: how far it is from the target in
 * euro cents, positive when it's over (overexposed), negative when under.
 */
data class Slice(val holding: Holding, val value: Long, val share: Double, val target: Double?, val gap: Long?) {
  /** The distance from the target in percentage points, positive over. */
  val points: Double? get() = target?.let { (share - it) * 100 }
}

/** The positions as shares of the whole, biggest first, each against its target. */
fun Ledger.allocation(): List<Slice> {
  val held = holdings()
  val values = held.map { value(it) ?: it.cents }
  val total = values.sum().coerceAtLeast(1)
  return held.mapIndexed { i, h ->
    val target = targets[h.isin]?.let { it / 100.0 }
    Slice(h, values[i], values[i].toDouble() / total, target, target?.let { values[i] - Math.round(total * it) })
  }.sortedByDescending { it.value }
}

/** The position furthest from its target, in points, or null with no target set. */
fun List<Slice>.mostOff(): Slice? = filter { it.points != null }.maxByOrNull { kotlin.math.abs(it.points!!) }

/** Everything put aside: investments at their last price (at cost without one), then the latest pension and emergency fund values. */
fun Ledger.worth(): Long = investedNow() + latest(Pot.PENSION).sumOf { it.cents } + latest(Pot.EMERGENCY).sumOf { it.cents }

/** Income minus spending, what's still to come this month included: what [month] adds to the pile (investing is saving, so it isn't taken off). */
fun Ledger.saved(month: YearMonth): Long = summary(month).let { it.income - it.spent - it.upcoming }

/**
 * Whether [month] has pay entered by hand (a monthly income rule, or a one-off): interest and dividends
 * from Trade Republic are income too, but a few cents of them would make every month look paid.
 */
fun Ledger.paid(month: YearMonth): Boolean = entriesIn(month).any { it.category == Category.INCOME && it.source == Source.MANUAL && it.cents > 0 }

/** Saved as a share of income, 0 to 100 (negative when spending passed income); null with no income. */
fun Ledger.savingsRate(month: YearMonth): Int? {
  val income = summary(month).income
  return if (!paid(month) || income <= 0) null else Math.round(saved(month) * 100.0 / income).toInt()
}

/**
 * The monthly pace towards the goal: the average saved over the last three whole months before [month]
 * that have pay, or, with no pay entered, the average invested. Null when there's nothing to go
 * on or the pace isn't forward.
 */
fun Ledger.pace(month: YearMonth): Long? {
  val earliest = earliestTrackedMonth() ?: return null
  val past = (1..12L).map { month.minusMonths(it) }.filter { it >= earliest }
  val withIncome = past.filter { paid(it) }.take(3)
  val values = if (withIncome.isNotEmpty()) withIncome.map { saved(it) } else past.map { summary(it).invested }.filter { it != 0L }.take(3)
  if (values.isEmpty()) return null
  return (values.sum() / values.size).takeIf { it > 0 }
}

/** Whole months until the goal at [pace]: 0 when it's reached, null without a goal or a pace. */
fun Ledger.monthsToGoal(month: YearMonth): Int? {
  val target = goal?.cents ?: return null
  val missing = target - worth()
  if (missing <= 0) return 0
  val pace = pace(month) ?: return null
  return ((missing + pace - 1) / pace).toInt()
}

/** Whole months in a row, back from the one before [month], that saved something. Only months with pay count. */
fun Ledger.savingStreak(month: YearMonth): Int {
  val earliest = earliestTrackedMonth() ?: return 0
  return generateSequence(month.minusMonths(1)) { it.minusMonths(1) }.take(120).takeWhile { it >= earliest && paid(it) && saved(it) > 0 }.count()
}
