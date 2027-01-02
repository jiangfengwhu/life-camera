package com.lifecamera.app

import java.io.File
import org.junit.Assert.assertTrue

/**
 * 纯 JVM/Kotlin WebP 像素与 Alpha 边缘校验工具（基于 TwelveMonkeys ImageIO WebP 解码器）。
 * 彻底消除单测对宿主机 Python / Pillow (`PIL`) 的依赖，确保本地与 CI 环境 100% 稳定执行。
 *
 * 注：Android 单元测试编译期 bootclasspath 为 `android.jar`（不含 `java.desktop`），
 * 而运行期在标准 JDK 21 JVM 上执行，因此通过反射调用 `javax.imageio.ImageIO` 与
 * `java.awt.image.BufferedImage` 批量读取 ARGB 像素数组。
 */
internal object PbrWebpAlphaVerifier {

    data class DecodedWebpImage(
        val width: Int,
        val height: Int,
        val argbPixels: IntArray,
    ) {
        fun alphaAt(x: Int, y: Int): Int {
            return (argbPixels[y * width + x] ushr 24) and 0xFF
        }
    }

    data class EdgeAlphaStats(
        val top: Int,
        val bottom: Int,
        val left: Int,
        val right: Int,
    ) {
        val maxAlpha: Int
            get() = maxOf(top, bottom, left, right)
    }

    private val imageIoReadMethod by lazy {
        Class.forName("javax.imageio.ImageIO").getMethod("read", File::class.java)
    }
    private val bufferedImageClass by lazy {
        Class.forName("java.awt.image.BufferedImage")
    }
    private val getWidthMethod by lazy {
        bufferedImageClass.getMethod("getWidth")
    }
    private val getHeightMethod by lazy {
        bufferedImageClass.getMethod("getHeight")
    }
    private val getRgbBulkMethod by lazy {
        bufferedImageClass.getMethod(
            "getRGB",
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            IntArray::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
        )
    }

    fun decodeWebp(file: File): DecodedWebpImage {
        assertTrue("Expected WebP asset to exist: ${file.absolutePath}", file.isFile)
        val bufferedImage = imageIoReadMethod.invoke(null, file)
            ?: error("Failed to decode WebP image via JVM ImageIO: ${file.absolutePath}")
        val width = getWidthMethod.invoke(bufferedImage) as Int
        val height = getHeightMethod.invoke(bufferedImage) as Int
        val pixels = IntArray(width * height)
        getRgbBulkMethod.invoke(bufferedImage, 0, 0, width, height, pixels, 0, width)
        return DecodedWebpImage(width = width, height = height, argbPixels = pixels)
    }

    fun measureOuterEdgeMaxAlpha(image: DecodedWebpImage, bandPx: Int = 4): EdgeAlphaStats {
        val w = image.width
        val h = image.height
        require(bandPx in 1..minOf(w, h)) {
            "bandPx ($bandPx) must be within 1..${minOf(w, h)} for image ${w}x$h"
        }

        var top = 0
        for (y in 0 until bandPx) {
            for (x in 0 until w) {
                val a = image.alphaAt(x, y)
                if (a > top) top = a
            }
        }

        var bottom = 0
        for (y in (h - bandPx) until h) {
            for (x in 0 until w) {
                val a = image.alphaAt(x, y)
                if (a > bottom) bottom = a
            }
        }

        var left = 0
        for (y in 0 until h) {
            for (x in 0 until bandPx) {
                val a = image.alphaAt(x, y)
                if (a > left) left = a
            }
        }

        var right = 0
        for (y in 0 until h) {
            for (x in (w - bandPx) until w) {
                val a = image.alphaAt(x, y)
                if (a > right) right = a
            }
        }

        return EdgeAlphaStats(top = top, bottom = bottom, left = left, right = right)
    }

    fun measureRegionMaxAlpha(
        image: DecodedWebpImage,
        xStart: Int,
        yStart: Int,
        xEndExclusive: Int,
        yEndExclusive: Int,
    ): Int {
        require(xStart in 0 until xEndExclusive && xEndExclusive <= image.width) {
            "Invalid x range [$xStart, $xEndExclusive) for width ${image.width}"
        }
        require(yStart in 0 until yEndExclusive && yEndExclusive <= image.height) {
            "Invalid y range [$yStart, $yEndExclusive) for height ${image.height}"
        }
        var maxAlpha = 0
        for (y in yStart until yEndExclusive) {
            for (x in xStart until xEndExclusive) {
                val a = image.alphaAt(x, y)
                if (a > maxAlpha) maxAlpha = a
            }
        }
        return maxAlpha
    }

    fun assertOuterEdgeZeroAlpha(
        drawableDir: File,
        assetNames: List<String>,
        bandPx: Int = 4,
        failureMessagePrefix: String,
    ) {
        val failures = mutableListOf<String>()
        assetNames.forEach { name ->
            val image = decodeWebp(File(drawableDir, name))
            val stats = measureOuterEdgeMaxAlpha(image, bandPx = bandPx)
            if (stats.maxAlpha != 0) {
                failures += "$name: T=${stats.top} B=${stats.bottom} L=${stats.left} R=${stats.right}"
            }
        }
        assertTrue(
            "$failureMessagePrefix: ${failures.joinToString("; ")}",
            failures.isEmpty(),
        )
    }
}
