package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 沉浸式环形弯曲美术馆展墙（Curved Cylindrical Gallery Wall）AGSL 着色器：
 * - 严守 Android 13+ AGSL 生产红线：minSdk = 33、零 dFdx/dFdy、严格 Premultiplied Alpha、8-bit 抖动；
 * - 位于纯黑劳斯莱斯星空顶下方，构建一条真实可见的连续圆柱形弧面美术馆展墙：
 *   1. 顶部环形弧线穹顶檐口（Curved Cornice）与柔和射灯轨道洗墙光带，清晰分隔纯黑星空顶与弯曲展墙；
 *   2. 深炭黑微肌理艺术馆墙面本体（中心受顶置射灯柔和照亮、向左右两侧沿圆柱曲率自然弯折渐暗）；
 *   3. 随水平滑动 uWallPhase（与画框同角速度 36°/格）同步旋转的透视墙面立面分缝与立柱微光，
 *      采用 sin(theta) 真实圆柱透视间距（中央宽、两侧收窄），一眼建立环绕建筑空间感；
 *   4. 底部环形弧线踢脚线（Curved Baseboard）与暗夜抛光石材地面的微弱弧形反射光带。
 */
object CurvedGalleryWallShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uWallPhase;
        uniform float2 uTilt;
        uniform float uDimAmount;
        uniform float uDevelopGlow;

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        // 细腻艺术馆微纹理石灰炭黑墙面噪点
        float wallPlasterGrain(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            float2 u = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + float2(1.0, 0.0));
            float c = hash21(i + float2(0.0, 1.0));
            float d = hash21(i + float2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;

            // 归一化水平坐标 xNorm ∈ [-1, 1]，向左右两侧沿圆柱内壁弯折
            float xNorm = (uv.x - 0.5) * 2.0;
            float x2 = xNorm * xNorm;
            float tiltShiftX = uTilt.x * 0.025;
            float tiltShiftY = uTilt.y * 0.012;

            // 1. 环形圆柱展墙的上下透视弧线边界（观众位于圆柱中心环视内壁：顶部向下微拱、底部向上微拱，呈强烈环绕透视）
            float topArchBase = 0.145 + tiltShiftY;
            float topArchCurve = 0.058 * x2;
            float wallTopY = topArchBase + topArchCurve;

            float bottomArchBase = 0.865 + tiltShiftY * 0.5;
            float bottomArchCurve = 0.056 * x2;
            float wallBottomY = bottomArchBase - bottomArchCurve;

            // 柱面视角映射：将屏幕水平坐标反投影到圆柱内壁真实角度 theta（弧度）
            // 与 CylindricalWallPhysics.THETA_STEP_DEG = 36° (= 0.6283185 rad) 严格同角速度同步旋转
            float viewSin = clamp((xNorm + tiltShiftX) * 0.80, -0.96, 0.96);
            float thetaLocal = asin(viewSin);
            float thetaStepRad = 0.6283185; // 36 deg
            float wallAngle = thetaLocal + uWallPhase * thetaStepRad;

            // 柱面余弦光照衰减（中央正对观众最亮，向左右弯折处按圆柱曲率自然衰减入暗）
            float cylCos = clamp(cos(thetaLocal * 1.15), 0.08, 1.0);
            float cylCurveShade = pow(cylCos, 1.55);

            // 软边界过渡（避免任何硬切锯齿）
            float aaY = max(1.5 / res.y, 0.0012);
            float insideWall = smoothstep(wallTopY - aaY, wallTopY + aaY * 1.5, uv.y) *
                               (1.0 - smoothstep(wallBottomY - aaY * 1.5, wallBottomY + aaY, uv.y));

            float3 outRgb = float3(0.0);
            float outAlpha = 0.0;

            // 2. 墙面本体渲染（深炭黑微肌理艺术馆立面 + 同步旋转建筑分缝 + 顶置射灯柱面洗墙光）
            if (insideWall > 0.001) {
                float wallV = clamp((uv.y - wallTopY) / max(wallBottomY - wallTopY, 0.01), 0.0, 1.0);

                // 深炭黑艺术馆展墙基底（中心受光微暖炭灰 #14151B → 两侧沿曲率弯折沉入 #050508）
                float3 wallSideDark = float3(0.018, 0.019, 0.024);
                float3 wallCenterLit = float3(0.072, 0.074, 0.088);
                float3 wallBase = mix(wallSideDark, wallCenterLit, cylCurveShade);

                // 顶部射灯轨道向下的弧形洗墙光（Center Spotlight Wash）
                float topWash = exp(-wallV * 3.1) * (0.35 + 0.65 * cylCurveShade);
                float centerCone = exp(-thetaLocal * thetaLocal * 2.8) * exp(-pow(wallV - 0.32, 2.0) * 3.6);
                float devBoost = clamp(uDevelopGlow, 0.0, 1.0);
                wallBase += float3(0.048, 0.049, 0.058) * topWash;
                wallBase += float3(0.042, 0.042, 0.050) * (centerCone * (1.0 + devBoost * 0.75));
                wallBase += float3(0.110, 0.095, 0.068) * (centerCone * devBoost * 0.14);

                // 同步旋转的建筑墙面立面分缝与极克制立柱微光（每格画框间距 1 块宽幅建筑展板，位于画框两侧 ±0.5 格处）
                float panelCoord = (wallAngle / thetaStepRad) + 0.5;
                float panelDist = abs(fract(panelCoord) - 0.5);
                // 圆柱透视下分缝线宽随 cylCos 自然收窄
                float seamHalfW = 0.012 / max(cylCos, 0.25);
                float seamGroove = 1.0 - smoothstep(0.0, seamHalfW, panelDist);
                float seamEdgeLight = smoothstep(seamHalfW, seamHalfW * 2.4, panelDist) *
                                      (1.0 - smoothstep(seamHalfW * 2.4, seamHalfW * 5.2, panelDist));

                // 建筑分缝深槽压暗 + 槽边极细腻射灯微光
                wallBase *= (1.0 - seamGroove * 0.58 * (0.35 + 0.65 * cylCurveShade));
                wallBase += float3(0.046, 0.047, 0.056) * (seamEdgeLight * 0.34 * cylCurveShade * (1.0 - wallV * 0.55));

                // 中腰暗线腰线凹槽（极克制的现代美术馆横向护墙微缝，沿弯曲墙面自然延展）
                float dadoDist = abs(wallV - 0.84);
                float dadoLine = 1.0 - smoothstep(0.0, 0.0045, dadoDist);
                wallBase *= (1.0 - dadoLine * 0.32);

                // 细腻建筑涂料微肌理（随圆柱角度 wallAngle 同步旋转，绝不粘在屏幕上！）
                float2 plasterUv = float2(wallAngle * 38.0, wallV * 46.0);
                float grain = (wallPlasterGrain(plasterUv) - 0.5) * 0.014 * (0.3 + 0.7 * cylCurveShade);
                wallBase += float3(grain);

                // 墙面上下沿柔和建筑暗影（贴近顶部檐口凹槽与底部踢脚接缝的 AO）
                float topCoveAo = 1.0 - exp(-wallV * 24.0) * 0.42;
                float bottomBaseAo = 1.0 - exp(-(1.0 - wallV) * 20.0) * 0.46;
                wallBase *= topCoveAo * bottomBaseAo;

                outRgb += wallBase * insideWall;
                outAlpha = max(outAlpha, insideWall * 0.94);
            }

            // 3. 顶部环形弧线穹顶檐口与暗藏射灯轨道线（在星空顶与弯曲展墙交界处形成清晰的建筑弧线！）
            float distTop = uv.y - wallTopY;
            float corniceCore = exp(-pow(distTop / 0.0038, 2.0));
            float corniceGlow = exp(-pow((distTop - 0.006) / 0.018, 2.0)) * smoothstep(-0.008, 0.004, distTop);
            float trackLight = (0.28 + 0.72 * cylCurveShade);
            float3 corniceColor = float3(0.24, 0.245, 0.28) * (corniceCore * 0.62 * trackLight) +
                                  float3(0.11, 0.112, 0.13) * (corniceGlow * 0.45 * trackLight);
            outRgb += corniceColor;
            outAlpha = clamp(outAlpha + corniceCore * 0.55 * trackLight + corniceGlow * 0.22, 0.0, 1.0);

            // 4. 底部环形弧线踢脚线与抛光暗夜地面微弱弧形反射光带
            float distBottom = uv.y - wallBottomY;
            float baseboardCore = exp(-pow(distBottom / 0.0032, 2.0));
            float floorBand = smoothstep(wallBottomY - aaY, wallBottomY + 0.006, uv.y);
            float floorDepth = clamp((uv.y - wallBottomY) / max(1.0 - wallBottomY, 0.05), 0.0, 1.0);

            // 踢脚微光金属棱线
            float3 baseboardColor = float3(0.20, 0.205, 0.235) * (baseboardCore * 0.52 * trackLight);
            outRgb += baseboardColor;
            outAlpha = clamp(outAlpha + baseboardCore * 0.50 * trackLight, 0.0, 1.0);

            // 底部抛光深石材地面 + 弧形展墙微弱倒影光带
            if (floorBand > 0.001) {
                float floorReflect = exp(-floorDepth * 4.2) * (0.18 + 0.82 * cylCurveShade);
                float3 floorBase = mix(float3(0.006, 0.006, 0.009), float3(0.036, 0.037, 0.045), floorReflect);
                // 地面微弱承接立面分缝倒影，随 uWallPhase 同步旋转
                float panelCoordF = (wallAngle / thetaStepRad) + 0.5;
                float seamRefl = 1.0 - smoothstep(0.0, 0.045, abs(fract(panelCoordF) - 0.5));
                floorBase += float3(0.016, 0.016, 0.020) * (seamRefl * floorReflect * 0.45);
                outRgb += floorBase * floorBand;
                outAlpha = clamp(outAlpha + floorBand * 0.88, 0.0, 1.0);
            }

            // 下拉相机时的自然压暗 + 8-bit 抖动防色带
            float dim = clamp(uDimAmount, 0.0, 0.65);
            outRgb *= (1.0 - dim);

            float dither = (hash21(floor(fragCoord) + float2(11.0, 29.0)) - 0.5) * (1.0 / 255.0);
            outRgb = clamp(outRgb + float3(dither * outAlpha), 0.0, 1.0);

            float alpha = clamp(outAlpha, 0.0, 1.0);
            float3 premulRgb = outRgb * alpha;
            return half4(half3(premulRgb), half(alpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

/**
 * 沉浸式环形弯曲美术馆展墙背景层（叠于纯黑劳斯莱斯星空顶之上、3D 画框之下，随水平滑动同角速度旋转）。
 */
fun Modifier.curvedGalleryWallOverlay(
    wallPhase: Float,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    dimAmount: Float = 0f,
    developGlow: Float = 0f,
): Modifier = composed {
    val shader = remember { CurvedGalleryWallShader.createRuntimeShader() }
    val brush = remember(shader) { ShaderBrush(shader) }
    drawBehind {
        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("uWallPhase", wallPhase)
        shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
        shader.setFloatUniform("uDimAmount", dimAmount.coerceIn(0f, 0.65f))
        shader.setFloatUniform("uDevelopGlow", developGlow.coerceIn(0f, 1f))
        drawRect(brush = brush)
    }
}
