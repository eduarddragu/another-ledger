package dev.eduarddragu.anotherledger.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.eduarddragu.anotherledger.data.Importer
import dev.eduarddragu.anotherledger.domain.Entry
import dev.eduarddragu.anotherledger.domain.Money
import dev.eduarddragu.anotherledger.domain.MonthPoint
import dev.eduarddragu.anotherledger.theme.Figure
import dev.eduarddragu.anotherledger.theme.FigureSmall
import dev.eduarddragu.anotherledger.theme.FigureStrong
import dev.eduarddragu.anotherledger.theme.NumeralsLarge
import dev.eduarddragu.anotherledger.theme.faint
import dev.eduarddragu.anotherledger.ui.components.Chevron
import dev.eduarddragu.anotherledger.ui.components.PressCard
import dev.eduarddragu.anotherledger.ui.components.TextAction
import dev.eduarddragu.anotherledger.ui.components.opticalStart
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.launch

/** When true, euro amounts are masked across all screens while percentages and bars stay visible. */
val LocalDiscreet = compositionLocalOf { false }

private const val MASKED_EURO = "€••••"

@Composable
fun moneyText(cents: Long, whole: Boolean = false): String =
  if (LocalDiscreet.current) MASKED_EURO else Money.format(cents, whole = whole)

@Composable
fun signedMoneyText(cents: Long, whole: Boolean = false): String =
  if (LocalDiscreet.current) MASKED_EURO else Money.signed(cents, whole = whole)

/** Opens the file picker for a Trade Republic CSV and routes through [Importer] for unified snackbar feedback. */
@Composable
fun rememberImport(): () -> Unit {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val launcher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri == null) return@rememberLauncherForActivityResult
      scope.launch { Importer.importUri(context, uri) }
    }
  return { launcher.launch(arrayOf("text/*", "application/csv", "application/octet-stream", "application/vnd.ms-excel")) }
}

/**
 * One transaction row: clean DM Sans title and readable metadata on the left, tabular Geist Mono
 * signed amount on the right. Only brief status badges (REVIEW, UPCOMING, MONTHLY) stay mono caps.
 */
@Composable
fun EntryRow(entry: Entry, modifier: Modifier = Modifier, showDate: Boolean = true, compact: Boolean = false, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val upcoming = entry.day > LocalDate.now()
  val incoming = entry.cents > 0
  val vertical = if (compact) 8.dp else 10.dp
  Row(
    modifier.fillMaxWidth().clickable(onClickLabel = "Edit", onClick = onClick).padding(vertical = vertical),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        entry.label.ifEmpty { entry.category.label },
        style = if (compact) MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium) else MaterialTheme.typography.bodyLarge,
        color = if (upcoming) colors.onSurfaceVariant else colors.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val meta = if (showDate) "${shortDate(entry.date)} · ${entry.category.label}" else entry.category.label
        Text(meta, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        val tag =
          when {
            entry.review -> "REVIEW"
            upcoming -> "UPCOMING"
            entry.id.startsWith("rule-") -> "MONTHLY"
            else -> null
          }
        if (tag != null) {
          Text(
            tag,
            style = MaterialTheme.typography.labelSmall,
            color = if (entry.review || upcoming) colors.primary else colors.onSurfaceVariant,
          )
        }
      }
    }
    Text(
      signedMoneyText(entry.cents),
      style = if (compact) FigureSmall else Figure,
      color = if (upcoming) colors.onSurfaceVariant else if (incoming) colors.primary else colors.onSurface,
    )
  }
}

/**
 * A section's card: serif title with optional trailing chevron, big DM Sans lead number with a mono
 * unit on its baseline, readable DM Sans rows paired with aligned Geist Mono amounts, and an optional
 * sans caption.
 */
@Composable
fun PotCard(
  title: String,
  rows: List<Pair<String, Long>>,
  caption: AnnotatedString?,
  onClick: (() -> Unit)?,
  modifier: Modifier = Modifier,
  onClickLabel: String = "Update",
  lead: String? = null,
  leadUnit: String? = null,
  leadAccent: Boolean = false,
  leadUnitAccent: Boolean = leadAccent,
  emphasise: String? = null,
  emptyAction: String = "Add",
) {
  val colors = MaterialTheme.colorScheme
  PressCard(onClick, onClickLabel = onClickLabel, modifier = modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
      if (lead == null && rows.isEmpty()) Text(emptyAction, style = MaterialTheme.typography.labelLarge, color = colors.primary)
      else if (onClick != null) Chevron()
    }
    if (lead != null) {
      val color = if (leadAccent) colors.primary else colors.onSurface
      Row(Modifier.padding(top = 8.dp)) {
        Text(lead, style = NumeralsLarge, color = color, modifier = Modifier.alignByBaseline().opticalStart(lead, NumeralsLarge))
        if (leadUnit != null) {
          Text(
            leadUnit.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = if (leadUnitAccent) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.alignByBaseline().padding(start = 8.dp),
          )
        }
      }
    }
    rows.forEachIndexed { i, (what, cents) ->
      val strong = what == emphasise
      Row(
        Modifier.padding(top = if (i == 0) 14.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          what,
          style = MaterialTheme.typography.bodyMedium.let { if (strong) it.copy(fontWeight = FontWeight.Medium) else it },
          color = if (strong) colors.onSurface else colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Text(
          moneyText(cents),
          style = if (strong) FigureStrong else Figure,
          color = if (strong && cents > 0) colors.primary else colors.onSurface,
        )
      }
    }
    if (caption != null) Text(caption, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
  }
}

/**
 * Editorial 6-month vertical bar chart: switches between Spent and Saved when paid months exist.
 * Tapping a month selects it so you can inspect that month right away.
 */
@Composable
fun TrendChart(
  points: List<MonthPoint>,
  selected: YearMonth,
  onSelect: (YearMonth) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (points.isEmpty()) return
  val colors = MaterialTheme.colorScheme
  val hasPaid = points.any { it.paid }
  var showSaved by rememberSaveable { mutableStateOf(false) }
  val modeSaved = hasPaid && showSaved
  val values = points.map { if (modeSaved) it.saved.coerceAtLeast(0L) else it.spent }
  val peak = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
  val activePoint = points.firstOrNull { it.month == selected } ?: points.last()
  val activeValue = if (modeSaved) activePoint.saved else activePoint.spent

  Column(modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      val label = "${shortMonthName(activePoint.month)} · ${if (modeSaved) signedMoneyText(activeValue, whole = true) else moneyText(activeValue, whole = true)}"
      Text(label, style = FigureSmall, color = colors.onSurface, modifier = Modifier.weight(1f))
      if (hasPaid) {
        TextAction(
          text = if (modeSaved) "Spent" else "Saved",
          onClick = { showSaved = !showSaved },
          vertical = 2.dp,
          color = colors.primary,
        )
      }
    }
    Spacer(Modifier.height(10.dp))
    Row(
      Modifier.fillMaxWidth().height(92.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.Bottom,
    ) {
      points.forEachIndexed { idx, pt ->
        val v = values[idx]
        val isSelected = pt.month == selected
        val fraction = if (v <= 0L) 0.05f else (v.toFloat() / peak).coerceIn(0.08f, 1f)
        val barColor =
          when {
            isSelected -> colors.primary
            v <= 0L -> colors.surfaceContainerHighest
            modeSaved -> colors.primary.copy(alpha = 0.42f)
            else -> colors.onSurface.copy(alpha = 0.35f)
          }
        Column(
          Modifier.weight(1f).clickable(onClickLabel = "View ${monthName(pt.month)}") { onSelect(pt.month) },
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Box(Modifier.fillMaxWidth().height(70.dp), contentAlignment = Alignment.BottomCenter) {
            Box(
              Modifier.fillMaxWidth(0.72f)
                .height((70f * fraction).dp)
                .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                .background(barColor)
            )
          }
          Spacer(Modifier.height(6.dp))
          Text(
            shortMonthName(pt.month).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) colors.primary else faint,
            maxLines = 1,
          )
        }
      }
    }
  }
}

/** A plain line with one [figure] in the accent, semibold: the number a caption is about. */
@Composable
fun figureLine(before: String, figure: String, after: String = ""): AnnotatedString {
  val accent = MaterialTheme.colorScheme.primary
  return buildAnnotatedString {
    append(before)
    withStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold)) { append(figure) }
    append(after)
  }
}

/** A thin bar filled to [fraction], for a share of the total or of a goal. */
@Composable
fun Bar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 5.dp, color: Color = MaterialTheme.colorScheme.primary) {
  val radius = height / 2
  Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(radius)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
    Box(Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).height(height).clip(RoundedCornerShape(radius)).background(color))
  }
}

/**
 * A segmented horizontal bar showing how a whole splits into parts (net worth, cashflow, allocation).
 * Segments with non-positive weights are skipped; small positive segments remain visible via minimum weight.
 */
@Composable
fun StackedBar(segments: List<Pair<Float, Color>>, modifier: Modifier = Modifier, height: Dp = 7.dp) {
  val visible = segments.filter { it.first > 0f }
  val radius = height / 2
  if (visible.isEmpty()) {
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(radius)).background(MaterialTheme.colorScheme.surfaceContainerHighest))
    return
  }
  val total = visible.sumOf { it.first.toDouble() }.toFloat().coerceAtLeast(1e-6f)
  Row(
    modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(radius)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
    horizontalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    visible.forEach { (weight, color) ->
      Box(Modifier.weight((weight / total).coerceAtLeast(0.02f)).height(height).background(color))
    }
  }
}

/** Formats a price fetch epoch timestamp cleanly ("Sun 13 Dec, 11:29"). */
fun formatPriceTime(epochSeconds: Long): String =
  Instant.ofEpochSecond(epochSeconds).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.ENGLISH))

fun monthName(month: YearMonth): String = month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

fun shortMonthName(month: YearMonth): String = month.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)

fun shortDate(iso: String): String = LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
