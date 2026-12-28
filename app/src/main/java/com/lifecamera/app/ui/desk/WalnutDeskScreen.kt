package com.lifecamera.app.ui.desk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.shaders.walnutDeskBackground
import com.lifecamera.app.ui.components.GlossyEnamelPill
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 暖阳画室工作台主屏（9×16 网格像素级静态还原）：
 * - 背景：全屏暖阳画室桌面 (#FFF5E6 -> #FBEAD2 -> #F2D8B5)
 * - R01-R02 顶部页眉：左「人生相机」(28sp SemiBold #161618) + 正下方 JetBrainsMono 日期副标；
 *   右 3D 亮面钴蓝珐琅胶囊 GlossyEnamelPill（已藏 > 0 时展示「N 枚」，0 时展示克制浅瓷状态胶囊，严禁 /100）
 * - R04-R12 中央主角区：多层实体拍立得相纸叠 + 60dp 真 PBR 3D 金属徽章
 * - R14-R16 底部雕塑感 3D 实体硬件坞（薄荷绿键帽 + 74dp 电光橘红球冠快门 + 向日葵黄键帽）
 */
@Composable
fun WalnutDeskScreen(
    memories: List<MemoryRecord>,
    catalogById: Map<String, MomentDefinition>,
    tactile: TactileEngine,
    tiltX: Float,
    tiltY: Float,
    onOpenRelicBox: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenWatch: () -> Unit,
    modifier: Modifier = Modifier,
    unlockedBadgeCount: Int = 0,
) {
    val dateHeader = remember {
        SimpleDateFormat("MMM dd · EEEE", Locale.US).format(Date()).uppercase(Locale.US)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .walnutDeskBackground(tiltX = tiltX, tiltY = tiltY)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // R01-R02 顶部页眉（左右 24dp 边距）
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 6.dp),
            ) {
                Column {
                    Text(
                        text = "人生相机",
                        color = LifeColors.InkCharcoal,
                        fontFamily = LifeFonts.DisplaySerif,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 28.sp,
                        letterSpacing = 1.4.sp,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = dateHeader,
                        color = LifeColors.InkMuted,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                    )
                }

                if (unlockedBadgeCount > 0) {
                    GlossyEnamelPill(
                        text = "$unlockedBadgeCount 枚",
                        isSubtle = false,
                        leadingIcon = { MiniBadgeSparkleIcon(color = Color.White) },
                    )
                } else {
                    GlossyEnamelPill(
                        text = "0 枚",
                        isSubtle = true,
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(LifeColors.ElectricOrange)
                            )
                        },
                    )
                }
            }

            // R04-R12 中央主角区：多层实体拍立得相纸叠 + 3D 圆柱卷页翻面 + 真 PBR 金属徽章
            PhotoJournalStack(
                memories = memories,
                catalogById = catalogById,
                tactile = tactile,
                tiltX = tiltX,
                tiltY = tiltY,
                onOpenCamera = onOpenCamera,
                modifier = Modifier.weight(1f),
            )

            // R14-R16 底部雕塑感 3D 实体硬件坞
            DeskObjectsDock(
                tiltX = tiltX,
                tiltY = tiltY,
                onOpenRelicBox = onOpenRelicBox,
                onOpenCamera = onOpenCamera,
                onOpenWatch = onOpenWatch,
            )
        }
    }
}

@Composable
private fun MiniBadgeSparkleIcon(color: Color) {
    Canvas(modifier = Modifier.size(12.dp)) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val rOuter = size.minDimension * 0.46f
        val rInner = size.minDimension * 0.18f
        val path = Path().apply {
            for (i in 0 until 8) {
                val a = -PI / 2.0 + i * (PI / 4.0)
                val r = if (i % 2 == 0) rOuter else rInner
                val x = cx + (cos(a) * r).toFloat()
                val y = cy + (sin(a) * r).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 1.2.dp.toPx(), join = StrokeJoin.Round),
        )
        drawCircle(
            color = color,
            radius = 1.2.dp.toPx(),
            center = Offset(cx, cy),
        )
    }
}
