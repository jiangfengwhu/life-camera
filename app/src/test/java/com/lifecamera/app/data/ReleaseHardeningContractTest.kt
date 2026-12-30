package com.lifecamera.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReleaseHardeningContractTest {

    private val contract = ReleaseHardeningContract

    @Test
    fun validateReleaseConfigAcceptsFullConfigurationAndDetectsEachMissingFlag() {
        val validResult = contract.validateReleaseConfig(
            ReleaseConfigSnapshot(
                minifyEnabled = true,
                shrinkResources = true,
                hasProguardOptimize = true,
                hasCustomRulesFile = true,
            ),
        )
        assertTrue(validResult.isValid)
        assertTrue(validResult.missingFlags.isEmpty())

        val missingMinify = contract.validateReleaseConfig(
            ReleaseConfigSnapshot(
                minifyEnabled = false,
                shrinkResources = true,
                hasProguardOptimize = true,
                hasCustomRulesFile = true,
            ),
        )
        assertFalse(missingMinify.isValid)
        assertEquals(listOf("isMinifyEnabled"), missingMinify.missingFlags)

        val missingShrink = contract.validateReleaseConfig(
            ReleaseConfigSnapshot(
                minifyEnabled = true,
                shrinkResources = false,
                hasProguardOptimize = true,
                hasCustomRulesFile = true,
            ),
        )
        assertFalse(missingShrink.isValid)
        assertEquals(listOf("isShrinkResources"), missingShrink.missingFlags)

        val allMissing = contract.validateReleaseConfig(
            ReleaseConfigSnapshot(
                minifyEnabled = false,
                shrinkResources = false,
                hasProguardOptimize = false,
                hasCustomRulesFile = false,
            ),
        )
        assertFalse(allMissing.isValid)
        assertEquals(
            listOf(
                "isMinifyEnabled",
                "isShrinkResources",
                "proguard-android-optimize.txt",
                "proguard-rules.pro",
            ),
            allMissing.missingFlags,
        )
    }

    @Test
    fun auditProguardRulesIgnoresCommentsAndDetectsMissingSpecs() {
        val fullRules = """
            -keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations
            -keep public class com.lifecamera.app.LifeCameraApplication { *; }
            -keep public class com.lifecamera.app.MainActivity { *; }
            -keep class androidx.core.content.FileProvider { *; }
            -keep class app.rive.runtime.kotlin.** { *; }
            -keepclassmembers class app.rive.runtime.kotlin.** { native <methods>; }
            -keep class app.rive.runtime.kotlin.RiveInitializer { *; }
            -keep class androidx.camera.camera2.Camera2Config${'$'}DefaultProvider { *; }
            -keep class androidx.camera.camera2.interop.** { *; }
            -keep class * implements androidx.camera.core.CameraXConfig${'$'}Provider { *; }
            -keep class com.lifecamera.app.data.MemoryRecord { *; }
            -keep class com.lifecamera.app.data.PersistedStore { *; }
            -keepclasseswithmembers class com.lifecamera.app.data.** { kotlinx.serialization.KSerializer serializer(...); }
        """.trimIndent()

        val passedResult = contract.auditProguardRules(fullRules)
        assertTrue(passedResult.passed)
        assertEquals(contract.DEFAULT_REQUIRED_KEEP_SPECS.size, passedResult.checkedSpecCount)
        assertTrue(passedResult.missingSpecIds.isEmpty())
        assertTrue(passedResult.missingPatternsBySpec.isEmpty())

        // 注释掉的规则必须被忽略并检出缺失
        val commentedOutRules = """
            # -keep class app.rive.runtime.kotlin.** { *; }
               # native <methods>;
            # -keep class app.rive.runtime.kotlin.RiveInitializer { *; }
            -keep class androidx.core.content.FileProvider { *; } # androidx.camera.camera2.interop.**
        """.trimIndent()

        val failedResult = contract.auditProguardRules(commentedOutRules)
        assertFalse(failedResult.passed)
        assertTrue("注释掉的 Rive 规则必须判为缺失", failedResult.missingSpecIds.contains("rive_jni"))
        assertTrue("行尾注释里的 CameraX 规则必须判为缺失", failedResult.missingSpecIds.contains("camerax"))
        assertFalse("有效的 FileProvider 规则不应判为缺失", failedResult.missingSpecIds.contains("file_provider"))
        assertTrue(
            failedResult.missingPatternsBySpec["rive_jni"]?.contains("native <methods>;") == true,
        )

        // 空文本必须检出全部缺失项
        val emptyResult = contract.auditProguardRules("   \n# only comments\n")
        assertFalse(emptyResult.passed)
        assertEquals(contract.DEFAULT_REQUIRED_KEEP_SPECS.size, emptyResult.missingSpecIds.size)
    }

    @Test
    fun evaluateApkSizeBudgetHandlesInvalidOptimalWarningAndExceededBoundaries() {
        val mib = ReleaseHardeningContract.BYTES_PER_MIB

        // 非法边界：0、负数、Long.MIN_VALUE
        for (invalidBytes in listOf(0L, -1L, -10L * mib, Long.MIN_VALUE)) {
            val status = contract.evaluateApkSizeBudget(invalidBytes)
            assertEquals(ApkSizeBudgetLevel.INVALID, status.level)
            assertEquals(0L, status.apkBytes)
            assertEquals("0.0 MB", status.formattedMegabytes)
            assertFalse(status.withinBudget)
        }

        // 健康区间（< 35 MB）
        val optimal = contract.evaluateApkSizeBudget(18L * mib + (mib / 2))
        assertEquals(ApkSizeBudgetLevel.OPTIMAL, optimal.level)
        assertEquals("18.5 MB", optimal.formattedMegabytes)
        assertTrue(optimal.withinBudget)

        // 预警下界（精确 35 MB）
        val exactWarning = contract.evaluateApkSizeBudget(35L * mib)
        assertEquals(ApkSizeBudgetLevel.WARNING, exactWarning.level)
        assertEquals("35.0 MB", exactWarning.formattedMegabytes)
        assertTrue(exactWarning.withinBudget)

        // 预警上界（精确 60 MB）
        val exactMax = contract.evaluateApkSizeBudget(60L * mib)
        assertEquals(ApkSizeBudgetLevel.WARNING, exactMax.level)
        assertEquals("60.0 MB", exactMax.formattedMegabytes)
        assertTrue(exactMax.withinBudget)

        // 超出上限（> 60 MB）
        val exceeded = contract.evaluateApkSizeBudget(60L * mib + 1L)
        assertEquals(ApkSizeBudgetLevel.EXCEEDED, exceeded.level)
        assertFalse(exceeded.withinBudget)

        // 自定义阈值且 warningBytes > maxBytes 时自动防御钳位
        val clamped = contract.evaluateApkSizeBudget(
            apkBytes = 25L * mib,
            warningBytes = 50L * mib,
            maxBytes = 20L * mib,
        )
        assertEquals(ApkSizeBudgetLevel.EXCEEDED, clamped.level)
        assertFalse(clamped.withinBudget)
    }

    @Test
    fun staticProjectReleaseHardeningAuditVerifiesRealGradleAndProguardFiles() {
        val appDir = resolveAppModuleDir()
        val gradleFile = File(appDir, "build.gradle.kts")
        val proguardFile = File(appDir, "proguard-rules.pro")

        assertTrue("app/build.gradle.kts 必须存在: ${gradleFile.absolutePath}", gradleFile.isFile)
        assertTrue("app/proguard-rules.pro 必须存在: ${proguardFile.absolutePath}", proguardFile.isFile)

        val gradleText = gradleFile.readText()
        val proguardText = proguardFile.readText()

        val releaseBlockRegex = Regex("""release\s*\{[\s\S]*?\}""")
        val releaseBlock = releaseBlockRegex.find(gradleText)?.value.orEmpty()
        assertTrue("app/build.gradle.kts 必须包含 release 构建配置块", releaseBlock.isNotBlank())

        val snapshot = ReleaseConfigSnapshot(
            minifyEnabled = Regex("""isMinifyEnabled\s*=\s*true""").containsMatchIn(releaseBlock),
            shrinkResources = Regex("""isShrinkResources\s*=\s*true""").containsMatchIn(releaseBlock),
            hasProguardOptimize = releaseBlock.contains("proguard-android-optimize.txt"),
            hasCustomRulesFile = releaseBlock.contains("proguard-rules.pro"),
        )
        val configValidation = contract.validateReleaseConfig(snapshot)
        assertTrue(
            "Release 构建配置未通过静态审计: ${configValidation.summary}",
            configValidation.isValid,
        )

        // 防止误删 CameraX / Kotlin Coroutines / Rive / Jetpack 依赖的 META-INF 元数据
        assertFalse(
            "不得排除 META-INF/services 关键服务发现元数据",
            gradleText.contains("META-INF/services"),
        )
        assertFalse(
            "不得排除 META-INF/*.version 关键组件版本元数据",
            gradleText.contains(".version"),
        )

        // 审计真实 app/proguard-rules.pro 文件
        val auditResult = contract.auditProguardRules(proguardText)
        assertTrue(
            "app/proguard-rules.pro 缺少必需保活规则: ${auditResult.missingPatternsBySpec}",
            auditResult.passed,
        )
        assertTrue(
            "app/proguard-rules.pro 必须包含 Release 日志精简规则（移除 Log.v/d/i）",
            proguardText.contains("-assumenosideeffects class android.util.Log") &&
                proguardText.contains("public static int v(...);") &&
                proguardText.contains("public static int d(...);") &&
                proguardText.contains("public static int i(...);"),
        )
        assertFalse(
            "不得移除 Log.w 或 Log.e 生产告警/错误日志",
            proguardText.contains("public static int w(...);") ||
                proguardText.contains("public static int e(...);"),
        )
    }

    private fun resolveAppModuleDir(): File {
        val currentDir = File(".").canonicalFile
        return if (File(currentDir, "proguard-rules.pro").isFile) {
            currentDir
        } else {
            File(currentDir, "app")
        }
    }
}
