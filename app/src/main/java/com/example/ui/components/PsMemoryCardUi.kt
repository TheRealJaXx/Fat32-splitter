package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.PsTheme
import kotlin.math.cos
import kotlin.math.sin

/**
 * PlayStation BIOS / Memory Card Manager ambient background with cobalt gradient,
 * drifting memory-crystal glow orbs, and classic console grid horizon lines.
 */
@Composable
fun PsMemoryCardBackdrop(
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  val console = PsTheme.console
  val transition = rememberInfiniteTransition(label = "ps_bios_backdrop")
  val phase by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = (Math.PI * 2.0).toFloat(),
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 16000, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "ps_orb_phase",
    )

  Box(
    modifier =
      modifier.fillMaxSize().drawBehind {
        // Vertical BIOS royal gradient
        drawRect(
          brush =
            Brush.verticalGradient(
              colors = listOf(console.biosBgTop, console.biosGlowPrimary.copy(alpha = 0.28f), console.biosBgBottom),
            )
        )

        // Subtle drifting PS BIOS orbs
        val orb1Center =
          Offset(
            x = size.width * (0.24f + 0.08f * cos(phase)),
            y = size.height * (0.18f + 0.05f * sin(phase)),
          )
        drawCircle(
          brush =
            Brush.radialGradient(
              colors =
                listOf(
                  console.biosGlowSecondary.copy(alpha = if (console.isDark) 0.34f else 0.45f),
                  Color.Transparent,
                ),
              center = orb1Center,
              radius = size.maxDimension * 0.42f,
            ),
          radius = size.maxDimension * 0.42f,
          center = orb1Center,
        )

        val orb2Center =
          Offset(
            x = size.width * (0.78f - 0.07f * sin(phase)),
            y = size.height * (0.76f + 0.05f * cos(phase)),
          )
        drawCircle(
          brush =
            Brush.radialGradient(
              colors =
                listOf(
                  console.biosGlowPrimary.copy(alpha = if (console.isDark) 0.30f else 0.35f),
                  Color.Transparent,
                ),
              center = orb2Center,
              radius = size.maxDimension * 0.46f,
            ),
          radius = size.maxDimension * 0.46f,
          center = orb2Center,
        )

        // Subtle PlayStation Memory Card architectural grid lines
        val gridSpacing = 44.dp.toPx()
        val lineAlpha = if (console.isDark) 0.14f else 0.16f
        val lineColor = console.biosGridLine.copy(alpha = lineAlpha)
        var x = 0f
        while (x <= size.width) {
          drawLine(
            color = lineColor,
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = 1.dp.toPx(),
          )
          x += gridSpacing
        }
        var y = 0f
        while (y <= size.height) {
          drawLine(
            color = lineColor,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 1.dp.toPx(),
          )
          y += gridSpacing
        }
      },
    content = content,
  )
}

/**
 * Adds an iconic 3D PlayStation BIOS / Memory Card bevel border (light top-left rim + dark bottom-right shadow)
 * inside the composable bounds.
 */
@Composable
fun Modifier.psBevelFrame(
  cornerRadius: Dp = 6.dp,
  bevelWidth: Dp = 1.5.dp,
  highlighted: Boolean = false,
): Modifier {
  val console = PsTheme.console
  val primaryAccent = MaterialTheme.colorScheme.primary
  val topLeftColor =
    if (highlighted) primaryAccent.copy(alpha = 0.85f)
    else console.bevelHighlight.copy(alpha = if (console.isDark) 0.34f else 0.9f)
  val bottomRightColor =
    if (highlighted) primaryAccent.copy(alpha = 0.35f)
    else console.bevelShadow.copy(alpha = if (console.isDark) 0.78f else 0.52f)

  return this.drawWithContent {
    drawContent()
    val strokePx = bevelWidth.toPx()
    val half = strokePx / 2f
    val radiusPx = cornerRadius.toPx()

    // Outer subtle base frame
    drawRoundRect(
      color = bottomRightColor,
      topLeft = Offset(half, half),
      size = Size(size.width - strokePx, size.height - strokePx),
      cornerRadius = CornerRadius(radiusPx, radiusPx),
      style = Stroke(width = strokePx),
    )

    // Crisp top-left PlayStation window bevel shine
    drawLine(
      color = topLeftColor,
      start = Offset(radiusPx * 0.5f, half),
      end = Offset(size.width - radiusPx * 0.5f, half),
      strokeWidth = strokePx,
    )
    drawLine(
      color = topLeftColor,
      start = Offset(half, radiusPx * 0.5f),
      end = Offset(half, size.height - radiusPx * 0.5f),
      strokeWidth = strokePx,
    )
  }
}

/**
 * Draws a stylized PlayStation Memory Card silhouette glyph (angled corner + pin contacts + LED bar).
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
    val stroke = 1.5.dp.toPx()

    val bodyPath =
      Path().apply {
        moveTo(w * 0.14f, h * 0.08f)
        lineTo(w * 0.86f - notch, h * 0.08f)
        lineTo(w * 0.86f, h * 0.08f + notch)
        lineTo(w * 0.86f, h * 0.92f)
        lineTo(w * 0.14f, h * 0.92f)
        close()
      }

    drawPath(path = bodyPath, color = tint.copy(alpha = 0.22f))
    drawPath(
      path = bodyPath,
      color = tint,
      style = Stroke(width = stroke, join = StrokeJoin.Miter),
    )

    // Label sticker recess
    drawRect(
      color = tint.copy(alpha = 0.35f),
      topLeft = Offset(w * 0.24f, h * 0.34f),
      size = Size(w * 0.52f, h * 0.42f),
    )

    // Tiny glowing memory card status LED
    drawCircle(
      color = ledColor,
      radius = w * 0.085f,
      center = Offset(w * 0.30f, h * 0.21f),
    )
  }
}

/**
 * Draws authentic Triangle, Circle, Cross, and Square console symbols.
 */
@Composable
fun PsControllerSymbolsRow(
  modifier: Modifier = Modifier,
  symbolSize: Dp = 12.dp,
  spacing: Dp = 6.dp,
) {
  val console = PsTheme.console
  Row(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(spacing),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // Triangle (Emerald)
    Canvas(modifier = Modifier.size(symbolSize)) {
      val s = size.minDimension
      val stroke = 1.6.dp.toPx()
      val path =
        Path().apply {
          moveTo(s * 0.5f, s * 0.12f)
          lineTo(s * 0.88f, s * 0.86f)
          lineTo(s * 0.12f, s * 0.86f)
          close()
        }
      drawPath(path = path, color = console.psTriangle, style = Stroke(width = stroke, join = StrokeJoin.Round))
    }
    // Circle (Red)
    Canvas(modifier = Modifier.size(symbolSize)) {
      val stroke = 1.6.dp.toPx()
      drawCircle(
        color = console.psCircle,
        radius = size.minDimension * 0.38f,
        style = Stroke(width = stroke),
      )
    }
    // Cross (Blue)
    Canvas(modifier = Modifier.size(symbolSize)) {
      val s = size.minDimension
      val stroke = 1.6.dp.toPx()
      drawLine(
        color = console.psCross,
        start = Offset(s * 0.18f, s * 0.18f),
        end = Offset(s * 0.82f, s * 0.82f),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
      )
      drawLine(
        color = console.psCross,
        start = Offset(s * 0.82f, s * 0.18f),
        end = Offset(s * 0.18f, s * 0.82f),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
      )
    }
    // Square (Lavender)
    Canvas(modifier = Modifier.size(symbolSize)) {
      val s = size.minDimension
      val stroke = 1.6.dp.toPx()
      drawRect(
        color = console.psSquare,
        topLeft = Offset(s * 0.16f, s * 0.16f),
        size = Size(s * 0.68f, s * 0.68f),
        style = Stroke(width = stroke),
      )
    }
  }
}

/**
 * PlayStation BIOS-style window header strip with Memory Card glyph, title label, and accent LED.
 */
@Composable
fun PsBiosSectionHeader(
  title: String,
  modifier: Modifier = Modifier,
  trailingBadge: String? = null,
  ledActive: Boolean = true,
) {
  val console = PsTheme.console
  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.weight(1f),
      ) {
        PsMemoryCardGlyph(
          tint = MaterialTheme.colorScheme.primary,
          ledColor = if (ledActive) console.memoryLed else MaterialTheme.colorScheme.outline,
        )
        Text(
          text = title,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )
      }
      if (trailingBadge != null) {
        Surface(
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
          shape = RoundedCornerShape(3.dp),
        ) {
          Text(
            text = trailingBadge,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
          )
        }
      }
    }
    Spacer(modifier = Modifier.height(6.dp))
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(1.dp)
          .background(
            Brush.horizontalGradient(
              colors =
                listOf(
                  MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                  console.bevelHighlight.copy(alpha = 0.25f),
                  Color.Transparent,
                )
            )
          )
    )
  }
}

/**
 * Memory Card block number badge (e.g., SLOT 01) for individual PS2 game rows.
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
    modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(3.dp)),
    shape = RoundedCornerShape(3.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.9f),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Canvas(modifier = Modifier.size(6.dp)) {
        drawCircle(color = led)
      }
      Text(
        text = "BLOCK %02d".format(slotIndex + 1),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
