package com.lifecamera.app.data

import java.util.Locale

/**
 * Release 构建配置快照（对应 `app/build.gradle.kts` 中 `buildTypes.release` 核心开关）。
 */
data class ReleaseConfigSnapshot(
    val minifyEnabled: Boolean,
    val shrinkResources: Boolean,
    val hasProguardOptimize: Boolean,
    val hasCustomRulesFile: Boolean,
)

/**
 * Release 构建配置合规校验结果。
 */
data class ReleaseConfigValidationResult(
    val isValid: Boolean,
    val missingFlags: List<String>,
    val summary: String,
)

/**
 * 生产级 R8 / ProGuard 必需保活规则条目定义。
 */
data class RequiredKeepRuleSpec(
    val id: String,
    val category: String,
    val requiredPatterns: List<String>,
)

/**
 * ProGuard 规则静态审计结果。
 */
data class ProguardAuditResult(
    val passed: Boolean,
    val checkedSpecCount: Int,
    val missingSpecIds: List<String>,
    val missingPatternsBySpec: Map<String, List<String>>,
)

/**
 * Release APK 体积预算健康等级。
 */
enum class ApkSizeBudgetLevel {
    /** 体积低于预警阈值，状态极佳。 */
    OPTIMAL,

    /** 体积达到或超过预警阈值但未超上限，需持续关注体积增长。 */
    WARNING,

    /** 体积超出硬性上限，需要排查资源与依赖膨胀。 */
    EXCEEDED,

    /** 输入字节数非法（`<= 0`）。 */
    INVALID,
}

/**
 * Release APK 体积预算评估结果。
 */
data class ApkSizeBudgetStatus(
    val level: ApkSizeBudgetLevel,
    val apkBytes: Long,
    val formattedMegabytes: String,
    val withinBudget: Boolean,
    val message: String,
)

/**
 * Release 混淆瘦身、资源压缩与反射/JNI 保活规则工程质量契约（纯 Kotlin、零 Android 依赖、可 JVM 直接单测）。
 */
object ReleaseHardeningContract {

    const val BYTES_PER_MIB: Long = 1024L * 1024L
    const val DEFAULT_APK_WARNING_BYTES: Long = 35L * BYTES_PER_MIB
    const val DEFAULT_APK_MAX_BYTES: Long = 60L * BYTES_PER_MIB

    /**
     * 生产 Release 构建默认必需保活规则清单：
     * 覆盖 Rive JNI、CameraX & Camera2 Interop、Application/MainActivity、FileProvider、
     * 核心序列化数据模型与线上崩溃堆栈行号属性。
     */
    val DEFAULT_REQUIRED_KEEP_SPECS: List<RequiredKeepRuleSpec> = listOf(
        RequiredKeepRuleSpec(
            id = "rive_jni",
            category = "Rive 运行时 JNI 与初始化器",
            requiredPatterns = listOf(
                "app.rive.runtime.kotlin.**",
                "native <methods>;",
                "app.rive.runtime.kotlin.RiveInitializer",
            ),
        ),
        RequiredKeepRuleSpec(
            id = "camerax",
            category = "CameraX 与 Camera2 Interop",
            requiredPatterns = listOf(
                "androidx.camera.camera2.Camera2Config\$DefaultProvider",
                "androidx.camera.camera2.interop.**",
                "androidx.camera.core.CameraXConfig\$Provider",
            ),
        ),
        RequiredKeepRuleSpec(
            id = "app_entry",
            category = "Application 与 MainActivity 入口",
            requiredPatterns = listOf(
                "com.lifecamera.app.LifeCameraApplication",
                "com.lifecamera.app.MainActivity",
            ),
        ),
        RequiredKeepRuleSpec(
            id = "file_provider",
            category = "FileProvider 安全分享",
            requiredPatterns = listOf(
                "androidx.core.content.FileProvider",
            ),
        ),
        RequiredKeepRuleSpec(
            id = "core_data_models",
            category = "核心序列化数据模型与序列化器",
            requiredPatterns = listOf(
                "com.lifecamera.app.data.MemoryRecord",
                "com.lifecamera.app.data.PersistedStore",
                "kotlinx.serialization.KSerializer",
            ),
        ),
        RequiredKeepRuleSpec(
            id = "stacktrace_attributes",
            category = "崩溃堆栈行号与源文件名属性",
            requiredPatterns = listOf(
                "-keepattributes",
                "SourceFile",
                "LineNumberTable",
                "Signature",
                "InnerClasses",
                "EnclosingMethod",
                "RuntimeVisibleAnnotations",
            ),
        ),
    )

    /**
     * 校验 Release 构建是否已完整开启 R8 代码混淆、资源压缩与优化配置文件。
     */
    fun validateReleaseConfig(snapshot: ReleaseConfigSnapshot): ReleaseConfigValidationResult {
        val missing = mutableListOf<String>()
        if (!snapshot.minifyEnabled) {
            missing += "isMinifyEnabled"
        }
        if (!snapshot.shrinkResources) {
            missing += "isShrinkResources"
        }
        if (!snapshot.hasProguardOptimize) {
            missing += "proguard-android-optimize.txt"
        }
        if (!snapshot.hasCustomRulesFile) {
            missing += "proguard-rules.pro"
        }
        val isValid = missing.isEmpty()
        val summary = if (isValid) {
            "Release 混淆与资源压缩配置完整"
        } else {
            "Release 构建缺少必要配置：${missing.joinToString(", ")}"
        }
        return ReleaseConfigValidationResult(
            isValid = isValid,
            missingFlags = missing,
            summary = summary,
        )
    }

    /**
     * 审计 ProGuard / R8 规则文本是否覆盖所有必需保活项：
     * 自动忽略整行 `#` 注释与行尾 `#` 注释，防止被注释掉的规则造成误判。
     */
    fun auditProguardRules(
        rulesText: String,
        specs: List<RequiredKeepRuleSpec> = DEFAULT_REQUIRED_KEEP_SPECS,
    ): ProguardAuditResult {
        val activeRulesText = stripCommentLines(rulesText)
        val missingSpecIds = mutableListOf<String>()
        val missingPatternsBySpec = LinkedHashMap<String, List<String>>()

        for (spec in specs) {
            val missingPatterns = spec.requiredPatterns
                .filter { it.isNotBlank() }
                .filterNot { pattern -> activeRulesText.contains(pattern) }
            if (missingPatterns.isNotEmpty()) {
                missingSpecIds += spec.id
                missingPatternsBySpec[spec.id] = missingPatterns
            }
        }

        return ProguardAuditResult(
            passed = missingSpecIds.isEmpty(),
            checkedSpecCount = specs.size,
            missingSpecIds = missingSpecIds,
            missingPatternsBySpec = missingPatternsBySpec,
        )
    }

    /**
     * 评估 Release APK 体积是否符合预算红线，返回等宽数字（`tnum`）友好的 MB 标签。
     */
    fun evaluateApkSizeBudget(
        apkBytes: Long,
        warningBytes: Long = DEFAULT_APK_WARNING_BYTES,
        maxBytes: Long = DEFAULT_APK_MAX_BYTES,
    ): ApkSizeBudgetStatus {
        if (apkBytes <= 0L) {
            return ApkSizeBudgetStatus(
                level = ApkSizeBudgetLevel.INVALID,
                apkBytes = 0L,
                formattedMegabytes = "0.0 MB",
                withinBudget = false,
                message = "无效的 APK 体积输入，无法评估体积预算",
            )
        }

        val effectiveMax = maxBytes.coerceAtLeast(1L)
        val effectiveWarning = warningBytes.coerceIn(1L, effectiveMax)
        val mbLabel = formatMegabytesLabel(apkBytes)

        return when {
            apkBytes > effectiveMax -> ApkSizeBudgetStatus(
                level = ApkSizeBudgetLevel.EXCEEDED,
                apkBytes = apkBytes,
                formattedMegabytes = mbLabel,
                withinBudget = false,
                message = "Release APK 体积 $mbLabel 已超出上限 ${formatMegabytesLabel(effectiveMax)}",
            )
            apkBytes >= effectiveWarning -> ApkSizeBudgetStatus(
                level = ApkSizeBudgetLevel.WARNING,
                apkBytes = apkBytes,
                formattedMegabytes = mbLabel,
                withinBudget = true,
                message = "Release APK 体积 $mbLabel 已进入预警区间（上限 ${formatMegabytesLabel(effectiveMax)}）",
            )
            else -> ApkSizeBudgetStatus(
                level = ApkSizeBudgetLevel.OPTIMAL,
                apkBytes = apkBytes,
                formattedMegabytes = mbLabel,
                withinBudget = true,
                message = "Release APK 体积 $mbLabel 处于健康预算区间",
            )
        }
    }

    /**
     * 格式化 `tnum` 等宽数字友好的 MB 标签（固定 1 位小数，如 `18.4 MB`）。
     */
    fun formatMegabytesLabel(bytes: Long): String {
        val safeBytes = bytes.coerceAtLeast(0L)
        val mb = safeBytes.toDouble() / BYTES_PER_MIB.toDouble()
        return String.format(Locale.US, "%.1f MB", mb)
    }

    private fun stripCommentLines(rulesText: String): String {
        if (rulesText.isBlank()) return ""
        return rulesText
            .lineSequence()
            .map { line ->
                val commentIndex = line.indexOf('#')
                if (commentIndex >= 0) line.substring(0, commentIndex) else line
            }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(separator = "\n")
    }
}
