package com.lifecamera.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import app.rive.runtime.kotlin.core.Fit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 8-blade mechanical iris diaphragm shutter.
 * Uses `res/raw/iris_shutter.riv` via [RiveMechanicalView] when bundled, and gracefully
 * falls back to procedural Canvas/AGSL 8-blade rendering otherwise.
 * closure = 0f -> fully open; closure = 1f -> completely closed.
 */
@Composable
fun IrisShutterOverlay(
    closure: Float,
    modifier: Modifier = Modifier,
) {
    if (closure <= 0.005f) return

    val context = LocalContext.current
    val riveResId = remember(context) { resolveRawRiveResId(context, "iris_shutter") }

    RiveMechanicalView(
        rawResId = riveResId,
        stateMachineName = "ShutterStateMachine",
        inputs = RiveMechanicalState(
            numbers = mapOf("closure" to closure.coerceIn(0f, 1f) * 100f),
        ),
        fit = Fit.COVER,
        modifier = modifier,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
        clipRect {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val maxR = hypot(cx, cy) * 1.08f
            val openR = maxR * (1f - closure.coerceIn(0f, 1f))
            val bladeCount = 8

            for (i in 0 until bladeCount) {
                val baseAngle = (i * 2.0 * PI / bladeCount) + closure * 0.42
                val nextAngle = baseAngle + (2.0 * PI / bladeCount) * 1.45

                val innerA = Offset(
                    x = cx + (cos(baseAngle) * openR).toFloat(),
                    y = cy + (sin(baseAngle) * openR).toFloat(),
                )
                val outerA = Offset(
                    x = cx + (cos(baseAngle - 0.35) * maxR * 1.4f).toFloat(),
                    y = cy + (sin(baseAngle - 0.35) * maxR * 1.4f).toFloat(),
                )
                val outerB = Offset(
                    x = cx + (cos(nextAngle) * maxR * 1.4f).toFloat(),
                    y = cy + (sin(nextAngle) * maxR * 1.4f).toFloat(),
                )
                val innerB = Offset(
                    x = cx + (cos(baseAngle + 2.0 * PI / bladeCount) * openR).toFloat(),
                    y = cy + (sin(baseAngle + 2.0 * PI / bladeCount) * openR).toFloat(),
                )

                val path = Path().apply {
                    moveTo(innerA.x, innerA.y)
                    lineTo(outerA.x, outerA.y)
                    lineTo(outerB.x, outerB.y)
                    lineTo(innerB.x, innerB.y)
                    close()
                }

                val shade = if (i % 2 == 0) Color(0xFFE6E1D8) else Color(0xFFF3EFE8)
                drawPath(path = path, color = shade)
                drawPath(
                    path = path,
                    color = Color(0xFF94A3B8).copy(alpha = 0.55f),
                    style = Stroke(width = 1.4f),
                )
            }
        }
        }
    }
}
