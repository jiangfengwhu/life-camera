package com.lifecamera.app.ui.museum

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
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
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 东京/首尔明亮日光画廊主空间（全 App 零底部导航栏）：
 * - 背景：AGSL `MuseumSpotlightShader` 清透日光奶油白展墙 + 挂画轨 + 极简踢脚线 + 柔和日光 + 陀螺仪微视差
 * - 顶部栏：
 *   - 顶部居中：清爽「下拉拍一张～」拉手，支持点击或向下拖拽唤起上半屏 Pico Cam
 *   - 左上：「人生相机」主标与照片序号/焦段
 *   - 右上：奶白亚克力徽章胶囊（仅显示已收集数，绝无 `/100`）进入我的徽章 + 极简设置按钮
 * - 中央照片区：6 层轻 3D 实体装裱画框 + 极简白瓷标签卡片
 * - 光学切展转场：左右滑动或边缘轻触通过 AGSL `OpticalLensTransitionShader` 切换照片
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

    // 依据照片序号优雅轮换 3 种清爽现代画框材质（浅原木 / 极简碳黑 / 浅香槟银）
    val frameStyle = remember(currentRecord?.id, safeIndex) {
        if (currentRecord == null) {
            MuseumFrameStyle.WALNUT
        } else {
            val styles = MuseumFrameStyle.entries
            styles[safeIndex % styles.size]
        }
    }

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
                        // 钢丝挂绳投射于奶油白墙面的极轻柔细影
                        drawLine(
                            color = Color(0xFF1F2126).copy(alpha = 0.08f),
                            start = Offset(wx + wireShadowShift, railY),
                            end = Offset(wx + wireShadowShift, frameTopY),
                            strokeWidth = wireWidth * 1.15f,
                        )
                        // 极细浅香槟银钢丝本体
                        drawLine(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFFB4B0A8).copy(alpha = 0.60f),
                                    Color(0xFFD5D1C8).copy(alpha = 0.56f),
                                    Color(0xFF9E9A92).copy(alpha = 0.64f),
                                ),
                                startY = railY,
                                endY = frameTopY,
                            ),
                            start = Offset(wx, railY),
                            end = Offset(wx, frameTopY),
                            strokeWidth = wireWidth,
                        )
                        // 挂画轨小型浅香槟银/白金挂钩
                        val hookW = 5.2.dp.toPx()
                        val hookH = 4.0.dp.toPx()
                        drawRoundRect(
                            color = Color(0xFF1F2126).copy(alpha = 0.14f),
                            topLeft = Offset(wx - hookW * 0.5f + 0.5.dp.toPx(), railY - hookH * 0.42f + 0.9.dp.toPx()),
                            size = androidx.compose.ui.geometry.Size(hookW, hookH),
                            cornerRadius = CornerRadius(1.6.dp.toPx(), 1.6.dp.toPx()),
                        )
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFFF5F3EE),
                                    Color(0xFFD6D2C9),
                                    Color(0xFFB5B0A6),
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
                            radius = 1.0.dp.toPx(),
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

            // 2. 清爽现代画廊顶栏（左上「人生相机」+ 右上奶白亚克力徽章胶囊 & 极简设置按钮）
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
                        color = Color(0xFF1E1F22),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 22.sp,
                        letterSpacing = 0.8.sp,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val gallerySubLabel = if (memories.isEmpty()) {
                        "今天还没拍照哦 ✨"
                    } else {
                        val idxStr = (safeIndex + 1).toString().padStart(2, '0')
                        val focal = currentRecord?.stampText
                            ?.split("·")
                            ?.map { it.trim() }
                            ?.firstOrNull { it.endsWith("MM", ignoreCase = true) }
                            ?: "35MM"
                        "NO.$idxStr · $focal"
                    }
                    Text(
                        text = gallerySubLabel,
                        color = Color(0xFF7B7F87),
                        fontFamily = if (memories.isEmpty()) null else LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        letterSpacing = 0.6.sp,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // 右上角：奶白亚克力徽章胶囊（仅显示已收集数，绝不出现 /100，并回传真实根坐标供仪式飞入）
                    MuseumHeaderBrassBadgePill(
                        unlockedCount = unlockedBadgeCount,
                        pulseNonce = brassBadgePulseNonce,
                        onClick = onOpenRelicBox,
                        modifier = Modifier.onGloballyPositioned { coords ->
                            onBrassBadgeAnchorChanged(coords.boundsInRoot().center)
                        },
                    )

                    // 右上角：清爽奶白设置按钮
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

            // 4. 底部极简微点页码游标（仅在照片 > 1 时显现，零底栏纯粹感）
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
 * 底部极简微点页码游标（清爽炭黑+电光橙点缀，零底栏纯粹感）。
 */
@Composable
private fun MuseumBrassDotPagination(
    totalCount: Int,
    currentIndex: Int,
    modifier: Modifier = Modifier,
) {
    val maxVisibleDots = 9
    val visibleRange = if (totalCount <= maxVisibleDots) {
        0 until totalCount
    } else {
        val half = maxVisibleDots / 2
        val start = (currentIndex - half).coerceIn(0, totalCount - maxVisibleDots)
        start until (start + maxVisibleDots)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier,
    ) {
        for (i in visibleRange) {
            val isActive = i == currentIndex
            Canvas(
                modifier = Modifier.size(
                    width = if (isActive) 16.dp else 5.dp,
                    height = 5.dp,
                ),
            ) {
                if (isActive) {
                    val r = size.height * 0.5f
                    drawRoundRect(
                        color = LifeColors.ElectricOrange,
                        cornerRadius = CornerRadius(r, r),
                    )
                } else {
                    drawCircle(
                        color = Color(0xFF9E9B95).copy(alpha = 0.42f),
                        radius = size.minDimension * 0.46f,
                    )
                }
            }
        }
    }
}

/**
 * 顶部居中清爽下拉拉手（Pull Handle）与活泼轻柔提示。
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
        // 清爽浅银灰胶囊拉手横条
        Canvas(modifier = Modifier.size(width = 40.dp, height = 4.5.dp)) {
            val r = size.height * 0.5f
            drawRoundRect(
                color = Color(0xFFCBC6BD),
                cornerRadius = CornerRadius(r, r),
            )
            drawLine(
                color = Color.White.copy(alpha = 0.65f),
                start = Offset(r, 1.dp.toPx()),
                end = Offset(size.width - r, 1.dp.toPx()),
                strokeWidth = 0.7.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "下拉拍一张～",
                color = Color(0xFF7B766E),
                fontFamily = LifeFonts.DisplaySerif,
                fontSize = 11.sp,
                letterSpacing = 0.6.sp,
            )
            Canvas(modifier = Modifier.size(width = 8.dp, height = 5.dp)) {
                val p = Path().apply {
                    moveTo(0.8.dp.toPx(), 1.dp.toPx())
                    lineTo(size.width * 0.5f, size.height - 1.dp.toPx())
                    lineTo(size.width - 0.8.dp.toPx(), 1.dp.toPx())
                }
                drawPath(
                    path = p,
                    color = LifeColors.ElectricOrange.copy(alpha = 0.85f),
                    style = Stroke(width = 1.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

/**
 * 顶部照片墙右上角：清爽奶白亚克力徽章胶囊（仅显示已收集数，严禁出现 `/100`）。
 */
@Composable
private fun MuseumHeaderBrassBadgePill(
    unlockedCount: Int,
    pulseNonce: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(999.dp)
    val pulseScale = remember { Animatable(1f) }
    val pulseGlow = remember { Animatable(0f) }

    // 仪式徽章飞入到达胶囊瞬间触发一次微弹跳与高光脉冲
    LaunchedEffect(pulseNonce) {
        if (pulseNonce > 0) {
            launch {
                pulseScale.animateTo(1.18f, spring(dampingRatio = 0.45f, stiffness = 920f))
                pulseScale.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = 420f))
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
                val s = pulseScale.value
                scaleX = s
                scaleY = s
            }
            .clip(shape)
            .drawBehind {
                val r = size.height * 0.5f
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFFFFF),
                            Color(0xFFF6F4F0),
                        ),
                    ),
                    cornerRadius = CornerRadius(r, r),
                )
                val glow = pulseGlow.value.coerceIn(0f, 1f)
                if (glow > 0.01f) {
                    drawRoundRect(
                        color = LifeColors.ElectricOrange.copy(alpha = 0.24f * glow),
                        cornerRadius = CornerRadius(r, r),
                    )
                }
                drawRoundRect(
                    color = if (glow > 0.05f) {
                        LifeColors.ElectricOrange.copy(alpha = 0.72f)
                    } else {
                        Color(0xFFE5E0D8)
                    },
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            .pointerInput(Unit) {
                detectTapGestures { onClick() }
            }
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Canvas(modifier = Modifier.size(11.dp)) {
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
                color = LifeColors.ElectricOrange,
            )
        }
        Text(
            text = "徽章 $unlockedCount",
            color = Color(0xFF232220),
            fontFamily = LifeFonts.DisplaySerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            letterSpacing = 0.3.sp,
        )
    }
}

/**
 * 顶部照片墙右上角：清爽奶白亚克力设置按钮（点击开启设置 AstrolabeWatchOverlay）。
 */
@Composable
private fun MuseumCuratorSealButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(32.dp)
            .clip(shape)
            .drawBehind {
                val r = size.minDimension * 0.5f
                drawCircle(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFFFFF),
                            Color(0xFFF6F4F0),
                        ),
                    ),
                    radius = r,
                )
                drawCircle(
                    color = Color(0xFFE5E0D8),
                    radius = r - 0.5.dp.toPx(),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            .pointerInput(Unit) {
                detectTapGestures { onClick() }
            },
    ) {
        // 极简现代调节滑块图标（Sliders）
        Canvas(modifier = Modifier.size(15.dp)) {
            val ink = Color(0xFF2B2A28)
            val sw = 1.35.dp.toPx()
            val y1 = size.height * 0.28f
            val y2 = size.height * 0.72f
            val xLeft = 1.2.dp.toPx()
            val xRight = size.width - 1.2.dp.toPx()
            drawLine(ink, Offset(xLeft, y1), Offset(xRight, y1), sw, cap = StrokeCap.Round)
            drawLine(ink, Offset(xLeft, y2), Offset(xRight, y2), sw, cap = StrokeCap.Round)
            // 滑块圆点
            val dotR = 2.0.dp.toPx()
            drawCircle(Color.White, radius = dotR, center = Offset(size.width * 0.34f, y1))
            drawCircle(ink, radius = dotR, center = Offset(size.width * 0.34f, y1), style = Stroke(width = sw))
            drawCircle(Color.White, radius = dotR, center = Offset(size.width * 0.68f, y2))
            drawCircle(LifeColors.ElectricOrange, radius = dotR, center = Offset(size.width * 0.68f, y2), style = Stroke(width = sw))
        }
    }
}
