package com.lifecamera.app.ui.museum

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.ui.components.MedallionCoin
import com.lifecamera.app.ui.theme.LifeFonts
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val PaperBgTop = Color(0xFFF4F0E8)
private val PaperBgBottom = Color(0xFFEAE5DC)
private val PaperCardSurface = Color(0xFFFAF7F0)
private val BrassHairline = Color(0xFFB8965A)
private val InkTitle = Color(0xFF231F1A)
private val InkBody = Color(0xFF332F2A)
private val InkMuted = Color(0xFF7B7164)
private val InkPlaceholder = Color(0xFF9C9284)
private val CinnabarSealRed = Color(0xFFB83B2A)

/**
 * 竖排东方卷轴题跋与展签排版纯函数工具集（便于单元测试覆盖）。
 */
object VerticalCuratorialLayout {

    /**
     * 将任意展馆手记文本按「自上而下、从右向左」的竖排阅读流切分为若干列。
     * 返回列表中索引 0 为最右侧首列，依次向左递增。
     */
    fun splitColumns(text: String, maxCharsPerColumn: Int = 12): List<List<String>> {
        val safeLimit = maxCharsPerColumn.coerceAtLeast(1)
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (normalized.isEmpty()) return emptyList()

        val result = mutableListOf<List<String>>()
        val paragraphs = normalized.split('\n')
        for (paragraph in paragraphs) {
            val trimmed = paragraph.trim()
            if (trimmed.isEmpty()) continue
            val chars = trimmed.map { mapVerticalPunctuation(it).toString() }
            var index = 0
            while (index < chars.size) {
                val end = (index + safeLimit).coerceAtMost(chars.size)
                result.add(chars.subList(index, end))
                index = end
            }
        }
        return result
    }

    /**
     * 将常见横排标点映射为优雅的竖排标点字形。
     */
    fun mapVerticalPunctuation(ch: Char): Char = when (ch) {
        '（', '(' -> '︵'
        '）', ')' -> '︶'
        '《' -> '︽'
        '》' -> '︾'
        '—', '-' -> '︱'
        '…' -> '︙'
        '「' -> '﹁'
        '」' -> '﹂'
        '『' -> '﹃'
        '』' -> '﹄'
        else -> ch
    }

    /**
     * 生成美术馆典藏展签编号行（如 `PLATE NO. 01 · 2026.12.29 · 35MM · FUJI`）。
     */
    fun formatPlateHeader(exhibitNumber: Int, stampText: String, timestampMillis: Long): String {
        val plateNo = exhibitNumber.coerceAtLeast(1).toString().padStart(2, '0')
        val meta = stampText.trim().ifEmpty {
            val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(timestampMillis))
            "$dateStr · 35MM"
        }
        return "PLATE NO. $plateNo · $meta"
    }

    /**
     * 生成竖排末列落款铭文。
     */
    fun formatVerticalColophon(stampText: String, timestampMillis: Long): String {
        val custom = stampText.trim()
        if (custom.isNotEmpty()) return custom
        return SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(timestampMillis))
    }
}

/**
 * 艺术博物馆展品详情页（支持 Shared Element Transition 无缝物理飞跃、横/竖双版式高雅图文排版与克制就地编辑）：
 * - 整体材质：无酸艺术纸 / 石灰泥底色（#F4F0E8 → #EAE5DC）+ 细腻纸面肌理 + 0.5dp 拉丝黄铜分割线
 * - 顶部极简策展工具栏：左「返回展厅」· 中「横排 / 竖排」机械分段切换 · 右「编辑 / 完成」
 * - 横排模式（HORIZONTAL）：美术馆典藏画册展签，留白充裕，宽行距高雅衬线排版 + 1:1 3D PBR MedallionCoin
 * - 竖排模式（VERTICAL）：东方卷轴 / 典藏立轴竖排题跋，自上而下、从右向左，乌丝栏 + 朱砂红小篆印章
 * - 就地编辑态：无弹窗、无刺眼蓝色系统下划线，无酸纸卡片内静谧编撰，`VELVET_LATCH` 触感落盘
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MuseumExhibitDetailScreen(
    record: MemoryRecord,
    exhibitNumber: Int,
    frameStyle: MuseumFrameStyle,
    moment: MomentDefinition?,
    tactile: TactileEngine,
    tiltX: Float,
    tiltY: Float,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onSaveRecord: (MemoryRecord) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isEditing by remember(record.id) { mutableStateOf(false) }
    var draftTitle by remember(record.id) { mutableStateOf(record.title) }
    var draftNote by remember(record.id) { mutableStateOf(record.note) }
    var draftStamp by remember(record.id) {
        mutableStateOf(
            record.stampText.ifBlank {
                SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(record.timestampMillis))
            }
        )
    }
    var currentLayout by remember(record.id) {
        mutableStateOf(
            if (record.editorialLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL) {
                MemoryRecord.EDITORIAL_LAYOUT_VERTICAL
            } else {
                MemoryRecord.EDITORIAL_LAYOUT_HORIZONTAL
            }
        )
    }

    // 当外部持久化记录刷新时，在非编辑态同步草稿状态
    LaunchedEffect(record.title, record.note, record.stampText, record.editorialLayout, isEditing) {
        if (!isEditing) {
            draftTitle = record.title
            draftNote = record.note
            draftStamp = record.stampText.ifBlank {
                SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(record.timestampMillis))
            }
            currentLayout = if (record.editorialLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL) {
                MemoryRecord.EDITORIAL_LAYOUT_VERTICAL
            } else {
                MemoryRecord.EDITORIAL_LAYOUT_HORIZONTAL
            }
        }
    }

    fun commitEdits() {
        val updated = record.copy(
            title = draftTitle.trim(),
            note = draftNote.trim(),
            stampText = draftStamp.trim(),
            editorialLayout = currentLayout,
        )
        onSaveRecord(updated)
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.82f)
        isEditing = false
    }

    fun switchEditorialLayout(nextLayout: String) {
        if (currentLayout == nextLayout) return
        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.72f)
        currentLayout = nextLayout
        if (!isEditing) {
            onSaveRecord(record.copy(editorialLayout = nextLayout))
        }
    }

    // 编辑态按系统返回键先退出编辑态，鉴赏态返回由宿主平滑飞回展墙原位
    BackHandler(enabled = isEditing) {
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK, volume = 0.65f)
        isEditing = false
    }

    val plateHeader = remember(exhibitNumber, record.stampText, record.timestampMillis, draftStamp, isEditing) {
        VerticalCuratorialLayout.formatPlateHeader(
            exhibitNumber = exhibitNumber,
            stampText = if (isEditing) draftStamp else record.stampText,
            timestampMillis = record.timestampMillis,
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                // 无酸艺术纸 / 石灰泥柔润底色渐变
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(PaperBgTop, PaperBgBottom),
                    ),
                )
                // 极细微纸面纤维肌理点阵
                val step = 14.dp.toPx()
                val dotRadius = 0.55.dp.toPx()
                var y = step * 0.5f
                var rowIdx = 0
                while (y < size.height) {
                    var x = if (rowIdx % 2 == 0) step * 0.35f else step * 0.85f
                    while (x < size.width) {
                        drawCircle(
                            color = Color(0xFF7D7263).copy(alpha = 0.045f),
                            radius = dotRadius,
                            center = Offset(x, y),
                        )
                        x += step
                    }
                    y += step
                    rowIdx++
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // 顶部极简策展工具栏（左：返回展厅；中：横排/竖排机械分段切换；右：编辑/完成）
            MuseumExhibitTopBar(
                currentLayout = currentLayout,
                isEditing = isEditing,
                onBack = {
                    if (isEditing) {
                        commitEdits()
                    } else {
                        onBack()
                    }
                },
                onSelectLayout = { switchEditorialLayout(it) },
                onToggleEdit = {
                    if (isEditing) {
                        commitEdits()
                    } else {
                        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.65f)
                        isEditing = true
                    }
                },
            )

            // 顶部极细拉丝黄铜分割线（0.5dp）
            BrassHairlineDivider(modifier = Modifier.padding(horizontal = 24.dp))

            // 展品主体与高雅图文排版区
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
            ) {
                Spacer(modifier = Modifier.height(if (currentLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL && !isEditing) 18.dp else 24.dp))

                // Shared Element 承接的博物馆 6 层 3D 装裱画框（key 与展墙完全一致）
                val frameWidthFraction = when {
                    isEditing -> 0.56f
                    currentLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL -> 0.68f
                    else -> 0.86f
                }
                MuseumArtworkFrame(
                    record = record,
                    frameStyle = frameStyle,
                    tiltX = tiltX,
                    tiltY = tiltY,
                    onEmptyFrameClick = {},
                    widthFraction = frameWidthFraction,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )

                Spacer(modifier = Modifier.height(24.dp))

                if (isEditing) {
                    // 克制高雅的就地编辑卡片（无弹窗、无蓝色系统下划线）
                    MuseumExhibitEditorCard(
                        title = draftTitle,
                        onTitleChange = { draftTitle = it },
                        note = draftNote,
                        onNoteChange = { draftNote = it },
                        stampText = draftStamp,
                        onStampTextChange = { draftStamp = it },
                        currentLayout = currentLayout,
                        onDone = { commitEdits() },
                    )
                } else if (currentLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL) {
                    // 竖排模式：东方卷轴 / 典藏立轴竖排题跋
                    VerticalExhibitEditorialSection(
                        plateHeader = plateHeader,
                        title = record.title,
                        note = record.note,
                        colophon = VerticalCuratorialLayout.formatVerticalColophon(
                            stampText = record.stampText,
                            timestampMillis = record.timestampMillis,
                        ),
                        moment = moment,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        onRequestEdit = {
                            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.65f)
                            isEditing = true
                        },
                    )
                } else {
                    // 横排模式：美术馆典藏画册展签
                    HorizontalExhibitEditorialSection(
                        plateHeader = plateHeader,
                        title = record.title,
                        note = record.note,
                        stampText = record.stampText.ifBlank {
                            SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(record.timestampMillis))
                        },
                        moment = moment,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        onRequestEdit = {
                            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.65f)
                            isEditing = true
                        },
                    )
                }

                Spacer(modifier = Modifier.height(36.dp))
            }
        }
    }
}

/**
 * 顶部极简策展工具栏：左「返回展厅」、中「横排 / 竖排」机械分段切换、右「编辑 / 完成」。
 */
@Composable
private fun MuseumExhibitTopBar(
    currentLayout: String,
    isEditing: Boolean,
    onBack: () -> Unit,
    onSelectLayout: (String) -> Unit,
    onToggleEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        // 左：返回展厅
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .pointerInput(Unit) {
                    detectTapGestures { onBack() }
                }
                .padding(horizontal = 4.dp, vertical = 6.dp),
        ) {
            Canvas(modifier = Modifier.size(width = 7.dp, height = 12.dp)) {
                val path = Path().apply {
                    moveTo(size.width - 1.dp.toPx(), 1.dp.toPx())
                    lineTo(1.2.dp.toPx(), size.height * 0.5f)
                    lineTo(size.width - 1.dp.toPx(), size.height - 1.dp.toPx())
                }
                drawPath(
                    path = path,
                    color = InkTitle,
                    style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
            Text(
                text = "展厅",
                color = InkTitle,
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                letterSpacing = 1.sp,
            )
        }

        // 中：机械分段切换「横排 / 竖排」
        EditorialLayoutSegmentedToggle(
            currentLayout = currentLayout,
            onSelectLayout = onSelectLayout,
        )

        // 右：编辑 / 完成
        val actionShape = RoundedCornerShape(4.dp)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(actionShape)
                .then(
                    if (isEditing) {
                        Modifier
                            .background(InkTitle)
                            .border(0.6.dp, BrassHairline, actionShape)
                    } else {
                        Modifier
                            .background(PaperCardSurface.copy(alpha = 0.72f))
                            .border(0.6.dp, BrassHairline.copy(alpha = 0.75f), actionShape)
                    }
                )
                .pointerInput(isEditing) {
                    detectTapGestures { onToggleEdit() }
                }
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                text = if (isEditing) "完成" else "编辑",
                color = if (isEditing) PaperBgTop else InkTitle,
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                letterSpacing = 1.2.sp,
            )
        }
    }
}

/**
 * 机械分段切换控件：「横排」 / 「竖排」。
 */
@Composable
private fun EditorialLayoutSegmentedToggle(
    currentLayout: String,
    onSelectLayout: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerShape = RoundedCornerShape(4.dp)
    val isHorizontal = currentLayout != MemoryRecord.EDITORIAL_LAYOUT_VERTICAL

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(containerShape)
            .background(Color(0xFFE7E0D3))
            .border(0.6.dp, BrassHairline.copy(alpha = 0.72f), containerShape)
            .padding(2.dp),
    ) {
        SegmentedOptionChip(
            label = "横排",
            selected = isHorizontal,
            onClick = { onSelectLayout(MemoryRecord.EDITORIAL_LAYOUT_HORIZONTAL) },
        )
        Spacer(modifier = Modifier.width(2.dp))
        SegmentedOptionChip(
            label = "竖排",
            selected = !isHorizontal,
            onClick = { onSelectLayout(MemoryRecord.EDITORIAL_LAYOUT_VERTICAL) },
        )
    }
}

@Composable
private fun SegmentedOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val chipShape = RoundedCornerShape(3.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(chipShape)
            .background(if (selected) InkTitle else Color.Transparent)
            .pointerInput(selected) {
                detectTapGestures { onClick() }
            }
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = if (selected) PaperBgTop else InkMuted,
            fontFamily = LifeFonts.DisplaySerif,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            fontSize = 12.sp,
            letterSpacing = 1.2.sp,
        )
    }
}

/**
 * 细拉丝黄铜分割线（0.5dp）。
 */
@Composable
private fun BrassHairlineDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        BrassHairline.copy(alpha = 0.25f),
                        BrassHairline.copy(alpha = 0.85f),
                        BrassHairline.copy(alpha = 0.25f),
                    ),
                ),
            ),
    )
}

/**
 * 横排模式（HORIZONTAL — 美术馆典藏画册展签）。
 */
@Composable
private fun HorizontalExhibitEditorialSection(
    plateHeader: String,
    title: String,
    note: String,
    stampText: String,
    moment: MomentDefinition?,
    tiltX: Float,
    tiltY: Float,
    onRequestEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectTapGestures { onRequestEdit() }
            },
    ) {
        BrassHairlineDivider()

        Spacer(modifier = Modifier.height(16.dp))

        // 策展编号行（JetBrains Mono）
        Text(
            text = plateHeader,
            color = InkMuted,
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            letterSpacing = 1.1.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 优雅大号衬线题名（24sp，未填时显示克制占位「无题」）
        val hasTitle = title.isNotBlank()
        Text(
            text = if (hasTitle) title else "无题",
            color = if (hasTitle) InkTitle else InkPlaceholder,
            fontFamily = LifeFonts.DisplaySerif,
            fontWeight = FontWeight.Medium,
            fontSize = 24.sp,
            lineHeight = 34.sp,
            letterSpacing = 1.6.sp,
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 宽行距高雅展馆正文（15sp，行高 27sp，#332F2A）
        val hasNote = note.isNotBlank()
        Text(
            text = if (hasNote) note else "轻触此处，为这幅馆藏题写展品手记与策展说明。",
            color = if (hasNote) InkBody else InkPlaceholder,
            fontFamily = LifeFonts.DisplaySerif,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 27.sp,
            letterSpacing = 0.6.sp,
        )

        Spacer(modifier = Modifier.height(22.dp))

        BrassHairlineDivider()

        Spacer(modifier = Modifier.height(16.dp))

        // 底部落款与 1:1 3D PBR MedallionCoin（仅在存在关联徽章时显示，无进度分母）
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "INSCRIPTION · 落款",
                    color = InkMuted.copy(alpha = 0.80f),
                    fontFamily = LifeFonts.TechMono,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = stampText,
                    color = InkBody,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (moment != null) {
                Spacer(modifier = Modifier.width(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = moment.title,
                        color = Color(0xFF5A492C),
                        fontFamily = LifeFonts.DisplaySerif,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        letterSpacing = 0.8.sp,
                    )
                    MedallionCoin(
                        moment = moment,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        elevationDp = 4f,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
        }
    }
}

/**
 * 竖排模式（VERTICAL — 东方卷轴 / 典藏立轴竖排题跋）。
 */
@Composable
private fun VerticalExhibitEditorialSection(
    plateHeader: String,
    title: String,
    note: String,
    colophon: String,
    moment: MomentDefinition?,
    tiltX: Float,
    tiltY: Float,
    onRequestEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectTapGestures { onRequestEdit() }
            },
    ) {
        BrassHairlineDivider()

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = plateHeader,
            color = InkMuted,
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.Medium,
            fontSize = 10.sp,
            letterSpacing = 1.1.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(18.dp))

        // 自上而下、从右向左（Right-to-Left Vertical CJK）竖排题跋组件
        VerticalCuratorialText(
            title = title,
            note = note,
            colophon = colophon,
            modifier = Modifier.fillMaxWidth(),
        )

        if (moment != null) {
            Spacer(modifier = Modifier.height(20.dp))
            BrassHairlineDivider()
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                MedallionCoin(
                    moment = moment,
                    tiltX = tiltX,
                    tiltY = tiltY,
                    elevationDp = 4f,
                    modifier = Modifier.size(36.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = moment.title,
                    color = Color(0xFF5A492C),
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    letterSpacing = 1.0.sp,
                )
            }
        }
    }
}

/**
 * 真正的自上而下、从右向左（Right-to-Left Vertical CJK）东方卷轴竖排排版组件：
 * - 首列（最右侧）：大号竖排题名（未填时显示克制占位「无题」）
 * - 中间多列（从右向左自然展开）：竖排展馆手记正文，支持超长手记横向自然滚动（从右向左阅读流）
 * - 末列（最左侧）：竖排日期/落款并落一枚朱砂红策展小篆印章（「藏」）
 * - 列间配极细淡金/朱砂竖向乌丝栏（0.5dp）
 */
@Composable
fun VerticalCuratorialText(
    title: String,
    note: String,
    colophon: String,
    modifier: Modifier = Modifier,
) {
    val displayTitle = title.trim().ifEmpty { "无题" }
    val titleChars = remember(displayTitle) {
        displayTitle.map { VerticalCuratorialLayout.mapVerticalPunctuation(it).toString() }
    }
    val bodyColumns = remember(note) {
        val raw = VerticalCuratorialLayout.splitColumns(note, maxCharsPerColumn = 11)
        if (raw.isEmpty()) {
            VerticalCuratorialLayout.splitColumns("轻触题写展品手记", maxCharsPerColumn = 11)
        } else {
            raw
        }
    }
    val hasNote = note.isNotBlank()
    val hasTitle = title.isNotBlank()
    val colophonChars = remember(colophon) {
        colophon.trim().take(18).map { VerticalCuratorialLayout.mapVerticalPunctuation(it).toString() }
    }

    val scrollState = rememberScrollState()
    val rulingColor = BrassHairline.copy(alpha = 0.45f)

    // 外框配淡雅卷轴上下界栏与横向从右向左自然滚动（reverseScrolling = true 使初始视口锚定在最右首列）
    Box(
        contentAlignment = Alignment.CenterEnd,
        modifier = modifier
            .fillMaxWidth()
            .background(PaperCardSurface.copy(alpha = 0.55f), RoundedCornerShape(3.dp))
            .border(0.5.dp, BrassHairline.copy(alpha = 0.55f), RoundedCornerShape(3.dp))
            .padding(vertical = 20.dp, horizontal = 14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.End,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState, reverseScrolling = true)
                .height(IntrinsicSize.Min),
        ) {
            // 视觉最左侧：末列（竖排日期/落款 + 朱砂红小篆印章「藏」）
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 10.dp),
            ) {
                Spacer(modifier = Modifier.weight(1f, fill = true))
                colophonChars.forEach { ch ->
                    Text(
                        text = ch,
                        color = InkMuted,
                        fontFamily = LifeFonts.DisplaySerif,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                CinnabarSealStamp(character = "藏")
            }

            // 竖向乌丝栏（0.5dp）
            VerticalRulingLine(color = rulingColor)

            // 视觉中部：正文多列（反转以实现逻辑索引 0 紧邻最右侧首列，从右向左阅读）
            val visualBodyColumns = bodyColumns.reversed()
            visualBodyColumns.forEachIndexed { idx, columnChars ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 2.dp),
                ) {
                    columnChars.forEach { ch ->
                        Text(
                            text = ch,
                            color = if (hasNote) InkBody else InkPlaceholder,
                            fontFamily = LifeFonts.DisplaySerif,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                        )
                    }
                }
                if (idx < visualBodyColumns.lastIndex) {
                    VerticalRulingLine(color = rulingColor)
                }
            }

            // 首列与正文间朱砂淡金乌丝栏
            VerticalRulingLine(color = CinnabarSealRed.copy(alpha = 0.34f))

            // 视觉最右侧：首列（大号竖排题名）
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            ) {
                titleChars.forEach { ch ->
                    Text(
                        text = ch,
                        color = if (hasTitle) InkTitle else InkPlaceholder,
                        fontFamily = LifeFonts.DisplaySerif,
                        fontWeight = FontWeight.Medium,
                        fontSize = 21.sp,
                        lineHeight = 29.sp,
                    )
                }
            }
        }
    }
}

/**
 * 极细竖向乌丝栏（0.5dp）。
 */
@Composable
private fun VerticalRulingLine(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(0.5.dp)
            .background(color),
    )
}

/**
 * 朱砂红策展小篆印章（「藏」/「印」）。
 */
@Composable
private fun CinnabarSealStamp(
    character: String,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(24.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeW = 1.4.dp.toPx()
            val inset = strokeW * 0.6f
            // 朱砂红微旧印泥外框
            drawRoundRect(
                color = CinnabarSealRed,
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2f, size.height - inset * 2f),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                style = Stroke(width = strokeW),
            )
            // 细微内栏线
            val innerInset = 3.2.dp.toPx()
            drawRect(
                color = CinnabarSealRed.copy(alpha = 0.55f),
                topLeft = Offset(innerInset, innerInset),
                size = Size(size.width - innerInset * 2f, size.height - innerInset * 2f),
                style = Stroke(width = 0.5.dp.toPx()),
            )
        }
        Text(
            text = character,
            color = CinnabarSealRed,
            fontFamily = LifeFonts.DisplaySerif,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * 克制高雅的无酸纸就地编辑卡片（不使用弹窗，不使用刺眼蓝色系统下划线）。
 */
@Composable
private fun MuseumExhibitEditorCard(
    title: String,
    onTitleChange: (String) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    stampText: String,
    onStampTextChange: (String) -> Unit,
    currentLayout: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(4.dp)
    val layoutLabel = if (currentLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL) {
        "东方卷轴竖排题跋"
    } else {
        "典藏画册横排"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(PaperCardSurface)
            .border(0.6.dp, BrassHairline.copy(alpha = 0.78f), cardShape)
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "CURATORIAL NOTES · 展品编撰",
                color = InkMuted,
                fontFamily = LifeFonts.TechMono,
                fontSize = 10.sp,
                letterSpacing = 1.1.sp,
            )
            Text(
                text = layoutLabel,
                color = Color(0xFF8B6F3E),
                fontFamily = LifeFonts.DisplaySerif,
                fontSize = 11.sp,
                letterSpacing = 0.8.sp,
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 1. 展品题名（单行高雅衬线输入框）
        Text(
            text = "展品题名",
            color = InkMuted,
            fontFamily = LifeFonts.DisplaySerif,
            fontSize = 11.sp,
            letterSpacing = 1.0.sp,
        )
        Spacer(modifier = Modifier.height(6.dp))
        CuratorialInlineField(
            value = title,
            onValueChange = onTitleChange,
            placeholder = "无题",
            textStyle = TextStyle(
                color = InkTitle,
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.Medium,
                fontSize = 20.sp,
                letterSpacing = 1.2.sp,
            ),
            singleLine = true,
        )

        Spacer(modifier = Modifier.height(18.dp))

        // 2. 展馆手记 / 作品说明（多行舒展手记输入框，支持自由换行）
        Text(
            text = "展馆手记 / 作品说明",
            color = InkMuted,
            fontFamily = LifeFonts.DisplaySerif,
            fontSize = 11.sp,
            letterSpacing = 1.0.sp,
        )
        Spacer(modifier = Modifier.height(6.dp))
        CuratorialInlineField(
            value = note,
            onValueChange = onNoteChange,
            placeholder = "写下此刻的光影、心境或故事，支持自由换行……",
            textStyle = TextStyle(
                color = InkBody,
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.Normal,
                fontSize = 15.sp,
                lineHeight = 26.sp,
                letterSpacing = 0.5.sp,
            ),
            singleLine = false,
            minLines = 4,
        )

        Spacer(modifier = Modifier.height(18.dp))

        // 3. 落款 / 拍摄铭文（等宽/衬线落款输入框，默认回填拍摄钢印）
        Text(
            text = "落款 / 拍摄铭文",
            color = InkMuted,
            fontFamily = LifeFonts.DisplaySerif,
            fontSize = 11.sp,
            letterSpacing = 1.0.sp,
        )
        Spacer(modifier = Modifier.height(6.dp))
        CuratorialInlineField(
            value = stampText,
            onValueChange = onStampTextChange,
            placeholder = "2026.12.29 · 35MM",
            textStyle = TextStyle(
                color = InkBody,
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                letterSpacing = 0.8.sp,
            ),
            singleLine = true,
        )

        Spacer(modifier = Modifier.height(20.dp))

        // 底部保存落盘操作条
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .background(InkTitle)
                .border(0.6.dp, BrassHairline, RoundedCornerShape(4.dp))
                .pointerInput(Unit) {
                    detectTapGestures { onDone() }
                }
                .padding(vertical = 11.dp),
        ) {
            Text(
                text = "保存并归档展签",
                color = PaperBgTop,
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                letterSpacing = 1.8.sp,
            )
        }
    }
}

/**
 * 无刺眼蓝色系统下划线的无酸纸内联输入框（使用温润黄铜光标与 0.5dp 细底线）。
 */
@Composable
private fun CuratorialInlineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    textStyle: TextStyle,
    singleLine: Boolean,
    minLines: Int = 1,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = textStyle,
            singleLine = singleLine,
            minLines = minLines,
            cursorBrush = SolidColor(BrassHairline),
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = textStyle.copy(color = InkPlaceholder),
                        )
                    }
                    innerTextField()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(BrassHairline.copy(alpha = 0.55f)),
        )
    }
}
