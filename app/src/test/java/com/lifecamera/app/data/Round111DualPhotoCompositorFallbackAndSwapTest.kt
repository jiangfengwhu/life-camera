package com.lifecamera.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import com.lifecamera.app.ui.camera.DualLayoutShape
import com.lifecamera.app.ui.camera.PipAnchor
import com.lifecamera.app.ui.camera.PipCorner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * Round 111（对应 Suggestion #12）双摄单摄回退与主副原图互换契约完整单测套件：
 * 1. 验证 `DualPhotoCompositor.kt` 已彻底移除 `createMirroredFallbackBitmap` 静默镜像伪造逻辑；
 * 2. 验证副摄 `null`、文件缺失、0 字节空文件、损坏文件四类场景均明确回退输出真实主摄单图，
 *    返回 `fellBackToSingleCamera = true`、精确 `DualFallbackReason` 与温和提示文案，
 *    且输出像素绝无伪造镜像画中画副窗或分屏隔断；
 * 3. 验证双摄主副原图路径校验契约与 `DualSwapLayoutSpec` 视角绑定解析契约；
 * 4. 验证 `composeSwappedDualBitmap` 在 PiP 与分屏模式下均可无损往返互换主副视角，
 *    且任一路原图非法或损坏时返回 `null`、绝不伪造兜底图。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class Round111DualPhotoCompositorFallbackAndSwapTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/data/DualPhotoCompositor.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    private fun writeSolidJpeg(
        file: File,
        width: Int,
        height: Int,
        color: Int,
    ): File {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        try {
            file.outputStream().use { out ->
                assertTrue("应能编码纯色测试 JPEG", bmp.compress(Bitmap.CompressFormat.JPEG, 96, out))
            }
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
        return file
    }

    private fun writeSplitColorJpeg(
        file: File,
        width: Int,
        height: Int,
        leftColor: Int,
        rightColor: Int,
    ): File {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint()
        paint.color = leftColor
        canvas.drawRect(0f, 0f, width * 0.5f, height.toFloat(), paint)
        paint.color = rightColor
        canvas.drawRect(width * 0.5f, 0f, width.toFloat(), height.toFloat(), paint)
        try {
            file.outputStream().use { out ->
                assertTrue("应能编码左右分色测试 JPEG", bmp.compress(Bitmap.CompressFormat.JPEG, 98, out))
            }
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
        return file
    }

    private fun assertColorClose(
        message: String,
        expectedColor: Int,
        actualColor: Int,
        tolerance: Int = 36,
    ) {
        val dr = abs(Color.red(expectedColor) - Color.red(actualColor))
        val dg = abs(Color.green(expectedColor) - Color.green(actualColor))
        val db = abs(Color.blue(expectedColor) - Color.blue(actualColor))
        assertTrue(
            "$message: expected RGB(${Color.red(expectedColor)},${Color.green(expectedColor)},${Color.blue(expectedColor)}) " +
                "but was RGB(${Color.red(actualColor)},${Color.green(actualColor)},${Color.blue(actualColor)})",
            dr <= tolerance && dg <= tolerance && db <= tolerance,
        )
    }

    @Test
    fun sourceContractRemovesMirroredFallbackAndExposesFallbackAndSwapApis() {
        val compositorFile = File(resolveRepoRoot(), "app/src/main/java/com/lifecamera/app/data/DualPhotoCompositor.kt")
        assertTrue("DualPhotoCompositor.kt 必须存在", compositorFile.isFile)
        val src = compositorFile.readText()

        assertFalse(
            "DualPhotoCompositor.kt 严禁残留 createMirroredFallbackBitmap 静默伪造镜像方法",
            src.contains("createMirroredFallbackBitmap"),
        )
        assertTrue(
            "DualPhotoCompositor.kt 必须暴露 fellBackToSingleCamera 字段",
            src.contains("val fellBackToSingleCamera: Boolean"),
        )
        assertTrue(
            "DualPhotoCompositor.kt 必须暴露 DualFallbackReason 原因码",
            src.contains("enum class DualFallbackReason"),
        )
        assertTrue(
            "DualPhotoCompositor.kt 必须暴露单摄回退温和提示文案",
            src.contains("副摄未就绪，已保存主摄单图"),
        )
        assertTrue(
            "DualPhotoCompositor.kt 必须暴露 composeSwappedDualBitmap 离屏互换接口",
            src.contains("fun composeSwappedDualBitmap("),
        )
        assertTrue(
            "DualPhotoCompositor.kt 必须暴露 validateDualSourcePaths 原图路径校验契约",
            src.contains("fun validateDualSourcePaths("),
        )
    }

    @Test
    fun secondaryNullFallsBackToRealSinglePrimaryWithoutFakeMirroredPip() {
        val context = RuntimeEnvironment.getApplication()
        val leftRed = Color.rgb(220, 36, 36)
        val rightGreen = Color.rgb(36, 205, 56)
        val primaryFile = writeSplitColorJpeg(
            file = File(tempFolder.root, "primary_split.jpg"),
            width = 400,
            height = 400,
            leftColor = leftRed,
            rightColor = rightGreen,
        )

        val result = DualPhotoCompositor.composeAndSaveDetailed(
            context = context,
            primaryFile = primaryFile,
            secondaryFile = null,
            shape = DualLayoutShape.SQUIRCLE,
            anchor = PipAnchor.TOP_END,
            primaryIsFront = false,
            secondaryIsFront = true,
            focalLengthMm = 35,
            targetAspectRatio = 1f,
            pipCorner = PipCorner.TOP_END,
        )

        assertTrue("单摄回退应成功保存主摄成片", result.isSuccess)
        assertNotNull("outputFile 不应为空", result.outputFile)
        assertTrue("fellBackToSingleCamera 必须为 true", result.fellBackToSingleCamera)
        assertEquals(DualFallbackReason.SECONDARY_NOT_PROVIDED, result.fallbackReason)
        assertEquals(DualPhotoCompositorContract.SINGLE_CAMERA_FALLBACK_NOTICE_ZH, result.fallbackNotice)
        assertEquals(primaryFile.absolutePath, result.primarySourcePath)
        assertNull("单摄回退时 secondarySourcePath 必须为 null", result.secondarySourcePath)
        assertFalse("单摄回退成片不可声明支持主副视角互换", result.canSwapPerspectives)

        // 像素级校验：若旧逻辑伪造了水平镜像副窗，右上角 PiP 区域会被翻成红色并带有深色镜框；
        // 新逻辑必须完整保留真实主摄右侧绿色画面且无伪造副窗。
        val decoded = BitmapFactory.decodeFile(result.outputFile!!.absolutePath)
        assertNotNull("回退落盘 JPEG 必须可正常解码", decoded)
        try {
            val layout = DualCompositeGeometryContract.computeLayoutForOutputSize(
                outputWidth = decoded.width,
                outputHeight = decoded.height,
                shape = DualLayoutShape.SQUIRCLE,
                anchor = PipAnchor.TOP_END,
                pipCorner = PipCorner.TOP_END,
            )
            val pipRect = layout.pipRect!!
            val pipCenterX = ((pipRect.left + pipRect.right) * 0.5f).toInt().coerceIn(0, decoded.width - 1)
            val pipCenterY = ((pipRect.top + pipRect.bottom) * 0.5f).toInt().coerceIn(0, decoded.height - 1)

            // 左侧应为真实主摄红色
            assertColorClose(
                message = "单摄回退左半画面必须为真实主摄红色",
                expectedColor = leftRed,
                actualColor = decoded.getPixel(decoded.width / 4, decoded.height / 2),
            )
            // 右上角原本 PiP 中心位置必须保持真实主摄右侧绿色，绝非镜像红色
            assertColorClose(
                message = "单摄回退右上角原 PiP 区域必须保持真实主摄绿色，绝不可出现镜像伪造图",
                expectedColor = rightGreen,
                actualColor = decoded.getPixel(pipCenterX, pipCenterY),
            )
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }

        // EXIF Orientation 应已规范化为 ORIENTATION_NORMAL
        val exif = ExifInterface(result.outputFile!!.absolutePath)
        assertEquals(
            ExifInterface.ORIENTATION_NORMAL,
            exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED),
        )
    }

    @Test
    fun secondaryMissingEmptyAndCorruptedAllFallBackWithExactReasonCodes() {
        val context = RuntimeEnvironment.getApplication()
        val primaryColor = Color.rgb(45, 165, 95)
        val primaryFile = writeSolidJpeg(File(tempFolder.root, "primary_ok.jpg"), 320, 320, primaryColor)

        // 1. 副摄文件不存在
        val missingSecondary = File(tempFolder.root, "does_not_exist.jpg")
        val missingResult = DualPhotoCompositor.composeAndSaveDetailed(
            context = context,
            primaryFile = primaryFile,
            secondaryFile = missingSecondary,
            shape = DualLayoutShape.CIRCLE,
            anchor = PipAnchor.BOTTOM_START,
            primaryIsFront = false,
            secondaryIsFront = true,
        )
        assertTrue(missingResult.isSuccess)
        assertTrue(missingResult.fellBackToSingleCamera)
        assertEquals(DualFallbackReason.SECONDARY_FILE_MISSING_OR_EMPTY, missingResult.fallbackReason)
        assertEquals("副摄未就绪，已保存主摄单图", missingResult.fallbackNotice)
        assertFalse(missingResult.canSwapPerspectives)

        // 2. 副摄文件为 0 字节空文件
        val emptySecondary = File(tempFolder.root, "empty_secondary.jpg").apply { writeBytes(ByteArray(0)) }
        val emptyResult = DualPhotoCompositor.composeAndSaveDetailed(
            context = context,
            primaryFile = primaryFile,
            secondaryFile = emptySecondary,
            shape = DualLayoutShape.SPLIT_VERTICAL,
            anchor = PipAnchor.TOP_END,
            primaryIsFront = false,
            secondaryIsFront = true,
        )
        assertTrue(emptyResult.isSuccess)
        assertTrue(emptyResult.fellBackToSingleCamera)
        assertEquals(DualFallbackReason.SECONDARY_FILE_MISSING_OR_EMPTY, emptyResult.fallbackReason)
        assertEquals("副摄未就绪，已保存主摄单图", emptyResult.fallbackNotice)

        // 校验分屏模式回退为单图时，中线位置无深黑分屏隔断条
        val emptyDecoded = BitmapFactory.decodeFile(emptyResult.outputFile!!.absolutePath)
        assertNotNull(emptyDecoded)
        try {
            assertColorClose(
                message = "分屏模式回退单图时中线必须保持主摄原色，不得绘制分屏隔断条",
                expectedColor = primaryColor,
                actualColor = emptyDecoded.getPixel(emptyDecoded.width / 2, emptyDecoded.height / 2),
            )
        } finally {
            if (!emptyDecoded.isRecycled) emptyDecoded.recycle()
        }

        // 3. 副摄文件损坏（非有效 JPEG 字节）
        val corruptSecondary = File(tempFolder.root, "corrupt_secondary.jpg").apply {
            writeText("not-a-valid-jpeg-payload-12345")
        }
        val corruptResult = DualPhotoCompositor.composeAndSaveDetailed(
            context = context,
            primaryFile = primaryFile,
            secondaryFile = corruptSecondary,
            shape = DualLayoutShape.CAPSULE,
            anchor = PipAnchor.TOP_START,
            primaryIsFront = false,
            secondaryIsFront = true,
        )
        assertTrue(corruptResult.isSuccess)
        assertTrue(corruptResult.fellBackToSingleCamera)
        assertEquals(DualFallbackReason.SECONDARY_DECODE_FAILED, corruptResult.fallbackReason)
        assertEquals("副摄未就绪，已保存主摄单图", corruptResult.fallbackNotice)
        assertFalse(corruptResult.canSwapPerspectives)

        // 4. 向后兼容入口 composeAndSave 仍返回有效 File
        val legacyFile = DualPhotoCompositor.composeAndSave(
            context = context,
            primaryFile = primaryFile,
            secondaryFile = corruptSecondary,
            shape = DualLayoutShape.SQUIRCLE,
            anchor = PipAnchor.TOP_END,
            primaryIsFront = false,
            secondaryIsFront = true,
        )
        assertNotNull("向后兼容 composeAndSave 回退时应正常返回主摄成片文件", legacyFile)
        assertTrue(legacyFile!!.exists() && legacyFile.length() > 0L)
    }

    @Test
    fun primaryDecodeFailureReturnsErrorResultWithoutSingleCameraFallbackFlag() {
        val context = RuntimeEnvironment.getApplication()
        val corruptPrimary = File(tempFolder.root, "corrupt_primary.jpg").apply {
            writeText("broken-primary-image")
        }
        val result = DualPhotoCompositor.composeAndSaveDetailed(
            context = context,
            primaryFile = corruptPrimary,
            secondaryFile = null,
            shape = DualLayoutShape.SQUIRCLE,
            anchor = PipAnchor.TOP_END,
            primaryIsFront = false,
            secondaryIsFront = true,
        )
        assertFalse(result.isSuccess)
        assertNull(result.outputFile)
        assertFalse(result.fellBackToSingleCamera)
        assertEquals(DualFallbackReason.PRIMARY_DECODE_FAILED, result.fallbackReason)
        assertNull(result.fallbackNotice)
        assertFalse(result.canSwapPerspectives)
    }

    @Test
    fun normalDualCaptureSetsNoFallbackAndEnablesSwapPerspectives() {
        val context = RuntimeEnvironment.getApplication()
        val primaryRed = Color.rgb(215, 42, 42)
        val secondaryBlue = Color.rgb(38, 86, 224)
        val primaryFile = writeSolidJpeg(File(tempFolder.root, "dual_primary.jpg"), 360, 480, primaryRed)
        val secondaryFile = writeSolidJpeg(File(tempFolder.root, "dual_secondary.jpg"), 360, 480, secondaryBlue)

        val result = DualPhotoCompositor.composeAndSaveDetailed(
            context = context,
            primaryFile = primaryFile,
            secondaryFile = secondaryFile,
            shape = DualLayoutShape.SQUIRCLE,
            anchor = PipAnchor.TOP_END,
            primaryIsFront = false,
            secondaryIsFront = true,
            pipCorner = PipCorner.TOP_END,
        )

        assertTrue(result.isSuccess)
        assertFalse("正常双摄不应标记单摄回退", result.fellBackToSingleCamera)
        assertEquals(DualFallbackReason.NONE, result.fallbackReason)
        assertNull("正常双摄不应产生回退提示", result.fallbackNotice)
        assertEquals(primaryFile.absolutePath, result.primarySourcePath)
        assertEquals(secondaryFile.absolutePath, result.secondarySourcePath)
        assertTrue("正常双摄保留两路原图路径时应允许互换视角", result.canSwapPerspectives)

        val decoded = BitmapFactory.decodeFile(result.outputFile!!.absolutePath)
        assertNotNull(decoded)
        try {
            val layout = DualCompositeGeometryContract.computeLayoutForOutputSize(
                outputWidth = decoded.width,
                outputHeight = decoded.height,
                shape = DualLayoutShape.SQUIRCLE,
                anchor = PipAnchor.TOP_END,
                pipCorner = PipCorner.TOP_END,
            )
            val pipRect = layout.pipRect!!
            val pipCenterX = ((pipRect.left + pipRect.right) * 0.5f).toInt()
            val pipCenterY = ((pipRect.top + pipRect.bottom) * 0.5f).toInt()
            assertColorClose("正常双摄主画布应为主摄红色", primaryRed, decoded.getPixel(40, decoded.height - 40))
            assertColorClose("正常双摄 PiP 中心应为副摄蓝色", secondaryBlue, decoded.getPixel(pipCenterX, pipCenterY))
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    @Test
    fun dualSourcePathValidationAndSwapBindingContractsEnforceIntegrity() {
        val primaryFile = writeSolidJpeg(File(tempFolder.root, "valid_p.jpg"), 160, 160, Color.RED)
        val secondaryFile = writeSolidJpeg(File(tempFolder.root, "valid_s.jpg"), 160, 160, Color.BLUE)
        val emptyFile = File(tempFolder.root, "empty_s.jpg").apply { writeBytes(ByteArray(0)) }

        // 空路径拦截
        assertEquals(
            DualSourceValidationStatus.PRIMARY_PATH_BLANK,
            DualPhotoCompositorContract.validateDualSourcePaths("   ", secondaryFile.absolutePath).status,
        )
        assertEquals(
            DualSourceValidationStatus.SECONDARY_PATH_BLANK,
            DualPhotoCompositorContract.validateDualSourcePaths(primaryFile.absolutePath, null).status,
        )

        // 同一文件（含非规范化路径）拦截，防同源伪双摄
        val nonCanonicalPrimary = "${primaryFile.parent}/./${primaryFile.name}"
        val samePathResult = DualPhotoCompositorContract.validateDualSourcePaths(
            primaryPath = primaryFile.absolutePath,
            secondaryPath = nonCanonicalPrimary,
        )
        assertFalse(samePathResult.isValid)
        assertEquals(DualSourceValidationStatus.SAME_SOURCE_PATH, samePathResult.status)

        // 缺失或空文件拦截
        assertEquals(
            DualSourceValidationStatus.PRIMARY_FILE_MISSING_OR_EMPTY,
            DualPhotoCompositorContract.validateDualSourcePaths(
                File(tempFolder.root, "missing_p.jpg").absolutePath,
                secondaryFile.absolutePath,
            ).status,
        )
        assertEquals(
            DualSourceValidationStatus.SECONDARY_FILE_MISSING_OR_EMPTY,
            DualPhotoCompositorContract.validateDualSourcePaths(
                primaryFile.absolutePath,
                emptyFile.absolutePath,
            ).status,
        )

        // 合法双原图路径通过
        val validResult = DualPhotoCompositorContract.validateDualSourcePaths(
            primaryPath = primaryFile.absolutePath,
            secondaryPath = secondaryFile.absolutePath,
        )
        assertTrue(validResult.isValid)
        assertEquals(DualSourceValidationStatus.VALID, validResult.status)

        // 视角互换绑定解析与 toggled() 可逆性校验
        val originalSpec = DualSwapLayoutSpec(
            shape = DualLayoutShape.SQUIRCLE,
            anchor = PipAnchor.TOP_END,
            primaryIsFront = false,
            secondaryIsFront = true,
            swapped = false,
        )
        val swappedSpec = originalSpec.toggled()
        assertTrue(swappedSpec.swapped)
        assertEquals(originalSpec, swappedSpec.toggled())

        val origBinding = DualPhotoCompositorContract.resolveSwappedSourceBinding(
            primaryPath = primaryFile.absolutePath,
            secondaryPath = secondaryFile.absolutePath,
            layoutSpec = originalSpec,
        )
        assertEquals(primaryFile.absolutePath, origBinding.effectivePrimaryPath)
        assertEquals(secondaryFile.absolutePath, origBinding.effectiveSecondaryPath)
        assertFalse(origBinding.mirrorPrimary)
        assertTrue(origBinding.mirrorSecondary)
        assertTrue(origBinding.primaryIsBack)
        assertFalse(origBinding.isSwapped)

        val swappedBinding = DualPhotoCompositorContract.resolveSwappedSourceBinding(
            primaryPath = primaryFile.absolutePath,
            secondaryPath = secondaryFile.absolutePath,
            layoutSpec = swappedSpec,
        )
        assertEquals(secondaryFile.absolutePath, swappedBinding.effectivePrimaryPath)
        assertEquals(primaryFile.absolutePath, swappedBinding.effectiveSecondaryPath)
        assertTrue(swappedBinding.mirrorPrimary)
        assertFalse(swappedBinding.mirrorSecondary)
        assertFalse(swappedBinding.primaryIsBack)
        assertTrue(swappedBinding.isSwapped)
    }

    @Test
    fun composeSwappedDualBitmapSwapsPipAndSplitPerspectivesLosslesslyAndRejectsInvalidSources() {
        val primaryRed = Color.rgb(222, 40, 40)
        val secondaryBlue = Color.rgb(36, 92, 228)
        val primaryFile = writeSolidJpeg(File(tempFolder.root, "swap_primary.jpg"), 360, 480, primaryRed)
        val secondaryFile = writeSolidJpeg(File(tempFolder.root, "swap_secondary.jpg"), 360, 480, secondaryBlue)

        val companion = DualCompanionSources(
            primaryPath = primaryFile.absolutePath,
            secondaryPath = secondaryFile.absolutePath,
            layoutSpec = DualSwapLayoutSpec(
                shape = DualLayoutShape.SQUIRCLE,
                anchor = PipAnchor.TOP_END,
                pipCorner = PipCorner.TOP_END,
                primaryIsFront = false,
                secondaryIsFront = true,
                swapped = false,
            ),
        )

        // 1. PiP 原始视角：主红 / 副蓝
        val unswappedPip = DualPhotoCompositor.composeSwappedDualBitmap(
            primaryPath = companion.primaryPath,
            secondaryPath = companion.secondaryPath,
            layoutSpec = companion.layoutSpec,
        )
        assertNotNull(unswappedPip)
        try {
            val layout = DualCompositeGeometryContract.computeLayoutForOutputSize(
                outputWidth = unswappedPip!!.width,
                outputHeight = unswappedPip.height,
                shape = DualLayoutShape.SQUIRCLE,
                anchor = PipAnchor.TOP_END,
                pipCorner = PipCorner.TOP_END,
            )
            val pipRect = layout.pipRect!!
            val pipCx = ((pipRect.left + pipRect.right) * 0.5f).toInt()
            val pipCy = ((pipRect.top + pipRect.bottom) * 0.5f).toInt()
            assertColorClose("原始视角主画布应为红", primaryRed, unswappedPip.getPixel(40, unswappedPip.height - 40))
            assertColorClose("原始视角 PiP 应为蓝", secondaryBlue, unswappedPip.getPixel(pipCx, pipCy))
        } finally {
            if (unswappedPip != null && !unswappedPip.isRecycled) unswappedPip.recycle()
        }

        // 2. PiP 互换视角（默认 swapped = true）：主蓝 / 副红
        val swappedPip = DualPhotoCompositor.composeSwappedDualBitmap(
            primaryPath = companion.primaryPath,
            secondaryPath = companion.secondaryPath,
            layoutSpec = companion.layoutSpec.toggled(),
        )
        assertNotNull(swappedPip)
        try {
            val layout = DualCompositeGeometryContract.computeLayoutForOutputSize(
                outputWidth = swappedPip!!.width,
                outputHeight = swappedPip.height,
                shape = DualLayoutShape.SQUIRCLE,
                anchor = PipAnchor.TOP_END,
                pipCorner = PipCorner.TOP_END,
            )
            val pipRect = layout.pipRect!!
            val pipCx = ((pipRect.left + pipRect.right) * 0.5f).toInt()
            val pipCy = ((pipRect.top + pipRect.bottom) * 0.5f).toInt()
            assertColorClose("互换后主画布应变为副摄蓝", secondaryBlue, swappedPip.getPixel(40, swappedPip.height - 40))
            assertColorClose("互换后 PiP 副窗应变为主摄红", primaryRed, swappedPip.getPixel(pipCx, pipCy))
        } finally {
            if (swappedPip != null && !swappedPip.isRecycled) swappedPip.recycle()
        }

        // 3. 上下 50/50 分屏互换验证：互换后上半幅为蓝、下半幅为红
        val swappedSplit = DualPhotoCompositor.composeSwappedDualBitmap(
            primaryPath = primaryFile.absolutePath,
            secondaryPath = secondaryFile.absolutePath,
            layoutSpec = DualSwapLayoutSpec(
                shape = DualLayoutShape.SPLIT_VERTICAL,
                primaryIsFront = false,
                secondaryIsFront = true,
                swapped = true,
            ),
        )
        assertNotNull(swappedSplit)
        try {
            assertColorClose("分屏互换后上半幅应为蓝", secondaryBlue, swappedSplit!!.getPixel(swappedSplit.width / 2, swappedSplit.height / 4))
            assertColorClose("分屏互换后下半幅应为红", primaryRed, swappedSplit.getPixel(swappedSplit.width / 2, swappedSplit.height * 3 / 4))
        } finally {
            if (swappedSplit != null && !swappedSplit.isRecycled) swappedSplit.recycle()
        }

        // 4. 非法路径或损坏文件调用 composeSwappedDualBitmap 必须返回 null，绝不伪造兜底图
        val corruptSecondary = File(tempFolder.root, "swap_corrupt.jpg").apply { writeText("corrupt") }
        assertNull(
            "同路径必须被拦截并返回 null",
            DualPhotoCompositor.composeSwappedDualBitmap(primaryFile.absolutePath, primaryFile.absolutePath),
        )
        assertNull(
            "损坏副图必须返回 null，绝不伪造镜像图",
            DualPhotoCompositor.composeSwappedDualBitmap(primaryFile.absolutePath, corruptSecondary.absolutePath),
        )
        assertNull(
            "缺失文件必须返回 null",
            DualPhotoCompositor.composeSwappedDualBitmap(primaryFile.absolutePath, File(tempFolder.root, "missing.jpg").absolutePath),
        )
    }
}
