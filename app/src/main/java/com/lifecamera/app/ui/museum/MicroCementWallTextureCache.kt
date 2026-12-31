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

        // 暖奶油灰泥微水泥哑光基底色（#F2ECE2 ~ #FAF7F2 ~ #FFFDF9）与柔和自然天光
        val cornerR = 0.9451f
        val cornerG = 0.9216f
        val cornerB = 0.8824f
        val midR = 0.9647f
        val midG = 0.9451f
        val midB = 0.9059f
        val litR = 0.9922f
        val litG = 0.9804f
        val litB = 0.9569f

        val lampU = 0.50f
        val lampV = -0.06f
        val lightPosX = 0f
        val lightPosY = lampV - 0.14f
        val lightPosZ = zLight

        val lastX = widthPx - 1
        val lastY = heightPx - 1

        for (y in rowStart until rowEnd) {
            val uvY = (y + 0.5f) * invH
            val dy = max(uvY - lampV, 0.02f)
            val coneHalfW = max((0.26f + dy * 0.48f) * focusSpread, 0.05f)
            val widePenumbraW = max((0.42f + dy * 0.72f) * focusSpread, 0.08f)
            val verticalFalloff =
                smoothstep(-0.04f, 0.14f, uvY) * (1.0f - smoothstep(0.58f, 1.06f, uvY) * 0.65f)
            val focusDy = (uvY - focusY) / 0.40f
            val airDy = (uvY - 0.09f) * 1.45f
            val vigDy = (uvY - 0.46f) * 1.04f
            val yUp = if (y > 0) y - 1 else 0
            val yDown = if (y < lastY) y + 1 else lastY
            val rowOffset = y * widthPx
            val rowUp = yUp * widthPx
            val rowDown = yDown * widthPx
            val fy = y.toFloat()

            for (x in 0 until widthPx) {
                val idx = rowOffset + x
                val xL = if (x > 0) x - 1 else 0
                val xR = if (x < lastX) x + 1 else lastX

                // 4-tap 有限差分法线与局部拉普拉斯曲率
                val hC = heightMap[idx]
                val hL = heightMap[rowOffset + xL]
                val hR = heightMap[rowOffset + xR]
                val hU = heightMap[rowUp + x]
                val hD = heightMap[rowDown + x]

                val dhdx = (hR - hL) * 0.5f
                val dhdy = (hD - hU) * 0.5f
                val laplacian = hC - 0.25f * (hR + hL + hU + hD)

                val nxRaw = -dhdx * bumpScale
                val nyRaw = -dhdy * bumpScale
                val invNLen = 1f / sqrt(nxRaw * nxRaw + nyRaw * nyRaw + 1f)
                val nx = nxRaw * invNLen
                val ny = nyRaw * invNLen
                val nz = invNLen

                val plasterX = plasterMap[idx]
                val pitDepth = pitMap[idx]
                val mineralX = gritMap[idx]

                // 稀疏亮奶油石英微骨料点
                val quartzNoise = hash21(floor(x * 0.36f) + 41.2f, floor(fy * 0.36f) + 83.6f)
                val quartzSpeck = smoothstep(0.968f, 0.996f, quartzNoise)

                // 浅色奶油灰泥轻盈凹腔遮蔽（Cavity AO，绝不发脏发灰）与空间变化粗糙度（0.76..0.95）
                val grooveConcavity = (-laplacian * 9.0f).coerceIn(0f, 1f)
                val cavityAo = (1f - pitDepth * 0.065f - grooveConcavity * 0.075f - (1f - mineralX) * 0.032f)
                    .coerceIn(0.86f, 1f)
                val burnishedHigh = smoothstep(0.48f, 0.84f, plasterX) *
                    (1f - pitDepth) *
                    smoothstep(0.35f, 0.80f, mineralX)
                val roughness = (
                    mix(0.95f, 0.76f, burnishedHigh * 0.80f) +
                        pitDepth * 0.06f +
                        grooveConcavity * 0.06f
                    ).coerceIn(0.76f, 0.95f)

                // 暖奶油灰泥哑光基底色 + 手工批刀云纹 + 柔和矿砂质感 + 亮奶油微骨料
                val plasterMottle = (plasterX * 0.76f + (hC - 0.18f) * 0.46f).coerceIn(0f, 1f)
                val mottleT = smoothstep(0.18f, 0.84f, plasterMottle)
                val gritContrast = (mineralX - 0.5f) * (0.020f * roughnessGain)
                val pitShade = mix(1f, 0.972f, pitDepth)
                val qMix = quartzSpeck * 0.22f

                var albR = mix(mix(cornerR, litR, mottleT), midR, 0.26f) + gritContrast
                var albG = mix(mix(cornerG, litG, mottleT), midG, 0.26f) + gritContrast
                var albB = mix(mix(cornerB, litB, mottleT), midB, 0.26f) + gritContrast
                albR = mix(albR, 0.998f, qMix) * pitShade
                albG = mix(albG, 0.994f, qMix) * pitShade
                albB = mix(albB, 0.986f, qMix) * pitShade

                // 顶部柔和自然天光椭圆漫射 + 3D 掠射入射光向量 L
                val uvX = (x + 0.5f) * invW
                val dx = abs(uvX - lampU)
                val innerRatio = dx / coneHalfW
                val outerRatio = dx / widePenumbraW
                val innerWash = exp(-(innerRatio * innerRatio).toDouble()).toFloat()
                val outerWash = exp(-(outerRatio.toDouble().pow(1.75))).toFloat() * 0.52f
                val trackCone = ((innerWash * 0.72f + outerWash * 0.46f) * verticalFalloff).coerceIn(0f, 1f)

                val focusDx = (uvX - 0.50f) / (0.46f * focusSpread)
                val focusPool = exp(-((focusDx * focusDx + focusDy * focusDy) * 1.32f).toDouble()).toFloat()
                val airDx = (uvX - 0.50f) * 1.15f
                val topAirDiffusion = exp(-((airDx * airDx + airDy * airDy) * 2.05f).toDouble()).toFloat() * 0.20f

                val lVecX = lightPosX - (uvX - 0.5f) * aspect
                val lVecY = lightPosY - uvY
                val lVecZ = lightPosZ
                val invLLen = 1f / sqrt(lVecX * lVecX + lVecY * lVecY + lVecZ * lVecZ)
                val lx = lVecX * invLLen
                val ly = lVecY * invLLen
                val lz = lVecZ * invLLen

                // 视向量 V = (0, 0, 1)，半程向量 H = normalize(L + V)
                val hVecZ = lz + 1f
                val invHLen = 1f / sqrt(lx * lx + ly * ly + hVecZ * hVecZ)
                val hx = lx * invHLen
                val hy = ly * invHLen
                val hz = hVecZ * invHLen

                // Oren-Nayar 粗糙漫反射
                val sigma2 = roughness * roughness
                val onA = 1f - 0.5f * (sigma2 / (sigma2 + 0.33f))
                val onB = 0.45f * (sigma2 / (sigma2 + 0.09f))
                val nDotL = (nx * lx + ny * ly + nz * lz).coerceIn(0f, 1f)
                val nDotV = nz.coerceIn(0f, 1f)
                val nDotH = (nx * hx + ny * hy + nz * hz).coerceIn(0f, 1f)
                val flatNdotL = lz.coerceIn(0.05f, 1f)

                val onS = lz - nDotL * nDotV
                val onT = if (onS >= 0f) max(nDotL, nDotV) else 1f
                val orenNayar = nDotL * (onA + onB * onS / max(onT, 0.001f))

                // 柔和自然天光掠射颗粒立体感（暖白亮面 + 极轻暖灰微影）
                val grazingDelta = (nDotL - flatNdotL) / max(flatNdotL, 0.18f)
                val microLitCrest = grazingDelta.coerceIn(0f, 1.10f)
                val microSelfShadow = (-grazingDelta).coerceIn(0f, 1f)
                val grainShadowFactor = 1f - microSelfShadow * (0.10f * roughnessGain)

                // 批刀抹平高点极轻柔干性灰泥微光
                val specExp = mix(7f, 18f, (0.95f - roughness) / 0.19f)
                val dryMineralSheen =
                    max(nDotH, 0.0001f).toDouble().pow(specExp.toDouble()).toFloat() *
                        (0.008f + 0.014f * burnishedHigh) *
                        (1f - pitDepth * 0.65f) *
                        (0.65f + 0.35f * mineralX)

                val spotlightEnergy = ((trackCone * 0.68f + focusPool * 0.46f + topAirDiffusion) * spotGain)
                    .coerceIn(0f, 1.15f)

                val vigDx = (uvX - 0.50f) * 1.10f
                val vigLen = sqrt(vigDx * vigDx + vigDy * vigDy)
                val cornerVignette = 1f - smoothstep(0.52f, 1.26f, vigLen) * 0.048f
                val ambientTerm = 0.948f * cornerVignette * cavityAo
                val directDiffuse = spotlightEnergy * (0.036f + 0.062f * orenNayar) * cavityAo * grainShadowFactor
                val energyFactor = (ambientTerm + directDiffuse).coerceIn(0.88f, 1.03f)

                val grazingHighlight = spotlightEnergy * (
                    0.010f * orenNayar +
                        0.020f * microLitCrest * (0.55f + 0.45f * mineralX) +
                        dryMineralSheen
                    ) * cavityAo

                // 0.018 TPDF 防色带抖动
                val tpdfA = hash21(x + 19f, fy + 37f)
                val tpdfB = hash21(x + 71f, fy + 23f)
                val dither = (tpdfA - tpdfB) * (0.018f * 0.25f)

                val outR = (albR * energyFactor + 1.000f * grazingHighlight + dither).coerceIn(0f, 1f)
                val outG = (albG * energyFactor + 0.986f * grazingHighlight + dither).coerceIn(0f, 1f)
                val outB = (albB * energyFactor + 0.954f * grazingHighlight + dither).coerceIn(0f, 1f)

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
