package dev.eduarddragu.anotherledger.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.eduarddragu.anotherledger.R
import dev.eduarddragu.anotherledger.domain.Ledger
import dev.eduarddragu.anotherledger.domain.Money
import dev.eduarddragu.anotherledger.domain.comparableUntil
import dev.eduarddragu.anotherledger.domain.summary
import dev.eduarddragu.anotherledger.domain.trend
import dev.eduarddragu.anotherledger.domain.versusLastMonth
import dev.eduarddragu.anotherledger.theme.Figure
import dev.eduarddragu.anotherledger.theme.FigureSmall
import dev.eduarddragu.anotherledger.theme.NumeralsLarge
import dev.eduarddragu.anotherledger.theme.faint
import dev.eduarddragu.anotherledger.ui.components.ButtonLabel
import dev.eduarddragu.anotherledger.ui.components.Chevron
import dev.eduarddragu.anotherledger.ui.components.Hairline
import dev.eduarddragu.anotherledger.ui.components.LineIcon
import dev.eduarddragu.anotherledger.ui.components.PressCard
import dev.eduarddragu.anotherledger.ui.components.Screen
import dev.eduarddragu.anotherledger.ui.components.SectionLabel
import dev.eduarddragu.anotherledger.ui.components.TextAction
import dev.eduarddragu.anotherledger.ui.components.opticalStart
import dev.eduarddragu.anotherledger.ui.components.rememberArrival
import dev.eduarddragu.anotherledger.ui.components.rise
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.absoluteValue

/** A month's spending: the total, how it compares, and where it went. A category opens its entries. */
@Composable
fun SpendingScreen(ledger: Ledger, month: YearMonth, onMonth: (YearMonth) -> Unit, onEntries: (EntriesFilter) -> Unit, onAdd: () -> Unit) {
  val today = LocalDate.now()
  val current = YearMonth.from(today)
  val summary = remember(ledger, month, today) { ledger.summary(month, today) }
  val versus = remember(ledger, month, today) { ledger.versusLastMonth(month, today) }
  val until = remember(ledger, month, today) { ledger.comparableUntil(month, today) }
  val trend = remember(ledger, month, today) { ledger.trend(month, 6, today) }
  val arrival = rememberArrival(2)
  val colors = MaterialTheme.colorScheme

  Screen(
    bottomBar = {
      Spacer(Modifier.weight(1f))
      Button(onAdd, shape = MaterialTheme.shapes.medium, modifier = Modifier.heightIn(min = 48.dp)) { ButtonLabel(R.drawable.ic_plus, "Add") }
    }
  ) {
    item(key = "title") {
      Column(Modifier.padding(bottom = 20.dp).rise(arrival[0], 16.dp)) {
        SectionLabel("Spending · " + monthName(month) + if (month.year != current.year) " ${month.year}" else "")
        Spacer(Modifier.height(8.dp))
        // Lead amount in DM Sans SemiBold instead of thin serif figures for crisp scannability.
        Row {
          val totalText = moneyText(summary.spent, whole = true)
          Text(totalText, style = NumeralsLarge, color = colors.onSurface, modifier = Modifier.alignByBaseline().opticalStart(totalText, NumeralsLarge))
          Text(
            if (month == current) "SPENT SO FAR" else "SPENT",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.alignByBaseline().padding(start = 8.dp),
          )
        }
        val previous = monthName(month.minusMonths(1))
        val by =
          when {
            until != null && until < minOf(month.atEndOfMonth(), today) -> "in $previous by day ${until.dayOfMonth}, where the last import stops"
            month == current -> "by this time in $previous"
            else -> "in $previous"
          }
        val versusLine =
          when {
            summary.spent == 0L -> "Nothing spent yet."
            versus == null -> "Nothing imported for this month yet."
            versus == 0L -> "The same as $by."
            else -> moneyText(versus.absoluteValue, whole = true) + (if (versus < 0) " less than " else " more than ") + "$by."
          }
        Text(
          versusLine,
          style = MaterialTheme.typography.bodyMedium,
          color = if (versus != null && versus < 0 && summary.spent > 0) colors.primary else colors.onSurfaceVariant,
          modifier = Modifier.padding(top = 8.dp),
        )
        if (summary.upcoming > 0) {
          Text(
            "Still to come this month: " + moneyText(summary.upcoming, whole = true) + ".",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
          )
        }
        Row(Modifier.padding(top = 4.dp)) {
          TextAction("← ${monthName(month.minusMonths(1))}", { onMonth(month.minusMonths(1)) })
          Spacer(Modifier.weight(1f))
          if (month < current) TextAction("${monthName(month.plusMonths(1))} →", { onMonth(month.plusMonths(1)) })
        }
      }
    }

    if (trend.count { it.spent > 0 || it.income > 0 } >= 2) {
      item(key = "trend") {
        Column(Modifier.padding(bottom = 18.dp).rise(arrival[1], 16.dp)) {
          SectionLabel("Last 6 months", Modifier.padding(bottom = 10.dp))
          PressCard(onClick = null, onClickLabel = null) {
            TrendChart(trend, selected = month, onSelect = onMonth)
          }
        }
      }
    }

    item(key = "categories") {
      Column(Modifier.rise(arrival[1], 16.dp)) {
        if (summary.toReview > 0) {
          PressCard(onClick = { onEntries(EntriesFilter.Review) }, onClickLabel = "Review entries", modifier = Modifier.padding(bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              LineIcon(R.drawable.ic_alert, size = 18.dp, tint = colors.primary)
              Column(Modifier.weight(1f)) {
                val noun = if (summary.toReview == 1) "entry" else "entries"
                Text("${summary.toReview} $noun to review", style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
                Text("Unknown merchant category from Trade Republic.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
              }
              Chevron()
            }
          }
        }
        if (summary.byCategory.isNotEmpty()) {
          SectionLabel("Where it went", Modifier.padding(bottom = 12.dp))
          PressCard(onClick = null, onClickLabel = null) {
            val totalSpent = summary.spent.coerceAtLeast(1)
            summary.byCategory.forEachIndexed { idx, (category, cents) ->
              val share = cents.toDouble() / totalSpent
              Column(Modifier.fillMaxWidth().clickable(onClickLabel = "See its entries") { onEntries(EntriesFilter.ByCategory(category)) }.padding(vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                  Text(category.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                  Text(Money.sharePercent(share), style = FigureSmall, color = faint)
                  Text(moneyText(cents), style = Figure, color = colors.onSurface, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 84.dp))
                }
                Bar(share.toFloat(), Modifier.padding(top = 6.dp))
              }
              if (idx < summary.byCategory.lastIndex) Hairline()
            }
          }
        }
        if (summary.entries.isEmpty()) {
          Text(
            "Nothing here yet. Import a Trade Republic export from Home, or add one by hand.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
          )
        } else {
          Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextAction("All ${summary.entries.size} entries", { onEntries(EntriesFilter.All) }, vertical = 12.dp)
            if (summary.upcoming > 0) TextAction("Upcoming", { onEntries(EntriesFilter.Upcoming) }, vertical = 12.dp)
          }
        }
      }
    }
  }
}
