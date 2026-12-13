package dev.eduarddragu.anotherledger.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

// Copied from the reminder app (ui/Home.kt): keep the two in step.

/**
 * Text revealed by a soft edge sweeping left to right, while it rises and goes from a blur to sharp, as
 * the habit tracker's greeting (home/HomeScreen.kt). The padding leaves room for italic overhangs and
 * the blur, which the layer would otherwise clip.
 */
@Composable
fun RevealText(text: String, style: TextStyle, color: Color, progress: () -> Float) {
  Text(
    text,
    style = style,
    color = color,
    textAlign = TextAlign.Center,
    modifier =
      Modifier.layout { measurable, constraints ->
          val placeable = measurable.measure(constraints)
          val room = BLUR_ROOM.roundToPx()
          layout(placeable.width, placeable.height - 2 * room) { placeable.place(0, -room) }
        }
        .graphicsLayer {
          val p = progress()
          compositingStrategy = if (p < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
          translationY = (1f - p) * 8.dp.toPx()
          val blur = ((1f - p) * 8.dp.toPx()).roundToInt().toFloat()
          renderEffect = if (blur >= 1f) BlurEffect(blur, blur, TileMode.Decal) else null
        }
        .drawWithContent {
          val p = progress()
          drawContent()
          if (p < 1f) {
            val feather = size.width * 0.35f
            val start = p * (size.width + feather) - feather
            drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = start, endX = start + feather), blendMode = BlendMode.DstIn)
          }
        }
        .padding(horizontal = 12.dp, vertical = BLUR_ROOM),
  )
}

private val BLUR_ROOM = 10.dp
