package dev.eduarddragu.anotherledger.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.eduarddragu.anotherledger.R
import dev.eduarddragu.anotherledger.data.Store
import dev.eduarddragu.anotherledger.domain.Category
import dev.eduarddragu.anotherledger.domain.Entry
import dev.eduarddragu.anotherledger.domain.Ledger
import dev.eduarddragu.anotherledger.domain.Money
import dev.eduarddragu.anotherledger.domain.Rule
import dev.eduarddragu.anotherledger.domain.Source
import dev.eduarddragu.anotherledger.theme.Motion
import dev.eduarddragu.anotherledger.ui.components.ConfirmDelete
import dev.eduarddragu.anotherledger.ui.components.ConfirmDiscard
import dev.eduarddragu.anotherledger.ui.components.Field
import dev.eduarddragu.anotherledger.ui.components.LineIcon
import dev.eduarddragu.anotherledger.ui.components.SaveButton
import dev.eduarddragu.anotherledger.ui.components.Screen
import dev.eduarddragu.anotherledger.ui.components.ScreenTitle
import dev.eduarddragu.anotherledger.ui.components.SectionLabel
import dev.eduarddragu.anotherledger.ui.components.TextAction
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.absoluteValue
import kotlinx.coroutines.delay

/**
 * One entry, new or existing, or a monthly rule ([ruleId]). A Trade Republic row keeps its amount and
 * date (the export is the truth, and a reimport wouldn't bring a deletion back anyway); its name and
 * category can change, which is how a "review" row gets placed.
 */
@Composable
fun EntryEditor(
  ledger: Ledger,
  entryId: String?,
  ruleId: Int?,
  month: YearMonth,
  defaultMonthly: Boolean = false,
  onClose: () -> Unit,
) {
  val entry = entryId?.let { id -> ledger.entries.firstOrNull { it.id == id } }
  val rule = ruleId?.let { id -> ledger.rules.firstOrNull { it.id == id } }
  val imported = entry?.source == Source.TRADE_REPUBLIC
  // A rule that starts in or after the month on screen (and isn't retroactive) has no past to keep: it can go whole.
  val startsHere = rule != null && !rule.retroactive && YearMonth.parse(rule.from) >= month
  val initialCents = entry?.cents ?: rule?.cents ?: 0
  // Show a rule's real start month (from + dayOfMonth) so editing its start date works cleanly.
  val initialDate =
    entry?.day
      ?: rule?.let {
        val startMonth = YearMonth.parse(it.from)
        startMonth.atDay(it.dayOfMonth.coerceAtMost(startMonth.lengthOfMonth()))
      }
      ?: LocalDate.now().coerceAtMost(month.atEndOfMonth())

  var label by rememberSaveable { mutableStateOf(entry?.label ?: rule?.label ?: "") }
  var amount by rememberSaveable { mutableStateOf(if (initialCents == 0L) "" else Money.format(initialCents.absoluteValue).filter { it.isDigit() || it == ',' || it == '.' }) }
  var incoming by rememberSaveable { mutableStateOf(initialCents > 0) }
  var category by rememberSaveable { mutableStateOf(entry?.category ?: rule?.category ?: Category.GROCERIES) }
  var date by rememberSaveable { mutableStateOf(initialDate.toString()) }
  var monthly by rememberSaveable { mutableStateOf(rule != null || defaultMonthly) }
  var retroactive by rememberSaveable { mutableStateOf(rule?.retroactive ?: false) }
  var applyToPast by rememberSaveable { mutableStateOf(false) }
  var pickingDate by rememberSaveable { mutableStateOf(false) }
  var confirmDelete by rememberSaveable { mutableStateOf(false) }
  var confirmDiscard by rememberSaveable { mutableStateOf(false) }
  var saved by rememberSaveable { mutableStateOf(false) }

  // A new entry starts from its amount, with the keyboard up once the screen has slid in.
  val amountFocus = remember { FocusRequester() }
  var askedForAmount by rememberSaveable { mutableStateOf(entry != null || rule != null) }
  LaunchedEffect(Unit) {
    if (askedForAmount) return@LaunchedEffect
    delay(Motion.ENTRANCE.toLong())
    askedForAmount = true
    amountFocus.requestFocus()
  }

  val cents = Money.parse(amount)?.let { if (incoming) it else -it }
  val valid = cents != null && cents != 0L
  val day = LocalDate.parse(date)
  // Where a new amount starts: the month on screen, or a later start picked with it. Before that the old amount stays.
  val changesFrom = rule?.changesFrom(YearMonth.from(day), month) ?: month
  val startMoved = rule != null && !rule.retroactive && !retroactive && YearMonth.from(day) > YearMonth.parse(rule.from)
  val ruleRanBefore = rule != null && (rule.retroactive || YearMonth.parse(rule.from) < changesFrom)
  val ruleMoneyChanged = rule != null && cents != null && (rule.cents != cents || rule.dayOfMonth != day.dayOfMonth)
  val dirty =
    label != (entry?.label ?: rule?.label ?: "") ||
      cents != initialCents.takeIf { it != 0L } ||
      category != (entry?.category ?: rule?.category ?: Category.GROCERIES) ||
      date != initialDate.toString() ||
      monthly != (rule != null || defaultMonthly) ||
      retroactive != (rule?.retroactive ?: false)
  BackHandler(dirty && !saved) { confirmDiscard = true }

  fun save() {
    if (saved || cents == null) return
    saved = true
    val chosenMonth = YearMonth.from(day)
    Store.update { l ->
      when {
        rule != null -> {
          val updated =
            rule.copy(
              label = label.trim(),
              cents = cents,
              category = category,
              dayOfMonth = day.dayOfMonth,
              from = if (retroactive) rule.from else chosenMonth.toString(),
              retroactive = retroactive,
            )
          l.changeRule(updated, month, applyToPast = applyToPast && !startMoved)
        }
        monthly ->
          l.addRule(
            Rule(
              id = 0,
              label = label.trim(),
              cents = cents,
              category = category,
              dayOfMonth = day.dayOfMonth,
              from = chosenMonth.toString(),
              retroactive = retroactive,
            )
          )
        else -> {
          val next = l.save(Entry(entry?.id ?: "", date, cents, category, label.trim(), entry?.source ?: Source.MANUAL, review = false))
          // Learn Trade Republic merchant categories so future CSV imports auto-categorise the same merchant.
          if (entry != null && entry.source == Source.TRADE_REPUBLIC) next.learnMerchant(entry.label, category) else next
        }
      }
    }
    onClose()
  }

  Screen(
    bottomBar = {
      if (rule != null) TextAction(if (startsHere) "Delete" else "Stop after ${monthName(month)}", { confirmDelete = true }, color = MaterialTheme.colorScheme.onSurfaceVariant, icon = R.drawable.ic_trash)
      else if (entry != null && !imported) TextAction("Delete", { confirmDelete = true }, color = MaterialTheme.colorScheme.onSurfaceVariant, icon = R.drawable.ic_trash)
      SaveButton(enabled = valid, onClick = ::save, modifier = Modifier.weight(1f))
    }
  ) {
    item(key = "title") {
      ScreenTitle(
        label = when {
          rule != null -> "Every month"
          imported -> "From Trade Republic"
          entry != null -> "Entry"
          else -> "New entry"
        },
        title = if (entry == null && rule == null) (if (incoming) "What came in?" else "What did it cost?") else label.ifEmpty { category.label },
        modifier = Modifier.padding(bottom = 24.dp),
      )
    }
    item(key = "fields") {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Field(label, { label = it }, "What", Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        if (imported) {
          Text("${signedMoneyText(initialCents)} on ${shortDate(entry.date)}. Amount and date come from the export.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
          Halves("Spent", "Received", second = incoming) { isIncoming ->
            incoming = isIncoming
            if (isIncoming && category == Category.GROCERIES) category = Category.INCOME
            else if (!isIncoming && category == Category.INCOME) category = Category.GROCERIES
          }
          Field(amount, { amount = it }, "Amount", Modifier.fillMaxWidth().focusRequester(amountFocus), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), suffix = { Text("€") })
          if (entry == null && rule == null) {
            Halves("Once", "Every month", second = monthly) { monthly = it }
          }
          DateField(
            label = if (monthly) (if (retroactive) "Day of month" else "Starts") else "Date",
            value = day.format(DateTimeFormatter.ofPattern("EEE d MMMM yyyy", Locale.ENGLISH)),
            note =
              when {
                !monthly -> null
                retroactive -> "On the ${ordinal(day.dayOfMonth)} of every month, past months included."
                else -> "On the ${ordinal(day.dayOfMonth)} of every month from ${monthName(YearMonth.from(day))} ${day.year}."
              },
          ) { pickingDate = true }

          if (monthly) {
            RetroactiveToggle(
              checked = retroactive,
              onCheckedChange = { retroactive = it },
            )
            if (startMoved && ruleMoneyChanged) {
              Text("Until ${monthName(changesFrom.minusMonths(1))} it stays at ${moneyText(rule!!.cents.absoluteValue)}, on the ${ordinal(rule.dayOfMonth)}.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (ruleRanBefore && ruleMoneyChanged) {
              Halves("From ${shortMonthName(month)} on", "Update past too", second = applyToPast) { applyToPast = it }
            }
          }
        }
        Spacer(Modifier.height(4.dp))
        SectionLabel("Category")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Category.entries.forEach { c -> FilterChip(c == category, { category = c }, { Text(c.label) }, shape = MaterialTheme.shapes.medium) }
        }
      }
    }
  }

  if (confirmDelete) {
    if (rule != null && startsHere)
      ConfirmDelete("Delete it?", "${rule.label.ifEmpty { rule.category.label }} goes from every month.", onYes = {
        Store.update { it.deleteRule(rule.id) }
        onClose()
      }, onNo = { confirmDelete = false })
    else if (rule != null)
      ConfirmDelete("Stop it?", "${rule.label.ifEmpty { rule.category.label }} stays in the months it ran, up to ${monthName(month)}, and won't come back after.", onYes = {
        Store.update { it.stopRule(rule.id, month) }
        onClose()
      }, onNo = { confirmDelete = false })
    else if (entry != null)
      ConfirmDelete("Delete it?", "${entry.label.ifEmpty { entry.category.label }} goes from ${monthName(entry.day.let(YearMonth::from))}.", onYes = {
        Store.update { it.deleteEntry(entry.id) }
        onClose()
      }, onNo = { confirmDelete = false })
  }
  if (confirmDiscard) ConfirmDiscard(onDiscard = { confirmDiscard = false; onClose() }, onKeep = { confirmDiscard = false })
  if (pickingDate) {
    // The date picker speaks UTC midnight.
    val state = rememberDatePickerState(initialSelectedDateMillis = LocalDate.parse(date).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
      onDismissRequest = { pickingDate = false },
      confirmButton = {
        TextButton({
          state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }
          pickingDate = false
        }) { Text("OK") }
      },
      dismissButton = { TextButton({ pickingDate = false }) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) } },
      shape = MaterialTheme.shapes.extraLarge,
    ) { DatePicker(state) }
  }
}

@Composable
private fun RetroactiveToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
  val colors = MaterialTheme.colorScheme
  val shape = MaterialTheme.shapes.medium
  Row(
    Modifier.fillMaxWidth()
      .clip(shape)
      .border(1.dp, if (checked) colors.primary else colors.outline, shape)
      .clickable(role = Role.Switch) { onCheckedChange(!checked) }
      .padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Column(Modifier.weight(1f)) {
      Text("Include past months", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.onSurface)
      Text("Show this recurring entry retroactively in earlier months too.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
    // Material's off thumb is the outline colour, which in the dark is also the track's: it vanished.
    Switch(checked = checked, onCheckedChange = onCheckedChange, colors = SwitchDefaults.colors(uncheckedThumbColor = colors.onSurfaceVariant, uncheckedBorderColor = colors.onSurfaceVariant))
  }
}

/** A choice of two, each half the width. [second] is whether the second one is chosen. */
@Composable
private fun Halves(first: String, secondLabel: String, second: Boolean, onChange: (Boolean) -> Unit) {
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    listOf(first to false, secondLabel to true).forEach { (text, value) ->
      FilterChip(second == value, { onChange(value) }, { Text(text, Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }, Modifier.weight(1f).heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium)
    }
  }
}

/**
 * A date that opens the calendar: drawn like a [Field] (outline, label above the value) with a calendar
 * icon, so it reads as something to tap. A bare accent text didn't.
 */
@Composable
private fun DateField(label: String, value: String, note: String?, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val shape = MaterialTheme.shapes.medium
  Row(
    Modifier.fillMaxWidth().clip(shape).border(1.dp, colors.outline, shape).clickable(onClickLabel = "Pick a date", role = Role.Button, onClick = onClick).padding(start = 16.dp, end = 14.dp, top = 10.dp, bottom = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
      Text(value, style = MaterialTheme.typography.bodyLarge)
      if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
    LineIcon(R.drawable.ic_calendar)
  }
}

private fun ordinal(n: Int) = "$n" + if (n in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
