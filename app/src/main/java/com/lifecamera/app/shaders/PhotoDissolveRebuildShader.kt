package com.lifecamera.app.shaders

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import org.intellij.lang.annotations.Language
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * 第 63 轮「高亮度 RGB 棱镜丝绸漏斗 · 宝石光谱色散精修版」入框显影原生 AGSL 着色器（Android 13+ API 33+）：
 * 在 100% 保留第 61 轮漏斗收束几何、底部亮白暖金光核、暗底放射微芒、璀璨像素晶格结晶前沿与 3D 画框内窗硬件裁切的基础上，
 * 进一步精修中段 RGB 棱镜宝石光谱色散与底部棱镜微光晕，严格对标 `docs/照片动画.mp4` 第一幕（00:02–00:06.5）：
 *
 * 1. **流线型漏斗收束几何（Funnel / Hourglass Stream）**：
 *    - 汇聚焦点锚定在画框内窗底部中央 `anchor = float2(0.5, 0.96)`；
 *    - 按距焦点归一化高度 `h = clamp((anchor.y - uv.y) / anchor.y, 0.0, 1.0)` 构造柔和漏斗包络宽度：
 *      底颈处紧束如光纤汇聚束（半宽 `~0.045..0.065`），中段随三层独立相位 `sin` 丝绸流场 S 形微曲舒展交织，
 *      接近结晶前沿时优雅展开与原图全宽严丝合缝；
 *    - 漏斗外围经柔和包络归零露出纯净 `#010102` 黑曜石负空间，所有采样均走 `samplePhotoSafe`，越界严格归零绝不拉丝。
 * 2. **中段 RGB 棱镜色散宝石光谱提纯（Luminous Jewel-Prism Silk Filaments）**：
 *    - 三层交织视差光纤针束（远景高密微丝 `180` 列、中景主力彩针 `95` 列、前景高亮主丝 `42` 列），
 *      自底部光核沿漏斗流线源源不断向上汇聚至结晶前沿；
 *    - 强化中段与前景主丝的横/纵向 RGB 棱镜色散分离度，单根丝绸光纤左右双侧清晰交织电光青（`#38D9FF`）、
 *      炽琥珀金（`#FFB347`）、宝石橙红（`#FF5A36`）与高光纯白核芯（`1.5×–2.3×` HDR 提亮）；
 *    - 经由低饱和度自适应光学棱镜色散张力因子（`>= 45%`），在保持高饱和原图真实色彩呼应的同时，
 *      让低饱和度灰/米色室内照片亦呈现清晰通透的宝石级虹彩丝束张力。
 * 3. **底部光学汇聚光核与两侧棱镜微光晕微雕（Radiant Optical Core + Bottom Prismatic Halo）**：
 *    - 在 `anchor = float2(0.5, 0.96)` 处绘制紧致亮白椭圆光学核芯 + 暖香槟金内晕 + 暗背景放射微光丝线；
 *    - 左右两侧柔和冷青/暖琥珀棱镜微光晕严格限制在漏斗底部 `y > 0.84` 内窗区域，
 *      进度包络平滑点燃（`0.0..0.16`）→ 主流动持续璀璨（`0.16..0.72`）→ 干净回落至 `0.0`（`0.72..0.92`），成片零残留。
 * 4. **璀璨像素晶格结晶前沿（Sparkling Chromatic Pixel-Mosaic Crystallization Front）**：
 *    - 4–7px 高密度量化晶粒与短促高亮 RGB 色散微像素针强化电光青白与暖金微闪烁对比，
 *      已结晶区域严格 `1:1` 零位移、零色偏、锐利清晰的真实原图 `uContent.eval(min(fragCoord, res - float2(1.0)))`。
 * 5. **1650ms 黄金显影时长与生产红线**：
 *    - 总时长 `1650ms`；首尾早退（`p <= 0.001 || p >= 0.995`）零开销直出原图；保留 `fragCoord` 越界透明守卫、
 *      严禁任何偏导函数、严格 Premultiplied Alpha 输出与 `0.018` TPDF 防断层抖动。
 */
object PhotoDissolveRebuildShader {

    /** 黄金入框显影总时长（毫秒，兼顾 Pico 相机下退 ~250ms 后的完整观赏窗口）。 */
    const val TOTAL_DURATION_MS: Int = 1650

    /** 第一段「光核点燃与漏斗涌现」结束进度（`0.00 -> 0.22`）。 */
    const val STAGE1_END_PROGRESS: Float = 0.22f

    /** 第二段「棱镜彩针漏斗流与像素晶格结晶」结束进度（`0.22 -> 0.78`）。 */
    const val STAGE2_END_PROGRESS: Float = 0.78f

    /** 起始静止态零开销直出阈值（小于等于此值时直出 1:1 锐利原图）。 */
    const val IDLE_START_THRESHOLD: Float = 0.001f

    /** 完成定格零开销直出阈值（大于等于此值时直出 1:1 锐利原图，零视觉残留）。 */
    const val COMPLETION_ZERO_THRESHOLD: Float = 0.995f

    /** OLED 暗部防色带三角形概率密度（TPDF）微抖动幅值。 */
    const val OLED_TPDF_DITHER_AMPLITUDE: Float = 0.018f

    /** 漏斗汇聚焦点锚点水平归一化坐标（画框内窗底部中央）。 */
    const val FUNNEL_ANCHOR_X: Float = 0.5f

    /** 漏斗汇聚焦点锚点垂直归一化坐标（画框内窗底部中央 `0.96`）。 */
    const val FUNNEL_ANCHOR_Y: Float = 0.96f

    /** 漏斗底颈紧束半宽（`~0.04..0.07` 区间）。 */
    const val FUNNEL_NECK_HALF_WIDTH: Float = 0.052f

    /** 远景高密微丝层基准列数（`~180` 列）。 */
    const val FAR_STRATUM_COLUMNS: Float = 180f

    /** 中景主力彩针层基准列数（`~95` 列）。 */
    const val MID_STRATUM_COLUMNS: Float = 95f

    /** 前景高亮主丝层基准列数（`~42` 列）。 */
    const val NEAR_STRATUM_COLUMNS: Float = 42f

    /** 光纤核芯 HDR 能量提亮下界（`1.5×`）。 */
    const val CORE_HDR_BOOST_MIN: Float = 1.5f

    /** 光纤核芯 HDR 能量提亮上界（`2.3×`）。 */
    const val CORE_HDR_BOOST_MAX: Float = 2.3f

    /** 前景高亮主丝针尖 HDR 核芯提亮倍率（对齐 `CORE_HDR_BOOST_MAX`）。 */
    const val NEAR_SPECULAR_TIP_BOOST: Float = 2.25f

    /** 底部光学核芯平滑点燃结束进度（`0.00 -> 0.16`）。 */
    const val OPTICAL_CORE_IGNITE_END: Float = 0.16f

    /** 底部光学核芯开始回落衰减进度（`0.16 -> 0.72` 持续璀璨）。 */
    const val OPTICAL_CORE_DECAY_START: Float = 0.72f

    /** 底部光学核芯干净回落归零进度（`0.72 -> 0.92`，成片定格零残留）。 */
    const val OPTICAL_CORE_DECAY_END: Float = 0.92f

    /** 璀璨像素晶格结晶前沿量化晶粒尺寸下界（`4px`）。 */
    const val MOSAIC_CELL_MIN_PX: Float = 4.0f

    /** 璀璨像素晶格结晶前沿量化晶粒尺寸上界（`7px`）。 */
    const val MOSAIC_CELL_MAX_PX: Float = 7.0f

    /** 丝绸漏斗 S 形微曲最大振幅。 */
    const val MAX_SILK_CURVATURE_AMPLITUDE: Float = 0.048f

    /** 中景主力彩针层横向 RGB 棱镜色散分离度基准（较第 61 轮 `0.125` 显著增强）。 */
    const val MID_STRATUM_DISPERSION_STRENGTH: Float = 0.195f

    /** 前景高亮主丝层横向 RGB 棱镜色散分离度基准（较第 61 轮 `0.165` 显著增强）。 */
    const val NEAR_STRATUM_DISPERSION_STRENGTH: Float = 0.245f

    /** 单根光纤纵向切线 RGB 棱镜色散系数（较第 61 轮 `0.036` 翻倍，增强纵深色彩分离）。 */
    const val TANGENTIAL_DISPERSION_RATIO: Float = 0.072f

    /** 光学棱镜色散最小虹彩丝束张力下界（高饱和照片亦保留至少 45% 宝石棱镜张力）。 */
    const val MIN_PRISM_DISPERSION_TENSION: Float = 0.45f

    /** 低饱和度灰/米色室内场景自动抬升的光学棱镜色散张力（`78%`，防止灰暗发闷）。 */
    const val LOW_SAT_PRISM_DISPERSION_TENSION: Float = 0.78f

    /** 底部光核左右两侧冷青/暖琥珀棱镜微光晕的严格垂直起算边界（仅限漏斗底部 `y > 0.84` 内窗区）。 */
    const val BOTTOM_PRISM_HALO_MIN_Y: Float = 0.84f

    @Language("AGSL")
    const val SOURCE: String = """
        uniform shader uContent;
        uniform float2 uResolution;
        uniform float uTime;
        uniform float uProgress;
        uniform float uDensityScale;
        uniform float uDitherEnabled;
        uniform float uWarmPaperMode;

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

        // 柔和 HDR 色调映射叠加：保留棱镜高光饱和度与亮白核芯，防止平庸发灰或死白
        float3 screenBlend(float3 baseColor, float3 lightColor) {
            float3 b = clamp(baseColor, 0.0, 1.0);
            float3 l = float3(1.0) - exp(-max(lightColor, float3(0.0)) * 1.18);
            return float3(1.0) - (float3(1.0) - b) * (float3(1.0) - l);
        }

        // 柔美有机原位结晶波前沿：决定真实照片自上而下原位零位移结晶的主边界
        float revealWave(float x, float p) {
            float emergeT = clamp(p / 0.22, 0.0, 1.0);
            float cascadeT = clamp((p - 0.22) / 0.56, 0.0, 1.0);
            float settleT = clamp((p - 0.78) / 0.22, 0.0, 1.0);
            float cascadeSmooth = cascadeT * cascadeT * (3.0 - 2.0 * cascadeT);
            float baseFront = -0.14 + emergeT * 0.24 + cascadeSmooth * 0.98 + settleT * 0.24;
            float waveUndulation = sin(x * 6.2831853 + p * 2.6) * 0.036
                + sin(x * 13.5 - p * 3.4 + 1.1) * 0.018
                + cos(x * 3.14159265) * 0.016;
            float waveDamp = 1.0 - smoothstep(0.76, 0.95, p);
            return baseFront + waveUndulation * waveDamp;
        }

        // 流线型漏斗包络半宽：底颈紧束 (~0.052)，中段优雅舒展，近结晶前沿与原图全宽严丝合缝
        float funnelHalfWidth(float uvY, float frontY, float anchorY) {
            float h = clamp((anchorY - uvY) / max(anchorY, 0.0001), 0.0, 1.0);
            float activeSpan = max(anchorY - clamp(frontY, 0.0, anchorY - 0.08), 0.14);
            float streamH = clamp((anchorY - uvY) / activeSpan, 0.0, 1.0);
            float neckW = 0.052;
            float midW = neckW + 0.175 * pow(max(streamH, 0.0), 1.32) + 0.045 * h;
            float frontFlare = smoothstep(0.58, 1.0, streamH);
            return mix(midW, 0.54, frontFlare);
        }

        // 宝石级棱镜光谱增艳调色：电光青 #38D9FF / 炽琥珀金 #FFB347 / 宝石橙红 #FF5A36，低饱和度灰米照片亦璀璨通透
        float3 prismJewelTint(float seed) {
            float3 electricCyan = float3(0.220, 0.851, 1.000);
            float3 radiantAmber = float3(1.000, 0.702, 0.278);
            float3 jewelCoral = float3(1.000, 0.353, 0.212);
            float t = fract(seed);
            if (t < 0.36) {
                return mix(electricCyan, radiantAmber, t / 0.36);
            } else if (t < 0.72) {
                return mix(radiantAmber, jewelCoral, (t - 0.36) / 0.36);
            } else {
                return mix(jewelCoral, electricCyan, (t - 0.72) / 0.28);
            }
        }

        // 高亮度 RGB 棱镜色散丝绸光纤束层（三层视差、独立 S 形扭摆、沿漏斗流线自底部光核向上汇聚）
        float4 evalPrismaticFunnelStratum(
            float2 uv,
            float2 anchor,
            float2 res,
            float frontY,
            float cols,
            float rows,
            float speed,
            float sharpness,
            float sparsity,
            float dispStrength,
            float layerPhase,
            float layerGain,
            float hdrBoost,
            float seed,
            float p,
            float t,
            float settleEase
        ) {
            float h = clamp((anchor.y - uv.y) / max(anchor.y, 0.0001), 0.0, 1.0);
            float halfW = funnelHalfWidth(uv.y, frontY, anchor.y);

            // 多层独立相位 sin 丝绸 S 形微曲扭摆（两端自然锚定，中段舒展交织）
            float silkArch = sin(h * 3.14159265);
            float sway = (
                sin(h * 7.4 - p * 5.6 - t * 2.1 + layerPhase) * 0.032
                + sin(h * 14.2 + p * 3.8 + layerPhase * 1.7) * 0.014
            ) * silkArch * (1.0 - settleEase * 0.85);

            float funnelCenter = anchor.x + sway;
            float relX = uv.x - funnelCenter;
            float normDist = abs(relX) / max(halfW, 0.025);

            // 漏斗外围经柔和包络严格归零，露出纯净 #010102 黑曜石负空间
            float funnelEnvelope = 1.0 - smoothstep(0.68, 1.04, normDist);
            float bottomCut = smoothstep(anchor.y + 0.025, anchor.y - 0.028, uv.y);
            if (funnelEnvelope <= 0.0005 || bottomCut <= 0.0005) {
                return float4(0.0);
            }

            // 像素水平坐标映射至漏斗局部坐标 fx ∈ [0, 1]
            float fx = clamp(relX / max(2.0 * halfW, 0.05) + 0.5, 0.0, 1.0);
            float colX = fx * cols;
            float colId = floor(colX);
            float colSeed1 = hash11(colId * 1.17 + seed * 7.3);
            float colSeed2 = hash11(colId * 2.83 + seed * 13.9);
            float colSeed3 = hash11(colId * 4.19 + seed * 19.1);

            float jitterX = (colSeed1 - 0.5) * 0.26;
            float dx = fract(colX) - 0.5 - jitterX;

            // 沿漏斗流线自底部光核源源不断向上汇聚至结晶前沿（uv.y 递减方向）
            float colSpeed = speed * (0.76 + 0.48 * colSeed2);
            float upwardTravel = p * colSpeed + t * (colSpeed * 0.30) + colSeed1 * 9.1;
            float rowY = uv.y * rows + upwardTravel;
            float cellRow = floor(rowY);
            float localY = fract(rowY);

            float cellRandA = hash21(float2(colId, cellRow) + float2(seed * 13.7, seed * 7.3));
            float cellRandB = hash21(float2(colId, cellRow) + float2(seed * 29.1, seed * 19.4));
            float cellRandC = hash21(float2(colId, cellRow) + float2(seed * 41.3, seed * 5.9));

            float activeCell = smoothstep(sparsity, sparsity + 0.20, cellRandA);

            // 非对称高亮流线针尖包络（向上推进，针尖明亮、丝绸尾迹平滑指数衰减）
            float tipPos = 0.14 + 0.24 * cellRandB;
            float needleLen = clamp(0.32 + 0.54 * cellRandC, 0.18, 0.86);
            float distBehindTip = localY - tipPos;

            // 标志性 RGB 棱镜色散：中段与前景主丝沿法线与切线清晰分离，中段弓弧区适度舒展色散宽度
            float midArcDisp = 1.0 + 0.22 * silkArch;
            float latDisp = dispStrength * midArcDisp * (0.78 + 0.52 * colSeed3);
            float tanDisp = 0.072 * dispStrength * midArcDisp;

            float hR = exp(-((dx - latDisp) * (dx - latDisp)) * sharpness);
            float hG = exp(-(dx * dx) * sharpness);
            float hB = exp(-((dx + latDisp) * (dx + latDisp)) * sharpness);

            float dR = distBehindTip - tanDisp;
            float dG = distBehindTip;
            float dB = distBehindTip + tanDisp;

            float vR = smoothstep(-0.045, 0.0, dR) * exp(-max(dR, 0.0) / max(needleLen * 0.36, 0.04)) * smoothstep(needleLen, needleLen * 0.55, dR);
            float vG = smoothstep(-0.045, 0.0, dG) * exp(-max(dG, 0.0) / max(needleLen * 0.36, 0.04)) * smoothstep(needleLen, needleLen * 0.55, dG);
            float vB = smoothstep(-0.045, 0.0, dB) * exp(-max(dB, 0.0) / max(needleLen * 0.36, 0.04)) * smoothstep(needleLen, needleLen * 0.55, dB);

            float3 prismProfile = float3(hR * vR, hG * vG, hB * vB);

            // 安全采样目标原图色（绝不越界 clamp 拉伸）
            float sampleU = clamp((colId + 0.5 + jitterX) / max(cols, 1.0), 0.004, 0.996);
            float4 photoSample = samplePhotoSafe(float2(sampleU, uv.y), res);
            float3 photoRgb = photoSample.rgb;

            // 计算原图采样饱和度：高饱和照片保持真实色彩呼应，低饱和度灰/米色室内场景经棱镜色散因子保证 >= 45% 虹彩张力
            float photoMax = max(photoRgb.r, max(photoRgb.g, photoRgb.b));
            float photoMin = min(photoRgb.r, min(photoRgb.g, photoRgb.b));
            float photoSat = (photoMax - photoMin) / max(photoMax, 0.001);
            float jewelTension = mix(0.78, 0.45, smoothstep(0.08, 0.65, photoSat));

            float3 jewelTint = prismJewelTint(colSeed3 + cellRandB * 0.35 + h * 0.18);
            float photoLuma = dot(photoRgb, float3(0.299, 0.587, 0.114));
            float3 vividPhoto = photoRgb * 1.38 + float3(0.08);
            float3 vividBase = mix(vividPhoto, jewelTint * (0.76 + 0.48 * photoLuma), jewelTension);

            // 单根丝绸光纤左右双侧棱镜色散翼：冷电光青 (#38D9FF) 与炽琥珀金 (#FFB347) / 宝石橙红 (#FF5A36) 清晰交织
            float leftCyanWing = max(hB * vB - hG * vG * 0.48, 0.0);
            float rightWarmWing = max(hR * vR - hG * vG * 0.48, 0.0);
            float3 electricCyanColor = float3(0.220, 0.851, 1.000);
            float3 warmJewelColor = mix(float3(1.000, 0.702, 0.278), float3(1.000, 0.353, 0.212), smoothstep(0.25, 0.82, colSeed3));
            float3 bilateralPrism = (electricCyanColor * leftCyanWing + warmJewelColor * rightWarmWing) * (0.78 * jewelTension + 0.34);

            // 针尖炽白高光核芯（1.5x - 2.3x HDR 核心能量提亮）
            float tipHot = exp(-abs(dG) * 24.0) * hG;
            float neckDensityBoost = mix(1.42, 1.0, smoothstep(0.0, 0.32, h));
            float3 filamentRgb = (prismProfile * vividBase + bilateralPrism) * (layerGain * hdrBoost * neckDensityBoost);
            filamentRgb += float3(1.00, 0.99, 0.97) * (tipHot * 0.92 * hdrBoost * layerGain);

            float energyMask = activeCell * funnelEnvelope * bottomCut * max(photoSample.a, 0.82);
            return float4(filamentRgb * energyMask, clamp(hG * vG * energyMask, 0.0, 1.0));
        }

        // 底部光学汇聚光核 + 暖香槟金内晕 + 左右微分离 RGB 棱镜色散光斑 + 暗底放射微光丝线
        float3 evalBottomOpticalCoreAndRays(float2 uv, float2 anchor, float aspect, float p, float t, float uncrystalMask) {
            // 进度包络：0.0..0.16 平滑点燃 -> 0.16..0.72 持续璀璨 -> 0.72..0.92 干净回落至 0.0
            float coreEnv = smoothstep(0.005, 0.16, p) * (1.0 - smoothstep(0.72, 0.92, p));
            if (coreEnv <= 0.0005) {
                return float3(0.0);
            }

            float2 d = uv - anchor;
            float2 da = float2(d.x * aspect, d.y);

            // 1. 紧致亮白椭圆光学核芯
            float coreDistSq = (da.x * da.x) / (0.095 * 0.095) + (da.y * da.y) / (0.020 * 0.020);
            float whiteCore = exp(-coreDistSq * 1.45);
            float innerHotSpot = exp(-coreDistSq * 5.2);

            // 2. 暖香槟金内晕
            float champagneDistSq = (da.x * da.x) / (0.21 * 0.21) + (da.y * da.y) / (0.068 * 0.068);
            float champagneHalo = exp(-champagneDistSq * 1.35);

            // 3. 左右微分离的柔和冷青/暖琥珀棱镜微光晕（严格限制在漏斗底部 y > 0.84 内窗区域，0.72..0.92 随 coreEnv 干净归零）
            float bottomPrismZone = smoothstep(0.84, 0.885, uv.y)
                * smoothstep(0.02, 0.12, uv.x)
                * smoothstep(0.02, 0.12, 1.0 - uv.x);
            float2 leftShift = da - float2(-0.118, -0.008);
            float2 rightShift = da - float2(0.118, -0.008);
            float2 leftOuter = da - float2(-0.195, -0.014);
            float2 rightOuter = da - float2(0.195, -0.014);

            float prismLeftCyan = exp(-((leftShift.x * leftShift.x) / 0.011 + (leftShift.y * leftShift.y) / 0.0024)) * bottomPrismZone;
            float prismRightWarm = exp(-((rightShift.x * rightShift.x) / 0.011 + (rightShift.y * rightShift.y) / 0.0024)) * bottomPrismZone;
            float prismLeftWing = exp(-((leftOuter.x * leftOuter.x) / 0.016 + (leftOuter.y * leftOuter.y) / 0.0034)) * bottomPrismZone;
            float prismRightWing = exp(-((rightOuter.x * rightOuter.x) / 0.016 + (rightOuter.y * rightOuter.y) / 0.0034)) * bottomPrismZone;

            // 4. 底部光核向外散射的极细腻暗背景放射微光丝线（还原原视频第 3-10 帧黑底放射微芒）
            float r = length(da);
            float angle = atan(da.x, max(-da.y, 0.002));
            float rayA = pow(0.5 + 0.5 * sin(angle * 34.0 + t * 0.8), 10.0);
            float rayB = pow(0.5 + 0.5 * sin(angle * 58.0 - t * 0.6 + 1.9), 12.0);
            float upwardMask = smoothstep(0.02, -0.05, d.y);
            float rayRadial = exp(-r * 2.45) * smoothstep(0.02, 0.14, r) * upwardMask;
            float rayPattern = (rayA * 0.65 + rayB * 0.45) * rayRadial;
            float3 rayColor = mix(float3(0.220, 0.851, 1.000), float3(1.000, 0.702, 0.278), 0.5 + 0.5 * sin(angle * 3.0 + 0.8));

            float3 coreLight = float3(1.0, 0.99, 0.96) * (whiteCore * 1.45 + innerHotSpot * 1.35);
            coreLight += float3(1.0, 0.82, 0.52) * (champagneHalo * 0.78);
            coreLight += float3(0.220, 0.851, 1.000) * (prismLeftCyan * 0.62 + prismRightWing * 0.22);
            coreLight += float3(1.000, 0.702, 0.278) * (prismRightWarm * 0.56)
                + float3(1.000, 0.353, 0.212) * (prismRightWarm * 0.24 + prismLeftWing * 0.26);
            coreLight += rayColor * (rayPattern * 0.26 * uncrystalMask);

            return coreLight * coreEnv;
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
            float aspect = clamp(res.x / res.y, 0.55, 1.65);
            float2 anchor = float2(0.5, 0.96);

            // 真实照片严格 1:1 原位采样（0 位移、0 拉伸、0 畸变、0 色偏）
            half4 originalSample = uContent.eval(min(fragCoord, res - float2(1.0)));
            float originalAlpha = clamp(float(originalSample.a), 0.0, 1.0);
            float3 originalRgb = clamp(float3(originalSample.rgb) / max(originalAlpha, 0.0001), 0.0, 1.0);

            // 三段物理节奏与总包络
            float settleT = clamp((p - 0.78) / 0.22, 0.0, 1.0);
            float invSettle = 1.0 - settleT;
            float settleEaseOutCubic = 1.0 - invSettle * invSettle * invSettle;
            float activeEnvelope = smoothstep(0.001, 0.045, p) * (1.0 - smoothstep(0.93, 0.995, p));

            // 璀璨像素晶格结晶前沿（4-7px 高密度量化晶粒 + 活跃闪烁结晶带，替换呆板模糊渐变）
            float mosaicCellPx = clamp(min(res.x, res.y) / 145.0, 4.0, 7.0);
            float2 mosaicCellId = floor(fragCoord / mosaicCellPx);
            float2 mosaicCellUv = (mosaicCellId + float2(0.5)) * mosaicCellPx / res;
            float cellNoise1 = hash21(mosaicCellId + float2(11.7, 37.3));
            float cellNoise2 = hash21(mosaicCellId + float2(53.1, 17.9));
            float cellNoise3 = hash21(mosaicCellId + float2(89.3, 61.7));

            float frontY = revealWave(mosaicCellUv.x, p);
            float frontWaveDamp = 1.0 - smoothstep(0.76, 0.94, p);
            float cellFrontY = frontY + (cellNoise1 - 0.5) * 0.095 * frontWaveDamp;

            // 锐利晶格化结晶遮罩：已结晶区严格 1:1 真实原图，未结晶区为 #010102 黑曜石漏斗舞台
            float crystalMask = smoothstep(cellFrontY + 0.016, cellFrontY - 0.010, uv.y);
            float uncrystalMask = 1.0 - crystalMask;

            // 结晶前沿活跃闪烁带（璀璨青/白/金微像素晶粒 + 短促高亮 RGB 色散像素针）
            float distToFront = uv.y - cellFrontY;
            float mosaicBand = exp(-abs(distToFront) * 34.0) * smoothstep(-0.07, 0.0, distToFront) * frontWaveDamp;
            float twinkle = 0.55 + 0.45 * sin(uTime * 18.0 + p * 26.0 + cellNoise2 * 43.0);
            float cellInnerEdge = smoothstep(0.0, 0.18, fract(fragCoord.x / mosaicCellPx))
                * smoothstep(0.0, 0.18, 1.0 - fract(fragCoord.x / mosaicCellPx))
                * smoothstep(0.0, 0.18, fract(fragCoord.y / mosaicCellPx))
                * smoothstep(0.0, 0.18, 1.0 - fract(fragCoord.y / mosaicCellPx));
            float sparkleContrast = pow(max(twinkle, 0.0), 1.35);
            float sparkleMask = smoothstep(0.26, 0.86, cellNoise3) * mosaicBand * sparkleContrast * (0.45 + 0.55 * cellInnerEdge);

            // 前沿短促高亮 RGB 色散微像素针（沿晶格边缘竖向色散闪耀，强化电光青白与暖金微闪烁对比）
            float microNeedleR = exp(-abs(distToFront - 0.011) * 54.0);
            float microNeedleG = exp(-abs(distToFront - 0.018) * 54.0);
            float microNeedleB = exp(-abs(distToFront - 0.025) * 54.0);
            float3 frontCyanWhite = mix(float3(0.220, 0.851, 1.000), float3(0.92, 0.99, 1.00), cellNoise2);
            float3 frontWarmGold = mix(float3(1.000, 0.702, 0.278), float3(1.00, 0.96, 0.86), cellNoise2);
            float3 frontSparklePalette = mix(
                frontCyanWhite,
                frontWarmGold,
                smoothstep(0.32, 0.68, cellNoise1)
            );
            float3 crystalFrontSparkle = frontSparklePalette * (sparkleMask * 2.15)
                + float3(microNeedleR, microNeedleG, microNeedleB) * mix(originalRgb + float3(0.22), frontSparklePalette, 0.68)
                * (smoothstep(0.32, 0.84, cellNoise2) * 1.35 * frontWaveDamp);

            // 三层交织视差 RGB 棱镜丝绸光纤针束（远景 180 列 / 中景 95 列 / 前景 42 列，按热降级预算平滑收缩密度保 120fps）
            float densityScale = clamp(uDensityScale, 0.45, 1.0);
            float4 farStratum = evalPrismaticFunnelStratum(
                uv, anchor, res, frontY, 180.0 * densityScale, 11.5, 2.10, 44.0, 0.16,
                0.115, 0.4, 0.58, 1.55, 1.3, p, uTime, settleEaseOutCubic
            );
            float4 midStratum = evalPrismaticFunnelStratum(
                uv, anchor, res, frontY, 95.0 * densityScale, 7.2, 3.25, 34.0, 0.22,
                0.195, 2.3, 0.98, 1.95, 3.7, p, uTime, settleEaseOutCubic
            );
            float4 nearStratum = evalPrismaticFunnelStratum(
                uv, anchor, res, frontY, 42.0 * densityScale, 4.4, 4.65, 40.0, 0.36,
                0.245, 4.6, 1.08, 2.25, 7.9, p, uTime, settleEaseOutCubic
            );

            // 光纤漏斗流在未结晶区与结晶前沿璀璨交织，进入已结晶区后迅速收敛不遮挡清晰原图
            float streamGate = (uncrystalMask + mosaicBand * 0.45) * (1.0 - settleEaseOutCubic);
            float3 funnelLight = farStratum.rgb * clamp(streamGate * 0.85, 0.0, 1.0)
                + midStratum.rgb * clamp(streamGate * 1.10, 0.0, 1.25)
                + nearStratum.rgb * clamp(streamGate * 1.25, 0.0, 1.40);

            // 底部光学汇聚光核与棱镜色散光斑（0.0..0.16 点燃 -> 0.16..0.72 璀璨 -> 0.72..0.92 归零）
            float3 opticalCoreLight = evalBottomOpticalCoreAndRays(uv, anchor, aspect, p, uTime, uncrystalMask);

            // 纯净深邃黑曜石负空间基底 (#010102)，暖纸显影模式下平滑切为画册暖棉纸底色 (#F4F1EA)
            float3 obsidianBackdrop = float3(0.00392, 0.00392, 0.00784);
            float3 warmPaperBackdrop = float3(0.9569, 0.9451, 0.9176);
            float warmMode = step(0.5, uWarmPaperMode);
            float3 activeBackdrop = mix(obsidianBackdrop, warmPaperBackdrop, warmMode);
            float3 baseCanvas = mix(activeBackdrop, originalRgb, crystalMask);

            // 能量守恒柔和融合：已结晶区域保持 1:1 锐利原图；暖纸模式下在 0.55..1.0 柔和收敛曝光高光避免发灰或死白
            float warmExposureFalloff = mix(1.0, 1.0 - smoothstep(0.55, 1.0, p) * 0.72, warmMode);
            float3 totalFxLight = (funnelLight + crystalFrontSparkle + opticalCoreLight * (uncrystalMask * 0.92 + 0.08)) * warmExposureFalloff;
            float3 fusedRgb = mix(
                screenBlend(baseCanvas, totalFxLight),
                clamp(baseCanvas + totalFxLight * 0.36 * (1.0 - crystalMask * 0.75), 0.0, 1.0),
                warmMode * 0.65
            );

            // 第三段（0.78 -> 1.00）以 easeOutCubic 精密定格收束至 100% 锐利原图
            float3 stageRgb = mix(fusedRgb, originalRgb, settleEaseOutCubic);
            float3 outRgb = mix(originalRgb, stageRgb, activeEnvelope);

            // 保留 0.018 TPDF 三角概率密度微抖动，防止 OLED 暗部色带（受热降级色彩抖动开关保护，尾段自然衰减归零）
            float ditherGate = step(0.5, uDitherEnabled);
            float n1 = hash21(floor(fragCoord) + float2(7.0, 23.0));
            float n2 = hash21(floor(fragCoord) + float2(59.0, 17.0));
            float dither = (n1 - n2) * (0.018 * 0.25) * activeEnvelope * (1.0 - settleEaseOutCubic) * ditherGate;
            outRgb = clamp(outRgb + float3(dither), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float3 premulRgb = min(outRgb * originalAlpha, float3(originalAlpha));
            return half4(half3(premulRgb), half(originalAlpha));
        }
    """

    /** 将外部传入的动画进度安全钳位在 [0f, 1f]（全量防御 NaN / Infinity）。 */
    fun clampProgress(progress: Float): Float = when {
        progress.isNaN() -> 1f
        progress == Float.NEGATIVE_INFINITY -> 0f
        progress == Float.POSITIVE_INFINITY -> 1f
        else -> progress.coerceIn(0f, 1f)
    }

    /** 校验是否处于首尾零开销直出静止态（`progress <= 0.001f || progress >= 0.995f`）。 */
    fun shouldSkipEffect(progress: Float): Boolean {
        val p = clampProgress(progress)
        return p <= IDLE_START_THRESHOLD || p >= COMPLETION_ZERO_THRESHOLD
    }

    /** 校验是否已到达 100% 精密定格完成态（`progress >= 0.995f`）。 */
    fun isCompleteAndZeroed(progress: Float): Boolean =
        clampProgress(progress) >= COMPLETION_ZERO_THRESHOLD

    /** 第一段「光核点燃与漏斗涌现」归一化进度（`0f..1f`，覆盖 `progress ∈ [0.00f, 0.22f]`）。 */
    fun computeEmergeProgress(progress: Float): Float {
        val p = clampProgress(progress)
        return (p / STAGE1_END_PROGRESS).coerceIn(0f, 1f)
    }

    /** 第二段「棱镜彩针漏斗流与像素晶格结晶」归一化进度（`0f..1f`，覆盖 `progress ∈ [0.22f, 0.78f]`）。 */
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
        val baseFront = -0.14f + emergeT * 0.24f + cascadeSmooth * 0.98f + settleT * 0.24f
        val waveUndulation = (
            sin(uvX * 2.0 * PI + p * 2.6) * 0.036 +
                sin(uvX * 13.5 - p * 3.4 + 1.1) * 0.018 +
                cos(uvX * PI) * 0.016
            ).toFloat()
        val waveDamp = 1f - smoothstep(0.76f, 0.95f, p)
        return baseFront + waveUndulation * waveDamp
    }

    /**
     * 与 AGSL `funnelHalfWidth(uvY, frontY, anchorY)` 数学同构的流线型漏斗包络半宽计算：
     * 底颈紧束在 `~0.04..0.07`，中段平滑舒展，接近结晶前沿时优雅展开与原图全宽严丝合缝。
     */
    fun computeFunnelHalfWidth(uvY: Float, frontY: Float, anchorY: Float = FUNNEL_ANCHOR_Y): Float {
        val h = ((anchorY - uvY) / anchorY.coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
        val clampedFront = frontY.coerceIn(0f, (anchorY - 0.08f).coerceAtLeast(0.01f))
        val activeSpan = (anchorY - clampedFront).coerceAtLeast(0.14f)
        val streamH = ((anchorY - uvY) / activeSpan).coerceIn(0f, 1f)
        val midW = FUNNEL_NECK_HALF_WIDTH + 0.175f * streamH.toDouble().pow(1.32).toFloat() + 0.045f * h
        val frontFlare = smoothstep(0.58f, 1.0f, streamH)
        return midW + (0.54f - midW) * frontFlare
    }

    /**
     * 与 AGSL `evalBottomOpticalCoreAndRays` 数学同构的底部光学核芯进度包络：
     * - `0.00 -> 0.16` 平滑点燃；
     * - `0.16 -> 0.72` 主流动阶段持续璀璨（达峰 `1.0f`）；
     * - `0.72 -> 0.92` 干净回落至 `0.0f`，成片定格绝无光斑残影。
     */
    fun computeOpticalCoreIntensity(progress: Float): Float {
        val p = clampProgress(progress)
        if (shouldSkipEffect(p)) return 0f
        return (smoothstep(0.005f, OPTICAL_CORE_IGNITE_END, p) * (1f - smoothstep(OPTICAL_CORE_DECAY_START, OPTICAL_CORE_DECAY_END, p)))
            .coerceIn(0f, 1f)
    }

    /**
     * 与 AGSL `evalPrismaticFunnelStratum` 数学同构的光学棱镜色散张力因子：
     * - 低饱和度灰/米色场景自动抬升至 `0.78f`，保证清晰通透的宝石虹彩丝束张力；
     * - 高饱和度原图照片平滑保留真实色彩呼应，同时下界严格保持 `>= 0.45f`。
     */
    fun computePrismDispersionTension(photoSaturation: Float): Float {
        val sat = photoSaturation.coerceIn(0f, 1f)
        val t = smoothstep(0.08f, 0.65f, sat)
        return (LOW_SAT_PRISM_DISPERSION_TENSION + (MIN_PRISM_DISPERSION_TENSION - LOW_SAT_PRISM_DISPERSION_TENSION) * t)
            .coerceIn(MIN_PRISM_DISPERSION_TENSION, LOW_SAT_PRISM_DISPERSION_TENSION)
    }

    /**
     * 与 AGSL `evalBottomOpticalCoreAndRays` 数学同构的底部两侧棱镜微光晕遮罩：
     * - 严格限制在漏斗底部 `uvY > 0.84f` 内窗区域（`uvY <= 0.84f` 恒归零）；
     * - 进度包络遵循 `0.00..0.16` 点燃、`0.16..0.72` 持续、`0.72..0.92` 干净回落归零。
     */
    fun computeBottomPrismHaloMask(uvY: Float, progress: Float): Float {
        val coreEnv = computeOpticalCoreIntensity(progress)
        if (coreEnv <= 0f || uvY <= BOTTOM_PRISM_HALO_MIN_Y) return 0f
        val verticalGate = smoothstep(BOTTOM_PRISM_HALO_MIN_Y, 0.885f, uvY.coerceIn(0f, 1f))
        return (verticalGate * coreEnv).coerceIn(0f, 1f)
    }

    /** 安全采样边界判定（与 AGSL `samplePhotoSafe` 越界归零契约保持一致）。 */
    fun isSampleInBounds(uvX: Float, uvY: Float): Boolean =
        uvX in 0f..1f && uvY in 0f..1f

    /** 像素针漏斗整体活跃强度（首尾严格归零，中段平滑达峰）。 */
    fun computeNeedleCascadeIntensity(progress: Float): Float {
        val p = clampProgress(progress)
        if (shouldSkipEffect(p)) return 0f
        return (smoothstep(IDLE_START_THRESHOLD, 0.16f, p) * (1f - smoothstep(STAGE2_END_PROGRESS, COMPLETION_ZERO_THRESHOLD, p)))
            .coerceIn(0f, 1f)
    }

    /**
     * 画框外围附加光晕强度：所有光核与棱镜光斑严格约束在内窗裁切区域内渲染，外围恒返回 `0f`。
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

    /** 构建绑定真实照片内容 `uContent` 的高亮度 RGB 棱镜丝绸漏斗 [RenderEffect]。 */
    fun createRenderEffect(
        shader: RuntimeShader,
        width: Float,
        height: Float,
        timeSeconds: Float,
        progress: Float,
        densityScale: Float = 1.0f,
        enableColorDitherGuard: Boolean = true,
        warmPaperMode: Boolean = false,
    ): RenderEffect {
        val safeDensity = if (densityScale.isFinite()) densityScale.coerceIn(0.45f, 1.0f) else 1.0f
        val safeTime = if (timeSeconds.isFinite()) timeSeconds else 0f
        shader.setFloatUniform("uResolution", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("uTime", safeTime)
        shader.setFloatUniform("uProgress", clampProgress(progress))
        shader.setFloatUniform("uDensityScale", safeDensity)
        shader.setFloatUniform("uDitherEnabled", if (enableColorDitherGuard) 1.0f else 0.0f)
        shader.setFloatUniform("uWarmPaperMode", if (warmPaperMode) 1.0f else 0.0f)
        return RenderEffect.createRuntimeShaderEffect(shader, "uContent")
    }

    /**
     * 安全构建高亮度 RGB 棱镜丝绸漏斗 [RenderEffect]：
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
        densityScale: Float = 1.0f,
        enableColorDitherGuard: Boolean = true,
        warmPaperMode: Boolean = false,
    ): RenderEffect? {
        if (shader == null || !isAgslSupported(sdkInt) || shouldSkipEffect(progress)) return null
        if (!width.isFinite() || !height.isFinite() || width <= 1f || height <= 1f) return null
        return runCatching {
            createRenderEffect(
                shader = shader,
                width = width,
                height = height,
                timeSeconds = timeSeconds,
                progress = progress,
                densityScale = densityScale,
                enableColorDitherGuard = enableColorDitherGuard,
                warmPaperMode = warmPaperMode,
            )
        }.getOrNull()
    }
}
