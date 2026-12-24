package dev.eduarddragu.anotherledger.domain

import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.Serializable

/**
 * What money was spent on. Income and transfers are neither spending nor saving: moving money between
 * your own accounts is not earning it, and counting it as income would inflate every month.
 */
@Serializable
enum class Category(val label: String, val spending: Boolean = true) {
  GROCERIES("Groceries"),
  DINING("Eating out"),
  TRANSPORT("Transport"),
  CAR("Car"),
  SHOPPING("Shopping"),
  PERSONAL_CARE("Personal care"),
  HEALTH("Health"),
  SUBSCRIPTIONS("Subscriptions"),
  ENTERTAINMENT("Fun"),
  GAMES("Games"),
  TRAVEL("Travel"),
  UTILITIES("Bills"),
  INSURANCE("Insurance"),
  EDUCATION("Learning"),
  HOUSING("Home"),
  FEES("Fees and tax"),
  OTHER("Other"),
  INCOME("Income", spending = false),
  TRANSFER("Transfer", spending = false),
}

@Serializable
enum class Source {
  MANUAL,
  TRADE_REPUBLIC,
}

/**
 * One movement of money. [cents] carries the direction: negative is money going out. A refund is a
 * positive amount in a spending category, so it takes itself off that month's spending. [date] is
 * ISO (2026-12-12). [review] marks a Trade Republic row that no rule could place (an unknown MCC).
 */
@Serializable
data class Entry(
  val id: String,
  val date: String,
  val cents: Long,
  val category: Category,
  val label: String,
  val source: Source = Source.MANUAL,
  val review: Boolean = false,
) {
  val day: LocalDate get() = LocalDate.parse(date)
}

/**
 * The same amount every month from [from] to [to] (inclusive, null while it runs): rent, salary, a
 * subscription. When [retroactive] is true, the rule also applies to months before [from]. Changing
 * the amount ends the rule and starts another (see [Ledger.changeRule]), so past months keep what
 * was really paid.
 */
@Serializable
data class Rule(
  val id: Int,
  val label: String,
  val cents: Long,
  val category: Category,
  val dayOfMonth: Int,
  val from: String,
  val to: String? = null,
  val retroactive: Boolean = false,
) {
  fun runsIn(month: YearMonth) = (retroactive || month >= YearMonth.parse(from)) && (to == null || month <= YearMonth.parse(to))

  /** The month an amount changed on [month]'s screen starts in: the start picked along with it when that's later than this rule's ([picked]), else [month]. */
  fun changesFrom(picked: YearMonth, month: YearMonth): YearMonth = if (!retroactive && picked > YearMonth.parse(from)) picked else month

  fun occurrence(month: YearMonth) =
    Entry("rule-$id-$month", month.atDay(dayOfMonth.coerceAtMost(month.lengthOfMonth())).toString(), cents, category, label)
}

/** A pot that's checked now and then rather than tracked trade by trade. */
@Serializable
enum class Pot(val label: String) {
  PENSION("Pension"),
  EMERGENCY("Emergency fund"),
}

/** What one account in a [pot] held on [date], read off a statement or the provider's app. */
@Serializable
data class Balance(val id: Int, val pot: Pot, val account: String, val date: String, val cents: Long)

@Serializable
enum class TradeKind {
  BUY,
  SELL,
  REWARD,
}

/** A Trade Republic trade, kept for holdings and allocation. [cents] is the magnitude (0 for a reward). */
@Serializable
data class Trade(
  val id: String,
  val date: String,
  val kind: TradeKind,
  val isin: String,
  val name: String,
  val shares: Double,
  val cents: Long,
  val feeCents: Long = 0,
)

/** What the money is for: an amount to have put aside, set in the app (never in code: the repo is public). */
@Serializable
data class Goal(val label: String, val cents: Long)

/** A price in euro cents for one share, and when it was fetched (epoch seconds). */
@Serializable
data class Quote(val cents: Long, val at: Long)

/** Outcome of importing a Trade Republic export. */
data class ImportResult(val ledger: Ledger, val added: Int, val newReview: Int)

/** Normalized merchant lookup key for learned Trade Republic auto-categorisation. */
fun merchantKey(label: String): String = label.trim().lowercase().replace(Regex("\\s+"), " ")

/** Everything the app knows, one serializable document. A field added later needs a default. */
@Serializable
data class Ledger(
  val entries: List<Entry> = emptyList(),
  val rules: List<Rule> = emptyList(),
  val balances: List<Balance> = emptyList(),
  val trades: List<Trade> = emptyList(),
  val goal: Goal? = null,
  /** The Yahoo Finance symbol of each position, by ISIN (or Trade Republic's crypto symbol): found by a search, or typed by hand. */
  val tickers: Map<String, String> = emptyMap(),
  /** The last price of each position, by the same key. */
  val prices: Map<String, Quote> = emptyMap(),
  /** The share of the investments each position should be, in percent (1.5 is fine), by the same key. Set in the app, never in code. */
  val targets: Map<String, Double> = emptyMap(),
  /** Learned category per normalised Trade Republic merchant name so repeated unknown MCCs auto-categorise. */
  val merchantCategories: Map<String, Category> = emptyMap(),
  val nextId: Int = 1,
) {
  /** Throws on what the screens couldn't show (a date that isn't one, an id used twice): once stored, it would crash the app at every start. */
  fun requireReadable() {
    (entries.map { it.date } + trades.map { it.date } + balances.map { it.date }).forEach { LocalDate.parse(it) }
    rules.forEach { r ->
      YearMonth.parse(r.from)
      r.to?.let { YearMonth.parse(it) }
      require(r.dayOfMonth in 1..31)
    }
    for (ids in listOf(entries.map { it.id }, rules.map { it.id }, balances.map { it.id })) require(ids.toSet().size == ids.size)
  }

  /** Every entry of [month], with the recurring rules' occurrences, newest first. */
  fun entriesIn(month: YearMonth): List<Entry> {
    val prefix = "$month-"
    return (entries.filter { it.date.startsWith(prefix) } + rules.filter { it.runsIn(month) }.map { it.occurrence(month) })
      .sortedWith(compareByDescending<Entry> { it.date }.thenBy { it.label })
  }

  /**
   * Adds the rows not seen before, applying learned [merchantCategories] to unrecognised merchants;
   * a row already here keeps whatever was changed on it.
   */
  fun importDetailed(new: TrExport): ImportResult {
    val known = entries.mapTo(HashSet()) { it.id } + trades.map { it.id }
    val freshEntries =
      new.entries
        .filter { it.id !in known }
        .distinctBy { it.id } // two rows with one id would crash the list that shows them
        .map { e ->
          val learned = merchantCategories[merchantKey(e.label)]
          if (learned != null && (e.review || e.category == Category.OTHER)) e.copy(category = learned, review = false) else e
        }
    val freshTrades = new.trades.filter { it.id !in known }.distinctBy { it.id }
    val next = copy(entries = entries + freshEntries, trades = trades + freshTrades)
    return ImportResult(next, freshEntries.size + freshTrades.size, freshEntries.count { it.review })
  }

  /**
   * Remembers [category] for a Trade Republic merchant [originalLabel] and applies it to any other
   * still-unreviewed Trade Republic entries from the same merchant.
   */
  fun learnMerchant(originalLabel: String, category: Category): Ledger {
    val key = merchantKey(originalLabel)
    if (key.isEmpty()) return this
    return copy(
      merchantCategories = merchantCategories + (key to category),
      entries = entries.map { e ->
        if (e.source == Source.TRADE_REPUBLIC && e.review && merchantKey(e.label) == key) e.copy(category = category, review = false) else e
      },
    )
  }

  fun save(entry: Entry): Ledger =
    if (entries.any { it.id == entry.id }) copy(entries = entries.map { if (it.id == entry.id) entry else it })
    else copy(entries = entries + entry.copy(id = "m-$nextId"), nextId = nextId + 1)

  fun deleteEntry(id: String) = copy(entries = entries.filterNot { it.id == id })

  fun addRule(rule: Rule) = copy(rules = rules + rule.copy(id = nextId), nextId = nextId + 1)

  /**
   * Edits a rule from [month] on. Changing its name, category, start month or retroactive flag
   * updates it in place (when [applyToPast] is true, amount and day changes rewrite the rule whole
   * too). Otherwise a new amount or day, when the rule already ran before it starts (see
   * [Rule.changesFrom]), ends it the month before and starts a successor, so past months stay as they were.
   */
  fun changeRule(updated: Rule, month: YearMonth, applyToPast: Boolean = false): Ledger {
    val old = rules.first { it.id == updated.id }
    val oldFrom = YearMonth.parse(old.from)
    val picked = YearMonth.parse(updated.from)
    // An end before the new start would leave a rule that never runs and can't be seen.
    fun endFor(start: YearMonth) = old.to?.takeIf { YearMonth.parse(it) >= start }
    val start = old.changesFrom(picked, month)
    val moneyChanged = old.cents != updated.cents || old.dayOfMonth != updated.dayOfMonth
    val ranBefore = old.retroactive || oldFrom < start
    if (applyToPast || !moneyChanged || !ranBefore || old.retroactive != updated.retroactive) {
      return copy(rules = rules.map { if (it.id == old.id) updated.copy(to = endFor(picked)) else it })
    }
    val lastOld = start.minusMonths(1)
    val ended = old.copy(label = updated.label, category = updated.category, from = minOf(oldFrom, picked).toString(), to = (old.to?.let { minOf(YearMonth.parse(it), lastOld) } ?: lastOld).toString())
    val successor = updated.copy(from = start.toString(), to = endFor(start), retroactive = false)
    return copy(rules = rules.map { if (it.id == old.id) ended else it }).addRule(successor)
  }

  fun deleteRule(id: Int) = copy(rules = rules.filterNot { it.id == id })

  /** Stops a rule after [month]; one that hadn't started by then goes. */
  fun stopRule(id: Int, month: YearMonth): Ledger {
    val rule = rules.first { it.id == id }
    return if (!rule.retroactive && YearMonth.parse(rule.from) > month) copy(rules = rules.filterNot { it.id == id })
    else copy(rules = rules.map { if (it.id == id) it.copy(to = month.toString()) else it })
  }

  /**
   * Earliest month with actual ledger activity (entries, trades or dated rules). Bounds historical
   * scans like averages and streaks so retroactive rules do not fabricate empty past months.
   */
  fun earliestTrackedMonth(): YearMonth? =
    listOfNotNull(
      entries.minOfOrNull { YearMonth.parse(it.date.substring(0, 7)) },
      trades.minOfOrNull { YearMonth.parse(it.date.substring(0, 7)) },
      rules.filter { !it.retroactive }.minOfOrNull { YearMonth.parse(it.from) },
    ).minOrNull()

  fun addBalance(balance: Balance) = copy(balances = balances + balance.copy(id = nextId), nextId = nextId + 1)

  fun deleteBalance(id: Int) = copy(balances = balances.filterNot { it.id == id })

  /** The latest balance of each account of [pot]. */
  fun latest(pot: Pot): List<Balance> =
    balances.filter { it.pot == pot }.groupBy { it.account }.values.map { list -> list.maxWith(compareBy<Balance> { it.date }.thenBy { it.id }) }.sortedBy { it.account }
}
