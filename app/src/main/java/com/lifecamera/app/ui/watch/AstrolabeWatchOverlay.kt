package com.lifecamera.app.ui.watch

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.AppSettings
import com.lifecamera.app.shaders.MetalFinish
import com.lifecamera.app.shaders.brushedMetalBackground
import com.lifecamera.app.ui.theme.LifeColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Astrolabe Pocket Watch Settings Overlay.
 * Opens via crown depression + antique brass cover rotating open around left hinge (rotationY 0° -> -135°).
 * Reverses smoothly on close (「收起」).
 */
@Composable
fun AstrolabeWatchOverlay(
    openProgress: Float,
    settings: AppSettings,
    tactile: TactileEngine,
    tiltX: Float,
    tiltY: Float,
    onUpdateSettings: (AppSettings) -> Unit,
    onClearRecords: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    val clamped = openProgress.coerceIn(0f, 1f)
    val coverRotationY = ((clamped - 0.14f) / 0.68f).coerceIn(0f, 1f) * -135f
    var confirmClear by remember { mutableStateOf(false) }

    BackHandler(enabled = clamped > 0.05f) {
        confirmClear = false
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
        onClose()
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures {
                    confirmClear = false
                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                    onClose()
                }
            }
            .graphicsLayer {
                cameraDistance = 16f * density
                val scale = 0.28f + 0.72f * clamped
                scaleX = scale
                scaleY = scale
                translationY = (1f - clamped) * size.height * 0.42f
                translationX = (1f - clamped) * size.width * 0.28f
            }
            .background(Color(0xEE100B08))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        // Watch housing + astrolabe dial & minimal settings
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(24.dp, RoundedCornerShape(24.dp))
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF141117))
                .border(
                    width = 2.5.dp,
                    brush = Brush.linearGradient(listOf(LifeColors.BrassBright, LifeColors.BrassDark, LifeColors.BrassMid)),
                    shape = RoundedCornerShape(24.dp),
                )
                .pointerInput(Unit) {
                    // 严格消费表壳内部空白点击，防止误关或穿透至底层工作台
                    detectTapGestures { }
                },
        ) {
            // Subtle engraved astrolabe rings behind settings
            Canvas(modifier = Modifier.matchParentSize()) {
                val center = Offset(size.width * 0.5f, size.height * 0.36f)
                val r1 = size.minDimension * 0.34f
                val r2 = size.minDimension * 0.46f
                drawCircle(
                    color = LifeColors.BrassDark.copy(alpha = 0.32f),
                    radius = r1,
                    center = center,
                    style = Stroke(width = 1.dp.toPx()),
                )
                drawCircle(
                    color = LifeColors.BrassDark.copy(alpha = 0.22f),
                    radius = r2,
                    center = center,
                    style = Stroke(width = 1.dp.toPx()),
                )
                for (i in 0 until 24) {
                    val angle = i * (2.0 * PI / 24.0)
                    val inner = if (i % 3 == 0) r2 - 12.dp.toPx() else r2 - 6.dp.toPx()
                    drawLine(
                        color = LifeColors.BrassMid.copy(alpha = if (i % 3 == 0) 0.45f else 0.22f),
                        start = Offset(center.x + (cos(angle) * inner).toFloat(), center.y + (sin(angle) * inner).toFloat()),
                        end = Offset(center.x + (cos(angle) * r2).toFloat(), center.y + (sin(angle) * r2).toFloat()),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "星盘怀表",
                        color = LifeColors.WarmIvory,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Medium,
                        fontSize = 18.sp,
                        letterSpacing = 1.6.sp,
                    )

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF241B14))
                            .border(1.dp, LifeColors.BrassDark, RoundedCornerShape(8.dp))
                            .pointerInput(Unit) {
                                detectTapGestures {
                                    confirmClear = false
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                    onClose()
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "收起",
                            color = LifeColors.BrassBright,
                            fontSize = 13.sp,
                            letterSpacing = 1.sp,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                WatchSettingRow(
                    label = "机械音效",
                    enabled = settings.soundEnabled,
                    onToggle = {
                        val next = settings.copy(soundEnabled = !settings.soundEnabled)
                        onUpdateSettings(next)
                        tactile.haptic(HapticCue.TICK)
                    },
                )

                WatchSettingRow(
                    label = "触觉反馈",
                    enabled = settings.hapticsEnabled,
                    onToggle = {
                        val next = settings.copy(hapticsEnabled = !settings.hapticsEnabled)
                        onUpdateSettings(next)
                        tactile.play(MechanicalSound.DIAL_TICK, volume = 0.6f)
                    },
                )

                WatchSettingRow(
                    label = "陀螺仪光影",
                    enabled = settings.gyroEnabled,
                    onToggle = {
                        val next = settings.copy(gyroEnabled = !settings.gyroEnabled)
                        onUpdateSettings(next)
                        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.6f)
                    },
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Clear local records with safe two-step tap
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (confirmClear) Color(0xFF471815) else Color(0xFF1D1820))
                        .border(
                            width = 1.dp,
                            color = if (confirmClear) Color(0xFFA63B32) else Color(0xFF3A313E),
                            shape = RoundedCornerShape(10.dp),
                        )
                        .pointerInput(confirmClear) {
                            detectTapGestures {
                                if (!confirmClear) {
                                    tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK)
                                    confirmClear = true
                                } else {
                                    tactile.feedback(MechanicalSound.BRASS_STAMP_THUD, HapticCue.HEAVY_THUD)
                                    confirmClear = false
                                    onClearRecords()
                                }
                            }
                        }
                        .padding(vertical = 13.dp),
                ) {
                    Text(
                        text = if (confirmClear) "再次轻触确认清空" else "清空相册记录",
                        color = if (confirmClear) Color(0xFFFFC5BE) else LifeColors.WarmIvoryMuted,
                        fontSize = 13.sp,
                        letterSpacing = 1.sp,
                    )
                }
            }

            // Hinged 3D antique brass cover rotating around left axis (rotationY 0° -> -135°)
            if (coverRotationY > -92f) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            cameraDistance = 16f * density
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            rotationY = coverRotationY
                        }
                        .clip(RoundedCornerShape(24.dp))
                        .brushedMetalBackground(
                            finish = MetalFinish.ANTIQUE_BRASS,
                            lightOffset = coverRotationY * 0.01f,
                            tiltX = tiltX,
                            tiltY = tiltY,
                        )
                        .border(2.dp, Color(0xFFF0D49B), RoundedCornerShape(24.dp)),
                ) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, Color(0xFF4D3411), CircleShape),
                    )
                }
            }
        }
    }
}

@Composable
private fun WatchSettingRow(
    label: String,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1C1720).copy(alpha = 0.85f))
            .border(1.dp, Color(0xFF342A24), RoundedCornerShape(10.dp))
            .pointerInput(enabled) {
                detectTapGestures { onToggle() }
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = label,
            color = LifeColors.WarmIvory,
            fontSize = 14.sp,
            letterSpacing = 0.8.sp,
        )

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(if (enabled) LifeColors.BrassMid else Color(0xFF28252B))
                .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Text(
                text = if (enabled) "开" else "关",
                color = if (enabled) Color(0xFF1E1408) else LifeColors.WarmIvoryMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
