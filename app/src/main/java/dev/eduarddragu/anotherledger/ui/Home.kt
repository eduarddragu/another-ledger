package dev.eduarddragu.anotherledger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.eduarddragu.anotherledger.R
import dev.eduarddragu.anotherledger.data.Importer
import dev.eduarddragu.anotherledger.data.PriceSyncState
import dev.eduarddragu.anotherledger.data.Prices
import dev.eduarddragu.anotherledger.data.Store
import dev.eduarddragu.anotherledger.domain.Copy
import dev.eduarddragu.anotherledger.domain.DashboardSnapshot
import dev.eduarddragu.anotherledger.domain.Ledger
import dev.eduarddragu.anotherledger.domain.Money
import dev.eduarddragu.anotherledger.domain.Pot
import dev.eduarddragu.anotherledger.domain.Slice
import dev.eduarddragu.anotherledger.domain.dashboard
import dev.eduarddragu.anotherledger.domain.targetsOffHundred
import dev.eduarddragu.anotherledger.theme.Figure
import dev.eduarddragu.anotherledger.theme.FigureSmall
import dev.eduarddragu.anotherledger.theme.FigureStrong
import dev.eduarddragu.anotherledger.theme.Numerals
import dev.eduarddragu.anotherledger.theme.NumeralsLarge
import dev.eduarddragu.anotherledger.theme.faint
import dev.eduarddragu.anotherledger.ui.components.ButtonLabel
import dev.eduarddragu.anotherledger.ui.components.CardLabel
import dev.eduarddragu.anotherledger.ui.components.Chevron
import dev.eduarddragu.anotherledger.ui.components.Hairline
import dev.eduarddragu.anotherledger.ui.components.LineIcon
import dev.eduarddragu.anotherledger.ui.components.PressCard
import dev.eduarddragu.anotherledger.ui.components.RevealText
import dev.eduarddragu.anotherledger.ui.components.RollingNumber
import dev.eduarddragu.anotherledger.ui.components.Screen
import dev.eduarddragu.anotherledger.ui.components.TextAction
import dev.eduarddragu.anotherledger.ui.components.Tide
import dev.eduarddragu.anotherledger.ui.components.opticalStart
import dev.eduarddragu.anotherledger.ui.components.rememberArrival
import dev.eduarddragu.anotherledger.ui.components.rise
import dev.eduarddragu.anotherledger.ui.components.touchTarget
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.absoluteValue
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * All-in-one editorial dashboard: compact greeting with discreet mode toggle, net worth and goal
 * at the top, conditional attention strip when something needs action, then rich breakdowns for
 * This month (with inline 6-month trend), Investments and Pots, and a subtle Backup footer.
 */
@Composable
fun HomeScreen(
  ledger: Ledger,
  month: YearMonth,
  today: LocalDate,
  discreet: Boolean,
  onToggleDiscreet: () -> Unit,
  onMonth: (YearMonth) -> Unit,
  onSpending: () -> Unit,
  onEntries: (EntriesFilter) -> Unit,
  onEntry: (String) -> Unit,
  onInvestments: () -> Unit,
  onPots: () -> Unit,
  onBalance: (Pot) -> Unit,
  onGoal: () -> Unit,
  onBackup: () -> Unit,
  onAdd: () -> Unit,
) {
  val currentMonth = YearMonth.from(today)
  val snackbar = remember { SnackbarHostState() }
  val import = rememberImport()
  val scope = rememberCoroutineScope()
  val priceSync by Prices.state.collectAsStateWithLifecycle()
  val importNotice by Importer.notice.collectAsStateWithLifecycle()
  val snap = remember(ledger, month, today) { ledger.dashboard(month, today) }
  var editingPosition by rememberSaveable { mutableStateOf<String?>(null) }

  // Show feedback for both SAF picker imports and direct Android Share CSV imports, with a quick Review action.
  LaunchedEffect(importNotice?.id) {
    val n = importNotice ?: return@LaunchedEffect
    try {
      val result =
        snackbar.showSnackbar(
          message = n.message,
          actionLabel = if (n.reviewCount > 0) "Review" else null,
          duration = SnackbarDuration.Long,
        )
      if (result == SnackbarResult.ActionPerformed) onEntries(EntriesFilter.Review)
    } finally {
      Importer.dismiss(n.id)
    }
  }

  // Old prices are fetched quietly on open; the card updates in place when they land.
  LaunchedEffect(Unit) { if (Prices.stale()) Prices.refresh() }
  // 0 header, 1 worth/goal, 2 name reveal, 3 month card, 4 investments card, 5 pots card.
  val arrival = rememberArrival(6, durationOf = { if (it == 2) 900 else 520 })

  Screen(
    snackbarHostState = snackbar,
    bottomBar = {
      Button(onAdd, shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { ButtonLabel(R.drawable.ic_plus, "Add") }
    },
  ) {
    item(key = "hero") { HeroHeader(ledger, snap, discreet, onToggleDiscreet, onGoal, arrival) }

    if (snap.worth > 0 || ledger.goal != null) {
      item(key = "worth") {
        WorthCard(
          ledger = ledger,
          snap = snap,
          onGoal = onGoal,
          modifier = Modifier.rise(arrival[1], 16.dp).padding(bottom = 12.dp),
        )
      }
    }

    if (Store.lost()) {
      item(key = "lost") {
        PressCard(onClick = onBackup, onClickLabel = "Open import and backup", warmth = { 0.45f }, modifier = Modifier.rise(arrival[1], 16.dp).padding(bottom = 12.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LineIcon(R.drawable.ic_alert, size = 18.dp)
            Column(Modifier.weight(1f)) {
              Text("Your data couldn't be read", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
              Text("Restore a backup. The file was kept.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Chevron(size = 16.dp, tint = MaterialTheme.colorScheme.primary)
          }
        }
      }
    }

    val hasAlerts = snap.toReviewCount > 0 || snap.targetsOffHundred || snap.missingPriceNames.isNotEmpty()
    if (hasAlerts) {
      item(key = "alerts") {
        AttentionCard(
          snap = snap,
          onReview = { onEntries(EntriesFilter.Review) },
          onInvestments = onInvestments,
          modifier = Modifier.rise(arrival[1], 16.dp).padding(bottom = 12.dp),
        )
      }
    }

    item(key = "month") {
      MonthCard(
        snap = snap,
        currentMonth = currentMonth,
        onMonth = onMonth,
        onSpending = onSpending,
        onEntries = onEntries,
        onEntry = onEntry,
        modifier = Modifier.rise(arrival[3], 16.dp).padding(bottom = 12.dp),
      )
    }

    item(key = "investments") {
      InvestmentsCard(
        ledger = ledger,
        snap = snap,
        sync = priceSync,
        onInvestments = onInvestments,
        onEditPosition = { editingPosition = it },
        onRefresh = { scope.launch { Prices.refresh(force = true) } },
        onImport = import,
        modifier = Modifier.rise(arrival[4], 16.dp).padding(bottom = 12.dp),
      )
    }

    item(key = "pots") {
      PotsCard(
        snap = snap,
        onPots = onPots,
        onBalance = onBalance,
        modifier = Modifier.rise(arrival[5], 16.dp),
      )
    }

    item(key = "footer") {
      Row(
        Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          Modifier.touchTarget(Modifier.clickable(role = Role.Button, onClickLabel = "Open import and backup", onClick = onBackup))
            .padding(vertical = 6.dp)
        ) {
          CardLabel(lead = listOf("IMPORT & BACKUP"), state = snap.importedUpTo?.let { "UP TO ${shortDate(it.toString()).uppercase()}" } ?: "CSV · JSON")
        }
      }
    }
  }

  editingPosition?.let { isin ->
    val slice = snap.slices.firstOrNull { it.holding.isin == isin } ?: return@let
    PositionDialog(
      ledger = ledger,
      s = slice,
      onDone = { changedSymbol ->
        editingPosition = null
        if (changedSymbol) scope.launch { Prices.refresh(force = true) }
      },
    )
  }
}

@Composable
private fun HeroHeader(
  ledger: Ledger,
  snap: DashboardSnapshot,
  discreet: Boolean,
  onToggleDiscreet: () -> Unit,
  onGoal: () -> Unit,
  arrival: List<Animatable<Float, AnimationVector1D>>,
) {
  val name = stringResource(R.string.owner_name)
  val hour = LocalTime.now().hour
  val greeting = if (hour < 5 || hour >= 18) "Good evening," else if (hour < 12) "Good morning," else "Good afternoon,"
  val state = if (snap.monthsToGoal == 0) "GOAL REACHED" else if (snap.savingStreak >= 2) "${snap.savingStreak} MONTHS SAVING" else null
  val line = Copy.homeLine(snap)
  val colors = MaterialTheme.colorScheme
  val goal = ledger.goal

  Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      CardLabel(
        lead = listOf(snap.today.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)).uppercase()),
        state = state,
        modifier = Modifier.weight(1f).rise(arrival[0]),
      )
      Box(
        Modifier.touchTarget(
          Modifier.clickable(
            role = Role.Button,
            onClickLabel = if (discreet) "Show amounts" else "Hide amounts",
            onClick = onToggleDiscreet,
          )
        )
      ) {
        LineIcon(
          icon = if (discreet) R.drawable.ic_eye_off else R.drawable.ic_eye,
          modifier = Modifier.semantics { contentDescription = if (discreet) "Show amounts" else "Hide amounts" },
          size = 19.dp,
          tint = if (discreet) colors.primary else colors.onSurfaceVariant,
        )
      }
    }

    Spacer(Modifier.height(6.dp))
    Row(
      Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Column(Modifier.weight(1f)) {
        val display = MaterialTheme.typography.displaySmall.copy(fontSize = 30.sp, lineHeight = 32.sp, letterSpacing = (-0.6).sp)
        Text(greeting, style = display, modifier = Modifier.rise(arrival[0], 12.dp))
        // RevealText adds 12dp horizontal blur room; shift left so the italic name sits flush with the greeting.
        Box(Modifier.offset(x = (-12).dp)) {
          RevealText(
            "$name.",
            style = display.copy(fontSize = 36.sp, lineHeight = 40.sp, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium),
            color = colors.primary,
            progress = { arrival[2].value },
          )
        }
        Text(
          line,
          style = MaterialTheme.typography.bodyMedium,
          color = colors.onSurfaceVariant,
          modifier = Modifier.padding(top = 4.dp).rise(arrival[0], 8.dp),
        )
      }

      if (goal != null) {
        val reached = snap.monthsToGoal == 0
        val fraction = (snap.worth.toFloat() / goal.cents.coerceAtLeast(1)).coerceIn(0f, 1f)
        Tide(
          fraction = fraction,
          reached = reached,
          description = if (reached) "Goal reached" else "${(fraction * 100).roundToInt()}% of goal",
          appear = { arrival[1].value },
          size = 72.dp,
          modifier = Modifier.clickable(role = Role.Button, onClickLabel = "Change the goal", onClick = onGoal),
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            when {
              reached -> LineIcon(R.drawable.ic_check, size = 24.dp)
              snap.monthsToGoal != null -> {
                RollingNumber(snap.monthsToGoal.toLong(), Numerals.copy(fontSize = 18.sp, lineHeight = 20.sp), colors.onSurface)
                Text("MO", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
              }
              else -> Text("${(fraction * 100).roundToInt()}%", style = FigureSmall, color = colors.onSurface)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun WorthCard(ledger: Ledger, snap: DashboardSnapshot, onGoal: () -> Unit, modifier: Modifier = Modifier) {
  val colors = MaterialTheme.colorScheme
  val goal = ledger.goal
  val pension = snap.pots.first { it.pot == Pot.PENSION }.total
  val emergency = snap.pots.first { it.pot == Pot.EMERGENCY }.total
  val invColor = colors.primary
  val penColor = colors.onSurface.copy(alpha = 0.72f)
  val emgColor = colors.onSurfaceVariant.copy(alpha = 0.50f)

  PressCard(onClick = onGoal, onClickLabel = if (goal == null) "Set a goal" else "Change the goal", modifier = modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      CardLabel(
        Modifier.weight(1f),
        lead = listOf("NET WORTH"),
        state = if (snap.monthsToGoal == 0) "GOAL REACHED" else null,
        trail = listOfNotNull(goal?.label?.uppercase()),
        maxLines = 1,
      )
      if (goal == null) {
        Text("Set goal", style = MaterialTheme.typography.labelLarge, color = colors.primary)
      } else {
        Chevron(size = 16.dp)
      }
    }

    Row(Modifier.padding(top = 6.dp)) {
      val worthText = moneyText(snap.worth, whole = true)
      Text(worthText, style = NumeralsLarge, color = colors.primary, modifier = Modifier.alignByBaseline().opticalStart(worthText, NumeralsLarge))
      if (goal != null) {
        Text(
          "of ${moneyText(goal.cents, whole = true)}",
          style = MaterialTheme.typography.bodyMedium,
          color = colors.onSurfaceVariant,
          modifier = Modifier.alignByBaseline().padding(start = 8.dp),
        )
      }
    }

    if (snap.worth > 0) {
      StackedBar(
        segments = listOf(snap.invested.toFloat() to invColor, pension.toFloat() to penColor, emergency.toFloat() to emgColor),
        modifier = Modifier.padding(top = 12.dp),
      )
      FlowRow(
        Modifier.padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        if (snap.invested > 0) LegendDot("Investments", moneyText(snap.invested, whole = true), invColor)
        if (pension > 0) LegendDot("Pension", moneyText(pension, whole = true), penColor)
        if (emergency > 0) LegendDot("Emergency", moneyText(emergency, whole = true), emgColor)
      }
    }

    if (goal != null) {
      val goalLine =
        when (val n = snap.monthsToGoal) {
          0 -> AnnotatedString("Goal reached. Ready for the next one.")
          null -> AnnotatedString(if (!snap.paid && snap.pace == null) "Add your pay to estimate when you'll reach it." else "No forward pace in the last three months.")
          else -> {
            val anchor = YearMonth.from(snap.today)
            val at = anchor.plusMonths(n.toLong())
            figureLine(
              "By ",
              monthName(at) + (if (at.year != anchor.year) " ${at.year}" else ""),
              ", putting aside ${moneyText(snap.pace ?: 0, whole = true)} a month.",
            )
          }
        }
      Text(goalLine, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
    }
  }
}

@Composable
private fun LegendDot(label: String, value: String, color: Color) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
    Box(Modifier.size(7.dp).clip(CircleShape).background(color))
    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = FigureSmall, color = MaterialTheme.colorScheme.onSurface)
  }
}

@Composable
private fun AttentionCard(
  snap: DashboardSnapshot,
  onReview: () -> Unit,
  onInvestments: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val items = buildList {
    if (snap.toReviewCount > 0) {
      val noun = if (snap.toReviewCount == 1) "entry" else "entries"
      add(Triple("${snap.toReviewCount} $noun to review", "Unknown merchant category", onReview))
    }
    if (snap.targetsOffHundred) {
      add(Triple("Targets add up to ${Money.targetPercent(snap.targetsSum!!)}", "Adjust target shares to 100%", onInvestments))
    }
    if (snap.missingPriceNames.isNotEmpty()) {
      val noun = if (snap.missingPriceNames.size == 1) "position" else "positions"
      add(Triple("${snap.missingPriceNames.size} $noun without a price", snap.missingPriceNames.joinToString(", "), onInvestments))
    }
  }

  PressCard(onClick = null, onClickLabel = null, warmth = { 0.45f }, modifier = modifier) {
    items.forEachIndexed { i, (title, sub, action) ->
      Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = title, onClick = action).padding(vertical = if (items.size == 1) 0.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        LineIcon(R.drawable.ic_alert, size = 18.dp, tint = colors.primary)
        Column(Modifier.weight(1f)) {
          Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(sub, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Chevron(size = 16.dp, tint = colors.primary)
      }
      if (i < items.lastIndex) Hairline(Modifier.padding(vertical = 8.dp))
    }
  }
}

@Composable
private fun MonthCard(
  snap: DashboardSnapshot,
  currentMonth: YearMonth,
  onMonth: (YearMonth) -> Unit,
  onSpending: () -> Unit,
  onEntries: (EntriesFilter) -> Unit,
  onEntry: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val s = snap.summary
  var showAllCategories by rememberSaveable(snap.month.toString()) { mutableStateOf(false) }
  var showAllUpcoming by rememberSaveable(snap.month.toString()) { mutableStateOf(false) }
  var showTrend by rememberSaveable { mutableStateOf(false) }
  val hasTrend = snap.trend.count { it.spent > 0 || it.income > 0 } >= 2

  PressCard(onClick = null, onClickLabel = null, modifier = modifier) {
    // Card title row: tap title/chevron for full SpendingScreen, or step months inline.
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      val title = if (snap.isCurrentMonth) "This month" else monthName(snap.month) + if (snap.month.year != currentMonth.year) " ${snap.month.year}" else ""
      Row(
        Modifier.weight(1f).clickable(onClickLabel = "See spending", onClick = onSpending),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Chevron(size = 18.dp)
      }
      TextAction("←", { onMonth(snap.month.minusMonths(1)) }, vertical = 4.dp, onClickLabel = "Previous month")
      Text(
        shortMonthName(snap.month).uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = if (snap.month < currentMonth) colors.primary else colors.onSurfaceVariant,
        modifier = if (snap.month < currentMonth) Modifier.clickable(onClickLabel = "Jump to current month") { onMonth(currentMonth) } else Modifier,
      )
      TextAction(
        "→",
        { onMonth(snap.month.plusMonths(1)) },
        enabled = snap.month < currentMonth,
        vertical = 4.dp,
        onClickLabel = "Next month",
      )
    }

    // Lead KPI + vs last month delta.
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(Modifier.weight(1f)) {
        if (snap.paid) {
          val rate = snap.savingsRate ?: 0
          val leadText = "$rate%"
          val positive = rate > 0
          Text(leadText, style = NumeralsLarge, color = if (positive) colors.primary else colors.onSurface, modifier = Modifier.alignByBaseline().opticalStart(leadText, NumeralsLarge))
          Text("KEPT", style = MaterialTheme.typography.labelMedium, color = if (positive) colors.primary else colors.onSurfaceVariant, modifier = Modifier.alignByBaseline().padding(start = 8.dp))
        } else {
          val leadText = moneyText(s.spent, whole = true)
          Text(leadText, style = NumeralsLarge, color = colors.onSurface, modifier = Modifier.alignByBaseline().opticalStart(leadText, NumeralsLarge))
          Text("SPENT", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.alignByBaseline().padding(start = 8.dp))
        }
      }
      if (s.spent > 0 && snap.versusLastMonth != null && snap.comparedUntil != null) {
        // The days are named when the imports stop short of today: "vs 1–12 Nov".
        val short = snap.comparedUntil < minOf(snap.month.atEndOfMonth(), snap.today)
        val prevLabel = (if (short) "1–${snap.comparedUntil.dayOfMonth} " else "") + shortMonthName(snap.month.minusMonths(1))
        val deltaText =
          when {
            snap.versusLastMonth == 0L -> "Same vs $prevLabel"
            else -> "${signedMoneyText(snap.versusLastMonth, whole = true)} vs $prevLabel"
          }
        Text(
          deltaText,
          style = FigureSmall,
          color = if (snap.versusLastMonth < 0) colors.primary else colors.onSurfaceVariant,
          modifier = Modifier.padding(bottom = 4.dp),
        )
      }
    }

    // Cashflow split bar (Spent / Coming / Invested / Left) when paid.
    if (snap.paid && s.income > 0) {
      val spentColor = colors.onSurface.copy(alpha = 0.78f)
      val comingColor = colors.onSurfaceVariant.copy(alpha = 0.48f)
      val investedColor = colors.primary.copy(alpha = 0.50f)
      val leftColor = colors.primary
      StackedBar(
        segments = listOf(
          s.spent.toFloat() to spentColor,
          s.upcoming.toFloat() to comingColor,
          s.invested.coerceAtLeast(0L).toFloat() to investedColor,
          snap.left.coerceAtLeast(0L).toFloat() to leftColor,
        ),
        modifier = Modifier.padding(top = 12.dp),
      )
    }

    // Cashflow rows with DM Sans labels and aligned Geist Mono amounts.
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
      if (snap.paid) {
        CashRow("Income", signedMoneyText(s.income), valueColor = colors.onSurface)
        CashRow("Spent", if (s.spent > 0) signedMoneyText(-s.spent) else moneyText(0), valueColor = colors.onSurface)
      }
      if (s.upcoming > 0) CashRow("Coming", signedMoneyText(-s.upcoming), valueColor = colors.onSurfaceVariant)
      if (s.invested != 0L) CashRow("Invested", moneyText(s.invested), valueColor = colors.onSurface)
      if (snap.paid) {
        Hairline(Modifier.padding(vertical = 3.dp))
        CashRow(
          label = "Left",
          value = moneyText(snap.left),
          strong = true,
          valueColor = if (snap.left > 0) colors.primary else colors.onSurface,
        )
      }
    }

    if (!snap.paid) {
      Text("Add your pay to see what's left.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    } else if ((snap.savingsRate ?: 0) <= 0) {
      Text("More went out than came in.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    }

    // Collapsible 6-month trend right inside Home when at least 2 months have activity.
    if (hasTrend) {
      Hairline(Modifier.padding(top = 12.dp, bottom = 6.dp))
      Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Toggle 6-month trend") { showTrend = !showTrend }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        CardLabel(Modifier.weight(1f), lead = listOf("6-MONTH TREND"))
        Text(if (showTrend) "Hide" else "Show", style = MaterialTheme.typography.labelLarge, color = colors.primary)
      }
      AnimatedVisibility(visible = showTrend) {
        TrendChart(
          points = snap.trend,
          selected = snap.month,
          onSelect = onMonth,
          modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
        )
      }
    }

    // Inline spending breakdown by category (top 4, expandable in place).
    if (s.byCategory.isNotEmpty()) {
      Hairline(Modifier.padding(top = 12.dp, bottom = 12.dp))
      CardLabel(lead = listOf("WHERE IT WENT"))
      Spacer(Modifier.height(6.dp))
      val totalSpent = s.spent.coerceAtLeast(1)
      val visible = if (showAllCategories) s.byCategory else s.byCategory.take(4)
      visible.forEach { (category, cents) ->
        val share = cents.toDouble() / totalSpent
        Column(
          Modifier.fillMaxWidth()
            .clickable(onClickLabel = "See ${category.label} entries") { onEntries(EntriesFilter.ByCategory(category)) }
            .padding(vertical = 6.dp),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(category.label, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(Money.sharePercent(share), style = FigureSmall, color = faint)
            Text(moneyText(cents), style = Figure, color = colors.onSurface, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 84.dp))
          }
          Bar(share.toFloat(), Modifier.padding(top = 5.dp), height = 4.dp)
        }
      }
      if (s.byCategory.size > 4) {
        TextAction(
          text = if (showAllCategories) "Show fewer categories" else "Show all ${s.byCategory.size} categories",
          onClick = { showAllCategories = !showAllCategories },
          vertical = 6.dp,
        )
      }
    }

    // Inline upcoming bills so "Coming" is immediately clear without drilling down.
    if (snap.upcomingEntries.isNotEmpty()) {
      Hairline(Modifier.padding(top = 12.dp, bottom = 10.dp))
      CardLabel(lead = listOf("COMING UP"), trail = listOf(moneyText(s.upcoming, whole = true)))
      Spacer(Modifier.height(4.dp))
      val shownUpcoming = if (showAllUpcoming) snap.upcomingEntries else snap.upcomingEntries.take(3)
      shownUpcoming.forEach { entry ->
        EntryRow(entry, compact = true) { onEntry(entry.id) }
      }
      if (snap.upcomingEntries.size > 3) {
        TextAction(
          text = if (showAllUpcoming) "Show fewer" else "Show all ${snap.upcomingEntries.size} upcoming",
          onClick = { showAllUpcoming = !showAllUpcoming },
          vertical = 6.dp,
        )
      }
    }

    // Inline recent entries preview + quick links to full / filtered lists.
    if (snap.recentEntries.isNotEmpty()) {
      Hairline(Modifier.padding(top = 12.dp, bottom = 10.dp))
      CardLabel(lead = listOf("RECENT"))
      Spacer(Modifier.height(4.dp))
      snap.recentEntries.take(3).forEach { entry ->
        EntryRow(entry, compact = true) { onEntry(entry.id) }
      }
    }

    if (s.entries.isNotEmpty()) {
      Hairline(Modifier.padding(top = 8.dp, bottom = 4.dp))
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        TextAction("All ${s.entries.size} entries", { onEntries(EntriesFilter.All) }, vertical = 6.dp)
        if (s.entries.any { it.id.startsWith("rule-") }) {
          TextAction("Monthly rules", { onEntries(EntriesFilter.Monthly) }, vertical = 6.dp, color = colors.onSurfaceVariant)
        }
      }
    }
  }
}

@Composable
private fun CashRow(label: String, value: String, valueColor: Color, strong: Boolean = false) {
  val colors = MaterialTheme.colorScheme
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(
      label,
      style = MaterialTheme.typography.bodyMedium.let { if (strong) it.copy(fontWeight = FontWeight.Medium) else it },
      color = if (strong) colors.onSurface else colors.onSurfaceVariant,
      modifier = Modifier.weight(1f),
    )
    Text(value, style = if (strong) FigureStrong else Figure, color = valueColor)
  }
}

@Composable
private fun InvestmentsCard(
  ledger: Ledger,
  snap: DashboardSnapshot,
  sync: PriceSyncState,
  onInvestments: () -> Unit,
  onEditPosition: (String) -> Unit,
  onRefresh: () -> Unit,
  onImport: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val palette = allocationColors()
  var showAll by rememberSaveable { mutableStateOf(false) }

  PressCard(onClick = null, onClickLabel = null, modifier = modifier) {
    Row(
      Modifier.fillMaxWidth().clickable(onClickLabel = "Open investments", onClick = onInvestments),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text("Investments", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
      Chevron(size = 18.dp)
    }

    if (snap.slices.isEmpty()) {
      Text(
        "Import or share a Trade Republic CSV to track holdings, live prices and target allocation.",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(top = 10.dp),
      )
      TextAction("Import TR", onImport, icon = R.drawable.ic_import, vertical = 8.dp)
      return@PressCard
    }

    val move = snap.invested - snap.cost
    val up = snap.anyPriced && move >= 0
    Row(Modifier.padding(top = 8.dp)) {
      val totalText = moneyText(snap.invested, whole = true)
      Text(totalText, style = NumeralsLarge, color = colors.primary, modifier = Modifier.alignByBaseline().opticalStart(totalText, NumeralsLarge))
      val moveText =
        if (!snap.anyPriced) "AT COST"
        else "${Money.percent(move, snap.cost)} (${signedMoneyText(move, whole = true)})"
      Text(
        moveText,
        style = if (!snap.anyPriced) MaterialTheme.typography.labelMedium else FigureSmall,
        color = if (up) colors.primary else colors.onSurfaceVariant,
        modifier = Modifier.alignByBaseline().padding(start = 10.dp),
      )
    }

    // Stacked allocation bar showing portfolio weights at a glance.
    StackedBar(
      segments = snap.slices.mapIndexed { idx, s -> s.share.toFloat() to palette[idx % palette.size] },
      modifier = Modifier.padding(top = 12.dp),
    )

    // Readable 2-line position rows: tap a position to edit its target share or Yahoo symbol inline.
    Spacer(Modifier.height(10.dp))
    val shown = if (showAll) snap.slices else snap.slices.take(5)
    shown.forEachIndexed { idx, s ->
      HomePositionRow(
        slice = s,
        priced = ledger.prices[s.holding.isin] != null,
        dotColor = palette[idx % palette.size],
        onClick = { onEditPosition(s.holding.isin) },
      )
      if (idx < shown.lastIndex) Hairline()
    }

    AnimatedVisibility(visible = snap.slices.size > 5) {
      TextAction(
        text = if (showAll) "Show fewer positions" else "Show all ${snap.slices.size} positions",
        onClick = { showAll = !showAll },
        vertical = 6.dp,
      )
    }

    // Footer: price freshness + inline refresh without leaving Home.
    Hairline(Modifier.padding(top = 8.dp, bottom = 4.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      val status =
        when {
          sync.updating -> "Updating prices..."
          sync.failed -> "Couldn't update" + (snap.oldestPriceAt?.let { " · ${formatPriceTime(it)}" } ?: "")
          snap.oldestPriceAt != null -> "Prices · ${formatPriceTime(snap.oldestPriceAt)}"
          else -> "At cost · no prices yet"
        }
      Text(status, style = MaterialTheme.typography.bodySmall, color = faint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
      TextAction(
        text = "Update",
        onClick = onRefresh,
        enabled = !sync.updating,
        icon = R.drawable.ic_refresh,
        vertical = 6.dp,
      )
    }
  }
}

@Composable
private fun HomePositionRow(slice: Slice, priced: Boolean, dotColor: Color, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val h = slice.holding
  val gain = slice.value - h.cents
  val up = priced && gain >= 0

  Column(
    Modifier.fillMaxWidth().clickable(onClickLabel = "Edit ${h.name}", onClick = onClick).padding(vertical = 9.dp),
    verticalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
      Text(
        h.name,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
        color = colors.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Text(moneyText(slice.value), style = Figure, color = colors.onSurface)
    }
    Row(Modifier.padding(start = 15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      val gapAmount = if (slice.gap != null) moneyText(slice.gap.absoluteValue, whole = true) else null
      val shareInfo =
        buildString {
          append(Money.sharePercent(slice.share))
          if (slice.target != null) {
            append(" / target ")
            append(Money.sharePercent(slice.target))
          }
          if (gapAmount != null && slice.points != null && slice.points!!.absoluteValue >= 1.0) {
            append(" · ")
            append(if (slice.points!! > 0) "trim " else "add ")
            append(gapAmount)
          }
        }
      Text(shareInfo, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
      Text(
        if (!priced) "NO PRICE" else Money.percent(gain, h.cents),
        style = FigureSmall,
        color = if (up) colors.primary else colors.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun PotsCard(
  snap: DashboardSnapshot,
  onPots: () -> Unit,
  onBalance: (Pot) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  PressCard(onClick = null, onClickLabel = null, modifier = modifier) {
    Row(
      Modifier.fillMaxWidth().clickable(onClickLabel = "Open pots", onClick = onPots),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text("Pots", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
      Chevron(size = 18.dp)
    }

    if (snap.potsTotal > 0) {
      val totalText = moneyText(snap.potsTotal, whole = true)
      Text(
        totalText,
        style = NumeralsLarge,
        color = colors.primary,
        modifier = Modifier.padding(top = 8.dp).opticalStart(totalText, NumeralsLarge),
      )
    }

    Spacer(Modifier.height(10.dp))
    snap.pots.forEachIndexed { idx, potSnap ->
      Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Update ${potSnap.pot.label}") { onBalance(potSnap.pot) }.padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            potSnap.pot.label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = colors.onSurface,
          )
          val deltaSuffix = potSnap.previousDelta?.takeIf { it != 0L }?.let { " · ${signedMoneyText(it, whole = true)}" } ?: ""
          val detail =
            when {
              potSnap.accounts.isEmpty() -> "Not set up yet. Tap to add."
              potSnap.accounts.size == 1 -> "${potSnap.accounts.first().account} · updated ${shortDate(potSnap.lastUpdated!!)}$deltaSuffix"
              else -> "${potSnap.accounts.size} accounts · updated ${shortDate(potSnap.lastUpdated!!)}$deltaSuffix"
            }
          Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
          if (potSnap.pot == Pot.EMERGENCY && snap.emergencyMonths != null) {
            Text(
              figureLine("Covers ", Money.months(snap.emergencyMonths), " of spending."),
              style = MaterialTheme.typography.bodySmall,
              color = colors.onSurfaceVariant,
            )
          }
        }
        Text(
          if (potSnap.accounts.isEmpty()) "Add" else moneyText(potSnap.total),
          style = if (potSnap.accounts.isEmpty()) MaterialTheme.typography.labelLarge else Figure,
          color = if (potSnap.accounts.isEmpty()) colors.primary else colors.onSurface,
        )
        if (potSnap.accounts.isNotEmpty()) Chevron(size = 16.dp)
      }
      if (idx < snap.pots.lastIndex) Hairline()
    }
  }
}
