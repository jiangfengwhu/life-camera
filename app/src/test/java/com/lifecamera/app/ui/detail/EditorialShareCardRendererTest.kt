package com.lifecamera.app.ui.detail

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.ui.museum.MuseumFrameStyle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * 第八轮小红书 3:4 双面编辑感晒图卡离线渲染测试：
 * 验证 1080×1440（3:4）尺寸与有声 / 无声 / 空故事三分支均稳定产出非空 Bitmap 且无崩溃。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    application = Application::class,
)
class EditorialShareCardRendererTest {

    private fun createSamplePhotoBitmap(): Bitmap {
        return Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(214, 176, 138))
        }
    }

    @Test
    fun renderDoubleSidedEditorialBitmapSupportsVoicedVoicelessAndEmptyStoryBranches() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val sourcePhoto = createSamplePhotoBitmap()
        val ts = 1_767_139_200_000L

        try {
            // 1. 有声 + 故事 + 地点分支
            val voicedCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = sourcePhoto,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
            )
            assertNotNull("有声分支应产出非空 Bitmap", voicedCard)
            assertEquals(EditorialShareCardRenderer.SHARE_CARD_3X4_WIDTH_PX, voicedCard.width)
            assertEquals(EditorialShareCardRenderer.SHARE_CARD_3X4_HEIGHT_PX, voicedCard.height)
            assertEquals(3f / 4f, voicedCard.width.toFloat() / voicedCard.height.toFloat(), 0.0001f)
            voicedCard.recycle()

            // 2. 无声 + 故事分支
            val voicelessCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = sourcePhoto,
                story = "安福路转角的拿铁拉花，阳光正好落在木桌上。",
                location = "上海 · 安福路",
                timestampMillis = ts,
                hasVoiceMemo = false,
                voiceDurationMs = 0L,
            )
            assertNotNull("无声分支应产出非空 Bitmap", voicelessCard)
            assertEquals(1080, voicelessCard.width)
            assertEquals(1440, voicelessCard.height)
            voicelessCard.recycle()

            // 3. 空故事 + 无地点 + 无声分支
            val emptyStoryCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = sourcePhoto,
                story = "   ",
                location = null,
                timestampMillis = ts,
                hasVoiceMemo = false,
                voiceDurationMs = 0L,
            )
            assertNotNull("空故事分支应优雅留白并产出非空 Bitmap", emptyStoryCard)
            assertEquals(1080, emptyStoryCard.width)
            assertEquals(1440, emptyStoryCard.height)
            emptyStoryCard.recycle()
        } finally {
            if (!sourcePhoto.isRecycled) sourcePhoto.recycle()
        }
    }

    @Test
    fun renderAndCacheShareCardWritesValidJpegFileFor3x4DoubleSidedCard() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val srcFile = File(context.cacheDir, "share_card_r8_source.jpg")
        val sourcePhoto = createSamplePhotoBitmap()
        try {
            FileOutputStream(srcFile).use { out ->
                sourcePhoto.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
        } finally {
            sourcePhoto.recycle()
        }

        val cached = EditorialShareCardRenderer.renderAndCacheShareCard(
            context = context,
            photoPath = srcFile.absolutePath,
            recordId = "r8_test_card",
            title = "雨后梧桐叶反着光，空气里全是干净的草木香。",
            timestampMillis = 1_767_139_200_000L,
            frameStyle = MuseumFrameStyle.WALNUT,
            location = "南京 · 颐和路",
            hasVoiceMemo = true,
            voiceDurationMs = 14_000L,
        )
        assertNotNull("导出晒图卡文件不应为空", cached)
        assertTrue("导出文件必须存在且非空", cached!!.isFile && cached.length() > 0L)
        assertEquals("SIDE A · 00:14", EditorialShareCardRenderer.formatCassetteShareDuration(14_000L))
        assertEquals("SIDE A · 留声", EditorialShareCardRenderer.formatCassetteShareDuration(0L))
    }

    @Test
    fun renderOrGetCachedShareCardBitmapReusesMemoryCacheAndInvalidatesOnContentChange() = runBlocking {
        EditorialShareCardRenderer.clearMemoryCache()
        val context = ApplicationProvider.getApplicationContext<Application>()
        val srcFile = File(context.cacheDir, "share_card_r12_cache_source.jpg")
        val sourcePhoto = createSamplePhotoBitmap()
        try {
            FileOutputStream(srcFile).use { out ->
                sourcePhoto.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
        } finally {
            sourcePhoto.recycle()
        }

        val first = EditorialShareCardRenderer.renderOrGetCachedShareCardBitmap(
            context = context,
            photoPath = srcFile.absolutePath,
            recordId = "r12_cache_card",
            title = "落日余晖",
            timestampMillis = 1_767_139_200_000L,
            location = "青岛 · 八大关",
            hasVoiceMemo = true,
            voiceDurationMs = 14_000L,
        )
        val second = EditorialShareCardRenderer.renderOrGetCachedShareCardBitmap(
            context = context,
            photoPath = srcFile.absolutePath,
            recordId = "r12_cache_card",
            title = "落日余晖",
            timestampMillis = 1_767_139_200_000L,
            location = "青岛 · 八大关",
            hasVoiceMemo = true,
            voiceDurationMs = 14_000L,
        )
        assertNotNull(first)
        assertTrue("相同参数应直接复用内存缓存中的同一 Bitmap 实例", first === second)
        assertEquals(1, EditorialShareCardRenderer.memoryCacheSize())

        val updated = EditorialShareCardRenderer.renderOrGetCachedShareCardBitmap(
            context = context,
            photoPath = srcFile.absolutePath,
            recordId = "r12_cache_card",
            title = "修改后的故事",
            timestampMillis = 1_767_139_200_000L,
            location = "青岛 · 八大关",
            hasVoiceMemo = true,
            voiceDurationMs = 14_000L,
        )
        assertNotNull(updated)
        assertTrue("故事内容变化后必须自动重新渲染新 Bitmap", updated !== first)
        assertEquals(2, EditorialShareCardRenderer.memoryCacheSize())
        EditorialShareCardRenderer.clearMemoryCache()
    }

    @Test
    fun renderDoubleSidedEditorialBitmapSupportsWarmCottonAndDarkroomVinylStylesAndCachesCorrectly() = runBlocking {
        EditorialShareCardRenderer.clearMemoryCache()
        val context = ApplicationProvider.getApplicationContext<Application>()
        val sourcePhoto = createSamplePhotoBitmap()
        val srcFile = File(context.cacheDir, "share_card_r16_dual_style_source.jpg")
        try {
            FileOutputStream(srcFile).use { out ->
                sourcePhoto.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }

            // 1. 直接验证两种风格均稳定产出 1080×1440 非空位图且底纸色调区分明显
            val warmCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = sourcePhoto,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = 1_767_139_200_000L,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            val darkroomCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = sourcePhoto,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = 1_767_139_200_000L,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.DARKROOM_VINYL,
                cardIndex = 1,
            )
            assertEquals(1080, warmCard.width)
            assertEquals(1440, warmCard.height)
            assertEquals(1080, darkroomCard.width)
            assertEquals(1440, darkroomCard.height)

            val warmBgPixel = warmCard.getPixel(16, 16)
            val darkBgPixel = darkroomCard.getPixel(16, 16)
            assertTrue("暖棉纸底色亮度应显著高于暗房黑胶", Color.red(warmBgPixel) > 220 && Color.red(darkBgPixel) < 55)
            warmCard.recycle()
            darkroomCard.recycle()

            // 2. 验证明信片编号格式化 NO.%02d
            assertEquals("NO.01", EditorialShareCardRenderer.formatPostcardIndexNumber(1))
            assertEquals("NO.01", EditorialShareCardRenderer.formatPostcardIndexNumber(0))
            assertEquals("NO.12", EditorialShareCardRenderer.formatPostcardIndexNumber(12))

            // 3. 验证 4-entry LRU 缓存按 style 与 cardIndex 精准隔离并命中复现
            val cachedWarm1 = EditorialShareCardRenderer.renderOrGetCachedShareCardBitmap(
                context = context,
                photoPath = srcFile.absolutePath,
                recordId = "r16_dual_card",
                title = "海风与汽笛",
                timestampMillis = 1_767_139_200_000L,
                location = "青岛 · 八大关",
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            val cachedDark1 = EditorialShareCardRenderer.renderOrGetCachedShareCardBitmap(
                context = context,
                photoPath = srcFile.absolutePath,
                recordId = "r16_dual_card",
                title = "海风与汽笛",
                timestampMillis = 1_767_139_200_000L,
                location = "青岛 · 八大关",
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.DARKROOM_VINYL,
                cardIndex = 1,
            )
            val cachedWarm1Again = EditorialShareCardRenderer.renderOrGetCachedShareCardBitmap(
                context = context,
                photoPath = srcFile.absolutePath,
                recordId = "r16_dual_card",
                title = "海风与汽笛",
                timestampMillis = 1_767_139_200_000L,
                location = "青岛 · 八大关",
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            val peekedDark1 = EditorialShareCardRenderer.peekCachedShareCardBitmap(
                recordId = "r16_dual_card",
                photoPath = srcFile.absolutePath,
                title = "海风与汽笛",
                location = "青岛 · 八大关",
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.DARKROOM_VINYL,
                cardIndex = 1,
            )
            val cachedWarm2 = EditorialShareCardRenderer.renderOrGetCachedShareCardBitmap(
                context = context,
                photoPath = srcFile.absolutePath,
                recordId = "r16_dual_card",
                title = "海风与汽笛",
                timestampMillis = 1_767_139_200_000L,
                location = "青岛 · 八大关",
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 2,
            )

            assertNotNull(cachedWarm1)
            assertNotNull(cachedDark1)
            assertNotNull(cachedWarm2)
            assertTrue("切换风格应生成不同实例", cachedWarm1 !== cachedDark1)
            assertTrue("二次切回暖棉纸应 0ms 复用同一缓存实例", cachedWarm1 === cachedWarm1Again)
            assertTrue("同步 peekCachedShareCardBitmap 应命中暗房黑胶缓存实例", cachedDark1 === peekedDark1)
            assertTrue("cardIndex 变化应独立键控缓存", cachedWarm1 !== cachedWarm2)
            assertEquals(3, EditorialShareCardRenderer.memoryCacheSize())
        } finally {
            if (!sourcePhoto.isRecycled) sourcePhoto.recycle()
            EditorialShareCardRenderer.clearMemoryCache()
        }
    }

    @Test
    fun renderDoubleSidedEditorialBitmapAdaptsLeicaFrameWhenStoryIsEmptyWithoutOverlap() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val sourcePhoto = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(42, 92, 138)) // 深海蓝照片便于区分暖棉纸底色
        }
        val ts = 1_767_139_200_000L

        val withStoryMetrics = EditorialShareCardRenderer.resolveDoubleSidedCardVerticalMetrics("傍晚的海风吹过防波堤。")
        val storylessMetrics = EditorialShareCardRenderer.resolveDoubleSidedCardVerticalMetrics("   ")
        val nullStoryMetrics = EditorialShareCardRenderer.resolveDoubleSidedCardVerticalMetrics(null)

        assertFalse(withStoryMetrics.isStoryless)
        assertTrue(storylessMetrics.isStoryless)
        assertTrue(nullStoryMetrics.isStoryless)
        assertEquals(908f, withStoryMetrics.cardBottomY, 0.01f)
        assertEquals(1120f, storylessMetrics.cardBottomY, 0.01f)
        assertEquals(1120f, nullStoryMetrics.cardBottomY, 0.01f)

        // 验证无故事「徕卡画幅」所有纵向区域严格递增且互不重叠、不裁切
        assertTrue(storylessMetrics.cardBottomY < storylessMetrics.exifBaselineY)
        assertTrue(storylessMetrics.exifBaselineY < storylessMetrics.dividerY)
        assertTrue(storylessMetrics.dividerY < storylessMetrics.eyebrowBaselineY)
        assertTrue(storylessMetrics.eyebrowBaselineY + 12f < storylessMetrics.footerRuleY)
        assertTrue(storylessMetrics.footerRuleY < storylessMetrics.cassetteStripTopY)
        assertTrue(storylessMetrics.cassetteStripTopY + 56f <= storylessMetrics.footerBaselineY)
        assertTrue(storylessMetrics.footerBaselineY < EditorialShareCardRenderer.SHARE_CARD_3X4_HEIGHT_PX)

        try {
            val storyCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = sourcePhoto,
                story = "傍晚的海风吹过防波堤。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            val storylessCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = sourcePhoto,
                story = null,
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            assertEquals(1080, storyCard.width)
            assertEquals(1440, storyCard.height)
            assertEquals(1080, storylessCard.width)
            assertEquals(1440, storylessCard.height)

            // 在 y = 1020px 处：有故事版式已处于底部纸面编辑区（高红暖纸），无故事版式仍处于深蓝照片画幅内
            val storyPixel = storyCard.getPixel(540, 1020)
            val storylessPixel = storylessCard.getPixel(540, 1020)
            assertTrue(
                "无故事徕卡画幅在 y=1020 处应仍为照片区域（蓝色通道显著高于红色通道）",
                Color.blue(storylessPixel) > Color.red(storylessPixel) + 40,
            )
            assertTrue(
                "有故事版式在 y=1020 处应为暖棉纸编辑区（红色通道高于蓝色通道）",
                Color.red(storyPixel) >= Color.blue(storyPixel),
            )
            storyCard.recycle()
            storylessCard.recycle()
        } finally {
            if (!sourcePhoto.isRecycled) sourcePhoto.recycle()
        }
    }

    @Test
    fun renderDoubleSidedEditorialBitmapRendersDarkroomExifBadgeOnlyWhenOpticalExifPresent() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val sourcePhoto = createSamplePhotoBitmap()
        val ts = 1_767_139_200_000L

        val validExif = PhotoExifSnapshot(
            focalLengthMm = "35mm",
            aperture = "f/1.8",
            shutterSpeed = "1/250s",
            iso = "ISO 100",
        )
        assertEquals(
            "35mm · f/1.8 · 1/250s · ISO 100",
            EditorialShareCardRenderer.formatDarkroomExifBadge(validExif),
        )
        assertNull(
            "无光学参数仅分辨率时应优雅省略 EXIF 微标",
            EditorialShareCardRenderer.formatDarkroomExifBadge(PhotoExifSnapshot(resolution = "3024 × 4032")),
        )
        assertNull(
            "未传入 EXIF 时应优雅省略微标",
            EditorialShareCardRenderer.formatDarkroomExifBadge(null),
        )

        try {
            val darkWithExif = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = sourcePhoto,
                story = "傍晚的海风吹过防波堤。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                exifSnapshot = validExif,
                style = ShareCardStyle.DARKROOM_VINYL,
                cardIndex = 1,
            )
            val darkWithoutExif = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = sourcePhoto,
                story = "傍晚的海风吹过防波堤。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                exifSnapshot = null,
                style = ShareCardStyle.DARKROOM_VINYL,
                cardIndex = 1,
            )

            // 检查照片底边（908）与分割线（958）之间的居中区域：有 EXIF 时应绘制暖香槟金文字像素
            var warmGoldPixelDeltaCount = 0
            for (y in 922..950) {
                for (x in 300..780) {
                    val pWith = darkWithExif.getPixel(x, y)
                    val pWithout = darkWithoutExif.getPixel(x, y)
                    if (Color.red(pWith) - Color.red(pWithout) > 25) {
                        warmGoldPixelDeltaCount++
                    }
                }
            }
            assertTrue(
                "暗房黑胶模式传入真实 EXIF 时应在照片底边与分割线之间绘制暖香槟金微标像素（实际差异像素=$warmGoldPixelDeltaCount）",
                warmGoldPixelDeltaCount > 60,
            )
            darkWithExif.recycle()
            darkWithoutExif.recycle()
        } finally {
            if (!sourcePhoto.isRecycled) sourcePhoto.recycle()
        }
    }

    @Test
    fun renderDoubleSidedEditorialBitmapRendersMiniaturePbrCassetteStripForVoicedCardsAndPreservesVoicelessFooter() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val sourcePhoto = createSamplePhotoBitmap()
        val ts = 1_767_139_200_000L

        assertEquals("00:14", EditorialShareCardRenderer.formatMiniCassetteDuration(14_000L))
        assertEquals("留声", EditorialShareCardRenderer.formatMiniCassetteDuration(0L))

        try {
            val warmVoiced = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = sourcePhoto,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            val warmVoiceless = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = sourcePhoto,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = false,
                voiceDurationMs = 0L,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )

            // 在底栏左侧磁带条区域（x=80..420, y=1304..1352）：
            // 有语音卡绘制深色哑光黑 PBR 磁带机身（低亮度像素占比高），无语音卡保留亮暖棉纸底色 + 紧凑摄影志文字
            var darkCassettePixels = 0
            var amberLedPixels = 0
            for (y in 1304..1352) {
                for (x in 80..420) {
                    val pVoiced = warmVoiced.getPixel(x, y)
                    val pVoiceless = warmVoiceless.getPixel(x, y)
                    val rV = Color.red(pVoiced)
                    val gV = Color.green(pVoiced)
                    val bV = Color.blue(pVoiced)
                    if (Color.red(pVoiceless) - rV > 120) {
                        darkCassettePixels++
                    }
                    if (x in 86..108 && rV > 175 && gV in 120..215 && rV - bV > 70) {
                        amberLedPixels++
                    }
                }
            }
            assertTrue(
                "暖棉纸有语音晒图卡底部左侧须绘制微缩哑光黑 PBR 磁带条机身（实际深色差异像素=$darkCassettePixels）",
                darkCassettePixels > 5_000,
            )
            assertTrue(
                "微缩 PBR 磁带条左侧须包含暖琥珀微光点像素（实际琥珀像素=$amberLedPixels）",
                amberLedPixels >= 10,
            )

            warmVoiced.recycle()
            warmVoiceless.recycle()
        } finally {
            if (!sourcePhoto.isRecycled) sourcePhoto.recycle()
        }
    }
}
