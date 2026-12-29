package com.lifecamera.app.data

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * 持久化读取恢复来源枚举，用于记录自愈诊断信息。
 */
enum class PersistenceRecoverySource {
    PRIMARY,
    BACKUP_HEALED,
    EMPTY_FALLBACK,
}

/**
 * 带自愈与诊断信息的索引读取结果。
 */
data class PersistenceReadResult<T>(
    val value: T,
    val source: PersistenceRecoverySource,
    val healedPrimary: Boolean = false,
    val diagnostic: String? = null,
)

/**
 * 纯 Kotlin 可单测的照片索引原子持久化、滚动 `.bak` 双备份与断电损坏自愈契约。
 *
 * 写入遵循两阶段提交：
 * 1. 先写同目录 `.tmp` 临时文件并通过 `FileDescriptor.sync()` 刷盘；
 * 2. 若当前主文件存在且有效，同样以临时文件 + `fd.sync()` + 原子替换同步滚动更新 `.bak`；
 * 3. 再原子重命名 `.tmp` 替换主文件；任意异常均清理残余 `.tmp` 且绝不破坏原主文件。
 */
object PhotoPersistenceContract {

    private const val TMP_SUFFIX = ".tmp"

    /**
     * 原子写入主索引文件，并在主文件存在且合法时同步滚动更新 `.bak` 双备份。
     */
    fun writeAtomicallyWithBackup(
        primaryFile: File,
        backupFile: File,
        content: String,
        isPrimaryValid: (String) -> Boolean = { it.isNotBlank() },
    ): Boolean {
        val primaryParent = primaryFile.absoluteFile.parentFile ?: return false
        val backupParent = backupFile.absoluteFile.parentFile ?: return false
        val primaryTmp = File(primaryParent, "${primaryFile.name}$TMP_SUFFIX")
        val backupTmp = File(backupParent, "${backupFile.name}$TMP_SUFFIX")

        return try {
            if (!primaryParent.exists()) primaryParent.mkdirs()
            if (!backupParent.exists()) backupParent.mkdirs()

            // 第一阶段：写入同目录 .tmp 并强制刷盘
            val newBytes = content.toByteArray(Charsets.UTF_8)
            writeAndSyncBytes(primaryTmp, newBytes)

            // 第二阶段：主文件存在且合法时，同步滚动更新 .bak（同样采用 .tmp + fd.sync 防止 .bak 写坏）
            if (primaryFile.exists() && primaryFile.isFile && primaryFile.length() > 0L) {
                val existingContent = runCatching { primaryFile.readText(Charsets.UTF_8) }.getOrNull()
                if (existingContent != null && isPrimaryValid(existingContent)) {
                    writeAndSyncBytes(backupTmp, existingContent.toByteArray(Charsets.UTF_8))
                    atomicReplace(backupTmp, backupFile)
                }
            }

            // 第三阶段：原子重命名替换主文件
            atomicReplace(primaryTmp, primaryFile)
            true
        } catch (_: Throwable) {
            false
        } finally {
            if (primaryTmp.exists()) runCatching { primaryTmp.delete() }
            if (backupTmp.exists()) runCatching { backupTmp.delete() }
        }
    }

    /**
     * 读取列表类索引并在主文件损坏/截断/解析失败时自动无感降级 `.bak` 并自愈回写；
     * 两者均无效时安全返回空集合并附带诊断信息，绝不崩溃。
     */
    fun <T> readWithBackupFallback(
        primaryFile: File,
        backupFile: File,
        parse: (String) -> List<T>,
    ): PersistenceReadResult<List<T>> = readWithBackupFallback(
        primaryFile = primaryFile,
        backupFile = backupFile,
        parse = parse,
        fallbackValue = { emptyList() },
    )

    /**
     * 通用损坏自愈读取：
     * - 优先解析主文件；
     * - 主文件缺失、空字节、截断或 `parse` 抛异常时自动降级读取 `.bak` 并原子回写自愈主文件；
     * - 主文件与 `.bak` 均无效时安全返回 `fallbackValue()` 并记录诊断信息。
     */
    fun <T> readWithBackupFallback(
        primaryFile: File,
        backupFile: File,
        parse: (String) -> T,
        fallbackValue: () -> T,
    ): PersistenceReadResult<T> {
        var primaryError: String? = null
        if (primaryFile.exists() && primaryFile.isFile && primaryFile.length() > 0L) {
            val primaryAttempt = runCatching {
                val raw = primaryFile.readText(Charsets.UTF_8)
                require(raw.isNotBlank()) { "主索引文件为空白" }
                parse(raw)
            }
            if (primaryAttempt.isSuccess) {
                return PersistenceReadResult(
                    value = primaryAttempt.getOrThrow(),
                    source = PersistenceRecoverySource.PRIMARY,
                    healedPrimary = false,
                    diagnostic = null,
                )
            }
            primaryError = primaryAttempt.exceptionOrNull()?.let { "${it.javaClass.simpleName}: ${it.message}" }
        } else {
            primaryError = if (!primaryFile.exists()) "主索引文件不存在" else "主索引文件为空或非普通文件"
        }

        var backupError: String? = null
        if (backupFile.exists() && backupFile.isFile && backupFile.length() > 0L) {
            val backupAttempt = runCatching {
                val rawBackup = backupFile.readText(Charsets.UTF_8)
                require(rawBackup.isNotBlank()) { "备份索引文件为空白" }
                rawBackup to parse(rawBackup)
            }
            if (backupAttempt.isSuccess) {
                val (rawBackup, parsedValue) = backupAttempt.getOrThrow()
                val healed = healPrimaryFileAtomically(primaryFile, rawBackup)
                return PersistenceReadResult(
                    value = parsedValue,
                    source = PersistenceRecoverySource.BACKUP_HEALED,
                    healedPrimary = healed,
                    diagnostic = "主索引异常（$primaryError），已从 .bak 自动恢复" +
                        if (healed) "并自愈回写主文件" else "（主文件回写未完成）",
                )
            }
            backupError = backupAttempt.exceptionOrNull()?.let { "${it.javaClass.simpleName}: ${it.message}" }
        } else {
            backupError = if (!backupFile.exists()) "备份索引文件不存在" else "备份索引文件为空或非普通文件"
        }

        return PersistenceReadResult(
            value = fallbackValue(),
            source = PersistenceRecoverySource.EMPTY_FALLBACK,
            healedPrimary = false,
            diagnostic = "主索引（$primaryError）与备份索引（$backupError）均不可用，已安全降级为空状态",
        )
    }

    /**
     * 纯函数过滤路径为空、包含路径穿越/控制字符越界，或本地图片文件不存在/0 字节的损坏记录，
     * 严格保留合法记录原有顺序。
     */
    fun pruneInvalidImageRecords(
        records: List<MemoryRecord>,
        fileValidator: (String) -> Boolean = ::isValidLocalImageFile,
    ): List<MemoryRecord> = pruneInvalidImageRecords(
        records = records,
        pathSelector = { it.photoPath },
        fileValidator = fileValidator,
    )

    /**
     * 泛型版损坏记录清理契约，适用于任意携带图片路径的数据模型。
     */
    fun <T> pruneInvalidImageRecords(
        records: List<T>,
        pathSelector: (T) -> String,
        fileValidator: (String) -> Boolean = ::isValidLocalImageFile,
    ): List<T> {
        if (records.isEmpty()) return emptyList()
        return records.filter { record ->
            val path = pathSelector(record)
            isSafeImagePath(path) && runCatching { fileValidator(path) }.getOrDefault(false)
        }
    }

    /**
     * 校验图片路径本身非空且不含空字节、控制字符或路径穿越段（`..`）。
     */
    fun isSafeImagePath(path: String): Boolean {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.any { ch -> ch.code < 0x20 || ch.code == 0x7F }) return false
        val segments = trimmed.split('/', '\\')
        if (segments.any { it == ".." }) return false
        return true
    }

    /**
     * 默认本地图片文件存在性与非零字节校验器。
     */
    fun isValidLocalImageFile(path: String): Boolean {
        if (!isSafeImagePath(path)) return false
        val file = File(path)
        return file.exists() && file.isFile && file.length() > 0L
    }

    private fun healPrimaryFileAtomically(primaryFile: File, validContent: String): Boolean {
        val parent = primaryFile.absoluteFile.parentFile ?: return false
        val tmpFile = File(parent, "${primaryFile.name}.heal$TMP_SUFFIX")
        return try {
            if (!parent.exists()) parent.mkdirs()
            writeAndSyncBytes(tmpFile, validContent.toByteArray(Charsets.UTF_8))
            atomicReplace(tmpFile, primaryFile)
            true
        } catch (_: Throwable) {
            false
        } finally {
            if (tmpFile.exists()) runCatching { tmpFile.delete() }
        }
    }

    private fun writeAndSyncBytes(targetFile: File, bytes: ByteArray) {
        FileOutputStream(targetFile).use { fos ->
            fos.write(bytes)
            fos.flush()
            fos.fd.sync()
        }
    }

    private fun atomicReplace(sourceTmp: File, destination: File) {
        try {
            Files.move(
                sourceTmp.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                sourceTmp.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
