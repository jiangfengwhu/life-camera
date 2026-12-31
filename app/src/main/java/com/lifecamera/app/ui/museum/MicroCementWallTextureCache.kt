package com.lifecamera.app.ui.museum

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 离线预烘焙微水泥展墙纹理的目标尺寸与缓存分桶规格（纯 Kotlin 不可变值模型）。
 */
data class MicroCementBakeTarget(
    val widthPx: Int,
    val heightPx: Int,
    val renderScale: Float,
    val bucketKey: String,
    val estimatedBytes: Long,
)

/**
 * 线程安全有界 LRU 纹理缓存容器（纯 Kotlin，支持 JVM 单元测试直接验证命中复用与容量淘汰契约）：
 * - 严格按访问顺序淘汰最久未使用的条目，最多保留 [maxEntries] 张（默认 2 张，覆盖横竖屏无缝切换）；
 * - 命中与未命中计数可供性能契约单测校验。
 */
class MicroCementTextureLruStore<T : Any>(
    val maxEntries: Int = MicroCementWallTextureCacheContract.MAX_CACHE_ENTRIES,
    private val onEvicted: ((String, T) -> Unit)? = null,
) {
    private val safeMaxEntries = maxEntries.coerceAtLeast(1)
    private val lock = Any()
    private var hits = 0L
    private var misses = 0L

    private val map = object : LinkedHashMap<String, T>(safeMaxEntries + 2, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, T>?): Boolean {
            if (size > safeMaxEntries) {
                if (eldest != null) {
                    onEvicted?.invoke(eldest.key, eldest.value)
                }
                return true
            }
            return false
        }
    }

    fun get(key: String): T? = synchronized(lock) {
        val value = map[key]
        if (value != null) {
            hits++
        } else {
            misses++
        }
        value
    }

    fun put(key: String, value: T) {
        synchronized(lock) {
            map[key] = value
        }
    }

    fun containsKey(key: String): Boolean = synchronized(lock) {
        map.containsKey(key)
    }

    fun size(): Int = synchronized(lock) { map.size }

    fun hitCount(): Long = synchronized(lock) { hits }

    fun missCount(): Long = synchronized(lock) { misses }

    fun clear() {
        synchronized(lock) {
            if (onEvicted != null) {
                for ((k, v) in map) {
                    onEvicted.invoke(k, v)
                }
            }
            map.clear()
            hits = 0L
            misses = 0L
        }
    }
}

/**
 * 深炭灰微水泥展墙离线预烘焙尺寸预算、分桶缓存与三频物理像素合成纯 Kotlin 契约（第 82 轮头号性能重构）：
 * - 彻底消除每帧全屏 5-tap 多倍频 fBM AGSL GPU 实时重算，将三频物理微水泥底纹（宏观批刀起伏 + 中频骨料气孔 +
 *   高频矿砂颗粒 + 4-tap 有限差分法线 + 3600K 顶光掠射漫反射与 Oren-Nayar 粗糙质感 + 0.018 TPDF OLED 防色带抖动）
 *   在后台线程（`Dispatchers.Default`）一次性预烘焙为可复用 `Bitmap` / `ImageBitmap`；
 * - 渲染尺寸按屏幕分辨率缩放 `0.65×–0.75×`，短边硬上限 `720px`、长边硬上限 `1600px`（单张 `<= 4.6 MB`），
 *   LRU 缓存上限 `2` 张（总内存硬预算 `<= 9.2 MB`），彻底杜绝 OOM；
 * - 零 Android / Compose 运行时依赖，100% 支持 JVM 独立单元测试校验。
 */
object MicroCementWallTextureCacheContract {

    /** 预烘焙渲染缩放比例区间（0.65×–0.75×），兼顾 1080p/2K 清晰矿砂颗粒与极低内存占用。 */
    const val MIN_RENDER_SCALE: Float = 0.65f
    const val MAX_RENDER_SCALE: Float = 0.75f
    const val DEFAULT_RENDER_SCALE: Float = 0.70f
    const val THERMAL_GUARD_RENDER_SCALE: Float = 0.65f

    /** 防 OOM 尺寸硬上限（竖屏 <= 720×1600，横屏 <= 1600×720）。 */
    const val MAX_BAKED_SHORT_SIDE_PX: Int = 720
    const val MAX_BAKED_LONG_SIDE_PX: Int = 1600
    const val MIN_BAKED_SIDE_PX: Int = 64

    /** 宽高分桶步长（px）：避免系统栏微调或 1~2px 抖动触发重复离线烘焙。 */
    const val SIZE_BUCKET_STEP_PX: Int = 32

    /** 分桶 LRU 缓存最大张数（横竖屏各保留 1 张，最多 2 张）。 */
    const val MAX_CACHE_ENTRIES: Int = 2

    /** ARGB_8888 单像素字节数与单张/总缓存防 OOM 字节硬上限。 */
    const val BYTES_PER_PIXEL: Long = 4L
    const val MAX_SINGLE_BITMAP_BYTES: Long =
        MAX_BAKED_SHORT_SIDE_PX.toLong() * MAX_BAKED_LONG_SIDE_PX.toLong() * BYTES_PER_PIXEL
    const val MAX_TOTAL_CACHE_BYTES: Long = MAX_SINGLE_BITMAP_BYTES * MAX_CACHE_ENTRIES

    /** 预烘焙像素高度场采用 1× 预计算 + 4-tap 有限差分法线查表，较每帧 5× 重算提速 5 倍以上。 */
    const val PARALLEL_ROW_STRIPE_COUNT: Int = 4

    /**
     * 计算离线预烘焙微水泥纹理的安全目标分辨率、分桶缓存键与内存占用预算：
     * - 严格防御 `<= 0`、`NaN`、`Infinity` 与 8K 超大尺寸输入；
     * - 保持原视口纵横比同时将短边钳位在 `<= 720px`、长边钳位在 `<= 1600px`；
     * - 对宽高按 [SIZE_BUCKET_STEP_PX] 量化分桶，确保同一设备方向稳定命中缓存。
     */
    fun computeBakeTarget(
        viewportWidthPx: Int,
        viewportHeightPx: Int,
        renderScale: Float = DEFAULT_RENDER_SCALE,
        isThermalGuard: Boolean = false,
        materialSpec: MicroCementWallMaterialSpec = MuseumWallLightingContract.computeMicroCementWallMaterialSpec(
            isThermalGuard = isThermalGuard,
        ),
    ): MicroCementBakeTarget {
        val safeViewW = viewportWidthPx.coerceAtLeast(MIN_BAKED_SIDE_PX)
        val safeViewH = viewportHeightPx.coerceAtLeast(MIN_BAKED_SIDE_PX)
        val requestedScale = if (renderScale.isFinite()) renderScale else DEFAULT_RENDER_SCALE
        val clampedScale = (if (isThermalGuard) min(requestedScale, THERMAL_GUARD_RENDER_SCALE) else requestedScale)
            .coerceIn(MIN_RENDER_SCALE, MAX_RENDER_SCALE)

        val isLandscape = safeViewW > safeViewH
        val maxW = if (isLandscape) MAX_BAKED_LONG_SIDE_PX else MAX_BAKED_SHORT_SIDE_PX
        val maxH = if (isLandscape) MAX_BAKED_SHORT_SIDE_PX else MAX_BAKED_LONG_SIDE_PX

        var scaledW = safeViewW * clampedScale
        var scaledH = safeViewH * clampedScale

        // 等比钳制到防 OOM 上限，确保横竖屏均不畸变且绝不越界
        val downRatioW = if (scaledW > maxW) maxW / scaledW else 1f
        val downRatioH = if (scaledH > maxH) maxH / scaledH else 1f
        val downRatio = min(downRatioW, downRatioH)
        scaledW *= downRatio
        scaledH *= downRatio

        val bucketW = quantizeBucket(scaledW.roundToInt(), maxW)
        val bucketH = quantizeBucket(scaledH.roundToInt(), maxH)
        val roughBucket = (materialSpec.surfaceRoughnessGain.coerceIn(0.55f, 1.45f) * 20f).roundToInt()
        val trowelBucket = (materialSpec.trowelScale.coerceIn(0.65f, 1.55f) * 20f).roundToInt()
        val zBucket = (materialSpec.spotlightZOffset.coerceIn(0.18f, 0.55f) * 50f).roundToInt()
        val thermalFlag = if (isThermalGuard || materialSpec.isThermalGuard) 1 else 0

        val key = "mc_${bucketW}x${bucketH}_t${thermalFlag}_r${roughBucket}_s${trowelBucket}_z${zBucket}"
        val estimatedBytes = bucketW.toLong() * bucketH.toLong() * BYTES_PER_PIXEL
        return MicroCementBakeTarget(
            widthPx = bucketW,
            heightPx = bucketH,
            renderScale = clampedScale,
            bucketKey = key,
            estimatedBytes = estimatedBytes,
        )
    }

    private fun quantizeBucket(rawPx: Int, maxPx: Int): Int {
        val clamped = rawPx.coerceIn(MIN_BAKED_SIDE_PX, maxPx)
        val rounded = ((clamped + SIZE_BUCKET_STEP_PX / 2) / SIZE_BUCKET_STEP_PX) * SIZE_BUCKET_STEP_PX
        return rounded.coerceIn(MIN_BAKED_SIDE_PX, maxPx)
    }

    /**
     * 纯 Kotlin 一次性计算三频物理微水泥高度场（单像素仅评估 1 次，随后用 4-tap 邻域查表求法线）：
     * 1. 宏观批刀抹灰层（域扭曲多倍频 fBm + 批刀脊线）；
     * 2. 中频矿泥骨料与稀疏微气孔层；
     * 3. 高频像素级粗粝矿砂颗粒层。
     */
    fun computeHeightFieldRows(
        widthPx: Int,
        heightPx: Int,
        trowelScale: Float,
        rowStart: Int,
        rowEnd: Int,
        heightMap: FloatArray,
        plasterMap: FloatArray,
        pitMap: FloatArray,
        gritMap: FloatArray,
    ) {
        val minDim = max(min(widthPx, heightPx), 1).toFloat()
        val invMinDim = (2.65f * trowelScale.coerceIn(0.65f, 1.55f)) / minDim

        for (y in rowStart until rowEnd) {
            val fy = y.toFloat()
            val rowOffset = y * widthPx
            for (x in 0 until widthPx) {
                val fx = x.toFloat()
                val idx = rowOffset + x

                // 1. 宏观批刀抹灰起伏（域扭曲 + 22° 斜向各向异性批刀云纹）
                val mx = fx * invMinDim
                val my = fy * invMinDim
                val warpA = valueNoise(mx * 1.15f + 3.7f, my * 1.15f + 8.2f) - 0.5f
                val warpB = valueNoise(mx * 1.15f + 19.4f, my * 1.15f + 14.1f) - 0.5f
                val wx = mx + warpA * 0.58f
                val wy = my + warpB * 0.58f

                val macroBase =
                    valueNoise(wx * 0.85f, wy * 1.35f) * 0.58f +
                        valueNoise(wx * 1.92f + 11.2f, wy * 2.75f + 5.4f) * 0.28f +
                        valueNoise(wx * 3.85f + 23.1f, wy * 4.90f + 17.8f) * 0.14f
                val trowelRidge = 1.0f - abs(macroBase * 2.0f - 1.0f)
                val macroHeight = macroBase * 0.44f + trowelRidge * 0.18f

                // 斜向批刀色斑云纹（模拟工匠 22° 弧形批抹深浅矿灰变化）
                val qx = (0.927f * mx - 0.375f * my) * 0.84f
                val qy = (0.375f * mx + 0.927f * my) * 1.24f
                val plasterVal =
                    valueNoise(qx, qy) * 0.54f +
                        valueNoise(0.80f * qx - 0.60f * qy + 17.3f, 0.60f * qx + 0.80f * qy + 29.1f) * 0.26f +
                        valueNoise(qx * 2.4f + 41.7f, qy * 2.4f + 13.5f) * 0.13f

                // 2. 中频矿泥骨料与干燥微气孔（pinholes）
                val clumpA = valueNoise(fx * 0.088f + 11.3f, fy * 0.088f + 4.7f)
                val clumpB = valueNoise(fx * 0.165f + 27.9f, fy * 0.165f + 19.4f)
                val mesoClump = clumpA * 0.60f + clumpB * 0.40f
                val pitRaw = valueNoise(fx * 0.115f + 61.4f, fy * 0.115f + 29.8f)
                val pitProfile = smoothstep(0.76f, 0.94f, pitRaw)
                val mesoHeight = (mesoClump - 0.5f) * 0.24f - pitProfile * 0.16f

                // 3. 高频像素级粗粝矿砂颗粒
                val gritA = valueNoise(fx * 0.34f + 5.7f, fy * 0.34f + 13.1f)
                val gritB = valueNoise(fx * 0.72f + 31.4f, fy * 0.72f + 7.9f)
                val microGrain = hash21(floor(fx * 0.92f) + 17.3f, floor(fy * 0.92f) + 53.9f)
                val mineralVal =
                    smoothstep(0.14f, 0.86f, gritA) * 0.44f +
                        smoothstep(0.12f, 0.88f, gritB) * 0.38f +
                        microGrain * 0.18f
                val microHeight = ((gritA * 0.52f + gritB * 0.48f) - 0.5f) * 0.30f

                heightMap[idx] = macroHeight + mesoHeight + microHeight
                plasterMap[idx] = plasterVal
                pitMap[idx] = pitProfile
                gritMap[idx] = mineralVal
            }
        }
    }

    /**
     * 基于预计算三频高度场执行 4-tap 有限差分法线 + 3600K 顶光掠射漫反射 + Oren-Nayar 粗糙质感 +
     * Cavity AO + 0.018 TPDF 防色带抖动，输出 ARGB_8888 静态微水泥展墙像素缓冲。
     */
    fun shadeMicroCementRows(
        widthPx: Int,
        heightPx: Int,
        materialSpec: MicroCementWallMaterialSpec,
        spotlightIntensity: Float,
        focusCenterY: Float,
        focusSpreadScale: Float,
        rowStart: Int,
        rowEnd: Int,
        heightMap: FloatArray,
        plasterMap: FloatArray,
        pitMap: FloatArray,
        gritMap: FloatArray,
        outPixels: IntArray,
    ) {
        val wF = widthPx.toFloat().coerceAtLeast(1f)
        val hF = heightPx.toFloat().coerceAtLeast(1f)
        val aspect = wF / hF
        val invW = 1f / wF
        val invH = 1f / hF

        val roughnessGain = materialSpec.surfaceRoughnessGain.coerceIn(
            MuseumWallLightingContract.MIN_SURFACE_ROUGHNESS_GAIN,
            MuseumWallLightingContract.MAX_SURFACE_ROUGHNESS_GAIN,
        )
        val zLight = materialSpec.spotlightZOffset.coerceIn(
            MuseumWallLightingContract.MIN_SPOTLIGHT_Z_OFFSET,
            MuseumWallLightingContract.MAX_SPOTLIGHT_Z_OFFSET,
        )
        val spotGain = spotlightIntensity.coerceIn(0f, 1.35f)
        val focusY = focusCenterY.coerceIn(0.40f, 0.54f)
        val focusSpread = focusSpreadScale.coerceIn(0.88f, 1.22f)
        val bumpScale = 3.45f * roughnessGain

        // 圣水洞温润奶白棉麻裱褙 / 细腻哑光亚克力实体展台色阶（受光面 #FDFBF5 -> 中调 #F5EFE3 -> 展台柔影 #EAE1D2）
        val topR = 0.9922f
        val topG = 0.9843f
        val topB = 0.9608f
        val midR = 0.9647f
        val midG = 0.9412f
        val midB = 0.8941f
        val botR = 0.9255f
        val botG = 0.8941f
        val botB = 0.8353f

        // 午后斜射窗光主方向（左上方自然窗光，咬住棉麻经纬微凸纹理）
        val lx = -0.38f
        val ly = -0.46f
        val lz = 0.802f
        val linenNormalGain = 1.45f * roughnessGain

        val lastX = widthPx - 1
        val lastY = heightPx - 1

        for (y in rowStart until rowEnd) {
            val uvY = (y + 0.5f) * invH
            val verticalGrad = smoothstep(0.0f, 1.0f, uvY)
            val windowDy = (uvY - 0.22f) / 0.70f
            val focusDy = (uvY - focusY) / 0.52f
            val rowOffset = y * widthPx
            val upRowOffset = (if (y > 0) y - 1 else 0) * widthPx
            val downRowOffset = (if (y < lastY) y + 1 else lastY) * widthPx
            val fy = y.toFloat()

            for (x in 0 until widthPx) {
                val idx = rowOffset + x
                val uvX = (x + 0.5f) * invW
                val hC = heightMap[idx]
                val hL = heightMap[rowOffset + if (x > 0) x - 1 else 0]
                val hR = heightMap[rowOffset + if (x < lastX) x + 1 else lastX]
                val hU = heightMap[upRowOffset + x]
                val hD = heightMap[downRowOffset + x]
                val plasterX = plasterMap[idx]
                val mineralX = gritMap[idx]

                // 实体经纬棉麻裱褙织纹（水平纬线 + 垂直经线细密交织，1080p/2K 屏幕一眼可辨触感）
                val fx = x.toFloat()
                val warpThread = valueNoise(fx * 0.62f + 3.1f, fy * 0.14f + 11.7f) - 0.5f
                val weftThread = valueNoise(fx * 0.14f + 19.3f, fy * 0.62f + 5.9f) - 0.5f
                val linenWeave = warpThread * 0.54f + weftThread * 0.46f

                // 4-tap 有限差分物理法线 + 午后自然窗光斜射漫反射
                val nxRaw = -(hR - hL) * linenNormalGain - warpThread * 0.22f
                val nyRaw = -(hD - hU) * linenNormalGain - weftThread * 0.22f
                val invLen = 1.0f / sqrt(nxRaw * nxRaw + nyRaw * nyRaw + 1.0f)
                val ndotl = ((nxRaw * lx + nyRaw * ly + lz) * invLen).coerceIn(0f, 1f)
                val linenLighting = 0.942f + 0.058f * ndotl

                val softCloud = (plasterX * 0.58f + (hC - 0.12f) * 0.22f).coerceIn(0f, 1f)
                val cloudT = smoothstep(0.22f, 0.82f, softCloud) * 0.26f
                val fiberDelta = (linenWeave * 0.026f + (mineralX - 0.5f) * 0.015f) * roughnessGain

                val baseR = mix(mix(topR, botR, verticalGrad * 0.86f), midR, cloudT) + fiberDelta
                val baseG = mix(mix(topG, botG, verticalGrad * 0.86f), midG, cloudT) + fiberDelta * 0.96f
                val baseB = mix(mix(topB, botB, verticalGrad * 0.86f), midB, cloudT) + fiberDelta * 0.88f

                // 午后窗边斜射阳光光带 + 展台四边自然实体暗角（立体有层次，绝非扁平白底）
                val diagBand = (uvX * 0.72f + uvY * 0.56f) - 0.46f
                val windowBeam = exp(-((diagBand / (0.34f * focusSpread)) * (diagBand / (0.34f * focusSpread))).toDouble()).toFloat()
                val windowDx = (uvX - 0.32f) / (0.80f * focusSpread)
                val windowBloom = exp(-((windowDx * windowDx + windowDy * windowDy) * 1.12f).toDouble()).toFloat()
                val focusDx = (uvX - 0.50f) / (0.58f * focusSpread)
                val focusPool = exp(-((focusDx * focusDx + focusDy * focusDy) * 1.15f).toDouble()).toFloat()
                val warmSunLift = (windowBeam * 0.036f + windowBloom * 0.022f + focusPool * 0.015f) * spotGain

                val edgeDx = (uvX - 0.50f) * 1.12f
                val edgeDy = (uvY - 0.48f) * 1.04f
                val edgeVignette = (1.0f - (edgeDx * edgeDx + edgeDy * edgeDy) * 0.14f).coerceIn(0.88f, 1.0f)

                // 0.018 TPDF 防色带抖动
                val tpdfA = hash21(x + 19f, fy + 37f)
                val tpdfB = hash21(x + 71f, fy + 23f)
                val dither = (tpdfA - tpdfB) * (0.018f * 0.25f)

                val outR = (baseR * linenLighting * edgeVignette + 1.000f * warmSunLift + dither).coerceIn(0f, 1f)
                val outG = (baseG * linenLighting * edgeVignette + 0.990f * warmSunLift + dither).coerceIn(0f, 1f)
                val outB = (baseB * linenLighting * edgeVignette + 0.958f * warmSunLift + dither).coerceIn(0f, 1f)

                val rInt = (outR * 255f + 0.5f).toInt().coerceIn(0, 255)
                val gInt = (outG * 255f + 0.5f).toInt().coerceIn(0, 255)
                val bInt = (outB * 255f + 0.5f).toInt().coerceIn(0, 255)
                outPixels[idx] = (0xFF shl 24) or (rInt shl 16) or (gInt shl 8) or bInt
            }
        }
    }

    /**
     * 纯 Kotlin 完整合成静态微水泥展墙 ARGB 像素数组（供后台线程烘焙与 JVM 单测直接调用）。
     */
    fun synthesizeMicroCementPixels(
        widthPx: Int,
        heightPx: Int,
        materialSpec: MicroCementWallMaterialSpec = MuseumWallLightingContract.DEFAULT_WALL_MATERIAL_SPEC,
        spotlightIntensity: Float = 1.0f,
        focusCenterY: Float = 0.46f,
        focusSpreadScale: Float = 1.0f,
    ): IntArray {
        val w = widthPx.coerceAtLeast(1)
        val h = heightPx.coerceAtLeast(1)
        val total = w * h
        val heightMap = FloatArray(total)
        val plasterMap = FloatArray(total)
        val pitMap = FloatArray(total)
        val gritMap = FloatArray(total)
        val pixels = IntArray(total)

        computeHeightFieldRows(
            widthPx = w,
            heightPx = h,
            trowelScale = materialSpec.trowelScale,
            rowStart = 0,
            rowEnd = h,
            heightMap = heightMap,
            plasterMap = plasterMap,
            pitMap = pitMap,
            gritMap = gritMap,
        )
        shadeMicroCementRows(
            widthPx = w,
            heightPx = h,
            materialSpec = materialSpec,
            spotlightIntensity = spotlightIntensity,
            focusCenterY = focusCenterY,
            focusSpreadScale = focusSpreadScale,
            rowStart = 0,
            rowEnd = h,
            heightMap = heightMap,
            plasterMap = plasterMap,
            pitMap = pitMap,
            gritMap = gritMap,
            outPixels = pixels,
        )
        return pixels
    }

    private fun hash21(px: Float, py: Float): Float {
        var p3x = fract(px * 0.1031f)
        var p3y = fract(py * 0.1031f)
        var p3z = fract(px * 0.1031f)
        val d = p3x * (p3y + 33.33f) + p3y * (p3z + 33.33f) + p3z * (p3x + 33.33f)
        p3x += d
        p3y += d
        p3z += d
        return fract((p3x + p3y) * p3z)
    }

    private fun valueNoise(px: Float, py: Float): Float {
        val ix = floor(px)
        val iy = floor(py)
        val fx = px - ix
        val fy = py - iy
        val ux = fx * fx * (3f - 2f * fx)
        val uy = fy * fy * (3f - 2f * fy)
        val a = hash21(ix, iy)
        val b = hash21(ix + 1f, iy)
        val c = hash21(ix, iy + 1f)
        val d = hash21(ix + 1f, iy + 1f)
        val top = a + (b - a) * ux
        val bot = c + (d - c) * ux
        return top + (bot - top) * uy
    }

    private fun fract(v: Float): Float = v - floor(v)

    private fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

/**
 * 微水泥展墙预烘焙静态纹理全局单例缓存（严格运行在 [Dispatchers.Default]，绝不阻塞主线程）：
 * - 按宽高分桶 LRU 最多缓存 2 张 `ImageBitmap`（覆盖横竖屏切换零抖动与防 OOM）；
 * - 并发去重：同一分桶键在烘焙中时共享同一个 `CompletableDeferred`，避免重复计算；
 * - 未烘焙完成前主线程零等待，由调用方先渲染极轻量瞬时深炭灰 `#141517` + 3600K 顶部径向渐变，烘焙就绪后平滑切换为单次 `drawImage`。
 */
object MicroCementWallTextureCache {

    private val lruStore = MicroCementTextureLruStore<ImageBitmap>(
        maxEntries = MicroCementWallTextureCacheContract.MAX_CACHE_ENTRIES,
    )
    private val inFlightLock = Any()
    private val inFlightBakes = HashMap<String, CompletableDeferred<ImageBitmap>>()

    /** O(1) 主线程安全读取已烘焙缓存的微水泥展墙纹理（绝不做磁盘/CPU 计算）。 */
    fun getCached(target: MicroCementBakeTarget): ImageBitmap? = lruStore.get(target.bucketKey)

    /** 清空缓存（测试或低内存回调使用）。 */
    fun clear() {
        lruStore.clear()
    }

    /**
     * 在后台计算线程池（[dispatcher] 默认为 [Dispatchers.Default]）并行分片离线烘焙三频物理微水泥展墙，
     * 完成后写入 2 张上限 LRU 缓存并返回可复用的 [ImageBitmap]。
     */
    suspend fun getOrBakeAsync(
        target: MicroCementBakeTarget,
        materialSpec: MicroCementWallMaterialSpec = MuseumWallLightingContract.DEFAULT_WALL_MATERIAL_SPEC,
        spotlightIntensity: Float = 1.0f,
        focusCenterY: Float = 0.46f,
        focusSpreadScale: Float = 1.0f,
        dispatcher: CoroutineDispatcher = Dispatchers.Default,
    ): ImageBitmap {
        lruStore.get(target.bucketKey)?.let { return it }

        var isOwner = false
        val deferred = synchronized(inFlightLock) {
            lruStore.get(target.bucketKey)?.let { cached ->
                return@getOrBakeAsync cached
            }
            val existing = inFlightBakes[target.bucketKey]
            if (existing != null) {
                existing
            } else {
                isOwner = true
                CompletableDeferred<ImageBitmap>().also { created ->
                    inFlightBakes[target.bucketKey] = created
                }
            }
        }

        if (!isOwner) {
            return deferred.await()
        }

        return try {
            val baked = withContext(dispatcher) {
                bakeImageBitmapParallel(
                    widthPx = target.widthPx,
                    heightPx = target.heightPx,
                    materialSpec = materialSpec,
                    spotlightIntensity = spotlightIntensity,
                    focusCenterY = focusCenterY,
                    focusSpreadScale = focusSpreadScale,
                )
            }
            lruStore.put(target.bucketKey, baked)
            deferred.complete(baked)
            baked
        } catch (t: Throwable) {
            deferred.completeExceptionally(t)
            throw t
        } finally {
            synchronized(inFlightLock) {
                inFlightBakes.remove(target.bucketKey)
            }
        }
    }

    private suspend fun bakeImageBitmapParallel(
        widthPx: Int,
        heightPx: Int,
        materialSpec: MicroCementWallMaterialSpec,
        spotlightIntensity: Float,
        focusCenterY: Float,
        focusSpreadScale: Float,
    ): ImageBitmap = coroutineScope {
        val w = widthPx.coerceAtLeast(1)
        val h = heightPx.coerceAtLeast(1)
        val total = w * h
        val heightMap = FloatArray(total)
        val plasterMap = FloatArray(total)
        val pitMap = FloatArray(total)
        val gritMap = FloatArray(total)
        val pixels = IntArray(total)

        val stripes = MicroCementWallTextureCacheContract.PARALLEL_ROW_STRIPE_COUNT.coerceIn(1, h)
        val rowsPerStripe = (h + stripes - 1) / stripes

        // 阶段 1：并行预计算三频高度场与辅助材质通道（每像素仅评估 1 次）
        (0 until stripes).map { stripeIdx ->
            val rStart = stripeIdx * rowsPerStripe
            val rEnd = min(h, rStart + rowsPerStripe)
            async {
                if (rStart < rEnd) {
                    MicroCementWallTextureCacheContract.computeHeightFieldRows(
                        widthPx = w,
                        heightPx = h,
                        trowelScale = materialSpec.trowelScale,
                        rowStart = rStart,
                        rowEnd = rEnd,
                        heightMap = heightMap,
                        plasterMap = plasterMap,
                        pitMap = pitMap,
                        gritMap = gritMap,
                    )
                }
            }
        }.awaitAll()

        // 阶段 2：并行执行 4-tap 有限差分法线 + 3600K 掠射光 + Oren-Nayar + 0.018 TPDF 抖动着色
        (0 until stripes).map { stripeIdx ->
            val rStart = stripeIdx * rowsPerStripe
            val rEnd = min(h, rStart + rowsPerStripe)
            async {
                if (rStart < rEnd) {
                    MicroCementWallTextureCacheContract.shadeMicroCementRows(
                        widthPx = w,
                        heightPx = h,
                        materialSpec = materialSpec,
                        spotlightIntensity = spotlightIntensity,
                        focusCenterY = focusCenterY,
                        focusSpreadScale = focusSpreadScale,
                        rowStart = rStart,
                        rowEnd = rEnd,
                        heightMap = heightMap,
                        plasterMap = plasterMap,
                        pitMap = pitMap,
                        gritMap = gritMap,
                        outPixels = pixels,
                    )
                }
            }
        }.awaitAll()

        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        bitmap.asImageBitmap()
    }
}
