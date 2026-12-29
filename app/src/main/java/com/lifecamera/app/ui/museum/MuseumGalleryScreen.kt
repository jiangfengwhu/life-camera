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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
 *   - 右上：1 枚奶白亚克力徽章胶囊（仅显示已收集数）进入我的徽章
 * - 中央展品区：6 层 3D 实体装裱画框 + 黄铜展品铭牌
 * - 日光画廊视差滑移（Daylight Parallax Glide）：左右滑动或边缘轻触通过纯 `graphicsLayer` 3D 景深微倾（±6°）+ 微缩（1.0f → 0.93f）+ 柔和奶油白空气透视雾感与低阻尼弹簧落位切换展品，全程明亮清透零黑帧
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
    onSelectExhibit: (MemoryRecord) -> Unit,
    onTriggerPullDownCamera: () -> Unit,
    onPullDownDragDelta: (deltaPx: Float) -> Unit,
    onPullDownDragEnd: (velocityY: Float) -> Unit,
    modifier: Modifier = Modifier,
    cameraRevealOffsetPx: Float = 0f,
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

    // 日光画廊视差滑移（Daylight Parallax Glide）物理状态：全程明亮清透，零黑幕遮罩、零 fadeIn/fadeOut/Crossfade
    val glideOffset = remember { Animatable(0f) }
    val singleOverscrollX = remember { Animatable(0f) }
    var isTransitioning by remember { mutableStateOf(false) }
    var stageWidthPx by remember { mutableFloatStateOf(1080f) }

    val glideExitEasing = remember { CubicBezierEasing(0.32f, 0.0f, 0.67f, 1.0f) }

    fun triggerDaylightParallaxSwitch(step: Int) {
        if (isTransitioning) return
        if (memories.size <= 1) {
            // 单张或空展厅态：克制微弹性反馈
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
        val exitTarget = if (step > 0) -1f else 1f
        val entryStart = -exitTarget
        isTransitioning = true
        scope.launch {
            // 1. 离场画框随滑动方向轻盈滑出（克制 ±6° 3D 景深微倾 + 0.93× 微缩 + 奶油白空气透视雾感）
            glideOffset.animateTo(
                targetValue = exitTarget,
                animationSpec = tween(
                    durationMillis = DaylightParallaxGlide.EXIT_DURATION_MS,
                    easing = glideExitEasing,
                ),
            )
            // 2. 切换展品并触发清脆触觉微震，瞬间切换至对侧入场起点（全程奶油白空气雾感衔接，零黑帧）
            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.80f)
            onCurrentIndexChange(nextIndex)
            glideOffset.snapTo(entryStart)
            // 3. 入场画框从对侧以低阻尼丝滑弹簧（DampingRatioNoBouncy / StiffnessMediumLow）落位展墙中央
            glideOffset.animateTo(
                targetValue = 0f,
                animationSpec = DaylightParallaxGlide.EntrySpring,
            )
            isTransitioning = false
        }
    }

    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val railBelowHeaderOffsetPx = with(density) { 12.dp.toPx() }
    var rootHeightPx by remember { mutableFloatStateOf(1f) }
    var contentOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var headerBottomInRoot by remember { mutableFloatStateOf(0f) }
    var frameLeftInRoot by remember { mutableFloatStateOf(0f) }
    var frameTopInRoot by remember { mutableFloatStateOf(0f) }
    var frameWidthPx by remember { mutableFloatStateOf(0f) }

    val statusBarFraction = (statusBarTopPx / rootHeightPx.coerceAtLeast(1f)).coerceIn(0f, 0.25f)
    val pictureRailBaseFraction = MuseumSpotlightShader.computePictureRailFraction(
        headerBottomPx = headerBottomInRoot - contentOriginInRoot.y,
        frameTopPx = frameTopInRoot - contentOriginInRoot.y,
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
            }
            .museumSpotlightBackground(
                timeSeconds = timeSeconds,
                tiltX = tiltX,
                tiltY = tiltY,
                dimAmount = dimAmount,
                statusBarFraction = statusBarFraction,
                pictureRailFraction = pictureRailBaseFraction,
            )
            // 展墙任意空白区双向拖拽实时跟手拉出/推回迷你朱红 Pico Cam，并接入松手速度决策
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
        // 前景展墙内容容器：随朱红 Pico 机身底边 1:1 向下避让同步位移（背景日光墙体与手势接收容器不动，零黑缝零抖动）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = cameraRevealOffsetPx
                }
                .onGloballyPositioned { coords ->
                    contentOriginInRoot = coords.positionInRoot()
                },
        ) {
        // 顶部挂画轨垂落至画框上缘的两条极细哑金/深灰双钢丝挂绳（增强博物馆真实空间纵深）
        if (frameWidthPx > 1f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val railY = railYFraction * size.height
                val frameTopY = (frameTopInRoot - contentOriginInRoot.y).coerceAtLeast(railY)
                if (frameTopY > railY + 4f) {
                    val glideVal = glideOffset.value
                    val shiftX = singleOverscrollX.value +
                        DaylightParallaxGlide.computeTranslationXPx(glideVal, stageWidthPx)
                    val wireFade = (1f - abs(glideVal) * 0.78f).coerceIn(0.18f, 1f)
                    val leftWireX = (frameLeftInRoot - contentOriginInRoot.x) + frameWidthPx * 0.22f + shiftX
                    val rightWireX = (frameLeftInRoot - contentOriginInRoot.x) + frameWidthPx * 0.78f + shiftX
                    val wireWidth = 0.85.dp.toPx()
                    val wireShadowShift = (-tiltX * 3.5f + 1.8f).dp.toPx()

                    for (wx in listOf(leftWireX, rightWireX)) {
                        // 极细拉丝银灰钢丝投射于日光白墙的微弱细影
                        drawLine(
                            color = Color(0xFF282A2E).copy(alpha = 0.08f * wireFade),
                            start = Offset(wx + wireShadowShift, railY),
                            end = Offset(wx + wireShadowShift, frameTopY),
                            strokeWidth = wireWidth * 1.1f,
                        )
                        // 极细雾银画廊钢丝本体
                        drawLine(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFFA8A59E).copy(alpha = 0.55f * wireFade),
                                    Color(0xFFC5C1B8).copy(alpha = 0.48f * wireFade),
                                    Color(0xFF918E87).copy(alpha = 0.58f * wireFade),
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

            // 2. 博物馆展墙策展铭牌顶栏（左上标识 + 右上奶白亚克力徽章胶囊）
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

                // 右上角：现代画廊奶白亚克力徽章胶囊（仅显示已收集数，并回传真实根坐标供仪式飞入）
                MuseumHeaderBrassBadgePill(
                    unlockedCount = unlockedBadgeCount,
                    pulseNonce = brassBadgePulseNonce,
                    onClick = onOpenRelicBox,
                    modifier = Modifier.onGloballyPositioned { coords ->
                        onBrassBadgeAnchorChanged(coords.boundsInRoot().center)
                    },
                )
            }

            // 3. 展厅中央主角区（6 层 3D 立体画框 + 拍立得展签 + 日光画廊视差滑移）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = 26.dp)
                    .onGloballyPositioned { coords ->
                        stageWidthPx = coords.size.width.toFloat().coerceAtLeast(1f)
                    }
                    .pointerInput(memories.size, safeIndex, isTransitioning) {
                        var totalDragX = 0f
                        val velocityTracker = VelocityTracker()
                        detectHorizontalDragGestures(
                            onDragStart = {
                                totalDragX = 0f
                                velocityTracker.resetTracking()
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                totalDragX += dragAmount
                                if (memories.size <= 1) {
                                    // 单张或空展厅：极克制微弹性阻尼偏移
                                    val damped = (totalDragX * 0.14f).coerceIn(-22f, 22f)
                                    scope.launch { singleOverscrollX.snapTo(damped) }
                                } else if (!isTransitioning) {
                                    // 多图态：跟手轻盈视差偏移（带柔顺阻尼上限 ±0.45）
                                    val liveOffset = (totalDragX / (stageWidthPx * 0.65f).coerceAtLeast(1f))
                                        .coerceIn(-0.45f, 0.45f)
                                    scope.launch { glideOffset.snapTo(liveOffset) }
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
                                } else {
                                    val vx = velocityTracker.calculateVelocity().x
                                    if (abs(totalDragX) > 48f || abs(vx) > 550f) {
                                        val dirStep = if (totalDragX < 0f || (totalDragX == 0f && vx < 0f)) 1 else -1
                                        triggerDaylightParallaxSwitch(dirStep)
                                    } else if (!isTransitioning) {
                                        scope.launch {
                                            glideOffset.animateTo(0f, DaylightParallaxGlide.EntrySpring)
                                        }
                                    }
                                }
                                totalDragX = 0f
                            },
                            onDragCancel = {
                                totalDragX = 0f
                                scope.launch {
                                    singleOverscrollX.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 460f))
                                    if (!isTransitioning) {
                                        glideOffset.animateTo(0f, DaylightParallaxGlide.EntrySpring)
                                    }
                                }
                            },
                        )
                    },
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    // 画框本体：纯 graphicsLayer 3D 景深微倾（±6°）+ 微缩（1.0f → 0.93f）+ 柔和奶油白空气透视雾感（绝不发黑）
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .graphicsLayer {
                                val offsetVal = glideOffset.value
                                cameraDistance = 16f * density.density
                                translationX = singleOverscrollX.value +
                                    DaylightParallaxGlide.computeTranslationXPx(offsetVal, stageWidthPx)
                                rotationY = DaylightParallaxGlide.computeRotationYDeg(offsetVal)
                                val scale = DaylightParallaxGlide.computeScale(offsetVal)
                                scaleX = scale
                                scaleY = scale
                                alpha = DaylightParallaxGlide.computeContentAlpha(offsetVal)
                            }
                            .drawWithContent {
                                drawContent()
                                val mistAlpha = DaylightParallaxGlide.computeCreamMistAlpha(glideOffset.value)
                                if (mistAlpha > 0.005f) {
                                    drawRect(
                                        color = DaylightParallaxGlide.CREAM_MIST_COLOR.copy(alpha = mistAlpha),
                                    )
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
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    // 底部拍立得胶片展签：轻盈视差错速跟随位移，全程明亮清透
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .graphicsLayer {
                                val offsetVal = glideOffset.value
                                translationX = singleOverscrollX.value * 1.1f +
                                    DaylightParallaxGlide.computePlaqueTranslationXPx(offsetVal, stageWidthPx)
                                val s = DaylightParallaxGlide.computeScale(offsetVal * 0.65f)
                                scaleX = s
                                scaleY = s
                                alpha = DaylightParallaxGlide.computeContentAlpha(offsetVal)
                            }
                            .drawWithContent {
                                drawContent()
                                val mistAlpha = DaylightParallaxGlide.computeCreamMistAlpha(glideOffset.value) * 0.72f
                                if (mistAlpha > 0.005f) {
                                    drawRect(
                                        color = DaylightParallaxGlide.CREAM_MIST_COLOR.copy(alpha = mistAlpha),
                                    )
                                }
                            },
                    ) {
                        MuseumBrassPlaque(
                            record = currentRecord,
                            moment = currentMoment,
                            tiltX = tiltX,
                            tiltY = tiltY,
                        )
                    }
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
                                    if (!isTransitioning) triggerDaylightParallaxSwitch(-1)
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
                                    if (!isTransitioning) triggerDaylightParallaxSwitch(1)
                                }
                            },
                    )
                }
            }

            // 4. 底部护墙板上方轻透奶白亚克力胶片序号胶囊（同步轻盈跟随切图位移）
            if (memories.size > 1) {
                MuseumBrassDotPagination(
                    totalCount = memories.size,
                    currentIndex = safeIndex,
                    modifier = Modifier
                        .padding(bottom = 12.dp)
                        .graphicsLayer {
                            val offsetVal = glideOffset.value
                            translationX = DaylightParallaxGlide.computePaginationTranslationXPx(
                                offsetFraction = offsetVal,
                                maxShiftPx = 12.dp.toPx(),
                            )
                            val pulse = 1f + 0.03f * abs(offsetVal).coerceIn(0f, 1f)
                            scaleX = pulse
                            scaleY = pulse
                        },
                )
            }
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
 * 日光画廊视差滑移（Daylight Parallax Glide）纯物理变换契约（支持 JVM 单测校验）：
 * - 全程明亮清透，严禁黑色快门遮罩与 `fadeIn`/`fadeOut`/`Crossfade`；
 * - 离场画框随滑动方向轻盈横向移出，伴随克制 3D 景深微倾（`rotationY ∈ [-6°, 6°]`）、微缩（`1.0f -> 0.93f`）与柔和奶油白（`#F6F4EF`）空气透视雾感；
 * - 入场画框从对侧以低阻尼高回弹物理弹簧（`Spring.DampingRatioNoBouncy` / `Spring.StiffnessMediumLow`）丝滑落位展墙中央；
 * - 拍立得展签与底部 `NO.xx` 胶囊同步视差跟随。
 */
internal object DaylightParallaxGlide {
    const val MAX_ROTATION_Y_DEG: Float = 6f
    const val MIN_SCALE: Float = 0.93f
    const val MAX_CREAM_MIST_ALPHA: Float = 0.78f
    const val EXIT_DURATION_MS: Int = 155
    const val FRAME_TRANSLATION_RATIO: Float = 0.46f
    const val PLAQUE_TRANSLATION_RATIO: Float = 0.54f

    /** 日光画廊展墙奶油白空气透视雾色（绝不发黑） */
    val CREAM_MIST_COLOR: Color = Color(0xFFF6F4EF)

    /** 入场落位物理弹簧（DampingRatioNoBouncy / StiffnessMediumLow） */
    val EntrySpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun computeRotationYDeg(offsetFraction: Float): Float =
        offsetFraction.coerceIn(-1f, 1f) * MAX_ROTATION_Y_DEG

    fun computeScale(offsetFraction: Float): Float {
        val t = abs(offsetFraction).coerceIn(0f, 1f)
        return 1f - (1f - MIN_SCALE) * t
    }

    fun computeCreamMistAlpha(offsetFraction: Float): Float {
        val t = abs(offsetFraction).coerceIn(0f, 1f)
        return t * t * MAX_CREAM_MIST_ALPHA
    }

    fun computeContentAlpha(offsetFraction: Float): Float {
        val t = abs(offsetFraction).coerceIn(0f, 1f)
        return (1f - t * t * 0.72f).coerceIn(0.28f, 1f)
    }

    fun computeTranslationXPx(offsetFraction: Float, containerWidthPx: Float): Float =
        offsetFraction.coerceIn(-1f, 1f) * containerWidthPx.coerceAtLeast(0f) * FRAME_TRANSLATION_RATIO

    fun computePlaqueTranslationXPx(offsetFraction: Float, containerWidthPx: Float): Float =
        offsetFraction.coerceIn(-1f, 1f) * containerWidthPx.coerceAtLeast(0f) * PLAQUE_TRANSLATION_RATIO

    fun computePaginationTranslationXPx(offsetFraction: Float, maxShiftPx: Float): Float =
        offsetFraction.coerceIn(-1f, 1f) * maxShiftPx.coerceAtLeast(0f)
}
