package com.lifecamera.app.ui.desk

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.shaders.walnutDeskBackground
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 极净暖瓷画廊工作台主屏（对标 Canopi + Ben Journal + Retro + Teenage Engineering）：
 * - 顶部杂志级左对齐页眉（英文日期星期 + 6dp 电光爱马仕橙状态圆点 + LXGWWenKai 28sp 主标题 + 极简计枚小签）
 * - 中央 3D 物理卷页棉纸拍立得相纸叠
 * - 底部悬浮极简精密硬件胶囊坞（Floating Tactile Studio Dock）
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
        SimpleDateFormat("MMM d · EEEE", Locale.US).format(Date()).uppercase(Locale.US)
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
            // 顶部杂志级左对齐页眉（对标 Canopi）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = dateHeader,
                        color = LifeColors.InkMuted,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        letterSpacing = 1.4.sp,
                    )
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(LifeColors.ElectricOrange),
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "人生相机",
                        color = LifeColors.InkCharcoal,
                        fontFamily = LifeFonts.DisplaySerif,
                        fontWeight = FontWeight.Normal,
                        fontSize = 28.sp,
                        letterSpacing = 1.5.sp,
                    )

                    if (unlockedBadgeCount > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(LifeColors.PureGalleryWhite.copy(alpha = 0.88f))
                                .border(1.dp, LifeColors.StoneHairline, RoundedCornerShape(999.dp))
                                .padding(horizontal = 11.dp, vertical = 5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(LifeColors.ElectricOrange),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "$unlockedBadgeCount 枚",
                                color = LifeColors.InkCharcoal,
                                fontFamily = LifeFonts.TechMono,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                letterSpacing = 0.4.sp,
                            )
                        }
                    }
                }
            }

            // 中央主角区：错落拍立得相纸叠 + 3D 圆柱卷页翻面
            PhotoJournalStack(
                memories = memories,
                catalogById = catalogById,
                tactile = tactile,
                tiltX = tiltX,
                tiltY = tiltY,
                onOpenCamera = onOpenCamera,
                modifier = Modifier.weight(1f),
            )

            // 底部悬浮极简精密硬件胶囊坞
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
