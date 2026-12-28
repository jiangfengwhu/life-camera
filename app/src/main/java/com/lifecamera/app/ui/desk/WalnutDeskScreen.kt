package com.lifecamera.app.ui.desk

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.shaders.walnutDeskBackground
import com.lifecamera.app.ui.theme.LifeColors

/**
 * 阳光多巴胺画室工作台主屏：
 * 顶部深钴墨色衬线标题 + 电光橙极简圆点、中央 3D 物理卷页相纸叠、底部三件多巴胺潮玩实体器物。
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
) {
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
            // 极简清爽顶栏：深钴墨色衬线字 + 电光橙圆点
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 8.dp),
            ) {
                Text(
                    text = "人生相机",
                    color = LifeColors.InkNavy,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    letterSpacing = 4.sp,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(LifeColors.ElectricOrange),
                )
            }

            // Center 3D silver-halide photo stack
            PhotoJournalStack(
                memories = memories,
                catalogById = catalogById,
                tactile = tactile,
                tiltX = tiltX,
                tiltY = tiltY,
                onOpenCamera = onOpenCamera,
                modifier = Modifier.weight(1f),
            )

            // Bottom 3 light-3D physical desk objects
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
