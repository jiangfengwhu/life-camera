package com.lifecamera.app.ui.museum

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.shaders.PhysicalAlbumPageShader
import java.io.File

/**
 * 首页右上角纯图标 CNC 阳极铝 / 奶油亚克力单卡 ↔ 4×4 实体相册切换拨杆按钮：
 * - 严格 `>= 48.dp` 触控热区、1px 物理暗缝 + 顶部金属倒角高光 + 按压行程下沉；
 * - 视觉 100% 零文字，仅以极简 2×2 网格与单画框精密蚀刻图标表达切换状态；
 * - 完整中文 TalkBack 无障碍朗读。
 */
@Composable
internal fun HomeViewModeMachinedToggle(
    viewMode: HomeGalleryViewMode,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressTravelDp by animateDpAsState(
        targetValue = if (isPressed) 1.8.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "home_view_toggle_travel",
    )
    val a11yLabel = remember(viewMode) {
        HomeAlbumGridContract.toggleButtonContentDescription(viewMode)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = a11yLabel
                onClick(label = a11yLabel) {
                    onToggle()
                    true
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onToggle,
            ),
    ) {
        Canvas(
            modifier = Modifier.size(34.dp),
        ) {
            val w = size.width
            val h = size.height
            val travelPx = pressTravelDp.toPx()
            val outerCorner = CornerRadius(10.dp.toPx(), 10.dp.toPx())
            val keyCorner = CornerRadius(8.5.dp.toPx(), 8.5.dp.toPx())

            // 1. 精密 CNC 凹槽基座与 1px 机械暗缝
            drawRoundRect(
                color = Color(0xFF9F9483).copy(alpha = 0.34f),
                topLeft = Offset(0f, 1.5.dp.toPx()),
                size = Size(w, h),
                cornerRadius = outerCorner,
            )
            drawRoundRect(
                color = Color(0xFF3E3932).copy(alpha = 0.24f),
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = outerCorner,
            )

            // 2. 实体立体键帽垂直侧壁（未按下时显露 2dp 侧壁厚度）
            val inset = 1.dp.toPx()
            val keyW = w - inset * 2f
            val keyH = h - inset * 2f - 1.8.dp.toPx()
            drawRoundRect(
                color = Color(0xFFD6CEC0),
                topLeft = Offset(inset, inset + 1.8.dp.toPx()),
                size = Size(keyW, keyH),
                cornerRadius = keyCorner,
            )

            // 3. 奶油阳极氧化铝 / 亚克力顶面（随按压物理下沉）
            val keyTopY = inset + travelPx
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFFAF6EE),
                        Color(0xFFF0EAE0),
                        Color(0xFFE7DFD3),
                    ),
                    startY = keyTopY,
                    endY = keyTopY + keyH,
                ),
                topLeft = Offset(inset, keyTopY),
                size = Size(keyW, keyH),
                cornerRadius = keyCorner,
            )

            // 4. 顶部 1px 精密倒角亮线
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.92f),
                        Color.Transparent,
                        Color(0xFFB5AA98).copy(alpha = 0.40f),
                    ),
                    startY = keyTopY,
                    endY = keyTopY + keyH,
                ),
                topLeft = Offset(inset + 0.5f, keyTopY + 0.5f),
                size = Size((keyW - 1f).coerceAtLeast(1f), (keyH - 1f).coerceAtLeast(1f)),
                cornerRadius = keyCorner,
                style = Stroke(width = 0.9.dp.toPx()),
            )

            // 5. 中央精密激光蚀刻图标（单卡态展示 2×2 相册网格图标；相册态展示单卡画框图标）
            val iconColor = Color(0xFF453F37).copy(alpha = 0.88f)
            val iconCenterX = w * 0.5f
            val iconCenterY = keyTopY + keyH * 0.5f
            if (viewMode == HomeGalleryViewMode.SINGLE_CARD) {
                // 2×2 物理相册插袋网格图标
                val cell = 4.6.dp.toPx()
                val gap = 2.4.dp.toPx()
                val total = cell * 2f + gap
                val startX = iconCenterX - total * 0.5f
                val startY = iconCenterY - total * 0.5f
                val cellR = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx())
                val stroke = Stroke(width = 1.25.dp.toPx())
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
                // 单张实体拍立得相卡图标
                val frameW = 11.dp.toPx()
                val frameH = 13.dp.toPx()
                val fx = iconCenterX - frameW * 0.5f
                val fy = iconCenterY - frameH * 0.5f
                drawRoundRect(
                    color = iconColor,
                    topLeft = Offset(fx, fy),
                    size = Size(frameW, frameH),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    style = Stroke(width = 1.25.dp.toPx()),
                )
                drawRoundRect(
                    color = iconColor.copy(alpha = 0.55f),
                    topLeft = Offset(fx + 2.2.dp.toPx(), fy + 2.2.dp.toPx()),
                    size = Size(frameW - 4.4.dp.toPx(), frameH - 6.2.dp.toPx()),
                    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                    style = Stroke(width = 0.9.dp.toPx()),
                )
            }
        }
    }
}

/**
 * 首页 4×4（每页严格 16 张）实体插袋相册视图：
 * - 左右水平翻页 `HorizontalPager`，每页呈现真实档案级无酸棉麻相册纸页（左侧书脊折痕与活页孔、右侧叠纸厚度）；
 * - 16 枚半透明磨砂 PP 塑料插袋内嵌厚实白边实体相片印样，尾部空槽呈现真实空插袋；
 * - 覆盖整页的连续斜向 PP 塑料护膜反光随陀螺仪与翻页角度实时流淌；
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
    val pageShader = remember { PhysicalAlbumPageShader.createPageShaderOrNull() }
    val pageBrush = remember(pageShader) { pageShader?.let(::ShaderBrush) }
    val sheenShader = remember { PhysicalAlbumPageShader.createPocketSheenShaderOrNull() }
    val sheenBrush = remember(sheenShader) { sheenShader?.let(::ShaderBrush) }

    var lastSettledPage by remember { mutableIntStateOf(pagerState.currentPage) }
    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != lastSettledPage) {
            lastSettledPage = pagerState.currentPage
            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.72f)
        }
    }

    val density = LocalDensity.current

    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        pageSpacing = 12.dp,
        modifier = modifier.fillMaxSize(),
    ) { pageIndex ->
        val pageSlots = remember(memories, pageIndex) {
            HomeAlbumGridContract.buildPageSlots(memories, pageIndex)
        }
        val pageOffset = (pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction
        val turnTransform = HomeAlbumGridContract.computePageTurnTransform(pageOffset)

        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            // 收敛整页相册纵横比至 ~0.80f，使 4×4 每枚插袋保持优雅约 3:4 实体冲印相纸比例，绝不纵向拉成细长竖条
            val targetPageAspect = 0.80f
            val availW = maxWidth
            val availH = maxHeight
            val pageW = if (availW / targetPageAspect <= availH) availW else availH * targetPageAspect
            val pageH = pageW / targetPageAspect

            // 实体档案相册纸页容器（3D 翻页弯曲透视 + 摄影棚桌面接触影与软投影）
            Box(
                modifier = Modifier
                    .size(width = pageW, height = pageH)
                    .graphicsLayer {
                        cameraDistance = 18f * density.density
                        transformOrigin = TransformOrigin(
                            pivotFractionX = if (pageOffset >= 0f) 0.08f else 0.92f,
                            pivotFractionY = 0.5f,
                        )
                        rotationY = turnTransform.rotationYDeg
                        scaleX = turnTransform.scale
                        scaleY = turnTransform.scale
                        translationX = size.width * turnTransform.translationXFraction
                    }
                    .drawBehind {
                        val w = size.width
                        val h = size.height
                        val corner = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                        // 1. 多层次摄影棚桌面柔和漫射投影（近紧远柔，自然融于暖奶油台面）
                        for (layer in 4 downTo 1) {
                            val t = layer / 4f
                            val spreadX = t * 10.dp.toPx()
                            val spreadY = t * 14.dp.toPx()
                            val falloff = (1f - t) * (1f - t)
                            val alpha = 0.012f + falloff * 0.032f
                            drawRoundRect(
                                color = Color(0xFF4A3E30).copy(alpha = alpha),
                                topLeft = Offset(3.5.dp.toPx() * t - spreadX * 0.30f, 10.dp.toPx() * t - spreadY * 0.15f),
                                size = Size(w + spreadX * 0.65f, h + spreadY * 0.55f),
                                cornerRadius = CornerRadius(14.dp.toPx() + t * 7.dp.toPx(), 14.dp.toPx() + t * 7.dp.toPx()),
                            )
                        }
                        // 2. 贴合纸页底缘的紧致接触阴影 AO
                        drawRoundRect(
                            color = Color(0xFF2E261E).copy(alpha = 0.11f),
                            topLeft = Offset(1.2.dp.toPx(), 2.8.dp.toPx()),
                            size = Size(w, h),
                            cornerRadius = corner,
                        )
                        // 3. 右下角极克制物理翻页微翘的底影层次（局部柔和径向影，暗示纸角轻抬）
                        val curlCenter = Offset(w - 10.dp.toPx(), h - 8.dp.toPx())
                        val curlRadius = 38.dp.toPx()
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFF3A3024).copy(alpha = 0.14f),
                                    Color(0xFF4A3E30).copy(alpha = 0.055f),
                                    Color.Transparent,
                                ),
                                center = Offset(curlCenter.x + 5.dp.toPx(), curlCenter.y + 6.dp.toPx()),
                                radius = curlRadius,
                            ),
                            radius = curlRadius,
                            center = Offset(curlCenter.x + 5.dp.toPx(), curlCenter.y + 6.dp.toPx()),
                        )
                    }
                    .clip(RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 14.dp, bottomEnd = 14.dp)),
            ) {
                // 层 1：AGSL 档案级棉麻相册纸页（含左侧书脊折痕、3 枚活页装订圆孔与右侧叠纸厚度）
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width.coerceAtLeast(2f)
                    val h = size.height.coerceAtLeast(2f)
                    val tx = if (enableDynamicLight) tiltXProvider() else 0f
                    val ty = if (enableDynamicLight) tiltYProvider() else 0f
                    if (pageShader != null && pageBrush != null) {
                        pageShader.setFloatUniform("uResolution", w, h)
                        pageShader.setFloatUniform("uTilt", tx, ty)
                        pageShader.setFloatUniform("uSpineShadow", turnTransform.spineShadowAlpha)
                        drawRect(brush = pageBrush)
                    } else {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color(0xFFEBE3D5), Color(0xFFFAF6EE), Color(0xFFF1EADC)),
                            ),
                        )
                        // API 33 以下安全回退：左侧 3 枚拉丝亮银活页金属环与右下角极克制微翘受光
                        val holeX = 0.033f * w
                        val holeR = (w * 0.0175f).coerceIn(4.5f, 9.2f)
                        val ringH = (holeR * 0.86f).coerceIn(4f, 8.2f)
                        for (idx in 0..2) {
                            val hy = (0.20f + idx * 0.30f) * h
                            drawCircle(
                                color = Color(0xFF7B7264),
                                radius = holeR,
                                center = Offset(holeX, hy),
                            )
                            drawRoundRect(
                                color = Color(0xFF3E352A).copy(alpha = 0.20f),
                                topLeft = Offset(0f, hy - ringH * 0.25f + 2.dp.toPx()),
                                size = Size(holeX + holeR * 0.45f, ringH),
                                cornerRadius = CornerRadius(ringH * 0.5f, ringH * 0.5f),
                            )
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xFFCBD0D6),
                                        Color(0xFFFAFBFC),
                                        Color(0xFF8B9098),
                                        Color(0xFFD9D4C9),
                                    ),
                                    startY = hy - ringH * 0.5f,
                                    endY = hy + ringH * 0.5f,
                                ),
                                topLeft = Offset(-ringH * 0.35f, hy - ringH * 0.5f),
                                size = Size(holeX + holeR * 0.65f, ringH),
                                cornerRadius = CornerRadius(ringH * 0.5f, ringH * 0.5f),
                            )
                        }
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.22f),
                                    Color.Transparent,
                                ),
                                center = Offset(w - 8.dp.toPx(), h - 8.dp.toPx()),
                                radius = 32.dp.toPx(),
                            ),
                            radius = 32.dp.toPx(),
                            center = Offset(w - 8.dp.toPx(), h - 8.dp.toPx()),
                        )
                    }
                }

                // 层 2：严格 4 列 × 4 行 = 16 枚半透明磨砂 PP 塑料插袋网格（左避让活页孔与书脊压槽、右避让多层叠纸厚边）
                Column(
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 30.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
                ) {
                    for (row in 0 until HomeAlbumGridContract.ROWS) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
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

                // 层 3：贯穿整页 16 枚插袋的连续斜向 PP 透明塑料反光覆膜（仅在绘制阶段读取倾角与翻页位移）
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width.coerceAtLeast(2f)
                    val h = size.height.coerceAtLeast(2f)
                    val tx = if (enableDynamicLight) tiltXProvider() else 0f
                    val ty = if (enableDynamicLight) tiltYProvider() else 0f
                    if (sheenShader != null && sheenBrush != null) {
                        sheenShader.setFloatUniform("uResolution", w, h)
                        sheenShader.setFloatUniform("uTilt", tx, ty)
                        sheenShader.setFloatUniform("uTurnOffset", turnTransform.sheenSweepOffset)
                        drawRect(brush = sheenBrush)
                    } else {
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.14f),
                                    Color.Transparent,
                                ),
                                start = Offset(0f, 0f),
                                end = Offset(w, h),
                            ),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 单枚实体半透明磨砂 PP 塑料插袋槽位：
 * - 有照片时：内嵌厚实微白边实体冲印相片，四周保留凹陷袋腔微影与顶部透明袋口高光线；
 * - 无照片时（末页尾部槽位）：呈现真实的空半透明磨砂压印 PP 塑料插袋，严格零文字。
 */
@Composable
private fun PhysicalAlbumPocketSlot(
    record: MemoryRecord?,
    slotPositionNumber: Int,
    onSelectExhibit: (MemoryRecord) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val pocketShape = remember { RoundedCornerShape(6.dp) }
    val interactionSource = remember { MutableInteractionSource() }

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
            .clip(pocketShape)
            .then(clickModifier),
    ) {
        // 1. 凹陷插袋底腔背景与内阴影（空袋时亦清晰可见半透明磨砂 PP 质感）
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val r = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            // 半透明磨砂 PP 袋底腔微暗面
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFE7E0D3).copy(alpha = 0.72f),
                        Color(0xFFF0EAE0).copy(alpha = 0.56f),
                        Color(0xFFF6F2EA).copy(alpha = 0.64f),
                    ),
                ),
                cornerRadius = r,
            )
            // 左上袋槽内壁压印暗影 + 右下回弹受光唇线
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF9C8F7C).copy(alpha = 0.44f),
                        Color(0xFFC9BEA9).copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0.80f),
                    ),
                    start = Offset.Zero,
                    end = Offset(w, h),
                ),
                cornerRadius = r,
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        // 2. 若该槽位有照片，内嵌厚实白边实体相片印样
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
                    .padding(horizontal = 2.8.dp, vertical = 3.2.dp)
                    .drawBehind {
                        // 相片印样在微凹插袋内的实体纸厚侧壁与内接触阴影
                        drawRoundRect(
                            color = Color(0xFF3E352A).copy(alpha = 0.22f),
                            topLeft = Offset(0.8.dp.toPx(), 1.4.dp.toPx()),
                            size = size,
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                        )
                        drawRoundRect(
                            color = Color(0xFFDCD3C4),
                            topLeft = Offset(0.6.dp.toPx(), 0.9.dp.toPx()),
                            size = size,
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                        )
                    }
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xFFFFFDF9))
                    .padding(start = 3.dp, end = 3.dp, top = 3.dp, bottom = 5.5.dp),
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

        // 3. 顶部透明 PP 塑料插袋开口极克制 1px 半透明塑料折口高光唇线（彻底删除单格内硬边假白斜条）
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.56f),
                        Color.White.copy(alpha = 0.34f),
                        Color.Transparent,
                    ),
                ),
                start = Offset(4.dp.toPx(), 1.5.dp.toPx()),
                end = Offset(w - 4.dp.toPx(), 1.5.dp.toPx()),
                strokeWidth = 1f,
            )
        }
    }
}
