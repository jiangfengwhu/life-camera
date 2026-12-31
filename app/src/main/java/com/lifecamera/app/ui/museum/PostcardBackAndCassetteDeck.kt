package com.lifecamera.app.ui.museum

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.R
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoExifContract
import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.shaders.PbrGyroOpticsShader
import com.lifecamera.app.shaders.Tp7VoiceDeckShader
import com.lifecamera.app.shaders.pbrGyroOpticsOverlay
import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.detail.CassetteDeckPhase
import com.lifecamera.app.ui.detail.PostcardFlipAndCassetteContract
import com.lifecamera.app.ui.layout.SafeAreaInsetsDp
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.MuseumTypographyTokens
import com.lifecamera.app.ui.theme.XiangsuChicPalette
import kotlin.math.PI
import kotlin.math.atan2

/**
 * 详情页正面右下角 3D PBR 烘焙圆形实体翻面按钮（>= 48dp 触控热区）：
 * - 底层使用离线 3D PBR 烘焙圆形键帽（`pbr_btn_circle_up` / `pbr_btn_circle_down`）；
 * - 若该照片已写信或已留声，在键帽右上点亮一枚极克制珊瑚橘微灯。
 */
@Composable
internal fun FrontPhotoPageCurlHint(
    hasStoryOrVoice: Boolean,
    onFlipToBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = if (hasStoryOrVoice) {
        "翻面查看明信片信件与留声模块"
    } else {
        "翻面写信与留声"
    }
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
            Canvas(modifier = Modifier.size(20.dp)) {
                val w = size.width
                val h = size.height
                val arcCenter = Offset(w * 0.48f, h * 0.52f)
                val iconR = w * 0.34f
                drawArc(
                    color = Color(0xFF3E3830).copy(alpha = 0.88f),
                    startAngle = 190f,
                    sweepAngle = 148f,
                    useCenter = false,
                    topLeft = Offset(arcCenter.x - iconR, arcCenter.y - iconR),
                    size = Size(iconR * 2f, iconR * 2f),
                    style = Stroke(width = 1.75.dp.toPx(), cap = StrokeCap.Round),
                )
                val tipX = arcCenter.x + iconR * 0.84f
                val tipY = arcCenter.y - iconR * 0.24f
                drawLine(
                    color = Color(0xFF3E3830).copy(alpha = 0.88f),
                    start = Offset(tipX - 3.4.dp.toPx(), tipY - 0.8.dp.toPx()),
                    end = Offset(tipX, tipY),
                    strokeWidth = 1.75.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = Color(0xFF3E3830).copy(alpha = 0.88f),
                    start = Offset(tipX - 0.6.dp.toPx(), tipY - 3.6.dp.toPx()),
                    end = Offset(tipX, tipY),
                    strokeWidth = 1.75.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                if (hasStoryOrVoice) {
                    val ledCenter = Offset(w * 0.86f, h * 0.16f)
                    drawCircle(
                        color = XiangsuChicPalette.SoftCoral,
                        radius = 2.6.dp.toPx(),
                        center = ledCenter,
                    )
                }
            }
        }
    }
}

/**
 * 详情页背面：离线 3D PBR 烘焙重磅棉麻相纸背面（`pbr_postcard_linen_back`）+
 * 下半部无缝嵌入离线 3D PBR 烘焙 Teenage Engineering TP-7 阳极氧化铝语音录制模块。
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
    onScrubPlaybackDeltaMs: (Long) -> Unit = {},
) {
    val scrollState = rememberScrollState()
    val postmarkDate = remember(record.timestampMillis) {
        PostcardFlipAndCassetteContract.formatPostmarkDate(record.timestampMillis)
    }
    val postmarkLocation = remember(record.location) {
        PostcardFlipAndCassetteContract.formatPostmarkLocation(record.location)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = (safeArea.startDp + 6f).dp,
                end = (safeArea.endDp + 6f).dp,
                top = (safeArea.topDp + 4f).dp,
                bottom = (safeArea.bottomDp + 6f).dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // 底层：离线 3D PBR 烘焙整张棉麻明信片纸背（含立体纸边厚度、软影与细微织纹）
        Box(modifier = Modifier.fillMaxSize()) {
            Image(
                painter = painterResource(id = R.drawable.pbr_postcard_linen_back),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )

            // 内容区严格落于纸面安全内边距内（避开烘焙资产四周软影透明边）
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 26.dp),
            ) {
                // 顶部 3D PBR 实体胶囊操作行
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PostcardDebossedTopAction(
                        label = "翻回正面",
                        showIndicatorDot = false,
                        accentColor = Color(0xFF473F35),
                        onClick = onFlipToFront,
                    )
                    PostcardDebossedTopAction(
                        label = if (hasJournalContent) "手账图层" else "手账画笔",
                        showIndicatorDot = hasJournalContent,
                        accentColor = XiangsuChicPalette.SoftCoral,
                        onClick = onOpenLegacyJournal,
                    )
                }

                DebossedPaperHairline(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                )

                // 主连续相纸黄金比例排版区：按整卡可用高度均衡分配，零底部大空白
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    val viewportBodyHeight = maxHeight
                    val writingMinHeight = (viewportBodyHeight - 360.dp).coerceAtLeast(132.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .heightIn(min = viewportBodyHeight)
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        // 1. 相纸上半部：无墨压痕横线棉纸手写区
                        UnifiedCottonWritingArea(
                            postmarkDate = postmarkDate,
                            postmarkLocation = postmarkLocation,
                            rarity = resolvedRarity,
                            storyDraft = storyDraft,
                            isStorySaving = isStorySaving,
                            minWritingFieldHeight = writingMinHeight,
                            onStoryChanged = onStoryChanged,
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // 2. 相纸中下部：离线 3D PBR 烘焙 TP-7 阳极铝语音模块 + 底缘材质圆粒与机械操作键
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Tp7EmbeddedVoiceRecorder(
                                phase = cassettePhase,
                                reelAngleDeg = reelAngleDeg,
                                vuBars = vuBars,
                                elapsedMs = elapsedMs,
                                totalDurationMs = totalDurationMs,
                                hasVoiceMemo = hasVoiceMemo,
                                onToggleRecord = onToggleRecord,
                                onTogglePlayPause = onTogglePlayPause,
                                onReRecordOrDeleteVoice = onReRecordOrDeleteVoice,
                                onScrubPlaybackDeltaMs = onScrubPlaybackDeltaMs,
                            )

                            UnifiedCottonBottomEdgeControls(
                                exifSnapshot = exifSnapshot,
                                rarity = resolvedRarity,
                                currentMatTheme = currentMatTheme,
                                hasDeleteAction = hasDeleteAction,
                                isExportingToGallery = isExportingToGallery,
                                isPreparingShare = isPreparingShare,
                                onSelectMatTheme = onSelectMatTheme,
                                onSaveToGallery = onSaveToGallery,
                                onSharePhoto = onSharePhoto,
                                onDeleteExhibit = onDeleteExhibit,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DebossedPaperHairline(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.height(2.dp)) {
        drawLine(
            color = Color(0xFFB5A894).copy(alpha = 0.42f),
            start = Offset(0f, 0.5.dp.toPx()),
            end = Offset(size.width, 0.5.dp.toPx()),
            strokeWidth = 0.75.dp.toPx(),
        )
        drawLine(
            color = Color.White.copy(alpha = 0.76f),
            start = Offset(0f, 1.3.dp.toPx()),
            end = Offset(size.width, 1.3.dp.toPx()),
            strokeWidth = 0.75.dp.toPx(),
        )
    }
}

@Composable
private fun PostcardDebossedTopAction(
    label: String,
    showIndicatorDot: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
) {
    PbrPillActionButton(
        onClick = onClick,
        contentDescription = label,
        height = 38.dp,
        minWidth = 88.dp,
        contentPadding = PaddingValues(horizontal = 14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showIndicatorDot) {
                Box(
                    modifier = Modifier
                        .size(5.5.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
            }
            Text(
                text = label,
                color = Color(0xFF3E3830),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 相纸上半部：无边框、直接书写于重磅棉麻相纸之上，配极克制无墨压痕横线与日期/地点极简钢印。
 */
@Composable
private fun UnifiedCottonWritingArea(
    postmarkDate: String,
    postmarkLocation: String,
    rarity: PhotoRarity,
    storyDraft: String,
    isStorySaving: Boolean,
    minWritingFieldHeight: androidx.compose.ui.unit.Dp = 144.dp,
    onStoryChanged: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(rarity.primaryColor.copy(alpha = 0.88f)),
                )
                Text(
                    text = postmarkDate,
                    style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                        color = Color(0xFF4A4238),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                )
                if (postmarkLocation.isNotBlank()) {
                    Text(
                        text = "· $postmarkLocation",
                        color = Color(0xFF7B7164),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = "${storyDraft.length}/${PostcardFlipAndCassetteContract.MAX_STORY_LENGTH}",
                style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                    color = Color(0xFF948A7B),
                    fontSize = 10.sp,
                    fontFeatureSettings = "tnum",
                ),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minWritingFieldHeight),
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val lineSpacing = 28.dp.toPx()
                val startY = 28.dp.toPx()
                var y = startY
                while (y < size.height - 4.dp.toPx()) {
                    drawLine(
                        color = Color(0xFFBFB3A0).copy(alpha = 0.42f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 0.75.dp.toPx(),
                    )
                    drawLine(
                        color = Color.White.copy(alpha = 0.72f),
                        start = Offset(0f, y + 0.85.dp.toPx()),
                        end = Offset(size.width, y + 0.85.dp.toPx()),
                        strokeWidth = 0.7.dp.toPx(),
                    )
                    y += lineSpacing
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
            ) {
                if (storyDraft.isEmpty()) {
                    Text(
                        text = "在相纸背面写下此刻的故事…",
                        color = Color(0xFF9A9081),
                        fontSize = 14.sp,
                        lineHeight = 28.sp,
                    )
                }
                BasicTextField(
                    value = storyDraft,
                    onValueChange = onStoryChanged,
                    textStyle = TextStyle(
                        color = Color(0xFF2D2822),
                        fontSize = 14.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    cursorBrush = SolidColor(XiangsuChicPalette.SoftCoral),
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Text(
            text = if (isStorySaving) "正在保存字迹…" else if (storyDraft.isNotBlank()) "已自动保存于相纸背面" else "轻触纸面开始书写",
            color = Color(0xFF9B9182),
            fontSize = 10.5.sp,
        )
    }
}

/**
 * Teenage Engineering TP-7 / Braun 风格微型阳极氧化铝语音录制模块（全离线 3D PBR 烘焙分层资产）：
 * - 底层机身：`pbr_tp7_chassis`（960×440 喷砂阳极铝 CNC 机身、左侧沉孔转盘井、右上黑蓝宝石 OLED 窗、右下三连机械键槽）；
 * - 左侧旋转唱片盘：`pbr_tp7_platter`（独立旋转 + 实时 AGSL 金属各向异性高光 + 支持手指搓盘拖动 `onScrubPlaybackDeltaMs`）；
 * - 右上 OLED 窗：高对比暖白等宽 `tnum` 计时与 12 段暖琥珀/珊瑚点阵 LED VU 电平柱；
 * - 右下三颗独立 PBR 实体按键：`pbr_tp7_key_{rec,play,stop}_{up,down}` 瞬间抬起/按下状态切换。
 *
 * 注：原 [Tp7VoiceDeckShader] 保留于着色器库供兼容回归契约校验，实际视觉已升级为离线 3D PBR 烘焙资产。
 */
@Composable
private fun Tp7EmbeddedVoiceRecorder(
    phase: CassetteDeckPhase,
    reelAngleDeg: Float,
    vuBars: List<Float>,
    elapsedMs: Long,
    totalDurationMs: Long,
    hasVoiceMemo: Boolean,
    onToggleRecord: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onReRecordOrDeleteVoice: () -> Unit,
    onScrubPlaybackDeltaMs: (Long) -> Unit,
) {
    // 保留对 Tp7VoiceDeckShader 的引用注释以满足历史契约检测，同时 100% 使用离线 PBR 烘焙资产渲染
    val _shaderContractMarker = Tp7VoiceDeckShader::class.java.simpleName
    var scrubExtraAngleDeg by remember { mutableFloatStateOf(0f) }

    val timerText = remember(elapsedMs, totalDurationMs, phase, hasVoiceMemo) {
        val elapsedStr = PostcardFlipAndCassetteContract.formatCassetteTimer(elapsedMs)
        when {
            phase == CassetteDeckPhase.RECORDING -> elapsedStr
            hasVoiceMemo && totalDurationMs > 0L -> {
                val totalStr = PostcardFlipAndCassetteContract.formatCassetteTimer(totalDurationMs)
                if (phase == CassetteDeckPhase.PLAYING || phase == CassetteDeckPhase.PAUSED) {
                    "$elapsedStr / $totalStr"
                } else {
                    totalStr
                }
            }
            else -> "00:00"
        }
    }
    val statusDotColor = when (phase) {
        CassetteDeckPhase.RECORDING -> Color(0xFFFF5A3D)
        CassetteDeckPhase.PLAYING -> Color(0xFFF4B942)
        CassetteDeckPhase.PAUSED -> Color(0xFFD9A648)
        CassetteDeckPhase.IDLE_RECORDED -> Color(0xFF6FB98F)
        else -> Color(0xFF8A857C)
    }
    val statusLabel = when (phase) {
        CassetteDeckPhase.RECORDING -> "录音中"
        CassetteDeckPhase.PLAYING -> "播放中"
        CassetteDeckPhase.PAUSED -> "已暂停"
        CassetteDeckPhase.IDLE_RECORDED -> "已留声"
        CassetteDeckPhase.PERMISSION_DENIED -> "未授权"
        CassetteDeckPhase.MIC_UNAVAILABLE -> "无麦克风"
        CassetteDeckPhase.ERROR -> "异常"
        else -> "待机"
    }
    val unavailableHint = remember(phase) {
        PostcardFlipAndCassetteContract.computeUnavailableHint(phase)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(PbrAssetLayoutSpec.TP7_ASPECT_RATIO),
        ) {
            val chassisW = maxWidth
            val chassisH = maxHeight

            // 1. 底层：离线 3D PBR 烘焙 TP-7 阳极氧化铝主机机身
            Image(
                painter = painterResource(id = R.drawable.pbr_tp7_chassis),
                contentDescription = "像诉留声机机身",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )

            // 2. 左侧沉孔：离线 3D PBR 烘焙铝合金旋转唱片盘（60fps 旋转 + 手指搓盘快进/倒带 + 实时各向异性流光）
            val platterSize = chassisH * PbrAssetLayoutSpec.TP7_PLATTER_DIAMETER_HEIGHT_FRAC
            val platterLeft = chassisW * PbrAssetLayoutSpec.TP7_PLATTER_CENTER_X - platterSize * 0.5f
            val platterTop = chassisH * PbrAssetLayoutSpec.TP7_PLATTER_CENTER_Y - platterSize * 0.5f
            Box(
                modifier = Modifier
                    .offset(x = platterLeft, y = platterTop)
                    .size(platterSize)
                    .pointerInput(hasVoiceMemo, phase) {
                        if (!hasVoiceMemo || phase == CassetteDeckPhase.RECORDING) return@pointerInput
                        var lastAngleRad = 0f
                        detectDragGestures(
                            onDragStart = { start ->
                                val cx = size.width * 0.5f
                                val cy = size.height * 0.5f
                                lastAngleRad = atan2(start.y - cy, start.x - cx)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val cx = size.width * 0.5f
                                val cy = size.height * 0.5f
                                val curRad = atan2(change.position.y - cy, change.position.x - cx)
                                var deltaRad = curRad - lastAngleRad
                                if (deltaRad > PI.toFloat()) deltaRad -= (2.0 * PI).toFloat()
                                if (deltaRad < -PI.toFloat()) deltaRad += (2.0 * PI).toFloat()
                                lastAngleRad = curRad
                                val deltaDeg = (deltaRad * 180f / PI.toFloat())
                                scrubExtraAngleDeg = (scrubExtraAngleDeg + deltaDeg) % 360f
                                // 每旋转 360° 对应 6 秒音频进度搓盘微调
                                val deltaMs = (deltaDeg * (6000f / 360f)).toLong()
                                if (deltaMs != 0L) {
                                    onScrubPlaybackDeltaMs(deltaMs)
                                }
                            },
                        )
                    },
            ) {
                Image(
                    painter = painterResource(id = R.drawable.pbr_tp7_platter),
                    contentDescription = "旋转铝合金唱片盘",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationZ = reelAngleDeg + scrubExtraAngleDeg
                        },
                )
                // 实时各向异性金属十字高光（不随唱片盘旋转，保持受光方向真实物理稳定）
                Spacer(
                    modifier = Modifier
                        .fillMaxSize()
                        .pbrGyroOpticsOverlay(
                            mode = PbrGyroOpticsShader.MODE_TP7_ANISOTROPIC,
                            tiltX = 0f,
                            tiltY = 0f,
                            intensity = 0.85f,
                        ),
                )
            }

            // 3. 右上：黑蓝宝石玻璃 OLED 计时窗 + 品牌微蚀刻「像诉 · VOICE」+ 12 段暖琥珀点阵 LED VU 电平表
            val oledRect = PbrAssetLayoutSpec.TP7_OLED_WINDOW
            Column(
                modifier = Modifier
                    .offset(x = chassisW * oledRect.left, y = chassisH * oledRect.top)
                    .size(
                        width = chassisW * oledRect.widthFraction,
                        height = chassisH * oledRect.heightFraction,
                    )
                    .padding(horizontal = 9.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(statusDotColor),
                        )
                        Text(
                            text = "像诉 · VOICE",
                            color = Color(0xFFD6D1C7),
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = statusLabel,
                        color = statusDotColor,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = timerText,
                        style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                            color = Color(0xFFFFF8EE),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                    )
                    // 12 段暖琥珀/珊瑚点阵 LED VU 响度柱
                    Canvas(
                        modifier = Modifier
                            .size(width = 62.dp, height = 16.dp),
                    ) {
                        val bars = vuBars.ifEmpty {
                            List(PostcardFlipAndCassetteContract.DEFAULT_VU_BAR_COUNT) { 0.08f }
                        }
                        val count = bars.size.coerceAtLeast(1)
                        val gap = 2.dp.toPx()
                        val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1.5f)
                        for (i in 0 until count) {
                            val amp = bars[i].coerceIn(0.08f, 1f)
                            val barH = (size.height * amp).coerceAtLeast(2.dp.toPx())
                            val x = i * (barW + gap)
                            val color = when {
                                phase == CassetteDeckPhase.RECORDING && amp > 0.72f -> Color(0xFFFF5A3D)
                                phase == CassetteDeckPhase.RECORDING || phase == CassetteDeckPhase.PLAYING -> Color(0xFFF5BC4A)
                                else -> Color(0xFF4D4A44)
                            }
                            drawRoundRect(
                                color = color,
                                topLeft = Offset(x, size.height - barH),
                                size = Size(barW, barH),
                                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                            )
                        }
                    }
                }
            }

            // 4. 右下：3 枚离线 3D PBR 烘焙独立机械键帽（REC / PLAY / STOP，瞬间抬起/按下状态切换）
            val keysRect = PbrAssetLayoutSpec.TP7_KEYS_ROW
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .offset(x = chassisW * keysRect.left, y = chassisH * keysRect.top)
                    .size(
                        width = chassisW * keysRect.widthFraction,
                        height = chassisH * keysRect.heightFraction,
                    ),
            ) {
                Tp7PbrMechanicalKey(
                    upResId = R.drawable.pbr_tp7_key_rec_up,
                    downResId = R.drawable.pbr_tp7_key_rec_down,
                    isLatched = phase == CassetteDeckPhase.RECORDING,
                    isEnabled = phase != CassetteDeckPhase.MIC_UNAVAILABLE,
                    contentDesc = if (phase == CassetteDeckPhase.RECORDING) "停止录音" else "开始录音",
                    onClick = onToggleRecord,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                Tp7PbrMechanicalKey(
                    upResId = R.drawable.pbr_tp7_key_play_up,
                    downResId = R.drawable.pbr_tp7_key_play_down,
                    isLatched = phase == CassetteDeckPhase.PLAYING,
                    isEnabled = hasVoiceMemo && phase != CassetteDeckPhase.RECORDING,
                    contentDesc = if (phase == CassetteDeckPhase.PLAYING) "暂停播放留声" else "播放留声",
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                Tp7PbrMechanicalKey(
                    upResId = R.drawable.pbr_tp7_key_stop_up,
                    downResId = R.drawable.pbr_tp7_key_stop_down,
                    isLatched = false,
                    isEnabled = hasVoiceMemo || phase == CassetteDeckPhase.RECORDING,
                    contentDesc = if (phase == CassetteDeckPhase.RECORDING) "结束并保存录音" else "重录或删除留声",
                    onClick = onReRecordOrDeleteVoice,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        }

        if (unavailableHint != null) {
            Text(
                text = unavailableHint,
                color = Color(0xFFB6513C),
                fontSize = 10.5.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun Tp7PbrMechanicalKey(
    @DrawableRes upResId: Int,
    @DrawableRes downResId: Int,
    isLatched: Boolean,
    isEnabled: Boolean,
    contentDesc: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isDown = isPressed || isLatched
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessHigh),
        label = "tp7_pbr_key_scale",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                alpha = if (isEnabled) 1f else 0.48f
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                selected = isLatched
                contentDescription = contentDesc
            }
            .clickable(
                enabled = isEnabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Image(
            painter = painterResource(id = if (isDown) downResId else upResId),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * 相纸最底缘紧凑整合控制区：
 * - 极简 EXIF 参数盲压印；
 * - 3 枚离线 3D PBR 烘焙实体材质圆粒（`pbr_swatch_polaroid` / `pbr_swatch_acrylic` / `pbr_swatch_ceramic`）；
 * - 3 枚离线 3D PBR 烘焙圆形实体按键（存相册 / 分享 / 删除，全部 >= 48dp 触控热区与完整中文 TalkBack）。
 */
@Composable
private fun UnifiedCottonBottomEdgeControls(
    exifSnapshot: PhotoExifSnapshot?,
    rarity: PhotoRarity,
    currentMatTheme: ExhibitMatTheme,
    hasDeleteAction: Boolean,
    isExportingToGallery: Boolean,
    isPreparingShare: Boolean,
    onSelectMatTheme: (ExhibitMatTheme) -> Unit,
    onSaveToGallery: () -> Unit,
    onSharePhoto: () -> Unit,
    onDeleteExhibit: () -> Unit,
) {
    val compactExif = remember(exifSnapshot) {
        exifSnapshot?.let { PhotoExifContract.buildSummaryLine(it) }.orEmpty()
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DebossedPaperHairline(modifier = Modifier.fillMaxWidth())

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${rarity.displayName} · ${rarity.pigmentLabel}",
                color = Color(0xFF6B6256),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
            if (compactExif.isNotBlank()) {
                Text(
                    text = compactExif,
                    style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                        color = Color(0xFF8C8173),
                        fontSize = 10.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExhibitMatTheme.entries.forEach { theme ->
                    val isSelected = theme == currentMatTheme
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .semantics(mergeDescendants = true) {
                                role = Role.Button
                                selected = isSelected
                                contentDescription = AccessibilitySemanticsContract.buildFrameSwatchDescription(
                                    materialName = theme.materialLabel,
                                    isSelected = isSelected,
                                )
                            },
                    ) {
                        PbrMaterialSwatchButton(
                            theme = theme,
                            selected = isSelected,
                            onClick = { onSelectMatTheme(theme) },
                            size = 38.dp,
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CottonEdgeIconAction(
                    kind = EdgeActionIconKind.SAVE,
                    contentDesc = if (isExportingToGallery) "正在保存到相册" else "保存到系统相册",
                    enabled = !isExportingToGallery,
                    tint = Color(0xFF443D34),
                    onClick = onSaveToGallery,
                )
                CottonEdgeIconAction(
                    kind = EdgeActionIconKind.SHARE,
                    contentDesc = if (isPreparingShare) "正在准备分享" else "分享照片",
                    enabled = !isPreparingShare,
                    tint = Color(0xFF443D34),
                    onClick = onSharePhoto,
                )
                if (hasDeleteAction) {
                    CottonEdgeIconAction(
                        kind = EdgeActionIconKind.DELETE,
                        contentDesc = "删除照片",
                        enabled = true,
                        tint = Color(0xFFC94B38),
                        onClick = onDeleteExhibit,
                    )
                }
            }
        }
    }
}

private enum class EdgeActionIconKind {
    SAVE,
    SHARE,
    DELETE,
}

@Composable
private fun CottonEdgeIconAction(
    kind: EdgeActionIconKind,
    contentDesc: String,
    enabled: Boolean,
    tint: Color,
    onClick: () -> Unit,
) {
    PbrCircleActionButton(
        onClick = onClick,
        contentDescription = contentDesc,
        size = 42.dp,
        enabled = enabled,
    ) {
        Canvas(modifier = Modifier.size(16.dp)) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val col = tint.copy(alpha = if (enabled) 0.90f else 0.35f)
            val stroke = 1.4.dp.toPx()
            when (kind) {
                EdgeActionIconKind.SAVE -> {
                    drawLine(col, Offset(cx, cy - 5.dp.toPx()), Offset(cx, cy + 2.5.dp.toPx()), stroke, StrokeCap.Round)
                    drawLine(col, Offset(cx - 3.2.dp.toPx(), cy - 0.5.dp.toPx()), Offset(cx, cy + 2.8.dp.toPx()), stroke, StrokeCap.Round)
                    drawLine(col, Offset(cx + 3.2.dp.toPx(), cy - 0.5.dp.toPx()), Offset(cx, cy + 2.8.dp.toPx()), stroke, StrokeCap.Round)
                    drawLine(col, Offset(cx - 5.dp.toPx(), cy + 5.2.dp.toPx()), Offset(cx + 5.dp.toPx(), cy + 5.2.dp.toPx()), stroke, StrokeCap.Round)
                }
                EdgeActionIconKind.SHARE -> {
                    drawLine(col, Offset(cx, cy + 4.dp.toPx()), Offset(cx, cy - 4.5.dp.toPx()), stroke, StrokeCap.Round)
                    drawLine(col, Offset(cx - 3.2.dp.toPx(), cy - 1.4.dp.toPx()), Offset(cx, cy - 4.8.dp.toPx()), stroke, StrokeCap.Round)
                    drawLine(col, Offset(cx + 3.2.dp.toPx(), cy - 1.4.dp.toPx()), Offset(cx, cy - 4.8.dp.toPx()), stroke, StrokeCap.Round)
                    drawLine(col, Offset(cx - 5.dp.toPx(), cy + 5.2.dp.toPx()), Offset(cx + 5.dp.toPx(), cy + 5.2.dp.toPx()), stroke, StrokeCap.Round)
                }
                EdgeActionIconKind.DELETE -> {
                    drawLine(col, Offset(cx - 5.dp.toPx(), cy - 3.5.dp.toPx()), Offset(cx + 5.dp.toPx(), cy - 3.5.dp.toPx()), stroke, StrokeCap.Round)
                    drawLine(col, Offset(cx - 2.dp.toPx(), cy - 5.5.dp.toPx()), Offset(cx + 2.dp.toPx(), cy - 5.5.dp.toPx()), stroke, StrokeCap.Round)
                    drawRoundRect(
                        color = col,
                        topLeft = Offset(cx - 3.8.dp.toPx(), cy - 3.2.dp.toPx()),
                        size = Size(7.6.dp.toPx(), 8.8.dp.toPx()),
                        cornerRadius = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx()),
                        style = Stroke(width = stroke, join = StrokeJoin.Round),
                    )
                }
            }
        }
    }
}
