package dev.eduarddragu.anotherledger.domain

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/** Latest state of a single manual pot (pension or emergency fund), with delta against previous snapshots when history exists. */
data class PotSnapshot(
  val pot: Pot,
  val accounts: List<Balance>,
  val total: Long,
  val lastUpdated: String?,
  val previousDelta: Long? = null,
)

/** One month in the 6-month trend chart. */
data class MonthPoint(
  val month: YearMonth,
  val spent: Long,
  val saved: Long,
  val income: Long,
  val paid: Boolean,
)

/**
 * Everything Home needs, worked out in a single pass over the ledger for [month] and [today].
 * Keeps Home fast and avoids repeated full scans of entries and trades during composition.
 */
data class DashboardSnapshot(
  val month: YearMonth,
  val today: LocalDate,
  val isCurrentMonth: Boolean,
  val summary: MonthSummary,
  val paid: Boolean,
  val saved: Long,
  val savingsRate: Int?,
  val left: Long,
  val versusLastMonth: Long,
  val trend: List<MonthPoint>,
  val upcomingEntries: List<Entry>,
  val recentEntries: List<Entry>,
  val toReviewCount: Int,
  val holdings: List<Holding>,
  val slices: List<Slice>,
  val cost: Long,
  val invested: Long,
  val anyPriced: Boolean,
  val oldestPriceAt: Long?,
  val missingPriceNames: List<String>,
  val targetsSum: Double?,
  val mostOff: Slice?,
  val pots: List<PotSnapshot>,
  val potsTotal: Long,
  val worth: Long,
  val emergencyMonths: Double?,
  val pace: Long?,
  val monthsToGoal: Int?,
  val savingStreak: Int,
)

fun Ledger.dashboard(month: YearMonth, today: LocalDate = LocalDate.now()): DashboardSnapshot {
  val entriesByMonth = entries.groupBy { YearMonth.parse(it.date.substring(0, 7)) }
  val tradesByMonth = trades.groupBy { YearMonth.parse(it.date.substring(0, 7)) }

  fun monthEntries(m: YearMonth): List<Entry> {
    val direct = entriesByMonth[m].orEmpty()
    val recurring = rules.filter { it.runsIn(m) }.map { it.occurrence(m) }
    return (direct + recurring).sortedWith(compareByDescending<Entry> { it.date }.thenBy { it.label })
  }

  fun monthSpent(m: YearMonth, until: LocalDate = m.atEndOfMonth()): Long =
    -monthEntries(m).filter { it.category.spending && it.day <= until }.sumOf { it.cents }.coerceAtMost(0)

  fun monthSummary(m: YearMonth): MonthSummary {
    val all = monthEntries(m)
    val until = minOf(m.atEndOfMonth(), today)
    val byCat =
      all
        .filter { it.category.spending && it.day <= until }
        .groupBy { it.category }
        .mapValues { (_, list) -> -list.sumOf { it.cents } }
        .filterValues { it > 0 }
        .toList()
        .sortedByDescending { it.second }
    val spent = -all.filter { it.category.spending && it.day <= until }.sumOf { it.cents }.coerceAtMost(0)
    val upcoming = -all.filter { it.category.spending && it.day > until }.sumOf { it.cents }.coerceAtMost(0)
    val income = all.filter { it.category == Category.INCOME }.sumOf { it.cents }.coerceAtLeast(0)
    val invested =
      tradesByMonth[m].orEmpty().sumOf {
        when (it.kind) {
          TradeKind.SELL -> -it.cents
          TradeKind.BUY -> it.cents
          TradeKind.REWARD -> 0L
        }
      }
    return MonthSummary(m, spent, upcoming, income, invested, byCat, all, all.count { it.review })
  }

  fun isPaid(all: List<Entry>): Boolean = all.any { it.category == Category.INCOME && it.source == Source.MANUAL && it.cents > 0 }

  val currentSummary = monthSummary(month)
  val until = minOf(month.atEndOfMonth(), today)
  val paid = isPaid(currentSummary.entries)
  val saved = currentSummary.income - currentSummary.spent - currentSummary.upcoming
  val savingsRate = if (!paid || currentSummary.income <= 0) null else Math.round(saved * 100.0 / currentSummary.income).toInt()
  val left = currentSummary.income - currentSummary.spent - currentSummary.upcoming - currentSummary.invested

  val previousMonth = month.minusMonths(1)
  val isCurrentMonth = YearMonth.from(today) == month
  val versusLastMonth =
    if (isCurrentMonth) currentSummary.spent - monthSpent(previousMonth, previousMonth.atDay(today.dayOfMonth.coerceAtMost(previousMonth.lengthOfMonth())))
    else currentSummary.spent - monthSpent(previousMonth)

  val upcomingEntries = currentSummary.entries.filter { it.category.spending && it.day > until }.sortedWith(compareBy<Entry> { it.date }.thenBy { it.label })
  val recentEntries = currentSummary.entries.filter { it.day <= until }

  // Investments computed once.
  val holdings = holdings()
  val values = holdings.map { value(it) ?: it.cents }
  val invested = values.sum()
  val cost = holdings.sumOf { it.cents }
  val totalForShare = invested.coerceAtLeast(1)
  val slices =
    holdings
      .mapIndexed { i, h ->
        val target = targets[h.isin]?.let { it / 100.0 }
        Slice(h, values[i], values[i].toDouble() / totalForShare, target, target?.let { values[i] - Math.round(totalForShare * it) })
      }
      .sortedByDescending { it.value }
  val anyPriced = holdings.any { prices[it.isin] != null }
  val oldestPriceAt = holdings.mapNotNull { prices[it.isin]?.at }.minOrNull()
  val missingPriceNames = holdings.filter { prices[it.isin] == null }.map { it.name }
  val targeted = slices.filter { it.target != null }
  val targetsSum = if (targeted.isEmpty()) null else targeted.sumOf { it.target!! * 100.0 }
  val mostOff = slices.mostOff()

  // Pots computed once, including change against previous recorded snapshot per account when history exists.
  val pots =
    Pot.entries.map { pot ->
      val byAccount = balances.filter { it.pot == pot }.groupBy { it.account }
      val accounts =
        byAccount.values
          .map { list -> list.maxWith(compareBy<Balance> { it.date }.thenBy { it.id }) }
          .sortedBy { it.account }
      val hasHistory = byAccount.values.any { it.size >= 2 }
      val delta =
        if (!hasHistory) null
        else {
          val prevTotal =
            byAccount.values.sumOf { list ->
              val ordered = list.sortedWith(compareByDescending<Balance> { it.date }.thenByDescending { it.id })
              if (ordered.size >= 2) ordered[1].cents else ordered[0].cents
            }
          accounts.sumOf { it.cents } - prevTotal
        }
      PotSnapshot(pot, accounts, accounts.sumOf { it.cents }, accounts.maxOfOrNull { it.date }, delta)
    }
  val potsTotal = pots.sumOf { it.total }
  val worth = invested + potsTotal

  // Past-month derived metrics anchored to the real current month (not a browsed past month) and bounded by earliest real activity.
  val anchorMonth = YearMonth.from(today)
  val earliest = earliestTrackedMonth()
  val past12 = if (earliest == null) emptyList() else (1..12L).map { anchorMonth.minusMonths(it) }.filter { it >= earliest }
  val pastSummaries = past12.associateWith { monthSummary(it) }

  val spentHistory = past12.map { pastSummaries.getValue(it).spent }.filter { it > 0 }.take(3)
  val avgSpent = if (spentHistory.isEmpty()) null else spentHistory.sum() / spentHistory.size
  val emergencyTotal = pots.first { it.pot == Pot.EMERGENCY }.total
  val emergencyMonths = if (emergencyTotal == 0L || avgSpent == null) null else Math.round(emergencyTotal * 10.0 / avgSpent) / 10.0

  val pastPaid = past12.filter { isPaid(pastSummaries.getValue(it).entries) }.take(3)
  val paceValues =
    if (pastPaid.isNotEmpty()) pastPaid.map { val s = pastSummaries.getValue(it); s.income - s.spent - s.upcoming }
    else past12.map { pastSummaries.getValue(it).invested }.filter { it != 0L }.take(3)
  val pace = if (paceValues.isEmpty()) null else (paceValues.sum() / paceValues.size).takeIf { it > 0 }

  val monthsToGoal =
    goal?.let { g ->
      val missing = g.cents - worth
      when {
        missing <= 0 -> 0
        pace == null -> null
        else -> ((missing + pace - 1) / pace).toInt()
      }
    }

  val savingStreak =
    if (earliest == null) 0
    else
      generateSequence(anchorMonth.minusMonths(1)) { it.minusMonths(1) }
        .take(120)
        .takeWhile { m ->
          if (m < earliest) return@takeWhile false
          val s = pastSummaries[m] ?: monthSummary(m)
          isPaid(s.entries) && (s.income - s.spent - s.upcoming) > 0
        }
        .count()

  // Six-month trend ending at [month] (oldest to newest), reusing cached pastSummaries.
  val trend =
    (5L downTo 0L).map { back ->
      val m = month.minusMonths(back)
      val s = if (back == 0L) currentSummary else pastSummaries[m] ?: monthSummary(m)
      val mPaid = isPaid(s.entries)
      MonthPoint(m, s.spent, s.income - s.spent - s.upcoming, s.income, mPaid)
    }

  // Count all unreviewed entries across the ledger so multi-month CSV imports never hide older rows.
  val allToReview = entries.count { it.review }

  return DashboardSnapshot(
    month = month,
    today = today,
    isCurrentMonth = isCurrentMonth,
    summary = currentSummary,
    paid = paid,
    saved = saved,
    savingsRate = savingsRate,
    left = left,
    versusLastMonth = versusLastMonth,
    trend = trend,
    upcomingEntries = upcomingEntries,
    recentEntries = recentEntries,
    toReviewCount = allToReview,
    holdings = holdings,
    slices = slices,
    cost = cost,
    invested = invested,
    anyPriced = anyPriced,
    oldestPriceAt = oldestPriceAt,
    missingPriceNames = missingPriceNames,
    targetsSum = targetsSum,
    mostOff = mostOff,
    pots = pots,
    potsTotal = potsTotal,
    worth = worth,
    emergencyMonths = emergencyMonths,
    pace = pace,
    monthsToGoal = monthsToGoal,
    savingStreak = savingStreak,
  )
}

/** True when allocation targets are set and do not add up to 100%. */
val DashboardSnapshot.targetsOffHundred: Boolean
  get() = targetsSum != null && abs(targetsSum - 100.0) > 0.05

/** Six-month spending and saving trend ending at [month] (oldest to newest). */
fun Ledger.trend(month: YearMonth, count: Int = 6, today: LocalDate = LocalDate.now()): List<MonthPoint> =
  ((count - 1).toLong() downTo 0L).map { back ->
    val m = month.minusMonths(back)
    val s = summary(m, today)
    val mPaid = s.entries.any { it.category == Category.INCOME && it.source == Source.MANUAL && it.cents > 0 }
    MonthPoint(m, s.spent, s.income - s.spent - s.upcoming, s.income, mPaid)
  }
