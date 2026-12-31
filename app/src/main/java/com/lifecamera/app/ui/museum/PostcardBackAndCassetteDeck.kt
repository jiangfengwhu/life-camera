package com.lifecamera.app.ui.museum

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoExifContract
import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.shaders.Tp7VoiceDeckShader
import com.lifecamera.app.shaders.postcardCottonPaperBackground
import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.detail.CassetteDeckPhase
import com.lifecamera.app.ui.detail.PostcardFlipAndCassetteContract
import com.lifecamera.app.ui.layout.SafeAreaInsetsDp
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.LifeFonts
import com.lifecamera.app.ui.theme.MuseumTypographyTokens
import com.lifecamera.app.ui.theme.XiangsuChicPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 详情页正面右下角极克制「折角翻面」物理提示（>= 48dp 触控热区）：
 * - 平时几乎不遮挡照片，以实体棉纸微卷折角与柔和反光暗示「轻触翻到背面写信与留声」；
 * - 若该照片已写信或已留声，在折角内侧点亮一枚极小珊瑚橘标记点。
 */
@Composable
internal fun FrontPhotoPageCurlHint(
    hasStoryOrVoice: Boolean,
    onFlipToBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressDrop by animateDpAsState(
        targetValue = if (isPressed) 2.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "front_flip_keycap_drop",
    )
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = if (hasStoryOrVoice) {
                    "翻面查看明信片信件与留声模块"
                } else {
                    "翻面写信与留声"
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onFlipToBack,
            )
            .padding(4.dp),
        contentAlignment = Alignment.BottomEnd,
    ) {
        // 3D 精工阳极铝/折角物理翻面键（与背面 TP-7 机械工业键帽同源：1px 暗缝 + 立体垂直侧壁 + 顶部亮倒角 + 按压行程）
        Canvas(modifier = Modifier.size(46.dp)) {
            val w = size.width
            val h = size.height
            val dy = pressDrop.toPx()
            val wallH = 3.dp.toPx()
            val keyH = h - wallH
            val r = CornerRadius(12.dp.toPx(), 12.dp.toPx())

            // 1. 桌面柔和投影
            drawRoundRect(
                color = Color(0xFF3E3428).copy(alpha = 0.22f),
                topLeft = Offset(1.5.dp.toPx(), 4.5.dp.toPx()),
                size = Size(w, keyH),
                cornerRadius = r,
            )
            // 2. 1px 精密暗缝外框
            drawRoundRect(
                color = Color(0xFF2E2923).copy(alpha = 0.42f),
                topLeft = Offset(-0.8.dp.toPx(), -0.8.dp.toPx()),
                size = Size(w + 1.6.dp.toPx(), h + 1.2.dp.toPx()),
                cornerRadius = CornerRadius(12.8.dp.toPx(), 12.8.dp.toPx()),
            )
            // 3. 3D 垂直机加工侧壁
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFCFC6B7), Color(0xFFB5AA98)),
                ),
                topLeft = Offset(0f, wallH),
                size = Size(w, keyH),
                cornerRadius = r,
            )
            // 4. 阳极氧化奶油铝键帽顶面（随按压下沉 dy）
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFFCF9F2), Color(0xFFEEE6D8)),
                ),
                topLeft = Offset(0f, dy),
                size = Size(w, keyH),
                cornerRadius = r,
            )
            // 5. 1px 顶部亮倒角高光
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.96f), Color.Transparent),
                ),
                topLeft = Offset(0.5.dp.toPx(), dy + 0.5.dp.toPx()),
                size = Size(w - 1.dp.toPx(), keyH - 1.dp.toPx()),
                cornerRadius = r,
                style = Stroke(width = 1.dp.toPx()),
            )
            // 6. 键面右下极精致实体折角微阴影暗示翻面
            val curlPath = Path().apply {
                moveTo(w * 0.58f, dy + keyH)
                lineTo(w, dy + keyH * 0.58f)
                lineTo(w, dy + keyH)
                close()
            }
            drawPath(
                path = curlPath,
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFFDCD2C2).copy(alpha = 0.72f), Color(0xFFC4B8A5).copy(alpha = 0.50f)),
                    start = Offset(w * 0.62f, dy + keyH * 0.62f),
                    end = Offset(w, dy + keyH),
                ),
            )
            // 7. 激光微蚀刻翻面弧线箭头图标
            val arcCenter = Offset(w * 0.46f, dy + keyH * 0.48f)
            val iconR = w * 0.17f
            drawArc(
                color = Color(0xFF3E3830).copy(alpha = 0.86f),
                startAngle = 190f,
                sweepAngle = 148f,
                useCenter = false,
                topLeft = Offset(arcCenter.x - iconR, arcCenter.y - iconR),
                size = Size(iconR * 2f, iconR * 2f),
                style = Stroke(width = 1.65.dp.toPx(), cap = StrokeCap.Round),
            )
            val tipX = arcCenter.x + iconR * 0.84f
            val tipY = arcCenter.y - iconR * 0.24f
            drawLine(
                color = Color(0xFF3E3830).copy(alpha = 0.86f),
                start = Offset(tipX - 3.4.dp.toPx(), tipY - 0.8.dp.toPx()),
                end = Offset(tipX, tipY),
                strokeWidth = 1.65.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Color(0xFF3E3830).copy(alpha = 0.86f),
                start = Offset(tipX - 0.6.dp.toPx(), tipY - 3.6.dp.toPx()),
                end = Offset(tipX, tipY),
                strokeWidth = 1.65.dp.toPx(),
                cap = StrokeCap.Round,
            )
            // 8. 若已有信件或留声，点亮一枚沉孔珊瑚红状态微灯
            if (hasStoryOrVoice) {
                val ledCenter = Offset(w * 0.78f, dy + keyH * 0.26f)
                drawCircle(
                    color = Color(0xFF2B241E).copy(alpha = 0.35f),
                    radius = 3.4.dp.toPx(),
                    center = ledCenter,
                )
                drawCircle(
                    color = XiangsuChicPalette.SoftCoral,
                    radius = 2.7.dp.toPx(),
                    center = ledCenter,
                )
            }
        }
    }
}

/**
 * 详情页背面：一整张连续重磅棉麻无酸实体相纸背面 + 下半部无缝嵌入 Teenage Engineering TP-7 / Braun 风格微型阳极氧化铝语音模块。
 *
 * 工业级重做要点：
 * - 彻底摒弃旧版「3 个分离白底圆角表单卡片」，统一为一整张具 3.5dp 立体层压纸边、左上亮纸脊与右下纸边影的重磅棉麻相纸；
 * - 彻底删除廉价蓝圈邮戳与齿孔邮票，上半部直接在棉纸上压印极克制无墨凹槽横线与极简日期/地点钢印；
 * - 下半部通过 1.5dp 深暗机械安装缝将 CNC 阳极氧化铝 TP-7 微型语音模块无缝嵌入相纸中：
 *   内含沉孔 CNC 径向拉丝银铝电动转盘与微螺丝、深陷黑玻璃 OLED 计时窗与集成暖琥珀点阵 LED VU 电平表、
 *   以及 3 枚带 1dp 机械暗缝、实体垂直侧壁、1px 顶部亮倒角与 2.5dp 物理按压行程的 TP-7 立体机械方块键；
 * - 相纸最底缘紧凑整合 3 枚实体材质色票与极简物理存图/分享/删除图标按钮（全部 >= 48dp 触控热区、零渐隐组件）。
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
) {
    val scrollState = rememberScrollState()
    val postmarkDate = remember(record.timestampMillis) {
        PostcardFlipAndCassetteContract.formatPostmarkDate(record.timestampMillis)
    }
    val postmarkLocation = remember(record.location) {
        PostcardFlipAndCassetteContract.formatPostmarkLocation(record.location)
    }
    val cardShape = RoundedCornerShape(18.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = (safeArea.startDp + 14f).dp,
                end = (safeArea.endDp + 14f).dp,
                top = (safeArea.topDp + 10f).dp,
                bottom = (safeArea.bottomDp + 12f).dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // 单一连续重磅棉麻相纸载体（3.5dp 实体纸张挤压厚度 + 摄影棚双层接触影与柔投影）
        Column(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    val corner = CornerRadius(18.dp.toPx(), 18.dp.toPx())
                    // 1. 摄影棚桌面柔和扩散投影
                    drawRoundRect(
                        color = Color(0xFF473B2D).copy(alpha = 0.13f),
                        topLeft = Offset(4.dp.toPx(), 12.dp.toPx()),
                        size = Size(w + 2.dp.toPx(), h + 4.dp.toPx()),
                        cornerRadius = CornerRadius(22.dp.toPx(), 22.dp.toPx()),
                    )
                    // 2. 紧贴纸张底缘的接触影 AO
                    drawRoundRect(
                        color = Color(0xFF2B231A).copy(alpha = 0.16f),
                        topLeft = Offset(1.5.dp.toPx(), 3.5.dp.toPx()),
                        size = Size(w, h),
                        cornerRadius = corner,
                    )
                    // 3. 3.5dp 重磅无酸相纸右侧与底侧实体层压纸边
                    val edgeThickness = 3.5.dp.toPx()
                    drawRoundRect(
                        color = Color(0xFFDAD0C0),
                        topLeft = Offset(edgeThickness, edgeThickness),
                        size = Size(w - edgeThickness * 0.4f, h - edgeThickness * 0.4f),
                        cornerRadius = corner,
                    )
                }
                .clip(cardShape)
                .postcardCottonPaperBackground(warmth = 0.34f)
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    val corner = CornerRadius(18.dp.toPx(), 18.dp.toPx())
                    // 左上 1px 切纸亮脊 + 右下微暗纸边收口
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.90f),
                                Color.Transparent,
                                Color(0xFFC2B5A2).copy(alpha = 0.62f),
                            ),
                            start = Offset.Zero,
                            end = Offset(w, h),
                        ),
                        cornerRadius = corner,
                        style = Stroke(width = 1.1.dp.toPx()),
                    )
                },
        ) {
            // 顶部极简压印操作行（直接落于相纸顶部，零独立白卡容器）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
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

            // 极细无墨压痕分割线
            DebossedPaperHairline(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            )

            // 主连续相纸黄金比例排版区：按整张明信片可用高度自然分配（舒展棉纸横线书写区 + 中下嵌合「像诉 · VOICE」模块 + 底缘材质色票与 3D 机械功能键），彻底消除底部 35% 尴尬留白
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                val viewportBodyHeight = maxHeight
                val writingMinHeight = (viewportBodyHeight - 368.dp).coerceAtLeast(144.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .heightIn(min = viewportBodyHeight)
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    // 1. 相纸上半部：舒展无墨压痕横线棉纸手写区（按整卡高度自然舒展，充盈 6~8 行格线）
                    UnifiedCottonWritingArea(
                        postmarkDate = postmarkDate,
                        postmarkLocation = postmarkLocation,
                        rarity = resolvedRarity,
                        storyDraft = storyDraft,
                        isStorySaving = isStorySaving,
                        minWritingFieldHeight = writingMinHeight,
                        onStoryChanged = onStoryChanged,
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // 2. 相纸中下部：无缝嵌入的「像诉 · VOICE」阳极铝微型语音录制模块
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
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
                        )

                        // 3. 相纸最底缘整合区：极简 EXIF 参数 + 3 枚 3D 材质圆片色票 + 存图/分享/删除 3D 精工机械键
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

@Composable
private fun DebossedPaperHairline(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.height(2.dp)) {
        drawLine(
            color = Color(0xFFB5A894).copy(alpha = 0.45f),
            start = Offset(0f, 0.5.dp.toPx()),
            end = Offset(size.width, 0.5.dp.toPx()),
            strokeWidth = 0.75.dp.toPx(),
        )
        drawLine(
            color = Color.White.copy(alpha = 0.78f),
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
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressDrop by animateDpAsState(
        targetValue = if (isPressed) 1.8.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "postcard_top_action_drop",
    )
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // 统一 TP-7 3D 精工机械键帽语言：1px 暗缝 + 2.2dp 垂直侧壁 + 顶部 1px 亮倒角 + 真实按压行程
        Row(
            modifier = Modifier
                .drawBehind {
                    val r = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                    val dy = pressDrop.toPx()
                    val wall = 2.2.dp.toPx()
                    // 1px 深色机械装配暗缝
                    drawRoundRect(
                        color = Color(0xFF2E2923).copy(alpha = 0.34f),
                        topLeft = Offset(-0.8.dp.toPx(), -0.8.dp.toPx()),
                        size = Size(size.width + 1.6.dp.toPx(), size.height + wall + 1.4.dp.toPx()),
                        cornerRadius = CornerRadius(9.8.dp.toPx(), 9.8.dp.toPx()),
                    )
                    // 3D 垂直机加工侧壁
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFFCFC5B6), Color(0xFFB7AC9A)),
                        ),
                        topLeft = Offset(0f, wall),
                        size = size,
                        cornerRadius = r,
                    )
                    // 拉丝奶白阳极铝键面
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFFFCF9F2), Color(0xFFEDE5D7)),
                        ),
                        topLeft = Offset(0f, dy),
                        size = size,
                        cornerRadius = r,
                    )
                    // 1px 顶部亮倒角高光
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.94f), Color.Transparent),
                        ),
                        topLeft = Offset(0.4.dp.toPx(), dy + 0.4.dp.toPx()),
                        size = Size(size.width - 0.8.dp.toPx(), size.height - 0.8.dp.toPx()),
                        cornerRadius = r,
                        style = Stroke(width = 0.9.dp.toPx()),
                    )
                }
                .padding(horizontal = 13.dp, vertical = 7.dp),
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
    minWritingFieldHeight: androidx.compose.ui.unit.Dp = 156.dp,
    onStoryChanged: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 极简日期与地点盲压印行（彻底去除廉价蓝圈邮戳与齿孔邮票）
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

        // 直接印于重磅棉纸上的无墨压痕横线手写区（按整卡高度自然舒展，消除底部空白）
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
                    // 无墨凹痕暗线
                    drawLine(
                        color = Color(0xFFBFB3A0).copy(alpha = 0.42f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 0.75.dp.toPx(),
                    )
                    // 凹痕下唇极细受光亮线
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

        // 极轻保存状态提示
        Text(
            text = if (isStorySaving) "正在保存字迹…" else if (storyDraft.isNotBlank()) "已自动保存于相纸背面" else "轻触纸面开始书写",
            color = Color(0xFF9B9182),
            fontSize = 10.5.sp,
        )
    }
}

/**
 * Teenage Engineering TP-7 / Braun 风格微型阳极氧化铝语音录制模块（无缝内嵌于棉麻相纸下半部）：
 * - 1.5dp 深暗机械安装接缝 + 顶部内唇投影，真实呈现金属机身嵌入重磅相纸的工业装配感；
 * - AGSL [Tp7VoiceDeckShader] 喷砂拉丝阳极铝面板 + 沉孔 CNC 径向拉丝银铝电动转盘与微螺丝；
 * - 深陷黑玻璃 OLED 计时窗（`00:00` 等宽 `tnum`）+ 同窗集成暖琥珀/珊瑚点阵 LED VU 电平表；
 * - 3 枚真 3D TP-7 机械方块键（1dp 暗缝 + 立体垂直侧壁 + 1px 顶部亮倒角 + 2.5dp 按压行程，无扁平文字胶囊）。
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
) {
    val chassisShader = remember { Tp7VoiceDeckShader.createChassisShaderOrNull() }
    val chassisBrush = remember(chassisShader) { chassisShader?.let(::ShaderBrush) }
    val turntableShader = remember { Tp7VoiceDeckShader.createTurntableShaderOrNull() }
    val turntableBrush = remember(turntableShader) { turntableShader?.let(::ShaderBrush) }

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
        else -> Color(0xFF63605B)
    }
    val unavailableHint = remember(phase) {
        PostcardFlipAndCassetteContract.computeUnavailableHint(phase)
    }
    val moduleShape = RoundedCornerShape(14.dp)

    // 外层 1.5dp 深暗机械安装凹槽（无缝咬合进棉纸平面）
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val r = CornerRadius(15.5.dp.toPx(), 15.5.dp.toPx())
                // 下方纸面 1px 受光回弹唇线
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.85f),
                    topLeft = Offset(0f, 1.4.dp.toPx()),
                    size = size,
                    cornerRadius = r,
                )
                // 1.5dp 精密深暗装配安装槽
                drawRoundRect(
                    color = Color(0xFF2B2620).copy(alpha = 0.78f),
                    topLeft = Offset(-1.5.dp.toPx(), -1.5.dp.toPx()),
                    size = Size(size.width + 3.dp.toPx(), size.height + 3.dp.toPx()),
                    cornerRadius = r,
                )
            }
            .clip(moduleShape)
            .drawBehind {
                val w = size.width.coerceAtLeast(2f)
                val h = size.height.coerceAtLeast(2f)
                if (chassisShader != null && chassisBrush != null) {
                    chassisShader.setFloatUniform("uResolution", w, h)
                    chassisShader.setFloatUniform("uTilt", 0f, 0f)
                    drawRect(brush = chassisBrush)
                } else {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFFE8E5DF), Color(0xFFD6D2CA)),
                        ),
                    )
                }
            }
            .padding(12.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            // 上半区：左侧沉孔 CNC 径向拉丝银铝电动转盘 + 右侧深陷黑玻璃 OLED 计时窗与点阵 LED VU
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 沉孔 CNC 电动铝转盘（Braun / TP-7 标志性圆盘）
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(84.dp)
                        .drawBehind {
                            val r = size.minDimension * 0.5f
                            // 深沉 CNC 沉孔井壁暗影 + 右下反光倒角
                            drawCircle(
                                color = Color.White.copy(alpha = 0.65f),
                                radius = r + 1.2.dp.toPx(),
                                center = Offset(center.x + 0.7.dp.toPx(), center.y + 0.9.dp.toPx()),
                            )
                            drawCircle(
                                color = Color(0xFF1F1D1A).copy(alpha = 0.85f),
                                radius = r + 0.8.dp.toPx(),
                                center = center,
                            )
                        }
                        .padding(3.5.dp),
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width.coerceAtLeast(2f)
                        val h = size.height.coerceAtLeast(2f)
                        val angleRad = (reelAngleDeg * PI / 180.0).toFloat()
                        if (turntableShader != null && turntableBrush != null) {
                            turntableShader.setFloatUniform("uResolution", w, h)
                            turntableShader.setFloatUniform("uAngleRad", angleRad)
                            turntableShader.setFloatUniform("uTilt", 0f, 0f)
                            drawCircle(brush = turntableBrush)
                        } else {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color(0xFFF6F5F2), Color(0xFFC9C5BD)),
                                ),
                            )
                        }
                        // 旋转微刻指示刻线（清晰传达录放旋转状态）
                        val r = size.minDimension * 0.5f
                        rotate(degrees = reelAngleDeg, pivot = center) {
                            drawLine(
                                color = if (phase == CassetteDeckPhase.RECORDING) Color(0xFFFF5A3D) else Color(0xFF3A3733),
                                start = Offset(center.x, center.y - r * 0.38f),
                                end = Offset(center.x, center.y - r * 0.84f),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }

                // 右侧：深陷黑玻璃 OLED 计时器 + 集成暖琥珀/珊瑚点阵 LED VU 电平窗
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // 机身面板微蚀刻型号标识与物理状态微灯
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(statusDotColor),
                            )
                            Text(
                                text = "像诉 · VOICE",
                                style = TextStyle(
                                    fontFamily = LifeFonts.TechMono,
                                    color = Color(0xFF5A5650),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 1.1.sp,
                                ),
                            )
                        }
                        Text(
                            text = when (phase) {
                                CassetteDeckPhase.RECORDING -> "录音"
                                CassetteDeckPhase.PLAYING -> "播放"
                                CassetteDeckPhase.PAUSED -> "暂停"
                                CassetteDeckPhase.IDLE_RECORDED -> "就绪"
                                else -> "待机"
                            },
                            style = TextStyle(
                                fontFamily = LifeFonts.TechMono,
                                color = if (phase == CassetteDeckPhase.RECORDING) Color(0xFFD9442A) else Color(0xFF706B63),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.8.sp,
                            ),
                        )
                    }

                    // 深陷黑玻璃 OLED 显示窗（计时 + 点阵 LED VU 合二为一）
                    val oledShape = RoundedCornerShape(8.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .drawBehind {
                                val r = CornerRadius(8.5.dp.toPx(), 8.5.dp.toPx())
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.72f),
                                    topLeft = Offset(0f, 1.dp.toPx()),
                                    size = size,
                                    cornerRadius = r,
                                )
                                drawRoundRect(
                                    color = Color(0xFF101113),
                                    topLeft = Offset(-0.8.dp.toPx(), -0.8.dp.toPx()),
                                    size = Size(size.width + 1.6.dp.toPx(), size.height + 1.6.dp.toPx()),
                                    cornerRadius = r,
                                )
                            }
                            .clip(oledShape)
                            .background(Color(0xFF141517))
                            .drawBehind {
                                // 黑玻璃顶部内阴影 + 微弱斜向光学反光
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent),
                                        startY = 0f,
                                        endY = 8.dp.toPx(),
                                    ),
                                )
                                drawRect(
                                    brush = Brush.linearGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = 0.08f),
                                            Color.Transparent,
                                            Color.Transparent,
                                        ),
                                        start = Offset.Zero,
                                        end = Offset(size.width * 0.75f, size.height),
                                    ),
                                )
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Text(
                            text = timerText,
                            style = TextStyle(
                                fontFamily = LifeFonts.TechMono,
                                color = if (phase == CassetteDeckPhase.RECORDING) {
                                    Color(0xFFFF6D52)
                                } else {
                                    Color(0xFFF6C667)
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 1.2.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            maxLines = 1,
                        )

                        // 集成于黑玻璃内的暖琥珀/珊瑚微点阵 LED VU 电平条
                        val safeBars = if (vuBars.isEmpty()) {
                            List(PostcardFlipAndCassetteContract.DEFAULT_VU_BAR_COUNT) { 0.06f }
                        } else {
                            vuBars
                        }
                        val isLive = phase == CassetteDeckPhase.RECORDING || phase == CassetteDeckPhase.PLAYING
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(16.dp),
                        ) {
                            val cols = safeBars.size.coerceAtLeast(1)
                            val rows = 4
                            val gapX = 3.dp.toPx()
                            val gapY = 2.dp.toPx()
                            val cellW = ((size.width - gapX * (cols - 1)) / cols).coerceAtLeast(2f)
                            val cellH = ((size.height - gapY * (rows - 1)) / rows).coerceAtLeast(2f)
                            for (c in 0 until cols) {
                                val level = safeBars[c].coerceIn(0.06f, 1f)
                                val litRows = if (isLive) (level * rows).toInt().coerceIn(1, rows) else 0
                                for (r in 0 until rows) {
                                    val rowFromBottom = rows - 1 - r
                                    val isLit = rowFromBottom < litRows
                                    val ledColor = when {
                                        !isLit -> Color(0xFF2B2A28)
                                        c >= cols - 2 || rowFromBottom == rows - 1 -> Color(0xFFFF6347)
                                        else -> Color(0xFFF4B942)
                                    }
                                    drawRoundRect(
                                        color = ledColor,
                                        topLeft = Offset(c * (cellW + gapX), r * (cellH + gapY)),
                                        size = Size(cellW, cellH),
                                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 下半区：3 枚真 3D TP-7 机械方块键（1dp 机械暗缝 + 立体垂直侧壁 + 1px 顶部亮倒角 + 2.5dp 物理按压行程）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Tp7MechanicalKey(
                    keyKind = Tp7KeyKind.RECORD,
                    contentDesc = if (phase == CassetteDeckPhase.RECORDING) "停止录音" else "开始录音",
                    isLatched = phase == CassetteDeckPhase.RECORDING,
                    isEnabled = true,
                    onClick = onToggleRecord,
                    modifier = Modifier.weight(1f),
                )
                Tp7MechanicalKey(
                    keyKind = if (phase == CassetteDeckPhase.PLAYING) Tp7KeyKind.PAUSE else Tp7KeyKind.PLAY,
                    contentDesc = if (phase == CassetteDeckPhase.PLAYING) "暂停语音" else "播放语音",
                    isLatched = phase == CassetteDeckPhase.PLAYING,
                    isEnabled = hasVoiceMemo && phase != CassetteDeckPhase.RECORDING,
                    onClick = onTogglePlayPause,
                    modifier = Modifier.weight(1f),
                )
                Tp7MechanicalKey(
                    keyKind = Tp7KeyKind.STOP_RESET,
                    contentDesc = "重录或清除语音",
                    isLatched = false,
                    isEnabled = hasVoiceMemo && phase != CassetteDeckPhase.RECORDING,
                    onClick = onReRecordOrDeleteVoice,
                    modifier = Modifier.weight(1f),
                )
            }

            if (unavailableHint != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF2B2622).copy(alpha = 0.08f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = unavailableHint,
                        color = Color(0xFF8C3B2B),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }
            }
        }
    }
}

private enum class Tp7KeyKind {
    RECORD,
    PLAY,
    PAUSE,
    STOP_RESET,
}

/**
 * Teenage Engineering TP-7 实体 3D 机械方块键：
 * - 1dp  razor 深暗机械缝；
 * - 垂直 3D 实体侧壁厚度；
 * - 1px 顶部高光倒角脊线；
 * - 2.5dp 真实按压行程下沉（`animateDpAsState`）；
 * - 纯物理蚀刻图标（录音珊瑚凹点 / 播放蚀刻三角 / 暂停双杠 / 重录蚀刻方块），零扁平文字胶囊，>= 48dp 触控热区。
 */
@Composable
private fun Tp7MechanicalKey(
    keyKind: Tp7KeyKind,
    contentDesc: String,
    isLatched: Boolean,
    isEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val travelDp by animateDpAsState(
        targetValue = when {
            isPressed -> 2.5.dp
            isLatched -> 1.8.dp
            else -> 0.dp
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 680f),
        label = "tp7_key_travel_$keyKind",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(48.dp)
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
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val seamPx = 1.dp.toPx()
            val wallPx = 3.2.dp.toPx()
            val travelPx = travelDp.toPx()
            val wellCorner = CornerRadius(9.dp.toPx(), 9.dp.toPx())
            val keyCorner = CornerRadius(7.5.dp.toPx(), 7.5.dp.toPx())

            // 1. 1dp 深暗 CNC 机械键槽缝
            drawRoundRect(
                color = Color(0xFF23211E).copy(alpha = 0.85f),
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = wellCorner,
            )

            // 2. 实体键帽垂直侧壁（未按下时显露 3.2dp 立体金属侧壁）
            val keyW = (w - seamPx * 2f).coerceAtLeast(2f)
            val keyH = (h - seamPx * 2f - wallPx).coerceAtLeast(2f)
            drawRoundRect(
                color = Color(0xFFABA69E),
                topLeft = Offset(seamPx, seamPx + wallPx),
                size = Size(keyW, keyH),
                cornerRadius = keyCorner,
            )

            // 3. 键帽顶面（按压或锁定时真实物理下沉 travelPx）
            val topY = seamPx + travelPx
            val faceColors = when {
                isLatched && keyKind == Tp7KeyKind.RECORD -> listOf(Color(0xFFECE6DD), Color(0xFFDFD8CD))
                isEnabled -> listOf(Color(0xFFF6F4EF), Color(0xFFE7E3DC), Color(0xFFDCD7CE))
                else -> listOf(Color(0xFFE4E0D9), Color(0xFFD9D5CD))
            }
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = faceColors,
                    startY = topY,
                    endY = topY + keyH,
                ),
                topLeft = Offset(seamPx, topY),
                size = Size(keyW, keyH),
                cornerRadius = keyCorner,
            )

            // 4. 顶部 1px 精密倒角高光线
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isEnabled) 0.94f else 0.55f),
                        Color.Transparent,
                        Color(0xFF8E8980).copy(alpha = 0.35f),
                    ),
                    startY = topY,
                    endY = topY + keyH,
                ),
                topLeft = Offset(seamPx + 0.5f, topY + 0.5f),
                size = Size((keyW - 1f).coerceAtLeast(1f), (keyH - 1f).coerceAtLeast(1f)),
                cornerRadius = keyCorner,
                style = Stroke(width = 0.95.dp.toPx()),
            )

            // 5. 键帽中央精密凹刻/蚀刻工业图标
            val cx = w * 0.5f
            val cy = topY + keyH * 0.5f
            val iconAlpha = if (isEnabled) 0.92f else 0.34f
            when (keyKind) {
                Tp7KeyKind.RECORD -> {
                    val dotR = 5.5.dp.toPx()
                    // 凹坑底部亮唇
                    drawCircle(
                        color = Color.White.copy(alpha = 0.75f),
                        radius = dotR + 0.7.dp.toPx(),
                        center = Offset(cx, cy + 0.7.dp.toPx()),
                    )
                    // 珊瑚红凹点（录音激活时点亮）
                    drawCircle(
                        color = if (isLatched) Color(0xFFFF4A2E) else Color(0xFFE5533D),
                        radius = dotR,
                        center = Offset(cx, cy),
                    )
                    if (isLatched) {
                        drawCircle(
                            color = Color(0xFFFFB2A3).copy(alpha = 0.55f),
                            radius = dotR * 0.42f,
                            center = Offset(cx - 1.2.dp.toPx(), cy - 1.2.dp.toPx()),
                        )
                    }
                }
                Tp7KeyKind.PLAY -> {
                    val triSize = 5.8.dp.toPx()
                    val triPath = Path().apply {
                        moveTo(cx - triSize * 0.65f, cy - triSize * 0.85f)
                        lineTo(cx + triSize * 0.95f, cy)
                        lineTo(cx - triSize * 0.65f, cy + triSize * 0.85f)
                        close()
                    }
                    drawPath(
                        path = triPath,
                        color = Color(0xFF33302C).copy(alpha = iconAlpha),
                    )
                }
                Tp7KeyKind.PAUSE -> {
                    val barW = 2.6.dp.toPx()
                    val barH = 9.5.dp.toPx()
                    val barGap = 3.2.dp.toPx()
                    drawRoundRect(
                        color = Color(0xFF33302C).copy(alpha = iconAlpha),
                        topLeft = Offset(cx - barGap * 0.5f - barW, cy - barH * 0.5f),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                    )
                    drawRoundRect(
                        color = Color(0xFF33302C).copy(alpha = iconAlpha),
                        topLeft = Offset(cx + barGap * 0.5f, cy - barH * 0.5f),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                    )
                }
                Tp7KeyKind.STOP_RESET -> {
                    val sq = 8.8.dp.toPx()
                    drawRoundRect(
                        color = Color(0xFF33302C).copy(alpha = iconAlpha),
                        topLeft = Offset(cx - sq * 0.5f, cy - sq * 0.5f),
                        size = Size(sq, sq),
                        cornerRadius = CornerRadius(1.6.dp.toPx(), 1.6.dp.toPx()),
                    )
                }
            }
        }
    }
}

/**
 * 相纸最底缘紧凑整合控制区（与上方手写区和 TP-7 语音模块共享同一张重磅棉麻相纸，绝无独立白卡边框）：
 * - 极简 EXIF 参数盲压印；
 * - 3 枚实体相卡载体材质色票（拍立得厚卡 / 磨砂亚克力 / 糖果搪瓷）；
 * - 3 枚极简物理蚀刻操作图标按钮（存相册 / 分享 / 删除，全部 >= 48dp 热区与完整中文 TalkBack）。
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

        // 极简盲压印参数行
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

        // 底缘单行整合：左侧 3 枚实体材质色票 + 右侧 3 枚极简物理图标（存相册 / 分享 / 删除）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExhibitMatTheme.entries.forEach { theme ->
                    val isSelected = theme == currentMatTheme
                    val swatchInteraction = remember(theme) { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .semantics(mergeDescendants = true) {
                                role = Role.Button
                                selected = isSelected
                                contentDescription = AccessibilitySemanticsContract.buildFrameSwatchDescription(
                                    materialName = theme.materialLabel,
                                    isSelected = isSelected,
                                )
                            }
                            .clickable(
                                interactionSource = swatchInteraction,
                                indication = null,
                                onClick = { onSelectMatTheme(theme) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        // 3D 金属凹槽外环 + 对应实体材质（棉纸纤维 / 亚克力光学折光 / 奶油陶瓷釉面）立体圆片
                        Canvas(modifier = Modifier.size(30.dp)) {
                            val r = size.minDimension * 0.5f
                            val innerR = r - 3.6.dp.toPx()
                            // 1. 凹槽底唇 1px 受光回弹白环
                            drawCircle(
                                color = Color.White.copy(alpha = 0.88f),
                                radius = r,
                                center = Offset(center.x + 0.5.dp.toPx(), center.y + 0.9.dp.toPx()),
                            )
                            // 2. 金属沉孔凹槽深环
                            drawCircle(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFF3E362D).copy(alpha = if (isSelected) 0.72f else 0.36f),
                                        Color(0xFFACA08F).copy(alpha = 0.45f),
                                    ),
                                    start = Offset.Zero,
                                    end = Offset(size.width, size.height),
                                ),
                                radius = r - 0.6.dp.toPx(),
                                center = center,
                            )
                            // 3. 3D 材质实体圆片
                            val discBrush = when (theme.frameStyle) {
                                MuseumFrameStyle.WALNUT -> Brush.radialGradient(
                                    colors = listOf(Color(0xFFFFFDF8), Color(0xFFF3ECE0), Color(0xFFDED3C0)),
                                    center = Offset(center.x - innerR * 0.32f, center.y - innerR * 0.32f),
                                    radius = innerR * 1.45f,
                                )
                                MuseumFrameStyle.MATTE_EBONY -> Brush.linearGradient(
                                    colors = listOf(Color(0xFFFFFFFF), Color(0xFFDCE8F6), Color(0xFFAABBD2)),
                                    start = Offset(center.x - innerR, center.y - innerR),
                                    end = Offset(center.x + innerR, center.y + innerR),
                                )
                                MuseumFrameStyle.BRUSHED_BRONZE -> Brush.radialGradient(
                                    colors = listOf(Color(0xFFFFFBF2), Color(0xFFF2E2CC), Color(0xFFD6BCA0)),
                                    center = Offset(center.x - innerR * 0.38f, center.y - innerR * 0.38f),
                                    radius = innerR * 1.38f,
                                )
                            }
                            drawCircle(
                                brush = discBrush,
                                radius = innerR,
                                center = center,
                            )
                            // 材质微观特征高光（亚克力斜向折光条 / 陶瓷釉面点高光 / 棉纸顶棱亮弧）
                            when (theme.frameStyle) {
                                MuseumFrameStyle.MATTE_EBONY -> {
                                    drawLine(
                                        color = Color.White.copy(alpha = 0.85f),
                                        start = Offset(center.x - innerR * 0.48f, center.y - innerR * 0.20f),
                                        end = Offset(center.x + innerR * 0.20f, center.y - innerR * 0.52f),
                                        strokeWidth = 1.6.dp.toPx(),
                                        cap = StrokeCap.Round,
                                    )
                                }
                                MuseumFrameStyle.BRUSHED_BRONZE -> {
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.82f),
                                        radius = innerR * 0.26f,
                                        center = Offset(center.x - innerR * 0.34f, center.y - innerR * 0.34f),
                                    )
                                }
                                MuseumFrameStyle.WALNUT -> {
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.65f),
                                        radius = innerR - 0.6.dp.toPx(),
                                        center = center,
                                        style = Stroke(width = 0.8.dp.toPx()),
                                    )
                                }
                            }
                            // 选中态精密金属外锁环
                            if (isSelected) {
                                drawCircle(
                                    color = XiangsuChicPalette.SoftCoral,
                                    radius = r - 0.6.dp.toPx(),
                                    center = center,
                                    style = Stroke(width = 1.8.dp.toPx()),
                                )
                            }
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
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
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val dropDp by animateDpAsState(
        targetValue = if (isPressed) 1.8.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "cotton_edge_icon_drop_$kind",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = contentDesc
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        // 统一 TP-7 3D 精工机械按键：1px 深暗机械缝 + 2.4dp 实体侧壁 + 顶部 1px 亮倒角 + 按压行程
        Canvas(modifier = Modifier.size(36.dp)) {
            val w = size.width
            val h = size.height
            val dy = dropDp.toPx()
            val wall = 2.4.dp.toPx()
            val keyH = h - wall
            val r = CornerRadius(9.dp.toPx(), 9.dp.toPx())
            // 1px 深色机械装配暗缝
            drawRoundRect(
                color = Color(0xFF2E2923).copy(alpha = 0.34f),
                topLeft = Offset(-0.8.dp.toPx(), -0.8.dp.toPx()),
                size = Size(w + 1.6.dp.toPx(), h + 1.4.dp.toPx()),
                cornerRadius = CornerRadius(9.8.dp.toPx(), 9.8.dp.toPx()),
            )
            // 3D 垂直机加工侧壁
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFCFC5B6), Color(0xFFB7AC9A)),
                ),
                topLeft = Offset(0f, wall),
                size = Size(w, keyH),
                cornerRadius = r,
            )
            // 奶白阳极铝键面
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFFCF9F2), Color(0xFFEDE5D7)),
                ),
                topLeft = Offset(0f, dy),
                size = Size(w, keyH),
                cornerRadius = r,
            )
            // 1px 顶部亮倒角高光
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.94f), Color.Transparent),
                ),
                topLeft = Offset(0.4.dp.toPx(), dy + 0.4.dp.toPx()),
                size = Size(w - 0.8.dp.toPx(), keyH - 0.8.dp.toPx()),
                cornerRadius = r,
                style = Stroke(width = 0.9.dp.toPx()),
            )

            val cx = w * 0.5f
            val cy = dy + keyH * 0.5f
            val col = tint.copy(alpha = if (enabled) 0.90f else 0.35f)
            val stroke = 1.4.dp.toPx()
            when (kind) {
                EdgeActionIconKind.SAVE -> {
                    // 向下存入托盘物理图标
                    drawLine(col, Offset(cx, cy - 5.dp.toPx()), Offset(cx, cy + 2.5.dp.toPx()), stroke, StrokeCap.Round)
                    drawLine(col, Offset(cx - 3.2.dp.toPx(), cy - 0.5.dp.toPx()), Offset(cx, cy + 2.8.dp.toPx()), stroke, StrokeCap.Round)
                    drawLine(col, Offset(cx + 3.2.dp.toPx(), cy - 0.5.dp.toPx()), Offset(cx, cy + 2.8.dp.toPx()), stroke, StrokeCap.Round)
                    drawLine(col, Offset(cx - 5.dp.toPx(), cy + 5.2.dp.toPx()), Offset(cx + 5.dp.toPx(), cy + 5.2.dp.toPx()), stroke, StrokeCap.Round)
                }
                EdgeActionIconKind.SHARE -> {
                    // 向上分享箭头物理图标
                    drawLine(col, Offset(cx, cy + 4.dp.toPx()), Offset(cx, cy - 4.5.dp.toPx()), stroke, StrokeCap.Round)
                    drawLine(col, Offset(cx - 3.2.dp.toPx(), cy - 1.4.dp.toPx()), Offset(cx, cy - 4.8.dp.toPx()), stroke, StrokeCap.Round)
                    drawLine(col, Offset(cx + 3.2.dp.toPx(), cy - 1.4.dp.toPx()), Offset(cx, cy - 4.8.dp.toPx()), stroke, StrokeCap.Round)
                    drawLine(col, Offset(cx - 5.dp.toPx(), cy + 5.2.dp.toPx()), Offset(cx + 5.dp.toPx(), cy + 5.2.dp.toPx()), stroke, StrokeCap.Round)
                }
                EdgeActionIconKind.DELETE -> {
                    // 极简垃圾桶/移除物理图标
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
