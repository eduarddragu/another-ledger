package dev.eduarddragu.anotherledger.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.eduarddragu.anotherledger.R
import dev.eduarddragu.anotherledger.data.Prices
import dev.eduarddragu.anotherledger.data.Store
import dev.eduarddragu.anotherledger.domain.Ledger
import dev.eduarddragu.anotherledger.domain.Money
import dev.eduarddragu.anotherledger.domain.Slice
import dev.eduarddragu.anotherledger.domain.allocation
import dev.eduarddragu.anotherledger.domain.mostOff
import dev.eduarddragu.anotherledger.theme.Figure
import dev.eduarddragu.anotherledger.theme.FigureSmall
import dev.eduarddragu.anotherledger.theme.NumeralsLarge
import dev.eduarddragu.anotherledger.theme.NumeralsSmall
import dev.eduarddragu.anotherledger.theme.faint
import dev.eduarddragu.anotherledger.ui.components.CardLabel
import dev.eduarddragu.anotherledger.ui.components.Chevron
import dev.eduarddragu.anotherledger.ui.components.Field
import dev.eduarddragu.anotherledger.ui.components.Hairline
import dev.eduarddragu.anotherledger.ui.components.PressCard
import dev.eduarddragu.anotherledger.ui.components.Screen
import dev.eduarddragu.anotherledger.ui.components.SectionLabel
import dev.eduarddragu.anotherledger.ui.components.TextAction
import dev.eduarddragu.anotherledger.ui.components.opticalStart
import dev.eduarddragu.anotherledger.ui.components.rememberArrival
import dev.eduarddragu.anotherledger.ui.components.rise
import kotlin.math.absoluteValue
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * What's held on Trade Republic: the whole at today's prices, how it sits against the target shares,
 * then a card per position (value, move, share against target). Prices older than half an hour are
 * fetched on arrival. A tap on a position sets its target share and, when Yahoo can't find it, its symbol.
 */
@Composable
fun InvestmentsScreen(ledger: Ledger) {
  val scope = rememberCoroutineScope()
  val sync by Prices.state.collectAsStateWithLifecycle()
  var editing by rememberSaveable { mutableStateOf<String?>(null) }
  fun update(force: Boolean) {
    if (sync.updating) return
    scope.launch { Prices.refresh(force) }
  }
  LaunchedEffect(Unit) { update(force = false) }

  val slices = remember(ledger) { ledger.allocation() }
  val cost = slices.sumOf { it.holding.cents }
  val now = slices.sumOf { it.value }
  val priced = slices.any { ledger.prices[it.holding.isin] != null }
  val oldest = slices.mapNotNull { ledger.prices[it.holding.isin]?.at }.minOrNull()
  val targeted = slices.filter { it.target != null }
  val missingNames = remember(ledger, slices) { slices.filter { ledger.prices[it.holding.isin] == null }.map { it.holding.name } }
  val arrival = rememberArrival(2)
  val colors = MaterialTheme.colorScheme

  Screen(
    bottomBar = {
      Text(
        when {
          sync.updating -> "Updating prices..."
          sync.failed -> "Couldn't update" + (oldest?.let { " · ${formatPriceTime(it)}" } ?: "")
          oldest != null -> "Prices · ${formatPriceTime(oldest)}"
          else -> "No prices yet"
        },
        style = MaterialTheme.typography.bodySmall,
        color = faint,
      )
      Spacer(Modifier.weight(1f))
      TextAction("Update prices", { update(force = true) }, enabled = !sync.updating && slices.isNotEmpty(), icon = R.drawable.ic_refresh)
    }
  ) {
    item(key = "title") {
      Column(Modifier.padding(bottom = 20.dp).rise(arrival[0], 16.dp)) {
        SectionLabel("Investments")
        Spacer(Modifier.height(8.dp))
        if (slices.isEmpty()) {
          Text("Nothing held yet.", style = MaterialTheme.typography.headlineSmall)
          Text("Import a Trade Republic export from Home.", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        } else {
          val gain = now - cost
          val totalText = moneyText(now, whole = true)
          Row {
            Text(totalText, style = NumeralsLarge, color = colors.primary, modifier = Modifier.alignByBaseline().opticalStart(totalText, NumeralsLarge))
            Text(
              if (!priced) "AT COST" else Money.percent(gain, cost),
              style = Figure,
              color = if (priced && gain >= 0) colors.primary else colors.onSurfaceVariant,
              modifier = Modifier.alignByBaseline().padding(start = 10.dp),
            )
          }
          val line =
            when {
              !priced -> AnnotatedString("At cost, ${moneyText(cost, whole = true)} put in. Prices are on their way.")
              gain >= 0 -> figureLine("Up ", moneyText(gain, whole = true), " on the ${moneyText(cost, whole = true)} put in.")
              else -> AnnotatedString("Down ${moneyText(gain.absoluteValue, whole = true)} on the ${moneyText(cost, whole = true)} put in.")
            }
          Text(line, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
          if (!sync.updating && missingNames.isNotEmpty()) {
            CardLabel(Modifier.padding(top = 10.dp), state = "NO PRICE", trail = missingNames.map { it.uppercase() })
            Text("Tap a position to set its Yahoo symbol.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
          }
        }
      }
    }
    if (slices.isNotEmpty()) {
      item(key = "allocation") { Allocation(slices, targeted, Modifier.rise(arrival[1], 16.dp)) }
      item(key = "positions-label") { SectionLabel("Positions", Modifier.padding(top = 24.dp, bottom = 12.dp)) }
      items(slices.size, key = { slices[it].holding.isin }) { i ->
        Position(slices[i], priced = ledger.prices[slices[i].holding.isin] != null, Modifier.padding(bottom = 12.dp)) { editing = slices[i].holding.isin }
      }
    }
  }

  editing?.let { isin ->
    PositionDialog(
      ledger = ledger,
      s = slices.firstOrNull { it.holding.isin == isin } ?: return@let,
      onDone = { changedSymbol ->
        editing = null
        if (changedSymbol) update(force = true)
      },
    )
  }
}

/** How the whole sits against the targets: stacked bar, readable rows, and what's furthest off. */
@Composable
private fun Allocation(slices: List<Slice>, targeted: List<Slice>, modifier: Modifier = Modifier) {
  val colors = MaterialTheme.colorScheme
  val palette = allocationColors()
  PressCard(onClick = null, onClickLabel = null, modifier = modifier) {
    Text("Allocation", style = MaterialTheme.typography.titleLarge)
    StackedBar(
      segments = slices.mapIndexed { idx, s -> s.share.toFloat() to palette[idx % palette.size] },
      modifier = Modifier.padding(top = 12.dp),
    )
    slices.forEachIndexed { i, s ->
      Row(
        Modifier.padding(top = if (i == 0) 14.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(s.holding.name, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(
          Money.sharePercent(s.share) + (s.target?.let { " / ${Money.sharePercent(it)}" } ?: ""),
          style = FigureSmall,
          color = colors.onSurfaceVariant,
        )
      }
    }
    val sum = targeted.sumOf { it.target!! * 100.0 }
    val off = slices.mostOff()
    val caption =
      when {
        targeted.isEmpty() -> AnnotatedString("Tap a position to set the share you want it to be.")
        kotlin.math.abs(sum - 100.0) > 0.05 -> figureLine("The targets add up to ", Money.targetPercent(sum), ", not 100%.")
        off == null || (off.points!!.absoluteValue < 1.0) -> AnnotatedString("Everything is within a point of its target.")
        else -> offLine(off)
      }
    Hairline(Modifier.padding(top = 12.dp, bottom = 10.dp))
    Text(caption, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
  }
}

/** Harmonious editorial tonal shades derived from the single-accent palette for stacked bars. */
@Composable
fun allocationColors() =
  listOf(
    MaterialTheme.colorScheme.primary,
    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
    MaterialTheme.colorScheme.primary.copy(alpha = 0.52f),
    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
    MaterialTheme.colorScheme.outline,
  )

/** "NASDAQ100 is 6 points over: about €150 to take out." */
@Composable
fun offLine(s: Slice): AnnotatedString {
  val points = s.points!!.absoluteValue.roundToInt()
  return figureLine(
    s.holding.name + " is ",
    (if (points == 1) "1 point " else "$points points ") + if (s.points!! > 0) "over" else "under",
    ": about ${moneyText(s.gap!!.absoluteValue, whole = true)} to " + (if (s.points!! > 0) "take out." else "put in."),
  )
}

@Composable
private fun Position(s: Slice, priced: Boolean, modifier: Modifier, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val h = s.holding
  val gain = s.value - h.cents
  PressCard(onClick, onClickLabel = "Set its target", modifier = modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(h.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
      Chevron()
    }
    Row(Modifier.padding(top = 8.dp)) {
      Text(moneyText(s.value), style = NumeralsSmall, color = colors.primary, modifier = Modifier.alignByBaseline())
      Text(
        if (!priced) "NO PRICE" else "${Money.percent(gain, h.cents)} (${signedMoneyText(gain, whole = true)})",
        style = FigureSmall,
        color = if (priced && gain >= 0) colors.primary else colors.onSurfaceVariant,
        modifier = Modifier.alignByBaseline().padding(start = 10.dp),
      )
    }
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Line("Shares", if (LocalDiscreet.current) "••••" else Money.shares(h.shares))
      Line("Cost", moneyText(h.cents))
      Line("Share of portfolio", Money.sharePercent(s.share) + (s.target?.let { " · target " + Money.sharePercent(it) } ?: ""))
    }
    TargetBar(s.share.toFloat(), s.target?.toFloat(), Modifier.padding(top = 12.dp))
    if (s.gap != null && s.points!!.absoluteValue >= 1.0) {
      Text(offLine(s), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
    }
  }
}

@Composable
private fun Line(label: String, value: String) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
    Text(value, style = Figure, color = MaterialTheme.colorScheme.onSurface)
  }
}

/**
 * The share of all as a bar, with a tick where the target is. Scales dynamically for small positions
 * (e.g. 2% to 15%) so the bar and target tick stay clearly separated instead of bunching at the left edge.
 */
@Composable
private fun TargetBar(share: Float, target: Float?, modifier: Modifier) {
  val colors = MaterialTheme.colorScheme
  val peak = max(share, target ?: share)
  val ceiling = if (peak < 0.25f) max(peak * 1.35f, 0.12f) else 1f
  Spacer(
    modifier.fillMaxWidth().height(12.dp).drawBehind {
      val y = (size.height - 5.dp.toPx()) / 2
      val r = CornerRadius(2.5.dp.toPx())
      drawRoundRect(colors.surfaceContainerHighest, Offset(0f, y), Size(size.width, 5.dp.toPx()), r)
      drawRoundRect(colors.primary, Offset(0f, y), Size(size.width * (share / ceiling).coerceIn(0.02f, 1f), 5.dp.toPx()), r)
      if (target != null) {
        val x = size.width * (target / ceiling).coerceIn(0.01f, 0.99f)
        drawRoundRect(colors.onSurface, Offset(x - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height), CornerRadius(1.dp.toPx()))
      }
    }
  )
}

/** A position's target share and Yahoo symbol. Reports whether the symbol changed, so prices are fetched again. */
@Composable
fun PositionDialog(ledger: Ledger, s: Slice, onDone: (Boolean) -> Unit) {
  val isin = s.holding.isin
  var target by rememberSaveable(isin) { mutableStateOf(ledger.targets[isin]?.let { Money.targetPercent(it).removeSuffix("%") } ?: "") }
  var symbol by rememberSaveable(isin) { mutableStateOf(ledger.tickers[isin] ?: "") }
  val percent = target.trim().replace(',', '.').toDoubleOrNull()
  val valid = target.isBlank() || (percent != null && percent in 0.0..100.0)
  AlertDialog(
    onDismissRequest = { onDone(false) },
    title = { Text(s.holding.name, style = MaterialTheme.typography.titleLarge) },
    text = {
      Column {
        Text("The share of your investments you want it to be. Leave empty for none.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Field(target, { target = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(5) }, "Target", Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true, isError = !valid, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), suffix = { Text("%") })
        Field(symbol, { symbol = it.trim().uppercase() }, "Yahoo symbol", Modifier.fillMaxWidth().padding(top = 16.dp), singleLine = true, supportingText = { Text("Leave empty to find it by itself.") })
      }
    },
    confirmButton = {
      TextButton(enabled = valid, onClick = {
        val newSymbol = symbol.takeIf { it.isNotBlank() }
        val symbolChanged = newSymbol != ledger.tickers[isin]
        Store.update { l ->
          l.copy(
            targets = if (percent == null) l.targets - isin else l.targets + (isin to percent),
            // Clearing the field removes the override so Yahoo search can find it fresh; a changed symbol drops the cached quote.
            tickers = if (newSymbol == null) l.tickers - isin else l.tickers + (isin to newSymbol),
            prices = if (symbolChanged) l.prices - isin else l.prices,
          )
        }
        onDone(symbolChanged)
      }) { Text("Save") }
    },
    dismissButton = { TextButton({ onDone(false) }) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) } },
    shape = MaterialTheme.shapes.extraLarge,
  )
}
