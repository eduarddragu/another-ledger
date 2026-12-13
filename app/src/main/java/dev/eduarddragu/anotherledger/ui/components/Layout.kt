package dev.eduarddragu.anotherledger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.Alignment
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Horizontal gutter of every screen. */
val Gutter = 20.dp

fun Modifier.gutter(): Modifier = padding(horizontal = Gutter)

/**
 * A screen: a list that fills the window and scrolls behind a status bar backdrop (so the clock
 * stays readable as content moves under it), optional snackbar host, then a bar of actions pinned at
 * the bottom, above the gesture bar and the keyboard.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Screen(
  bottomBar: @Composable RowScope.() -> Unit,
  state: LazyListState = rememberLazyListState(),
  barWithKeyboard: Boolean = true,
  snackbarHostState: SnackbarHostState? = null,
  content: LazyListScope.() -> Unit,
) {
  val focus = LocalFocusManager.current
  val bg = MaterialTheme.colorScheme.background
  // A tap on empty space takes the focus away, which closes an inline field; taps on controls are theirs.
  Column(Modifier.fillMaxSize().background(bg).pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(Modifier.weight(1f).fillMaxWidth()) {
      LazyColumn(
        Modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(start = Gutter, end = Gutter, top = top + 12.dp, bottom = 16.dp),
        content = content,
      )
      // Keep status bar clock and icons legible when cards scroll underneath.
      Box(
        Modifier.fillMaxWidth()
          .height(top + 10.dp)
          .align(Alignment.TopCenter)
          .background(Brush.verticalGradient(0f to bg, 0.72f to bg, 1f to Color.Transparent))
      )
      if (snackbarHostState != null) {
        SnackbarHost(
          hostState = snackbarHostState,
          modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = Gutter, vertical = 8.dp),
        ) { data ->
          Snackbar(snackbarData = data, shape = MaterialTheme.shapes.medium)
        }
      }
    }
    // Without the bar while typing ([barWithKeyboard] false): on Home it would sit on the keyboard and
    // cover the card being written in. Editors keep it, Save is there.
    if (barWithKeyboard || !WindowInsets.isImeVisible) {
      Row(
        // Without the keyboard's padding on Home: for the frame before the bar goes, it would ride up over the card.
        Modifier.fillMaxWidth().navigationBarsPadding().then(if (barWithKeyboard) Modifier.imePadding() else Modifier).gutter().padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = bottomBar,
      )
    } else {
      Spacer(Modifier.imePadding())
    }
  }
}
