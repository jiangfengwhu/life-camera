package com.lifecamera.app.data

import java.util.Locale

/**
 * 不可变展品待删凭证（两阶段可撤销删除窗口契约）。
 *
 * @property recordId 待移除展品的唯一记录 ID。
 * @property originalIndex 移除前在首页 3D 扇形卡组中的原始位置索引（恒 >= 0）。
 * @property photoPath 本地私有照片文件绝对路径（撤销窗口到期前绝不物理删除）。
 * @property requestedAtMs 用户触发移除时的时间戳（毫秒）。
 * @property expiresAtMs 撤销窗口自动到期时间戳（毫秒）。
 */
data class PendingExhibitDeletion(
    val recordId: String,
    val originalIndex: Int,
    val photoPath: String,
    val requestedAtMs: Long,
    val expiresAtMs: Long,
)

/**
 * 调度新待删凭证时的确定性输出：
 * - [pending]：本次新建的待删凭证；
 * - [previousPathToCommitNow]：若之前已有未过期待删项且路径不同于本次待删项，输出需立即落盘删除的旧文件路径，确保连续删除多张时零泄漏；
 * - [previousRecordIdToCommitNow]：对应需立即提交索引清理的旧记录 ID。
 */
data class ScheduledDeletionResult(
    val pending: PendingExhibitDeletion,
    val previousPathToCommitNow: String? = null,
    val previousRecordIdToCommitNow: String? = null,
)

/**
 * 纯 Kotlin 可单测的展品可撤销删除与孤立照片文件静默清理契约（零 Android 硬件依赖）。
 *
 * 1. 两阶段可撤销删除：默认 4.5 秒防误删人文窗口，超时、连续删除下一张或退后台/销毁时才执行磁盘物理删除；
 * 2. 倒计时进度与原位恢复：严格防御时钟回拨、非有限值与越界索引；
 * 3. 存储卫生清扫：仅清理 `photos` 目录内未被引用的过期图片/临时文件（10 分钟保护窗 + 扩展名白名单），
 *    绝不触碰活跃展品、待删项、索引 JSON 与 `.bak` 备份文件。
 */
object ExhibitUndoDeleteContract {

    /** 默认撤销删除窗口时长：4.5 秒。 */
    const val UNDO_WINDOW_MS: Long = 4500L

    /** 孤立照片文件最小保护静默时长：默认 10 分钟，防止误删正在拍摄/显影/导入的临时文件。 */
    const val DEFAULT_ORPHAN_MIN_AGE_MS: Long = 10L * 60L * 1000L

    /** 仅允许清扫的图片与图片临时扩展名白名单（小写）。 */
    private val SAFE_ORPHAN_EXTENSIONS: Set<String> = setOf(
        ".jpg",
        ".jpeg",
        ".png",
        ".webp",
        ".tmp",
    )

    /** 绝对禁止触碰的索引/备份相关后缀（即使以 `.tmp` 结尾也不得碰）。 */
    private val PROTECTED_INDEX_SUFFIXES: List<String> = listOf(
        ".json",
        ".bak",
        ".json.tmp",
        ".bak.tmp",
    )

    /**
     * 创建带过期时间的待删凭证；若已有前一个待删项，输出需立即落盘物理删除的旧路径与旧记录 ID。
     */
    fun schedulePendingDeletion(
        recordId: String,
        originalIndex: Int,
        photoPath: String,
        nowMs: Long,
        windowMs: Long = UNDO_WINDOW_MS,
        existingPending: PendingExhibitDeletion? = null,
    ): ScheduledDeletionResult {
        val safeRecordId = recordId.trim()
        val safeIndex = originalIndex.coerceAtLeast(0)
        val safePhotoPath = photoPath.trim()
        val safeWindowMs = windowMs.coerceAtLeast(0L)
        val expiresAtMs = if (safeWindowMs > 0L && nowMs > Long.MAX_VALUE - safeWindowMs) {
            Long.MAX_VALUE
        } else {
            nowMs + safeWindowMs
        }

        val nextPending = PendingExhibitDeletion(
            recordId = safeRecordId,
            originalIndex = safeIndex,
            photoPath = safePhotoPath,
            requestedAtMs = nowMs,
            expiresAtMs = expiresAtMs,
        )

        val prev = existingPending
        val prevRecordId = prev?.recordId?.trim()?.takeIf { it.isNotEmpty() && it != safeRecordId }
        val prevPath = prev?.photoPath?.trim()?.takeIf { prevPathCandidate ->
            prevPathCandidate.isNotEmpty() &&
                normalizePathKey(prevPathCandidate) != normalizePathKey(safePhotoPath)
        }

        return ScheduledDeletionResult(
            pending = nextPending,
            previousPathToCommitNow = prevPath,
            previousRecordIdToCommitNow = prevRecordId,
        )
    }

    /**
     * 计算当前待删凭证的剩余倒计时比例（严格返回有限值 `0f..1f`），用于驱动撤销胶囊底边 1.5dp 暖金收缩进度线：
     * - 时钟回拨（`nowMs <= requestedAtMs`）安全返回 `1f`；
     * - 到期或零/负窗口安全返回 `0f`。
     */
    fun computeRemainingFraction(
        pending: PendingExhibitDeletion,
        nowMs: Long,
    ): Float {
        val totalMs = pending.expiresAtMs - pending.requestedAtMs
        if (totalMs <= 0L) return 0f
        if (nowMs <= pending.requestedAtMs) return 1f
        if (nowMs >= pending.expiresAtMs) return 0f
        val remainingMs = pending.expiresAtMs - nowMs
        val ratio = (remainingMs.toDouble() / totalMs.toDouble()).toFloat()
        return if (ratio.isFinite()) ratio.coerceIn(0f, 1f) else 0f
    }

    /**
     * 判断待删凭证在 [nowMs] 时刻是否已到期。
     */
    fun isExpired(
        pending: PendingExhibitDeletion,
        nowMs: Long,
    ): Boolean {
        if (pending.expiresAtMs <= pending.requestedAtMs) return true
        return nowMs >= pending.expiresAtMs
    }

    /**
     * 计算撤销删除时的原位恢复索引，安全钳位至 `0..currentListSize`。
     */
    fun computeRestoreIndex(
        originalIndex: Int,
        currentListSize: Int,
    ): Int {
        val safeSize = currentListSize.coerceAtLeast(0)
        return originalIndex.coerceIn(0, safeSize)
    }

    /**
     * 严格识别照片目录中的可清理孤立图片文件：
     * - 仅限定 `.jpg`/`.jpeg`/`.png`/`.webp`/`.tmp` 安全扩展名；
     * - 绝不碰索引 JSON、`.bak` 备份文件及 `*.json.tmp`/`*.bak.tmp` 原子替换临时文件；
     * - 排除所有已持久化 [referencedPaths] 与活跃 [pendingDeletePaths]；
     * - 排除修改时间缺失/非正、时钟回拨或位于 [minAgeMs] 保护窗内的新文件。
     */
    fun findOrphanPhotoPaths(
        allFilesInPhotosDir: List<String>,
        referencedPaths: Set<String>,
        pendingDeletePaths: Set<String>,
        fileLastModifiedMs: Map<String, Long>,
        nowMs: Long,
        minAgeMs: Long = DEFAULT_ORPHAN_MIN_AGE_MS,
    ): List<String> {
        if (allFilesInPhotosDir.isEmpty()) return emptyList()
        val safeMinAgeMs = minAgeMs.coerceAtLeast(0L)

        val protectedKeys = HashSet<String>(referencedPaths.size + pendingDeletePaths.size)
        for (path in referencedPaths) {
            val key = normalizePathKey(path)
            if (key.isNotEmpty()) protectedKeys.add(key)
        }
        for (path in pendingDeletePaths) {
            val key = normalizePathKey(path)
            if (key.isNotEmpty()) protectedKeys.add(key)
        }

        val seenKeys = HashSet<String>()
        val result = ArrayList<String>()

        for (rawPath in allFilesInPhotosDir) {
            val trimmedPath = rawPath.trim()
            if (trimmedPath.isEmpty()) continue
            if (!PhotoPersistenceContract.isSafeImagePath(trimmedPath)) continue
            if (!isEligibleOrphanExtension(trimmedPath)) continue

            val key = normalizePathKey(trimmedPath)
            if (key.isEmpty() || key in protectedKeys || !seenKeys.add(key)) continue

            val lastModified = fileLastModifiedMs[rawPath] ?: fileLastModifiedMs[trimmedPath] ?: continue
            if (lastModified <= 0L) continue
            if (nowMs < lastModified) continue

            val ageMs = nowMs - lastModified
            if (ageMs >= safeMinAgeMs) {
                result.add(trimmedPath)
            }
        }
        return result
    }

    /**
     * 判断文件名是否属于允许清扫的图片/图片临时扩展名白名单，且绝非索引或备份文件。
     */
    fun isEligibleOrphanExtension(path: String): Boolean {
        val fileName = path.trim()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .lowercase(Locale.US)
        if (fileName.isEmpty() || fileName.startsWith(".")) return false
        if (PROTECTED_INDEX_SUFFIXES.any { fileName.endsWith(it) }) return false
        return SAFE_ORPHAN_EXTENSIONS.any { fileName.endsWith(it) }
    }

    private fun normalizePathKey(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return ""
        return trimmed.replace('\\', '/').trimEnd('/')
    }
}
