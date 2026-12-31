package com.lifecamera.app.ui.museum

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.lifecamera.app.ui.theme.XiangsuChicPalette
import kotlin.math.PI
import kotlin.math.atan2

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
                Text(
                    text = "↻",
                    color = Color(0xFF3E3830).copy(alpha = 0.88f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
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
            .aspectRatio(900f / 1260f),
    ) {
        // 1. 离线 3D PBR 烘焙 400gsm 棉麻手工明信片（含压凹邮票角框与 6 条盲压信线）
        Image(
            painter = painterResource(id = R.drawable.pbr_postcard_linen_back),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )

        // 2. 明信片正面排版内容
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 顶栏：邮戳日期/地点 + 翻回正面圆钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = postmarkDate,
                        color = Color(0xFF5A5147),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp,
                    )
                    if (postmarkLocation.isNotBlank()) {
                        Text(
                            text = postmarkLocation,
                            color = Color(0xFF83786B),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PbrCircleActionButton(
                        onClick = onOpenLegacyJournal,
                        contentDescription = if (hasJournalContent) "编辑手账涂鸦" else "添加手账涂鸦",
                        size = 38.dp,
                        isActive = hasJournalContent,
                    ) {
                        Text(
                            text = "✎",
                            color = Color(0xFF443D35),
                            fontSize = 14.sp,
                        )
                    }
                    PbrCircleActionButton(
                        onClick = onFlipToFront,
                        contentDescription = "翻回照片正面",
                        size = 38.dp,
                    ) {
                        Text(
                            text = "↺",
                            color = Color(0xFF443D35),
                            fontSize = 15.sp,
                        )
                    }
                }
            }

            // 上半部：手写明信片信纸编辑区
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 116.dp, max = 160.dp)
                    .padding(top = 2.dp),
            ) {
                BasicTextField(
                    value = storyDraft,
                    onValueChange = onStoryChanged,
                    textStyle = TextStyle(
                        color = Color(0xFF332D26),
                        fontSize = 14.5.sp,
                        lineHeight = 25.sp,
                    ),
                    cursorBrush = SolidColor(Color(0xFFEB4A2E)),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { innerTextField ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (storyDraft.isEmpty()) {
                                Text(
                                    text = "写下此刻的光线、声音或心情…",
                                    color = Color(0xFF9B9082),
                                    fontSize = 14.sp,
                                    lineHeight = 25.sp,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
            }

            // 右下复古日期与画幅印记（对标 Fomz #8 `DATE: YYYY/MM/DD` 精致排版）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                if (isStorySaving) {
                    Text(
                        text = "已自动保存",
                        color = Color(0xFF94887A),
                        fontSize = 10.5.sp,
                    )
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "DATE: ${postmarkDate.replace('.', '/')}",
                        color = Color(0xFF8C8174),
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.6.sp,
                    )
                    Text(
                        text = "FRAME: ${currentMatTheme.materialLabel}",
                        color = Color(0xFFA09588),
                        fontSize = 9.5.sp,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.5.sp,
                    )
                }
            }

            // 下半部：Teenage Engineering TP-7 阳极氧化铝微型留声机
            Tp7EmbeddedVoiceRecorder(
                phase = cassettePhase,
                platterAngleDeg = reelAngleDeg,
                vuBars = vuBars,
                elapsedMs = elapsedMs,
                totalDurationMs = totalDurationMs,
                hasVoiceMemo = hasVoiceMemo,
                enableGyroOptics = renderTier != CraftRenderTier.THERMAL_GUARD,
                onToggleRecord = onToggleRecord,
                onTogglePlayPause = onTogglePlayPause,
                onStopOrDelete = onReRecordOrDeleteVoice,
                onScrubDeltaMs = onScrubPlaybackDeltaMs,
                modifier = Modifier.fillMaxWidth(),
            )

            // 底部材质载体圆粒切换 + 保存/分享/删除实体胶囊键
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExhibitMatTheme.entries.forEach { theme ->
                        PbrMaterialSwatchButton(
                            theme = theme,
                            selected = theme == currentMatTheme,
                            onClick = { onSelectMatTheme(theme) },
                            size = 36.dp,
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PbrPillActionButton(
                        onClick = onSaveToGallery,
                        contentDescription = "保存到系统相册",
                        height = 34.dp,
                        minWidth = 56.dp,
                        enabled = !isExportingToGallery,
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Text(
                            text = if (isExportingToGallery) "…" else "保存",
                            color = Color(0xFF3E3830),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    PbrPillActionButton(
                        onClick = onSharePhoto,
                        contentDescription = "分享明信片",
                        height = 34.dp,
                        minWidth = 56.dp,
                        enabled = !isPreparingShare,
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Text(
                            text = if (isPreparingShare) "…" else "分享",
                            color = Color(0xFF3E3830),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    if (hasDeleteAction) {
                        PbrPillActionButton(
                            onClick = onDeleteExhibit,
                            contentDescription = "删除照片",
                            height = 34.dp,
                            minWidth = 52.dp,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                        ) {
                            Text(
                                text = "删除",
                                color = Color(0xFFC83E2B),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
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
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .pbrGyroOpticsOverlay(
                            mode = PbrGyroOpticsShader.MODE_TP7_ANISOTROPIC,
                            tiltX = 0.15f,
                            tiltY = -0.1f,
                        ),
                )
            }
        }

        // 2B. MD Vinyl 独立分层 3D 唱臂（随录音/播放状态平滑弹性摆动落针至黑胶纹路）
        val tonearmAngleDeg by animateFloatAsState(
            targetValue = if (isRecording || isPlaying) 21f else -4f,
            animationSpec = spring(
                dampingRatio = 0.72f,
                stiffness = Spring.StiffnessLow,
            ),
            label = "mdVinylTonearmSwing",
        )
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
                    transformOrigin = TransformOrigin(0.5f, PbrAssetLayoutSpec.MDVINYL_TONEARM_ORIGIN_Y)
                    rotationZ = tonearmAngleDeg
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
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = formatTp7Time(if (isRecording || isPlaying) elapsedMs else totalDurationMs),
                    color = Color(0xFF2B2620),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            // 极简柔和电平条（纯 Box 柱状，零 Canvas）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(11.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                val barCount = 14
                for (i in 0 until barCount) {
                    val sample = vuBars.getOrNull(i % vuBars.size.coerceAtLeast(1)) ?: 0.12f
                    val activeLevel = if (isRecording || isPlaying) {
                        sample.coerceIn(0.16f, 1f)
                    } else if (hasVoiceMemo) {
                        0.20f
                    } else {
                        0.10f
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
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
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressedOrLatched = isPressed || isLatched
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = 0.80f,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "tp7KeyPress",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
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
    }
}

private fun formatTp7Time(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%02d:%02d".format(min, sec)
}
