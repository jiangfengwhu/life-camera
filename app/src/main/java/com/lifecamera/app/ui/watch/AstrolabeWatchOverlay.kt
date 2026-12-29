package com.lifecamera.app.ui.watch

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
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
import com.lifecamera.app.shaders.cottonPaperBackground
import com.lifecamera.app.ui.components.TactileDarkPillButton
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.launch

private val SettingsCardBorderTop = Color(0xFFFFFFFF)
private val SettingsCardBorderMid = Color(0xFFEAE8E3)
private val SettingsCardBorderBottom = Color(0xFFDFDDD7)
private val SettingsDividerColor = Color(0xFFEEECE7)
private val SettingsInkPrimary = Color(0xFF1C1C1E)
private val SettingsInkSecondary = Color(0xFF8A8884)
private val SettingsAccentOrange = Color(0xFFFF6B3D)
private val SettingsAccentMint = Color(0xFF5AC8B8)
private val SettingsAccentBlue = Color(0xFF7FB2E5)
private val SettingsDangerBg = Color(0xFFFFF0EB)

/**
 * 日韩小清新奶白磨砂亚克力设置卡片（与「我的徽章」和主画廊完全同源）：
 * - 清透日光奶油白底纹 + 轻量磨砂奶白亚克力悬浮卡片（#FFFFFF → #FAF9F6 → #F4F3EF，28dp 圆角）
 * - 3 项轻快多巴胺小开关（咔嚓音效 / 震动反馈 / 陀螺仪光影）+ 活泼口语说明
 * - 底部「清空所有照片」两步安全确认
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
    val scope = rememberCoroutineScope()
    val clamped = openProgress.coerceIn(0f, 1f)
    var confirmClear by remember { mutableStateOf(false) }
    val clearPress = remember { Animatable(0f) }

    BackHandler(enabled = clamped > 0.05f) {
        confirmClear = false
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
        onClose()
    }

    val cardShape = RoundedCornerShape(28.dp)
    val panelShape = RoundedCornerShape(20.dp)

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
                // 空间同源：从右上角设置按钮处轻快弹出与收回
                translationY = (1f - clamped) * -size.height * 0.36f
                translationX = (1f - clamped) * size.width * 0.32f
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
            .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.05f, deboss = 0.03f)
            .drawBehind {
                // 清透奶油白磨砂柔光遮罩
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFAF9F6).copy(alpha = 0.72f),
                            Color(0xFFF6F5F1).copy(alpha = 0.78f),
                            Color(0xFFF1F0EC).copy(alpha = 0.80f),
                        ),
                        startY = 0f,
                        endY = size.height,
                    )
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 20.dp),
    ) {
        // 轻透奶白磨砂亚克力悬浮卡片
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 20.dp,
                    shape = cardShape,
                    ambientColor = Color(0xFF1F2226).copy(alpha = 0.14f),
                    spotColor = Color(0xFF1F2226).copy(alpha = 0.10f),
                )
                .clip(cardShape)
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFFFFFFF),
                                Color(0xFFFAF9F6),
                                Color(0xFFF4F3EF),
                            ),
                            startY = 0f,
                            endY = size.height,
                        )
                    )
                }
                .border(
                    width = 1.4.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            SettingsCardBorderTop,
                            SettingsCardBorderMid,
                            SettingsCardBorderBottom,
                        )
                    ),
                    shape = cardShape,
                )
                .pointerInput(Unit) {
                    // 严格消费卡片内部空白点击，防止误关或穿透底层画廊
                    detectTapGestures { }
                }
                .padding(horizontal = 22.dp, vertical = 22.dp),
        ) {
            // 顶栏：与「我的徽章」完全同源的 LIFE CAMERA 微标 + 设置标题 + 利落「收起」
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Text(
                        text = "LIFE CAMERA",
                        color = Color(0xFF94969C),
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 10.sp,
                        letterSpacing = 1.2.sp,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "小设置",
                            color = SettingsInkPrimary,
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Bold,
                            fontSize = 23.sp,
                            letterSpacing = 0.6.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Canvas(modifier = Modifier.size(5.dp)) { drawCircle(SettingsAccentOrange) }
                            Canvas(modifier = Modifier.size(5.dp)) { drawCircle(SettingsAccentMint) }
                            Canvas(modifier = Modifier.size(5.dp)) { drawCircle(SettingsAccentBlue) }
                        }
                    }
                }

                TactileDarkPillButton(
                    label = "收起",
                    onClick = {
                        confirmClear = false
                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                        onClose()
                    },
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // 内嵌轻透白瓷开关面板
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(panelShape)
                    .background(Color(0xFFFFFFFF))
                    .border(1.dp, SettingsDividerColor, panelShape)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                SettingsToggleRow(
                    label = "咔嚓音效",
                    subtitle = "快门和按钮的清脆小声音",
                    accentColor = SettingsAccentOrange,
                    checked = settings.soundEnabled,
                    onToggle = {
                        val next = settings.copy(soundEnabled = !settings.soundEnabled)
                        onUpdateSettings(next)
                        tactile.haptic(HapticCue.TICK)
                    },
                )

                SettingsHairlineDivider()

                SettingsToggleRow(
                    label = "震动反馈",
                    subtitle = "按下去哒哒的小手感",
                    accentColor = SettingsAccentMint,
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
                    subtitle = "晃一晃手机，徽章会闪闪发光",
                    accentColor = SettingsAccentBlue,
                    checked = settings.gyroEnabled,
                    onToggle = {
                        val next = settings.copy(gyroEnabled = !settings.gyroEnabled)
                        onUpdateSettings(next)
                        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.6f)
                    },
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // 底部轻量次级胶囊按钮：清空所有照片（两步安全确认 + 弹性按压反馈）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val s = 1f - clearPress.value * 0.03f
                        scaleX = s
                        scaleY = s
                    }
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (confirmClear) SettingsDangerBg else Color(0xFFF6F5F1))
                    .border(
                        width = 1.dp,
                        color = if (confirmClear) SettingsAccentOrange.copy(alpha = 0.35f) else SettingsDividerColor,
                        shape = RoundedCornerShape(16.dp),
                    )
                    .pointerInput(confirmClear) {
                        detectTapGestures(
                            onPress = {
                                scope.launch {
                                    clearPress.animateTo(1f, spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.72f))
                                }
                                val released = tryAwaitRelease()
                                scope.launch {
                                    clearPress.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.58f))
                                }
                                if (released) {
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
                        )
                    }
                    .padding(vertical = 13.dp),
            ) {
                Text(
                    text = if (confirmClear) "再点一次，真的会清空哦" else "清空所有照片",
                    color = if (confirmClear) SettingsAccentOrange else SettingsInkSecondary,
                    fontWeight = if (confirmClear) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 13.sp,
                    letterSpacing = 0.4.sp,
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
            .background(SettingsDividerColor),
    )
}

@Composable
private fun SettingsToggleRow(
    label: String,
    subtitle: String,
    accentColor: Color,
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
            .padding(vertical = 14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (checked) accentColor else Color(0xFFD5D3CD)),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = label,
                    color = SettingsInkPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    letterSpacing = 0.3.sp,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = SettingsInkSecondary,
                    fontWeight = FontWeight.Normal,
                    fontSize = 11.sp,
                    letterSpacing = 0.2.sp,
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        DopamineCapsuleSwitch(
            checked = checked,
            activeColor = accentColor,
        )
    }
}

/**
 * 轻快多巴胺小开关（弹簧回弹圆钮 + 柔和雾灰关闭态）。
 */
@Composable
private fun DopamineCapsuleSwitch(
    checked: Boolean,
    activeColor: Color,
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) activeColor else Color(0xFFE4E2DC),
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "switch_track",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.66f, stiffness = Spring.StiffnessMediumLow),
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
                    elevation = 2.5.dp,
                    shape = CircleShape,
                    ambientColor = Color(0xFF1F2226).copy(alpha = 0.22f),
                    spotColor = Color(0xFF1F2226).copy(alpha = 0.18f),
                )
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}
