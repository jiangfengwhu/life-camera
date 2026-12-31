package com.lifecamera.app.ui.museum

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
                .size(44.dp)
                .shadow(
                    elevation = 6.dp,
                    shape = RoundedCornerShape(topStart = 18.dp, bottomEnd = 10.dp, topEnd = 6.dp, bottomStart = 6.dp),
                    ambientColor = XiangsuChicPalette.AiryWarmShadow.copy(alpha = 0.24f),
                    spotColor = XiangsuChicPalette.AiryWarmShadow.copy(alpha = 0.24f),
                )
                .clip(RoundedCornerShape(topStart = 18.dp, bottomEnd = 10.dp, topEnd = 6.dp, bottomStart = 6.dp))
                .background(XiangsuChicPalette.PureCream.copy(alpha = 0.94f))
                .border(
                    width = 0.75.dp,
                    color = XiangsuChicPalette.CreamBorder,
                    shape = RoundedCornerShape(topStart = 18.dp, bottomEnd = 10.dp, topEnd = 6.dp, bottomStart = 6.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                // 纸张折痕对角阴影
                val curlPath = Path().apply {
                    moveTo(w * 0.14f, h)
                    lineTo(w, h * 0.14f)
                    lineTo(w, h)
                    close()
                }
                drawPath(
                    path = curlPath,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            XiangsuChicPalette.WarmCreamMid.copy(alpha = 0.92f),
                            XiangsuChicPalette.CreamBorder.copy(alpha = 0.65f),
                        ),
                        start = Offset(w * 0.2f, h * 0.8f),
                        end = Offset(w, h),
                    ),
                )
                // 折角高光脊线
                drawLine(
                    color = Color.White.copy(alpha = 0.85f),
                    start = Offset(w * 0.16f, h * 0.96f),
                    end = Offset(w * 0.96f, h * 0.16f),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                // 极简翻页弯弧图标
                val arcCenter = Offset(w * 0.40f, h * 0.42f)
                val r = w * 0.16f
                drawArc(
                    color = XiangsuChicPalette.WarmGraphite.copy(alpha = 0.78f),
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
                    color = XiangsuChicPalette.WarmGraphite.copy(alpha = 0.78f),
                    start = Offset(tipX - 3.dp.toPx(), tipY - 1.dp.toPx()),
                    end = Offset(tipX, tipY),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = XiangsuChicPalette.WarmGraphite.copy(alpha = 0.78f),
                    start = Offset(tipX - 0.5.dp.toPx(), tipY - 3.5.dp.toPx()),
                    end = Offset(tipX, tipY),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                // 若已有信件或留声，点亮一枚克制珊瑚橘圆点
                if (hasStoryOrVoice) {
                    drawCircle(
                        color = XiangsuChicPalette.SoftCoral,
                        radius = 3.2.dp.toPx(),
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
                    elevation = 16.dp,
                    shape = cardShape,
                    ambientColor = XiangsuChicPalette.AiryWarmShadow.copy(alpha = 0.16f),
                    spotColor = XiangsuChicPalette.AiryWarmShadow.copy(alpha = 0.18f),
                )
                .clip(cardShape)
                .postcardCottonPaperBackground(
                    warmth = 0.25f,
                )
                .border(1.dp, XiangsuChicPalette.CreamBorder, cardShape),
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

        // 横线信纸多行输入区（复刻棉纸明信片手写空间）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 124.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(XiangsuChicPalette.PureCream.copy(alpha = 0.72f))
                .border(0.75.dp, XiangsuChicPalette.CreamHairline, RoundedCornerShape(14.dp)),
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
        // 首尔独立文创风格：活泼晴空蓝几何邮戳 + 珊瑚橘日期圆点
        val skyInk = XiangsuChicPalette.SkyKleinBlue.copy(alpha = 0.76f)
        drawCircle(
            color = skyInk,
            radius = outerR,
            center = center,
            style = Stroke(width = 1.4.dp.toPx()),
        )
        drawCircle(
            color = skyInk.copy(alpha = 0.48f),
            radius = innerR,
            center = center,
            style = Stroke(width = 0.85.dp.toPx()),
        )
        // 三道细邮戳波浪线
        for (i in -1..1) {
            val y = center.y + i * 3.8.dp.toPx()
            drawLine(
                color = skyInk.copy(alpha = 0.65f),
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
            .clip(RoundedCornerShape(6.dp))
            .background(XiangsuChicPalette.PureCream)
            .border(1.dp, XiangsuChicPalette.CreamBorder, RoundedCornerShape(6.dp)),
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 8.dp,
                shape = chassisShape,
                ambientColor = XiangsuChicPalette.AiryWarmShadow.copy(alpha = 0.14f),
                spotColor = XiangsuChicPalette.AiryWarmShadow.copy(alpha = 0.16f),
            )
            .clip(chassisShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        XiangsuChicPalette.BrushedSilverBright,
                        XiangsuChicPalette.CreamAnodizedChassis,
                        XiangsuChicPalette.BrushedSilver.copy(alpha = 0.90f),
                    ),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.85f), chassisShape)
            .padding(14.dp),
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

        // 透明磨砂亚克力 × 亮银金属 × 奶油黄/晴空蓝双色卷轴 Walkman 磁带窗
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFF6F2EA),
                            Color(0xFFECE5DA),
                        ),
                    ),
                )
                .border(1.2.dp, Color.White.copy(alpha = 0.92f), RoundedCornerShape(16.dp)),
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

                // 内部透亮磨砂亚克力底衬 + 顶部微蓝反射光带
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFAF8F4),
                            Color(0xFFEDE8DF),
                        ),
                    ),
                    cornerRadius = CornerRadius(16.dp.toPx()),
                )

                // 上下连接磁带条（半透明焦糖棕磁带）
                drawLine(
                    color = Color(0xFF6B584A).copy(alpha = 0.75f),
                    start = Offset(leftCenter.x, leftCenter.y - leftTapeR * 0.90f),
                    end = Offset(rightCenter.x, rightCenter.y - rightTapeR * 0.90f),
                    strokeWidth = 2.dp.toPx(),
                )
                drawLine(
                    color = Color(0xFF6B584A).copy(alpha = 0.75f),
                    start = Offset(leftCenter.x, leftCenter.y + leftTapeR * 0.90f),
                    end = Offset(rightCenter.x, rightCenter.y + rightTapeR * 0.90f),
                    strokeWidth = 2.dp.toPx(),
                )

                // 绘制左右韩系潮玩双色卷轴（左奶油黄 + 右晴空蓝，录音态珊瑚橘高亮）
                fun drawReel(center: Offset, tapeR: Float, angle: Float, hubAccent: Color) {
                    // 温暖焦糖磁带卷盘
                    drawCircle(
                        color = Color(0xFF4A3D35),
                        radius = tapeR,
                        center = center,
                    )
                    drawCircle(
                        color = Color(0xFF6A584C).copy(alpha = 0.55f),
                        radius = tapeR * 0.80f,
                        center = center,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                    // 鲜明韩系糖果色轴心轮盘
                    drawCircle(
                        color = hubAccent,
                        radius = hubR,
                        center = center,
                    )
                    drawCircle(
                        color = Color(0xFFFFFDF9),
                        radius = hubR * 0.52f,
                        center = center,
                    )
                    // 3 枚旋转亮银棘爪
                    rotate(degrees = angle, pivot = center) {
                        for (k in 0 until 3) {
                            val rad = (k * 120.0) * PI / 180.0
                            val sx = center.x + (hubR * 0.48f * cos(rad)).toFloat()
                            val sy = center.y + (hubR * 0.48f * sin(rad)).toFloat()
                            val ex = center.x + (hubR * 0.96f * cos(rad)).toFloat()
                            val ey = center.y + (hubR * 0.96f * sin(rad)).toFloat()
                            drawLine(
                                color = XiangsuChicPalette.WarmGraphite,
                                start = Offset(sx, sy),
                                end = Offset(ex, ey),
                                strokeWidth = 2.3.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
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
                        color = XiangsuChicPalette.WarmGraphiteMuted.copy(alpha = 0.35f),
                        start = Offset(tx, h * 0.78f),
                        end = Offset(tx, h * 0.88f),
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }

                // 磨砂亚克力顶面柔亮高光斜带
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.52f),
                            Color.Transparent,
                            Color(0xFFD8E9FF).copy(alpha = 0.20f),
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(w, h),
                    ),
                )
            }
        }

        // 12 段实时 VU LED 响度电平表
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1F1E1C))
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
                        .height((14f * clamped).dp.coerceAtLeast(2.dp))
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
    val keyShape = RoundedCornerShape(12.dp)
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
            .clip(keyShape)
            .background(
                when {
                    isActive -> accentColor
                    isEnabled -> XiangsuChicPalette.PureCream
                    else -> XiangsuChicPalette.WarmCreamMid.copy(alpha = 0.7f)
                },
            )
            .border(
                width = if (isActive) 1.dp else 0.9.dp,
                color = when {
                    isActive -> accentColor
                    isEnabled -> XiangsuChicPalette.BrushedSilverDark
                    else -> XiangsuChicPalette.CreamHairline
                },
                shape = keyShape,
            )
            .padding(vertical = 11.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isActive -> XiangsuChicPalette.PureCream
                            isEnabled -> accentColor
                            else -> XiangsuChicPalette.WarmGraphiteSubtle.copy(alpha = 0.45f)
                        },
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
