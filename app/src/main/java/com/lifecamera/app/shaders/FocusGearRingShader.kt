package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import org.intellij.lang.annotations.Language
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln

/**
 * 3D 珊瑚红手动对焦齿环纯 Kotlin 光学刻度映射契约（参考 Leica Summilux 镜头螺旋对焦标尺与 Halide Mark II）：
 * - 将归一化对焦位置 `normalized ∈ [0f, 1f]` 按摄影对焦螺旋的对数分布单调映射至真实对焦距离；
 * - 覆盖经典光学锚点：`0.15m` / `0.3m` / `0.6m` / `1.2m` / `3.0m` / `∞`；
 * - 配合等宽数字（`fontFeatureSettings = "tnum"`）确保旋转对焦时刻度读数零水平抖动。
 */
object FocusOpticalScaleContract {

    data class FocusOpticalAnchor(
        val normalized: Float,
        val distanceMeters: Float,
        val label: String,
    )

    const val MIN_DISTANCE_METERS: Float = 0.15f
    const val MAX_FINITE_DISTANCE_METERS: Float = 12.0f
    const val INFINITY_THRESHOLD: Float = 0.95f
    const val MIN_DISTANCE_LABEL: String = "0.15m"
    const val INFINITY_LABEL: String = "∞"

    /** 标准光学对焦刻度锚点（按归一化位置严格单调递增） */
    val OPTICAL_ANCHORS: List<FocusOpticalAnchor> = listOf(
        FocusOpticalAnchor(0.00f, 0.15f, "0.15m"),
        FocusOpticalAnchor(0.20f, 0.30f, "0.3m"),
        FocusOpticalAnchor(0.40f, 0.60f, "0.6m"),
        FocusOpticalAnchor(0.60f, 1.20f, "1.2m"),
        FocusOpticalAnchor(0.80f, 3.00f, "3.0m"),
        FocusOpticalAnchor(1.00f, Float.POSITIVE_INFINITY, INFINITY_LABEL),
    )

    /**
     * 将归一化对焦位置 [0f, 1f] 映射为真实对焦距离（单位：米；无穷远返回 [Float.POSITIVE_INFINITY]）。
     * 采用分段对数插值保证严格单调递增，并在标准锚点处精确命中。
     */
    fun distanceMeters(normalized: Float): Float {
        if (normalized.isNaN()) return MIN_DISTANCE_METERS
        val t = normalized.coerceIn(0f, 1f)
        if (t >= INFINITY_THRESHOLD) return Float.POSITIVE_INFINITY

        val finiteAnchors = OPTICAL_ANCHORS.dropLast(1)
        for (i in 0 until finiteAnchors.lastIndex) {
            val a = finiteAnchors[i]
            val b = finiteAnchors[i + 1]
            if (t <= b.normalized) {
                val localT = ((t - a.normalized) / (b.normalized - a.normalized)).coerceIn(0f, 1f)
                val logDist = ln(a.distanceMeters.toDouble()) +
                    (ln(b.distanceMeters.toDouble()) - ln(a.distanceMeters.toDouble())) * localT
                return exp(logDist).toFloat()
            }
        }

        // 0.80..0.95 区间由 3.0m 对数平滑过渡至 12.0m
        val tailAnchor = finiteAnchors.last()
        val tailT = ((t - tailAnchor.normalized) / (INFINITY_THRESHOLD - tailAnchor.normalized)).coerceIn(0f, 1f)
        val logDist = ln(tailAnchor.distanceMeters.toDouble()) +
            (ln(MAX_FINITE_DISTANCE_METERS.toDouble()) - ln(tailAnchor.distanceMeters.toDouble())) * tailT
        return exp(logDist).toFloat()
    }

    /**
     * 将归一化对焦位置 [0f, 1f] 格式化为真实摄影光学距离标签（如 `0.15m`、`0.3m`、`0.6m`、`1.2m`、`3.0m`、`∞`）。
     */
    fun formatDistanceLabel(normalized: Float): String {
        val meters = distanceMeters(normalized)
        if (meters.isInfinite()) return INFINITY_LABEL
        return when {
            meters < 0.25f -> String.format(Locale.US, "%.2fm", meters)
            meters < 10.0f -> String.format(Locale.US, "%.1fm", meters)
            else -> String.format(Locale.US, "%.0fm", meters)
        }
    }

    /**
     * 返回与当前归一化位置最接近的标准光学刻度锚点标签。
     */
    fun nearestAnchorLabel(normalized: Float): String {
        val t = if (normalized.isNaN()) 0f else normalized.coerceIn(0f, 1f)
        return OPTICAL_ANCHORS.minByOrNull { kotlin.math.abs(it.normalized - t) }?.label ?: MIN_DISTANCE_LABEL
    }
}

/**
 * AGSL 3D 珊瑚红手动对焦齿轮环物理 PBR 着色器 v2（Android 13+，`minSdk = 33`）：
 * - 对标 `(Not Boring) Camera`、Leica 红色阳极铝对焦环与 Teenage Engineering 精密旋钮工艺；
 * - 保留 24 颗外沿 3D 齿轮两段式 167ms 径向挤出（`uRingScale` / `uToothExtrusion` / `uRingAngleRad`）；
 * - 升级为**三段式 CNC 梯形齿槽解析法线**（`computeTrapezoidProfile`：齿顶微平台 + 左右斜切棱面 + 齿谷深暗 AO 缝）与圆柱/环面切空间正交基合成；
 * - 引入 **Google Filament GGX 各向异性微表面高光（`ggxAnisotropic`）**、细微阳极氧化喷砂微颗粒（`microBeadGrain`）与阳极氧化珊瑚红次表面温润暗部（杜绝发灰）；
 * - 接入陀螺仪倾角微光（`uTilt`）驱动方向主光与嵌入式 CNC 凹槽边缘接触环境光遮蔽（`slotContactAO`）；
 * - 接入 `0.018` 三角形概率密度分布（TPDF）OLED 暗部防色带抖动，零屏幕空间偏导，严格 Premultiplied Alpha 输出与 API 33 安全回退。
 */
object FocusGearRingShader {

    const val OLED_DITHER_AMPLITUDE: Float = 0.018f
    const val MIN_AGSL_SDK_INT: Int = 33

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uRingAngleRad;
        uniform float uToothExtrusion; // 0.0..1.0（两段式：0.15 -> 1.0 径向挤出）
        uniform float uRingScale;      // 0.0..1.05 整体缩放
        uniform float2 uTilt;          // -1.0..1.0 陀螺仪微倾角（驱动方向主光偏转）

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        float valueNoise(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            float2 u = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + float2(1.0, 0.0));
            float c = hash21(i + float2(0.0, 1.0));
            float d = hash21(i + float2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        // Google Filament GGX 各向异性微表面高光（D_GGX_Anisotropic * V_SmithGGXCorrelated_Anisotropic * F_Schlick）
        float3 ggxAnisotropic(
            float3 N,
            float3 T,
            float3 B,
            float3 V,
            float3 L,
            float roughT,
            float roughB,
            float3 F0
        ) {
            float3 H = normalize(L + V);
            float NoH = max(dot(N, H), 0.0);
            float NoV = max(dot(N, V), 0.001);
            float NoL = max(dot(N, L), 0.0);
            float VoH = max(dot(V, H), 0.0);
            float ToH = dot(T, H);
            float BoH = dot(B, H);

            float at = clamp(roughT * roughT, 0.020, 0.96);
            float ab = clamp(roughB * roughB, 0.020, 0.96);
            float a2 = at * ab;

            float3 v = float3(ab * ToH, at * BoH, a2 * NoH);
            float v2 = max(dot(v, v), 0.0001);
            float w2 = a2 / v2;
            float D = a2 * w2 * w2 * 0.31830989;

            float lambdaV = NoL * length(float3(at * dot(T, V), ab * dot(B, V), NoV));
            float lambdaL = NoV * length(float3(at * dot(T, L), ab * dot(B, L), NoL));
            float Vterm = 0.5 / max(lambdaV + lambdaL, 0.001);

            float om = clamp(1.0 - VoH, 0.0, 1.0);
            float pow5 = om * om * om * om * om;
            float3 F = F0 + (float3(1.0) - F0) * pow5;

            return D * Vterm * F * NoL;
        }

        // 三段式 CNC 铣削梯形齿槽解析斜率与齿谷深暗 AO 缝（齿顶微平台 + 左右斜切棱面 + 齿谷深暗缝）
        float2 computeTrapezoidProfile(float localCycle, float flatHalf, float bevelOuter) {
            float ac = abs(localCycle);
            float sgn = (localCycle >= 0.0) ? 1.0 : -1.0;
            float bevelMask = smoothstep(flatHalf - 0.03, flatHalf + 0.03, ac) *
                (1.0 - smoothstep(bevelOuter - 0.03, bevelOuter + 0.03, ac));
            float slope = -sgn * bevelMask * 0.92;
            float crevice = smoothstep(bevelOuter - 0.02, 0.48, ac);
            return float2(slope, crevice);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float minDim = min(res.x, res.y);
            float2 centered = (fragCoord - res * 0.5) / (minDim * 0.5);
            float scale = max(uRingScale, 0.001);
            float2 p = centered / scale;
            float2 tilt = clamp(uTilt, float2(-1.0, -1.0), float2(1.0, 1.0));

            float r = length(p);
            float angle = atan(p.y, p.x);
            float extrusion = clamp(uToothExtrusion, 0.0, 1.2);

            // 24 颗外沿 3D CNC 梯形齿轮径向波形
            float phase = (angle + uRingAngleRad) * 24.0;
            float toothWave = cos(phase);
            float localCycle = fract((phase / 6.2831853) + 0.5) - 0.5;
            float toothShape = smoothstep(-0.36, 0.42, toothWave);
            float toothHeight = 0.095 * extrusion * toothShape;

            float innerRadius = 0.64;
            float outerRadius = 0.84 + toothHeight;

            // 物理像素级抗锯齿环形遮罩
            float pxAa = clamp(1.35 / max(minDim * 0.5 * scale, 1.0), 0.004, 0.020);
            float outerAlpha = 1.0 - smoothstep(outerRadius - pxAa, outerRadius + pxAa, r);
            float innerAlpha = smoothstep(innerRadius - pxAa, innerRadius + pxAa, r);
            float ringAlpha = clamp(outerAlpha * innerAlpha, 0.0, 1.0);

            if (ringAlpha < 0.004) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            // 1. 圆柱/环面切空间正交基（ringN 环面拱起法线, ringT 沿圆周切线, ringB 沿径向副切线）
            float ringMid = (innerRadius + outerRadius) * 0.5;
            float halfBand = max((outerRadius - innerRadius) * 0.5, 0.01);
            float radialNorm = clamp((r - ringMid) / halfBand, -1.0, 1.0);
            float crownZ = sqrt(max(1.0 - radialNorm * radialNorm * 0.72, 0.08));

            float2 radialDir = (r > 0.001) ? (p / r) : float2(0.0, -1.0);
            float2 tangentDir = float2(-radialDir.y, radialDir.x);

            float3 ringN = normalize(float3(radialDir * (radialNorm * 0.68), crownZ));
            float3 ringT = normalize(float3(tangentDir, 0.0));
            float3 ringB = normalize(cross(ringN, ringT));

            // 2. 细微阳极氧化喷砂微颗粒（microBeadGrain）+ 环向精密车削微纹
            float fineBead = hash21(floor(fragCoord * 0.96) + float2(9.3, 21.7)) - 0.5;
            float medBead = valueNoise(fragCoord * 0.24) - 0.5;
            float latheSatin = sin((r * minDim * 0.5) * 1.65) * 0.5;
            float microBeadGrain = (fineBead * 0.62 + medBead * 0.38) * 0.065 + latheSatin * 0.014;

            // 3. 三段式 CNC 梯形对焦齿面解析法线合成（外沿齿冠与侧壁）
            float2 trapProf = computeTrapezoidProfile(localCycle, 0.16, 0.34);
            float toothZone = smoothstep(0.77, 0.85, r);
            float facetSlope = trapProf.x * toothZone * clamp(extrusion, 0.0, 1.0);
            float toothCrevice = trapProf.y * toothZone * clamp(extrusion, 0.0, 1.0);
            float3 milledNormal = normalize(
                ringN +
                ringT * (facetSlope * 0.95 + microBeadGrain * 0.22) +
                ringB * (microBeadGrain * 0.18)
            );

            // 4. 陀螺仪微倾角驱动方向主光 + 温润补光 + 视线方向
            float3 viewDir = normalize(float3(tilt.x * 0.12, tilt.y * 0.12, 1.0));
            float3 keyLight = normalize(float3(-0.52 + tilt.x * 0.26, -0.74 + tilt.y * 0.22, 0.66));
            float3 fillLight = normalize(float3(0.58 - tilt.x * 0.12, 0.48 - tilt.y * 0.10, 0.54));

            float ndotl = max(dot(milledNormal, keyLight), 0.0);
            float wrapDiffuse = clamp((dot(milledNormal, keyLight) + 0.38) / 1.38, 0.0, 1.0);
            float fillNdotl = max(dot(milledNormal, fillLight), 0.0);

            // 5. 阳极氧化珊瑚红材质色阶（#F86E75 核心 + 深珊瑚次表面温润暗部绝不发灰 + 缎光暖粉高光）
            float3 coralBase = float3(0.973, 0.431, 0.459);       // #F86E75
            float3 coralDeep = float3(0.596, 0.133, 0.184);       // 深阳极氧化绯红暗部（高饱和不发灰）
            float3 coralSubsurface = float3(0.840, 0.235, 0.285); // 齿间温润次表面反光
            float3 coralSpec = float3(1.000, 0.800, 0.816);       // 阳极铝金属缎面高光

            float3 col = mix(coralDeep, coralBase, clamp(0.24 + 0.56 * wrapDiffuse + 0.20 * crownZ, 0.0, 1.0));
            // 齿面背光侧叠加珊瑚次表面温润微漫反射，防止暗面脏灰
            col += coralSubsurface * (fillNdotl * 0.18 + (1.0 - ndotl) * 0.14 * crownZ);

            // 6. Google Filament GGX 各向异性微表面高光（沿齿环圆周拉丝方向呈现柔和金属缎光）
            float roughT = clamp(0.22 + 0.08 * toothZone + microBeadGrain * 0.35, 0.16, 0.48);
            float roughB = clamp(0.46 + 0.10 * (1.0 - toothZone), 0.26, 0.68);
            float3 f0Coral = mix(float3(0.76, 0.36, 0.39), float3(0.96, 0.68, 0.70), toothZone * 0.65);
            float3 anisoSpec = ggxAnisotropic(milledNormal, ringT, ringB, viewDir, keyLight, roughT, roughB, f0Coral);
            col += anisoSpec * coralSpec * (0.90 + 0.28 * toothZone);

            // 阳极氧化喷砂微颗粒反照率调制（缎面触感而非塑料亮面）
            col *= (1.0 + microBeadGrain * 0.55);

            // 外沿齿冠斜切棱面捕光与齿谷深暗 AO 缝
            float toothRidgeLit = clamp(0.5 + 0.5 * (-sin(phase)) * clamp(extrusion, 0.0, 1.0), 0.0, 1.0);
            col = mix(col, mix(coralDeep * 0.85, coralSpec, toothRidgeLit), toothZone * 0.26);
            col *= (1.0 - toothCrevice * 0.38);

            // 7. 嵌入式 CNC 凹槽边缘接触环境光遮蔽（slotContactAO：内外槽口深邃压暗，让齿环真正嵌于黑曜石槽内）
            float innerSlotAo = 1.0 - smoothstep(innerRadius, innerRadius + 0.055, r);
            float outerSlotAo = smoothstep(outerRadius - 0.042, outerRadius, r) * (1.0 - toothZone * 0.45);
            float slotContactAO = clamp(innerSlotAo * 0.76 + outerSlotAo * 0.34 + toothCrevice * 0.22, 0.0, 0.90);
            col = mix(col, coralDeep * 0.26, slotContactAO * 0.62);

            // 8. 顶部正中 12 点钟纯白精密激光蚀刻基准刻线
            float topMark = smoothstep(0.032, 0.008, abs(p.x)) * step(0.0, -p.y) *
                smoothstep(0.66, 0.72, r) * (1.0 - smoothstep(0.79, 0.82, r));
            col = mix(col, float3(0.985, 0.985, 0.992), topMark * 0.90);

            // 9. 0.018 TPDF（三角形概率密度分布）OLED 暗部防色带抖动
            float n1 = hash21(floor(fragCoord) + float2(17.0, 31.0));
            float n2 = hash21(floor(fragCoord) + float2(53.0, 23.0));
            float dither = (n1 - n2) * (0.018 * 0.25);
            col = clamp(col + float3(dither), 0.0, 1.0);

            // 严格执行 Premultiplied Alpha 输出，消除 24 齿抗锯齿边缘珊瑚红发光毛边
            return half4(half3(clamp(col, 0.0, 1.0) * ringAlpha), half(ringAlpha));
        }
    """

    /**
     * 判断当前系统版本是否支持 AGSL `RuntimeShader`（Android 13 / API 33+）。
     */
    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= MIN_AGSL_SDK_INT

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    /**
     * API 33 以下安全回退构造入口：不支持时返回 `null` 由调用方优雅回退至原生 Canvas 绘制。
     */
    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? {
        if (!isAgslSupported(sdkInt)) return null
        return runCatching { RuntimeShader(SOURCE) }.getOrNull()
    }
}
