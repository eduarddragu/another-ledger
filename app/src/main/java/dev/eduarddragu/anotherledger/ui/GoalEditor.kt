package dev.eduarddragu.anotherledger.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.eduarddragu.anotherledger.R
import dev.eduarddragu.anotherledger.data.Store
import dev.eduarddragu.anotherledger.domain.Goal
import dev.eduarddragu.anotherledger.domain.Ledger
import dev.eduarddragu.anotherledger.domain.Money
import dev.eduarddragu.anotherledger.ui.components.Field
import dev.eduarddragu.anotherledger.ui.components.SaveButton
import dev.eduarddragu.anotherledger.ui.components.Screen
import dev.eduarddragu.anotherledger.ui.components.ScreenTitle
import dev.eduarddragu.anotherledger.ui.components.TextAction

/** The one goal: a name and the amount to have put aside, investments, pension and emergency fund together. */
@Composable
fun GoalEditor(ledger: Ledger, onClose: () -> Unit) {
  val goal = ledger.goal
  var label by rememberSaveable { mutableStateOf(goal?.label ?: "") }
  var amount by rememberSaveable {
    mutableStateOf(
      goal?.let { g ->
        if (g.cents % 100 == 0L) (g.cents / 100).toString()
        else Money.format(g.cents).filter { it.isDigit() || it == ',' || it == '.' }
      } ?: ""
    )
  }
  val cents = Money.parse(amount)
  Screen(
    bottomBar = {
      if (goal != null) TextAction("Remove", { Store.update { it.copy(goal = null) }; onClose() }, color = MaterialTheme.colorScheme.onSurfaceVariant, icon = R.drawable.ic_trash)
      SaveButton(enabled = label.isNotBlank() && cents != null && cents > 0, onClick = {
        Store.update { it.copy(goal = Goal(label.trim(), cents!!)) }
        onClose()
      }, modifier = Modifier.weight(1f))
    }
  ) {
    item(key = "title") { ScreenTitle("Goal", "What are you saving for?", Modifier.padding(bottom = 24.dp)) }
    item(key = "fields") {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Field(label, { label = it }, "What", Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        Field(amount, { amount = it }, "How much, all in", Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), suffix = { Text("€") })
        Text("Counted against investments at their latest price, pension and emergency fund together. The pace is what you saved in the last three months.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}
