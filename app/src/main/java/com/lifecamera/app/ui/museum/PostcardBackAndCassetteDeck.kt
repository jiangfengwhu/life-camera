package com.lifecamera.app.ui.museum

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.lifecamera.app.R
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.shaders.PbrGyroOpticsShader
import com.lifecamera.app.shaders.pbrGyroOpticsOverlay
import com.lifecamera.app.ui.detail.CassetteDeckPhase
import com.lifecamera.app.ui.detail.PostcardFlipAndCassetteContract
import com.lifecamera.app.ui.layout.SafeAreaInsetsDp
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.LifeFonts
import com.lifecamera.app.ui.theme.XiangsuChicPalette
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * 详情页正面右下角 3D PBR 烘焙圆形实体翻面按钮（零 Canvas）：
 * - 底层由 `pbr_btn_circle_up` / `pbr_btn_circle_down` 驱动；
 * - 若该照片已写信或已留声，在右上角点亮一枚珊瑚橘微灯。
 */
@Composable
internal fun FrontPhotoPageCurlHint(
    hasStoryOrVoice: Boolean,
    onFlipToBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = if (hasStoryOrVoice) "翻面查看明信片信件与留声模块" else "翻面写信与留声"
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .padding(4.dp),
        contentAlignment = Alignment.BottomEnd,
    ) {
        PbrCircleActionButton(
            onClick = onFlipToBack,
            contentDescription = label,
            size = 46.dp,
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(22.dp)) {
                Icon(
                    imageVector = MuseumVectorIcons.FlipCard,
                    contentDescription = null,
                    tint = Color(0xFF3E3830).copy(alpha = 0.88f),
                    modifier = Modifier.size(18.dp),
                )
                if (hasStoryOrVoice) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(XiangsuChicPalette.SoftCoral),
                    )
                }
            }
        }
    }
}

/**
 * 详情页背面：离线 3D PBR 烘焙重磅棉麻明信片（`pbr_postcard_linen_back`）+
 * 下半部无缝嵌入 Teenage Engineering TP-7 阳极氧化铝语音录制模块（零 Canvas）。
 */
@Composable
internal fun PostcardBackSurface(
    record: MemoryRecord,
    storyDraft: String,
    isStorySaving: Boolean,
    onStoryChanged: (String) -> Unit,
    cassettePhase: CassetteDeckPhase,
    reelAngleDeg: Float,
    vuBars: List<Float>,
    elapsedMs: Long,
    totalDurationMs: Long,
    hasVoiceMemo: Boolean,
    onToggleRecord: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onReRecordOrDeleteVoice: () -> Unit,
    exifSnapshot: PhotoExifSnapshot?,
    resolvedRarity: PhotoRarity,
    currentMatTheme: ExhibitMatTheme,
    hasJournalContent: Boolean,
    hasDeleteAction: Boolean,
    isExportingToGallery: Boolean,
    isPreparingShare: Boolean,
    safeArea: SafeAreaInsetsDp,
    renderTier: CraftRenderTier,
    onFlipToFront: () -> Unit,
    onOpenLegacyJournal: () -> Unit,
    onSelectMatTheme: (ExhibitMatTheme) -> Unit,
    onSaveToGallery: () -> Unit,
    onSharePhoto: () -> Unit,
    onDeleteExhibit: () -> Unit,
    modifier: Modifier = Modifier,
    platterAngularVelocity: Float = 0f,
    onScrubPlaybackDeltaMs: (Long) -> Unit = {},
) {
    val postmarkDate = remember(record.timestampMillis) {
        PostcardFlipAndCassetteContract.formatPostmarkDate(record.timestampMillis)
    }
    val postmarkLocation = remember(record.location) {
        PostcardFlipAndCassetteContract.formatPostmarkLocation(record.location)
    }

    val density = LocalDensity.current

    // 净版明信片：与正面拍立得严格 1:1 等高锚点对齐（900 / 1120），零卡片内冗余操作钮与色票，右上邮戳 100% 无遮挡
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(ArtworkFrameProportions.CARRIER_ASPECT_RATIO),
    ) {
        val cardW = maxWidth
        val cardH = maxHeight
        // 严格对齐离线烘焙的 5 条信笺横线起止 X 与基线 Y（彻底消灭左边距错位与横线穿字）
        val lineStartDp = cardW * PbrAssetLayoutSpec.POSTCARD_LINE_LEFT
        val lineWidthDp = cardW * (PbrAssetLayoutSpec.POSTCARD_LINE_RIGHT - PbrAssetLayoutSpec.POSTCARD_LINE_LEFT)
        val firstLineYDp = cardH * PbrAssetLayoutSpec.POSTCARD_FIRST_LINE_Y
        val lineStepDp = cardH * PbrAssetLayoutSpec.POSTCARD_LINE_STEP_Y
        val lineStepSp = with(density) { lineStepDp.toSp() }
        // 令第 1 行文字基线稳稳落在第 1 条横线上方 4.5dp，后续 2~5 行同比落在线上 4.5dp
        val textFieldTopDp = (firstLineYDp - lineStepDp - 4.5.dp).coerceAtLeast(cardH * 0.135f)
        val writingAreaHeightDp = lineStepDp * 5.2f
        val serifInkColor = Color(0xFF4A433B)
        val serifPlaceholderColor = serifInkColor.copy(alpha = 0.45f)
        val letterLineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Bottom,
            trim = LineHeightStyle.Trim.None,
        )

        // 1. 离线 3D PBR 烘焙 400gsm 棉麻手工净版明信片（含右上邮戳微雕与 5 条等距书写横线）
        Image(
            painter = painterResource(id = R.drawable.pbr_postcard_linen_back),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )

        // 2A. 左上唯一日期印记与地点落款（与 5 条横线严格左对齐，较第一行正文额外留白 +5dp，右侧 100% 留空给复古邮戳微雕）
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = lineStartDp, y = (cardH * 0.068f - 5.dp).coerceAtLeast(cardH * 0.048f))
                .size(width = cardW * 0.50f, height = cardH * 0.095f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = postmarkDate,
                color = Color(0xFF5A5147),
                fontSize = 12.sp,
                fontFamily = LifeFonts.TechMono,
                letterSpacing = 0.08.em,
                fontWeight = FontWeight.Medium,
            )
            if (postmarkLocation.isNotBlank()) {
                Text(
                    text = postmarkLocation,
                    color = Color(0xFF8B8073),
                    fontSize = 10.5.sp,
                    fontFamily = LifeFonts.DisplaySerif,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 2B. 中上部：温润衬线体手写信笺区（左缘严格对齐横线起点 X，基线稳落横线上方 4.5dp，杜绝穿线）
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = lineStartDp, y = textFieldTopDp)
                .size(width = lineWidthDp, height = writingAreaHeightDp),
        ) {
            BasicTextField(
                value = storyDraft,
                onValueChange = onStoryChanged,
                textStyle = TextStyle(
                    color = serifInkColor,
                    fontSize = 14.5.sp,
                    fontFamily = LifeFonts.DisplaySerif,
                    lineHeight = lineStepSp,
                    lineHeightStyle = letterLineHeightStyle,
                ),
                cursorBrush = SolidColor(Color(0xFFB85242)),
                maxLines = 5,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = writingAreaHeightDp),
                decorationBox = { innerTextField ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (storyDraft.isEmpty()) {
                            Text(
                                text = "写下此刻的光线、声音或心情…",
                                color = serifPlaceholderColor,
                                fontSize = 14.5.sp,
                                fontFamily = LifeFonts.DisplaySerif,
                                lineHeight = lineStepSp,
                                style = TextStyle(lineHeightStyle = letterLineHeightStyle),
                            )
                        }
                        innerTextField()
                    }
                },
            )
            if (isStorySaving) {
                Text(
                    text = "已自动保存",
                    color = Color(0xFF9A8E80),
                    fontSize = 10.sp,
                    fontFamily = LifeFonts.TechMono,
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }
        }

        // 2C. 下半部：Teenage Engineering TP-7 阳极氧化铝微型留声机
        Tp7EmbeddedVoiceRecorder(
            phase = cassettePhase,
            platterAngleDeg = reelAngleDeg,
            platterAngularVelocity = platterAngularVelocity,
            vuBars = vuBars,
            elapsedMs = elapsedMs,
            totalDurationMs = totalDurationMs,
            hasVoiceMemo = hasVoiceMemo,
            enableGyroOptics = renderTier != CraftRenderTier.THERMAL_GUARD,
            onToggleRecord = onToggleRecord,
            onTogglePlayPause = onTogglePlayPause,
            onStopOrDelete = onReRecordOrDeleteVoice,
            onScrubDeltaMs = onScrubPlaybackDeltaMs,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = lineStartDp * 0.68f, vertical = cardH * 0.058f),
        )
    }
}

/**
 * Teenage Engineering TP-7 阳极氧化铝微型留声机（100% 离线 3D PBR 烘焙资产，零 Canvas）：
 * - 机身底板：`pbr_tp7_chassis.webp`
 * - 左侧旋转车削铝转盘：`pbr_tp7_platter.webp`（支持单指圆周拖动搓盘快进/倒带 + 实时拉丝金属高光）
 * - 右上齐平蓝宝石 OLED 窗：等宽数字计时、状态标与 Box LED 点阵电平条
 * - 右下三枚独立物理铝键：`pbr_tp7_key_{rec,play,stop}_{up,down}.webp`
 */
@Composable
internal fun Tp7EmbeddedVoiceRecorder(
    phase: CassetteDeckPhase,
    platterAngleDeg: Float,
    vuBars: List<Float>,
    elapsedMs: Long,
    totalDurationMs: Long,
    hasVoiceMemo: Boolean,
    enableGyroOptics: Boolean,
    onToggleRecord: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStopOrDelete: () -> Unit,
    onScrubDeltaMs: (Long) -> Unit,
    modifier: Modifier = Modifier,
    platterAngularVelocity: Float = 0f,
) {
    val isRecording = phase == CassetteDeckPhase.RECORDING
    val isPlaying = phase == CassetteDeckPhase.PLAYING

    BoxWithConstraints(
        modifier = modifier.aspectRatio(PbrAssetLayoutSpec.TP7_ASPECT_RATIO),
    ) {
        val chassisW = maxWidth
        val chassisH = maxHeight

        // 1. TP-7 CNC 喷砂阳极氧化铝机身
        Image(
            painter = painterResource(id = R.drawable.pbr_tp7_chassis),
            contentDescription = "TP-7 语音留声机",
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )

        // 2. 左侧旋转同心车削转盘（支持圆周手指搓盘快进/倒带）
        val platterDiameter = chassisH * PbrAssetLayoutSpec.TP7_PLATTER_DIAMETER_HEIGHT_FRAC
        val platterLeft = chassisW * PbrAssetLayoutSpec.TP7_PLATTER_CENTER_X - platterDiameter * 0.5f
        val platterTop = chassisH * PbrAssetLayoutSpec.TP7_PLATTER_CENTER_Y - platterDiameter * 0.5f
        var lastScrubAngle by remember { mutableFloatStateOf(Float.NaN) }

        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = platterLeft, y = platterTop)
                .size(platterDiameter)
                .pointerInput(hasVoiceMemo, totalDurationMs) {
                    if (!hasVoiceMemo || totalDurationMs <= 0L) return@pointerInput
                    detectDragGestures(
                        onDragStart = { start ->
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            lastScrubAngle = atan2(start.y - cy, start.x - cx)
                        },
                        onDragEnd = { lastScrubAngle = Float.NaN },
                        onDragCancel = { lastScrubAngle = Float.NaN },
                        onDrag = { change, _ ->
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            val currentAngle = atan2(change.position.y - cy, change.position.x - cx)
                            if (!lastScrubAngle.isNaN()) {
                                var deltaRad = currentAngle - lastScrubAngle
                                if (deltaRad > PI) deltaRad -= (2.0 * PI).toFloat()
                                if (deltaRad < -PI) deltaRad += (2.0 * PI).toFloat()
                                // 每旋转 360° 对应 6 秒快进/倒带
                                val deltaMs = ((deltaRad / (2.0 * PI)) * 6000.0).toLong()
                                if (deltaMs != 0L) {
                                    change.consume()
                                    onScrubDeltaMs(deltaMs)
                                }
                            }
                            lastScrubAngle = currentAngle
                        },
                    )
                },
        ) {
            Image(
                painter = painterResource(id = R.drawable.pbr_tp7_platter),
                contentDescription = "留声机旋转转盘，可单指拖动快进或倒带",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = platterAngleDeg },
            )
            if (enableGyroOptics) {
                // 盘面 45° 双高光扇区随旋转角速度做 ±6° 正弦偏心光影摆动（静止归中，停止录音/播放后随惯性滑行平滑衰减）
                val speedFactor = (platterAngularVelocity / 200f).coerceIn(0f, 1f)
                val angleRad = platterAngleDeg * (PI.toFloat() / 180f)
                val wobbleAmp = 0.04f + 0.22f * speedFactor
                val eccentricX = 0.14f + sin(angleRad) * wobbleAmp
                val eccentricY = -0.10f + cos(angleRad) * (wobbleAmp * 0.78f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .pbrGyroOpticsOverlay(
                            mode = PbrGyroOpticsShader.MODE_TP7_ANISOTROPIC,
                            tiltX = eccentricX,
                            tiltY = eccentricY,
                        ),
                )
            }
        }

        // 2B. MD Vinyl 独立分层 3D 唱臂（「微抬 → 阻尼摆臂至音轨 → 缓降落针」；停止时 140ms 抬臂 + 280ms 阻尼回座与 900ms 唱盘滑行错峰交错）
        val isArmEngaged = isRecording || isPlaying
        val tonearmAngleAnim = remember { Animatable(if (isArmEngaged) 21f else -4f) }
        val tonearmLiftAnim = remember { Animatable(0f) }
        LaunchedEffect(isArmEngaged) {
            val targetAngle = if (isArmEngaged) 21f else -4f
            if (kotlin.math.abs(tonearmAngleAnim.value - targetAngle) < 0.2f) {
                tonearmLiftAnim.snapTo(0f)
                return@LaunchedEffect
            }
            if (isArmEngaged) {
                // 播放/录音起针：120ms 离座微抬 → 阻尼摆臂至黑胶音轨 → 160ms 油压阻尼缓降落针
                tonearmLiftAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
                )
                tonearmAngleAnim.animateTo(
                    targetValue = targetAngle,
                    animationSpec = spring(
                        dampingRatio = 0.78f,
                        stiffness = 240f,
                    ),
                )
                tonearmLiftAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = 160,
                        easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f),
                    ),
                )
            } else {
                // 停止归位：140ms 抬臂离轨 → 280ms 阻尼横移归座（与黑胶 900ms 断电惯性滑行错峰交错）→ 140ms 轻柔落座
                tonearmLiftAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
                )
                tonearmAngleAnim.animateTo(
                    targetValue = targetAngle,
                    animationSpec = tween(
                        durationMillis = 280,
                        easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f),
                    ),
                )
                tonearmLiftAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = 140,
                        easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f),
                    ),
                )
            }
        }
        val armW = chassisW * PbrAssetLayoutSpec.MDVINYL_TONEARM_WIDTH_FRAC
        val armH = chassisH * PbrAssetLayoutSpec.MDVINYL_TONEARM_HEIGHT_FRAC
        val armLeft = chassisW * PbrAssetLayoutSpec.MDVINYL_TONEARM_PIVOT_X - armW * 0.5f
        val armTop = chassisH * PbrAssetLayoutSpec.MDVINYL_TONEARM_PIVOT_Y - armH * PbrAssetLayoutSpec.MDVINYL_TONEARM_ORIGIN_Y
        Image(
            painter = painterResource(id = R.drawable.pbr_mdvinyl_tonearm),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = armLeft, y = armTop)
                .size(width = armW, height = armH)
                .graphicsLayer {
                    val lift = tonearmLiftAnim.value
                    val liftScale = 1f + 0.045f * lift
                    transformOrigin = TransformOrigin(0.5f, PbrAssetLayoutSpec.MDVINYL_TONEARM_ORIGIN_Y)
                    rotationZ = tonearmAngleAnim.value
                    scaleX = liftScale
                    scaleY = liftScale
                    translationY = -2.5.dp.toPx() * lift
                },
        )

        // 3. 右上亮色微凹极简等宽时间读数与微电平条（纯 Box 组合，零 Canvas）
        val oledRect = PbrAssetLayoutSpec.TP7_OLED_WINDOW
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = chassisW * oledRect.left, y = chassisH * oledRect.top)
                .size(
                    width = chassisW * oledRect.widthFraction,
                    height = chassisH * oledRect.heightFraction,
                )
                .padding(horizontal = 9.dp, vertical = 6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.5.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isRecording -> Color(0xFFDF442E)
                                    isPlaying -> Color(0xFF2E9E66)
                                    hasVoiceMemo -> Color(0xFF6B6258)
                                    else -> Color(0xFFB5ACA0)
                                },
                            ),
                    )
                    Text(
                        text = when {
                            isRecording -> "REC"
                            isPlaying -> "PLAY"
                            hasVoiceMemo -> "VINYL"
                            else -> "READY"
                        },
                        color = Color(0xFF5A5147),
                        fontSize = 8.5.sp,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = formatTp7Time(if (isRecording || isPlaying) elapsedMs else totalDurationMs),
                    color = Color(0xFF2B2620),
                    fontSize = 11.sp,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            // 极简柔和电平条 + 带缓降重力感的红色峰值横线（peak-hold，纯 Box 组合，零 Canvas）
            val barCount = 14
            val peakHolds = remember { mutableStateListOf<Float>().apply { repeat(barCount) { add(0.12f) } } }
            LaunchedEffect(vuBars, isRecording, isPlaying, hasVoiceMemo) {
                for (i in 0 until barCount) {
                    val sample = vuBars.getOrNull(i % vuBars.size.coerceAtLeast(1)) ?: 0.12f
                    val target = when {
                        isRecording || isPlaying -> sample.coerceIn(0.16f, 1f)
                        hasVoiceMemo -> 0.20f
                        else -> 0.10f
                    }
                    val currentPeak = peakHolds[i]
                    peakHolds[i] = if (target >= currentPeak) {
                        target
                    } else {
                        // 模拟物理重力缓降余晖
                        (currentPeak - 0.032f).coerceAtLeast(target)
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                for (i in 0 until barCount) {
                    val sample = vuBars.getOrNull(i % vuBars.size.coerceAtLeast(1)) ?: 0.12f
                    val activeLevel = if (isRecording || isPlaying) {
                        sample.coerceIn(0.16f, 1f)
                    } else if (hasVoiceMemo) {
                        0.20f
                    } else {
                        0.10f
                    }
                    val peakLevel = peakHolds[i].coerceIn(activeLevel, 1f)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .fillMaxHeight(activeLevel)
                                .clip(RoundedCornerShape(1.dp))
                                .background(
                                    when {
                                        isRecording -> Color(0xFFDF442E)
                                        isPlaying -> Color(0xFF3E3830)
                                        else -> Color(0xFFC8BFB2)
                                    },
                                ),
                        )
                        if ((isRecording || isPlaying) && peakLevel > 0.22f) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .offset(y = -(10.dp * peakLevel))
                                    .fillMaxWidth()
                                    .height(1.5.dp)
                                    .clip(RoundedCornerShape(0.8.dp))
                                    .background(Color(0xFFD63B28).copy(alpha = 0.88f)),
                            )
                        }
                    }
                }
            }
        }

        // 4. 右下三颗独立 3D PBR 铝制机械键帽（REC / PLAY / STOP）
        val keysRect = PbrAssetLayoutSpec.TP7_KEYS_ROW
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = chassisW * keysRect.left, y = chassisH * keysRect.top)
                .size(
                    width = chassisW * keysRect.widthFraction,
                    height = chassisH * keysRect.heightFraction,
                ),
        ) {
            Tp7PbrHardwareKey(
                upDrawableRes = R.drawable.pbr_tp7_key_rec_up,
                downDrawableRes = R.drawable.pbr_tp7_key_rec_down,
                isLatched = isRecording,
                latchGlowColor = Color(0xFFDF442E),
                contentDescription = if (isRecording) "停止录音" else "开始录音",
                onClick = onToggleRecord,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            Tp7PbrHardwareKey(
                upDrawableRes = R.drawable.pbr_tp7_key_play_up,
                downDrawableRes = R.drawable.pbr_tp7_key_play_down,
                isLatched = isPlaying,
                latchGlowColor = Color(0xFFD99646),
                contentDescription = if (isPlaying) "暂停播放留声" else "播放留声",
                onClick = onTogglePlayPause,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            Tp7PbrHardwareKey(
                upDrawableRes = R.drawable.pbr_tp7_key_stop_up,
                downDrawableRes = R.drawable.pbr_tp7_key_stop_down,
                isLatched = false,
                latchGlowColor = Color.Transparent,
                contentDescription = if (hasVoiceMemo) "重置或重录留声" else "停止",
                onClick = onStopOrDelete,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun Tp7PbrHardwareKey(
    @DrawableRes upDrawableRes: Int,
    @DrawableRes downDrawableRes: Int,
    isLatched: Boolean,
    latchGlowColor: Color,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressedOrLatched = isPressed || isLatched
    val scale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.955f
            isLatched -> 0.985f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "tp7KeyPress",
    )
    // 真实机械下陷锁定态：激活/按下时整体下沉 +2dp
    val latchDepressDp by animateDpAsState(
        targetValue = if (pressedOrLatched) 2.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = 0.76f,
            stiffness = 520f,
        ),
        label = "tp7KeyLatchDepress",
    )
    val pulseAlpha = if (isLatched && latchGlowColor.alpha > 0f) {
        val infiniteTransition = rememberInfiniteTransition(label = "tp7KeyPulse")
        val animated by infiniteTransition.animateFloat(
            initialValue = 0.28f,
            targetValue = 0.78f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 880, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "tp7KeyPulseAlpha",
        )
        animated
    } else {
        0f
    }
    val keyShape = RoundedCornerShape(6.dp)

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = latchDepressDp.toPx()
            }
            .semantics {
                this.contentDescription = contentDescription
                this.role = Role.Button
                this.selected = isLatched
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Image(
            painter = painterResource(id = if (pressedOrLatched) downDrawableRes else upDrawableRes),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
        // 锁定态物理内凹阴影 + 柔和红/暖光脉冲边框与指示微辉
        if (pressedOrLatched) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 3.dp, vertical = 3.dp)
                    .clip(keyShape)
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0xFF3E352B).copy(alpha = 0.16f),
                            0.38f to Color.Transparent,
                            1.0f to Color.Transparent,
                        ),
                    )
                    .then(
                        if (pulseAlpha > 0.01f) {
                            Modifier
                                .background(
                                    Brush.radialGradient(
                                        0.0f to latchGlowColor.copy(alpha = pulseAlpha * 0.26f),
                                        0.55f to latchGlowColor.copy(alpha = pulseAlpha * 0.10f),
                                        1.0f to Color.Transparent,
                                    ),
                                )
                                .border(1.1.dp, latchGlowColor.copy(alpha = pulseAlpha * 0.68f), keyShape)
                        } else {
                            Modifier
                        },
                    ),
            )
        }
    }
}

private fun formatTp7Time(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%02d:%02d".format(min, sec)
}
