package com.lifecamera.app.ui.museum

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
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
 * 首页右上角纯图标 3D PBR 烘焙圆形实体按键（单卡 ↔ 4×4 实体活页相册切换）：
 * - 底层 100% 由离线 3D PBR 烘焙资产 `pbr_btn_circle_up` / `pbr_btn_circle_down` 驱动；
 * - 零 Canvas、零文字，纯几何微缩蚀刻图标 + 完整中文 TalkBack 无障碍朗读。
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
    val iconColor = Color(0xFF3A342C)
    val morphProgress by animateFloatAsState(
        targetValue = if (viewMode == HomeGalleryViewMode.ALBUM_GRID_4X4) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = 260f,
        ),
        label = "homeToggleIconMorph",
    )

    PbrCircleActionButton(
        onClick = onToggle,
        contentDescription = a11yLabel,
        size = 44.dp,
        modifier = modifier,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.graphicsLayer {
                rotationZ = morphProgress * 90f
                clip = false
            },
        ) {
            // 2×2 网格 1.5dp 纤细线性图标（与详情页图标线型完全统一）
            val gridAlpha = (1f - morphProgress * 1.45f).coerceIn(0f, 1f)
            if (gridAlpha > 0.01f) {
                Icon(
                    imageVector = MuseumVectorIcons.AlbumGrid2x2,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier
                        .size(19.dp)
                        .graphicsLayer {
                            val s = 1f - morphProgress * 0.25f
                            scaleX = s
                            scaleY = s
                            alpha = gridAlpha
                        },
                )
            }

            // 单张拍立得 1.5dp 纤细线性图标（反向微旋平滑显现）
            val cardAlpha = ((morphProgress - 0.30f) / 0.70f).coerceIn(0f, 1f)
            if (cardAlpha > 0.01f) {
                Icon(
                    imageVector = MuseumVectorIcons.SinglePolaroid,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier
                        .size(19.dp)
                        .graphicsLayer {
                            rotationZ = -90f
                            val s = 0.75f + morphProgress * 0.25f
                            scaleX = s
                            scaleY = s
                            alpha = cardAlpha
                        },
                )
            }
        }
    }
}

/**
 * 首页 4×4（每页严格 16 张）实体活页插袋相册视图（4 层离线 3D PBR 烘焙资产架构，零 Canvas、零文字）：
 * - 层 1（底层静止）：`pbr_album_hardcover_base` 暖燕麦编织亚麻硬壳精装底衬与右侧 3 层叠纸厚边；
 * - 层 2（中层可翻页 `HorizontalPager`）：围绕左侧活页环书脊（`TransformOrigin(0.06f, 0.5f)`）3D `rotationY` 翻转，
 *   由 `pbr_album_page_sheet` 棉麻纸页 + 16 枚 3:4 实体相片插袋 + `pbr_album_pp_sheen_overlay` +
 *   实时 AGSL 陀螺仪 PP 透明袋反光与书脊翻页动态折叠影构成；
 * - 层 3（顶层静止）：`pbr_album_chrome_rings` 3 组 3D 镜面镀铬双环活页铁丝恒定扣于左侧穿孔之上。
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
    heroSlotIndex: Int = -1,
    heroSlotAlpha: Float = 1f,
    nonTargetSlotReveal: Float = 1f,
    swayTriggerKey: Any = Unit,
) {
    var lastSettledPage by remember { mutableIntStateOf(pagerState.currentPage) }
    val ribbonSwayDeg = remember { Animatable(0f) }
    LaunchedEffect(pagerState.currentPage, swayTriggerKey) {
        val pageDelta = pagerState.currentPage - lastSettledPage
        if (pageDelta != 0) {
            lastSettledPage = pagerState.currentPage
            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.72f)
        }
        // 切换页面/视图时驱动右下丝绸书签带 ±2.5° 弹性阻尼微摆
        val swayImpulseDeg = if (pageDelta < 0) -2.5f else 2.5f
        ribbonSwayDeg.snapTo(swayImpulseDeg)
        ribbonSwayDeg.animateTo(
            targetValue = 0f,
            animationSpec = spring(
                dampingRatio = 0.42f,
                stiffness = 190f,
            ),
        )
    }

    val density = LocalDensity.current
    val ribbonSwallowtailShape = remember {
        GenericShape { size, _ ->
            moveTo(0f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height)
            lineTo(size.width * 0.5f, size.height * 0.76f)
            lineTo(0f, size.height)
            close()
        }
    }

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 7.dp, vertical = 8.dp),
    ) {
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
        val ringsW = pageW * (240f / 840f)

        Box(modifier = Modifier.size(width = bookW, height = bookH)) {
            // 层 1A：右下底边丝绸书签带（纯 Compose 零 Canvas，切换页面/视图时做 ±2.5° 弹簧阻尼微摆）
            val ribbonW = bookW * 0.047f
            val ribbonH = bookH * 0.052f
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = bookW * 0.695f, y = bookH * 0.926f)
                    .size(width = ribbonW, height = ribbonH)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        rotationZ = ribbonSwayDeg.value
                        clip = false
                    }
                    .shadow(
                        elevation = 2.dp,
                        shape = ribbonSwallowtailShape,
                        ambientColor = Color(0xFF483A2E).copy(alpha = 0.24f),
                        spotColor = Color(0xFF483A2E).copy(alpha = 0.28f),
                    )
                    .clip(ribbonSwallowtailShape)
                    .background(
                        Brush.horizontalGradient(
                            0.0f to Color(0xFFD8B9A8),
                            0.24f to Color(0xFFE7CFC2),
                            0.62f to Color(0xFFC7A492),
                            1.0f to Color(0xFFA6816E),
                        ),
                    ),
            ) {
                // 书签带根部从书页底缝伸出的微压暗接触影
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.20f)
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0xFF5C4A3E).copy(alpha = 0.34f),
                                1.0f to Color.Transparent,
                            ),
                        ),
                )
            }

            // 层 1B：静止精装亚麻布纹硬壳底衬 + 右侧叠纸厚边 + 摄影棚软影
            Image(
                painter = painterResource(id = R.drawable.pbr_album_hardcover_base),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )

            // 层 2：绕左侧活页环轴心 3D 翻页的 4×4 实体插袋纸页（对标 Popsa 真实 3D 透视翻页 + 动态折痕光影）
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = pageLeftDp, y = pageTopDp)
                    .size(width = pageW, height = pageH),
            ) { pageIndex ->
                val pageOffset = (pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction
                val absOffset = abs(pageOffset).coerceIn(0f, 1.5f)
                val turnAngleDeg = (-pageOffset * 42f).coerceIn(-56f, 56f)
                val pageScale = 1f - absOffset * 0.032f
                val curlShadowAlpha = (absOffset * 0.28f).coerceIn(0f, 0.34f)
                val creaseHighlightAlpha = (absOffset * 0.26f).coerceIn(0f, 0.26f)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0.055f, 0.5f)
                            rotationY = turnAngleDeg
                            scaleX = pageScale
                            scaleY = pageScale
                            cameraDistance = 20f * density.density
                            clip = false
                        },
                ) {
                    PhysicalAlbumPbrPage(
                        memories = memories,
                        pageIndex = pageIndex,
                        tactile = tactile,
                        tiltXProvider = tiltXProvider,
                        tiltYProvider = tiltYProvider,
                        enableDynamicLight = enableDynamicLight,
                        heroSlotIndex = heroSlotIndex,
                        heroSlotAlpha = heroSlotAlpha,
                        nonTargetSlotReveal = nonTargetSlotReveal,
                        onSelectExhibit = { record ->
                            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
                            onSelectExhibit(record)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )

                    if (curlShadowAlpha > 0.005f) {
                        // 翻页动态折痕高光与书脊柔影
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        0.0f to Color(0xFF3E352B).copy(alpha = curlShadowAlpha * 0.78f),
                                        0.16f to Color(0xFF3E352B).copy(alpha = curlShadowAlpha * 0.26f),
                                        0.38f to Color(0xFFFFFEFB).copy(alpha = creaseHighlightAlpha),
                                        0.72f to Color.Transparent,
                                    ),
                                ),
                        )
                    }
                }
            }

            // 层 3：顶层恒定静止的 3D 冷铬弧形双环活页铁丝（左移留出与第一列照片插袋的呼吸间隙）
            Image(
                painter = painterResource(id = R.drawable.pbr_album_chrome_rings),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = pageLeftDp - ringsW * 0.28f, y = pageTopDp)
                    .size(width = ringsW, height = pageH),
            )
        }
    }
}

@Composable
private fun PhysicalAlbumPbrPage(
    memories: List<MemoryRecord>,
    pageIndex: Int,
    tactile: TactileEngine,
    tiltXProvider: () -> Float,
    tiltYProvider: () -> Float,
    enableDynamicLight: Boolean,
    heroSlotIndex: Int,
    heroSlotAlpha: Float,
    nonTargetSlotReveal: Float,
    onSelectExhibit: (MemoryRecord) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridRect = PbrAssetLayoutSpec.ALBUM_GRID_RECT

    BoxWithConstraints(modifier = modifier) {
        val pageW = maxWidth
        val pageH = maxHeight
        val gridLeft = pageW * gridRect.left
        val gridTop = pageH * gridRect.top
        val gridW = pageW * gridRect.widthFraction
        val gridH = pageH * gridRect.heightFraction
        val gapX = pageW * PbrAssetLayoutSpec.ALBUM_GRID_GAP_X
        val gapY = pageH * PbrAssetLayoutSpec.ALBUM_GRID_GAP_Y

        // 1. 离线烘焙 4×4 档案纸页与 16 格压槽 + 穿孔
        Image(
            painter = painterResource(id = R.drawable.pbr_album_page_sheet),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )

        // 2. 16 枚 4×4 槽位精准嵌入实拍相片
        Column(
            verticalArrangement = Arrangement.spacedBy(gapY),
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = gridLeft, y = gridTop)
                .size(width = gridW, height = gridH),
        ) {
            for (row in 0 until HomeAlbumGridContract.ROWS) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(gapX),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    for (col in 0 until HomeAlbumGridContract.COLUMNS) {
                        val slotInPage = row * HomeAlbumGridContract.COLUMNS + col
                        val globalSlotIndex = pageIndex * HomeAlbumGridContract.PHOTOS_PER_PAGE + slotInPage
                        val record = memories.getOrNull(globalSlotIndex)
                        val isTargetHeroSlot = globalSlotIndex == heroSlotIndex
                        val slotAlpha = if (isTargetHeroSlot) heroSlotAlpha else nonTargetSlotReveal.coerceIn(0f, 1f)
                        val slotRevealScale = if (isTargetHeroSlot) 1f else (0.96f + 0.04f * nonTargetSlotReveal.coerceIn(0f, 1f))
                        // 仅在紧邻已填照片的下一个待填槽呈现极淡 `+` 凹印，其余更远空槽保持纯净半透明磨砂 PP 插袋
                        val isNextEmptySlot = record == null && globalSlotIndex == memories.size
                        AlbumPocketPhotoTile(
                            record = record,
                            globalSlotIndex = globalSlotIndex,
                            isNextEmptySlot = isNextEmptySlot,
                            tactile = tactile,
                            tileAlpha = slotAlpha,
                            revealScale = slotRevealScale,
                            onSelectExhibit = onSelectExhibit,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }
            }
        }

        // 3. 覆盖全页的透明 PP 膜柔和摄影棚窗影反光
        Image(
            painter = painterResource(id = R.drawable.pbr_album_pp_sheen_overlay),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )

        // 4. 实时 AGSL 陀螺仪 PP 透明袋动态掠射流光
        if (enableDynamicLight) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pbrGyroOpticsOverlay(
                        mode = PbrGyroOpticsShader.MODE_ALBUM_PP_SLEEVE,
                        tiltX = tiltXProvider(),
                        tiltY = tiltYProvider(),
                    ),
            )
        }
    }
}

@Composable
private fun AlbumPocketPhotoTile(
    record: MemoryRecord?,
    globalSlotIndex: Int,
    isNextEmptySlot: Boolean,
    tactile: TactileEngine,
    tileAlpha: Float,
    revealScale: Float,
    onSelectExhibit: (MemoryRecord) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.955f else 1f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "albumPocketPress",
    )

    if (record == null) {
        // 空 PVC 插袋：仅紧邻已填照片的下一个待填槽呈现极淡 `+` 凹印，其余更远空槽保持纯净磨砂 PP 插袋（零文字）
        val emptyShape = RoundedCornerShape(3.5.dp)
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .graphicsLayer {
                    val s = pressScale * revealScale
                    scaleX = s
                    scaleY = s
                    alpha = tileAlpha
                }
                .clip(emptyShape)
                .background(
                    if (isPressed) Color(0xFF7D7060).copy(alpha = 0.08f) else Color.Transparent,
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = { tactile.haptic(HapticCue.TICK) },
                ),
        ) {
            if (isNextEmptySlot) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(14.dp),
                ) {
                    // 横向压印微槽
                    Box(
                        modifier = Modifier
                            .size(width = 11.dp, height = 1.2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(Color(0xFF9E9283).copy(alpha = if (isPressed) 0.36f else 0.20f)),
                    )
                    // 纵向压印微槽
                    Box(
                        modifier = Modifier
                            .size(width = 1.2.dp, height = 11.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(Color(0xFF9E9283).copy(alpha = if (isPressed) 0.36f else 0.20f)),
                    )
                }
            }
        }
        return
    }

    val tileShape = RoundedCornerShape(3.5.dp)
    val a11yDesc = remember(globalSlotIndex, record.note) {
        if (record.note.isNotBlank()) {
            "第 ${globalSlotIndex + 1} 张照片：${record.note.take(20)}"
        } else {
            "第 ${globalSlotIndex + 1} 张照片"
        }
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                val s = pressScale * revealScale
                scaleX = s
                scaleY = s
                alpha = tileAlpha
            }
            .shadow(
                elevation = 2.dp,
                shape = tileShape,
                ambientColor = Color(0xFF5A4E40).copy(alpha = 0.22f),
                spotColor = Color(0xFF5A4E40).copy(alpha = 0.26f),
            )
            .clip(tileShape)
            .background(Color(0xFFFFFEFB))
            .padding(1.5.dp)
            .clip(RoundedCornerShape(2.dp))
            .semantics(mergeDescendants = true) {
                contentDescription = a11yDesc
                role = Role.Button
                onClick(label = "查看照片详情") {
                    onSelectExhibit(record)
                    true
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onSelectExhibit(record) },
            ),
    ) {
        val request = remember(record.photoPath) {
            ImageRequest.Builder(context)
                .data(File(record.photoPath))
                .size(280)
                .precision(Precision.INEXACT)
                .crossfade(false)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
