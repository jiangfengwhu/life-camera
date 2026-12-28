package com.lifecamera.app.ui.watch

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.AppSettings
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts

/**
 * 极净纯白悬浮设置卡片（对标 Craft + Amie）：
 * - 彻底移除笨重的黄色大圆环外框与多余线条
 * - 纯白悬浮卡片 (#FFFFFF, 圆角 28.dp, 极柔暖影, 内边距 24.dp)
 * - 3 项简洁开关采用干脆利落的 iOS 级滑动胶囊开关（开启为电光橙 #FF4D1A，关闭为 #E5E2DC）
 * - 底部清爽的「清空相册记录」次级文字按钮（两步安全确认）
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
                val scale = 0.30f + 0.70f * clamped
                scaleX = scale
                scaleY = scale
                translationY = (1f - clamped) * size.height * 0.40f
                translationX = (1f - clamped) * size.width * 0.24f
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
            .background(LifeColors.PorcelainWhite.copy(alpha = 0.90f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        // Craft / Amie 极净纯白悬浮卡片
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 18.dp,
                    shape = RoundedCornerShape(28.dp),
                    ambientColor = LifeColors.WarmShadow.copy(alpha = 0.30f),
                    spotColor = LifeColors.WarmShadow.copy(alpha = 0.30f),
                )
                .clip(RoundedCornerShape(28.dp))
                .background(LifeColors.PureGalleryWhite)
                .border(1.dp, LifeColors.StoneHairline, RoundedCornerShape(28.dp))
                .pointerInput(Unit) {
                    // 严格消费卡片内部空白点击，防止误关或穿透底层工作台
                    detectTapGestures { }
                }
                .padding(24.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "设置",
                    color = LifeColors.InkCharcoal,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Normal,
                    fontSize = 22.sp,
                    letterSpacing = 1.2.sp,
                )

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(LifeColors.InkCharcoal)
                        .pointerInput(Unit) {
                            detectTapGestures {
                                confirmClear = false
                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                onClose()
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = "收起",
                        color = Color.White,
                        fontFamily = LifeFonts.DisplaySerif,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.sp,
                        letterSpacing = 1.sp,
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            SettingsToggleRow(
                label = "机械音效",
                checked = settings.soundEnabled,
                onToggle = {
                    val next = settings.copy(soundEnabled = !settings.soundEnabled)
                    onUpdateSettings(next)
                    tactile.haptic(HapticCue.TICK)
                },
            )

            SettingsHairlineDivider()

            SettingsToggleRow(
                label = "触觉反馈",
                checked = settings.hapticsEnabled,
                onToggle = {
                    val next = settings.copy(hapticsEnabled = !settings.hapticsEnabled)
                    onUpdateSettings(next)
                    tactile.play(MechanicalSound.DIAL_TICK, volume = 0.6f)
                },
            )

            SettingsHairlineDivider()

            SettingsToggleRow(
                label = "陀螺仪光影",
                checked = settings.gyroEnabled,
                onToggle = {
                    val next = settings.copy(gyroEnabled = !settings.gyroEnabled)
                    onUpdateSettings(next)
                    tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.6f)
                },
            )

            Spacer(modifier = Modifier.height(22.dp))

            // 底部清爽次级文字按钮：清空相册记录（两步安全确认）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (confirmClear) LifeColors.ElectricOrangeSoft else Color.Transparent)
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
                    .padding(vertical = 12.dp),
            ) {
                Text(
                    text = if (confirmClear) "再次轻触确认清空" else "清空相册记录",
                    color = if (confirmClear) LifeColors.ElectricOrange else LifeColors.InkMuted,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    letterSpacing = 0.8.sp,
                )
            }
        }
    }
}

@Composable
private fun SettingsHairlineDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.8.dp)
            .background(LifeColors.StoneHairline),
    )
}

@Composable
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(checked) {
                detectTapGestures { onToggle() }
            }
            .padding(vertical = 15.dp),
    ) {
        Text(
            text = label,
            color = LifeColors.InkCharcoal,
            fontFamily = LifeFonts.DisplaySerif,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            letterSpacing = 0.6.sp,
        )

        IosCapsuleSwitch(checked = checked)
    }
}

/**
 * 干脆利落的 iOS 级滑动胶囊开关（开启为电光橙 #FF4D1A，关闭为 #E5E2DC）。
 */
@Composable
private fun IosCapsuleSwitch(
    checked: Boolean,
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) LifeColors.ElectricOrange else LifeColors.MatteAluminum,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "switch_track",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "switch_thumb",
    )

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(trackColor)
            .padding(3.dp),
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(22.dp)
                .shadow(
                    elevation = 2.dp,
                    shape = CircleShape,
                    ambientColor = LifeColors.InkCharcoal.copy(alpha = 0.25f),
                    spotColor = LifeColors.InkCharcoal.copy(alpha = 0.25f),
                )
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}
