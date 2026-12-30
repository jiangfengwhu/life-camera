package com.lifecamera.app.shaders

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import org.intellij.lang.annotations.Language
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 2D 离散光纤「像素针瀑布」入框显影原生 AGSL 着色器（Android 13+ API 33+）：
 * - **彻底根除越界拉伸缺陷**：采用安全边界采样 `samplePhotoSafe`，任何超出 `[0, 1]` 范围的采样坐标
 *   能量权重平滑归零，露出纯净深邃的 `#010102` 黑曜石负空间，绝无顶部边缘泥色拉丝竖条；
 * - **2D 离散光纤针束 + 三层视差深度（对标原片丝绸光流美学）**：
 *   - 远景微丝层（约 260 列）：极细暗丝慢速滑落，营造幽深景深；
 *   - 中景主针层（约 136 列）：高饱和真实原图 RGB 主光纤针错落倾泻；
 *   - 前景精锐光针层（约 68 列）：稀疏精锐高光细针快速掠过结晶前沿，针尖微提 `1.28×` 真实原图光能，绝不偏色；
 *   - 每根独立针束由 2D 网格单元 `(colId, cellRow)` 生成独立随机相位、针长、速度与亮度，
 *     横向采用超细高斯核 `exp(-dx * dx * sharpness)` 抗锯齿锐化，纵向采用非对称水滴/针尖包络；
 * - **柔和微曲流场 + 照片严格 1:1 原位光学结晶**：
 *   - 仅对光纤针束施加极克制有机丝绸流线微摆（振幅 `<= 0.012`，定格时平滑归零）；
 *   - 真实照片从始至终在精确原位 `fragCoord` 通过柔美波浪前沿 `revealWave(uv.x, p)` 零位移清晰结晶，
 *     针束与原图采用能量守恒 Screen 柔和融合防过曝发白；
 * - **三段丝绸物理节奏（总时长 `1350ms`）**：
 *   1. 启幕涌现（`0.00 -> 0.22`）：内窗平滑沉入 `#010102` 黑曜石，三层 2D 离散针束自顶沿轻盈涌现；
 *   2. 丝绸瀑布倾泻与原位结晶（`0.22 -> 0.78`）：柔美波浪前沿自上而下优雅扫过，真实原图原位结晶，针尾自然缩短变细；
 *   3. 精密定格收束（`0.78 -> 1.00`）：余留前景细丝以 `easeOutCubic` 温柔减速消融为 100% 锐利原图；
 * - **零开销首尾早退与生产红线**：`p <= 0.001` 与 `p >= 0.995` 严格直出原图；保留 `fragCoord` 越界透明守卫、
 *   零 `dFdx`/`dFdy`/`fwidth`、严格 Premultiplied Alpha 与 `0.018` TPDF 抖动（尾段归零）。
 */
object PhotoDissolveRebuildShader {

    /** 纯净像素针瀑布入框显影总时长（毫秒）。 */
    const val TOTAL_DURATION_MS: Int = 1350

    /** 第一段「启幕涌现」结束进度（`0.00 -> 0.22`，约 297ms）。 */
    const val STAGE1_END_PROGRESS: Float = 0.22f

    /** 第二段「丝绸瀑布倾泻与原位结晶」结束进度（`0.22 -> 0.78`，约 756ms）。 */
    const val STAGE2_END_PROGRESS: Float = 0.78f

    /** 起始静止态零开销直出阈值（小于等于此值时直出 1:1 锐利原图）。 */
    const val IDLE_START_THRESHOLD: Float = 0.001f

    /** 完成定格零开销直出阈值（大于等于此值时直出 1:1 锐利原图，零视觉残留）。 */
    const val COMPLETION_ZERO_THRESHOLD: Float = 0.995f

    /** OLED 暗部防色带三角形概率密度（TPDF）微抖动幅值。 */
    const val OLED_TPDF_DITHER_AMPLITUDE: Float = 0.018f

    /** 远景微丝层基准列数（高密度极细暗丝，慢速滑落）。 */
    const val FAR_STRATUM_COLUMNS: Float = 260f

    /** 中景主针层基准列数（高饱和真实原图 RGB 主光纤针）。 */
    const val MID_STRATUM_COLUMNS: Float = 136f

    /** 前景精锐光针层基准列数（稀疏精锐高光细针）。 */
    const val NEAR_STRATUM_COLUMNS: Float = 68f

    /** 前景精锐光针针尖真实原图光能微提倍率（绝不偏色）。 */
    const val NEAR_SPECULAR_TIP_BOOST: Float = 1.28f

    /** 柔和微曲丝绸流场最大允许振幅（严守 `<= 0.012`）。 */
    const val MAX_SILK_CURVATURE_AMPLITUDE: Float = 0.012f

    @Language("AGSL")
    const val SOURCE: String = """
        uniform shader uContent;
        uniform float2 uResolution;
        uniform float uTime;
        uniform float uProgress;

        float hash11(float p) {
            p = fract(p * 0.1031);
            p *= p + 33.33;
            p *= p + p;
            return fract(p);
        }

        float hash21(float2 p) {
            float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        // 严格安全边界采样：越界坐标直接归零（绝不 clamp 拉伸顶部像素），边界内缘平滑羽化
        float4 samplePhotoSafe(float2 uvCoord, float2 res) {
            if (uvCoord.x < 0.0 || uvCoord.x > 1.0 || uvCoord.y < 0.0 || uvCoord.y > 1.0) {
                return float4(0.0);
            }
            float edgeX = smoothstep(0.0, 0.008, uvCoord.x) * smoothstep(0.0, 0.008, 1.0 - uvCoord.x);
            float edgeY = smoothstep(0.0, 0.008, uvCoord.y) * smoothstep(0.0, 0.008, 1.0 - uvCoord.y);
            float edgeMask = edgeX * edgeY;
            float2 pxCoord = min(uvCoord * res, res - float2(1.0));
            half4 tex = uContent.eval(pxCoord);
            float a = clamp(float(tex.a), 0.0, 1.0);
            float3 rgb = clamp(float3(tex.rgb) / max(a, 0.0001), 0.0, 1.0);
            return float4(rgb, edgeMask * a);
        }

        // 能量守恒 Screen 柔和融合：保持光纤针束通透光能且严格防止过曝发白
        float3 screenBlend(float3 baseColor, float3 lightColor) {
            float3 b = clamp(baseColor, 0.0, 1.0);
            float3 l = clamp(lightColor, 0.0, 1.0);
            return float3(1.0) - (float3(1.0) - b) * (float3(1.0) - l);
        }

        // 柔美有机原位结晶波前沿：决定真实照片自上而下原位零位移浮现的位置
        float revealWave(float x, float p) {
            float emergeT = clamp(p / 0.22, 0.0, 1.0);
            float cascadeT = clamp((p - 0.22) / 0.56, 0.0, 1.0);
            float settleT = clamp((p - 0.78) / 0.22, 0.0, 1.0);
            float cascadeSmooth = cascadeT * cascadeT * (3.0 - 2.0 * cascadeT);
            float baseFront = -0.22 + emergeT * 0.27 + cascadeSmooth * 1.07 + settleT * 0.22;
            float waveUndulation = sin(x * 6.2831853 + p * 2.4) * 0.048
                + sin(x * 13.5 - p * 3.1 + 1.2) * 0.024
                + cos(x * 3.14159265) * 0.022;
            float waveDamp = 1.0 - smoothstep(0.78, 0.96, p);
            return baseFront + waveUndulation * waveDamp;
        }

        // 2D 离散微米级光纤针束层评估（独立 2D 网格单元、高斯抗锯齿锐化、非对称水滴针尖包络）
        float4 evalFilamentStratum(
            float2 silkUv,
            float2 res,
            float cols,
            float rows,
            float speed,
            float sharpness,
            float sparsity,
            float lengthScale,
            float layerGain,
            float tipBoost,
            float seed,
            float p,
            float t,
            float emergePhase,
            float crystalMask
        ) {
            float colX = silkUv.x * cols;
            float colId = floor(colX);
            float colSeed1 = hash11(colId * 1.13 + seed * 7.1);
            float colSeed2 = hash11(colId * 2.71 + seed * 13.7);

            // 微幅列内有机错位，打破机械栅格感；横向超细高斯核抗锯齿锐化
            float jitterX = (colSeed1 - 0.5) * 0.28;
            float dx = fract(colX) - 0.5 - jitterX;
            float hProfile = exp(-dx * dx * sharpness);

            // 2D 纵向独立滑落网格单元 (colId, cellRow)
            float colSpeed = speed * (0.78 + 0.44 * colSeed2);
            float fallTravel = p * colSpeed + t * (colSpeed * 0.24) + colSeed1 * 7.3;
            float rowY = silkUv.y * rows - fallTravel;
            float cellRow = floor(rowY);
            float localY = fract(rowY);

            float cellRandA = hash21(float2(colId, cellRow) + float2(seed * 13.7, seed * 7.3));
            float cellRandB = hash21(float2(colId, cellRow) + float2(seed * 29.1, seed * 19.4));
            float cellRandC = hash21(float2(colId, cellRow) + float2(seed * 41.3, seed * 5.9));

            // 针间保留干净黑曜石呼吸负空间
            float activeCell = smoothstep(sparsity, sparsity + 0.22, cellRandA);

            // 非对称水滴/针尖包络：针尖极速亮起，丝绸尾迹平滑指数衰减至 0（零单元边界硬截断）
            float tipPos = 0.72 + 0.24 * cellRandB;
            float needleLen = clamp((0.28 + 0.54 * cellRandC) * lengthScale, 0.08, 0.86);
            float distBehindTip = tipPos - localY;
            float headRise = smoothstep(-0.045, 0.0, distBehindTip);
            float tailExp = exp(-max(distBehindTip, 0.0) / max(needleLen * 0.34, 0.032));
            float tailCutoff = smoothstep(needleLen, needleLen * 0.58, distBehindTip);
            float vProfile = headRise * tailExp * tailCutoff;

            // 启幕涌现阶段针束自顶沿轻盈倾泻而下
            float emergeReach = mix(0.16, 1.38, emergePhase) + colSeed2 * 0.20;
            float emergeGate = smoothstep(emergeReach + 0.16, emergeReach - 0.10, silkUv.y);

            // 安全采样真实原图 RGB（带极微弱丝绸滞后，越界严格归零，绝不拉伸顶边）
            float sampleX = (colId + 0.5 + jitterX) / cols;
            float sampleLag = 0.032 * (1.0 - crystalMask);
            float4 photoSample = samplePhotoSafe(float2(sampleX, silkUv.y - sampleLag), res);

            // 针尖真实原图光能微提（严格基于原图自身 RGB，绝不偏色）
            float tipSpot = exp(-abs(distBehindTip) * 26.0);
            float specularScale = mix(1.0, tipBoost, tipSpot);
            float cellBright = (0.64 + 0.50 * cellRandA) * layerGain;
            float mask = clamp(hProfile * vProfile * activeCell * emergeGate * photoSample.a, 0.0, 1.0);
            float3 lightRgb = photoSample.rgb * (mask * cellBright * specularScale);
            return float4(lightRgb, mask);
        }

        half4 main(float2 fragCoord) {
            float p = clamp(uProgress, 0.0, 1.0);
            float2 res = max(uResolution, float2(1.0, 1.0));
            if (fragCoord.x < 0.0 || fragCoord.y < 0.0 || fragCoord.x >= res.x || fragCoord.y >= res.y) {
                return half4(0.0);
            }
            if (p <= 0.001 || p >= 0.995) {
                return uContent.eval(fragCoord);
            }

            float2 uv = fragCoord / res;
            float aspectScale = clamp(res.x / res.y, 0.72, 1.35);

            // 真实照片严格 1:1 原位采样（0 位移、0 拉伸、0 畸变）
            half4 originalSample = uContent.eval(min(fragCoord, res - float2(1.0)));
            float originalAlpha = clamp(float(originalSample.a), 0.0, 1.0);
            float3 originalRgb = clamp(float3(originalSample.rgb) / max(originalAlpha, 0.0001), 0.0, 1.0);

            // 三段丝绸物理节奏：
            // 1. 启幕涌现（0.00 -> 0.22）
            // 2. 丝绸瀑布倾泻与原位结晶（0.22 -> 0.78）
            // 3. 精密定格收束（0.78 -> 1.00，easeOutCubic 温柔减速消融）
            float emergePhase = clamp(p / 0.22, 0.0, 1.0);
            float settleT = clamp((p - 0.78) / 0.22, 0.0, 1.0);
            float invSettle = 1.0 - settleT;
            float settleEaseOutCubic = 1.0 - invSettle * invSettle * invSettle;
            float activeEnvelope = smoothstep(0.001, 0.045, p) * (1.0 - smoothstep(0.93, 0.995, p));

            // 柔和微曲丝绸流场（振幅严格 <= 0.012，定格时平滑归零，消除机械栏杆感）
            float silkCurveAmp = 0.010 * (1.0 - settleEaseOutCubic) * activeEnvelope;
            float silkFlow = sin(uv.y * 5.2 + p * 4.5 + uTime * 1.4) * 0.65
                + sin(uv.y * 11.4 - uTime * 2.1 + uv.x * 6.0) * 0.35;
            float2 silkUv = float2(uv.x + silkFlow * silkCurveAmp, uv.y);

            // 原位结晶前沿与局部结晶度（前沿之后照片 1:1 原位清晰显影）
            float frontY = revealWave(uv.x, p);
            float crystalMask = smoothstep(frontY + 0.14, frontY - 0.10, uv.y);
            float frontBand = exp(-abs(uv.y - frontY) * 9.5);

            // 结晶后针尾自然缩短变细，尾段随 easeOutCubic 丝滑收束
            float farLenScale = mix(1.0, 0.32, crystalMask) * (1.0 - 0.65 * settleEaseOutCubic);
            float midLenScale = mix(1.0, 0.36, crystalMask) * (1.0 - 0.60 * settleEaseOutCubic);
            float nearLenScale = mix(1.0, 0.44, crystalMask) * (1.0 - 0.50 * settleEaseOutCubic);

            // 三层视差深度（远景 260 列微丝 / 中景 136 列主针 / 前景 68 列 1.28x 精锐光针）
            float farCols = clamp(260.0 * aspectScale, 200.0, 320.0);
            float midCols = clamp(136.0 * aspectScale, 108.0, 180.0);
            float nearCols = clamp(68.0 * aspectScale, 52.0, 96.0);

            float4 farStratum = evalFilamentStratum(
                silkUv, res, farCols, 12.0, 1.45, 42.0, 0.18,
                farLenScale, 0.44, 1.00, 1.3, p, uTime, emergePhase, crystalMask
            );
            float4 midStratum = evalFilamentStratum(
                silkUv, res, midCols, 7.5, 2.55, 26.0, 0.26,
                midLenScale, 0.96, 1.08, 3.7, p, uTime, emergePhase, crystalMask
            );
            float4 nearStratum = evalFilamentStratum(
                silkUv, res, nearCols, 4.5, 4.10, 34.0, 0.48,
                nearLenScale, 0.92, 1.28, 7.9, p, uTime, emergePhase, crystalMask
            );

            // 结晶前沿之后各层针束自然消融，前景精锐细丝温柔延迟收尾
            float farFade = (1.0 - crystalMask * 0.92) * (1.0 - settleEaseOutCubic);
            float midFade = (1.0 - crystalMask * 0.88 + frontBand * 0.22) * (1.0 - settleEaseOutCubic);
            float nearFade = (1.0 - crystalMask * 0.72 + frontBand * 0.30) * (1.0 - settleEaseOutCubic);

            // 纯净深邃黑曜石负空间基底 (#010102)
            float3 obsidianBackdrop = float3(0.00392, 0.00392, 0.00784);

            // 三层光纤针束能量守恒叠加（防过曝发白）
            float3 waterfallLight = screenBlend(farStratum.rgb * clamp(farFade, 0.0, 1.0), midStratum.rgb * clamp(midFade, 0.0, 1.25));
            waterfallLight = screenBlend(waterfallLight, nearStratum.rgb * clamp(nearFade, 0.0, 1.30));

            // 真实原图在原位清晰结晶，并与三层丝绸光纤针束能量守恒柔和融合
            float3 baseCanvas = mix(obsidianBackdrop, originalRgb, crystalMask);
            float3 fusedRgb = screenBlend(baseCanvas, waterfallLight);

            // 第三段（0.78 -> 1.00）以 easeOutCubic 精密定格收束至 100% 锐利原图
            float3 stageRgb = mix(fusedRgb, originalRgb, settleEaseOutCubic);
            float3 outRgb = mix(originalRgb, stageRgb, activeEnvelope);

            // 保留 0.018 TPDF 三角概率密度微抖动，防止 OLED 暗部色带（尾段自然衰减归零）
            float n1 = hash21(floor(fragCoord) + float2(7.0, 23.0));
            float n2 = hash21(floor(fragCoord) + float2(59.0, 17.0));
            float dither = (n1 - n2) * (0.018 * 0.25) * activeEnvelope * (1.0 - settleEaseOutCubic);
            outRgb = clamp(outRgb + float3(dither), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float3 premulRgb = min(outRgb * originalAlpha, float3(originalAlpha));
            return half4(half3(premulRgb), half(originalAlpha));
        }
    """

    /** 将外部传入的动画进度安全钳位在 [0f, 1f]。 */
    fun clampProgress(progress: Float): Float = progress.coerceIn(0f, 1f)

    /** 校验是否处于首尾零开销直出静止态（`progress <= 0.001f || progress >= 0.995f`）。 */
    fun shouldSkipEffect(progress: Float): Boolean {
        val p = clampProgress(progress)
        return p <= IDLE_START_THRESHOLD || p >= COMPLETION_ZERO_THRESHOLD
    }

    /** 校验是否已到达 100% 精密定格完成态（`progress >= 0.995f`）。 */
    fun isCompleteAndZeroed(progress: Float): Boolean =
        clampProgress(progress) >= COMPLETION_ZERO_THRESHOLD

    /** 第一段「启幕涌现」归一化进度（`0f..1f`，覆盖 `progress ∈ [0.00f, 0.22f]`）。 */
    fun computeEmergeProgress(progress: Float): Float {
        val p = clampProgress(progress)
        return (p / STAGE1_END_PROGRESS).coerceIn(0f, 1f)
    }

    /** 第二段「丝绸瀑布倾泻与原位结晶」归一化进度（`0f..1f`，覆盖 `progress ∈ [0.22f, 0.78f]`）。 */
    fun computeCascadeProgress(progress: Float): Float {
        val p = clampProgress(progress)
        return ((p - STAGE1_END_PROGRESS) / (STAGE2_END_PROGRESS - STAGE1_END_PROGRESS)).coerceIn(0f, 1f)
    }

    /** 第三段「精密定格收束」归一化进度（`0f..1f`，覆盖 `progress ∈ [0.78f, 1.00f]`）。 */
    fun computeSettleProgress(progress: Float): Float {
        val p = clampProgress(progress)
        return ((p - STAGE2_END_PROGRESS) / (1f - STAGE2_END_PROGRESS)).coerceIn(0f, 1f)
    }

    /** 第三段 `easeOutCubic` 温柔减速收束曲线（与 AGSL 内 `settleEaseOutCubic` 保持数学同构）。 */
    fun computeSettleEaseOutCubic(progress: Float): Float {
        val s = computeSettleProgress(progress)
        val inv = 1f - s
        return (1f - inv * inv * inv).coerceIn(0f, 1f)
    }

    /** 与 AGSL `revealWave(x, p)` 数学同构的原位结晶前沿高度计算，供单元测试验证单调推进与波浪起伏。 */
    fun computeRevealWaveFrontY(uvX: Float, progress: Float): Float {
        val p = clampProgress(progress)
        val emergeT = computeEmergeProgress(p)
        val cascadeT = computeCascadeProgress(p)
        val settleT = computeSettleProgress(p)
        val cascadeSmooth = cascadeT * cascadeT * (3f - 2f * cascadeT)
        val baseFront = -0.22f + emergeT * 0.27f + cascadeSmooth * 1.07f + settleT * 0.22f
        val waveUndulation = (
            sin(uvX * 2.0 * PI + p * 2.4) * 0.048 +
                sin(uvX * 13.5 - p * 3.1 + 1.2) * 0.024 +
                cos(uvX * PI) * 0.022
            ).toFloat()
        val waveDamp = 1f - smoothstep(STAGE2_END_PROGRESS, 0.96f, p)
        return baseFront + waveUndulation * waveDamp
    }

    /** 安全采样边界判定（与 AGSL `samplePhotoSafe` 越界归零契约保持一致）。 */
    fun isSampleInBounds(uvX: Float, uvY: Float): Boolean =
        uvX in 0f..1f && uvY in 0f..1f

    /** 像素针瀑布整体活跃强度（首尾严格归零，中段平滑达峰）。 */
    fun computeNeedleCascadeIntensity(progress: Float): Float {
        val p = clampProgress(progress)
        if (shouldSkipEffect(p)) return 0f
        return (smoothstep(IDLE_START_THRESHOLD, 0.16f, p) * (1f - smoothstep(STAGE2_END_PROGRESS, COMPLETION_ZERO_THRESHOLD, p)))
            .coerceIn(0f, 1f)
    }

    /**
     * 外围附加光晕强度：严守「只保留纯净像素针瀑布，不需要其他任何附加光晕特效」红线，恒返回 `0f`。
     */
    @Suppress("UNUSED_PARAMETER")
    fun computeOuterAuraHaloIntensity(progress: Float): Float = 0f

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** 判断当前系统版本是否支持 AGSL `RuntimeShader`（Android 13 / API 33+）。 */
    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        AgslRuntimeGuard.isAgslSupported(sdkInt)

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    /** API 33 以下安全回退构造入口：不支持时返回 `null`。 */
    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? =
        AgslRuntimeGuard.createRuntimeShaderOrNull(SOURCE, sdkInt)

    /** 构建绑定真实照片内容 `uContent` 的像素针瀑布 [RenderEffect]。 */
    fun createRenderEffect(
        shader: RuntimeShader,
        width: Float,
        height: Float,
        timeSeconds: Float,
        progress: Float,
    ): RenderEffect {
        shader.setFloatUniform("uResolution", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("uTime", timeSeconds)
        shader.setFloatUniform("uProgress", clampProgress(progress))
        return RenderEffect.createRuntimeShaderEffect(shader, "uContent")
    }

    /**
     * 安全构建像素针瀑布 [RenderEffect]：
     * 当 `shader == null`、API < 33、尺寸非法或处于首尾静止态（`progress <= 0.001f || progress >= 0.995f`）时
     * 直接返回 `null`，零离屏 GPU 合成开销直出 1:1 锐利原图。
     */
    fun createRenderEffectOrNull(
        shader: RuntimeShader?,
        width: Float,
        height: Float,
        timeSeconds: Float,
        progress: Float,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): RenderEffect? {
        if (shader == null || !isAgslSupported(sdkInt) || shouldSkipEffect(progress)) return null
        if (width <= 1f || height <= 1f) return null
        return runCatching {
            createRenderEffect(shader, width, height, timeSeconds, progress)
        }.getOrNull()
    }
}
