package dev.eduarddragu.anotherledger.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.eduarddragu.anotherledger.domain.Ledger
import dev.eduarddragu.anotherledger.domain.Money
import dev.eduarddragu.anotherledger.domain.Pot
import dev.eduarddragu.anotherledger.domain.emergencyMonths
import dev.eduarddragu.anotherledger.theme.NumeralsLarge
import dev.eduarddragu.anotherledger.ui.components.Screen
import dev.eduarddragu.anotherledger.ui.components.ScreenTitle
import dev.eduarddragu.anotherledger.ui.components.SectionLabel
import dev.eduarddragu.anotherledger.ui.components.opticalStart
import dev.eduarddragu.anotherledger.ui.components.rememberArrival
import dev.eduarddragu.anotherledger.ui.components.rise
import java.time.YearMonth

/** The pots checked by hand: pension and emergency fund. A card opens its editor. */
@Composable
fun PotsScreen(ledger: Ledger, onBalance: (Pot) -> Unit) {
  val month = remember { YearMonth.now() }
  val potLists = remember(ledger) { Pot.entries.associateWith { ledger.latest(it) } }
  val total = potLists.values.sumOf { list -> list.sumOf { it.cents } }
  val covers = remember(ledger, month) { ledger.emergencyMonths(month) }
  val arrival = rememberArrival(2)

  Screen(bottomBar = {}) {
    item(key = "title") {
      val top = Modifier.padding(bottom = 24.dp).rise(arrival[0], 16.dp)
      if (total == 0L) ScreenTitle("Pots", "Nothing in yet.", top)
      else
        Column(top) {
          val text = moneyText(total, whole = true)
          SectionLabel("Pots", Modifier.padding(bottom = 8.dp))
          Text(text, style = NumeralsLarge, modifier = Modifier.opticalStart(text, NumeralsLarge))
        }
    }
    item(key = "cards") {
      Column(Modifier.rise(arrival[1], 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (pot in Pot.entries) {
          val latest = potLists.getValue(pot)
          PotCard(
            title = pot.label,
            rows = latest.map { "${it.account} · ${shortDate(it.date)}" to it.cents },
            caption = if (pot == Pot.EMERGENCY) covers?.let { figureLine("Covers ", Money.months(it), " of spending.") } else null,
            onClick = { onBalance(pot) },
            lead = latest.takeIf { it.isNotEmpty() }?.let { moneyText(it.sumOf { b -> b.cents }, whole = true) },
          )
        }
      }
    }
  }
}
