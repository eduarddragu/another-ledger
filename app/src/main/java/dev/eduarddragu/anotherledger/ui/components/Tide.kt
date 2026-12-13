package dev.eduarddragu.anotherledger.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.eduarddragu.anotherledger.theme.Motion
import kotlin.math.PI
import kotlin.math.sin

/**
 * Home's mark, this app's counterpart of the tracker's planet and the reminder app's compass: a coin in
 * outline that fills from the bottom towards the goal, its surface swaying slowly like water, the rim
 * filling in the accent up both sides at the same level. Full and warm once the goal is reached. Everything animated
 * is read at draw time; with animations off it stands still. [content] sits in the middle.
 */
@Composable
fun Tide(fraction: Float, reached: Boolean, description: String, appear: () -> Float, modifier: Modifier = Modifier, size: Dp = 148.dp, content: @Composable () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val reduced = rememberReducedMotion()
  val target = if (reached) 1f else fraction.coerceIn(0f, 1f)
  val level = remember { Animatable(if (reduced) target else 0f) }
  LaunchedEffect(target) { if (reduced) level.snapTo(target) else level.animateTo(target, tween(1_200, delayMillis = 200, easing = Motion.EaseEntrance)) }
  val phase =
    if (reduced) null
    else rememberInfiniteTransition(label = "tide").animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(6_000, easing = LinearEasing), RepeatMode.Restart), label = "wave")

  Box(
    modifier
      .size(size)
      .graphicsLayer {
        val p = appear()
        alpha = p
        scaleX = 0.92f + 0.08f * p
        scaleY = 0.92f + 0.08f * p
      }
      .clearAndSetSemantics { contentDescription = description }
      .drawBehind {
        val rim = 1.5.dp.toPx()
        val arc = 3.dp.toPx()
        val radius = this.size.minDimension / 2 - arc
        val centre = Offset(this.size.width / 2, this.size.height / 2)
        val coin = Path().apply { addOval(androidx.compose.ui.geometry.Rect(centre, radius - rim)) }
        val l = level.value
        // One colour all the way up: reached, the water is the warm container it ends as, so nothing swaps at the top.
        val water = if (reached) colors.primaryContainer else colors.primary.copy(alpha = 0.16f)
        clipPath(coin) {
          if (l >= 0.999f) drawCircle(water, radius, centre)
          else if (l > 0f) {
            val top = centre.y + radius - 2 * radius * l
            val amplitude = 3.dp.toPx()
            val shift = phase?.value ?: 0f
            val surface = Path().apply {
              moveTo(0f, this@drawBehind.size.height)
              var x = 0f
              while (x <= this@drawBehind.size.width) {
                lineTo(x, top + amplitude * sin(x / this@drawBehind.size.width * 2 * PI.toFloat() * 1.5f + shift))
                x += 4f
              }
              lineTo(this@drawBehind.size.width, this@drawBehind.size.height)
              close()
            }
            drawPath(surface, water)
          }
        }
        drawCircle(colors.onSurface.copy(alpha = 0.35f), radius - rim / 2, centre, style = Stroke(rim))
        // The rim fills from the bottom up both sides, level with the water: one movement, not two.
        if (l > 0f) drawArc(colors.primary, 90f - 180f * l, 360f * l, useCenter = false, topLeft = Offset(centre.x - radius, centre.y - radius), size = Size(2 * radius, 2 * radius), style = Stroke(arc, cap = StrokeCap.Round))
      },
    contentAlignment = Alignment.Center,
  ) { content() }
}
