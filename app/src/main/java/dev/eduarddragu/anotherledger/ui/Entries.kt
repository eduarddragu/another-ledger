package dev.eduarddragu.anotherledger.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.eduarddragu.anotherledger.R
import dev.eduarddragu.anotherledger.domain.Category
import dev.eduarddragu.anotherledger.domain.Entry
import dev.eduarddragu.anotherledger.domain.Ledger
import dev.eduarddragu.anotherledger.domain.Money
import dev.eduarddragu.anotherledger.domain.Rule
import dev.eduarddragu.anotherledger.theme.DateLabel
import dev.eduarddragu.anotherledger.theme.Figure
import dev.eduarddragu.anotherledger.ui.components.ButtonLabel
import dev.eduarddragu.anotherledger.ui.components.Hairline
import dev.eduarddragu.anotherledger.ui.components.LineIcon
import dev.eduarddragu.anotherledger.ui.components.Screen
import dev.eduarddragu.anotherledger.ui.components.ScreenTitle
import dev.eduarddragu.anotherledger.ui.components.TextAction
import dev.eduarddragu.anotherledger.ui.components.rememberArrival
import dev.eduarddragu.anotherledger.ui.components.rise
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.absoluteValue

/** Filter modes for [EntriesScreen], serialised into route strings on the back stack. */
sealed interface EntriesFilter {
  data object All : EntriesFilter

  data class ByCategory(val category: Category) : EntriesFilter

  data object Review : EntriesFilter

  data object Upcoming : EntriesFilter

  data object Monthly : EntriesFilter

  fun encode(): String =
    when (this) {
      All -> ""
      is ByCategory -> "cat:${category.name}"
      Review -> "review"
      Upcoming -> "upcoming"
      Monthly -> "monthly"
    }

  companion object {
    fun decode(raw: String): EntriesFilter =
      when {
        raw.isEmpty() -> All
        raw == "review" -> Review
        raw == "upcoming" -> Upcoming
        raw == "monthly" -> Monthly
        raw.startsWith("cat:") -> runCatching { ByCategory(Category.valueOf(raw.removePrefix("cat:"))) }.getOrDefault(All)
        else -> runCatching { ByCategory(Category.valueOf(raw)) }.getOrDefault(All)
      }
  }
}

/** A month's entries grouped by date, with instant search (this month or all months), filter chips and monthly rule view. */
@Composable
fun EntriesScreen(
  ledger: Ledger,
  month: YearMonth,
  initialFilter: EntriesFilter,
  onEntry: (String) -> Unit,
  onAddMonthly: () -> Unit,
) {
  val today = LocalDate.now()
  val until = minOf(month.atEndOfMonth(), today)
  var filterKey by rememberSaveable(initialFilter.encode()) { mutableStateOf(initialFilter.encode()) }
  var query by rememberSaveable { mutableStateOf("") }
  var allMonths by rememberSaveable { mutableStateOf(false) }
  val filter = remember(filterKey) { EntriesFilter.decode(filterKey) }
  val trimmedQuery = query.trim().lowercase()
  val searching = trimmedQuery.isNotEmpty()

  val allInMonth = remember(ledger, month) { ledger.entriesIn(month) }
  val reviewCount = remember(ledger) { ledger.entries.count { it.review } }
  val upcomingCount = remember(allInMonth, until) { allInMonth.count { it.day > until } }
  val activeRules = remember(ledger, month) { ledger.rules.filter { it.runsIn(month) }.sortedBy { it.dayOfMonth } }

  val baseList =
    remember(ledger, allInMonth, filter, until, allMonths, searching) {
      val searchAll = allMonths && searching
      // Review spans all months so multi-month TR imports never hide older unreviewed rows.
      if (filter is EntriesFilter.Review) {
        return@remember ledger.entries.filter { it.review }.sortedWith(compareByDescending<Entry> { it.date }.thenBy { it.label })
      }
      val source =
        if (searchAll) {
          // Only the rules running this month: editing an ended one from here would bring it back.
          val ruleRows = ledger.rules.filter { it.runsIn(month) }.map { it.occurrence(month) }
          (ledger.entries + ruleRows).sortedWith(compareByDescending<Entry> { it.date }.thenBy { it.label })
        } else allInMonth
      when (filter) {
        EntriesFilter.All -> source
        is EntriesFilter.ByCategory -> source.filter { it.category == filter.category }
        EntriesFilter.Upcoming -> source.filter { it.day > until }.sortedWith(compareBy<Entry> { it.date }.thenBy { it.label })
        EntriesFilter.Monthly -> source.filter { it.id.startsWith("rule-") }
      }
    }

  val filtered =
    remember(baseList, trimmedQuery) {
      if (trimmedQuery.isEmpty()) baseList
      else
        baseList.filter { e ->
          e.label.lowercase().contains(trimmedQuery) ||
            e.category.label.lowercase().contains(trimmedQuery) ||
            Money.format(e.cents.absoluteValue).lowercase().contains(trimmedQuery)
        }
    }
  val grouped = remember(filtered) { filtered.groupBy { it.date }.toList() }
  val arrival = rememberArrival(2)
  val discreet = LocalDiscreet.current

  Screen(
    bottomBar = {
      if (filter is EntriesFilter.Monthly) {
        Spacer(Modifier.weight(1f))
        Button(onAddMonthly, shape = MaterialTheme.shapes.medium, modifier = Modifier.heightIn(min = 48.dp)) {
          ButtonLabel(R.drawable.ic_plus, "Add monthly rule")
        }
      }
    }
  ) {
    item(key = "title") {
      val label =
        when {
          filter is EntriesFilter.Review -> "All months"
          allMonths && searching -> "All months"
          else -> monthName(month) + if (month.year != YearMonth.now().year) " ${month.year}" else ""
        }
      val title =
        when (filter) {
          EntriesFilter.All -> "${filtered.size} entries"
          EntriesFilter.Review -> "${filtered.size} to review"
          EntriesFilter.Upcoming -> "${filtered.size} coming up"
          EntriesFilter.Monthly -> "${activeRules.size} monthly rules"
          is EntriesFilter.ByCategory -> {
            val net = filtered.filter { it.day <= until || (allMonths && searching) }.sumOf { it.cents }
            if (net == 0L) filter.category.label
            else if (discreet) "${filter.category.label}, €••••"
            else if (net > 0 && filter.category.spending) "${filter.category.label}, +${Money.format(net, whole = true)}"
            else "${filter.category.label}, ${Money.format(net.absoluteValue, whole = true)}"
          }
        }
      ScreenTitle(label, title, Modifier.padding(bottom = 12.dp).rise(arrival[0], 16.dp))
    }

    if (filter !is EntriesFilter.Monthly) {
      item(key = "search") {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          placeholder = { Text("Search merchant, category or amount") },
          leadingIcon = { LineIcon(R.drawable.ic_search, size = 18.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
          trailingIcon = {
            if (query.isNotEmpty()) {
              TextAction("Clear", { query = "" }, vertical = 4.dp, modifier = Modifier.padding(end = 12.dp))
            }
          },
          singleLine = true,
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).rise(arrival[0], 12.dp),
        )
      }
    }

    item(key = "filters") {
      FlowRow(
        Modifier.padding(bottom = 12.dp).rise(arrival[0], 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (searching && filter !is EntriesFilter.Monthly) {
          FilterChip(
            selected = allMonths,
            onClick = { allMonths = !allMonths },
            label = { Text("All months") },
            shape = MaterialTheme.shapes.small,
          )
        }
        FilterChip(
          selected = filter is EntriesFilter.All,
          onClick = { filterKey = EntriesFilter.All.encode() },
          label = { Text("All (${allInMonth.size})") },
          shape = MaterialTheme.shapes.small,
        )
        if (filter is EntriesFilter.ByCategory) {
          FilterChip(
            selected = true,
            onClick = { filterKey = EntriesFilter.All.encode() },
            label = { Text(filter.category.label) },
            shape = MaterialTheme.shapes.small,
          )
        }
        if (reviewCount > 0 || filter is EntriesFilter.Review) {
          FilterChip(
            selected = filter is EntriesFilter.Review,
            onClick = { filterKey = EntriesFilter.Review.encode() },
            label = { Text("To review ($reviewCount)") },
            shape = MaterialTheme.shapes.small,
          )
        }
        if (upcomingCount > 0 || filter is EntriesFilter.Upcoming) {
          FilterChip(
            selected = filter is EntriesFilter.Upcoming,
            onClick = { filterKey = EntriesFilter.Upcoming.encode() },
            label = { Text("Upcoming ($upcomingCount)") },
            shape = MaterialTheme.shapes.small,
          )
        }
        if (activeRules.isNotEmpty() || filter is EntriesFilter.Monthly) {
          FilterChip(
            selected = filter is EntriesFilter.Monthly,
            onClick = { filterKey = EntriesFilter.Monthly.encode() },
            label = { Text("Monthly (${activeRules.size})") },
            shape = MaterialTheme.shapes.small,
          )
        }
      }
    }

    if (filter is EntriesFilter.Monthly) {
      if (activeRules.isEmpty()) {
        item(key = "empty-rules") {
          Text(
            "No monthly rules running in ${monthName(month)}.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
          )
        }
      } else {
        items(activeRules.size, key = { "rule-${activeRules[it].id}" }) { i ->
          val r = activeRules[i]
          RuleRow(r) { onEntry("rule-${r.id}-$month") }
          if (i < activeRules.lastIndex) Hairline()
        }
      }
    } else if (filtered.isEmpty()) {
      item(key = "empty") {
        val emptyLine =
          when {
            searching && !allMonths -> "No matches in ${monthName(month)}. Try turning on All months."
            searching -> "No matching entries found."
            filter is EntriesFilter.Review -> "Everything is categorised."
            filter is EntriesFilter.Upcoming -> "Nothing else scheduled for ${monthName(month)}."
            else -> "No entries for this view yet."
          }
        Text(
          emptyLine,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 12.dp).rise(arrival[1], 12.dp),
        )
      }
    } else {
      grouped.forEachIndexed { groupIdx, (isoDate, dayEntries) ->
        item(key = "date-$isoDate") {
          val parsed = LocalDate.parse(isoDate)
          val showYear = (allMonths || filter is EntriesFilter.Review) && parsed.year != YearMonth.now().year
          val pattern = if (showYear) "EEE d MMM yyyy" else "EEE d MMM"
          val heading = parsed.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH)).uppercase()
          Text(
            heading,
            style = DateLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = if (groupIdx == 0) 4.dp else 18.dp, bottom = 4.dp),
          )
        }
        items(dayEntries.size, key = { dayEntries[it].id }) { i ->
          val e = dayEntries[i]
          EntryRow(e, showDate = false) { onEntry(e.id) }
          if (i < dayEntries.lastIndex) Hairline()
        }
      }
    }
  }
}

@Composable
private fun RuleRow(rule: Rule, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val start = YearMonth.parse(rule.from)
  val incoming = rule.cents > 0
  Row(
    Modifier.fillMaxWidth().clickable(onClickLabel = "Edit rule", onClick = onClick).padding(vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(rule.label.ifEmpty { rule.category.label }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val meta = "${rule.category.label} · day ${rule.dayOfMonth}"
        Text(meta, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (rule.retroactive) {
          Text("RETROACTIVE", style = MaterialTheme.typography.labelSmall, color = colors.primary)
        } else {
          Text("SINCE ${shortMonthName(start).uppercase()} ${start.year}", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
      }
    }
    Text(signedMoneyText(rule.cents), style = Figure, color = if (incoming) colors.primary else colors.onSurface)
  }
}
