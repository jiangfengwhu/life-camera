package com.lifecamera.app.ui.museum

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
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
 * - 若该照片已写信或已留声，在折角内侧点亮一枚极小珊瑚橘/奶黄标记点。
 */
@Composable
internal fun FrontPhotoPageCurlHint(
    hasStoryOrVoice: Boolean,
    onFlipToBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = if (hasStoryOrVoice) {
                    "翻面查看明信片信件与留声磁带"
                } else {
                    "翻面写信与留声"
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onFlipToBack,
            )
            .padding(6.dp),
        contentAlignment = Alignment.BottomEnd,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .shadow(
                    elevation = 8.dp,
                    shape = RoundedCornerShape(topStart = 20.dp, bottomEnd = 10.dp, topEnd = 6.dp, bottomStart = 6.dp),
                    ambientColor = XiangsuChicPalette.AiryWarmShadow.copy(alpha = 0.28f),
                    spotColor = XiangsuChicPalette.AiryWarmShadow.copy(alpha = 0.30f),
                )
                .clip(RoundedCornerShape(topStart = 20.dp, bottomEnd = 10.dp, topEnd = 6.dp, bottomStart = 6.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFFFFEFB),
                            Color(0xFFF6EFE3),
                            Color(0xFFE7DCCA),
                        ),
                    ),
                )
                .border(
                    width = 0.9.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.95f),
                            XiangsuChicPalette.CreamBorder,
                            Color(0xFFC7B9A4),
                        ),
                    ),
                    shape = RoundedCornerShape(topStart = 20.dp, bottomEnd = 10.dp, topEnd = 6.dp, bottomStart = 6.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                // 1. 卷起纸角下方投射的深暖灰三角暗影
                val underShadowPath = Path().apply {
                    moveTo(w * 0.08f, h)
                    lineTo(w, h * 0.08f)
                    lineTo(w, h)
                    close()
                }
                drawPath(
                    path = underShadowPath,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF5D5042).copy(alpha = 0.26f),
                            Color(0xFF8C7B68).copy(alpha = 0.14f),
                            Color(0xFFEFE8DC).copy(alpha = 0.72f),
                        ),
                        start = Offset(w * 0.12f, h * 0.88f),
                        end = Offset(w, h),
                    ),
                )
                // 2. 实体相纸卷曲折角本体（带圆柱曲率高光带）
                val curlPath = Path().apply {
                    moveTo(w * 0.16f, h)
                    quadraticTo(w * 0.42f, h * 0.42f, w, h * 0.16f)
                    lineTo(w, h)
                    close()
                }
                drawPath(
                    path = curlPath,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFFCF7EE),
                            Color(0xFFFFFFFF),
                            Color(0xFFEAE1D2),
                            Color(0xFFD4C7B3),
                        ),
                        start = Offset(w * 0.22f, h * 0.78f),
                        end = Offset(w, h),
                    ),
                )
                // 3. 卷角曲面高光脊线
                drawLine(
                    color = Color.White.copy(alpha = 0.92f),
                    start = Offset(w * 0.18f, h * 0.95f),
                    end = Offset(w * 0.95f, h * 0.18f),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                // 极简翻页弯弧图标
                val arcCenter = Offset(w * 0.38f, h * 0.38f)
                val r = w * 0.15f
                drawArc(
                    color = XiangsuChicPalette.WarmGraphite.copy(alpha = 0.80f),
                    startAngle = 195f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(arcCenter.x - r, arcCenter.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
                )
                // 箭头尖端
                val tipX = arcCenter.x + r * 0.82f
                val tipY = arcCenter.y - r * 0.32f
                drawLine(
                    color = XiangsuChicPalette.WarmGraphite.copy(alpha = 0.80f),
                    start = Offset(tipX - 3.dp.toPx(), tipY - 1.dp.toPx()),
                    end = Offset(tipX, tipY),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = XiangsuChicPalette.WarmGraphite.copy(alpha = 0.80f),
                    start = Offset(tipX - 0.5.dp.toPx(), tipY - 3.5.dp.toPx()),
                    end = Offset(tipX, tipY),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                // 若已有信件或留声，点亮一枚立体糖果珊瑚橘釉面圆点
                if (hasStoryOrVoice) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFFB2A6),
                                XiangsuChicPalette.SoftCoral,
                                Color(0xFFD65341),
                            ),
                            center = Offset(w * 0.72f, h * 0.72f),
                            radius = 4.dp.toPx(),
                        ),
                        radius = 3.4.dp.toPx(),
                        center = Offset(w * 0.74f, h * 0.74f),
                    )
                }
            }
        }
    }
}

/**
 * 详情页背面：「像诉」实体棉纸明信片 + 韩系精致拟物微型磁带录音机 + 元数据与微操作页脚。
 *
 * 视觉与交互红线：
 * - 暖奶油手造棉纸（AGSL [postcardCottonPaperBackground]，零导数，Premultiplied Alpha）；
 * - 严格使用 `safeArea.bottomDp` 适配导航栏与 IME 键盘（绝不链式叠加 `.navigationBarsPadding().imePadding()`）；
 * - 零 `fadeIn`/`fadeOut`/`Crossfade`；全部交互热区 `>= 48dp`。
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
    val cardShape = RoundedCornerShape(22.dp)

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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .shadow(
                    elevation = 18.dp,
                    shape = cardShape,
                    ambientColor = XiangsuChicPalette.AiryWarmShadow.copy(alpha = 0.22f),
                    spotColor = XiangsuChicPalette.AiryWarmShadow.copy(alpha = 0.26f),
                )
                .clip(cardShape)
                .postcardCottonPaperBackground(
                    warmth = 0.30f,
                )
                .border(
                    width = 1.35.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.96f),
                            XiangsuChicPalette.CreamBorder.copy(alpha = 0.76f),
                            Color(0xFFC5B8A5).copy(alpha = 0.84f),
                        ),
                    ),
                    shape = cardShape,
                ),
        ) {
            // 顶部极简翻面与旧版手账轻量入口条
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PostcardTopActionChip(
                    label = "翻回正面",
                    accentColor = XiangsuChicPalette.WarmGraphite,
                    showIndicatorDot = false,
                    onClick = onFlipToFront,
                )
                PostcardTopActionChip(
                    label = if (hasJournalContent) "手账图层" else "手账画笔",
                    accentColor = XiangsuChicPalette.ButterYellowDeep,
                    showIndicatorDot = hasJournalContent,
                    onClick = onOpenLegacyJournal,
                )
            }

            // 细棉线分割
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .height(0.75.dp)
                    .background(XiangsuChicPalette.CreamHairline),
            )

            // 主滚动内容区：上半部分实体明信片写信 + 下半部分拟物微型磁带机 + 页脚元数据与微操作
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // 1. 明信片上半部：邮戳 + 齿孔邮票框 + 横线棉纸写信区
                PostcardWritingSection(
                    postmarkDate = postmarkDate,
                    postmarkLocation = postmarkLocation,
                    rarity = resolvedRarity,
                    storyDraft = storyDraft,
                    isStorySaving = isStorySaving,
                    onStoryChanged = onStoryChanged,
                )

                // 2. 明信片下半部：韩系精致拟物微型磁带录音机（双卷轴 + VU 电平 + 机械按键）
                MicroCassetteDeckCard(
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

                // 3. 底部元数据与轻盈微操作页脚（EXIF / 7 级稀有度色点 / 3D 画框材质 / 存相册 / 分享 / 删除）
                PostcardMetadataAndActionsFooter(
                    postmarkDate = postmarkDate,
                    location = record.location,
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

@Composable
private fun PostcardTopActionChip(
    label: String,
    accentColor: Color,
    showIndicatorDot: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val chipShape = RoundedCornerShape(999.dp)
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
        Row(
            modifier = Modifier
                .clip(chipShape)
                .background(XiangsuChicPalette.FrostedAcrylicWhite)
                .border(0.75.dp, XiangsuChicPalette.CreamBorder, chipShape)
                .padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showIndicatorDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
            }
            Text(
                text = label,
                color = XiangsuChicPalette.WarmGraphite,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PostcardWritingSection(
    postmarkDate: String,
    postmarkLocation: String,
    rarity: PhotoRarity,
    storyDraft: String,
    isStorySaving: Boolean,
    onStoryChanged: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 邮戳与实体齿孔邮票框
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 左侧邮戳
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PostmarkStampEmblem(dateText = postmarkDate)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = postmarkDate,
                        style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                            color = XiangsuChicPalette.WarmGraphite,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                    )
                    Text(
                        text = postmarkLocation,
                        color = XiangsuChicPalette.WarmGraphiteMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 右侧实体邮票齿孔框
            PerforatedPostageStamp(rarity = rarity)
        }

        // 横线信纸压凹书写槽（复刻棉麻明信片实体凹版压框手写空间）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 124.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFF3ECE0).copy(alpha = 0.78f),
                            Color(0xFFFAF6EE).copy(alpha = 0.82f),
                            Color(0xFFFFFDF9).copy(alpha = 0.88f),
                        ),
                    ),
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF9C8D7B).copy(alpha = 0.28f),
                            XiangsuChicPalette.CreamHairline.copy(alpha = 0.55f),
                            Color.White.copy(alpha = 0.92f),
                        ),
                    ),
                    shape = RoundedCornerShape(14.dp),
                ),
        ) {
            // 淡奶油信纸横线
            Canvas(modifier = Modifier.matchParentSize()) {
                val lineSpacing = 28.dp.toPx()
                val startY = 34.dp.toPx()
                var y = startY
                while (y < size.height - 10.dp.toPx()) {
                    drawLine(
                        color = XiangsuChicPalette.CreamHairline.copy(alpha = 0.85f),
                        start = Offset(14.dp.toPx(), y),
                        end = Offset(size.width - 14.dp.toPx(), y),
                        strokeWidth = 0.8.dp.toPx(),
                    )
                    y += lineSpacing
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (storyDraft.isEmpty()) {
                    Text(
                        text = "给这张照片写一封信，记录此刻的心情与故事…",
                        color = XiangsuChicPalette.WarmGraphiteSubtle,
                        fontSize = 14.sp,
                        lineHeight = 28.sp,
                    )
                }
                BasicTextField(
                    value = storyDraft,
                    onValueChange = onStoryChanged,
                    textStyle = TextStyle(
                        color = XiangsuChicPalette.WarmGraphite,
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

        // 右下角克制保存状态与字数
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isStorySaving) "正在保存信件…" else if (storyDraft.isNotBlank()) "信件已自动保存" else "轻触信纸写下故事",
                color = XiangsuChicPalette.WarmGraphiteSubtle,
                fontSize = 11.sp,
            )
            Text(
                text = "${storyDraft.length}/${PostcardFlipAndCassetteContract.MAX_STORY_LENGTH}",
                style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                    color = XiangsuChicPalette.WarmGraphiteSubtle,
                    fontSize = 10.sp,
                    fontFeatureSettings = "tnum",
                ),
            )
        }
    }
}

@Composable
private fun PostmarkStampEmblem(dateText: String) {
    Canvas(modifier = Modifier.size(44.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val outerR = size.minDimension * 0.45f
        val innerR = size.minDimension * 0.33f
        val embossOffset = Offset(0.7.dp.toPx(), 0.7.dp.toPx())
        // 压凹纸面反光底印（活版印刷压痕质感）
        drawCircle(
            color = Color.White.copy(alpha = 0.72f),
            radius = outerR,
            center = center + embossOffset,
            style = Stroke(width = 1.4.dp.toPx()),
        )
        // 首尔独立文创风格：活泼晴空蓝几何邮戳 + 珊瑚橘日期圆点
        val skyInk = XiangsuChicPalette.SkyKleinBlue.copy(alpha = 0.78f)
        drawCircle(
            color = skyInk,
            radius = outerR,
            center = center,
            style = Stroke(width = 1.4.dp.toPx()),
        )
        drawCircle(
            color = skyInk.copy(alpha = 0.50f),
            radius = innerR,
            center = center,
            style = Stroke(width = 0.85.dp.toPx()),
        )
        // 三道细邮戳波浪线（带轻微活版压痕）
        for (i in -1..1) {
            val y = center.y + i * 3.8.dp.toPx()
            drawLine(
                color = Color.White.copy(alpha = 0.65f),
                start = Offset(center.x - innerR * 0.74f, y) + embossOffset,
                end = Offset(center.x + innerR * 0.74f, y) + embossOffset,
                strokeWidth = 1.0.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = skyInk.copy(alpha = 0.68f),
                start = Offset(center.x - innerR * 0.74f, y),
                end = Offset(center.x + innerR * 0.74f, y),
                strokeWidth = 1.0.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        // 珊瑚橘活力日期印记点
        if (dateText.isNotBlank()) {
            drawCircle(
                color = XiangsuChicPalette.SoftCoral,
                radius = 2.6.dp.toPx(),
                center = Offset(center.x + outerR * 0.62f, center.y - outerR * 0.62f),
            )
        }
    }
}

@Composable
private fun PerforatedPostageStamp(rarity: PhotoRarity) {
    Box(
        modifier = Modifier
            .size(width = 52.dp, height = 62.dp)
            .shadow(
                elevation = 3.5.dp,
                shape = RoundedCornerShape(6.dp),
                ambientColor = Color(0xFF6B5D4D).copy(alpha = 0.22f),
                spotColor = Color(0xFF6B5D4D).copy(alpha = 0.26f),
            )
            .clip(RoundedCornerShape(6.dp))
            .background(XiangsuChicPalette.PureCream)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.95f),
                        XiangsuChicPalette.CreamBorder,
                        Color(0xFFCBBFA9),
                    ),
                ),
                shape = RoundedCornerShape(6.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // 四周邮票齿孔装饰点
            val holeColor = XiangsuChicPalette.WarmCreamWall
            val r = 2.1.dp.toPx()
            val cols = 6
            val rows = 7
            for (i in 0..cols) {
                val x = size.width * i / cols.toFloat()
                drawCircle(holeColor, r, Offset(x, 0f))
                drawCircle(holeColor, r, Offset(x, size.height))
            }
            for (j in 0..rows) {
                val y = size.height * j / rows.toFloat()
                drawCircle(holeColor, r, Offset(0f, y))
                drawCircle(holeColor, r, Offset(size.width, y))
            }
            // 内框奶油色邮票面
            val pad = 6.dp.toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        XiangsuChicPalette.ButterYellowSoft,
                        XiangsuChicPalette.SoftCoralSoft,
                    ),
                ),
                topLeft = Offset(pad, pad),
                size = Size(size.width - pad * 2f, size.height - pad * 2f),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )
            // 邮票中央稀有度色圆与精致太阳纹
            val c = Offset(size.width / 2f, size.height * 0.44f)
            drawCircle(
                color = rarity.primaryColor.copy(alpha = 0.85f),
                radius = 9.dp.toPx(),
                center = c,
            )
            drawCircle(
                color = XiangsuChicPalette.PureCream.copy(alpha = 0.72f),
                radius = 3.2.dp.toPx(),
                center = Offset(c.x - 2.5.dp.toPx(), c.y - 2.5.dp.toPx()),
            )
        }
        Text(
            text = "像诉",
            color = XiangsuChicPalette.WarmGraphite.copy(alpha = 0.78f),
            fontSize = 8.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp),
        )
    }
}

/**
 * 韩系精致拟物微型磁带录音机（Micro Cassette / Reel-to-Reel Deck）：
 * - 拉丝银 + 奶油磨砂亚克力机身；
 * - 透明窗口内真实双卷轴旋转与带盘卷径变化；
 * - 12 段实时 VU LED 响度电平表；
 * - 等宽 `tnum` 计时器；
 * - 实体机械按键（录音 / 播放 / 暂停 / 重录）+ 拒权/无麦优雅降级提示。
 */
@Composable
private fun MicroCassetteDeckCard(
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
    val chassisShape = RoundedCornerShape(20.dp)
    val spoolRadii = remember(elapsedMs, totalDurationMs, phase) {
        val effectiveTotal = when {
            phase == CassetteDeckPhase.RECORDING -> PostcardFlipAndCassetteContract.MAX_RECORDING_DURATION_MS
            totalDurationMs > 0L -> totalDurationMs
            else -> 1L
        }
        PostcardFlipAndCassetteContract.computeTapeSpoolRadii(
            elapsedMs = elapsedMs,
            totalMs = effectiveTotal,
        )
    }
    val statusBadge = when (phase) {
        CassetteDeckPhase.RECORDING -> "录音中" to XiangsuChicPalette.SoftCoral
        CassetteDeckPhase.PLAYING -> "播放中" to XiangsuChicPalette.SkyKleinBlue
        CassetteDeckPhase.PAUSED -> "已暂停" to XiangsuChicPalette.ButterYellowDeep
        CassetteDeckPhase.IDLE_RECORDED -> "已留声" to XiangsuChicPalette.MintFreshDeep
        CassetteDeckPhase.PERMISSION_DENIED -> "待授权" to XiangsuChicPalette.SoftCoral
        CassetteDeckPhase.MIC_UNAVAILABLE -> "无麦克风" to XiangsuChicPalette.WarmGraphiteMuted
        CassetteDeckPhase.ERROR -> "未就绪" to XiangsuChicPalette.SoftCoral
        CassetteDeckPhase.IDLE_EMPTY -> "待留声" to XiangsuChicPalette.WarmGraphiteSubtle
    }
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
    val unavailableHint = remember(phase) {
        PostcardFlipAndCassetteContract.computeUnavailableHint(phase)
    }

    // 极致拟物 Walkman 实体拉丝金属机身（横向精工拉丝微纹 + 四角机加工一字微螺丝 + 倒角高光）
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 10.dp,
                shape = chassisShape,
                ambientColor = Color(0xFF5D5245).copy(alpha = 0.24f),
                spotColor = Color(0xFF4F453B).copy(alpha = 0.28f),
            )
            .clip(chassisShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFF6F5F2),
                        XiangsuChicPalette.BrushedSilverBright,
                        XiangsuChicPalette.CreamAnodizedChassis,
                        Color(0xFFD5D0C7),
                    ),
                ),
            )
            .drawBehind {
                // 精工横向金属拉丝微纹
                val stepPx = 2.2.dp.toPx()
                var y = stepPx
                var idx = 0
                while (y < size.height) {
                    val isBright = (idx % 3) == 0
                    drawLine(
                        color = if (isBright) Color.White.copy(alpha = 0.16f) else Color(0xFF7B746B).copy(alpha = 0.055f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 0.65.dp.toPx(),
                    )
                    y += stepPx
                    idx++
                }
                // 四角机加工拉丝银一字微螺丝（带沉孔接触 AO 与高光）
                val screwInset = 9.dp.toPx()
                val screwR = 2.9.dp.toPx()
                val screwCenters = listOf(
                    Offset(screwInset, screwInset),
                    Offset(size.width - screwInset, screwInset),
                    Offset(screwInset, size.height - screwInset),
                    Offset(size.width - screwInset, size.height - screwInset),
                )
                screwCenters.forEachIndexed { sIdx, c ->
                    // 沉孔接触阴影
                    drawCircle(
                        color = Color(0xFF3E3832).copy(alpha = 0.30f),
                        radius = screwR * 1.18f,
                        center = Offset(c.x + 0.4.dp.toPx(), c.y + 0.6.dp.toPx()),
                    )
                    // 螺丝拉丝顶帽
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFFFFFFFF), Color(0xFFC8C3BC), Color(0xFF8C8780)),
                            start = Offset(c.x - screwR, c.y - screwR),
                            end = Offset(c.x + screwR, c.y + screwR),
                        ),
                        radius = screwR,
                        center = c,
                    )
                    // 一字螺丝槽（每颗角度微错更真实）
                    val slotAngle = if (sIdx % 2 == 0) 0.52 else -0.68
                    val dx = (cos(slotAngle) * screwR * 0.66f).toFloat()
                    val dy = (sin(slotAngle) * screwR * 0.66f).toFloat()
                    drawLine(
                        color = Color(0xFF383430).copy(alpha = 0.72f),
                        start = Offset(c.x - dx, c.y - dy),
                        end = Offset(c.x + dx, c.y + dy),
                        strokeWidth = 0.85.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
            .border(
                width = 1.25.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.96f),
                        Color(0xFFDAD5CE).copy(alpha = 0.72f),
                        Color(0xFFA29B91).copy(alpha = 0.85f),
                    ),
                ),
                shape = chassisShape,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 机身顶部铭牌与等宽 tnum 计时器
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
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusBadge.second),
                )
                Text(
                    text = "声带 · ${statusBadge.first}",
                    color = XiangsuChicPalette.WarmGraphite,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color(0xFF232220))
                    .border(0.75.dp, XiangsuChicPalette.BrushedSilverDark, RoundedCornerShape(7.dp))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = timerText,
                    style = TextStyle(
                        fontFamily = LifeFonts.TechMono,
                        color = if (phase == CassetteDeckPhase.RECORDING) {
                            XiangsuChicPalette.SoftCoral
                        } else {
                            XiangsuChicPalette.ButterYellow
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                )
            }
        }

        // 透明磨砂亚克力舱门 × 深凹磁带腔体 × 双色旋转卷轴 Walkman 磁带窗
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(90.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFE1D9CD),
                            Color(0xFFECE5DA),
                            Color(0xFFF6F2EA),
                        ),
                    ),
                )
                .border(
                    width = 1.4.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF7B7268).copy(alpha = 0.44f),
                            Color(0xFFB5ACA0).copy(alpha = 0.25f),
                            Color.White.copy(alpha = 0.94f),
                        ),
                    ),
                    shape = RoundedCornerShape(16.dp),
                ),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val leftCenter = Offset(w * 0.29f, h * 0.50f)
                val rightCenter = Offset(w * 0.71f, h * 0.50f)
                val maxReelR = h * 0.40f
                val leftTapeR = maxReelR * spoolRadii.leftRadiusFraction
                val rightTapeR = maxReelR * spoolRadii.rightRadiusFraction
                val hubR = maxReelR * 0.40f

                // 内部深凹磁带腔体底衬 + 顶部深度投影
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFDAD2C6),
                            Color(0xFFEDE7DD),
                            Color(0xFFF7F3EC),
                        ),
                    ),
                    cornerRadius = CornerRadius(16.dp.toPx()),
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF4A4036).copy(alpha = 0.16f),
                            Color.Transparent,
                        ),
                        startY = 0f,
                        endY = 14.dp.toPx(),
                    ),
                )

                // 上下连接磁带条（半透明焦糖棕磁带 + 微反光）
                drawLine(
                    color = Color(0xFF5D4B3E).copy(alpha = 0.82f),
                    start = Offset(leftCenter.x, leftCenter.y - leftTapeR * 0.90f),
                    end = Offset(rightCenter.x, rightCenter.y - rightTapeR * 0.90f),
                    strokeWidth = 2.2.dp.toPx(),
                )
                drawLine(
                    color = Color(0xFF5D4B3E).copy(alpha = 0.82f),
                    start = Offset(leftCenter.x, leftCenter.y + leftTapeR * 0.90f),
                    end = Offset(rightCenter.x, rightCenter.y + rightTapeR * 0.90f),
                    strokeWidth = 2.2.dp.toPx(),
                )

                // 左右两颗金属导带轮 / 压带导柱
                val guideY = h * 0.82f
                listOf(w * 0.12f, w * 0.88f).forEach { gx ->
                    drawCircle(
                        color = Color(0xFF473E36).copy(alpha = 0.25f),
                        radius = 4.2.dp.toPx(),
                        center = Offset(gx + 0.5.dp.toPx(), guideY + 0.8.dp.toPx()),
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White, Color(0xFFC5BEB4), Color(0xFF8A837A)),
                            center = Offset(gx - 1.dp.toPx(), guideY - 1.dp.toPx()),
                            radius = 4.5.dp.toPx(),
                        ),
                        radius = 3.6.dp.toPx(),
                        center = Offset(gx, guideY),
                    )
                }

                // 绘制左右实体 3D 层次双色卷轴（带投影、磁带圈纹、金属轴环与旋转棘爪）
                fun drawReel(center: Offset, tapeR: Float, angle: Float, hubAccent: Color) {
                    // 卷轴下方立体投影
                    drawCircle(
                        color = Color(0xFF3E342C).copy(alpha = 0.22f),
                        radius = tapeR * 1.03f,
                        center = Offset(center.x + 1.dp.toPx(), center.y + 2.dp.toPx()),
                    )
                    // 温暖焦糖磁带卷盘 + 同心带圈纹理
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF382D26), Color(0xFF524339), Color(0xFF3D3129)),
                            center = center,
                            radius = tapeR,
                        ),
                        radius = tapeR,
                        center = center,
                    )
                    drawCircle(
                        color = Color(0xFF7B6759).copy(alpha = 0.48f),
                        radius = tapeR * 0.82f,
                        center = center,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                    drawCircle(
                        color = Color(0xFF6B584B).copy(alpha = 0.35f),
                        radius = tapeR * 0.64f,
                        center = center,
                        style = Stroke(width = 0.8.dp.toPx()),
                    )
                    // 鲜明韩系糖果色轴心轮盘（带曲面立体渐变）
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.65f),
                                hubAccent,
                                hubAccent.copy(alpha = 0.82f),
                            ),
                            center = Offset(center.x - hubR * 0.25f, center.y - hubR * 0.25f),
                            radius = hubR * 1.25f,
                        ),
                        radius = hubR,
                        center = center,
                    )
                    drawCircle(
                        color = Color(0xFFFFFDF9),
                        radius = hubR * 0.52f,
                        center = center,
                    )
                    // 3 枚旋转精工棘爪
                    rotate(degrees = angle, pivot = center) {
                        for (k in 0 until 3) {
                            val rad = (k * 120.0) * PI / 180.0
                            val sx = center.x + (hubR * 0.46f * cos(rad)).toFloat()
                            val sy = center.y + (hubR * 0.46f * sin(rad)).toFloat()
                            val ex = center.x + (hubR * 0.96f * cos(rad)).toFloat()
                            val ey = center.y + (hubR * 0.96f * sin(rad)).toFloat()
                            drawLine(
                                color = XiangsuChicPalette.WarmGraphite,
                                start = Offset(sx, sy),
                                end = Offset(ex, ey),
                                strokeWidth = 2.4.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                    // 中央金属驱动轴芯
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White, Color(0xFFB8B2A8)),
                            center = Offset(center.x - 1.dp.toPx(), center.y - 1.dp.toPx()),
                            radius = hubR * 0.30f,
                        ),
                        radius = hubR * 0.24f,
                        center = center,
                    )
                }

                val leftAccent = if (phase == CassetteDeckPhase.RECORDING) {
                    XiangsuChicPalette.SoftCoral
                } else {
                    XiangsuChicPalette.ButterYellow
                }
                val rightAccent = if (phase == CassetteDeckPhase.RECORDING) {
                    XiangsuChicPalette.ButterYellow
                } else {
                    XiangsuChicPalette.SkyKleinBlue
                }
                drawReel(leftCenter, leftTapeR, reelAngleDeg, leftAccent)
                drawReel(rightCenter, rightTapeR, reelAngleDeg, rightAccent)

                // 中央透明视窗标尺刻度
                val midX = w * 0.50f
                for (tick in -2..2) {
                    val tx = midX + tick * 7.dp.toPx()
                    drawLine(
                        color = XiangsuChicPalette.WarmGraphiteMuted.copy(alpha = 0.42f),
                        start = Offset(tx, h * 0.78f),
                        end = Offset(tx, h * 0.89f),
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }

                // 磨砂透明亚克力舱盖斜向玻璃反光带
                drawRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.00f to Color.White.copy(alpha = 0.48f),
                            0.28f to Color.White.copy(alpha = 0.14f),
                            0.46f to Color.Transparent,
                            0.68f to Color.White.copy(alpha = 0.22f),
                            1.00f to Color(0xFFD8E9FF).copy(alpha = 0.18f),
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(w, h),
                    ),
                )
            }
        }

        // 12 段内嵌熏黑玻璃 VU LED 响度电平表
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF151412), Color(0xFF23211E)),
                    ),
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0A0908).copy(alpha = 0.85f),
                            Color(0xFF5A554E).copy(alpha = 0.45f),
                            Color.White.copy(alpha = 0.65f),
                        ),
                    ),
                    shape = RoundedCornerShape(8.dp),
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                val safeBars = if (vuBars.isEmpty()) {
                    List(PostcardFlipAndCassetteContract.DEFAULT_VU_BAR_COUNT) { 0.06f }
                } else {
                    vuBars
                }
                safeBars.forEachIndexed { idx, level ->
                    val clamped = level.coerceIn(0.06f, 1f)
                    val barColor = when {
                        idx >= safeBars.size - 2 -> XiangsuChicPalette.SoftCoral
                        idx >= safeBars.size - 5 -> XiangsuChicPalette.ButterYellow
                        else -> XiangsuChicPalette.MintFresh
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height((15f * clamped).dp.coerceAtLeast(2.dp))
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (phase == CassetteDeckPhase.RECORDING || phase == CassetteDeckPhase.PLAYING) {
                                    barColor
                                } else {
                                    barColor.copy(alpha = 0.25f)
                                },
                            ),
                    )
                }
            }
            // 电平表顶部玻璃微反光条
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.14f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
        }

        // 物理机械按键组（录音 / 播放暂停 / 重录清除，全部 >= 48dp 触控热区）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CassetteMechanicalKey(
                label = if (phase == CassetteDeckPhase.RECORDING) "停止录音" else "录音",
                accentColor = XiangsuChicPalette.SoftCoral,
                isActive = phase == CassetteDeckPhase.RECORDING,
                isEnabled = true,
                onClick = onToggleRecord,
                modifier = Modifier.weight(1f),
            )
            CassetteMechanicalKey(
                label = if (phase == CassetteDeckPhase.PLAYING) "暂停" else "播放",
                accentColor = XiangsuChicPalette.SkyKleinBlue,
                isActive = phase == CassetteDeckPhase.PLAYING,
                isEnabled = hasVoiceMemo && phase != CassetteDeckPhase.RECORDING,
                onClick = onTogglePlayPause,
                modifier = Modifier.weight(1f),
            )
            CassetteMechanicalKey(
                label = "重录",
                accentColor = XiangsuChicPalette.MintFreshDeep,
                isActive = false,
                isEnabled = hasVoiceMemo && phase != CassetteDeckPhase.RECORDING,
                onClick = onReRecordOrDeleteVoice,
                modifier = Modifier.weight(0.82f),
            )
        }

        // 权限被拒或无麦克风时的温和降级提示（不阻断明信片写信）
        if (unavailableHint != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(XiangsuChicPalette.SoftCoralSoft)
                    .border(0.75.dp, XiangsuChicPalette.SoftCoral.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Text(
                    text = unavailableHint,
                    color = XiangsuChicPalette.SoftCoralDeep,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )
            }
        }
    }
}

@Composable
private fun CassetteMechanicalKey(
    label: String,
    accentColor: Color,
    isActive: Boolean,
    isEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isDepressed = isActive || (isPressed && isEnabled)
    val wellShape = RoundedCornerShape(13.dp)
    val keyShape = RoundedCornerShape(11.dp)

    // 实体机械开关凹槽底座（按键按下/激活时物理下沉 2dp 落入键槽）
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                selected = isActive
                contentDescription = label
            }
            .clickable(
                enabled = isEnabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .clip(wellShape)
            .background(Color(0xFF9F988E).copy(alpha = 0.55f))
            .padding(
                start = 1.5.dp,
                end = 1.5.dp,
                top = if (isDepressed) 2.5.dp else 1.dp,
                bottom = if (isDepressed) 1.dp else 3.5.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val keyFaceBrush = when {
            isActive -> Brush.verticalGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.90f),
                    accentColor,
                ),
            )
            isEnabled -> Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFFFFEFB),
                    Color(0xFFF6F1E8),
                    Color(0xFFE7DFD2),
                ),
            )
            else -> Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFEFEAE1),
                    Color(0xFFE4DDD1),
                ),
            )
        }
        val keyRimBrush = when {
            isActive -> Brush.verticalGradient(
                colors = listOf(
                    Color.Black.copy(alpha = 0.25f),
                    Color.White.copy(alpha = 0.35f),
                ),
            )
            isEnabled -> Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.96f),
                    XiangsuChicPalette.BrushedSilverDark.copy(alpha = 0.72f),
                ),
            )
            else -> Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.55f),
                    XiangsuChicPalette.CreamHairline,
                ),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationY = if (isDepressed) 1.dp.toPx() else 0f
                }
                .shadow(
                    elevation = if (isDepressed) 0.5.dp else 3.dp,
                    shape = keyShape,
                    ambientColor = Color(0xFF4A4239).copy(alpha = 0.26f),
                    spotColor = Color(0xFF4A4239).copy(alpha = 0.32f),
                )
                .clip(keyShape)
                .background(keyFaceBrush)
                .border(width = 1.dp, brush = keyRimBrush, shape = keyShape)
                .padding(vertical = 10.dp, horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                // 嵌入式指示灯珠（带微发光高光）
                Box(
                    modifier = Modifier
                        .size(7.5.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isActive -> Color(0xFFFFFDF9)
                                isEnabled -> accentColor
                                else -> XiangsuChicPalette.WarmGraphiteSubtle.copy(alpha = 0.42f)
                            },
                        )
                        .border(
                            width = 0.6.dp,
                            color = if (isActive) Color.White else Color.Black.copy(alpha = 0.16f),
                            shape = CircleShape,
                        ),
                )
                Text(
                    text = label,
                    color = when {
                        isActive -> XiangsuChicPalette.PureCream
                        isEnabled -> XiangsuChicPalette.WarmGraphite
                        else -> XiangsuChicPalette.WarmGraphiteSubtle
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PostcardMetadataAndActionsFooter(
    postmarkDate: String,
    location: String,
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
    val footerShape = RoundedCornerShape(16.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(footerShape)
            .background(XiangsuChicPalette.FrostedAcrylicWhite)
            .border(0.75.dp, XiangsuChicPalette.CreamHairline, footerShape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. 稀有度色点 + 拍摄日期/地点 + 净化 EXIF 参数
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
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(rarity.primaryColor),
                )
                Text(
                    text = "${rarity.displayName} · ${rarity.pigmentLabel}",
                    color = XiangsuChicPalette.WarmGraphite,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
            Text(
                text = listOfNotNull(
                    postmarkDate.takeIf { it.isNotBlank() },
                    location.trim().takeIf { it.isNotEmpty() },
                ).joinToString(" · "),
                style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                    color = XiangsuChicPalette.WarmGraphiteMuted,
                    fontSize = 10.sp,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (compactExif.isNotBlank()) {
            Text(
                text = compactExif,
                style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                    color = XiangsuChicPalette.WarmGraphiteMuted,
                    fontSize = 11.sp,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // 2. 实体相框载体 3 枚材质色票（拍立得厚卡 / 磨砂亚克力 / 糖果搪瓷）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "相卡载体材质",
                color = XiangsuChicPalette.WarmGraphiteMuted,
                fontSize = 11.sp,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(theme.swatchColor)
                                .border(
                                    width = if (isSelected) 2.2.dp else 1.dp,
                                    color = if (isSelected) XiangsuChicPalette.SoftCoral else XiangsuChicPalette.CreamBorder,
                                    shape = CircleShape,
                                ),
                        )
                    }
                }
            }
        }

        // 3. 轻盈微操作行：存相册 / 分享 / 可撤销删除
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FooterMicroActionButton(
                label = if (isExportingToGallery) "保存中…" else "存相册",
                textColor = XiangsuChicPalette.WarmGraphite,
                enabled = !isExportingToGallery,
                onClick = onSaveToGallery,
                modifier = Modifier.weight(1f),
            )
            FooterMicroActionButton(
                label = if (isPreparingShare) "准备中…" else "分享",
                textColor = XiangsuChicPalette.WarmGraphite,
                enabled = !isPreparingShare,
                onClick = onSharePhoto,
                modifier = Modifier.weight(1f),
            )
            if (hasDeleteAction) {
                FooterMicroActionButton(
                    label = "删除",
                    textColor = XiangsuChicPalette.SoftCoralDeep,
                    enabled = true,
                    onClick = onDeleteExhibit,
                    modifier = Modifier.weight(0.85f),
                )
            }
        }
    }
}

@Composable
private fun FooterMicroActionButton(
    label: String,
    textColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .clip(shape)
            .background(XiangsuChicPalette.PureCream)
            .border(0.75.dp, XiangsuChicPalette.CreamBorder, shape)
            .padding(vertical = 9.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (enabled) textColor else XiangsuChicPalette.WarmGraphiteSubtle,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
