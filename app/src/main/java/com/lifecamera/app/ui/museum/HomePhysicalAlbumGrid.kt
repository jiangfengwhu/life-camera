package com.lifecamera.app.ui.museum

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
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
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import java.io.File
import kotlin.math.abs

/**
 * 1:1 复刻 `popsa_07_3d_page_turn.jpg` 的 3D 立体精装画册跨页网格组件（零 Canvas、零活页环、零 `+` 号矩阵）：
 * - 底层由离线 3D PBR 烘焙 `pbr_photobook_spread_base` 承载厚实硬壳封面边沿、多层叠纸厚度与柔和摄影棚阴影；
 * - 中层通过 `HorizontalPager` 展示每页 2×2（每跨页 8 张）极简杂志留白网格，空槽保持纯净纯白画册纸面；
 * - 翻页时沿中轴书脊执行真实 3D `rotationY` 卷曲翻转，配备折页高光带、背面纸面与投射在下一页上的动态软阴影；
 * - 顶层叠加 `pbr_photobook_spine_overlay` 呈现装订书脊凹槽阴影与左右页微拱纸张高光；
 * - 拍照或导入新照片落入对应槽位时，原地零视差播放 `PhotoDissolveRebuildShader` 像素针瀑布显影动效。
 */
@Composable
internal fun HomePhysicalAlbumGrid(
    memories: List<MemoryRecord>,
    pagerState: PagerState,
    coverTheme: PhotobookCoverTheme,
    tactile: TactileEngine,
    tiltXProvider: () -> Float,
    tiltYProvider: () -> Float,
    enableDynamicLight: Boolean,
    onSelectExhibit: (MemoryRecord) -> Unit,
    onEmptyBookTap: () -> Unit,
    modifier: Modifier = Modifier,
    developingRecordId: String? = null,
    developingPhotoIds: List<String> = emptyList(),
    developProgressProvider: () -> Float = { 1f },
    developProgressForId: ((String) -> Float)? = null,
    timeSecondsProvider: () -> Float = { 0f },
    enablePixelDevelop: Boolean = true,
) {
    var lastSettledPage by remember { mutableIntStateOf(pagerState.currentPage) }
    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != lastSettledPage) {
            lastSettledPage = pagerState.currentPage
            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.72f)
        }
    }

    val density = LocalDensity.current
    val animatedClothColor by animateColorAsState(
        targetValue = coverTheme.coverClothColor,
        animationSpec = tween(durationMillis = 320),
        label = "photobookClothColor",
    )
    val animatedRimColor by animateColorAsState(
        targetValue = coverTheme.coverRimTint,
        animationSpec = tween(durationMillis = 320),
        label = "photobookRimColor",
    )

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { clip = false },
    ) {
        val spreadAspect = PbrAssetLayoutSpec.PHOTOBOOK_SPREAD_ASPECT_RATIO
        val availW = maxWidth
        val availH = maxHeight
        // 放大 3D 画册约 22–25%，使硬壳封面左右距屏幕边距收敛至 12–14dp，占据约 35–38% 屏高
        val targetW = availW * 1.095f
        val bookW = if (targetW / spreadAspect <= availH) targetW else availH * spreadAspect
        val bookH = bookW / spreadAspect

        val spreadRect = PbrAssetLayoutSpec.PHOTOBOOK_SPREAD_RECT
        val spreadLeftDp = bookW * spreadRect.left
        val spreadTopDp = bookH * spreadRect.top
        val spreadW = bookW * spreadRect.widthFraction
        val spreadH = bookH * spreadRect.heightFraction

        // 整本 3D 精装画册微微立体倾斜 + 陀螺仪轻柔光影微倾
        Box(
            modifier = Modifier
                .size(width = bookW, height = bookH)
                .graphicsLayer {
                    val gyroX = if (enableDynamicLight) tiltXProvider().coerceIn(-1f, 1f) else 0f
                    val gyroY = if (enableDynamicLight) tiltYProvider().coerceIn(-1f, 1f) else 0f
                    rotationX = HomeAlbumGridContract.BOOK_REST_ROTATION_X_DEG - gyroY * 2.8f
                    rotationY = gyroX * 3.6f
                    rotationZ = gyroX * 0.6f
                    cameraDistance = 18f * density.density
                    clip = false
                },
        ) {
            // 层 1：离线 3D PBR 烘焙精装硬壳底衬 + 多层叠纸厚度 + 摄影棚双层软影 + 编织书头布
            Image(
                painter = painterResource(id = R.drawable.pbr_photobook_spread_base),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )

            // 层 1.5：4 套高对比布面硬壳外沿（清晰外露约 5–6dp 硬壳布面与压边，平滑过渡颜色）
            val coverOverhangShape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = bookW * 0.064f, y = bookH * 0.076f)
                    .size(width = bookW * 0.872f, height = bookH * 0.812f)
                    .clip(coverOverhangShape)
                    .background(
                        if (coverTheme == PhotobookCoverTheme.PEARL_LINEN) {
                            Color.Transparent
                        } else {
                            animatedClothColor
                        },
                    )
                    .border(
                        width = 1.dp,
                        color = animatedRimColor.copy(alpha = 0.72f),
                        shape = coverOverhangShape,
                    ),
            )

            // 层 2：中轴书脊 3D 卷曲翻页画册跨页（每页 2×2，跨页 8 张）
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = spreadLeftDp, y = spreadTopDp)
                    .size(width = spreadW, height = spreadH)
                    .clip(RoundedCornerShape(4.dp)),
            ) { spreadIndex ->
                val pageOffset = (pagerState.currentPage - spreadIndex) + pagerState.currentPageOffsetFraction
                val turnTransform = HomeAlbumGridContract.computeSpreadPageTurnTransform(pageOffset)
                val absOffset = abs(pageOffset).coerceIn(0f, 1f)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(coverTheme.pagePaperColor)
                        .graphicsLayer {
                            scaleX = turnTransform.spreadScale
                            scaleY = turnTransform.spreadScale
                            clip = false
                        },
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        // 左半页：向左翻页时绕右侧中轴书脊 3D 卷曲，向右翻页时保持稳定承接阴影
                        val leftLeafAngle = if (pageOffset < 0f) {
                            (-pageOffset * 58f).coerceIn(0f, 72f)
                        } else {
                            (-pageOffset * 18f).coerceIn(-22f, 0f)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    transformOrigin = TransformOrigin(1f, 0.5f)
                                    rotationY = leftLeafAngle
                                    cameraDistance = 18f * density.density
                                    clip = false
                                },
                        ) {
                            PhotobookHalfPageGrid(
                                memories = memories,
                                spreadIndex = spreadIndex,
                                isRightPage = false,
                                coverTheme = coverTheme,
                                tactile = tactile,
                                developingRecordId = developingRecordId,
                                developingPhotoIds = developingPhotoIds,
                                developProgressProvider = developProgressProvider,
                                developProgressForId = developProgressForId,
                                timeSecondsProvider = timeSecondsProvider,
                                enablePixelDevelop = enablePixelDevelop,
                                onSelectExhibit = onSelectExhibit,
                                onEmptyBookTap = onEmptyBookTap,
                                modifier = Modifier.fillMaxSize(),
                            )
                            // 左页翻动动态纸面折脊高光与投射软阴影
                            if (absOffset > 0.01f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.horizontalGradient(
                                                0.0f to Color.Transparent,
                                                0.52f to Color(0xFFFFFFFF).copy(alpha = turnTransform.creaseHighlightAlpha * 0.85f),
                                                0.82f to Color(0xFF423C56).copy(alpha = turnTransform.castShadowAlpha * 0.45f),
                                                1.0f to Color(0xFF352F47).copy(alpha = turnTransform.castShadowAlpha * 0.90f),
                                            ),
                                        ),
                                )
                            }
                        }

                        // 右半页：向右翻页时绕左侧中轴书脊 3D 卷曲翻起，展现真实翻书立体层次
                        val rightLeafAngle = if (pageOffset > 0f) {
                            (-pageOffset * 58f).coerceIn(-72f, 0f)
                        } else {
                            (-pageOffset * 18f).coerceIn(0f, 22f)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                    rotationY = rightLeafAngle
                                    cameraDistance = 18f * density.density
                                    clip = false
                                },
                        ) {
                            PhotobookHalfPageGrid(
                                memories = memories,
                                spreadIndex = spreadIndex,
                                isRightPage = true,
                                coverTheme = coverTheme,
                                tactile = tactile,
                                developingRecordId = developingRecordId,
                                developingPhotoIds = developingPhotoIds,
                                developProgressProvider = developProgressProvider,
                                developProgressForId = developProgressForId,
                                timeSecondsProvider = timeSecondsProvider,
                                enablePixelDevelop = enablePixelDevelop,
                                onSelectExhibit = onSelectExhibit,
                                onEmptyBookTap = onEmptyBookTap,
                                modifier = Modifier.fillMaxSize(),
                            )
                            // 右页翻动动态折页脊高光带与书脊软影
                            if (absOffset > 0.01f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.horizontalGradient(
                                                0.0f to Color(0xFF352F47).copy(alpha = turnTransform.castShadowAlpha * 0.90f),
                                                0.18f to Color(0xFF423C56).copy(alpha = turnTransform.castShadowAlpha * 0.45f),
                                                0.48f to Color(0xFFFFFFFF).copy(alpha = turnTransform.creaseHighlightAlpha * 0.85f),
                                                1.0f to Color.Transparent,
                                            ),
                                        ),
                                )
                            }
                        }
                    }
                }
            }

            // 层 3：离线 3D PBR 烘焙中轴书脊凹槽软影与左右页微拱纸张高光（始终覆盖跨页中缝与照片之上）
            Image(
                painter = painterResource(id = R.drawable.pbr_photobook_spine_overlay),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * 画册单半页（左页或右页）的 2×2 极简杂志留白照片网格：
 * - 宽敞暖白外页边距 + 窄白缝（`5.dp`）；
 * - 空槽保持零文字、零 Logo、零 `+` 号，仅呈现极淡 `0.5.dp` 暖灰微凹相框压印。
 */
@Composable
private fun PhotobookHalfPageGrid(
    memories: List<MemoryRecord>,
    spreadIndex: Int,
    isRightPage: Boolean,
    coverTheme: PhotobookCoverTheme,
    tactile: TactileEngine,
    developingRecordId: String?,
    developingPhotoIds: List<String>,
    developProgressProvider: () -> Float,
    developProgressForId: ((String) -> Float)?,
    timeSecondsProvider: () -> Float,
    enablePixelDevelop: Boolean,
    onSelectExhibit: (MemoryRecord) -> Unit,
    onEmptyBookTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val slots = remember(memories, spreadIndex, isRightPage) {
        HomeAlbumGridContract.buildHalfPageSlots(
            memories = memories,
            spreadIndex = spreadIndex,
            isRightPage = isRightPage,
        )
    }

    // 宽敞的画册外页边距（靠近中央书脊一侧稍宽以避让书脊折痕阴影）
    val startPad = if (isRightPage) 14.dp else 11.dp
    val endPad = if (isRightPage) 11.dp else 14.dp

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .background(coverTheme.pagePaperColor)
            .then(
                if (memories.isEmpty()) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.68f)
                            onEmptyBookTap()
                        },
                    )
                } else {
                    Modifier
                },
            )
            .padding(
                start = startPad,
                end = endPad,
                top = 13.dp,
                bottom = 13.dp,
            ),
    ) {
        for (row in 0 until HomeAlbumGridContract.ROWS_PER_PAGE) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                for (col in 0 until HomeAlbumGridContract.COLUMNS_PER_PAGE) {
                    val slotIdx = row * HomeAlbumGridContract.COLUMNS_PER_PAGE + col
                    val record = slots.getOrNull(slotIdx)
                    val globalIndex = spreadIndex * HomeAlbumGridContract.PHOTOS_PER_SPREAD +
                        (if (isRightPage) HomeAlbumGridContract.PHOTOS_PER_PAGE else 0) +
                        slotIdx
                    val isTileDeveloping = record != null &&
                        enablePixelDevelop &&
                        (developingRecordId == record.id || record.id in developingPhotoIds)
                    PhotobookPhotoTile(
                        record = record,
                        globalIndex = globalIndex,
                        isDeveloping = isTileDeveloping,
                        developProgressProvider = {
                            if (record != null && developProgressForId != null) {
                                developProgressForId(record.id)
                            } else {
                                developProgressProvider()
                            }
                        },
                        timeSecondsProvider = timeSecondsProvider,
                        onSelectExhibit = { selected ->
                            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
                            onSelectExhibit(selected)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}

/**
 * 画册网格单格照片（零视差暖纸底像素针瀑布显影硬契约）：
 * - 空槽保持极淡 `0.5.dp` 暖灰微凹相框压印（零文字、零 Logo、零 `+` 号）；
 * - 显影中与显影完毕 100% 复用同一 `AsyncImage`、同一 `ImageRequest` 解码尺寸、同一 `ContentScale.Crop`、
 *   同一容器尺寸与 `RoundedCornerShape(2.dp)` 裁切；
 * - 仅在 `isDeveloping` 时挂载 `PhotoDissolveRebuildShader`（开启暖纸显影模式 `#F4F1EA`）。
 */
@Composable
private fun PhotobookPhotoTile(
    record: MemoryRecord?,
    globalIndex: Int,
    isDeveloping: Boolean,
    developProgressProvider: () -> Float,
    timeSecondsProvider: () -> Float,
    onSelectExhibit: (MemoryRecord) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tileShape = RoundedCornerShape(2.dp)
    if (record == null) {
        // 空槽保持零文字/零加号，仅呈现极淡 0.5.dp 暖灰微凹相框压印
        Box(
            modifier = modifier
                .clip(tileShape)
                .border(
                    width = 0.5.dp,
                    color = Color(0xFFC8BFB2).copy(alpha = 0.26f),
                    shape = tileShape,
                ),
        )
        return
    }

    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "photobookTilePress",
    )

    val dissolveShader = remember(isDeveloping) {
        if (isDeveloping) PhotoDissolveRebuildShader.createRuntimeShaderOrNull() else null
    }
    val a11yDesc = remember(globalIndex, record.note) {
        if (record.note.isNotBlank()) {
            "第 ${globalIndex + 1} 张照片：${record.note.take(20)}"
        } else {
            "第 ${globalIndex + 1} 张照片"
        }
    }

    // 显影态与静止态严格共享完全一致的 ImageRequest、ContentScale.Crop、圆角裁切与坐标系
    val request = remember(record.photoPath) {
        ImageRequest.Builder(context)
            .data(File(record.photoPath))
            .size(480)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(tileShape)
            .clipToBounds()
            .background(Color(0xFFF4F1EA))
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
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (isDeveloping && dissolveShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val progress = developProgressProvider().coerceIn(0f, 1f)
                        renderEffect = PhotoDissolveRebuildShader
                            .createRenderEffectOrNull(
                                shader = dissolveShader,
                                width = size.width,
                                height = size.height,
                                timeSeconds = timeSecondsProvider(),
                                progress = progress,
                                warmPaperMode = true,
                            )
                            ?.asComposeRenderEffect()
                    } else {
                        renderEffect = null
                    }
                },
        )
    }
}
