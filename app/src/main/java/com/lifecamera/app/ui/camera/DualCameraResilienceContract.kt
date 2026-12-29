package com.lifecamera.app.ui.camera

import java.io.File

/**
 * 双摄硬件能力与降级策略三态枚举：
 * - [CONCURRENT_LIVE]：前后摄齐全、硬件支持并发且最近一次并发绑定正常，启用真并发实时双摄；
 * - [DUAL_STAGE_SMART_CAPTURE]：前后摄齐全但硬件不支持并发或并发绑定抛出异常，无缝降级两段式智能合拍；
 * - [SINGLE_FALLBACK]：仅检测到单侧镜头或无双摄硬件，安全回退单摄兜底，绝不卡死快门状态机。
 */
enum class DualCaptureCapability {
    CONCURRENT_LIVE,
    DUAL_STAGE_SMART_CAPTURE,
    SINGLE_FALLBACK,
}

/**
 * 相机与相册运行时权限 4 态机（覆盖 Android 14+ 部分照片授权与永久拒授跳转系统设置）：
 * - [GRANTED]：已获完整授权，可直接预览或全量读取；
 * - [PARTIAL_VISUAL]：Android 14+ 已授权部分精选照片，可浏览并随时补充增选；
 * - [RATIONALE_NEEDED]：尚未授权或被拒绝但仍可再次拉起系统授权弹窗；
 * - [PERMANENTLY_DENIED]：已被永久拒绝（不再弹出系统授权框），需引导一键直达系统应用设置页。
 */
enum class PermissionUiState {
    GRANTED,
    PARTIAL_VISUAL,
    RATIONALE_NEEDED,
    PERMANENTLY_DENIED,
}

/**
 * 双摄并发/两段式智能降级与权限拒授画廊级恢复纯 Kotlin 契约（支持 JVM 单元测试）：
 * - 统一仲裁三态双摄降级策略与异常自愈回退；
 * - 统一判定相机与相册 4 态权限状态机并规范构建系统应用详情设置页 URI；
 * - 提供双摄中途退出残留临时缓冲文件（`dual_primary_*.jpg` / `dual_secondary_*.jpg`）安全清理工具；
 * - 统一管理纯黑 `#010102` + `0.5.dp` 冷金属描边权限引导卡的年轻灵动中文文案（严守全仓红线）。
 */
object DualCameraResilienceContract {
    const val DEFAULT_PACKAGE_NAME: String = "com.lifecamera.app"
    const val SETTINGS_URI_SCHEME_PREFIX: String = "package:"
    const val DUAL_PRIMARY_TEMP_PREFIX: String = "dual_primary_"
    const val DUAL_SECONDARY_TEMP_PREFIX: String = "dual_secondary_"
    const val DUAL_TEMP_SUFFIX: String = ".jpg"

    /**
     * 纯黑画廊级权限引导卡材质常量（`#010102` 纯黑底 + `0.5.dp` 冷金属描边）。
     */
    const val GALLERY_CARD_BG_HEX: Long = 0xFF010102L
    const val GALLERY_CARD_BORDER_DP: Float = 0.5f

    /**
     * 精准判定双摄捕获策略：
     * - 缺少前摄或后摄任一镜头 -> [DualCaptureCapability.SINGLE_FALLBACK]；
     * - 前后摄俱全且硬件支持并发且最近一次并发绑定未失败 -> [DualCaptureCapability.CONCURRENT_LIVE]；
     * - 其余情况（硬件不支持并发或并发绑定抛出异常）-> [DualCaptureCapability.DUAL_STAGE_SMART_CAPTURE]。
     */
    fun resolveDualCaptureStrategy(
        hasFrontCamera: Boolean,
        hasBackCamera: Boolean,
        supportsConcurrent: Boolean,
        lastBindFailed: Boolean,
    ): DualCaptureCapability {
        if (!hasFrontCamera || !hasBackCamera) {
            return DualCaptureCapability.SINGLE_FALLBACK
        }
        return if (supportsConcurrent && !lastBindFailed) {
            DualCaptureCapability.CONCURRENT_LIVE
        } else {
            DualCaptureCapability.DUAL_STAGE_SMART_CAPTURE
        }
    }

    /**
     * 精准判定运行时权限 4 态机：
     * - [isGranted] 为 true -> [PermissionUiState.GRANTED]；
     * - [isPartialVisualGranted] 为 true（Android 14+ 部分照片授权）-> [PermissionUiState.PARTIAL_VISUAL]；
     * - [hasRequestedOnce] 为 true 且 [shouldShowRationale] 为 false -> [PermissionUiState.PERMANENTLY_DENIED]；
     * - 其余情况 -> [PermissionUiState.RATIONALE_NEEDED]。
     */
    fun resolvePermissionUiState(
        isGranted: Boolean,
        isPartialVisualGranted: Boolean,
        hasRequestedOnce: Boolean,
        shouldShowRationale: Boolean,
    ): PermissionUiState = when {
        isGranted -> PermissionUiState.GRANTED
        isPartialVisualGranted -> PermissionUiState.PARTIAL_VISUAL
        hasRequestedOnce && !shouldShowRationale -> PermissionUiState.PERMANENTLY_DENIED
        else -> PermissionUiState.RATIONALE_NEEDED
    }

    /**
     * 规范构建跳转系统应用权限设置页的 URI 字符串（`package:<packageName>`）：
     * - 自动清理前后空白与重复的 `package:` 前缀；
     * - 若传入空字符串或非法空白包名，安全兜底为 `package:com.lifecamera.app`。
     */
    fun buildAppSettingsUriSpec(packageName: String): String {
        val trimmed = packageName.trim()
        val stripped = if (trimmed.startsWith(SETTINGS_URI_SCHEME_PREFIX, ignoreCase = true)) {
            trimmed.substring(SETTINGS_URI_SCHEME_PREFIX.length).trim()
        } else {
            trimmed
        }
        val safePackage = stripped.ifEmpty { DEFAULT_PACKAGE_NAME }
        return "$SETTINGS_URI_SCHEME_PREFIX$safePackage"
    }

    /** 判断文件名是否为双摄抓拍生成的临时前/后摄缓冲文件。 */
    fun isDualTempBufferFileName(fileName: String): Boolean {
        if (!fileName.endsWith(DUAL_TEMP_SUFFIX, ignoreCase = true)) return false
        return fileName.startsWith(DUAL_PRIMARY_TEMP_PREFIX) ||
            fileName.startsWith(DUAL_SECONDARY_TEMP_PREFIX)
    }

    /**
     * 清理缓存目录中残留的双摄前/后摄临时缓冲文件，防止中途退出或异常中断造成磁盘残留。
     * - [maxAgeMs] 为 `0L` 时清理全部匹配临时缓冲；大于 `0L` 时仅清理早于该时长的残留文件。
     * - 返回成功删除的文件数量，全链路异常安全零抛出。
     */
    fun cleanupOrphanDualTempBuffers(
        cacheDir: File?,
        maxAgeMs: Long = 0L,
        nowMs: Long = System.currentTimeMillis(),
    ): Int {
        if (cacheDir == null || !cacheDir.exists() || !cacheDir.isDirectory) return 0
        val thresholdMs = maxAgeMs.coerceAtLeast(0L)
        val candidates = runCatching {
            cacheDir.listFiles { file ->
                file.isFile && isDualTempBufferFileName(file.name)
            }
        }.getOrNull() ?: return 0

        var deletedCount = 0
        for (file in candidates) {
            val ageMs = (nowMs - file.lastModified()).coerceAtLeast(0L)
            if (thresholdMs == 0L || ageMs >= thresholdMs) {
                val deleted = runCatching { file.delete() }.getOrDefault(false)
                if (deleted) deletedCount++
            }
        }
        return deletedCount
    }

    /**
     * 权限拒授与镜头不可用场景的纯黑画廊级年轻中文引导文案（零禁用词、零古风词）。
     */
    object PermissionRecoveryCopy {
        const val CAMERA_RATIONALE_TITLE: String = "镜头还没唤醒"
        const val CAMERA_RATIONALE_BODY: String = "给相机开个通行证，就能实时取景按快门啦"
        const val CAMERA_RATIONALE_CTA: String = "开启相机权限"

        const val CAMERA_PERMANENTLY_DENIED_TITLE: String = "相机权限被挡在门外啦"
        const val CAMERA_PERMANENTLY_DENIED_BODY: String = "去系统设置里把相机权限打开，回来就能继续拍"
        const val CAMERA_PERMANENTLY_DENIED_CTA: String = "去系统设置开启"

        const val CAMERA_UNAVAILABLE_TITLE: String = "暂时没找到可用镜头"
        const val CAMERA_UNAVAILABLE_BODY: String = "先从相册挑一张喜欢的照片装进画框吧"
        const val CAMERA_FALLBACK_GALLERY_CTA: String = "从相册挑一张"

        const val DARKROOM_PERMANENTLY_DENIED_TITLE: String = "相册权限被系统关着啦"
        const val DARKROOM_PERMANENTLY_DENIED_BODY: String = "去系统设置里打开照片权限，暗房底片库就能立刻亮起来"
        const val DARKROOM_PERMANENTLY_DENIED_CTA: String = "去系统设置开启"

        fun allTexts(): List<String> = listOf(
            CAMERA_RATIONALE_TITLE,
            CAMERA_RATIONALE_BODY,
            CAMERA_RATIONALE_CTA,
            CAMERA_PERMANENTLY_DENIED_TITLE,
            CAMERA_PERMANENTLY_DENIED_BODY,
            CAMERA_PERMANENTLY_DENIED_CTA,
            CAMERA_UNAVAILABLE_TITLE,
            CAMERA_UNAVAILABLE_BODY,
            CAMERA_FALLBACK_GALLERY_CTA,
            DARKROOM_PERMANENTLY_DENIED_TITLE,
            DARKROOM_PERMANENTLY_DENIED_BODY,
            DARKROOM_PERMANENTLY_DENIED_CTA,
        )
    }
}
