package dev.eduarddragu.anotherledger.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.eduarddragu.anotherledger.R
import dev.eduarddragu.anotherledger.data.Store
import dev.eduarddragu.anotherledger.domain.Balance
import dev.eduarddragu.anotherledger.domain.Ledger
import dev.eduarddragu.anotherledger.domain.Money
import dev.eduarddragu.anotherledger.domain.Pot
import dev.eduarddragu.anotherledger.theme.Figure
import dev.eduarddragu.anotherledger.theme.FigureSmall
import dev.eduarddragu.anotherledger.theme.faint
import dev.eduarddragu.anotherledger.ui.components.ConfirmDelete
import dev.eduarddragu.anotherledger.ui.components.Field
import dev.eduarddragu.anotherledger.ui.components.Hairline
import dev.eduarddragu.anotherledger.ui.components.LineIcon
import dev.eduarddragu.anotherledger.ui.components.SaveButton
import dev.eduarddragu.anotherledger.ui.components.Screen
import dev.eduarddragu.anotherledger.ui.components.ScreenTitle
import dev.eduarddragu.anotherledger.ui.components.SectionLabel
import dev.eduarddragu.anotherledger.ui.components.TextAction
import java.time.LocalDate

/** Today's value of one account in [pot] (pension fund, savings account...): a new point, history stays. */
@Composable
fun BalanceEditor(ledger: Ledger, pot: Pot, onClose: () -> Unit) {
  val accounts = remember(ledger, pot) { ledger.latest(pot) }
  val history = remember(ledger, pot) { ledger.balances.filter { it.pot == pot }.sortedWith(compareByDescending<Balance> { it.date }.thenByDescending { it.id }) }
  var addingNew by rememberSaveable { mutableStateOf(accounts.isEmpty()) }
  var account by rememberSaveable { mutableStateOf(accounts.firstOrNull()?.account ?: "") }
  LaunchedEffect(accounts) {
    if (!addingNew && accounts.none { it.account == account }) {
      account = accounts.firstOrNull()?.account ?: ""
      if (accounts.isEmpty()) addingNew = true
    }
  }
  var menuOpen by remember { mutableStateOf(false) }
  var anchorWidthPx by remember { mutableIntStateOf(0) }
  var amount by rememberSaveable { mutableStateOf("") }
  var saved by rememberSaveable { mutableStateOf(false) }
  var deleting by rememberSaveable { mutableStateOf<Int?>(null) }

  val selectedLatest = remember(accounts, account, addingNew) { if (addingNew) null else accounts.firstOrNull { it.account == account } }
  val cents = Money.parse(amount)
  val valid = account.isNotBlank() && cents != null
  val colors = MaterialTheme.colorScheme
  val focus = LocalFocusManager.current
  val density = LocalDensity.current

  Screen(
    bottomBar = {
      SaveButton(enabled = valid, onClick = {
        if (saved || cents == null) return@SaveButton
        saved = true
        Store.update { it.addBalance(Balance(0, pot, account.trim(), LocalDate.now().toString(), cents)) }
        onClose()
      }, modifier = Modifier.weight(1f))
    }
  ) {
    item(key = "title") { ScreenTitle(pot.label, "What's in it today?", Modifier.padding(bottom = 24.dp)) }
    item(key = "fields") {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (accounts.isNotEmpty() && !addingNew) {
          Box(Modifier.fillMaxWidth().onSizeChanged { anchorWidthPx = it.width }) {
            val shape = MaterialTheme.shapes.medium
            Row(
              Modifier.fillMaxWidth()
                .clip(shape)
                .border(1.dp, if (menuOpen) colors.primary else colors.outline, shape)
                .clickable(onClickLabel = "Choose account", role = Role.DropdownList) {
                  focus.clearFocus()
                  menuOpen = true
                }
                .padding(start = 16.dp, end = 14.dp, top = 10.dp, bottom = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(Modifier.weight(1f)) {
                Text("Account", style = MaterialTheme.typography.bodySmall, color = if (menuOpen) colors.primary else colors.onSurfaceVariant)
                Text(account, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (selectedLatest != null) {
                  Text(
                    "Last: ${moneyText(selectedLatest.cents)} on ${shortDate(selectedLatest.date)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = faint,
                  )
                }
              }
              LineIcon(
                R.drawable.ic_chevron_down,
                size = 20.dp,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.rotate(if (menuOpen) 180f else 0f),
              )
            }

            DropdownMenu(
              expanded = menuOpen,
              onDismissRequest = { menuOpen = false },
              shape = MaterialTheme.shapes.medium,
              containerColor = colors.surfaceContainerLow,
              modifier = if (anchorWidthPx > 0) Modifier.width(with(density) { anchorWidthPx.toDp() }) else Modifier,
            ) {
              accounts.forEach { a ->
                val selected = a.account == account
                DropdownMenuItem(
                  text = {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                      Text(
                        a.account,
                        style = MaterialTheme.typography.bodyLarge.let { if (selected) it.copy(fontWeight = FontWeight.Medium) else it },
                        color = if (selected) colors.primary else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                      )
                      Text(moneyText(a.cents), style = FigureSmall, color = colors.onSurfaceVariant)
                    }
                  },
                  onClick = {
                    account = a.account
                    menuOpen = false
                  },
                )
              }
              Hairline(Modifier.padding(vertical = 4.dp))
              DropdownMenuItem(
                text = {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    LineIcon(R.drawable.ic_plus, size = 18.dp, tint = colors.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Add new account", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                  }
                },
                onClick = {
                  addingNew = true
                  account = ""
                  menuOpen = false
                },
              )
            }
          }
        } else {
          Field(
            account,
            { account = it },
            if (accounts.isEmpty()) "Account" else "New account",
            Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
          )
          if (accounts.isNotEmpty()) {
            TextAction(
              "Choose existing account",
              onClick = {
                addingNew = false
                account = accounts.first().account
              },
              vertical = 4.dp,
            )
          }
        }
        Field(
          amount,
          { amount = it },
          "Value today",
          Modifier.fillMaxWidth(),
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          suffix = { Text("€") },
        )
      }
    }
    if (history.isNotEmpty()) {
      item(key = "history") { SectionLabel("Before", Modifier.padding(top = 32.dp, bottom = 8.dp)) }
      items(history.size, key = { history[it].id }) { i ->
        val b = history[i]
        Row(
          Modifier.fillMaxWidth().clickable(onClickLabel = "Delete") { deleting = b.id }.padding(vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Column(Modifier.weight(1f)) {
            Text(b.account, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${shortDate(b.date)} ${b.date.take(4)}", style = MaterialTheme.typography.bodySmall, color = faint)
          }
          Text(moneyText(b.cents), style = Figure)
          LineIcon(R.drawable.ic_trash, size = 16.dp, tint = faint)
        }
        if (i < history.lastIndex) Hairline()
      }
    }
  }
  deleting?.let { id ->
    val b = ledger.balances.firstOrNull { it.id == id } ?: return@let
    ConfirmDelete("Delete it?", "${b.account}, ${moneyText(b.cents)} on ${shortDate(b.date)}, goes from the history.", onYes = {
      Store.update { it.deleteBalance(id) }
      deleting = null
    }, onNo = { deleting = null })
  }
}
