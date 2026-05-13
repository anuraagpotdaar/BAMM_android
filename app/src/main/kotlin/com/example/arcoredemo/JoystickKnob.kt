package com.example.arcoredemo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.hypot

/** Reports drag delta in pixels and recenters on release. */
@Composable
fun JoystickKnob(
    modifier: Modifier = Modifier,
    diameter: Dp = 96.dp,
    onDrag: (dx: Float, dy: Float) -> Unit,
) {
    val density = LocalDensity.current
    val sizePx = with(density) { diameter.toPx() }
    val radius = sizePx / 2f
    val knobR = sizePx * 0.22f

    var knobOffset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = modifier
            .size(diameter)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { knobOffset = Offset.Zero },
                    onDragEnd = { knobOffset = Offset.Zero },
                    onDragCancel = { knobOffset = Offset.Zero },
                    onDrag = { change, drag ->
                        change.consume()
                        onDrag(drag.x, drag.y)
                        val next = knobOffset + drag
                        val len = hypot(next.x, next.y)
                        val maxLen = radius - knobR
                        knobOffset = if (len <= maxLen) next
                        else Offset(next.x / len * maxLen, next.y / len * maxLen)
                    },
                )
            },
    ) {
        Canvas(modifier = Modifier.size(diameter)) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.55f),
                        Color.Black.copy(alpha = 0.30f),
                    ),
                    center = Offset(radius, radius),
                    radius = radius,
                ),
                center = Offset(radius, radius),
                radius = radius,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFFFFF),
                        Color(0xFF9B59B6),
                    ),
                    center = Offset(radius + knobOffset.x - knobR * 0.4f, radius + knobOffset.y - knobR * 0.4f),
                    radius = knobR * 1.4f,
                ),
                center = Offset(radius + knobOffset.x, radius + knobOffset.y),
                radius = knobR,
            )
        }
    }
}
