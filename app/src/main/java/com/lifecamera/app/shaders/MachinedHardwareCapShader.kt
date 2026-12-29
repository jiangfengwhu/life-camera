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
 * - 左上 1.5px 锐利微倒角高光环（支持激活态琥珀金边高亮）
 * - 井内向下实体投影（随 uPressed 动态收紧，营造真实 3mm 物理键程下沉感）
 * - 严禁 dFdx/dFdy，输出严格 Premultiplied Alpha
 */
object MachinedGraphiteCapShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uPressed;      // 0.0..1.0 按压键程下沉进度
        uniform float uHighlighted;  // 0.0..1.0 激活态金边高亮（如 M 模式）

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 center = res * 0.5;
            float minDim = min(res.x, res.y);
            float capRadius = minDim * 0.44;
            float press = clamp(uPressed, 0.0, 1.0);
            float highlight = clamp(uHighlighted, 0.0, 1.0);

            // 1. 井内向下实体投影（按压时投影距离与扩散同步收紧）
            float shadowShiftY = mix(minDim * 0.068, minDim * 0.022, press);
            float2 shadowVec = fragCoord - (center + float2(0.0, shadowShiftY));
            float shadowDist = length(shadowVec) - capRadius * 0.99;
            float shadowAlpha = (1.0 - smoothstep(-1.0, minDim * 0.075, shadowDist)) * mix(0.76, 0.52, press);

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

            float3 graphiteLit = float3(0.302, 0.290, 0.310);   // #4D4A4F
            float3 graphiteDark = float3(0.220, 0.208, 0.227);  // #38353A
            float3 capCol = mix(graphiteDark, graphiteLit, clamp(0.28 + ndotl * 0.72, 0.0, 1.0));

            // 极克制同心精密车削微纹（改用物理像素频率消除低密度屏摩尔纹）
            float latheRings = sin(r * 1.45) * 0.5 + 0.5;
            float ringMask = smoothstep(0.14, 0.88, normR) * (1.0 - smoothstep(0.90, 0.99, normR));
            capCol += float3((latheRings - 0.5) * 0.018 * ringMask);

            // 顶部中心柔和棚拍漫反射
            float topSheen = pow(clamp(ndotl, 0.0, 1.0), 4.5) * (1.0 - 0.32 * press);
            capCol += float3(0.095, 0.090, 0.102) * topSheen;

            // 左上 1.5px 锐利微倒角高光环
            float rimBand = smoothstep(capRadius - 2.3, capRadius - 1.1, r) *
                (1.0 - smoothstep(capRadius - 0.5, capRadius + 0.6, r));
            float2 rimDir = (r > 0.001) ? (rel / r) : float2(0.0, -1.0);
            float topLeftArc = pow(clamp(dot(rimDir, normalize(float2(-0.48, -0.88))), 0.0, 1.0), 1.45);
            float3 rimColor = mix(
                float3(0.92, 0.90, 0.94),
                float3(0.988, 0.686, 0.012), // 激活态琥珀金边 #FCAF03
                highlight
            );
            capCol += rimColor * (rimBand * (0.28 + 0.52 * topLeftArc) * (1.0 - 0.28 * press));

            // 按压时整体略收暗 8% 增强入坑深度
            capCol *= (1.0 - 0.08 * press);

            // Premultiplied Alpha 合成（圆帽叠在井内投影之上）
            float outAlpha = clamp(capAlpha + shadowAlpha * (1.0 - capAlpha), 0.0, 1.0);
            float3 premulRgb = capCol * capAlpha + float3(0.01, 0.005, 0.015) * (shadowAlpha * (1.0 - capAlpha));
            return half4(half3(clamp(premulRgb, 0.0, 1.0)), half(outAlpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

/**
 * 右上闪光灯烈焰橙亚克力次表面散射内腔 AGSL 着色器：
 * - 关闭态：深黑哑光凹槽（#0A080C）与内壁微 AO
 * - 开启态：半透明发光烈焰橙亚克力次表面散射内腔
 *   （左亮 #FF8A3D → 核心 #FF4916 → 右侧深红槽壁 #DB0F05 + 顶部 #FFD8BA 内壁柔光）
 * - 实时计算石墨滑钮（`uPuckCenterY`）投射在橙色亚克力腔体上的真实方向阴影
 * - 严禁 dFdx/dFdy，输出严格 Premultiplied Alpha
 */
object FlameAcrylicFlashCavityShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uFlashOnProgress;  // 0.0（关）..1.0（烈焰橙点亮）
        uniform float uPuckCenterY;      // 0.0..1.0 石墨滑钮中心纵向归一化位置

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

            // 1. 关闭态：深黑哑光凹槽（#0A080C）
            float3 offCol = float3(0.039, 0.031, 0.047); // #0A080C
            float offAo = smoothstep(0.0, 0.65, innerDepth);
            offCol *= (0.72 + 0.28 * offAo);
            offCol += float3(0.020, 0.018, 0.024) * smoothstep(0.55, 0.0, uv.y) * (1.0 - offAo * 0.6);

            // 2. 开启态：半透明发光烈焰橙亚克力次表面散射内腔
            float3 leftBright = float3(1.000, 0.541, 0.239); // #FF8A3D
            float3 coreFlame  = float3(1.000, 0.286, 0.086); // #FF4916
            float3 rightWall  = float3(0.859, 0.059, 0.020); // #DB0F05
            float3 topGlow    = float3(1.000, 0.847, 0.729); // #FFD8BA

            // 左右横跨亚克力透光渐变（左亮 -> 核心 -> 右侧深红槽壁）
            float3 onCol = mix(leftBright, coreFlame, smoothstep(0.08, 0.56, uv.x));
            onCol = mix(onCol, rightWall, smoothstep(0.52, 0.96, uv.x));

            // 顶部内壁次表面柔光（#FFD8BA）与中心透光鼓包
            float topSoftGlow = exp(-pow(uv.y / 0.26, 2.0)) * (0.45 + 0.55 * (1.0 - uv.x * 0.4));
            float centerSss = exp(-pow((uv.x - 0.38) / 0.42, 2.0)) * (0.65 + 0.35 * innerDepth);
            onCol = mix(onCol, topGlow, clamp(topSoftGlow * 0.58, 0.0, 0.72));
            onCol += float3(0.16, 0.07, 0.02) * centerSss;

            // 槽壁边缘自然压深形成亚克力折射厚度
            float wallThickness = smoothstep(0.0, 0.35, innerDepth);
            onCol *= (0.74 + 0.26 * wallThickness);

            float3 col = mix(offCol, onCol, onProg);

            // 3. 石墨滑钮投射在腔体上的真实方向阴影（随 uPuckCenterY 实时联动）
            float puckRadiusPx = res.x * 0.45;
            float2 puckCenterPx = float2(res.x * 0.5, clamp(uPuckCenterY, 0.0, 1.0) * res.y);
            // 顶部偏左主光 → 阴影略向右下偏移
            float2 castCenterPx = puckCenterPx + float2(res.x * 0.045, res.x * 0.13);
            float distFromCast = length(fragCoord - castCenterPx);
            float castShadow = 1.0 - smoothstep(puckRadiusPx * 0.65, puckRadiusPx * 1.32, distFromCast);
            float shadowWeight = mix(0.42, 0.62, onProg);
            col *= (1.0 - castShadow * shadowWeight);

            // Premultiplied Alpha 输出
            float3 premulRgb = clamp(col, 0.0, 1.0) * cavityAlpha;
            return half4(half3(premulRgb), half(cavityAlpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

/**
 * 底部居中超大陶瓷白 `+` 快门微拱瓷釉穹顶 AGSL 着色器：
 * - 暖白瓷釉高光（#FAF7FA）→ 象牙陶瓷中调（#E7E4E8）→ 冷灰瓷底弧影（#CBC8CE）
 * - 外缘 2px 瓷釉高光环 + 右下微暖瓷器次表面反光（隐约呼应右侧琥珀滚轮）
 * - 深坑方向投影（随 uPressed 下沉动态收紧）
 * - 严禁 dFdx/dFdy，输出严格 Premultiplied Alpha
 */
object CeramicShutterDomeShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uPressed;   // 0.0..1.0 按压键程
        uniform float uAmberGlow; // 0.0..1.35 右侧琥珀滚轮实时 GI 反光强度

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 center = res * 0.5;
            float minDim = min(res.x, res.y);
            float press = clamp(uPressed, 0.0, 1.0);

            float domeRadius = minDim * 0.465;

            // 1. 深坑方向投影（按压时投影收紧下沉）
            float shadowOffsetY = mix(minDim * 0.042, minDim * 0.014, press);
            float shadowOffsetX = mix(minDim * 0.008, minDim * 0.003, press);
            float2 shadowVec = fragCoord - (center + float2(shadowOffsetX, shadowOffsetY));
            float shadowDist = length(shadowVec) - domeRadius * 0.99;
            float shadowAlpha = (1.0 - smoothstep(-1.5, minDim * 0.055, shadowDist)) * mix(0.76, 0.48, press);

            // 2. 陶瓷穹顶本体
            float2 domeCenter = center + float2(0.0, press * minDim * 0.018);
            float2 rel = fragCoord - domeCenter;
            float r = length(rel);
            float normR = r / max(domeRadius, 1.0);
            float domeAlpha = 1.0 - smoothstep(domeRadius - 0.9, domeRadius + 0.9, r);

            // 微拱瓷釉法线
            float domeZ = sqrt(max(1.0 - clamp(normR * normR, 0.0, 0.96) * 0.42, 0.16));
            float2 nXY = (r > 0.001) ? (rel / max(domeRadius, 1.0)) * 0.38 : float2(0.0);
            float3 normal = normalize(float3(nXY, domeZ));

            float3 keyLight = normalize(float3(-0.32, -0.78, 0.54));
            float ndotl = clamp(dot(normal, keyLight), 0.0, 1.0);

            // 暖白瓷釉高光 (#FAF7FA) -> 象牙陶瓷中调 (#E7E4E8) -> 冷灰瓷底弧影 (#CBC8CE)
            float3 ceramicHighlight = float3(0.980, 0.969, 0.980); // #FAF7FA
            float3 ceramicMid       = float3(0.906, 0.894, 0.910); // #E7E4E8
            float3 ceramicShadow    = float3(0.796, 0.784, 0.808); // #CBC8CE

            float vGrad = clamp((rel.y / max(domeRadius, 1.0)) * 0.5 + 0.5, 0.0, 1.0);
            float3 col = mix(ceramicHighlight, ceramicMid, smoothstep(0.04, 0.62, vGrad));
            col = mix(col, ceramicShadow, smoothstep(0.56, 1.0, vGrad));

            // 顶部偏左棚拍瓷釉软高光（按压时微衰减 35%）
            float2 specCenter = float2(-0.14, -0.34);
            float specDist = length((rel / max(domeRadius, 1.0)) - specCenter);
            float glazeSpec = exp(-specDist * specDist * 2.8) * (1.0 - 0.35 * press);
            col = mix(col, float3(1.0, 0.996, 1.0), clamp(glazeSpec * 0.55 + pow(ndotl, 6.0) * 0.16, 0.0, 0.75));

            // 外缘 2px 瓷釉高光环
            float rimBand = smoothstep(domeRadius - 2.6, domeRadius - 1.3, r) *
                (1.0 - smoothstep(domeRadius - 0.4, domeRadius + 0.6, r));
            float2 rimDir = (r > 0.001) ? (rel / r) : float2(0.0, -1.0);
            float topRimWeight = clamp(dot(rimDir, normalize(float2(-0.25, -0.97))) * 0.5 + 0.5, 0.0, 1.0);
            col += float3(1.0, 0.992, 1.0) * (rimBand * (0.20 + 0.46 * topRimWeight) * (1.0 - 0.30 * press));

            // 右下微暖瓷器次表面反光（实时联动右侧琥珀滚轮 GI 呼吸）
            float amberBounceFacing = pow(clamp(dot(rimDir, normalize(float2(0.86, 0.48))), 0.0, 1.0), 1.8);
            float edgeFalloff = smoothstep(0.45, 0.98, normR);
            float liveAmberGlow = clamp(uAmberGlow, 0.0, 1.35);
            col += float3(1.000, 0.600, 0.180) * (amberBounceFacing * edgeFalloff * (0.040 + 0.095 * liveAmberGlow));

            // 按压时轻微沉暗增加立体键程感
            col *= (1.0 - 0.055 * press);

            // Premultiplied Alpha 合成
            float outAlpha = clamp(domeAlpha + shadowAlpha * (1.0 - domeAlpha), 0.0, 1.0);
            float3 premulRgb = clamp(col, 0.0, 1.0) * domeAlpha +
                float3(0.015, 0.008, 0.020) * (shadowAlpha * (1.0 - domeAlpha));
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
