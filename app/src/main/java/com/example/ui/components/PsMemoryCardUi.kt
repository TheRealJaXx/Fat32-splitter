package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.PsTheme

/**
 * Calm matte hardware backdrop with a subtle top studio ambient wash (no busy grid lines or orbs).
 */
@Composable
fun PsMemoryCardBackdrop(
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  val console = PsTheme.console

  Box(
    modifier =
      modifier.fillMaxSize().drawBehind {
        drawRect(
          brush =
            Brush.verticalGradient(
              colors = listOf(console.biosBgTop, console.biosBgBottom),
            )
        )
        drawCircle(
          brush =
            Brush.radialGradient(
              colors =
                listOf(
                  console.biosGlowPrimary.copy(alpha = if (console.isDark) 0.24f else 0.55f),
                  Color.Transparent,
                ),
              center = Offset(size.width * 0.5f, 0f),
              radius = size.maxDimension * 0.58f,
            ),
          radius = size.maxDimension * 0.58f,
          center = Offset(size.width * 0.5f, 0f),
        )
      },
    content = content,
  )
}

/**
 * Draws a crisp 1dp architectural hairline outline around cards and interactive surfaces.
 */
@Composable
fun Modifier.psBevelFrame(
  cornerRadius: Dp = 14.dp,
  bevelWidth: Dp = 1.dp,
  highlighted: Boolean = false,
): Modifier {
  val strokeColor =
    if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.78f)

  return this.drawWithContent {
    drawContent()
    val strokePx = bevelWidth.toPx()
    val half = strokePx / 2f
    val radiusPx = cornerRadius.toPx()
    drawRoundRect(
      color = strokeColor,
      topLeft = Offset(half, half),
      size = Size(size.width - strokePx, size.height - strokePx),
      cornerRadius = CornerRadius(radiusPx, radiusPx),
      style = Stroke(width = strokePx),
    )
  }
}

/**
 * Minimal PlayStation Memory Card silhouette mark.
 */
@Composable
fun PsMemoryCardGlyph(
  modifier: Modifier = Modifier,
  tint: Color = MaterialTheme.colorScheme.primary,
  ledColor: Color = PsTheme.console.memoryLed,
) {
  Canvas(modifier = modifier.size(20.dp)) {
    val w = size.width
    val h = size.height
    val notch = w * 0.24f
    val stroke = 1.4.dp.toPx()

    val bodyPath =
      Path().apply {
        moveTo(w * 0.16f, h * 0.10f)
        lineTo(w * 0.84f - notch, h * 0.10f)
        lineTo(w * 0.84f, h * 0.10f + notch)
        lineTo(w * 0.84f, h * 0.90f)
        lineTo(w * 0.16f, h * 0.90f)
        close()
      }

    drawPath(path = bodyPath, color = tint.copy(alpha = 0.14f))
    drawPath(
      path = bodyPath,
      color = tint,
      style = Stroke(width = stroke, join = StrokeJoin.Round),
    )

    drawRoundRect(
      color = tint.copy(alpha = 0.26f),
      topLeft = Offset(w * 0.26f, h * 0.36f),
      size = Size(w * 0.48f, h * 0.38f),
      cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
    )

    drawCircle(
      color = ledColor,
      radius = w * 0.08f,
      center = Offset(w * 0.31f, h * 0.23f),
    )
  }
}

/**
 * Clean minimal section header with subtle LED status dot and compact pill label.
 */
@Composable
fun PsBiosSectionHeader(
  title: String,
  modifier: Modifier = Modifier,
  trailingBadge: String? = null,
  ledActive: Boolean = true,
) {
  val console = PsTheme.console
  val dotColor = if (ledActive) console.psTriangle else MaterialTheme.colorScheme.outlineVariant
  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.weight(1f),
    ) {
      Canvas(modifier = Modifier.size(7.dp)) {
        drawCircle(color = dotColor)
      }
      Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    if (trailingBadge != null) {
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
        shape = RoundedCornerShape(6.dp),
      ) {
        Text(
          text = trailingBadge,
          style = MaterialTheme.typography.labelSmall,
          color = if (ledActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
      }
    }
  }
}

/**
 * Compact numeric slot badge for game library rows.
 */
@Composable
fun PsMemorySlotBadge(
  slotIndex: Int,
  hasArtwork: Boolean,
  modifier: Modifier = Modifier,
) {
  val console = PsTheme.console
  val led = if (hasArtwork) console.psTriangle else console.memoryLed
  Surface(
    modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f), RoundedCornerShape(6.dp)),
    shape = RoundedCornerShape(6.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLowest,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Canvas(modifier = Modifier.size(5.dp)) {
        drawCircle(color = led)
      }
      Text(
        text = "%02d".format(slotIndex + 1),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
