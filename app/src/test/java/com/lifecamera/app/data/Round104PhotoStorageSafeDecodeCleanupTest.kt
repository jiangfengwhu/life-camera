package com.lifecamera.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.lifecamera.app.ui.camera.CameraAspectRatio
import com.lifecamera.app.ui.camera.FilmStyle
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Round 104 PhotoStorage 高像素安全降采样防 OOM 与拷贝零字节清理完整单测套件：
 * 1. 验证 [SafeBitmapDecodeSpec.calculateSafeInSampleSize] 覆盖 12MP/48MP/50MP/108MP/200MP 与边界输入，
 *    输出严格 2 的幂次安全降采样倍率；
 * 2. 验证 [SafeBitmapDecodeSpec.decodeWithOomRetry] 在遭遇 `OutOfMemoryError` 时自动 `inSampleSize * 2` 升级重试，
 *    损坏文件返回 `null` 时立即终止不重试；
 * 3. 验证 [PhotoStorage.copyStreamToFile] 与 [PhotoStorage.copyFromUri] 在 0 字节流、空流与中途 `IOException` 下
 *    一律执行 `target.delete()` 彻底清理残留孤儿文件；
 * 4. 验证 [PhotoStorage.normalizeImportedPhotoOrientationAndExif] 与 [PhotoStorage.cropCapturedPhotoToAspectRatio]
 *    拦截损坏文件与非图片伪扩展名 `.jpg` 文件，并正常完成有效图片旋转/裁剪/调色；
 * 5. 验证 `PhotoStorage.kt` 静态源码契约与工程红线守恒。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class Round104PhotoStorageSafeDecodeCleanupTest {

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

    private fun writeValidJpeg(
        file: File,
        width: Int,
        height: Int,
        color: Int = Color.rgb(180, 120, 90),
    ): File {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        try {
            file.outputStream().use { out ->
                assertTrue("应能编码测试 JPEG", bmp.compress(Bitmap.CompressFormat.JPEG, 92, out))
            }
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
        return file
    }

    @Test
    fun calculateSafeInSampleSizeComputesPowerOfTwoAcrossMegapixelTiersAndBoundaries() {
        // 标准 12MP 与恰好等于 4096px 长边上限：无需降采样
        assertEquals(1, SafeBitmapDecodeSpec.calculateSafeInSampleSize(4000, 3000))
        assertEquals(1, SafeBitmapDecodeSpec.calculateSafeInSampleSize(4096, 3072))
        assertEquals(1, SafeBitmapDecodeSpec.calculateSafeInSampleSize(3072, 4096))

        // 48MP (8000x6000) / 50MP (8192x6144)：自动 2x 降采样
        assertEquals(2, SafeBitmapDecodeSpec.calculateSafeInSampleSize(8000, 6000))
        assertEquals(2, SafeBitmapDecodeSpec.calculateSafeInSampleSize(8192, 6144))
        assertEquals(2, SafeBitmapDecodeSpec.calculateSafeInSampleSize(6144, 8192))

        // 超过 2x 上限 (8193px) 与 108MP (12000x9000) / 200MP (16384x12288)：自动 4x 降采样
        assertEquals(4, SafeBitmapDecodeSpec.calculateSafeInSampleSize(8193, 6000))
        assertEquals(4, SafeBitmapDecodeSpec.calculateSafeInSampleSize(12000, 9000))
        assertEquals(4, SafeBitmapDecodeSpec.calculateSafeInSampleSize(16384, 12288))

        // 自定义 3072px 长边上限
        assertEquals(1, SafeBitmapDecodeSpec.calculateSafeInSampleSize(3072, 2304, maxLongEdgePx = 3072))
        assertEquals(2, SafeBitmapDecodeSpec.calculateSafeInSampleSize(4096, 3072, maxLongEdgePx = 3072))
        assertEquals(4, SafeBitmapDecodeSpec.calculateSafeInSampleSize(8000, 6000, maxLongEdgePx = 3072))

        // 极端超大尺寸与溢出保护：恒为 2 的幂次且不超过 MAX_IN_SAMPLE_SIZE
        val hugeSample = SafeBitmapDecodeSpec.calculateSafeInSampleSize(Int.MAX_VALUE, Int.MAX_VALUE)
        assertEquals(SafeBitmapDecodeSpec.MAX_IN_SAMPLE_SIZE, hugeSample)
        assertTrue("采样率须为 2 的幂次", (hugeSample and (hugeSample - 1)) == 0)

        // 非法宽高与非正上限防御
        assertEquals(1, SafeBitmapDecodeSpec.calculateSafeInSampleSize(0, 3000))
        assertEquals(1, SafeBitmapDecodeSpec.calculateSafeInSampleSize(4000, -1))
        assertEquals(2, SafeBitmapDecodeSpec.calculateSafeInSampleSize(8000, 6000, maxLongEdgePx = 0))
        assertEquals(2, SafeBitmapDecodeSpec.calculateSafeInSampleSize(8000, 6000, maxLongEdgePx = -512))
    }

    @Test
    fun decodeWithOomRetryDoublesSampleSizeOnOomAndStopsImmediatelyOnNull() {
        // 1. 模拟连续两次 OOM 后在第 3 次（sampleSize = 2 -> 4 -> 8）成功解码
        val attemptedSamples = mutableListOf<Int>()
        val recovered = SafeBitmapDecodeSpec.decodeWithOomRetry(
            initialSampleSize = 2,
            maxAttempts = 4,
        ) { sampleSize ->
            attemptedSamples += sampleSize
            if (sampleSize < 8) {
                throw OutOfMemoryError("simulated OOM at sample=$sampleSize")
            }
            "decoded_at_$sampleSize"
        }
        assertEquals("decoded_at_8", recovered)
        assertEquals(listOf(2, 4, 8), attemptedSamples)

        // 2. 损坏文件解码返回 null 时须立即终止，不得无效重试
        val nullAttempts = mutableListOf<Int>()
        val nullResult = SafeBitmapDecodeSpec.decodeWithOomRetry<String>(
            initialSampleSize = 1,
            maxAttempts = 4,
        ) { sampleSize ->
            nullAttempts += sampleSize
            null
        }
        assertNull(nullResult)
        assertEquals(listOf(1), nullAttempts)

        // 3. 耗尽所有重试次数均 OOM 时安全返回 null 而不崩溃
        val exhaustedAttempts = mutableListOf<Int>()
        val exhausted = SafeBitmapDecodeSpec.decodeWithOomRetry<String>(
            initialSampleSize = 1,
            maxAttempts = 3,
        ) { sampleSize ->
            exhaustedAttempts += sampleSize
            throw OutOfMemoryError("persistent OOM")
        }
        assertNull(exhausted)
        assertEquals(listOf(1, 2, 4), exhaustedAttempts)
    }

    @Test
    fun copyStreamToFileDeletesZeroByteAndFailedOrphanFiles() {
        // 1. 空输入流（0 字节）：必须返回 null 并删除已创建的 0 字节目标文件
        val zeroByteTarget = File(tempFolder.root, "zero_byte.jpg")
        val zeroResult = PhotoStorage.copyStreamToFile(zeroByteTarget) {
            ByteArrayInputStream(ByteArray(0))
        }
        assertNull("0 字节流应返回 null", zeroResult)
        assertFalse("0 字节孤儿文件必须被删除清理", zeroByteTarget.exists())

        // 2. openInputStream 返回 null：返回 null 且无残留文件
        val nullStreamTarget = File(tempFolder.root, "null_stream.jpg")
        val nullStreamResult = PhotoStorage.copyStreamToFile(nullStreamTarget) { null }
        assertNull(nullStreamResult)
        assertFalse(nullStreamTarget.exists())

        // 3. 拷贝中途抛出 IOException：必须删除半成品残留文件并返回 null
        val partialTarget = File(tempFolder.root, "partial_fail.jpg")
        val failingStream = object : InputStream() {
            private var emitted = 0
            override fun read(): Int {
                if (emitted < 16) {
                    emitted++
                    return 0x42
                }
                throw IOException("simulated mid-stream failure")
            }
        }
        val ioFailResult = PhotoStorage.copyStreamToFile(partialTarget) { failingStream }
        assertNull("流拷贝异常应返回 null", ioFailResult)
        assertFalse("拷贝异常产生的半成品文件必须被删除清理", partialTarget.exists())

        // 4. 正常非空流：成功落盘并保留内容
        val validTarget = File(tempFolder.root, "valid_copy.jpg")
        val payload = byteArrayOf(1, 2, 3, 4, 5, 6)
        val okResult = PhotoStorage.copyStreamToFile(validTarget) { ByteArrayInputStream(payload) }
        assertNotNull(okResult)
        assertTrue(validTarget.exists())
        assertEquals(payload.size.toLong(), validTarget.length())
    }

    @Test
    fun copyFromUriDeletesZeroByteOrphanInPhotosDir() {
        val context: Context = RuntimeEnvironment.getApplication()
        val photosDir = PhotoStorage.photosDir(context)
        val beforeFiles = photosDir.listFiles()?.map { it.name }?.toSet().orEmpty()

        val emptyUri = Uri.parse("content://com.lifecamera.test/empty.jpg")
        Shadows.shadowOf(context.contentResolver)
            .registerInputStream(emptyUri, ByteArrayInputStream(ByteArray(0)))

        val result = PhotoStorage.copyFromUri(context, emptyUri)
        assertNull("copyFromUri 遇到 0 字节流应返回 null", result)

        val afterFiles = photosDir.listFiles()?.map { it.name }?.toSet().orEmpty()
        assertEquals(
            "copyFromUri 失败后不得在 photos 目录遗留任何 0 字节孤儿文件",
            beforeFiles,
            afterFiles,
        )
    }

    @Test
    fun corruptedAndFakeExtensionFilesAreRejectedByNormalizeAndCropPipelines() {
        // 1. 纯文本伪装 .jpg 扩展名
        val fakeJpg = File(tempFolder.root, "fake_text_image.jpg").apply {
            writeText("<html><body>not a real jpeg image</body></html>")
        }
        assertNull("伪扩展名文件 probeImageBounds 应返回 null", PhotoStorage.probeImageBounds(fakeJpg))
        assertFalse(
            "normalizeImportedPhotoOrientationAndExif 须拒绝非图片伪扩展名文件",
            PhotoStorage.normalizeImportedPhotoOrientationAndExif(fakeJpg),
        )
        assertFalse(
            "cropCapturedPhotoToAspectRatio 须拒绝非图片伪扩展名文件",
            PhotoStorage.cropCapturedPhotoToAspectRatio(fakeJpg, CameraAspectRatio.RATIO_3_4, FilmStyle.CLASSIC),
        )

        // 2. 损坏截断字节文件（仅含残缺头字节）
        val corruptedJpg = File(tempFolder.root, "corrupted_truncated.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10))
        }
        assertNull("损坏文件 probeImageBounds 应返回 null", PhotoStorage.probeImageBounds(corruptedJpg))
        assertFalse(
            "normalizeImportedPhotoOrientationAndExif 须拒绝损坏文件",
            PhotoStorage.normalizeImportedPhotoOrientationAndExif(corruptedJpg),
        )
        assertFalse(
            "cropCapturedPhotoToAspectRatio 须拒绝损坏文件",
            PhotoStorage.cropCapturedPhotoToAspectRatio(corruptedJpg, CameraAspectRatio.RATIO_1_1, null),
        )

        // 3. 0 字节文件与不存在的文件
        val emptyFile = File(tempFolder.root, "empty.jpg").apply { createNewFile() }
        val missingFile = File(tempFolder.root, "does_not_exist.jpg")
        assertFalse(PhotoStorage.normalizeImportedPhotoOrientationAndExif(emptyFile))
        assertFalse(PhotoStorage.cropCapturedPhotoToAspectRatio(emptyFile, CameraAspectRatio.RATIO_4_3))
        assertFalse(PhotoStorage.normalizeImportedPhotoOrientationAndExif(missingFile))
        assertFalse(PhotoStorage.cropCapturedPhotoToAspectRatio(missingFile, CameraAspectRatio.RATIO_4_3))
    }

    @Test
    fun validImagesSucceedThroughNormalizeAndCropWithFilmGrade() {
        // 1. 正常带 EXIF 90° 旋转的有效 JPEG 经 normalizeImportedPhotoOrientationAndExif 旋正并写回 ORIENTATION_NORMAL
        val rotatedFile = writeValidJpeg(File(tempFolder.root, "rotated_valid.jpg"), width = 160, height = 100)
        ExifInterface(rotatedFile.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        assertTrue(
            "有效旋转图片应成功规范化方向",
            PhotoStorage.normalizeImportedPhotoOrientationAndExif(rotatedFile),
        )
        val postBounds = PhotoStorage.probeImageBounds(rotatedFile)
        assertNotNull(postBounds)
        assertEquals(100, postBounds!!.widthPx)
        assertEquals(160, postBounds.heightPx)
        assertEquals(
            ExifInterface.ORIENTATION_NORMAL,
            ExifInterface(rotatedFile.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_UNDEFINED,
            ),
        )

        // 2. 有效拍摄图经 cropCapturedPhotoToAspectRatio 裁剪至 1:1 并施加胶片调色
        val capturedFile = writeValidJpeg(File(tempFolder.root, "captured_valid.jpg"), width = 200, height = 120)
        assertTrue(
            "有效拍摄图应成功完成安全降采样裁剪与胶片调色",
            PhotoStorage.cropCapturedPhotoToAspectRatio(
                file = capturedFile,
                targetAspectRatio = CameraAspectRatio.RATIO_1_1,
                filmStyle = FilmStyle.CLASSIC,
            ),
        )
        val croppedBounds = PhotoStorage.probeImageBounds(capturedFile)
        assertNotNull(croppedBounds)
        assertEquals(120, croppedBounds!!.widthPx)
        assertEquals(120, croppedBounds.heightPx)
    }

    @Test
    fun photoStorageSourceContractEnforcesSafeDecodeAndCleanupRedLines() {
        val repoRoot = resolveRepoRoot()
        val src = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/data/PhotoStorage.kt",
        ).readText()

        val normalizeStart = src.indexOf("fun normalizeImportedPhotoOrientationAndExif(")
        val normalizeEnd = src.indexOf("suspend fun readPhotoExifSnapshot(", startIndex = normalizeStart)
        assertTrue("应能定位 normalizeImportedPhotoOrientationAndExif", normalizeStart > 0 && normalizeEnd > normalizeStart)
        val normalizeSlice = src.substring(normalizeStart, normalizeEnd)
        assertTrue("normalizeImportedPhotoOrientationAndExif 必须调用 probeImageBounds", normalizeSlice.contains("probeImageBounds("))
        assertTrue("normalizeImportedPhotoOrientationAndExif 必须调用 decodeBitmapSafely", normalizeSlice.contains("decodeBitmapSafely("))
        assertFalse("normalizeImportedPhotoOrientationAndExif 不得直接裸调 BitmapFactory.decodeFile", normalizeSlice.contains("BitmapFactory.decodeFile("))

        val cropStart = src.indexOf("fun cropCapturedPhotoToAspectRatio(\n        file: File,\n        targetAspectRatio: Float,")
        val cropEnd = src.indexOf("fun applyFilmColorScienceToBitmap(", startIndex = cropStart)
        assertTrue("应能定位 cropCapturedPhotoToAspectRatio", cropStart > 0 && cropEnd > cropStart)
        val cropSlice = src.substring(cropStart, cropEnd)
        assertTrue("cropCapturedPhotoToAspectRatio 必须调用 probeImageBounds", cropSlice.contains("probeImageBounds("))
        assertTrue("cropCapturedPhotoToAspectRatio 必须调用 decodeBitmapSafely", cropSlice.contains("decodeBitmapSafely("))
        assertFalse("cropCapturedPhotoToAspectRatio 不得直接裸调 BitmapFactory.decodeFile", cropSlice.contains("BitmapFactory.decodeFile("))

        val copyStart = src.indexOf("fun copyFromUri(")
        val copyEnd = src.indexOf("internal fun probeImageBounds(", startIndex = copyStart)
        assertTrue("应能定位 copyFromUri 与 copyStreamToFile", copyStart > 0 && copyEnd > copyStart)
        val copySlice = src.substring(copyStart, copyEnd)
        assertTrue("copyFromUri / copyStreamToFile 必须在失败或 0 字节时执行 target.delete()", copySlice.contains("target.delete()"))
    }
}
