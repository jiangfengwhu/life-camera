package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import org.intellij.lang.annotations.Language

/**
 * 精密车削哑光石墨金属盖帽/端盖 AGSL PBR 着色器 v2（Android 13+，`minSdk = 33`）：
 * - 用于左上双圆键、右上闪光灯滑钮、左下变焦滑钮；
 * - 升级为**同心圆 CNC 车削微刀纹（Concentric Lathe Micro-Grooves）** + 切空间法线微扰；
 * - 引入 **Google Filament GGX 各向异性旋光高光（`ggxAnisotropic` / `anisoRadialHighlight`）**，随陀螺仪微倾（`uTilt`）呈现真实车床拉丝蝴蝶结扫光；
 * - 强化精密 45° 外沿倒角冷银捕光（`chamferRim`，激活态平滑切换为琥珀金边 `#FCAF03`）与底部装配槽深邃接触 AO（`slotContactAO`）；
 * - 井内向下实体投影随 `uPressed` 动态收紧，营造真实 3mm 物理键程下沉感；
 * - 接入 `0.018` TPDF OLED 暗部防色带抖动，零屏幕空间偏导，严格 Premultiplied Alpha 输出与 API 33 安全回退。
 */
object MachinedGraphiteCapShader {

    const val OLED_DITHER_AMPLITUDE: Float = 0.018f
    const val MIN_AGSL_SDK_INT: Int = 33

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uPressed;      // 0.0..1.0 按压键程下沉进度
        uniform float uHighlighted;  // 0.0..1.0 激活态金边高亮（如 M 模式 / 变焦拖拽）
        uniform float2 uTilt;        // -1.0..1.0 陀螺仪微倾角（驱动旋光高光与倒角捕光）

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        // Google Filament GGX 各向异性微表面高光（同心圆拉丝金属旋光）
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

            float at = clamp(roughT * roughT, 0.022, 0.96);
            float ab = clamp(roughB * roughB, 0.022, 0.96);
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

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 center = res * 0.5;
            float minDim = min(res.x, res.y);
            float capRadius = minDim * 0.44;
            float press = clamp(uPressed, 0.0, 1.0);
            float highlight = clamp(uHighlighted, 0.0, 1.0);
            float2 tilt = clamp(uTilt, float2(-1.0, -1.0), float2(1.0, 1.0));

            // 1. 井内向下实体投影（按压时投影距离与扩散同步收紧）
            float shadowShiftY = mix(minDim * 0.068, minDim * 0.020, press);
            float2 shadowVec = fragCoord - (center + float2(0.0, shadowShiftY));
            float shadowDist = length(shadowVec) - capRadius * 0.99;
            float shadowAlpha = (1.0 - smoothstep(-1.0, minDim * 0.072, shadowDist)) * mix(0.82, 0.60, press);

            // 2. 石墨圆帽本体（按压时略微下移）
            float2 capCenter = center + float2(0.0, press * minDim * 0.028);
            float2 rel = fragCoord - capCenter;
            float r = length(rel);
            float normR = r / max(capRadius, 1.0);

            float capAlpha = 1.0 - smoothstep(capRadius - 0.9, capRadius + 0.9, r);

            // 微凸球面正交切空间（capN 法线, capT 同心圆切向拉丝方向, capB 径向刀纹方向）
            float domeZ = sqrt(max(1.0 - clamp(normR * normR, 0.0, 0.96) * 0.46, 0.14));
            float2 radialDir = (r > 0.001) ? (rel / r) : float2(0.0, -1.0);
            float2 tangentDir = float2(-radialDir.y, radialDir.x);
            float2 nXY = (r > 0.001) ? (rel / max(capRadius, 1.0)) * 0.40 : float2(0.0);

            // 同心圆 CNC 车削微刀纹（保留物理像素频率 sin(r * 1.45) 消除低密度屏摩尔纹，叠加高频车削微沟）
            float latheRings = sin(r * 1.45) * 0.5 + 0.5;
            float fineGroove = sin(r * 3.10 + 0.6) * 0.5;
            float ringMask = smoothstep(0.10, 0.86, normR) * (1.0 - smoothstep(0.88, 0.98, normR));
            float latheMicroGrooves = ((latheRings - 0.5) * 0.72 + fineGroove * 0.28) * ringMask;
            float grooveSlope = cos(r * 1.45) * 0.085 * ringMask;

            float3 capN = normalize(float3(nXY + radialDir * grooveSlope, domeZ));
            float3 capT = normalize(float3(tangentDir, 0.0));
            float3 capB = normalize(cross(capN, capT));

            // 陀螺仪微倾驱动方向主光与视线
            float3 viewDir = normalize(float3(tilt.x * 0.12, tilt.y * 0.12, 1.0));
            float3 lightDir = normalize(float3(-0.44 + tilt.x * 0.24, -0.72 + tilt.y * 0.20, 0.53));
            float ndotl = clamp(dot(capN, lightDir), 0.0, 1.0);
            float wrapDiffuse = clamp((dot(capN, lightDir) + 0.34) / 1.34, 0.0, 1.0);

            // 精工拉丝银阳极铝基色（#EFF1F5 -> #D6DAE2）
            float3 silverLit = float3(0.937, 0.945, 0.961);    // #EFF1F5
            float3 silverDark = float3(0.820, 0.835, 0.863);   // #D1D5DC
            float3 capCol = mix(silverDark, silverLit, clamp(0.26 + wrapDiffuse * 0.74, 0.0, 1.0));

            // 叠合同心车削微刀纹反照率起伏
            capCol += float3(latheMicroGrooves * 0.032);

            // Google Filament GGX 各向异性旋光高光（沿同心切线平滑、径向粗糙，自然形成车床旋光蝴蝶结）
            float roughT = clamp(0.19 + 0.05 * press, 0.14, 0.42);
            float roughB = clamp(0.56 + 0.08 * ringMask, 0.34, 0.78);
            float3 f0Silver = mix(float3(0.80, 0.82, 0.86), float3(1.00, 0.62, 0.50), highlight * 0.45);
            float3 anisoRadialHighlight = ggxAnisotropic(capN, capT, capB, viewDir, lightDir, roughT, roughB, f0Silver);
            capCol += anisoRadialHighlight * float3(0.98, 0.98, 1.00) * (0.28 * (1.0 - 0.30 * press));

            // 顶部中心柔和棚拍漫反射与菲涅尔掠射微光
            float topSheen = pow(clamp(ndotl, 0.0, 1.0), 4.0) * (1.0 - 0.32 * press);
            float fresnel = pow(clamp(1.0 - max(dot(capN, viewDir), 0.0), 0.0, 1.0), 3.2);
            capCol += float3(0.065, 0.065, 0.070) * topSheen;
            capCol += float3(0.12, 0.12, 0.14) * (fresnel * 0.22 * (1.0 - 0.25 * press));

            // 精密 45° 外沿倒角亮银捕光（chamferRim，激活态切换为活力柔和珊瑚橘 #FF7E6B）
            float rimBand = smoothstep(capRadius - 2.4, capRadius - 1.05, r) *
                (1.0 - smoothstep(capRadius - 0.45, capRadius + 0.65, r));
            float2 catchLightDir = normalize(float2(-0.36 + tilt.x * 0.22, -0.93 + tilt.y * 0.18));
            float topLeftArc = pow(clamp(dot(radialDir, catchLightDir), 0.0, 1.0), 1.35);
            float3 rimColor = mix(
                float3(1.00, 0.99, 0.98),       // 亮银白倒角捕光
                float3(1.000, 0.494, 0.420),    // 激活态柔和珊瑚橘 #FF7E6B
                highlight
            );
            float chamferRim = rimBand * (0.28 + 0.56 * topLeftArc) * (1.0 - 0.26 * press);
            capCol = mix(capCol, rimColor, clamp(chamferRim * mix(0.55, 0.92, highlight), 0.0, 0.95));

            // 底部装配槽轻柔接触环境光遮蔽（slotContactAO）
            float bottomSeatDir = clamp(dot(radialDir, normalize(float2(0.24, 0.97))), 0.0, 1.0);
            float edgeSeat = smoothstep(0.80, 1.0, normR);
            float slotContactAO = clamp(edgeSeat * (0.22 + 0.34 * bottomSeatDir) * mix(0.75, 1.15, press), 0.0, 0.65);
            capCol *= (1.0 - slotContactAO * 0.26);

            // 按压时整体略收暗 8% 增强入坑键程深度
            capCol *= (1.0 - 0.08 * press);

            // 0.018 TPDF OLED 暗部防色带抖动
            float n1 = hash21(floor(fragCoord) + float2(7.0, 19.0));
            float n2 = hash21(floor(fragCoord) + float2(31.0, 11.0));
            capCol = clamp(capCol + float3((n1 - n2) * (0.018 * 0.25)), 0.0, 1.0);

            // Premultiplied Alpha 合成（圆帽叠在井内投影之上）
            float outAlpha = clamp(capAlpha + shadowAlpha * (1.0 - capAlpha), 0.0, 1.0);
            float3 premulRgb = capCol * capAlpha + float3(0.008, 0.004, 0.012) * (shadowAlpha * (1.0 - capAlpha));
            return half4(half3(clamp(premulRgb, 0.0, 1.0)), half(outAlpha));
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

/**
 * 右上闪光灯烈焰橙亚克力次表面散射内腔 AGSL 着色器：
 * - 关闭态：深黑哑光凹槽（#0A080C）与强化深凹轨道槽 AO
 * - 开启态：半透明发光烈焰橙亚克力次表面散射内腔 + 内部炽橙微辉光
 *   （左亮 #FF8A3D → 核心 #FF4916 → 右侧深红槽壁 #DB0F05 + 顶部 #FFD8BA 内壁柔光）
 * - 实时计算石墨滑钮（`uPuckCenterY`）投射在橙色亚克力腔体上的真实方向阴影
 * - 零屏幕空间偏导，0.018 OLED 暗部防色带抖动，输出严格 Premultiplied Alpha
 */
object FlameAcrylicFlashCavityShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uFlashOnProgress;  // 0.0（关）..1.0（烈焰橙点亮）
        uniform float uPuckCenterY;      // 0.0..1.0 石墨滑钮中心纵向归一化位置

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        float sdCapsuleBox(float2 p, float2 b, float r) {
            float2 q = abs(p) - b + float2(r);
            return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float2 halfRes = res * 0.5;
            float2 p = fragCoord - halfRes;
            float radius = min(halfRes.x, halfRes.y);

            float d = sdCapsuleBox(p, halfRes, radius);
            float cavityAlpha = 1.0 - smoothstep(-0.75, 0.75, d);
            if (cavityAlpha < 0.002) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            float onProg = clamp(uFlashOnProgress, 0.0, 1.0);
            float innerDepth = max(-d, 0.0) / max(radius, 1.0);

            // 1. 关闭态：深黑哑光轨道凹槽（#08070B）+ 强化深凹轨道槽壁 AO
            float3 offCol = float3(0.031, 0.027, 0.043); // #08070B
            float offAo = smoothstep(0.0, 0.72, innerDepth);
            float topWallAo = exp(-uv.y * 5.2) * 0.42;
            offCol *= (0.64 + 0.36 * offAo) * (1.0 - topWallAo);
            offCol += float3(0.022, 0.020, 0.028) * smoothstep(0.55, 0.0, uv.y) * (1.0 - offAo * 0.6);

            // 2. 开启态：半透明发光烈焰橙亚克力次表面散射内腔 + 内部炽橙微辉光
            float3 leftBright = float3(1.000, 0.565, 0.255); // #FF9041
            float3 coreFlame  = float3(1.000, 0.294, 0.086); // #FF4B16
            float3 rightWall  = float3(0.840, 0.055, 0.020); // #D60E05
            float3 topGlow    = float3(1.000, 0.875, 0.755); // #FFDFC1

            // 左右横跨亚克力透光渐变（左亮 -> 核心 -> 右侧深红槽壁）
            float3 onCol = mix(leftBright, coreFlame, smoothstep(0.08, 0.56, uv.x));
            onCol = mix(onCol, rightWall, smoothstep(0.52, 0.96, uv.x));

            // 顶部内壁次表面柔光与中心炽橙微辉光鼓包
            float topSoftGlow = exp(-pow(uv.y / 0.28, 2.0)) * (0.48 + 0.52 * (1.0 - uv.x * 0.38));
            float centerSss = exp(-pow((uv.x - 0.42) / 0.40, 2.0)) * exp(-pow((uv.y - 0.28) / 0.36, 2.0)) * (0.62 + 0.38 * innerDepth);
            onCol = mix(onCol, topGlow, clamp(topSoftGlow * 0.62, 0.0, 0.76));
            onCol += float3(0.24, 0.11, 0.03) * centerSss;

            // 槽壁边缘自然压深形成亚克力折射厚度与深凹轨道 AO
            float wallThickness = smoothstep(0.0, 0.38, innerDepth);
            onCol *= (0.68 + 0.32 * wallThickness);

            float3 col = mix(offCol, onCol, onProg);

            // 3. 石墨滑钮投射在腔体上的真实方向阴影（随 uPuckCenterY 实时联动）
            float puckRadiusPx = res.x * 0.45;
            float2 puckCenterPx = float2(res.x * 0.5, clamp(uPuckCenterY, 0.0, 1.0) * res.y);
            float2 castCenterPx = puckCenterPx + float2(res.x * 0.045, res.x * 0.13);
            float distFromCast = length(fragCoord - castCenterPx);
            float castShadow = 1.0 - smoothstep(puckRadiusPx * 0.62, puckRadiusPx * 1.34, distFromCast);
            float shadowWeight = mix(0.48, 0.68, onProg);
            col *= (1.0 - castShadow * shadowWeight);

            // 0.018 OLED 三角形抖动防色带
            float n1 = hash21(floor(fragCoord) + float2(19.0, 37.0));
            float n2 = hash21(floor(fragCoord) + float2(41.0, 13.0));
            col = clamp(col + float3((n1 - n2) * (0.018 * 0.25)), 0.0, 1.0);

            // Premultiplied Alpha 输出
            float3 premulRgb = clamp(col, 0.0, 1.0) * cavityAlpha;
            return half4(half3(premulRgb), half(cavityAlpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? {
        if (!MachinedGraphiteCapShader.isAgslSupported(sdkInt)) return null
        return runCatching { RuntimeShader(SOURCE) }.getOrNull()
    }
}

/**
 * 底部居中超大陶瓷白 `+` 快门微拱瓷釉穹顶 AGSL 着色器：
 * - 温润釉面瓷器高光（#F3F4F6 / #FAF9FB）→ 象牙陶瓷中调（#E7E5EA）→ 冷灰瓷底弧影（#C9C7CE）
 * - 球面微拱 GGX 釉面清漆高光 + 外缘 2px 瓷釉捕光环 + 右下微暖瓷器次表面反光（隐约呼应右侧琥珀滚轮）
 * - 深坑接触方向投影（随 uPressed 物理下沉动态收紧加深）
 * - 零屏幕空间偏导，0.018 OLED 防色带抖动，输出严格 Premultiplied Alpha
 */
object CeramicShutterDomeShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uPressed;   // 0.0..1.0 按压键程
        uniform float uAmberGlow; // 0.0..1.35 右侧琥珀滚轮实时 GI 反光强度

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 center = res * 0.5;
            float minDim = min(res.x, res.y);
            float press = clamp(uPressed, 0.0, 1.0);

            float domeRadius = minDim * 0.465;

            // 1. 深坑方向投影（按压时物理下沉，槽底阴影收紧加深）
            float shadowOffsetY = mix(minDim * 0.044, minDim * 0.012, press);
            float shadowOffsetX = mix(minDim * 0.008, minDim * 0.002, press);
            float shadowSpread = mix(minDim * 0.056, minDim * 0.028, press);
            float2 shadowVec = fragCoord - (center + float2(shadowOffsetX, shadowOffsetY));
            float shadowDist = length(shadowVec) - domeRadius * 0.99;
            float shadowAlpha = (1.0 - smoothstep(-1.5, shadowSpread, shadowDist)) * mix(0.78, 0.86, press);

            // 2. 陶瓷穹顶本体
            float2 domeCenter = center + float2(0.0, press * minDim * 0.020);
            float2 rel = fragCoord - domeCenter;
            float r = length(rel);
            float normR = r / max(domeRadius, 1.0);
            float domeAlpha = 1.0 - smoothstep(domeRadius - 0.9, domeRadius + 0.9, r);

            // 微拱球面瓷釉法线
            float domeZ = sqrt(max(1.0 - clamp(normR * normR, 0.0, 0.96) * 0.46, 0.14));
            float2 nXY = (r > 0.001) ? (rel / max(domeRadius, 1.0)) * 0.42 : float2(0.0);
            float3 normal = normalize(float3(nXY, domeZ));

            float3 keyLight = normalize(float3(-0.30, -0.78 + press * 0.10, 0.56));
            float3 viewDir = float3(0.0, 0.0, 1.0);
            float3 halfVec = normalize(keyLight + viewDir);
            float ndotl = clamp(dot(normal, keyLight), 0.0, 1.0);
            float ndoth = clamp(dot(normal, halfVec), 0.0, 1.0);
            float fresnel = pow(clamp(1.0 - max(dot(normal, viewDir), 0.0), 0.0, 1.0), 3.0);

            // 温润釉面瓷器色阶：#F3F4F6 釉面高光 -> 象牙陶瓷中调 -> 冷灰瓷底弧影
            float3 ceramicHighlight = float3(0.953, 0.957, 0.965); // #F3F4F6
            float3 ceramicMid       = float3(0.898, 0.894, 0.908); // 温润象牙瓷釉
            float3 ceramicShadow    = float3(0.778, 0.772, 0.798); // 冷灰瓷底弧影

            float vGrad = clamp((rel.y / max(domeRadius, 1.0)) * 0.5 + 0.5, 0.0, 1.0);
            float3 col = mix(ceramicHighlight, ceramicMid, smoothstep(0.04, 0.62, vGrad));
            col = mix(col, ceramicShadow, smoothstep(0.54, 1.0, vGrad));

            // 球面微拱清漆高光（柔光包络 + 紧致瓷釉镜面中心，按压时衰减 35%）
            float2 specCenter = float2(-0.14, -0.34);
            float specDist = length((rel / max(domeRadius, 1.0)) - specCenter);
            float glazeSpec = exp(-specDist * specDist * 2.9) * (1.0 - 0.35 * press);
            float clearcoatTight = pow(ndoth, 28.0) * (1.0 - 0.40 * press);
            col = mix(col, float3(1.0, 0.998, 1.0), clamp(glazeSpec * 0.52 + clearcoatTight * 0.34 + pow(ndotl, 5.0) * 0.14, 0.0, 0.82));

            // 外缘 2px 瓷釉微拱高光环 + 边缘菲涅尔掠射
            float rimBand = smoothstep(domeRadius - 2.6, domeRadius - 1.2, r) *
                (1.0 - smoothstep(domeRadius - 0.4, domeRadius + 0.6, r));
            float2 rimDir = (r > 0.001) ? (rel / r) : float2(0.0, -1.0);
            float topRimWeight = clamp(dot(rimDir, normalize(float2(-0.22, -0.97))) * 0.5 + 0.5, 0.0, 1.0);
            col += float3(1.0, 0.996, 1.0) * (rimBand * (0.24 + 0.50 * topRimWeight) * (1.0 - 0.30 * press));
            col += float3(0.98, 0.98, 1.00) * (fresnel * 0.06 * topRimWeight);

            // 外缘沉入 CNC 圆槽的接触微暗边（按压时收紧）
            float seatRimAo = smoothstep(0.86, 1.0, normR) * mix(0.10, 0.22, press);
            col *= (1.0 - seatRimAo);

            // 右下微暖瓷器次表面反光（实时联动右侧琥珀滚轮 GI 呼吸）
            float amberBounceFacing = pow(clamp(dot(rimDir, normalize(float2(0.86, 0.48))), 0.0, 1.0), 1.8);
            float edgeFalloff = smoothstep(0.45, 0.98, normR);
            float liveAmberGlow = clamp(uAmberGlow, 0.0, 1.35);
            col += float3(1.000, 0.600, 0.180) * (amberBounceFacing * edgeFalloff * (0.040 + 0.095 * liveAmberGlow));

            // 按压时轻微沉暗增加立体键程感
            col *= (1.0 - 0.065 * press);

            // 0.018 OLED 三角形抖动防色带
            float n1 = hash21(floor(fragCoord) + float2(23.0, 41.0));
            float n2 = hash21(floor(fragCoord) + float2(59.0, 17.0));
            col = clamp(col + float3((n1 - n2) * (0.018 * 0.25)), 0.0, 1.0);

            // Premultiplied Alpha 合成
            float outAlpha = clamp(domeAlpha + shadowAlpha * (1.0 - domeAlpha), 0.0, 1.0);
            float3 premulRgb = clamp(col, 0.0, 1.0) * domeAlpha +
                float3(0.012, 0.008, 0.018) * (shadowAlpha * (1.0 - domeAlpha));
            return half4(half3(clamp(premulRgb, 0.0, 1.0)), half(outAlpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? {
        if (!MachinedGraphiteCapShader.isAgslSupported(sdkInt)) return null
        return runCatching { RuntimeShader(SOURCE) }.getOrNull()
    }
}

/**
 * 精密车削哑光石墨圆帽按键修饰符（零每帧分配复用 `RuntimeShader`，支持陀螺仪 `uTilt` 与 API 33 以下安全回退）。
 */
fun Modifier.machinedGraphiteCap(
    pressedProvider: () -> Float = { 0f },
    highlighted: Boolean = false,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
): Modifier = composed {
    val shader = remember { MachinedGraphiteCapShader.createRuntimeShaderOrNull() }
    val brush = remember(shader) { shader?.let(::ShaderBrush) }
    drawWithCache {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val radius = size.minDimension * 0.44f
        val center = Offset(w * 0.5f, h * 0.5f)
        val fallbackBrush = if (brush == null) {
            Brush.radialGradient(
                colors = listOf(Color(0xFF524F57), Color(0xFF312F35)),
                center = Offset(center.x - radius * 0.25f, center.y - radius * 0.25f),
                radius = radius * 1.4f,
            )
        } else {
            null
        }
        val rimStroke = Stroke(width = 1.dp.toPx())
        onDrawBehind {
            if (shader != null && brush != null) {
                shader.setFloatUniform("uResolution", w, h)
                shader.setFloatUniform("uPressed", pressedProvider().coerceIn(0f, 1f))
                shader.setFloatUniform("uHighlighted", if (highlighted) 1f else 0f)
                shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
                drawRect(brush = brush)
            } else if (fallbackBrush != null) {
                drawCircle(
                    brush = fallbackBrush,
                    radius = radius,
                    center = center,
                )
                drawCircle(
                    color = if (highlighted) Color(0xFFFCAF03) else Color(0xFFEBEAF2).copy(alpha = 0.45f),
                    radius = radius,
                    center = center,
                    style = rimStroke,
                )
            }
        }
    }
}

/**
 * 右上闪光灯烈焰橙亚克力次表面散射内腔修饰符（支持 API 33 以下安全回退）。
 */
fun Modifier.flameAcrylicFlashCavity(
    flashOnProgressProvider: () -> Float,
    puckCenterYFractionProvider: () -> Float,
): Modifier = composed {
    val shader = remember { FlameAcrylicFlashCavityShader.createRuntimeShaderOrNull() }
    val brush = remember(shader) { shader?.let(::ShaderBrush) }
    drawBehind {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        if (shader != null && brush != null) {
            shader.setFloatUniform("uResolution", w, h)
            shader.setFloatUniform("uFlashOnProgress", flashOnProgressProvider().coerceIn(0f, 1f))
            shader.setFloatUniform("uPuckCenterY", puckCenterYFractionProvider().coerceIn(0f, 1f))
            drawRect(brush = brush)
        } else {
            val onProg = flashOnProgressProvider().coerceIn(0f, 1f)
            val corner = CornerRadius(minOf(w, h) * 0.5f, minOf(w, h) * 0.5f)
            drawRoundRect(
                color = if (onProg > 0.5f) Color(0xFFFF4B16) else Color(0xFF08070B),
                cornerRadius = corner,
            )
        }
    }
}

/**
 * 底部居中超大陶瓷白 `+` 快门瓷釉穹顶修饰符（支持 API 33 以下安全回退）。
 */
fun Modifier.ceramicShutterDome(
    pressedProvider: () -> Float = { 0f },
    amberGlowProvider: () -> Float = { 0.68f },
): Modifier = composed {
    val shader = remember { CeramicShutterDomeShader.createRuntimeShaderOrNull() }
    val brush = remember(shader) { shader?.let(::ShaderBrush) }
    drawWithCache {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val radius = size.minDimension * 0.465f
        val center = Offset(w * 0.5f, h * 0.5f)
        val fallbackBrush = if (brush == null) {
            Brush.verticalGradient(
                colors = listOf(Color(0xFFF3F4F6), Color(0xFFE5E3E8), Color(0xFFC9C7CE)),
            )
        } else {
            null
        }
        onDrawBehind {
            if (shader != null && brush != null) {
                shader.setFloatUniform("uResolution", w, h)
                shader.setFloatUniform("uPressed", pressedProvider().coerceIn(0f, 1f))
                shader.setFloatUniform("uAmberGlow", amberGlowProvider().coerceIn(0f, 1.35f))
                drawRect(brush = brush)
            } else if (fallbackBrush != null) {
                drawCircle(
                    brush = fallbackBrush,
                    radius = radius,
                    center = center,
                )
            }
        }
    }
}
