package com.lifecamera.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 「像诉」Dither（有序抖动 / 半调点阵）风格光学镜头启动器图标完整性与视觉红线契约测试：
 *
 * 1. 验证 `AndroidManifest.xml` 与 `mipmap-anydpi-v26/ic_launcher*.xml` 完整配置了
 *    `<background>`、`<foreground>` 与 Android 13+ `<monochrome>` 主题单色图标；
 * 2. 验证 `mdpi` / `hdpi` / `xhdpi` / `xxhdpi` / `xxxhdpi` 五套分辨率下的 25 个 PNG 图标全部存在，
 *    且像素尺寸精确符合 Android Adaptive Icon（108dp）与传统图标（48dp）规范；
 * 3. 验证自适应前景层与单色层视觉主体严格位于 66dp 居中安全区内（r <= 33dp，外圈全透明），
 *    确保圆形 / 方圆 / 圆角矩形 / 水滴等任意桌面裁切绝不被切边；
 * 4. 验证背景层为亮暖奶白高明度质感（杜绝沉闷暗棕/黑坨），前景层具备亮色韩国 Chic 视觉点缀；
 * 5. 验证旧版深棕暗金矢量文件已彻底清理，且首页画廊 `MuseumGalleryScreen.kt` 严守 100% 零 Logo 红线。
 */
class LauncherIconContractTest {

    private val resRoot = File("src/main/res")

    private val densitySpecs = listOf(
        Triple("mdpi", 108, 48),
        Triple("hdpi", 162, 72),
        Triple("xhdpi", 216, 96),
        Triple("xxhdpi", 324, 144),
        Triple("xxxhdpi", 432, 192),
    )

    @Test
    fun manifestAndAdaptiveIconXmlsDeclareBackgroundForegroundAndMonochrome() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(
            "AndroidManifest.xml 必须配置 android:icon=\"@mipmap/ic_launcher\"",
            manifest.contains("""android:icon="@mipmap/ic_launcher""""),
        )
        assertTrue(
            "AndroidManifest.xml 必须配置 android:roundIcon=\"@mipmap/ic_launcher_round\"",
            manifest.contains("""android:roundIcon="@mipmap/ic_launcher_round""""),
        )

        for (fileName in listOf("ic_launcher.xml", "ic_launcher_round.xml")) {
            val xmlFile = File(resRoot, "mipmap-anydpi-v26/$fileName")
            assertTrue("必须存在 mipmap-anydpi-v26/$fileName", xmlFile.exists())
            val content = xmlFile.readText()
            assertTrue("$fileName 必须声明 <adaptive-icon>", content.contains("<adaptive-icon"))
            assertTrue(
                "$fileName 必须配置 <background android:drawable=\"@mipmap/ic_launcher_background\" />",
                content.contains("""<background android:drawable="@mipmap/ic_launcher_background" />"""),
            )
            assertTrue(
                "$fileName 必须配置 <foreground android:drawable=\"@mipmap/ic_launcher_foreground\" />",
                content.contains("""<foreground android:drawable="@mipmap/ic_launcher_foreground" />"""),
            )
            assertTrue(
                "$fileName 必须配置 Android 13+ <monochrome android:drawable=\"@mipmap/ic_launcher_monochrome\" />",
                content.contains("""<monochrome android:drawable="@mipmap/ic_launcher_monochrome" />"""),
            )
        }
    }

    @Test
    fun allFiveDensitiesProvideExactResolutionPngAssets() {
        val adaptiveNames = listOf(
            "ic_launcher_background.png",
            "ic_launcher_foreground.png",
            "ic_launcher_monochrome.png",
        )
        val legacyNames = listOf(
            "ic_launcher.png",
            "ic_launcher_round.png",
        )

        for ((density, adaptivePx, legacyPx) in densitySpecs) {
            val dir = File(resRoot, "mipmap-$density")
            assertTrue("必须存在目录 mipmap-$density", dir.isDirectory)

            for (name in adaptiveNames) {
                val file = File(dir, name)
                assertTrue("必须存在 mipmap-$density/$name", file.isFile && file.length() > 0L)
                val (w, h) = readPngDimensions(file)
                assertEquals("mipmap-$density/$name 宽度必须为 ${adaptivePx}px", adaptivePx, w)
                assertEquals("mipmap-$density/$name 高度必须为 ${adaptivePx}px", adaptivePx, h)
            }

            for (name in legacyNames) {
                val file = File(dir, name)
                assertTrue("必须存在 mipmap-$density/$name", file.isFile && file.length() > 0L)
                val (w, h) = readPngDimensions(file)
                assertEquals("mipmap-$density/$name 宽度必须为 ${legacyPx}px", legacyPx, w)
                assertEquals("mipmap-$density/$name 高度必须为 ${legacyPx}px", legacyPx, h)
            }
        }
    }

    @Test
    fun foregroundAndMonochromeRespect66dpSafeZoneWithoutEdgeClipping() {
        val xxxhdpiDir = File(resRoot, "mipmap-xxxhdpi")
        val canvasSize = 432.0
        val center = canvasSize / 2.0
        // 66dp 安全区半径 = 33dp；在 108dp (432px) 画布上为 132px
        val safeRadiusPx = (33.0 / 108.0) * canvasSize

        for (fileName in listOf("ic_launcher_foreground.png", "ic_launcher_monochrome.png")) {
            val img = decodeRgbaPng(File(xxxhdpiDir, fileName))
            var visiblePixels = 0
            var outsideSafeZonePixels = 0

            for (y in 0 until img.height) {
                for (x in 0 until img.width) {
                    val alpha = img.alpha(x, y)
                    if (alpha > 8) {
                        visiblePixels++
                        val dist = hypot((x + 0.5) - center, (y + 0.5) - center)
                        if (dist > safeRadiusPx) {
                            outsideSafeZonePixels++
                        }
                    }
                }
            }

            assertTrue("$fileName 必须包含有效点阵镜头像素", visiblePixels > 5_000)
            assertEquals(
                "$fileName 严禁超出 66dp 居中安全区（避免圆形/方圆裁切切边）",
                0,
                outsideSafeZonePixels,
            )
        }
    }

    @Test
    fun backgroundIsWarmBrightCreamAndForegroundIncludesKoreanChicAccents() {
        val xxxhdpiDir = File(resRoot, "mipmap-xxxhdpi")

        // 1. 背景必须为明亮暖奶白（平均亮度 > 235，且 R >= G >= B 呈现暖奶白调，绝非暗棕黑坨）
        val bg = decodeRgbaPng(File(xxxhdpiDir, "ic_launcher_background.png"))
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        val total = bg.width.toLong() * bg.height.toLong()
        for (y in 0 until bg.height) {
            for (x in 0 until bg.width) {
                sumR += bg.red(x, y)
                sumG += bg.green(x, y)
                sumB += bg.blue(x, y)
            }
        }
        val avgR = sumR.toDouble() / total
        val avgG = sumG.toDouble() / total
        val avgB = sumB.toDouble() / total
        val avgLuma = 0.299 * avgR + 0.587 * avgG + 0.114 * avgB

        assertTrue("背景平均亮度应保持亮奶白 (> 235)，实测: $avgLuma", avgLuma > 235.0)
        assertTrue("背景应呈暖奶油色相 (R >= G >= B)，实测: R=$avgR, G=$avgG, B=$avgB", avgR >= avgG && avgG >= avgB)

        // 2. 前景应包含克制的韩国流行亮色点缀（克莱因蓝镀膜 + 珊瑚橘景深标点 + 奶油黄高光）
        val fg = decodeRgbaPng(File(xxxhdpiDir, "ic_launcher_foreground.png"))
        var kleinBluePixels = 0
        var coralPixels = 0
        var butterYellowPixels = 0

        for (y in 0 until fg.height) {
            for (x in 0 until fg.width) {
                if (fg.alpha(x, y) < 180) continue
                val r = fg.red(x, y)
                val g = fg.green(x, y)
                val b = fg.blue(x, y)
                if (b > 190 && b - r > 80) kleinBluePixels++
                if (r > 210 && g in 95..170 && b in 80..145) coralPixels++
                if (r > 220 && g > 190 && b < 150) butterYellowPixels++
            }
        }

        assertTrue("前景镜片镀膜必须包含晴空克莱因蓝点阵点缀，实测像素: $kleinBluePixels", kleinBluePixels > 200)
        assertTrue("前景景深环必须包含柔珊瑚橘标点点缀，实测像素: $coralPixels", coralPixels > 40)
        assertTrue("前景镜片高光必须包含奶油黄镀膜高光，实测像素: $butterYellowPixels", butterYellowPixels > 40)
    }

    @Test
    fun legacyDarkBrownVectorsAreRemovedAndHomeGalleryRemainsZeroLogo() {
        assertFalse(
            "旧版深棕暗金 drawable/ic_launcher_background.xml 应已彻底移除",
            File(resRoot, "drawable/ic_launcher_background.xml").exists(),
        )
        assertFalse(
            "旧版深棕暗金 drawable/ic_launcher_foreground.xml 应已彻底移除",
            File(resRoot, "drawable/ic_launcher_foreground.xml").exists(),
        )

        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        assertFalse(
            "严守产品红线：首页画廊 MuseumGalleryScreen.kt 绝对禁止引用 ic_launcher 展示 Logo",
            gallerySrc.contains("ic_launcher"),
        )
    }

    // -------------------------------------------------------------------------
    // 轻量纯 Kotlin PNG 解码辅助（兼容 Android Unit Test classpath，无需 javax.imageio）
    // -------------------------------------------------------------------------

    private class RgbaImage(
        val width: Int,
        val height: Int,
        private val rgba: ByteArray,
    ) {
        private fun idx(x: Int, y: Int): Int = (y * width + x) * 4
        fun red(x: Int, y: Int): Int = rgba[idx(x, y)].toInt() and 0xFF
        fun green(x: Int, y: Int): Int = rgba[idx(x, y) + 1].toInt() and 0xFF
        fun blue(x: Int, y: Int): Int = rgba[idx(x, y) + 2].toInt() and 0xFF
        fun alpha(x: Int, y: Int): Int = rgba[idx(x, y) + 3].toInt() and 0xFF
    }

    private fun readPngDimensions(file: File): Pair<Int, Int> {
        val bytes = file.readBytes()
        require(bytes.size >= 24 && isPngSignature(bytes)) { "无效的 PNG 文件: ${file.path}" }
        val buf = ByteBuffer.wrap(bytes)
        val width = buf.getInt(16)
        val height = buf.getInt(20)
        return width to height
    }

    private fun decodeRgbaPng(file: File): RgbaImage {
        val bytes = file.readBytes()
        require(bytes.size >= 24 && isPngSignature(bytes)) { "无效的 PNG 文件: ${file.path}" }
        val buf = ByteBuffer.wrap(bytes)
        var offset = 8
        var width = 0
        var height = 0
        var bitDepth = 0
        var colorType = 0
        val idat = ByteArrayOutputStream()

        while (offset + 12 <= bytes.size) {
            val length = buf.getInt(offset)
            val type = String(bytes, offset + 4, 4, Charsets.US_ASCII)
            val dataStart = offset + 8
            when (type) {
                "IHDR" -> {
                    width = buf.getInt(dataStart)
                    height = buf.getInt(dataStart + 4)
                    bitDepth = bytes[dataStart + 8].toInt() and 0xFF
                    colorType = bytes[dataStart + 9].toInt() and 0xFF
                }
                "IDAT" -> idat.write(bytes, dataStart, length)
                "IEND" -> break
            }
            offset = dataStart + length + 4
        }

        require(bitDepth == 8 && (colorType == 6 || colorType == 2)) {
            "仅支持 8-bit RGB/RGBA PNG: ${file.path} (bitDepth=$bitDepth, colorType=$colorType)"
        }
        val bpp = if (colorType == 6) 4 else 3
        val stride = width * bpp
        val raw = inflateBytes(idat.toByteArray())
        val rgba = ByteArray(width * height * 4)
        val prevRow = ByteArray(stride)
        val currRow = ByteArray(stride)

        var pos = 0
        for (y in 0 until height) {
            val filterType = raw[pos++].toInt() and 0xFF
            for (i in 0 until stride) {
                val xByte = raw[pos++].toInt() and 0xFF
                val a = if (i >= bpp) currRow[i - bpp].toInt() and 0xFF else 0
                val b = prevRow[i].toInt() and 0xFF
                val c = if (i >= bpp) prevRow[i - bpp].toInt() and 0xFF else 0
                val recon = when (filterType) {
                    0 -> xByte
                    1 -> (xByte + a) and 0xFF
                    2 -> (xByte + b) and 0xFF
                    3 -> (xByte + ((a + b) ushr 1)) and 0xFF
                    4 -> (xByte + paethPredictor(a, b, c)) and 0xFF
                    else -> error("未知 PNG 过滤类型: $filterType")
                }
                currRow[i] = recon.toByte()
            }
            val rowBase = y * width * 4
            for (x in 0 until width) {
                val src = x * bpp
                val dst = rowBase + x * 4
                rgba[dst] = currRow[src]
                rgba[dst + 1] = currRow[src + 1]
                rgba[dst + 2] = currRow[src + 2]
                rgba[dst + 3] = if (bpp == 4) currRow[src + 3] else 0xFF.toByte()
            }
            System.arraycopy(currRow, 0, prevRow, 0, stride)
        }
        return RgbaImage(width, height, rgba)
    }

    private fun isPngSignature(bytes: ByteArray): Boolean {
        val sig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        return sig.indices.all { bytes[it] == sig[it] }
    }

    private fun inflateBytes(compressed: ByteArray): ByteArray {
        val inflater = Inflater()
        inflater.setInput(compressed)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (!inflater.finished()) {
            val count = inflater.inflate(buffer)
            if (count == 0 && inflater.needsInput()) break
            out.write(buffer, 0, count)
        }
        inflater.end()
        return out.toByteArray()
    }

    private fun paethPredictor(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = abs(p - a)
        val pb = abs(p - b)
        val pc = abs(p - c)
        return when {
            pa <= pb && pa <= pc -> a
            pb <= pc -> b
            else -> c
        }
    }
}
