package com.lifecamera.app.ui.museum

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.shaders.MuseumSpotlightShader
import com.lifecamera.app.shaders.OpticalLensTransitionShader
import com.lifecamera.app.shaders.museumSpotlightBackground
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 沉浸式艺术博物馆展厅主空间（全 App 零底部导航栏）：
 * - 背景：AGSL `MuseumSpotlightShader` 手工石灰泥展墙 + 挂画轨 + 护墙板 + 顶置体积锥形射灯 + 漂浮微尘 + 陀螺仪微视差
 * - 顶部栏区：
 *   - 顶部居中：极简「下拉拍一张～」拉手，支持点击或向下拖拽唤起上半屏朱红 Pico Cam
 *   - 左上：「人生相机」标识与清爽状态副标
 *   - 右上：1 枚奶白亚克力徽章胶囊（仅显示已收集数）进入我的徽章 + 1 枚极简设置图标进入设置
 * - 中央展品区：6 层 3D 实体装裱画框 + 黄铜展品铭牌
 * - 光学切展转场：左右滑动或边缘轻触通过 AGSL `OpticalLensTransitionShader`（径向桶形畸变 + RGB 色散 + 浅景深虚化 + 8 叶片八角光圈收拢/展开）切换展品
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MuseumGalleryScreen(
    memories: List<MemoryRecord>,
    catalogById: Map<String, MomentDefinition>,
    unlockedBadgeCount: Int,
    currentIndex: Int,
    onCurrentIndexChange: (Int) -> Unit,
    dimAmount: Float,
    tactile: TactileEngine,
    tiltX: Float,
    tiltY: Float,
    onOpenRelicBox: () -> Unit,
    onOpenWatch: () -> Unit,
    onSelectExhibit: (MemoryRecord) -> Unit,
    onTriggerPullDownCamera: () -> Unit,
    onPullDownDragDelta: (deltaPx: Float) -> Unit,
    onPullDownDragEnd: (velocityY: Float) -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    onBrassBadgeAnchorChanged: (Offset) -> Unit = {},
    brassBadgePulseNonce: Int = 0,
) {
    val scope = rememberCoroutineScope()

    // 连续时间轴驱动体积射灯空气浮尘微粒
    var timeSeconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val startNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                timeSeconds = ((now - startNanos) / 1_000_000_000.0).toFloat()
            }
        }
    }

    val safeIndex = if (memories.isEmpty()) 0 else currentIndex.coerceIn(0, memories.lastIndex)
    val currentRecord = memories.getOrNull(safeIndex)
    val currentMoment = currentRecord?.badgeId?.let { catalogById[it] }

    // 依据展品氛围色偏好或序号轮换 3 种日韩画廊画框与卡纸材质
    val defaultFrameStyle = remember(currentRecord?.id, safeIndex) {
        if (currentRecord == null) {
            MuseumFrameStyle.WALNUT
        } else {
            val styles = MuseumFrameStyle.entries
            styles[safeIndex % styles.size]
        }
    }
    val resolvedMatTheme = remember(currentRecord?.matTheme, defaultFrameStyle) {
        if (currentRecord == null) {
            ExhibitMatTheme.CREAM_OAK
        } else {
            ExhibitMatTheme.resolve(currentRecord.matTheme, defaultFrameStyle)
        }
    }
    val frameStyle = resolvedMatTheme.frameStyle

    // AGSL 光学镜头切展转场状态
    val lensShader = remember { OpticalLensTransitionShader.createRuntimeShader() }
    val lensProgress = remember { Animatable(0f) }
    val singleOverscrollX = remember { Animatable(0f) }
    var lensDirection by remember { mutableFloatStateOf(1f) }
    var isTransitioning by remember { mutableStateOf(false) }

    val lensCloseEasing = remember { CubicBezierEasing(0.32f, 0.0f, 0.67f, 0.0f) }
    val lensOpenEasing = remember { CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f) }

    fun triggerOpticalSwitch(step: Int) {
        if (isTransitioning) return
        if (memories.size <= 1) {
            // 单张或空展厅态：克制光学微弹性反馈
            scope.launch {
                tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.35f)
                singleOverscrollX.animateTo(
                    targetValue = if (step > 0) -18f else 18f,
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = 900f),
                )
                singleOverscrollX.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.58f, stiffness = 420f),
                )
            }
            return
        }

        val count = memories.size
        val nextIndex = ((safeIndex + step) % count + count) % count
        lensDirection = if (step > 0) 1f else -1f
        isTransitioning = true
        scope.launch {
            // 前半程（0f -> 0.5f）：桶形畸变 + 横向 RGB 色散 + 浅景深拉焦 + 8 叶片八角光圈收拢
            lensProgress.snapTo(0f)
            lensProgress.animateTo(
                targetValue = 0.5f,
                animationSpec = tween(durationMillis = 210, easing = lensCloseEasing),
            )
            // 过零点（0.5f）：机械咔哒触感反馈 + 切换当前展品索引
            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.85f)
            onCurrentIndexChange(nextIndex)
            // 后半程（0.5f -> 1.0f）：八角光圈物理展开 + 焦点锐利合焦归位
            lensProgress.animateTo(
                targetValue = 1.0f,
                animationSpec = tween(durationMillis = 260, easing = lensOpenEasing),
            )
            lensProgress.snapTo(0f)
            isTransitioning = false
        }
    }

    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val railBelowHeaderOffsetPx = with(density) { 12.dp.toPx() }
    var rootHeightPx by remember { mutableFloatStateOf(1f) }
    var rootOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var headerBottomInRoot by remember { mutableFloatStateOf(0f) }
    var frameLeftInRoot by remember { mutableFloatStateOf(0f) }
    var frameTopInRoot by remember { mutableFloatStateOf(0f) }
    var frameWidthPx by remember { mutableFloatStateOf(0f) }

    val statusBarFraction = (statusBarTopPx / rootHeightPx.coerceAtLeast(1f)).coerceIn(0f, 0.25f)
    val pictureRailBaseFraction = MuseumSpotlightShader.computePictureRailFraction(
        headerBottomPx = headerBottomInRoot - rootOriginInRoot.y,
        frameTopPx = frameTopInRoot - rootOriginInRoot.y,
        rootHeightPx = rootHeightPx,
        offsetBelowHeaderPx = railBelowHeaderOffsetPx,
        fallbackStatusBarFraction = statusBarFraction,
    )
    val railYFraction = pictureRailBaseFraction + tiltY * 0.004f

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                rootHeightPx = coords.size.height.toFloat().coerceAtLeast(1f)
                rootOriginInRoot = coords.positionInRoot()
            }
            .museumSpotlightBackground(
                timeSeconds = timeSeconds,
                tiltX = tiltX,
                tiltY = tiltY,
                dimAmount = dimAmount,
                statusBarFraction = statusBarFraction,
                pictureRailFraction = pictureRailBaseFraction,
            )
            // 展墙任意空白区双向拖拽实时跟手拉出/推回上半屏朱红 Pico Cam，并接入松手速度决策
            .pointerInput(Unit) {
                val velocityTracker = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = { velocityTracker.resetTracking() },
                    onVerticalDrag = { change, dragAmount ->
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        onPullDownDragDelta(dragAmount)
                    },
                    onDragEnd = {
                        val vy = velocityTracker.calculateVelocity().y
                        onPullDownDragEnd(vy)
                    },
                    onDragCancel = { onPullDownDragEnd(0f) },
                )
            },
    ) {
        // 顶部挂画轨垂落至画框上缘的两条极细哑金/深灰双钢丝挂绳（增强博物馆真实空间纵深）
        if (frameWidthPx > 1f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val railY = railYFraction * size.height
                val frameTopY = (frameTopInRoot - rootOriginInRoot.y).coerceAtLeast(railY)
                if (frameTopY > railY + 4f) {
                    val shiftX = singleOverscrollX.value
                    val leftWireX = (frameLeftInRoot - rootOriginInRoot.x) + frameWidthPx * 0.22f + shiftX
                    val rightWireX = (frameLeftInRoot - rootOriginInRoot.x) + frameWidthPx * 0.78f + shiftX
                    val wireWidth = 0.85.dp.toPx()
                    val wireShadowShift = (-tiltX * 3.5f + 1.8f).dp.toPx()

                    for (wx in listOf(leftWireX, rightWireX)) {
                        // 极细拉丝银灰钢丝投射于日光白墙的微弱细影
                        drawLine(
                            color = Color(0xFF282A2E).copy(alpha = 0.08f),
                            start = Offset(wx + wireShadowShift, railY),
                            end = Offset(wx + wireShadowShift, frameTopY),
                            strokeWidth = wireWidth * 1.1f,
                        )
                        // 极细雾银画廊钢丝本体
                        drawLine(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFFA8A59E).copy(alpha = 0.55f),
                                    Color(0xFFC5C1B8).copy(alpha = 0.48f),
                                    Color(0xFF918E87).copy(alpha = 0.58f),
                                ),
                                startY = railY,
                                endY = frameTopY,
                            ),
                            start = Offset(wx, railY),
                            end = Offset(wx, frameTopY),
                            strokeWidth = wireWidth,
                        )
                        // 挂画轨现代雾银小挂钩（扣于轨道上方，轻盈精致）
                        val hookW = 5.2.dp.toPx()
                        val hookH = 4.0.dp.toPx()
                        drawRoundRect(
                            color = Color(0xFF282A2E).copy(alpha = 0.14f),
                            topLeft = Offset(wx - hookW * 0.5f + 0.5.dp.toPx(), railY - hookH * 0.42f + 0.9.dp.toPx()),
                            size = androidx.compose.ui.geometry.Size(hookW, hookH),
                            cornerRadius = CornerRadius(1.6.dp.toPx(), 1.6.dp.toPx()),
                        )
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFFF6F4EF),
                                    Color(0xFFDCD8CE),
                                    Color(0xFFB5B0A5),
                                ),
                                startY = railY - hookH * 0.5f,
                                endY = railY + hookH * 0.5f,
                            ),
                            topLeft = Offset(wx - hookW * 0.5f, railY - hookH * 0.5f),
                            size = androidx.compose.ui.geometry.Size(hookW, hookH),
                            cornerRadius = CornerRadius(1.6.dp.toPx(), 1.6.dp.toPx()),
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.85f),
                            radius = 0.95.dp.toPx(),
                            center = Offset(wx, railY - 0.5.dp.toPx()),
                        )
                    }
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // 1. 顶部居中拉丝黄铜/哑光黑「下拉拉手（Pull Handle）」与轻柔提示
            MuseumTopPullHandle(
                onClick = onTriggerPullDownCamera,
                modifier = Modifier.padding(top = 6.dp),
            )

            // 2. 博物馆展墙策展铭牌顶栏（左上馆藏标识 + 右上拉丝黄铜徽章铭牌 & 极简策展印章设置）
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        headerBottomInRoot = coords.boundsInRoot().bottom
                    }
                    .padding(horizontal = 22.dp, vertical = 6.dp),
            ) {
                Column {
                    Text(
                        text = "人生相机",
                        color = Color(0xFF1C1C1E),
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        letterSpacing = 0.8.sp,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val gallerySubLabel = if (memories.isEmpty()) {
                        "今天还没拍照哦 ✨"
                    } else {
                        val idxStr = (safeIndex + 1).toString().padStart(2, '0')
                        "NO.$idxStr · 35MM"
                    }
                    Text(
                        text = gallerySubLabel,
                        color = Color(0xFF88857E),
                        fontFamily = if (memories.isEmpty()) FontFamily.SansSerif else LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = if (memories.isEmpty()) 11.sp else 10.sp,
                        letterSpacing = if (memories.isEmpty()) 0.35.sp else 0.9.sp,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // 右上角：现代画廊奶白亚克力徽章胶囊（仅显示已收集数，并回传真实根坐标供仪式飞入）
                    MuseumHeaderBrassBadgePill(
                        unlockedCount = unlockedBadgeCount,
                        pulseNonce = brassBadgePulseNonce,
                        onClick = onOpenRelicBox,
                        modifier = Modifier.onGloballyPositioned { coords ->
                            onBrassBadgeAnchorChanged(coords.boundsInRoot().center)
                        },
                    )

                    // 右上角：极简现代画廊设置按钮
                    MuseumCuratorSealButton(
                        onClick = onOpenWatch,
                    )
                }
            }

            // 3. 展厅中央主角区（6 层 3D 立体画框 + 黄铜铭牌 + 光学镜头切展转场）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = 26.dp)
                    .pointerInput(memories.size, safeIndex, isTransitioning) {
                        var totalDragX = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalDragX = 0f },
                            onHorizontalDrag = { _, dragAmount ->
                                totalDragX += dragAmount
                                if (memories.size <= 1) {
                                    // 单张或空展厅：极克制光学微弹性阻尼偏移
                                    val damped = (totalDragX * 0.14f).coerceIn(-22f, 22f)
                                    scope.launch { singleOverscrollX.snapTo(damped) }
                                }
                            },
                            onDragEnd = {
                                if (memories.size <= 1) {
                                    scope.launch {
                                        singleOverscrollX.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = 460f,
                                            ),
                                        )
                                    }
                                } else if (abs(totalDragX) > 48f) {
                                    triggerOpticalSwitch(if (totalDragX < 0f) 1 else -1)
                                }
                                totalDragX = 0f
                            },
                            onDragCancel = {
                                totalDragX = 0f
                                scope.launch {
                                    singleOverscrollX.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 460f))
                                }
                            },
                        )
                    },
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            // 挂载 AGSL OpticalLensTransitionShader（含单张微弹性极轻光学微颤）
                            val activeProgress = lensProgress.value
                            val overscrollFraction = (abs(singleOverscrollX.value) / 22f).coerceIn(0f, 1f)
                            val effectiveProgress = if (activeProgress > 0.001f) {
                                activeProgress
                            } else if (overscrollFraction > 0.02f) {
                                overscrollFraction * 0.08f
                            } else {
                                0f
                            }
                            translationX = singleOverscrollX.value
                            renderEffect = if (effectiveProgress > 0.001f && size.width > 1f && size.height > 1f) {
                                OpticalLensTransitionShader.createRenderEffect(
                                    shader = lensShader,
                                    width = size.width,
                                    height = size.height,
                                    progress = effectiveProgress,
                                    direction = if (activeProgress > 0.001f) {
                                        lensDirection
                                    } else if (singleOverscrollX.value >= 0f) {
                                        -1f
                                    } else {
                                        1f
                                    },
                                ).asComposeRenderEffect()
                            } else {
                                null
                            }
                        },
                ) {
                    MuseumArtworkFrame(
                        record = currentRecord,
                        frameStyle = frameStyle,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        onEmptyFrameClick = onTriggerPullDownCamera,
                        matTintColor = if (currentRecord != null) resolvedMatTheme.matTint else null,
                        matWarmth = if (currentRecord != null) resolvedMatTheme.matWarmth else 0.06f,
                        onArtworkClick = onSelectExhibit,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        modifier = Modifier.onGloballyPositioned { coords ->
                            val b = coords.boundsInRoot()
                            frameLeftInRoot = b.left
                            frameTopInRoot = b.top
                            frameWidthPx = b.width
                        },
                    )

                    Spacer(modifier = Modifier.height(22.dp))

                    MuseumBrassPlaque(
                        record = currentRecord,
                        moment = currentMoment,
                        tiltX = tiltX,
                        tiltY = tiltY,
                    )
                }

                // 左右边缘独立轻触切展热区（位于画框外缘上层，避免被画框点击手势拦截）
                if (memories.size > 1) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(48.dp)
                            .fillMaxHeight()
                            .pointerInput(memories.size, safeIndex, isTransitioning) {
                                detectTapGestures {
                                    if (!isTransitioning) triggerOpticalSwitch(-1)
                                }
                            },
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(48.dp)
                            .fillMaxHeight()
                            .pointerInput(memories.size, safeIndex, isTransitioning) {
                                detectTapGestures {
                                    if (!isTransitioning) triggerOpticalSwitch(1)
                                }
                            },
                    )
                }
            }

            // 4. 底部护墙板上方极克制的拉丝黄铜微点页码游标（仅在馆藏 > 1 时显现，零底栏纯粹感）
            if (memories.size > 1) {
                MuseumBrassDotPagination(
                    totalCount = memories.size,
                    currentIndex = safeIndex,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
        }
    }
}

/**
 * 底部日韩清爽轻量页码圆点 + 胶片序号胶囊条（仅多张照片时显现，零底栏纯粹感）：
 * - 轻透奶白亚克力小胶囊 + 等宽胶片编号 `NO.01` + 多巴胺电光橘高亮弹性胶囊圆点
 */
@Composable
private fun MuseumBrassDotPagination(
    totalCount: Int,
    currentIndex: Int,
    modifier: Modifier = Modifier,
) {
    val maxVisibleDots = 7
    val visibleRange = if (totalCount <= maxVisibleDots) {
        0 until totalCount
    } else {
        val half = maxVisibleDots / 2
        val start = (currentIndex - half).coerceIn(0, totalCount - maxVisibleDots)
        start until (start + maxVisibleDots)
    }
    val filmNumber = (currentIndex + 1).toString().padStart(2, '0')
    val pillShape = RoundedCornerShape(999.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .clip(pillShape)
            .drawBehind {
                val r = size.height * 0.5f
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFFFFF).copy(alpha = 0.92f),
                            Color(0xFFFAF8F4).copy(alpha = 0.88f),
                        ),
                    ),
                    cornerRadius = CornerRadius(r, r),
                )
                drawRoundRect(
                    color = Color(0xFFE5DFD4).copy(alpha = 0.90f),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 0.9.dp.toPx()),
                )
            }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = "NO.$filmNumber",
            color = Color(0xFF6E6C66),
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 9.5.sp,
            letterSpacing = 0.7.sp,
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            for (i in visibleRange) {
                val isActive = i == currentIndex
                val dotWidth by animateDpAsState(
                    targetValue = if (isActive) 16.dp else 5.dp,
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = 520f),
                    label = "gallery_dot_width_$i",
                )
                Canvas(
                    modifier = Modifier.size(
                        width = dotWidth,
                        height = 5.dp,
                    ),
                ) {
                    if (isActive) {
                        val r = size.height * 0.5f
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFFFF6B3D),
                                    Color(0xFFFF8C5A),
                                ),
                            ),
                            cornerRadius = CornerRadius(r, r),
                        )
                    } else {
                        drawCircle(
                            color = Color(0xFFC8C4BC).copy(alpha = 0.72f),
                            radius = size.minDimension * 0.46f,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 现代画廊顶部居中极简「下拉拉手（Pull Handle）」与轻柔提示。
 */
@Composable
private fun MuseumTopPullHandle(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                detectTapGestures { onClick() }
            }
            .padding(horizontal = 24.dp, vertical = 5.dp),
    ) {
        // 极简现代雾银下拉横条
        Canvas(modifier = Modifier.size(width = 40.dp, height = 4.dp)) {
            val r = size.height * 0.5f
            drawRoundRect(
                color = Color(0xFFC8C5BE),
                cornerRadius = CornerRadius(r, r),
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "下拉拍一张～",
                color = Color(0xFF8C8A84),
                fontSize = 10.sp,
                letterSpacing = 0.6.sp,
            )
            Canvas(modifier = Modifier.size(width = 7.dp, height = 4.5.dp)) {
                val p = Path().apply {
                    moveTo(0.8.dp.toPx(), 1.dp.toPx())
                    lineTo(size.width * 0.5f, size.height - 1.dp.toPx())
                    lineTo(size.width - 0.8.dp.toPx(), 1.dp.toPx())
                }
                drawPath(
                    path = p,
                    color = Color(0xFFFF6B3D),
                    style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

/**
 * 顶部展墙右上角：清爽奶白亚克力徽章胶囊（仅显示已收集数 + 轻快按压微弹跳与星星旋转反馈）。
 */
@Composable
private fun MuseumHeaderBrassBadgePill(
    unlockedCount: Int,
    pulseNonce: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(999.dp)
    val scope = rememberCoroutineScope()
    val pulseScale = remember { Animatable(1f) }
    val pressScale = remember { Animatable(1f) }
    val starSpin = remember { Animatable(0f) }
    val pulseGlow = remember { Animatable(0f) }

    // 仪式徽章飞入到达徽章胶囊瞬间触发一次微弹跳与柔光脉冲
    LaunchedEffect(pulseNonce) {
        if (pulseNonce > 0) {
            launch {
                pulseScale.animateTo(1.18f, spring(dampingRatio = 0.45f, stiffness = 920f))
                pulseScale.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = 420f))
            }
            launch {
                starSpin.animateTo(starSpin.value + 90f, spring(dampingRatio = 0.52f, stiffness = 360f))
            }
            launch {
                pulseGlow.snapTo(1f)
                pulseGlow.animateTo(0f, tween(durationMillis = 420))
            }
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .graphicsLayer {
                val s = pulseScale.value * pressScale.value
                scaleX = s
                scaleY = s
            }
            .clip(shape)
            .drawBehind {
                val r = size.height * 0.5f
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFFFFF).copy(alpha = 0.96f),
                            Color(0xFFF8F6F1).copy(alpha = 0.94f),
                        ),
                    ),
                    cornerRadius = CornerRadius(r, r),
                )
                val glow = pulseGlow.value.coerceIn(0f, 1f)
                if (glow > 0.01f) {
                    drawRoundRect(
                        color = Color(0xFFFFD8C2).copy(alpha = 0.50f * glow),
                        cornerRadius = CornerRadius(r, r),
                    )
                }
                drawRoundRect(
                    color = if (glow > 0.05f) Color(0xFFFF7A45).copy(alpha = 0.65f) else Color(0xFFE3DDD2),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            pressScale.animateTo(0.92f, spring(dampingRatio = 0.72f, stiffness = 1200f))
                        }
                        scope.launch {
                            starSpin.animateTo(starSpin.value + 45f, spring(dampingRatio = 0.60f, stiffness = 520f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            pressScale.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = 480f))
                        }
                        if (released) onClick()
                    },
                )
            }
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Canvas(
            modifier = Modifier
                .size(11.dp)
                .graphicsLayer { rotationZ = starSpin.value },
        ) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val rOuter = size.minDimension * 0.48f
            val rInner = size.minDimension * 0.20f
            val star = Path().apply {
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
                path = star,
                color = Color(0xFFFF6B3D),
            )
        }
        Text(
            text = "$unlockedCount 枚",
            color = Color(0xFF1E1F22),
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            letterSpacing = 0.4.sp,
        )
    }
}

/**
 * 顶部展墙右上角：极简现代奶白亚克力设置按钮（双滑块极简图标 + 电光橘点缀圆点 + 轻快弹簧按压反馈）。
 */
@Composable
private fun MuseumCuratorSealButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    val scope = rememberCoroutineScope()
    val pressScale = remember { Animatable(1f) }
    val knobNudge = remember { Animatable(0f) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(30.dp)
            .graphicsLayer {
                val s = pressScale.value
                scaleX = s
                scaleY = s
            }
            .clip(shape)
            .drawBehind {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFFFFF).copy(alpha = 0.96f),
                            Color(0xFFF6F4EE).copy(alpha = 0.94f),
                        ),
                    ),
                    cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                )
                drawRoundRect(
                    color = Color(0xFFE3DDD2),
                    cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            pressScale.animateTo(0.89f, spring(dampingRatio = 0.72f, stiffness = 1200f))
                        }
                        scope.launch {
                            knobNudge.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = 860f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            pressScale.animateTo(1f, spring(dampingRatio = 0.50f, stiffness = 460f))
                        }
                        scope.launch {
                            knobNudge.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 480f))
                        }
                        if (released) onClick()
                    },
                )
            },
    ) {
        // 现代极简双滑块设置图标：2 条圆头清爽横线 + 错落小圆点 + 电光橘点缀圆点（呼应小设置多巴胺开关）
        Canvas(
            modifier = Modifier.size(15.dp),
        ) {
            val ink = Color(0xFF2C2C2E)
            val coralOrange = Color(0xFFFF6B3D)
            val surfaceCream = Color(0xFFFAF8F4)
            val sw = 1.45.dp.toPx()
            val insetX = 1.2.dp.toPx()
            val trackStart = insetX
            val trackEnd = size.width - insetX
            val trackSpan = (trackEnd - trackStart).coerceAtLeast(1f)
            val yTop = size.height * 0.30f
            val yBottom = size.height * 0.70f
            val knobR = 2.15.dp.toPx()
            val nudge = knobNudge.value

            // 上横线 + 偏左电光橘滑块圆点
            drawLine(
                color = ink.copy(alpha = 0.85f),
                start = Offset(trackStart, yTop),
                end = Offset(trackEnd, yTop),
                strokeWidth = sw,
                cap = StrokeCap.Round,
            )
            val topKnobX = trackStart + trackSpan * (0.32f + 0.14f * nudge)
            drawCircle(
                color = surfaceCream,
                radius = knobR + 0.7.dp.toPx(),
                center = Offset(topKnobX, yTop),
            )
            drawCircle(
                color = coralOrange,
                radius = knobR,
                center = Offset(topKnobX, yTop),
            )

            // 下横线 + 偏右深炭黑滑块圆点
            drawLine(
                color = ink.copy(alpha = 0.85f),
                start = Offset(trackStart, yBottom),
                end = Offset(trackEnd, yBottom),
                strokeWidth = sw,
                cap = StrokeCap.Round,
            )
            val bottomKnobX = trackStart + trackSpan * (0.68f - 0.14f * nudge)
            drawCircle(
                color = surfaceCream,
                radius = knobR + 0.7.dp.toPx(),
                center = Offset(bottomKnobX, yBottom),
            )
            drawCircle(
                color = ink,
                radius = knobR,
                center = Offset(bottomKnobX, yBottom),
            )
        }
    }
}
