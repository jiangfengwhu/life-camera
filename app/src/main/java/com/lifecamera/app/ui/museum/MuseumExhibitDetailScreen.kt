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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.shaders.cottonPaperBackground
import com.lifecamera.app.ui.components.MedallionCoin
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ZineBgCream = Color(0xFFFAF9F6)
private val ZineCardSurface = Color(0xFFFFFFFF)
private val ZineSoftBorder = Color(0xFFEAE7E0)
private val ZineCapsuleTrack = Color(0xFFF1EFEA)
private val ZineInkTitle = Color(0xFF1E1F22)
private val ZineInkBody = Color(0xFF3A3C40)
private val ZineInkMuted = Color(0xFF7D8087)
private val ZineInkPlaceholder = Color(0xFFA5A8AF)
private val ZineMintDot = Color(0xFF2EC4B6)
private val ZineOrangeDot = Color(0xFFFF6B35)
private val ZineSkyDot = Color(0xFF5FA8D3)

/**
 * 现代日韩小清新杂志画册（横版/竖版）排版工具集（便于单元测试覆盖）。
 */
object VerticalCuratorialLayout {

    /**
     * 中文竖排行首禁则标点集（避头尾：不得出现在新列首位，自动吸附至上一列末尾）。
     */
    private val LINE_START_PROHIBITED: Set<Char> = setOf(
        '，', '。', '、', '；', '：', '！', '？', '》', '」', '』', '】', '）', '”', '’',
        ',', '.', ';', ':', '!', '?', ')',
        '︐', '︒', '︑', '︔', '︓', '︕', '︖', '︾', '﹂', '﹄', '︼', '︶',
    )

    /**
     * 需要施加右上光学偏移的竖排标点字形集。
     */
    private val TOP_RIGHT_OPTICAL_PUNCTUATION: Set<Char> = setOf(
        '︐', '︒', '︑', '︔', '︓', '︕', '︖', '，', '。', '、', '；', '：', '！', '？',
    )

    /**
     * 将手记文本按「自上而下、从右向左」的现代日韩杂志竖排阅读流切分为若干列，
     * 并遵循中文行首禁则（避头尾，将 `，。、；：！？》」』】）` 自动吸附至上一列末尾）。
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
            val mappedChars = trimmed.map { mapVerticalPunctuation(it) }
            var index = 0
            while (index < mappedChars.size) {
                var end = (index + safeLimit).coerceAtMost(mappedChars.size)
                // 行首禁则：若下一列首位为禁则标点，将其吸附至当前列末尾（处理连续禁则标点如 `。”`）
                while (end < mappedChars.size && mappedChars[end] in LINE_START_PROHIBITED) {
                    end++
                }
                result.add(mappedChars.subList(index, end).map { it.toString() })
                index = end
            }
        }
        return result
    }

    /**
     * 将常见横排标点映射为清爽的竖排标点字形（覆盖 `，。、；：！？“”‘’（）《》【】「」『』—…`）。
     */
    fun mapVerticalPunctuation(ch: Char): Char = when (ch) {
        '，' -> '︐'
        '。' -> '︒'
        '、' -> '︑'
        '；' -> '︔'
        '：' -> '︓'
        '！' -> '︕'
        '？' -> '︖'
        '“' -> '﹁'
        '”' -> '﹂'
        '‘' -> '﹃'
        '’' -> '﹄'
        '（', '(' -> '︵'
        '）', ')' -> '︶'
        '《' -> '︽'
        '》' -> '︾'
        '【' -> '︻'
        '】' -> '︼'
        '—', '-' -> '︱'
        '…' -> '︙'
        '「' -> '﹁'
        '」' -> '﹂'
        '『' -> '﹃'
        '』' -> '﹄'
        else -> ch
    }

    /**
     * 判断字符在竖排渲染中是否需要右上光学微偏移。
     */
    fun needsTopRightOpticalOffset(glyph: String): Boolean =
        glyph.length == 1 && glyph[0] in TOP_RIGHT_OPTICAL_PUNCTUATION

    /**
     * 生成清爽的现代胶片元信息标签（如 `NO.01 · 2026.12.29 · 35MM`）。
     */
    fun formatPlateHeader(exhibitNumber: Int, stampText: String, timestampMillis: Long): String {
        val photoNo = exhibitNumber.coerceAtLeast(1).toString().padStart(2, '0')
        val meta = stampText.trim().ifEmpty {
            val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(timestampMillis))
            "$dateStr · 35MM"
        }
        return "NO.$photoNo · $meta"
    }

    /**
     * 生成清爽现代的胶片日期/标签文字（如 `2026.12.29 · 35MM`，若用户填写了自定义标签则原样保留）。
     */
    fun formatVerticalColophon(stampText: String, timestampMillis: Long): String {
        val custom = stampText.trim()
        if (custom.isNotEmpty()) {
            return custom
        }
        val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(timestampMillis))
        return "$dateStr · 35MM"
    }
}

/**
 * 东京/首尔小清新摄影画册照片详情页（支持 Shared Element Transition 无缝物理飞跃、横版/竖版切换与轻量就地编辑）：
 * - 整体材质：清爽通透的日光奶油白画册纸 + 轻盈柔雾分割线
 * - 顶部清爽工具栏：左「返回」· 中「横版 / 竖版」奶油白胶囊切换 · 右「编辑 / 完成」
 * - 横版模式（HORIZONTAL）：胶片元信息小标签 + 清爽大标题 + 舒朗手记正文 + 轻量拍立得风格日期与 3D 场景徽章小卡片
 * - 竖版模式（VERTICAL）：现代日韩杂志/东京美术馆海报竖排排版（右侧起排、呼吸感留白、零框线、清爽胶片小标签 + 迷你 3D 徽章）
 * - 就地编辑态：清爽白瓷卡片内直接编辑，`VELVET_LATCH` 轻触保存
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
                SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(record.timestampMillis)) + " · 35MM"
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

    LaunchedEffect(record.title, record.note, record.stampText, record.editorialLayout, isEditing) {
        if (!isEditing) {
            draftTitle = record.title
            draftNote = record.note
            draftStamp = record.stampText.ifBlank {
                SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(record.timestampMillis)) + " · 35MM"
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

    fun cancelEdits() {
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK, volume = 0.65f)
        draftTitle = record.title
        draftNote = record.note
        draftStamp = record.stampText.ifBlank {
            SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(record.timestampMillis)) + " · 35MM"
        }
        currentLayout = if (record.editorialLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL) {
            MemoryRecord.EDITORIAL_LAYOUT_VERTICAL
        } else {
            MemoryRecord.EDITORIAL_LAYOUT_HORIZONTAL
        }
        isEditing = false
    }

    BackHandler(enabled = isEditing) {
        cancelEdits()
    }

    val filmMetaHeader = remember(exhibitNumber, record.stampText, record.timestampMillis, draftStamp, isEditing) {
        VerticalCuratorialLayout.formatPlateHeader(
            exhibitNumber = exhibitNumber,
            stampText = if (isEditing) draftStamp else record.stampText,
            timestampMillis = record.timestampMillis,
        )
    }

    val filmTag = remember(record.stampText, record.timestampMillis) {
        VerticalCuratorialLayout.formatVerticalColophon(
            stampText = record.stampText,
            timestampMillis = record.timestampMillis,
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            // 清爽通透的日光奶油白画册纸
            .cottonPaperBackground(
                tiltX = tiltX,
                tiltY = tiltY,
                warmth = 0.12f,
                deboss = 0.08f,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // 顶部极简小清新工具栏（左：返回 / 取消；中：横版 / 竖版；右：编辑 / 完成）
            MuseumExhibitTopBar(
                currentLayout = currentLayout,
                isEditing = isEditing,
                onBack = {
                    if (isEditing) {
                        cancelEdits()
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

            SoftGalleryDivider(modifier = Modifier.padding(horizontal = 24.dp))

            // 照片画框与清爽画册排版区
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
            ) {
                Spacer(modifier = Modifier.height(if (currentLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL && !isEditing) 18.dp else 22.dp))

                // Shared Element 承接的 3D 画框（key 与照片墙完全一致）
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

                Spacer(modifier = Modifier.height(22.dp))

                if (isEditing) {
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
                    // 竖版模式：现代日韩杂志/东京美术馆海报风竖排排版
                    VerticalExhibitEditorialSection(
                        filmTag = filmTag,
                        title = record.title,
                        note = record.note,
                        moment = moment,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        onRequestEdit = {
                            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.65f)
                            isEditing = true
                        },
                    )
                } else {
                    // 横版模式：东京/首尔小清新胶片杂志内页
                    HorizontalExhibitEditorialSection(
                        filmMetaHeader = filmMetaHeader,
                        title = record.title,
                        note = record.note,
                        stampText = filmTag,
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
 * 顶部清爽工具栏：左「返回 / 取消」、中「横版 / 竖版」奶油白胶囊切换、右「编辑 / 完成」。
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
        // 左：返回 / 取消
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .pointerInput(isEditing) {
                    detectTapGestures { onBack() }
                }
                .padding(horizontal = 6.dp, vertical = 6.dp),
        ) {
            if (!isEditing) {
                Canvas(modifier = Modifier.size(width = 7.dp, height = 12.dp)) {
                    val path = Path().apply {
                        moveTo(size.width - 1.dp.toPx(), 1.dp.toPx())
                        lineTo(1.2.dp.toPx(), size.height * 0.5f)
                        lineTo(size.width - 1.dp.toPx(), size.height - 1.dp.toPx())
                    }
                    drawPath(
                        path = path,
                        color = ZineInkTitle,
                        style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
            Text(
                text = if (isEditing) "取消" else "返回",
                color = if (isEditing) ZineInkMuted else ZineInkTitle,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                letterSpacing = 0.4.sp,
            )
        }

        // 中：极简奶油白 + 浅炭黑胶囊分段切换「横版 / 竖版」
        EditorialLayoutSegmentedToggle(
            currentLayout = currentLayout,
            onSelectLayout = onSelectLayout,
        )

        // 右：编辑 / 完成
        val actionShape = RoundedCornerShape(999.dp)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(actionShape)
                .then(
                    if (isEditing) {
                        Modifier.background(ZineInkTitle)
                    } else {
                        Modifier
                            .background(ZineCardSurface.copy(alpha = 0.92f))
                            .border(1.dp, ZineSoftBorder, actionShape)
                    }
                )
                .pointerInput(isEditing) {
                    detectTapGestures { onToggleEdit() }
                }
                .padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            Text(
                text = if (isEditing) "完成" else "编辑",
                color = if (isEditing) Color.White else ZineInkTitle,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                letterSpacing = 0.5.sp,
            )
        }
    }
}

/**
 * 现代极简奶油白+浅炭黑胶囊分段切换：「横版」 / 「竖版」。
 */
@Composable
private fun EditorialLayoutSegmentedToggle(
    currentLayout: String,
    onSelectLayout: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerShape = RoundedCornerShape(999.dp)
    val isHorizontal = currentLayout != MemoryRecord.EDITORIAL_LAYOUT_VERTICAL

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(containerShape)
            .background(ZineCapsuleTrack)
            .border(1.dp, ZineSoftBorder, containerShape)
            .padding(3.dp),
    ) {
        SegmentedOptionChip(
            label = "横版",
            selected = isHorizontal,
            onClick = { onSelectLayout(MemoryRecord.EDITORIAL_LAYOUT_HORIZONTAL) },
        )
        Spacer(modifier = Modifier.width(2.dp))
        SegmentedOptionChip(
            label = "竖版",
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
    val chipShape = RoundedCornerShape(999.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(chipShape)
            .background(if (selected) ZineInkTitle else Color.Transparent)
            .pointerInput(selected) {
                detectTapGestures { onClick() }
            }
            .padding(horizontal = 14.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else ZineInkMuted,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 12.sp,
            letterSpacing = 0.5.sp,
        )
    }
}

/**
 * 轻盈柔雾分割线（0.7dp）。
 */
@Composable
private fun SoftGalleryDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(0.7.dp)
            .background(ZineSoftBorder),
    )
}

/**
 * 横版模式（HORIZONTAL — 东京/首尔小清新胶片杂志内页）。
 */
@Composable
private fun HorizontalExhibitEditorialSection(
    filmMetaHeader: String,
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
        modifier = modifier.fillMaxWidth(),
    ) {
        // 仅文案区轻触进入编辑态，避免点击底部 3D 场景徽章时误触发编辑
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(ZineCardSurface.copy(alpha = 0.90f))
                .border(1.dp, ZineSoftBorder, RoundedCornerShape(20.dp))
                .pointerInput(Unit) {
                    detectTapGestures { onRequestEdit() }
                }
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            // 顶部小清新胶片元信息标签（多巴胺薄荷/日光橘小圆点 + NO.01 · 2026.12.29 · 35MM）
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(ZineOrangeDot),
                )
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(ZineMintDot),
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = filmMetaHeader,
                    color = ZineInkMuted,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 清爽无衬线大标题
            val hasTitle = title.isNotBlank()
            Text(
                text = if (hasTitle) title else "给照片起个名字",
                color = if (hasTitle) ZineInkTitle else ZineInkPlaceholder,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                lineHeight = 30.sp,
                letterSpacing = 0.4.sp,
            )

            Spacer(modifier = Modifier.height(10.dp))

            // 舒朗手记正文
            val hasNote = note.isNotBlank()
            Text(
                text = if (hasNote) note else "写点今天的小心情吧…",
                color = if (hasNote) ZineInkBody else ZineInkPlaceholder,
                fontWeight = FontWeight.Normal,
                fontSize = 15.sp,
                lineHeight = 25.sp,
                letterSpacing = 0.2.sp,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 底部轻量拍立得风格日期/场景徽章小卡片
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(ZineCardSurface.copy(alpha = 0.88f))
                .border(1.dp, ZineSoftBorder, RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .pointerInput(Unit) {
                        detectTapGestures { onRequestEdit() }
                    },
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(ZineSkyDot),
                )
                Text(
                    text = stampText,
                    color = ZineInkBody,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (moment != null) {
                Spacer(modifier = Modifier.width(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = moment.title,
                        color = ZineInkTitle,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        letterSpacing = 0.3.sp,
                    )
                    MedallionCoin(
                        moment = moment,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        elevationDp = 4f,
                        modifier = Modifier.size(38.dp),
                    )
                }
            }
        }
    }
}

/**
 * 竖版模式（VERTICAL — 现代日韩杂志/东京美术馆海报风竖排排版）。
 */
@Composable
private fun VerticalExhibitEditorialSection(
    filmTag: String,
    title: String,
    note: String,
    moment: MomentDefinition?,
    tiltX: Float,
    tiltY: Float,
    onRequestEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxWidth(),
    ) {
        // 现代杂志风竖排文字卡（轻触进入编辑态，干净留白无框线）
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTapGestures { onRequestEdit() }
                },
        ) {
            VerticalCuratorialText(
                title = title,
                note = note,
                colophon = filmTag,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 底部清爽现代胶片小标签（彩色小圆点 + 2026.12.29 · 35MM + 迷你 3D 场景徽章）
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(ZineCardSurface.copy(alpha = 0.90f))
                .border(1.dp, ZineSoftBorder, RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(ZineMintDot),
                )
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(ZineOrangeDot),
                )
                Text(
                    text = filmTag,
                    color = ZineInkMuted,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    letterSpacing = 0.7.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (moment != null) {
                Spacer(modifier = Modifier.width(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = moment.title,
                        color = ZineInkTitle,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                    )
                    MedallionCoin(
                        moment = moment,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        elevationDp = 4f,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
        }
    }
}

/**
 * 现代日韩杂志/东京美术馆海报风竖排排版组件（自上而下、从右向左，干干净净、充满呼吸感）：
 * - 首列（最右侧）：清秀现代竖排标题（未填时显示「给照片起个名字」）
 * - 正文列（从右向左自然展开）：清爽呼吸感列间距，支持超长手记水平自然滚动
 * - 无古旧格线、无老气印章，呈现轻盈年轻的现代画册美感
 */
@Composable
fun VerticalCuratorialText(
    title: String,
    note: String,
    colophon: String,
    modifier: Modifier = Modifier,
) {
    val displayTitle = title.trim().ifEmpty { "给照片起个名字" }
    val titleChars = remember(displayTitle) {
        displayTitle.map { VerticalCuratorialLayout.mapVerticalPunctuation(it).toString() }
    }
    val bodyColumns = remember(note) {
        val raw = VerticalCuratorialLayout.splitColumns(note, maxCharsPerColumn = 11)
        if (raw.isEmpty()) {
            VerticalCuratorialLayout.splitColumns("写点今天的小心情吧…", maxCharsPerColumn = 11)
        } else {
            raw
        }
    }
    val hasNote = note.isNotBlank()
    val hasTitle = title.isNotBlank()

    val scrollState = rememberScrollState()
    val cardShape = RoundedCornerShape(22.dp)

    Box(
        contentAlignment = Alignment.CenterEnd,
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(ZineCardSurface.copy(alpha = 0.92f))
            .border(1.dp, ZineSoftBorder, cardShape)
            .drawWithContent {
                drawContent()
                val fadeW = 24.dp.toPx().coerceAtMost(size.width * 0.25f)
                if (scrollState.canScrollForward && fadeW > 1f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(ZineCardSurface.copy(alpha = 0.94f), Color.Transparent),
                            startX = 0f,
                            endX = fadeW,
                        ),
                        topLeft = Offset.Zero,
                        size = Size(fadeW, size.height),
                    )
                }
                if (scrollState.canScrollBackward && fadeW > 1f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, ZineCardSurface.copy(alpha = 0.94f)),
                            startX = size.width - fadeW,
                            endX = size.width,
                        ),
                        topLeft = Offset(size.width - fadeW, 0f),
                        size = Size(fadeW, size.height),
                    )
                }
            },
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.End,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState, reverseScrolling = true)
                .padding(vertical = 24.dp, horizontal = 20.dp)
                .height(IntrinsicSize.Min),
        ) {
            // 视觉最左侧：极简彩色小圆点呼吸收尾
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(end = 10.dp),
            ) {
                Spacer(modifier = Modifier.weight(1f, fill = true))
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(ZineMintDot.copy(alpha = 0.85f)),
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(ZineOrangeDot.copy(alpha = 0.85f)),
                )
            }

            // 视觉中部：正文多列（反转以实现逻辑索引 0 紧邻最右侧首列，从右向左阅读）
            val visualBodyColumns = bodyColumns.reversed()
            visualBodyColumns.forEach { columnChars ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                ) {
                    columnChars.forEach { ch ->
                        val opticalMod = if (VerticalCuratorialLayout.needsTopRightOpticalOffset(ch)) {
                            Modifier.offset(x = 3.5.dp, y = (-2.5).dp)
                        } else {
                            Modifier
                        }
                        Text(
                            text = ch,
                            color = if (hasNote) ZineInkBody else ZineInkPlaceholder,
                            fontWeight = FontWeight.Normal,
                            fontSize = 15.sp,
                            lineHeight = 23.sp,
                            modifier = opticalMod,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // 视觉最右侧：首列（清秀现代竖排标题）
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            ) {
                titleChars.forEach { ch ->
                    val opticalMod = if (VerticalCuratorialLayout.needsTopRightOpticalOffset(ch)) {
                        Modifier.offset(x = 4.dp, y = (-3).dp)
                    } else {
                        Modifier
                    }
                    Text(
                        text = ch,
                        color = if (hasTitle) ZineInkTitle else ZineInkPlaceholder,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 20.sp,
                        lineHeight = 28.sp,
                        modifier = opticalMod,
                    )
                }
            }
        }
    }
}

/**
 * 清爽白瓷就地编辑卡片（圆角轻盈、直白友好、无弹窗）。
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
    val cardShape = RoundedCornerShape(22.dp)
    val layoutLabel = if (currentLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL) {
        "竖版杂志风"
    } else {
        "横版画册风"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(ZineCardSurface)
            .border(1.dp, ZineSoftBorder, cardShape)
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(ZineOrangeDot),
                )
                Text(
                    text = "编辑小记",
                    color = ZineInkTitle,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                )
            }
            Text(
                text = layoutLabel,
                color = ZineInkMuted,
                fontSize = 11.sp,
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 1. 照片名字
        Text(
            text = "照片名字",
            color = ZineInkMuted,
            fontSize = 12.sp,
        )
        Spacer(modifier = Modifier.height(6.dp))
        CuratorialInlineField(
            value = title,
            onValueChange = onTitleChange,
            placeholder = "给照片起个名字",
            textStyle = TextStyle(
                color = ZineInkTitle,
                fontWeight = FontWeight.SemiBold,
                fontSize = 19.sp,
            ),
            singleLine = true,
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 2. 今天的小心情
        Text(
            text = "今天的小心情",
            color = ZineInkMuted,
            fontSize = 12.sp,
        )
        Spacer(modifier = Modifier.height(6.dp))
        CuratorialInlineField(
            value = note,
            onValueChange = onNoteChange,
            placeholder = "写点今天的小心情吧…",
            textStyle = TextStyle(
                color = ZineInkBody,
                fontWeight = FontWeight.Normal,
                fontSize = 15.sp,
                lineHeight = 24.sp,
            ),
            singleLine = false,
            minLines = 4,
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 3. 拍摄标签
        Text(
            text = "拍摄标签",
            color = ZineInkMuted,
            fontSize = 12.sp,
        )
        Spacer(modifier = Modifier.height(6.dp))
        CuratorialInlineField(
            value = stampText,
            onValueChange = onStampTextChange,
            placeholder = "2026.12.29 · 35MM",
            textStyle = TextStyle(
                color = ZineInkBody,
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                letterSpacing = 0.6.sp,
            ),
            singleLine = true,
        )

        Spacer(modifier = Modifier.height(20.dp))

        // 底部保存按钮
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(ZineInkTitle)
                .pointerInput(Unit) {
                    detectTapGestures { onDone() }
                }
                .padding(vertical = 12.dp),
        ) {
            Text(
                text = "保存好啦",
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                letterSpacing = 0.8.sp,
            )
        }
    }
}

/**
 * 清爽圆角内联输入框（使用活力橘光标与极细柔雾底线）。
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
            cursorBrush = SolidColor(LifeColors.ElectricOrange),
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = textStyle.copy(color = ZineInkPlaceholder),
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
                .height(0.8.dp)
                .background(ZineSoftBorder),
        )
    }
}
