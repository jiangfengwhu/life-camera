package com.lifecamera.app.ui.detail

import com.lifecamera.app.data.PhotoExifContract
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 随记编辑聚焦态快捷微印章类型（单色出版级克制微辅助）。
 */
enum class EditorialQuickStampKind {
    /** 拍摄时刻（如 `16:15`） */
    CAPTURE_TIME,

    /** 光学焦段与画幅比例（如 `35mm · 1:1`） */
    OPTICS_FORMAT,
}

/**
 * 随记编辑聚焦态快捷微印章数据模型：
 * - [kind]：微印章语义类别；
 * - [actionLabel]：单行微钮克制中文标签（`插入时刻` / `插入画幅`）；
 * - [stampText]：实际写入随记正文的等宽微印章文本（如 `16:15`、`35mm · 1:1`）；
 * - [contentDescription]：供 TalkBack 朗读的自然中文无障碍描述。
 */
data class EditorialQuickStamp(
    val kind: EditorialQuickStampKind,
    val actionLabel: String,
    val stampText: String,
    val contentDescription: String,
)

/**
 * 第 55 轮高级杂志风展品详情页标题与随记排印、防丢落盘与无障碍契约（纯 Kotlin，零 Android UI 依赖）：
 *
 * 对标 Cereal / Kinfolk / MUBI / iA Writer 无框出版写作体验：
 * 1. **安全排印清洗（不干扰中文输入法组合态）**：[normalizeCommittedTitle] 与 [normalizeCommittedNote]
 *    仅在失焦、防抖静默落盘或提交时执行，绝不在逐键输入时改写组合态文本；
 * 2. **聚焦态快捷微印章**：[buildEditorialQuickStamps] 与 [appendEditorialStamp] 提供时刻与光学画幅
 *    两枚极克制单色微印章，智能处理空文本、空格与换行拼接；
 * 3. **脏状态检测与防丢**：[hasUnsavedEditorialChanges] 配合 [AUTO_SAVE_DEBOUNCE_MS]（350ms）
 *    实现防抖静默落盘与离场即时冲刷，杜绝用户写完随记直接返回或切展品导致内容丢失。
 */
object EditorialNoteTypographyContract {

    /** 标题最大字符数（保护大字号衬线标题版式不被极端长文本撑破） */
    const val MAX_TITLE_LENGTH: Int = 40

    /** 随记最大字符数（保护杂志跨页正文舒展节奏） */
    const val MAX_NOTE_LENGTH: Int = 400

    /** 静默自动落盘防抖间隔（毫秒） */
    const val AUTO_SAVE_DEBOUNCE_MS: Long = 350L

    /** 聚焦编辑态左侧暖象牙垂直导引线宽度（dp） */
    const val FOCUS_GUIDE_LINE_WIDTH_DP: Float = 0.5f

    /** 聚焦编辑态左侧暖象牙垂直导引线基础色（`#CFCAC0`） */
    const val FOCUS_GUIDE_LINE_COLOR_ARGB: Int = 0xFFCFCAC0.toInt()

    /** 聚焦编辑态左侧暖象牙垂直导引线目标透明度（40%） */
    const val FOCUS_GUIDE_LINE_ALPHA: Float = 0.40f

    /** 随记正文黄金排印字号与行高（15.sp / 26.sp，行高比 1.733） */
    const val NOTE_BODY_FONT_SIZE_SP: Float = 15f
    const val NOTE_BODY_LINE_HEIGHT_SP: Float = 26f

    /** 随记多段阅读呼吸段落间距（dp） */
    const val NOTE_PARAGRAPH_SPACING_DP: Float = 10f

    /** 随记聚焦微印章栏标签常量 */
    const val ACTION_INSERT_TIME: String = "插入时刻"
    const val ACTION_INSERT_FORMAT: String = "插入画幅"
    const val ACTION_DONE_EDITING: String = "完成"
    const val CONTENT_DESC_DONE_EDITING: String = "完成编辑并保存"

    private val TIME_STAMP_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    private val INLINE_WHITESPACE_REGEX = Regex("[\\s\\u00A0\\u3000]+")
    private val EXCESS_BLANK_LINES_REGEX = Regex("\\n{3,}")

    /**
     * 标题提交/失焦排印清洗：
     * - 去除首尾空白（含全角空格与不换行空格）；
     * - 将内部换行与连续空白折叠为单个空格；
     * - 长度安全钳位至 `<= 40` 字符（不劈裂 UTF-16 代理对）。
     */
    fun normalizeCommittedTitle(raw: String): String {
        if (raw.isEmpty()) return ""
        val collapsed = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(INLINE_WHITESPACE_REGEX, " ")
            .trimEditorialWhitespace()
        if (collapsed.isEmpty()) return ""
        return clampLengthSafely(collapsed, MAX_TITLE_LENGTH).trimEditorialWhitespace()
    }

    /**
     * 随记提交/失焦排印清洗：
     * - 统一换行符为 `\n`，剔除每行行尾多余空白（将仅含空白的行归零为空行）；
     * - 去除整段首尾多余空白与首尾空行；
     * - 合并连续 2 个及以上空行（即 3 个及以上连续换行符）为至多 1 个呼吸段落空行（`\n\n`）；
     * - 长度安全钳位至 `<= 400` 字符（不劈裂 UTF-16 代理对）。
     */
    fun normalizeCommittedNote(raw: String): String {
        if (raw.isEmpty()) return ""
        val unifiedLines = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .map { line -> line.trimEndEditorialWhitespace() }
            .joinToString("\n")
            .trimEditorialWhitespace()
        if (unifiedLines.isEmpty()) return ""
        val foldedParagraphs = unifiedLines.replace(EXCESS_BLANK_LINES_REGEX, "\n\n")
        return clampLengthSafely(foldedParagraphs, MAX_NOTE_LENGTH).trimEditorialWhitespace()
    }

    /**
     * 将已清洗或待渲染的随记按呼吸空行拆分为段落列表，供阅读态施加克制段落间距。
     */
    fun splitReadingParagraphs(note: String): List<String> {
        val normalized = normalizeCommittedNote(note)
        if (normalized.isEmpty()) return emptyList()
        return normalized
            .split("\n\n")
            .map { it.trimEditorialWhitespace() }
            .filter { it.isNotEmpty() }
    }

    /**
     * 生成随记聚焦编辑态下的 2 枚极克制单色出版级快捷微印章：
     * 1. 时刻微印章（如 `16:15`）；
     * 2. 光学画幅微印章（如 `35mm · 1:1`；自动过滤 `< 8mm` 异常物理焦段，缺失时优雅降级为画幅比例或 `3:4`）。
     */
    fun buildEditorialQuickStamps(
        capturedAtMillis: Long,
        focalLengthMm: String?,
        aspectRatioLabel: String?,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<EditorialQuickStamp> {
        val safeMillis = capturedAtMillis.coerceAtLeast(0L)
        val timeText = Instant.ofEpochMilli(safeMillis)
            .atZone(zoneId)
            .format(TIME_STAMP_FORMATTER)

        val cleanFocal = PhotoExifContract.sanitizeColophonFocalLength(focalLengthMm)
        val cleanAspect = aspectRatioLabel?.trimEditorialWhitespace()?.takeIf { it.isNotEmpty() }
        val opticsFormatText = listOfNotNull(cleanFocal, cleanAspect)
            .takeIf { it.isNotEmpty() }
            ?.joinToString(PhotoExifContract.SUMMARY_SEPARATOR)
            ?: "3:4"

        return listOf(
            EditorialQuickStamp(
                kind = EditorialQuickStampKind.CAPTURE_TIME,
                actionLabel = ACTION_INSERT_TIME,
                stampText = timeText,
                contentDescription = "插入拍摄时刻 $timeText",
            ),
            EditorialQuickStamp(
                kind = EditorialQuickStampKind.OPTICS_FORMAT,
                actionLabel = ACTION_INSERT_FORMAT,
                stampText = opticsFormatText,
                contentDescription = "插入光学画幅 $opticsFormatText",
            ),
        )
    }

    /**
     * 智能将快捷微印章拼接至当前随记草稿：
     * - 空或全空白随记：直接返回微印章文本；
     * - 末尾已含换行或空格/制表符：直接衔接，不产生多余重复空格；
     * - 末尾为常规文字：自动插入单个空格分隔；
     * - 长度保护：若拼接后超出 [MAX_NOTE_LENGTH] 则保持原草稿不变，避免截断用户既有文字。
     */
    fun appendEditorialStamp(currentNote: String, stamp: String): String {
        val cleanStamp = stamp.trimEditorialWhitespace()
        if (cleanStamp.isEmpty()) return currentNote
        if (currentNote.isBlank()) {
            return clampLengthSafely(cleanStamp, MAX_NOTE_LENGTH)
        }
        val lastChar = currentNote.last()
        val needsSpace = lastChar != '\n' &&
            lastChar != '\r' &&
            lastChar != ' ' &&
            lastChar != '\t' &&
            lastChar != '\u3000' &&
            lastChar != '\u00A0'
        val candidate = if (needsSpace) {
            "$currentNote $cleanStamp"
        } else {
            "$currentNote$cleanStamp"
        }
        return if (candidate.length <= MAX_NOTE_LENGTH) candidate else currentNote
    }

    /**
     * 脏状态检测：基于排印清洗后的语义等价性判断草稿相对已持久化内容是否存在未保存改动。
     */
    fun hasUnsavedEditorialChanges(
        savedTitle: String,
        savedNote: String,
        draftTitle: String,
        draftNote: String,
    ): Boolean {
        return normalizeCommittedTitle(savedTitle) != normalizeCommittedTitle(draftTitle) ||
            normalizeCommittedNote(savedNote) != normalizeCommittedNote(draftNote)
    }

    /**
     * 构建标题区的自然中文 TalkBack 无障碍描述。
     */
    fun buildTitleFieldAccessibilityDescription(
        title: String,
        isFocused: Boolean,
    ): String {
        val clean = normalizeCommittedTitle(title)
        return if (isFocused) {
            if (clean.isEmpty()) "正在编辑标题，当前为空" else "正在编辑标题：$clean"
        } else {
            if (clean.isEmpty()) "标题未填写，轻点添加标题" else "标题：$clean，轻点编辑"
        }
    }

    /**
     * 构建随记区的自然中文 TalkBack 无障碍描述。
     */
    fun buildNoteFieldAccessibilityDescription(
        note: String,
        isFocused: Boolean,
    ): String {
        val clean = normalizeCommittedNote(note)
        return if (isFocused) {
            if (clean.isEmpty()) "正在编辑随记，当前为空" else "正在编辑随记：$clean"
        } else {
            if (clean.isEmpty()) "随记未填写，轻点写下这一刻的注脚" else "随记：$clean，轻点编辑"
        }
    }

    /**
     * 返回快捷微印章动作的自然中文 TalkBack 无障碍描述。
     */
    fun buildQuickStampAccessibilityDescription(stamp: EditorialQuickStamp): String {
        return stamp.contentDescription.trimEditorialWhitespace().ifEmpty {
            "${stamp.actionLabel} ${stamp.stampText}".trim()
        }
    }

    private fun String.trimEditorialWhitespace(): String =
        trim { ch -> ch.isWhitespace() || ch == '\u3000' || ch == '\u00A0' }

    private fun String.trimEndEditorialWhitespace(): String =
        trimEnd { ch -> ch.isWhitespace() || ch == '\u3000' || ch == '\u00A0' }

    private fun clampLengthSafely(text: String, maxChars: Int): String {
        if (maxChars <= 0 || text.isEmpty()) return ""
        if (text.length <= maxChars) return text
        var end = maxChars
        if (end > 0 && Character.isHighSurrogate(text[end - 1])) {
            end -= 1
        }
        return text.substring(0, end)
    }
}
