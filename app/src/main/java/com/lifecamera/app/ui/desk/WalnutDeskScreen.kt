package com.lifecamera.app.ui.desk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
 * Main walnut workbench home screen.
 * Restrained layout: app title, central interactive 3D silver-halide photo stack,
 * and bottom dock of 3 physical desk objects.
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
            // 极简克制顶栏
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 8.dp),
            ) {
                Text(
                    text = "人生相机",
                    color = LifeColors.WarmIvory.copy(alpha = 0.90f),
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Medium,
                    fontSize = 19.sp,
                    letterSpacing = 4.sp,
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
