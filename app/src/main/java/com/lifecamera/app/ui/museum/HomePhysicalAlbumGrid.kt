package com.lifecamera.app.ui.museum

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.R
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.shaders.PbrGyroOpticsShader
import com.lifecamera.app.shaders.pbrGyroOpticsOverlay
import java.io.File
import kotlin.math.abs

/**
 * 首页右上角纯图标 3D PBR 烘焙圆形实体按键（单卡 ↔ 4×4 实体相册切换）：
 * - 底层完全由离线 3D PBR 烘焙资产 `pbr_btn_circle_up` / `pbr_btn_circle_down` 驱动；
 * - 视觉 100% 零文字，仅以极简 2×2 网格与单画框精密蚀刻图标表达切换状态；
 * - 完整中文 TalkBack 无障碍朗读。
 */
@Composable
internal fun HomeViewModeMachinedToggle(
    viewMode: HomeGalleryViewMode,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val a11yLabel = remember(viewMode) {
        HomeAlbumGridContract.toggleButtonContentDescription(viewMode)
    }

    PbrCircleActionButton(
        onClick = onToggle,
        contentDescription = a11yLabel,
        size = 44.dp,
        modifier = modifier,
    ) {
        Canvas(modifier = Modifier.size(16.dp)) {
            val iconColor = Color(0xFF453F37).copy(alpha = 0.88f)
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            if (viewMode == HomeGalleryViewMode.SINGLE_CARD) {
                val cell = 5.0.dp.toPx()
                val gap = 2.6.dp.toPx()
                val total = cell * 2f + gap
                val startX = cx - total * 0.5f
                val startY = cy - total * 0.5f
                val cellR = CornerRadius(1.3.dp.toPx(), 1.3.dp.toPx())
                val stroke = Stroke(width = 1.35.dp.toPx())
                for (r in 0..1) {
                    for (c in 0..1) {
                        drawRoundRect(
                            color = iconColor,
                            topLeft = Offset(startX + c * (cell + gap), startY + r * (cell + gap)),
                            size = Size(cell, cell),
                            cornerRadius = cellR,
                            style = stroke,
                        )
                    }
                }
            } else {
                val frameW = 11.2.dp.toPx()
                val frameH = 13.4.dp.toPx()
                val fx = cx - frameW * 0.5f
                val fy = cy - frameH * 0.5f
                drawRoundRect(
                    color = iconColor,
                    topLeft = Offset(fx, fy),
                    size = Size(frameW, frameH),
                    cornerRadius = CornerRadius(2.0.dp.toPx(), 2.0.dp.toPx()),
                    style = Stroke(width = 1.35.dp.toPx()),
                )
                drawRoundRect(
                    color = iconColor.copy(alpha = 0.55f),
                    topLeft = Offset(fx + 2.2.dp.toPx(), fy + 2.2.dp.toPx()),
                    size = Size(frameW - 4.4.dp.toPx(), frameH - 6.2.dp.toPx()),
                    cornerRadius = CornerRadius(1.0.dp.toPx(), 1.0.dp.toPx()),
                    style = Stroke(width = 0.95.dp.toPx()),
                )
            }
        }
    }
}

/**
 * 首页 4×4（每页严格 16 张）实体活页插袋相册视图（4 层离线 3D PBR 烘焙资产架构）：
 * - 层 1（底层静止）：`pbr_album_hardcover_base` 暖燕麦布纹硬壳精装底衬与右侧 3 层叠纸厚边；
 * - 层 2（中层可翻页 `HorizontalPager`）：围绕左侧活页环书脊（`TransformOrigin(0.06f, 0.5f)`）3D `rotationY` 翻转，
 *   由 `pbr_album_page_sheet` 棉麻纸页（内含 16 枚压印插袋与 6 枚装订穿孔）+ 16 枚白边实体相片印样 +
 *   `pbr_album_pp_sheen_overlay` + 实时 AGSL 陀螺仪 PP 透明袋反光构成；
 * - 层 3（顶层静止）：`pbr_album_chrome_rings` 3 组 3D 镜面镀铬双环活页铁丝恒定扣于左侧穿孔之上；
 * - 翻页触发纸张摩擦音效 [MechanicalSound.PAPER_FLIP] 与轻脆触觉 [HapticCue.TICK]；
 * - 视觉严格 100% 零文字。
 */
@Composable
internal fun HomePhysicalAlbumGrid(
    memories: List<MemoryRecord>,
    pagerState: PagerState,
    tactile: TactileEngine,
    tiltXProvider: () -> Float,
    tiltYProvider: () -> Float,
    enableDynamicLight: Boolean,
    onSelectExhibit: (MemoryRecord) -> Unit,
    modifier: Modifier = Modifier,
) {
    var lastSettledPage by remember { mutableIntStateOf(pagerState.currentPage) }
    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != lastSettledPage) {
            lastSettledPage = pagerState.currentPage
            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.72f)
        }
    }

    val density = LocalDensity.current

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        // 严格贴合烘焙硬壳底衬 900x1400 比例（约 0.643f），同时确保 16 枚 3:4 实体相纸印样饱满舒展
        val coverAspect = 900f / 1400f
        val availW = maxWidth
        val availH = maxHeight
        val bookW = if (availW / coverAspect <= availH) availW else availH * coverAspect
        val bookH = bookW / coverAspect

        val pageRect = PbrAssetLayoutSpec.ALBUM_PAGE_IN_COVER
        val pageLeftDp = bookW * pageRect.left
        val pageTopDp = bookH * pageRect.top
        val pageW = bookW * pageRect.widthFraction
        val pageH = bookH * pageRect.heightFraction
        // 3D 镀铬双环资产 (240x1320) 相对纸页 (840x1320) 的精确宽度比例
        val ringsW = pageW * (240f / 840f)

        Box(
            modifier = Modifier.size(width = bookW, height = bookH),
        ) {
            // 层 1：静止精装布纹硬壳底衬 + 右侧多层叠纸厚边 + 摄影棚桌面软影
            Image(
                painter = painterResource(id = R.drawable.pbr_album_hardcover_base),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )

            // 层 2：书脊轴 3D 翻页活页纸页（仅纸页随手势围绕左侧镀铬环真实翻转，硬壳底衬与金属环恒定不动）
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                pageSpacing = 8.dp,
                modifier = Modifier
                    .offset(x = pageLeftDp, y = pageTopDp)
                    .size(width = pageW, height = pageH),
            ) { pageIndex ->
                val pageSlots = remember(memories, pageIndex) {
                    HomeAlbumGridContract.buildPageSlots(memories, pageIndex)
                }
                val pageOffset = (pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction
                val turnTransform = HomeAlbumGridContract.computePageTurnTransform(pageOffset)
                val curlStrength = abs(pageOffset).coerceIn(0f, 1f)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            cameraDistance = 18f * density.density
                            transformOrigin = TransformOrigin(
                                pivotFractionX = 0.06f,
                                pivotFractionY = 0.5f,
                            )
                            rotationY = turnTransform.rotationYDeg
                            scaleX = turnTransform.scale
                            scaleY = turnTransform.scale
                            translationX = size.width * turnTransform.translationXFraction
                        }
                        .drawBehind {
                            // 翻页瞬间右下角与纸底动态投影层次（含 curlCenter 局部径向微翘底影）
                            val w = size.width
                            val h = size.height
                            val curlCenter = Offset(w - 10.dp.toPx(), h - 8.dp.toPx())
                            val curlRadius = (34.dp.toPx() + curlStrength * 22.dp.toPx())
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFF3A3024).copy(alpha = 0.10f + curlStrength * 0.12f),
                                        Color(0xFF4A3E30).copy(alpha = 0.04f + curlStrength * 0.05f),
                                        Color.Transparent,
                                    ),
                                    center = Offset(curlCenter.x + 4.dp.toPx(), curlCenter.y + 5.dp.toPx()),
                                    radius = curlRadius,
                                ),
                                radius = curlRadius,
                                center = Offset(curlCenter.x + 4.dp.toPx(), curlCenter.y + 5.dp.toPx()),
                            )
                        },
                ) {
                    // 2A：离线 3D PBR 烘焙棉麻纸页 + 16 枚空压印插袋 + 6 枚装订圆孔
                    Image(
                        painter = painterResource(id = R.drawable.pbr_album_page_sheet),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize(),
                    )

                    // 2B：严格按 PbrAssetLayoutSpec.ALBUM_GRID_RECT 归一化坐标排布的 4×4 = 16 枚实体相片印样
                    val gridRect = PbrAssetLayoutSpec.ALBUM_GRID_RECT
                    val gapXDp = pageW * PbrAssetLayoutSpec.ALBUM_GRID_GAP_X
                    val gapYDp = pageH * PbrAssetLayoutSpec.ALBUM_GRID_GAP_Y
                    Column(
                        verticalArrangement = Arrangement.spacedBy(gapYDp),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = pageW * gridRect.left,
                                end = pageW * (1f - gridRect.right),
                                top = pageH * gridRect.top,
                                bottom = pageH * (1f - gridRect.bottom),
                            ),
                    ) {
                        for (row in 0 until HomeAlbumGridContract.ROWS) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(gapXDp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                            ) {
                                for (col in 0 until HomeAlbumGridContract.COLUMNS) {
                                    val slotIdx = row * HomeAlbumGridContract.COLUMNS + col
                                    val record = pageSlots[slotIdx]
                                    PhysicalAlbumPocketSlot(
                                        record = record,
                                        slotPositionNumber = pageIndex * HomeAlbumGridContract.PHOTOS_PER_PAGE + slotIdx + 1,
                                        onSelectExhibit = onSelectExhibit,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                    )
                                }
                            }
                        }
                    }

                    // 2C：离线烘焙广角 PP 塑料防刮袋高光层
                    Image(
                        painter = painterResource(id = R.drawable.pbr_album_pp_sheen_overlay),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize(),
                    )

                    // 2D：实时 60fps AGSL 陀螺仪 + 翻页角度联动的 PP 塑料护膜广角柔光反光
                    Spacer(
                        modifier = Modifier
                            .fillMaxSize()
                            .pbrGyroOpticsOverlay(
                                mode = PbrGyroOpticsShader.MODE_ALBUM_PP_SLEEVE,
                                tiltX = (if (enableDynamicLight) tiltXProvider() else 0f) + turnTransform.sheenSweepOffset * 0.8f,
                                tiltY = if (enableDynamicLight) tiltYProvider() else 0f,
                                intensity = 1.0f,
                                cornerRadiusPx = 14f,
                            ),
                    )
                }
            }

            // 层 3：顶层静止 3 组 3D 镜面镀铬双环活页铁丝（真实穿梭扣压在活页纸穿孔之上）
            Image(
                painter = painterResource(id = R.drawable.pbr_album_chrome_rings),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .offset(x = pageLeftDp - ringsW * 0.24f, y = pageTopDp)
                    .size(width = ringsW, height = pageH),
            )
        }
    }
}

/**
 * 单枚实体相片印样插袋槽位：
 * - 有照片时：在烘焙好的 PP 压印插袋内呈现厚实白边实体相片印样，带轻盈阻尼按压反馈；
 * - 无照片时（末页尾部槽位）：透明透出底层 `pbr_album_page_sheet` 烘焙的真实空压印 PP 插袋，严格零文字、零多余绘制。
 */
@Composable
private fun PhysicalAlbumPocketSlot(
    record: MemoryRecord?,
    slotPositionNumber: Int,
    onSelectExhibit: (MemoryRecord) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && record != null) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessHigh),
        label = "album_slot_press_scale",
    )

    val clickModifier = if (record != null) {
        val desc = "相册第 $slotPositionNumber 张照片"
        Modifier
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = desc
                onClick(label = "打开照片详情") {
                    onSelectExhibit(record)
                    true
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onSelectExhibit(record) },
            )
    } else {
        Modifier
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(clickModifier),
    ) {
        if (record != null) {
            val thumbRequest = remember(record.photoPath) {
                ImageRequest.Builder(context)
                    .data(File(record.photoPath))
                    .size(280)
                    .precision(Precision.INEXACT)
                    .crossfade(false)
                    .build()
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 2.dp, vertical = 2.5.dp)
                    .clip(RoundedCornerShape(2.5.dp))
                    .background(Color(0xFFFFFDF9))
                    .padding(start = 2.5.dp, end = 2.5.dp, top = 2.5.dp, bottom = 5.dp),
            ) {
                AsyncImage(
                    model = thumbRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(Color(0xFFEDE6DA)),
                )
            }
        }
    }
}
