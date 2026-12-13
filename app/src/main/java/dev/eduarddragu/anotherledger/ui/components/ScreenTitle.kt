package dev.eduarddragu.anotherledger.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The one title pattern of every screen: a mono accent label, then the title in the display serif. */
@Composable
fun ScreenTitle(label: String, title: String, modifier: Modifier = Modifier) {
  Column(modifier) {
    SectionLabel(label)
    Spacer(Modifier.height(8.dp))
    Text(title, style = screenTitleStyle())
  }
}

/**
 * This app's screen titles: a step under the theme's displaySmall (shared with the habit tracker), so a
 * title doesn't outweigh the cards under it.
 */
@Composable
fun screenTitleStyle(): TextStyle = MaterialTheme.typography.displaySmall.copy(fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.6).sp)
