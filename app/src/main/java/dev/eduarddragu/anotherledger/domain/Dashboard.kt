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

/** Everything Home and the widget show for [month] on [today], put together from Summary.kt and Overview.kt. */
data class DashboardSnapshot(
  val month: YearMonth,
  val today: LocalDate,
  val isCurrentMonth: Boolean,
  val summary: MonthSummary,
  val paid: Boolean,
  val savingsRate: Int?,
  val left: Long,
  /** Against the month before up to [comparedUntil], or null when the imports haven't reached this month. */
  val versusLastMonth: Long?,
  val comparedUntil: LocalDate?,
  val trend: List<MonthPoint>,
  val upcomingEntries: List<Entry>,
  val recentEntries: List<Entry>,
  val toReviewCount: Int,
  val slices: List<Slice>,
  val cost: Long,
  val invested: Long,
  val anyPriced: Boolean,
  val oldestPriceAt: Long?,
  val missingPriceNames: List<String>,
  val targetsSum: Double?,
  val pots: List<PotSnapshot>,
  val potsTotal: Long,
  val worth: Long,
  val importedUpTo: LocalDate?,
  val emergencyMonths: Double?,
  val pace: Long?,
  val monthsToGoal: Int?,
  val savingStreak: Int,
)

fun Ledger.dashboard(month: YearMonth, today: LocalDate = LocalDate.now()): DashboardSnapshot {
  // Pace, streak and coverage look back from the real current month, not from a browsed one.
  val anchor = YearMonth.from(today)
  val current = summary(month, today)
  val until = minOf(month.atEndOfMonth(), today)
  val slices = allocation()
  val missingPrice = slices.filter { prices[it.holding.isin] == null }
  val targeted = slices.mapNotNull { it.target }
  val pots = Pot.entries.map(::potSnapshot)
  return DashboardSnapshot(
    month = month,
    today = today,
    isCurrentMonth = anchor == month,
    summary = current,
    paid = current.paid,
    savingsRate = current.savingsRate,
    left = current.saved - current.invested,
    versusLastMonth = versusLastMonth(month, today),
    comparedUntil = comparableUntil(month, today),
    trend = trend(month, today = today),
    upcomingEntries = current.entries.filter { it.category.spending && it.day > until }.sortedWith(compareBy<Entry> { it.date }.thenBy { it.label }),
    recentEntries = current.entries.filter { it.day <= until },
    // Across the whole ledger, so an import over several months never hides older rows.
    toReviewCount = entries.count { it.review },
    slices = slices,
    cost = slices.sumOf { it.holding.cents },
    invested = slices.sumOf { it.value },
    anyPriced = missingPrice.size < slices.size,
    oldestPriceAt = slices.mapNotNull { prices[it.holding.isin]?.at }.minOrNull(),
    missingPriceNames = missingPrice.map { it.holding.name },
    targetsSum = if (targeted.isEmpty()) null else targeted.sumOf { it * 100.0 },
    pots = pots,
    potsTotal = pots.sumOf { it.total },
    worth = worth(),
    importedUpTo = importedUpTo(),
    emergencyMonths = emergencyMonths(anchor),
    pace = pace(anchor),
    monthsToGoal = monthsToGoal(anchor),
    savingStreak = savingStreak(anchor),
  )
}

/** [pot] today, and how it moved since each account's previous value (null until one has two). */
private fun Ledger.potSnapshot(pot: Pot): PotSnapshot {
  val accounts = latest(pot)
  val latestIds = accounts.mapTo(HashSet()) { it.id }
  // The same question again without the latest values: an account with only one has no move of its own.
  val before = copy(balances = balances.filterNot { it.id in latestIds }).latest(pot).associateBy { it.account }
  val delta = if (before.isEmpty()) null else accounts.sumOf { a -> a.cents - (before[a.account] ?: a).cents }
  return PotSnapshot(pot, accounts, accounts.sumOf { it.cents }, accounts.maxOfOrNull { it.date }, delta)
}

/** True when allocation targets are set and do not add up to 100%. */
val DashboardSnapshot.targetsOffHundred: Boolean
  get() = targetsSum != null && abs(targetsSum - 100.0) > 0.05

/** Six-month spending and saving trend ending at [month] (oldest to newest). */
fun Ledger.trend(month: YearMonth, count: Int = 6, today: LocalDate = LocalDate.now()): List<MonthPoint> =
  ((count - 1).toLong() downTo 0L).map { back ->
    val m = month.minusMonths(back)
    val s = summary(m, today)
    MonthPoint(m, s.spent, s.saved, s.income, s.paid)
  }
