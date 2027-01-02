package com.lifecamera.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import com.lifecamera.app.ui.camera.CameraAspectRatio
import com.lifecamera.app.ui.camera.FilmStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Round 114（Suggestion #17）单摄前摄自拍水平镜像校正完整单测套件：
 * 1. 验证纯 Kotlin 契约 [SelfieMirrorPolicy.shouldMirrorSingleCapture] 仅在单摄且前置镜头时返回 `true`，
 *    后摄或双摄合成路径一律返回 `false`（杜绝重复翻转）；
 * 2. 验证非对称测试位图（左红右蓝）在 `mirrorHorizontally = true` 后像素严格翻转为左蓝右红，
 *    `mirrorHorizontally = false` 时严格保持左红右蓝；
 * 3. 验证携带非正常 EXIF 旋转角（`ORIENTATION_ROTATE_90`）以及拍摄时间、GPS、机型元数据的高质量落盘：
 *    先按 EXIF 扶正再水平翻转，写回 `TAG_ORIENTATION == ORIENTATION_NORMAL` 且其余 EXIF 完整保留；
 * 4. 验证大分辨率图像安全降采样链路与 Pro 胶片调色兼容 `mirrorHorizontally = true`；
 * 5. 验证 `PhotoStorage.kt` 与 `DualFormCameraHost.kt` 接线源码契约。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class Round114FrontSelfieMirrorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/data/PhotoStorage.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    /**
     * 生成左半红、右半蓝的非对称测试 JPEG，用于精确检验水平镜像与否。
     */
    private fun writeLeftRedRightBlueJpeg(
        file: File,
        width: Int,
        height: Int,
    ): File {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val redPaint = Paint().apply { color = Color.rgb(235, 25, 25) }
        val bluePaint = Paint().apply { color = Color.rgb(25, 45, 235) }
        canvas.drawRect(0f, 0f, width / 2f, height.toFloat(), redPaint)
        canvas.drawRect(width / 2f, 0f, width.toFloat(), height.toFloat(), bluePaint)
        try {
            file.outputStream().use { out ->
                assertTrue("应成功编码非对称测试 JPEG", bmp.compress(Bitmap.CompressFormat.JPEG, 96, out))
            }
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
        return file
    }

    /**
     * 生成上半蓝、下半红的横图，配合 EXIF `ORIENTATION_ROTATE_90` 顺时针旋正 90° 后变为「左红右蓝」竖图，
     * 用于验证「先按 EXIF 扶正 -> 再执行水平镜像 -> 输出左蓝右红」的严格先后顺序。
     */
    private fun writeTopBlueBottomRedJpegWithRotate90(
        file: File,
        rawWidth: Int,
        rawHeight: Int,
    ): File {
        val bmp = Bitmap.createBitmap(rawWidth, rawHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bluePaint = Paint().apply { color = Color.rgb(25, 45, 235) }
        val redPaint = Paint().apply { color = Color.rgb(235, 25, 25) }
        canvas.drawRect(0f, 0f, rawWidth.toFloat(), rawHeight / 2f, bluePaint)
        canvas.drawRect(0f, rawHeight / 2f, rawWidth.toFloat(), rawHeight.toFloat(), redPaint)
        try {
            file.outputStream().use { out ->
                assertTrue("应成功编码旋转测试 JPEG", bmp.compress(Bitmap.CompressFormat.JPEG, 96, out))
            }
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
        ExifInterface(file.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:05:18 14:20:30")
            setAttribute(ExifInterface.TAG_MAKE, "LifeCameraTest")
            setAttribute(ExifInterface.TAG_MODEL, "Pico-Selfie-Pro")
            setLatLong(30.5812, 114.3055)
            saveAttributes()
        }
        return file
    }

    private fun assertRedDominant(label: String, pixel: Int) {
        val r = Color.red(pixel)
        val b = Color.blue(pixel)
        assertTrue("$label 应以红色为主 (R=$r, B=$b)", r > 170 && b < 90)
    }

    private fun assertBlueDominant(label: String, pixel: Int) {
        val r = Color.red(pixel)
        val b = Color.blue(pixel)
        assertTrue("$label 应以蓝色为主 (R=$r, B=$b)", b > 170 && r < 90)
    }

    @Test
    fun selfieMirrorPolicyOnlyMirrorsSingleFrontCapture() {
        assertTrue(
            "单摄前置自拍必须开启水平镜像校正",
            SelfieMirrorPolicy.shouldMirrorSingleCapture(isFrontCamera = true, isDualCapture = false),
        )
        assertFalse(
            "单摄后置镜头不得镜像翻转",
            SelfieMirrorPolicy.shouldMirrorSingleCapture(isFrontCamera = false, isDualCapture = false),
        )
        assertFalse(
            "双摄前置主摄由 DualPhotoCompositor 负责镜像，单摄链路不得重复翻转",
            SelfieMirrorPolicy.shouldMirrorSingleCapture(isFrontCamera = true, isDualCapture = true),
        )
        assertFalse(
            "双摄后置主摄不得镜像翻转",
            SelfieMirrorPolicy.shouldMirrorSingleCapture(isFrontCamera = false, isDualCapture = true),
        )
    }

    @Test
    fun asymmetricBitmapFlipsLeftRedRightBlueWhenMirrorEnabledAndPreservesWhenDisabled() {
        // 1. mirrorHorizontally = true（即使画幅已为 3:4 且无旋转无滤镜，也不得被早退跳过）
        val mirroredFile = writeLeftRedRightBlueJpeg(
            file = File(tempFolder.root, "selfie_mirror_true.jpg"),
            width = 180,
            height = 240,
        )
        assertTrue(
            "前摄水平镜像落盘应返回 true",
            PhotoStorage.cropCapturedPhotoToAspectRatio(
                file = mirroredFile,
                targetAspectRatio = CameraAspectRatio.RATIO_3_4,
                filmStyle = null,
                mirrorHorizontally = true,
            ),
        )
        val mirroredBmp = BitmapFactory.decodeFile(mirroredFile.absolutePath)
        assertNotNull(mirroredBmp)
        try {
            assertEquals(180, mirroredBmp.width)
            assertEquals(240, mirroredBmp.height)
            assertBlueDominant("镜像后左侧", mirroredBmp.getPixel(30, 120))
            assertRedDominant("镜像后右侧", mirroredBmp.getPixel(150, 120))
        } finally {
            if (!mirroredBmp.isRecycled) mirroredBmp.recycle()
        }
        assertEquals(
            ExifInterface.ORIENTATION_NORMAL,
            ExifInterface(mirroredFile.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_UNDEFINED,
            ),
        )

        // 2. mirrorHorizontally = false（默认后摄行为）：严格保持左红右蓝
        val unmirroredFile = writeLeftRedRightBlueJpeg(
            file = File(tempFolder.root, "rear_mirror_false.jpg"),
            width = 180,
            height = 240,
        )
        assertTrue(
            "非镜像路径应返回 true",
            PhotoStorage.cropCapturedPhotoToAspectRatio(
                file = unmirroredFile,
                targetAspectRatio = CameraAspectRatio.RATIO_3_4,
                filmStyle = null,
                mirrorHorizontally = false,
            ),
        )
        val unmirroredBmp = BitmapFactory.decodeFile(unmirroredFile.absolutePath)
        assertNotNull(unmirroredBmp)
        try {
            assertRedDominant("未镜像左侧", unmirroredBmp.getPixel(30, 120))
            assertBlueDominant("未镜像右侧", unmirroredBmp.getPixel(150, 120))
        } finally {
            if (!unmirroredBmp.isRecycled) unmirroredBmp.recycle()
        }
    }

    @Test
    fun mirrorAppliesAfterExifRotationNormalizesOrientationAndPreservesMetadata() {
        val file = writeTopBlueBottomRedJpegWithRotate90(
            file = File(tempFolder.root, "selfie_exif_rotate90.jpg"),
            rawWidth = 320,
            rawHeight = 200,
        )

        assertTrue(
            "带 EXIF 90° 旋转的前摄自拍裁剪并镜像应成功",
            PhotoStorage.cropCapturedPhotoToAspectRatio(
                file = file,
                targetAspectRatio = CameraAspectRatio.RATIO_3_4,
                filmStyle = FilmStyle.CLASSIC,
                mirrorHorizontally = true,
            ),
        )

        val outBmp = BitmapFactory.decodeFile(file.absolutePath)
        assertNotNull(outBmp)
        try {
            // 原始 320x200 顺时针 90° 扶正后为 200x320（左红右蓝），3:4 中心裁剪后为 200x267（或近似），再水平镜像为左蓝右红
            assertEquals(200, outBmp.width)
            assertTrue("高度应为 3:4 竖图裁切尺寸", outBmp.height in 265..268)
            val cy = outBmp.height / 2
            assertBlueDominant("EXIF 扶正+镜像后左侧", outBmp.getPixel(30, cy))
            assertRedDominant("EXIF 扶正+镜像后右侧", outBmp.getPixel(outBmp.width - 30, cy))
        } finally {
            if (!outBmp.isRecycled) outBmp.recycle()
        }

        val outExif = ExifInterface(file.absolutePath)
        assertEquals(
            "EXIF 方向必须归正为 ORIENTATION_NORMAL",
            ExifInterface.ORIENTATION_NORMAL,
            outExif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED),
        )
        assertEquals("2026:05:18 14:20:30", outExif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        assertEquals("LifeCameraTest", outExif.getAttribute(ExifInterface.TAG_MAKE))
        assertEquals("Pico-Selfie-Pro", outExif.getAttribute(ExifInterface.TAG_MODEL))
        val latLong = PhotoStorage.extractExifLatLong(file)
        assertNotNull("GPS 坐标必须完整保留", latLong)
        assertEquals(30.5812, latLong!!.first, 0.01)
        assertEquals(114.3055, latLong.second, 0.01)
    }

    @Test
    fun largeResolutionSelfieMirrorsThroughSafeDownsamplePipeline() {
        // 超过 4096px 长边上限（4200x4200 -> SafeBitmapDecodeSpec 计算 2x 安全降采样为 2100x2100）
        assertEquals(2, SafeBitmapDecodeSpec.calculateSafeInSampleSize(4200, 4200))
        val largeFile = writeLeftRedRightBlueJpeg(
            file = File(tempFolder.root, "large_selfie_4200.jpg"),
            width = 4200,
            height = 4200,
        )

        assertTrue(
            "大分辨率前摄自拍经安全降采样与水平镜像应成功落盘",
            PhotoStorage.cropCapturedPhotoToAspectRatio(
                file = largeFile,
                targetAspectRatio = CameraAspectRatio.RATIO_1_1,
                filmStyle = null,
                mirrorHorizontally = true,
            ),
        )

        val outBounds = PhotoStorage.probeImageBounds(largeFile)
        assertNotNull(outBounds)
        assertTrue(
            "大分辨率图应已安全降采样至 <= 4096px（实测 ${outBounds!!.widthPx}x${outBounds.heightPx}）",
            outBounds.widthPx <= SafeBitmapDecodeSpec.DEFAULT_MAX_DECODE_LONG_EDGE_PX &&
                outBounds.heightPx <= SafeBitmapDecodeSpec.DEFAULT_MAX_DECODE_LONG_EDGE_PX,
        )

        val outBmp = BitmapFactory.decodeFile(
            largeFile.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = 4 },
        )
        assertNotNull(outBmp)
        try {
            val cy = outBmp.height / 2
            assertBlueDominant("大分辨率镜像后左侧", outBmp.getPixel(outBmp.width / 4, cy))
            assertRedDominant("大分辨率镜像后右侧", outBmp.getPixel(outBmp.width * 3 / 4, cy))
        } finally {
            if (!outBmp.isRecycled) outBmp.recycle()
        }
    }

    @Test
    fun sourceContractVerifiesSelfieMirrorWiringInPhotoStorageAndDualFormCameraHost() {
        val repoRoot = resolveRepoRoot()
        val storageSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/data/PhotoStorage.kt",
        ).readText()
        val hostSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt",
        ).readText()

        assertTrue("PhotoStorage 必须声明 SelfieMirrorPolicy", storageSrc.contains("object SelfieMirrorPolicy"))
        assertTrue(
            "PhotoStorage 必须提供 mirrorHorizontally 默认参数",
            storageSrc.contains("mirrorHorizontally: Boolean = false"),
        )
        assertTrue(
            "DualFormCameraHost 必须通过 SelfieMirrorPolicy.shouldMirrorSingleCapture 判定单摄前摄镜像",
            hostSrc.contains("SelfieMirrorPolicy.shouldMirrorSingleCapture("),
        )
        assertTrue(
            "DualFormCameraHost 单摄回调必须传入 mirrorHorizontally = true",
            hostSrc.contains("mirrorHorizontally = true"),
        )
    }
}
