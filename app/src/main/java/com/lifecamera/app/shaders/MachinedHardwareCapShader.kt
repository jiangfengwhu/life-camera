package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 精密车削哑光石墨圆帽按键 AGSL 着色器：
 * - 用于左上双圆键、右上闪光灯滑钮、左下变焦滑钮
 * - 微凸球面明暗（#4D4A4F → #38353A）+ 极克制同心精密车削微纹（Lathe Micro-Rings）
 * - 左上 1.5px 锐利微倒角高光环（支持激活态琥珀金边高亮）与顶沿清漆捕光
 * - 井内向下实体投影（随 uPressed 动态收紧，营造真实 3mm 物理键程下沉感）
 * - 零屏幕空间偏导，0.018 OLED 暗部防色带抖动，输出严格 Premultiplied Alpha
 */
object MachinedGraphiteCapShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uPressed;      // 0.0..1.0 按压键程下沉进度
        uniform float uHighlighted;  // 0.0..1.0 激活态金边高亮（如 M 模式）

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 center = res * 0.5;
            float minDim = min(res.x, res.y);
            float capRadius = minDim * 0.44;
            float press = clamp(uPressed, 0.0, 1.0);
            float highlight = clamp(uHighlighted, 0.0, 1.0);

            // 1. 井内向下实体投影（按压时投影距离与扩散同步收紧）
            float shadowShiftY = mix(minDim * 0.068, minDim * 0.020, press);
            float2 shadowVec = fragCoord - (center + float2(0.0, shadowShiftY));
            float shadowDist = length(shadowVec) - capRadius * 0.99;
            float shadowAlpha = (1.0 - smoothstep(-1.0, minDim * 0.072, shadowDist)) * mix(0.80, 0.58, press);

            // 2. 石墨圆帽本体（按压时略微下移）
            float2 capCenter = center + float2(0.0, press * minDim * 0.028);
            float2 rel = fragCoord - capCenter;
            float r = length(rel);
            float normR = r / max(capRadius, 1.0);

            float capAlpha = 1.0 - smoothstep(capRadius - 0.9, capRadius + 0.9, r);

            // 微凸球面法线与左上主光
            float domeZ = sqrt(max(1.0 - clamp(normR * normR, 0.0, 0.96) * 0.48, 0.12));
            float2 nXY = (r > 0.001) ? (rel / max(capRadius, 1.0)) * 0.42 : float2(0.0);
            float3 normal = normalize(float3(nXY, domeZ));
            float3 lightDir = normalize(float3(-0.46, -0.74, 0.49));
            float ndotl = clamp(dot(normal, lightDir), 0.0, 1.0);

            float3 graphiteLit = float3(0.314, 0.304, 0.328);   // #504D54
            float3 graphiteDark = float3(0.204, 0.196, 0.214);  // #343237
            float3 capCol = mix(graphiteDark, graphiteLit, clamp(0.26 + ndotl * 0.74, 0.0, 1.0));

            // 极克制同心精密车削微纹（改用物理像素频率消除低密度屏摩尔纹）
            float latheRings = sin(r * 1.45) * 0.5 + 0.5;
            float ringMask = smoothstep(0.14, 0.88, normR) * (1.0 - smoothstep(0.90, 0.99, normR));
            capCol += float3((latheRings - 0.5) * 0.020 * ringMask);

            // 顶部中心柔和棚拍漫反射
            float topSheen = pow(clamp(ndotl, 0.0, 1.0), 4.2) * (1.0 - 0.32 * press);
            capCol += float3(0.105, 0.102, 0.116) * topSheen;

            // 左上与顶沿 1.5px 锐利微倒角捕光环
            float rimBand = smoothstep(capRadius - 2.3, capRadius - 1.1, r) *
                (1.0 - smoothstep(capRadius - 0.5, capRadius + 0.6, r));
            float2 rimDir = (r > 0.001) ? (rel / r) : float2(0.0, -1.0);
            float topLeftArc = pow(clamp(dot(rimDir, normalize(float2(-0.36, -0.93))), 0.0, 1.0), 1.38);
            float3 rimColor = mix(
                float3(0.94, 0.93, 0.97),
                float3(0.988, 0.686, 0.012), // 激活态琥珀金边 #FCAF03
                highlight
            );
            capCol += rimColor * (rimBand * (0.30 + 0.58 * topLeftArc) * (1.0 - 0.28 * press));

            // 按压时整体略收暗 8% 增强入坑深度
            capCol *= (1.0 - 0.08 * press);

            // 0.018 OLED 三角形抖动防色带
            float n1 = hash21(floor(fragCoord) + float2(7.0, 19.0));
            float n2 = hash21(floor(fragCoord) + float2(31.0, 11.0));
            capCol = clamp(capCol + float3((n1 - n2) * (0.018 * 0.25)), 0.0, 1.0);

            // Premultiplied Alpha 合成（圆帽叠在井内投影之上）
            float outAlpha = clamp(capAlpha + shadowAlpha * (1.0 - capAlpha), 0.0, 1.0);
            float3 premulRgb = capCol * capAlpha + float3(0.008, 0.004, 0.012) * (shadowAlpha * (1.0 - capAlpha));
            return half4(half3(clamp(premulRgb, 0.0, 1.0)), half(outAlpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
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
}

/**
 * 精密车削哑光石墨圆帽按键修饰符。
 */
fun Modifier.machinedGraphiteCap(
    pressedProvider: () -> Float = { 0f },
    highlighted: Boolean = false,
): Modifier = composed {
    val shader = remember { MachinedGraphiteCapShader.createRuntimeShader() }
    val brush = remember(shader) { ShaderBrush(shader) }
    drawBehind {
        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("uPressed", pressedProvider().coerceIn(0f, 1f))
        shader.setFloatUniform("uHighlighted", if (highlighted) 1f else 0f)
        drawRect(brush = brush)
    }
}

/**
 * 右上闪光灯烈焰橙亚克力次表面散射内腔修饰符。
 */
fun Modifier.flameAcrylicFlashCavity(
    flashOnProgressProvider: () -> Float,
    puckCenterYFractionProvider: () -> Float,
): Modifier = composed {
    val shader = remember { FlameAcrylicFlashCavityShader.createRuntimeShader() }
    val brush = remember(shader) { ShaderBrush(shader) }
    drawBehind {
        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("uFlashOnProgress", flashOnProgressProvider().coerceIn(0f, 1f))
        shader.setFloatUniform("uPuckCenterY", puckCenterYFractionProvider().coerceIn(0f, 1f))
        drawRect(brush = brush)
    }
}

/**
 * 底部居中超大陶瓷白 `+` 快门瓷釉穹顶修饰符。
 */
fun Modifier.ceramicShutterDome(
    pressedProvider: () -> Float = { 0f },
    amberGlowProvider: () -> Float = { 0.68f },
): Modifier = composed {
    val shader = remember { CeramicShutterDomeShader.createRuntimeShader() }
    val brush = remember(shader) { ShaderBrush(shader) }
    drawBehind {
        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("uPressed", pressedProvider().coerceIn(0f, 1f))
        shader.setFloatUniform("uAmberGlow", amberGlowProvider().coerceIn(0f, 1.35f))
        drawRect(brush = brush)
    }
}
