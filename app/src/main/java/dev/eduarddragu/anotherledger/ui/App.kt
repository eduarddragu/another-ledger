package dev.eduarddragu.anotherledger.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.eduarddragu.anotherledger.data.Importer
import dev.eduarddragu.anotherledger.data.Store
import dev.eduarddragu.anotherledger.domain.Pot
import dev.eduarddragu.anotherledger.theme.Motion
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Screens as strings on a plain back stack, so it survives the process dying (the file picker for an
 * import can take a while): each with "#<push time>": "home", "spending", "investments",
 * "entries:<filter>", "pots", "goal", "backup", "entry:<id or empty>", "rule:<id>", "balance:<POT>".
 */
@Composable
fun App(openAddRequests: StateFlow<Long> = remember { MutableStateFlow(0L) }) {
  val ledger by Store.ledger.collectAsStateWithLifecycle()
  val addRequest by openAddRequests.collectAsStateWithLifecycle()
  val importNotice by Importer.notice.collectAsStateWithLifecycle()
  var stack by rememberSaveable { mutableStateOf(listOf("home")) }
  var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
  // Saved with the month: restored in January, a process that died in December must still see the change.
  var today by rememberSaveable { mutableStateOf(LocalDate.now()) }
  // On any screen, so nothing stays on yesterday or on last month (Add would date entries there).
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    val now = LocalDate.now()
    if (now != today) {
      if (month == YearMonth.from(today).toString()) month = YearMonth.from(now).toString()
      today = now
    }
  }
  val context = LocalContext.current
  val prefs = remember { context.getSharedPreferences("ui", Context.MODE_PRIVATE) }
  var discreet by remember { mutableStateOf(prefs.getBoolean("discreet", false)) }
  var forward by remember { mutableStateOf(true) }
  val saved = rememberSaveableStateHolder()

  fun push(route: String) {
    forward = true
    // Every push gets its own key: a second "Add" under the same route would get the first one's saved fields back.
    stack = stack + "$route#${System.nanoTime()}"
  }
  fun pop() {
    if (stack.size < 2) return
    forward = false
    saved.removeState(stack.last())
    stack = stack.dropLast(1)
  }
  fun openEntry(id: String) = push(if (id.startsWith("rule-")) "rule:${id.removePrefix("rule-").substringBefore('-')}" else "entry:$id")
  BackHandler(stack.size > 1, ::pop)

  // Widget "+" shortcut: jump straight to the new-entry editor.
  LaunchedEffect(addRequest) {
    if (addRequest != 0L) {
      month = YearMonth.now().toString()
      push("entry:")
    }
  }

  // If a CSV arrives via Android Share while on a subscreen, pop back to Home so the snackbar and fresh data are immediately visible.
  // An editor may hold something unsaved: it stays, a toast says the import went in, and Home comes once it's closed.
  val editing = stack.last().substringBefore('#').substringBefore(':') in setOf("entry", "rule", "balance", "goal")
  LaunchedEffect(importNotice?.id, editing) {
    val notice = importNotice ?: return@LaunchedEffect
    if (editing) Toast.makeText(context, notice.message, Toast.LENGTH_LONG).show()
    else if (stack.size > 1) {
      forward = false
      stack.drop(1).forEach { saved.removeState(it) }
      stack = listOf("home")
    }
  }

  CompositionLocalProvider(LocalDiscreet provides discreet) {
    AnimatedContent(
      stack.last(),
      transitionSpec = {
        // As the sibling apps: the push takes 520 ms, the way back is quicker.
        val spec = tween<IntOffset>(if (forward) Motion.ENTRANCE else 340, easing = Motion.EaseScreen)
        (if (forward) slideInHorizontally(spec) { it } togetherWith slideOutHorizontally(spec) { -it / 5 }
        else slideInHorizontally(spec) { -it / 5 } togetherWith slideOutHorizontally(spec) { it })
          .apply { targetContentZIndex = if (forward) 1f else -1f }
      },
      label = "screens",
    ) { route ->
      // A screen sliding away keeps what it last showed: a deleted entry would otherwise flip it to "new" on the way out.
      val shown = remember(route) { mutableStateOf(ledger) }.also { if (route == stack.last()) it.value = ledger }.value
      val arg = route.substringBefore('#').substringAfter(':', "")
      val selectedMonth = YearMonth.parse(month)
      saved.SaveableStateProvider(route) {
        when (route.substringBefore('#').substringBefore(':')) {
          "spending" ->
            SpendingScreen(
              shown,
              selectedMonth,
              onMonth = { month = it.toString() },
              onEntries = { push("entries:${it.encode()}") },
              onAdd = { push("entry:") },
            )
          "entries" ->
            EntriesScreen(
              shown,
              selectedMonth,
              EntriesFilter.decode(arg),
              onEntry = ::openEntry,
              onAddMonthly = { push("entry:monthly") },
            )
          "investments" -> InvestmentsScreen(shown)
          "pots" -> PotsScreen(shown, onBalance = { push("balance:${it.name}") })
          "goal" -> GoalEditor(shown, onClose = ::pop)
          "backup" -> BackupScreen(shown)
          "entry" ->
            EntryEditor(
              shown,
              entryId = arg.takeIf { it.isNotEmpty() && it != "monthly" },
              ruleId = null,
              month = selectedMonth,
              defaultMonthly = arg == "monthly",
              onClose = ::pop,
            )
          "rule" -> EntryEditor(shown, entryId = null, ruleId = arg.toInt(), month = selectedMonth, onClose = ::pop)
          "balance" -> BalanceEditor(shown, Pot.valueOf(arg), onClose = ::pop)
          else ->
            HomeScreen(
              ledger = shown,
              month = selectedMonth,
              today = today,
              discreet = discreet,
              onToggleDiscreet = {
                discreet = !discreet
                prefs.edit { putBoolean("discreet", discreet) }
              },
              onMonth = { month = it.toString() },
              onSpending = { push("spending") },
              onEntries = { push("entries:${it.encode()}") },
              onEntry = ::openEntry,
              onInvestments = { push("investments") },
              onPots = { push("pots") },
              onBalance = { push("balance:${it.name}") },
              onGoal = { push("goal") },
              onBackup = { push("backup") },
              onAdd = { push("entry:") },
            )
        }
      }
    }
  }
}
