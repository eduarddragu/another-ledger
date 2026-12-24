package dev.eduarddragu.anotherledger.domain

import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainTest {
  // Made-up rows in Trade Republic's export layout. No real account data, ever.
  private val export =
    """
    date,category,type,symbol,name,shares,price,amount,fee,tax,currency,mcc_code,counterparty_name,description,transaction_id
    2026-11-03,CASH,CARD_TRANSACTION,,,,,-42.18,,,EUR,5411,"ESSELUNGA VIALE PIAVE   null",,a1
    2026-11-04,CASH,CARD_TRANSACTION,,,,,-9.99,,,EUR,1234,"Some ""Shop"", Milano",,a2
    2026-11-05,CASH,TRANSFER_INSTANT_INBOUND,,,,,1500,,,EUR,,Me,,a3
    2026-11-06,CASH,BENEFITS_SAVEBACK,,,,,15,,,EUR,,,,a4
    2026-11-07,CASH,CARD_ISSUING_FEE,,,,,0,5,,EUR,,,Card fee,a5
    2026-11-08,TRADING,BUY,IE00B4L5Y983,Core MSCI World,1.5,100,-150.00,1,,EUR,,,,a6
    2026-11-09,TRADING,SELL,IE00B4L5Y983,Core MSCI World,0.5,100,50.00,1,,EUR,,,,a7
    2026-11-10,DELIVERY,FREE_RECEIPT,IE00B4L5Y983,Core MSCI World,0.1,,,,,EUR,,,,a8
    2026-11-11,CASH,CARD_TRANSACTION,,,,,-3.50,,,USD,5812,Diner,,a9
    2026-11-12,CASH,DIVIDEND,,,,,2.31,,,EUR,,,,a10
    2026-11-13,CASH,TAX,,,,,0.000000,,-0.40,EUR,,,,a11
    2026-11-14,CASH,TAX_OPTIMIZATION,,,,,0.000000,,1.20,EUR,,,,a12
    """.trimIndent()

  @Test
  fun parsesTradeRepublicExport() {
    val tr = TradeRepublic.parse(export)
    val byId = tr.entries.associateBy { it.id }
    assertEquals(Category.GAMES, TradeRepublic.classify("CARD_TRANSACTION", "5816").first)
    assertEquals(Entry("tr-a1", "2026-11-03", -4218, Category.GROCERIES, "ESSELUNGA VIALE PIAVE", Source.TRADE_REPUBLIC), byId["tr-a1"])
    assertEquals("Some \"Shop\", Milano", byId.getValue("tr-a2").label)
    assertTrue(byId.getValue("tr-a2").review)
    assertEquals(Category.TRANSFER, byId.getValue("tr-a3").category)
    assertFalse("saveback is not income", "tr-a4" in byId)
    assertEquals(-500L, byId.getValue("tr-a5").cents)
    assertEquals(Category.FEES, byId.getValue("tr-a5").category)
    assertFalse("non-EUR rows are left out", "tr-a9" in byId)
    assertEquals(Category.INCOME, byId.getValue("tr-a10").category)
    assertEquals(-40L, byId.getValue("tr-a11").cents)
    assertEquals(120L, byId.getValue("tr-a12").cents)
    assertEquals(Category.FEES, byId.getValue("tr-a12").category)
    assertEquals(listOf(TradeKind.BUY, TradeKind.SELL, TradeKind.REWARD), tr.trades.map { it.kind })
    assertEquals(15000L, tr.trades[0].cents)
    assertEquals(2, tr.skipped) // the saveback and the USD row
  }

  @Test
  fun namesRowsWithoutACounterparty() {
    assertEquals("Tax on staking rewards", TradeRepublic.label("TAX", "", "Staking Reward for : c50ad40a-5bb7-40eb-9c1d-0123456789ab", ""))
    assertEquals("Tax Recalculation", TradeRepublic.label("TAX_OPTIMIZATION", "", "Tax Recalculation US0378331005", ""))
    assertEquals("Stamp Duty Tax (Portfolio)", TradeRepublic.label("TAX_OPTIMIZATION", "", "Stamp Duty Tax (Portfolio)", ""))
    assertEquals("Dividend, Apple", TradeRepublic.label("DIVIDEND", "", "Cash Dividend for ISIN US0378331005", "Apple"))
    assertEquals("Interest", TradeRepublic.label("INTEREST_PAYMENT", "", "Interest payment for payout collection 01a22", ""))
    assertEquals("Trade Republic Card", TradeRepublic.label("CARD_ORDERING_FEE", "", "Trade Republic Card", ""))
  }

  @Test
  fun importKeepsWhatWasChanged() {
    val tr = TradeRepublic.parse(export)
    val (first, n) = Ledger().importDetailed(tr)
    assertEquals(tr.entries.size + tr.trades.size, n)
    val edited = first.save(first.entries.first { it.id == "tr-a2" }.copy(category = Category.SHOPPING, review = false))
    val (second, again) = edited.importDetailed(tr)
    assertEquals(0, again)
    assertEquals(Category.SHOPPING, second.entries.first { it.id == "tr-a2" }.category)
  }

  @Test
  fun summarisesAMonth() {
    val (ledger, _) = Ledger().importDetailed(TradeRepublic.parse(export))
    val withRefund = ledger.save(Entry("", "2026-11-20", 1000, Category.GROCERIES, "Refund"))
    val s = withRefund.summary(YearMonth.of(2026, 11))
    // 42.18 groceries - 10.00 refund + 9.99 other + 5.00 fee + 0.40 tax - 1.20 tax back; transfers and income don't count.
    assertEquals(3218L + 999 + 500 + 40 - 120, s.spent)
    assertEquals(231L, s.income)
    assertEquals(10000L, s.invested)
    assertEquals(Category.GROCERIES to 3218L, s.byCategory.first())
    assertEquals(1, s.toReview)
  }

  @Test
  fun comparesWithTheSameDayLastMonth() {
    val l =
      Ledger()
        .save(Entry("", "2026-10-05", -1000, Category.DINING, "a"))
        .save(Entry("", "2026-10-25", -9000, Category.DINING, "b"))
        .save(Entry("", "2026-11-06", -3000, Category.DINING, "c"))
    assertEquals(2000L, l.versusLastMonth(YearMonth.of(2026, 11), LocalDate.of(2026, 11, 10)))
    assertEquals(-7000L, l.versusLastMonth(YearMonth.of(2026, 11), LocalDate.of(2026, 12, 1)))
  }

  @Test
  fun comparesOnlyTheDaysImported() {
    val dec = YearMonth.of(2026, 12)
    val today = LocalDate.of(2026, 12, 24)
    fun row(id: String, date: String, cents: Long) = Entry(id, date, cents, Category.DINING, id, Source.TRADE_REPUBLIC)
    val l = Ledger(entries = listOf(row("a", "2026-11-05", -1000), row("b", "2026-11-20", -9000), row("c", "2026-12-12", -3000)))
    // Imported up to the 12th: 30 against the 10 of 1 to 12 November, not against the 100 up to the 24th.
    assertEquals(LocalDate.of(2026, 12, 12), l.comparableUntil(dec, today))
    assertEquals(2000L, l.versusLastMonth(dec, today))
    // A month the imports haven't reached can't be told, a whole one is compared whole.
    assertNull(l.versusLastMonth(YearMonth.of(2027, 1), LocalDate.of(2027, 1, 5)))
    assertEquals(10000L, l.versusLastMonth(YearMonth.of(2026, 11), today))
  }

  @Test
  fun aNewAmountStartsInTheMonthPickedWithIt() {
    val l = Ledger().addRule(Rule(0, "Rent", -80_000, Category.HOUSING, 1, "2026-01"))
    val rent = l.rules.single()
    val dec = YearMonth.of(2026, 12)
    fun Ledger.at(y: Int, m: Int) = entriesIn(YearMonth.of(y, m)).map { it.cents }
    val later = l.changeRule(rent.copy(cents = -90_000, from = "2027-03"), dec)
    assertEquals(listOf(-80_000L), later.at(2026, 1))
    assertEquals(listOf(-80_000L), later.at(2027, 2))
    assertEquals(listOf(-90_000L), later.at(2027, 3))
    // Picked earlier: the old amount reaches back, the new one starts on the month on screen.
    val earlier = l.changeRule(rent.copy(cents = -90_000, from = "2025-10"), dec)
    assertEquals(listOf(-80_000L), earlier.at(2025, 10))
    assertEquals(listOf(-90_000L), earlier.at(2026, 12))
    // A start past the rule's end drops that end, or the rule would never run again.
    val stopped = l.stopRule(rent.id, dec)
    val moved = stopped.changeRule(stopped.rules.single().copy(cents = -90_000, from = "2027-03"), dec)
    assertTrue(moved.at(2027, 1).isEmpty())
    assertEquals(listOf(-90_000L), moved.at(2027, 4))
  }

  @Test
  fun rulesKeepTheirPast() {
    val l = Ledger().addRule(Rule(0, "Rent", -80000, Category.HOUSING, 31, "2026-01"))
    val id = l.rules.single().id
    assertEquals("2026-02-28", l.entriesIn(YearMonth.of(2026, 2)).single().date)
    val raised = l.changeRule(l.rules.single().copy(cents = -85000), YearMonth.of(2026, 6))
    assertEquals(-80000L, raised.entriesIn(YearMonth.of(2026, 5)).single().cents)
    assertEquals(-85000L, raised.entriesIn(YearMonth.of(2026, 6)).single().cents)
    assertEquals(1, raised.entriesIn(YearMonth.of(2026, 6)).size)
    val stopped = raised.stopRule(raised.rules.last().id, YearMonth.of(2026, 8))
    assertTrue(stopped.entriesIn(YearMonth.of(2026, 9)).isEmpty())
    // A rule that hasn't started by then goes whole.
    assertTrue(l.stopRule(id, YearMonth.of(2025, 12)).rules.isEmpty())
  }

  @Test
  fun emergencyFundInMonths() {
    val l =
      Ledger()
        .save(Entry("", "2026-10-05", -100000, Category.HOUSING, "a"))
        .save(Entry("", "2026-11-05", -200000, Category.HOUSING, "b"))
        .addBalance(Balance(0, Pot.EMERGENCY, "Scalable", "2026-11-01", 500000))
        .addBalance(Balance(0, Pot.EMERGENCY, "Scalable", "2026-12-01", 600000))
    assertEquals(600000L, l.latest(Pot.EMERGENCY).single().cents)
    assertEquals(4.0, l.emergencyMonths(YearMonth.of(2026, 12))!!, 0.0)
    assertNull(Ledger().emergencyMonths(YearMonth.of(2026, 12)))
  }

  @Test
  fun money() {
    assertEquals(1250L, Money.parse("12,5"))
    assertEquals(1250L, Money.parse("12.50"))
    assertEquals(123456L, Money.parse("1.234,56"))
    assertEquals(123456L, Money.parse("1,234.56"))
    assertEquals(123400L, Money.parse("1.234"))
    assertEquals(500L, Money.parse("-5"))
    assertNull(Money.parse(""))
    assertEquals("€1,234.56", Money.format(123456, Locale.UK))
    assertEquals("1.3995", Money.shares(1.39951, Locale.UK))
    assertEquals("1,3995", Money.shares(1.39951, Locale.ITALY))
  }

  @Test
  fun goalAndPace() {
    var l = Ledger(goal = Goal("A year off", 1_000_000))
      .addRule(Rule(0, "Pay", 200_000, Category.INCOME, 27, "2026-08"))
      .addBalance(Balance(0, Pot.EMERGENCY, "Bank", "2026-11-01", 300_000))
    l = l.copy(trades = listOf(Trade("t1", "2026-10-02", TradeKind.BUY, "X", "X", 1.0, 100_000), Trade("t2", "2026-10-09", TradeKind.SELL, "X", "X", 0.5, 40_000)))
    for (m in listOf("2026-09", "2026-10", "2026-11")) l = l.save(Entry("", "$m-10", -150_000, Category.HOUSING, "Rent"))
    // Half the shares sold: half the cost goes, whatever the sale fetched.
    assertEquals(50_000L, l.holdings().sumOf { it.cents })
    assertEquals(listOf(Holding("X", "X", 0.5, 50_000)), l.holdings())
    assertEquals(350_000L, l.worth())
    assertEquals(50_000L, l.summary(YearMonth.of(2026, 11)).saved)
    assertEquals(25, l.summary(YearMonth.of(2026, 11)).savingsRate)
    assertEquals(50_000L, l.pace(YearMonth.of(2026, 12)))
    // 650,000 missing at 50,000 a month: 13 months.
    assertEquals(13, l.monthsToGoal(YearMonth.of(2026, 12)))
    // August had pay and no spending, so four months in a row.
    assertEquals(4, l.savingStreak(YearMonth.of(2026, 12)))
    assertNull(Ledger().monthsToGoal(YearMonth.of(2026, 12)))
    assertEquals(0, l.copy(goal = Goal("Small", 1)).monthsToGoal(YearMonth.of(2026, 12)))
    // Interest alone isn't pay: no rate, and the pace falls back to what was invested.
    val interestOnly = Ledger(trades = l.trades).save(Entry("tr-i", "2026-11-01", 45, Category.INCOME, "Interest", Source.TRADE_REPUBLIC)).save(Entry("", "2026-11-03", -5000, Category.DINING, "x"))
    assertNull(interestOnly.summary(YearMonth.of(2026, 11)).savingsRate)
    assertEquals(60_000L, interestOnly.pace(YearMonth.of(2026, 12)))
  }

  @Test
  fun laterThisMonthIsUpcoming() {
    val l = Ledger().addRule(Rule(0, "Rent", -80000, Category.HOUSING, 27, "2026-11")).save(Entry("", "2026-12-03", -2000, Category.DINING, "x"))
    val s = l.summary(YearMonth.of(2026, 12), today = LocalDate.of(2026, 12, 12))
    assertEquals(2000L, s.spent)
    assertEquals(80000L, s.upcoming)
    assertEquals(listOf(Category.DINING to 2000L), s.byCategory)
    // A past month has nothing upcoming.
    assertEquals(0L, l.summary(YearMonth.of(2026, 11), today = LocalDate.of(2026, 12, 12)).upcoming)
  }

  @Test
  fun yahooAnswers() {
    assertEquals("BTC-EUR", Yahoo.direct("BTC"))
    assertNull(Yahoo.direct("IE00B4L5Y983"))
    assertEquals("IWDA.L", Yahoo.firstSymbol("""{"quotes":[{"symbol":"IWDA.L","exchange":"LSE"}],"news":[]}"""))
    assertNull(Yahoo.firstSymbol("""{"count":0,"quotes":[]}"""))
    assertNull(Yahoo.firstSymbol("not json"))
    assertEquals(136.59 to "USD", Yahoo.price("""{"chart":{"result":[{"meta":{"currency":"USD","regularMarketPrice":136.59}}]}}"""))
    assertEquals(12.34 to "GBP", Yahoo.price("""{"chart":{"result":[{"meta":{"currency":"GBp","regularMarketPrice":1234.0}}]}}"""))
    assertNull(Yahoo.price("""{"chart":{"result":null,"error":{"code":"Not Found"}}}"""))
    assertEquals(12658L, Yahoo.cents(136.59, 0.9267))
  }

  @Test
  fun valuesAtTheLastPrice() {
    val l = Ledger(trades = listOf(Trade("t1", "2026-10-02", TradeKind.BUY, "X", "X", 2.0, 10_000), Trade("t2", "2026-10-02", TradeKind.BUY, "Y", "Y", 1.0, 5_000)), prices = mapOf("X" to Quote(6_000, 0)))
    val x = l.holdings().first { it.isin == "X" }
    assertEquals(12_000L, l.value(x))
    // Y has no price yet: it counts at cost.
    assertEquals(17_000L, l.investedNow())
  }

  @Test
  fun allocationAgainstTargets() {
    val l = Ledger(
      trades = listOf(Trade("t1", "2026-10-02", TradeKind.BUY, "X", "X", 1.0, 80_000), Trade("t2", "2026-10-02", TradeKind.BUY, "Y", "Y", 1.0, 20_000)),
      targets = mapOf("X" to 70.0, "Y" to 30.0),
    )
    val (x, y) = l.allocation()
    assertEquals(0.8, x.share, 1e-9)
    // 800 held against 700 wanted: 100 euros over, 10 points.
    assertEquals(10_000L, x.gap)
    assertEquals(10.0, x.points!!, 1e-9)
    assertEquals(-10_000L, y.gap)
    assertEquals(x, l.allocation().mostOff())
    assertNull(Ledger(trades = l.trades).allocation().mostOff())
  }

  @Test
  fun moneyOverflowAndHelpers() {
    // Very large input must return null instead of throwing ArithmeticException.
    assertNull(Money.parse("99999999999999999999999"))
    assertEquals("+€12.50", Money.signed(1250, Locale.UK))
    assertEquals("-€12.50", Money.signed(-1250, Locale.UK))
    assertEquals("€0.00", Money.signed(0, Locale.UK))
    assertEquals("80%", Money.sharePercent(0.8, Locale.UK))
    assertEquals("1.5%", Money.sharePercent(0.015, Locale.UK))
    assertEquals("<0.1%", Money.sharePercent(0.0001, Locale.UK))
    assertEquals("0%", Money.sharePercent(0.0, Locale.UK))
    assertEquals("33.3%", Money.targetPercent(33.3, Locale.UK))
    assertEquals("99.6%", Money.targetPercent(99.6, Locale.UK))
    assertEquals("90%", Money.targetPercent(90.0, Locale.UK))
    assertEquals("+4.2%", Money.percent(42, 1000, locale = Locale.UK))
    assertEquals("-18%", Money.percent(-180, 1000, locale = Locale.UK))
    assertEquals("6 months", Money.months(6.0, Locale.UK))
    assertEquals("5.5 months", Money.months(5.5, Locale.UK))
    assertEquals("1 month", Money.months(1.0, Locale.UK))
  }

  @Test
  fun sameDayBuyBeforeSell() {
    // Reverse-ordered trade list: sell appears before buy on the same date.
    val l =
      Ledger(
        trades = listOf(
          Trade("s1", "2026-10-05", TradeKind.SELL, "X", "X", 0.5, 60_000),
          Trade("b1", "2026-10-05", TradeKind.BUY, "X", "X", 1.0, 100_000),
        )
      )
    val h = l.holdings().single()
    assertEquals(0.5, h.shares, 1e-9)
    assertEquals(50_000L, h.cents)
  }

  @Test
  fun dashboardForHome() {
    val today = LocalDate.of(2026, 12, 12)
    val month = YearMonth.of(2026, 12)
    val l =
      Ledger(
        goal = Goal("Buffer", 1_000_000),
        trades = listOf(
          Trade("t1", "2026-10-02", TradeKind.BUY, "X", "Asset X", 2.0, 80_000),
          Trade("t2", "2026-10-02", TradeKind.BUY, "Y", "Asset Y", 1.0, 20_000),
        ),
        prices = mapOf("X" to Quote(50_000, 1000L)),
        targets = mapOf("X" to 70.0, "Y" to 25.0),
      )
        .addRule(Rule(0, "Pay", 300_000, Category.INCOME, 1, "2026-09"))
        .addRule(Rule(0, "Rent", -100_000, Category.HOUSING, 27, "2026-09"))
        .save(Entry("", "2026-11-05", -40_000, Category.GROCERIES, "Food"))
        .save(Entry("", "2026-12-05", -50_000, Category.GROCERIES, "Food"))
        .save(Entry("tr-r1", "2026-12-06", -1_500, Category.OTHER, "Mystery", Source.TRADE_REPUBLIC, review = true))
        .addBalance(Balance(0, Pot.PENSION, "Fund A", "2026-11-01", 250_000))
        .addBalance(Balance(0, Pot.EMERGENCY, "Bank B", "2026-12-01", 300_000))

    val snap = l.dashboard(month, today)
    // Worked out by hand. Worth: X 2 x 500 + Y at cost 200 + pension 2,500 + emergency 3,000.
    assertEquals(120_000L + 250_000 + 300_000, snap.worth)
    assertEquals(51_500L - 40_000, snap.versusLastMonth)
    assertTrue(snap.paid)
    // Pay 3,000, spent 515, rent still to come 1,000, nothing invested in December: 1,485 left, 49.5% kept.
    assertEquals(148_500L, snap.left)
    assertEquals(50, snap.savingsRate)
    // November kept 1,600, October 2,000 (September comes with the rules: 2,000 too), so 1,866.66 a month.
    assertEquals(186_666L, snap.pace)
    assertEquals(2, snap.monthsToGoal)
    assertEquals(3, snap.savingStreak)
    // 3,000 against an average of (1,400 + 1,000 + 1,000) / 3.
    assertEquals(2.6, snap.emergencyMonths!!, 0.0)
    assertEquals(LocalDate.of(2026, 12, 6), snap.importedUpTo)
    assertEquals(1, snap.toReviewCount)
    assertEquals(1, snap.upcomingEntries.size)
    assertEquals("Rent", snap.upcomingEntries.single().label)
    assertEquals(listOf("Asset Y"), snap.missingPriceNames)
    assertTrue(snap.targetsOffHundred)
    assertEquals(1000L, snap.oldestPriceAt)
  }

  @Test
  fun retroactiveRulesApplyToPastMonthsWithoutFabricatingEmptyHistory() {
    val l =
      Ledger()
        .addRule(Rule(0, "Rent", -80_000, Category.HOUSING, 1, "2026-12", retroactive = true))
        .addRule(Rule(0, "Pay", 200_000, Category.INCOME, 1, "2026-12", retroactive = true))
        .save(Entry("", "2026-11-05", -20_000, Category.GROCERIES, "Food"))
        .save(Entry("", "2026-12-05", -20_000, Category.GROCERIES, "Food"))
        .addBalance(Balance(0, Pot.PENSION, "Fund A", "2026-11-01", 100_000))
        .addBalance(Balance(0, Pot.PENSION, "Fund A", "2026-12-01", 125_000))

    // Retroactive rules appear in November and even October when viewed.
    assertEquals(100_000L, l.spent(YearMonth.of(2026, 11)))
    assertEquals(80_000L, l.spent(YearMonth.of(2026, 10)))
    // Dec vs Nov compares apples-to-apples (both include Rent + Food = 1000).
    assertEquals(0L, l.versusLastMonth(YearMonth.of(2026, 12), LocalDate.of(2026, 12, 12)))
    // Averages and streaks stop at earliestTrackedMonth (2026-11), never inventing 120 fake months.
    assertEquals(YearMonth.of(2026, 11), l.earliestTrackedMonth())
    assertEquals(100_000L, l.averageSpent(YearMonth.of(2026, 12)))
    assertEquals(1, l.savingStreak(YearMonth.of(2026, 12)))

    // Changing a retroactive rule's amount in Dec keeps old amount retroactively up to Nov.
    val rent = l.rules.first { it.label == "Rent" }
    val raised = l.changeRule(rent.copy(cents = -90_000), YearMonth.of(2026, 12))
    assertEquals(100_000L, raised.spent(YearMonth.of(2026, 11)))
    assertEquals(110_000L, raised.spent(YearMonth.of(2026, 12)))

    // Dashboard pot delta tracks change against previous snapshot.
    val snap = l.dashboard(YearMonth.of(2026, 12), LocalDate.of(2026, 12, 12))
    assertEquals(25_000L, snap.pots.first { it.pot == Pot.PENSION }.previousDelta)
    assertNull(snap.pots.first { it.pot == Pot.EMERGENCY }.previousDelta)
  }

  @Test
  fun learnsTradeRepublicMerchantsAndBuildsSixMonthTrend() {
    val firstCsv =
      """
      date,category,type,symbol,name,shares,price,amount,fee,tax,currency,mcc_code,counterparty_name,description,transaction_id
      2026-11-04,CASH,CARD_TRANSACTION,,,,,-9.99,,,EUR,1234,"Cafe Corner",,m1
      2026-11-10,CASH,CARD_TRANSACTION,,,,,-5.50,,,EUR,1234,"Cafe Corner",,m2
      """.trimIndent()
    val nextCsv =
      """
      date,category,type,symbol,name,shares,price,amount,fee,tax,currency,mcc_code,counterparty_name,description,transaction_id
      2026-12-03,CASH,CARD_TRANSACTION,,,,,-6.00,,,EUR,1234,"Cafe Corner",,m3
      """.trimIndent()

    val r1 = Ledger().importDetailed(TradeRepublic.parse(firstCsv))
    assertEquals(2, r1.added)
    assertEquals(2, r1.newReview)

    // Categorising one entry learns the merchant and resolves the other unreviewed row too.
    val learned = r1.ledger.learnMerchant("Cafe Corner", Category.DINING)
    assertTrue(learned.entries.all { it.category == Category.DINING && !it.review })

    // A future CSV import from the same merchant auto-categorises with zero review needed.
    val r2 = learned.importDetailed(TradeRepublic.parse(nextCsv))
    assertEquals(1, r2.added)
    assertEquals(0, r2.newReview)
    val m3 = r2.ledger.entries.first { it.id == "tr-m3" }
    assertEquals(Category.DINING, m3.category)
    assertFalse(m3.review)

    // Six-month trend covers Jul to Dec and matches Ledger.trend.
    val today = LocalDate.of(2026, 12, 12)
    val month = YearMonth.of(2026, 12)
    val snap = r2.ledger.dashboard(month, today)
    assertEquals(6, snap.trend.size)
    assertEquals(YearMonth.of(2026, 7), snap.trend.first().month)
    assertEquals(YearMonth.of(2026, 12), snap.trend.last().month)
    assertEquals(1549L, snap.trend[4].spent)
    assertEquals(600L, snap.trend[5].spent)
    assertEquals(r2.ledger.trend(month, 6, today), snap.trend)
  }

  @Test
  fun refusesABackupTheScreensCouldNotShow() {
    val good = Ledger().save(Entry("", "2026-11-05", -100, Category.DINING, "a")).addRule(Rule(0, "Rent", -80_000, Category.HOUSING, 31, "2026-01"))
    good.requireReadable()
    val entry = good.entries.single()
    val rule = good.rules.single()
    for (bad in listOf(
      good.copy(entries = listOf(entry.copy(date = "5/11/2026"))),
      good.copy(entries = listOf(entry, entry)),
      good.copy(rules = listOf(rule.copy(from = "January"))),
      good.copy(rules = listOf(rule.copy(dayOfMonth = 0))),
    )) assertTrue(runCatching { bad.requireReadable() }.isFailure)
  }

  @Test
  fun importSaysWhatItLeftOutAndTakesAnIdOnce() {
    val csv =
      """
      date,category,type,symbol,name,shares,price,amount,fee,tax,currency,mcc_code,counterparty_name,description,transaction_id
      2026-11-04,CASH,CARD_TRANSACTION,,,,,-9.99,,,EUR,5411,"Shop",,d1
      2026-11-04,CASH,CARD_TRANSACTION,,,,,-9.99,,,EUR,5411,"Shop",,d1
      2026-11-05,CORPORATE_ACTION,SPLIT,IE00B4L5Y983,Core MSCI World,10,,,,,EUR,,,,d2
      """.trimIndent()
    val tr = TradeRepublic.parse(csv)
    assertEquals(1, tr.skipped)
    assertEquals(1, Ledger().importDetailed(tr).added)
  }

  @Test
  fun homeCopyRotatesByDayAndSituation() {
    val l =
      Ledger(goal = Goal("Buffer", 1_000_000))
        .addRule(Rule(0, "Pay", 300_000, Category.INCOME, 1, "2026-09"))
        .save(Entry("", "2026-11-05", -100_000, Category.GROCERIES, "Food"))
        .save(Entry("", "2026-12-05", -100_000, Category.GROCERIES, "Food"))
    val s1 = l.dashboard(YearMonth.of(2026, 12), LocalDate.of(2026, 12, 13))
    val d1 = Copy.homeLine(s1)
    val d2 = Copy.homeLine(l.dashboard(YearMonth.of(2026, 12), LocalDate.of(2026, 12, 14)))
    assertTrue(d1.endsWith("."))
    assertTrue(d2.endsWith("."))
    assertTrue(d1.contains("${s1.monthsToGoal} months"))
    assertTrue(d1 != d2)
  }
}
