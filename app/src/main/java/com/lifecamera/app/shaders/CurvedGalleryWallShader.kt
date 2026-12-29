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

            // 柔化上下边界过渡，让星空穹顶、曲面展墙与暗镜地面呈建筑级自然衔接
            float aaTop = max(5.0 / res.y, 0.0045);
            float aaBottom = max(3.5 / res.y, 0.0030);
            float insideWall = smoothstep(wallTopY - aaTop, wallTopY + aaTop * 1.4, uv.y) *
                               (1.0 - smoothstep(wallBottomY - aaBottom, wallBottomY + aaBottom * 1.2, uv.y));

            float3 outRgb = float3(0.0);
            float outAlpha = 0.0;
            float devBoost = clamp(uDevelopGlow, 0.0, 1.0);

            // 2. 墙面本体渲染（深炭黑微肌理艺术馆立面 + 同步旋转建筑分缝 + 穹顶轨道锥形洗墙聚光）
            if (insideWall > 0.001) {
                float wallV = clamp((uv.y - wallTopY) / max(wallBottomY - wallTopY, 0.01), 0.0, 1.0);

                // 纯黑曜石炭灰展墙基底（中心受光微暖炭黑 #121216 → 两侧沿曲率弯折沉入 #040406）
                float3 wallSideDark = float3(0.014, 0.014, 0.018);
                float3 wallCenterLit = float3(0.062, 0.062, 0.072);
                float3 wallBase = mix(wallSideDark, wallCenterLit, cylCurveShade);

                // 2A. 博物馆锥形洗墙聚光（自顶部中央射灯向下张开锥角，精准洒落在中央 3D 画框顶部倒角与周边墙面）
                float coneHalfWidth = mix(0.075, 0.44, pow(wallV, 0.85));
                float centerTheta = thetaLocal - uTilt.x * 0.035;
                float radialCone = exp(-pow(centerTheta / max(coneHalfWidth, 0.04), 2.0) * 1.85);
                float verticalConeFalloff = smoothstep(0.0, 0.07, wallV) * exp(-wallV * 1.95);
                float museumConeWash = radialCone * verticalConeFalloff;

                // 次级环形洗墙光（随柱面各展位分布，赋予左右弯曲墙面柔和光韵）
                float slotLocalPhase = fract((wallAngle / thetaStepRad) + 0.5) - 0.5;
                float sideConeHalf = mix(0.11, 0.34, wallV);
                float sideSpotWash = exp(-pow(slotLocalPhase / max(sideConeHalf, 0.06), 2.0) * 2.2) *
                                     exp(-wallV * 2.8) * (0.22 + 0.78 * cylCurveShade);

                // 顶部暗槽洗墙泛光
                float topWash = exp(-wallV * 3.4) * (0.30 + 0.70 * cylCurveShade);

                // 暖中性美术馆高显指射灯光谱（#FFF4E2 微暖白）
                float3 spotTint = float3(0.108, 0.103, 0.098);
                float3 warmAccent = float3(0.125, 0.108, 0.082);
                wallBase += float3(0.036, 0.036, 0.042) * topWash;
                wallBase += spotTint * (museumConeWash * (0.82 + devBoost * 0.62));
                wallBase += float3(0.042, 0.041, 0.044) * (sideSpotWash * 0.45);
                wallBase += warmAccent * (museumConeWash * (0.14 + devBoost * 0.18));

                // 同步旋转的建筑墙面立面分缝与极克制立柱微光（位于画框两侧 ±0.5 格处）
                float panelCoord = (wallAngle / thetaStepRad) + 0.5;
                float panelDist = abs(fract(panelCoord) - 0.5);
                float seamHalfW = 0.011 / max(cylCos, 0.25);
                float seamGroove = 1.0 - smoothstep(0.0, seamHalfW, panelDist);
                float seamEdgeLight = smoothstep(seamHalfW, seamHalfW * 2.4, panelDist) *
                                      (1.0 - smoothstep(seamHalfW * 2.4, seamHalfW * 5.2, panelDist));

                // 建筑分缝深槽压暗 + 槽边极细腻射灯微光
                wallBase *= (1.0 - seamGroove * 0.56 * (0.35 + 0.65 * cylCurveShade));
                wallBase += float3(0.044, 0.043, 0.048) * (seamEdgeLight * 0.34 * cylCurveShade * (1.0 - wallV * 0.52));

                // 中腰暗线腰线凹槽（极克制的现代美术馆横向护墙微缝，沿弯曲墙面自然延展）
                float dadoDist = abs(wallV - 0.85);
                float dadoLine = 1.0 - smoothstep(0.0, 0.0042, dadoDist);
                wallBase *= (1.0 - dadoLine * 0.30);

                // 细腻建筑涂料微肌理（随圆柱角度 wallAngle 同步旋转，绝不粘在屏幕上！）
                float2 plasterUv = float2(wallAngle * 38.0, wallV * 46.0);
                float grain = (wallPlasterGrain(plasterUv) - 0.5) * 0.013 * (0.3 + 0.7 * cylCurveShade);
                wallBase += float3(grain);

                // 墙面上下沿柔和建筑暗影（贴近顶部射灯凹槽与底部踢脚接缝的 AO）
                float topCoveAo = 1.0 - exp(-wallV * 20.0) * 0.44;
                float bottomBaseAo = 1.0 - exp(-(1.0 - wallV) * 18.0) * 0.48;
                wallBase *= topCoveAo * bottomBaseAo;

                outRgb += wallBase * insideWall;
                outAlpha = max(outAlpha, insideWall * 0.94);
            }

            // 3. 顶部环形弧形檐口 + 穹顶射灯轨道微光点（柔化与劳斯莱斯星空顶的过渡，形成真实轨道射灯阵列）
            float distTop = uv.y - wallTopY;
            float trackLight = (0.24 + 0.76 * cylCurveShade);

            // 上方极柔过渡暗槽阴影，消除弧线与星空顶之间的生硬切割
            float upperCoveSoft = exp(-pow((distTop + 0.012) / 0.022, 2.0)) * smoothstep(0.004, -0.010, distTop);
            outAlpha = clamp(outAlpha + upperCoveSoft * 0.22, 0.0, 1.0);

            // 细腻环形金属射灯轨道线与微弱向下漫反射光晕
            float corniceCore = exp(-pow(distTop / 0.0032, 2.0));
            float corniceGlow = exp(-pow((distTop - 0.008) / 0.022, 2.0)) * smoothstep(-0.012, 0.005, distTop);
            float3 corniceColor = float3(0.20, 0.198, 0.215) * (corniceCore * 0.52 * trackLight) +
                                  float3(0.10, 0.098, 0.108) * (corniceGlow * 0.42 * trackLight);

            // 顶部环形射灯轨道微光点：
            // 3A. 中央主聚光灯头微光点（精准位于中央 3D 画框正上方轨道处）
            float heroLampX = (thetaLocal - uTilt.x * 0.035) * 4.8;
            float heroLampY = distTop * 95.0;
            float heroLampDist2 = heroLampX * heroLampX + heroLampY * heroLampY;
            float heroLampCore = exp(-heroLampDist2 * 2.8);
            float heroLampHalo = exp(-heroLampDist2 * 0.35) * 0.32;

            // 3B. 随圆柱旋转的轨道辅助射灯微点（每格画框顶部中央 1 枚克制微光灯珠）
            float trackSlotPhase = fract((wallAngle / thetaStepRad) + 0.5) - 0.5;
            float railLampX = trackSlotPhase * (14.0 * max(cylCos, 0.32));
            float railLampY = distTop * 115.0;
            float railLampDist2 = railLampX * railLampX + railLampY * railLampY;
            float trackLampGlint = exp(-railLampDist2 * 3.2) * (0.28 + 0.72 * cylCurveShade);

            float3 lampWarmWhite = float3(1.000, 0.960, 0.890); // #FFF5E3
            float3 trackLampColor = lampWarmWhite * (heroLampCore * 0.58 + heroLampHalo * 0.26 + trackLampGlint * 0.42);

            outRgb += corniceColor + trackLampColor;
            outAlpha = clamp(
                outAlpha + corniceCore * 0.48 * trackLight + corniceGlow * 0.20 +
                    (heroLampCore + trackLampGlint) * 0.52,
                0.0,
                1.0
            );

            // 4. 底部环形弧形踢脚线与暗黑抛光美术馆地面（垂直衰减微光倒影，构建三段式空间纵深）
            float distBottom = uv.y - wallBottomY;
            float baseboardCore = exp(-pow(distBottom / 0.0028, 2.0));
            float floorBand = smoothstep(wallBottomY - aaBottom, wallBottomY + 0.008, uv.y);
            float floorDepth = clamp((uv.y - wallBottomY) / max(1.0 - wallBottomY, 0.05), 0.0, 1.0);

            // 踢脚极细暗香槟金属棱线 + 贴地压暗 AO
            float3 baseboardColor = float3(0.21, 0.198, 0.185) * (baseboardCore * 0.46 * trackLight);
            outRgb += baseboardColor;
            outAlpha = clamp(outAlpha + baseboardCore * 0.46 * trackLight, 0.0, 1.0);

            // 暗黑抛光美术馆地面 + 垂直衰减微光倒影（承接中央 3D 画框与穹顶聚光柔和倒影）
            if (floorBand > 0.001) {
                float floorContactAo = 1.0 - exp(-floorDepth * 26.0) * 0.36;
                float floorCurveAtten = (0.14 + 0.86 * cylCurveShade);

                // 基础暗镜抛光黑石材地面（近踢脚微承壁光 → 向前方渐深至 #010102 纯黑）
                float ambientWallBounce = exp(-floorDepth * 4.6) * floorCurveAtten;
                float3 floorBase = mix(
                    float3(0.004, 0.004, 0.006),
                    float3(0.026, 0.026, 0.032),
                    ambientWallBounce
                );

                // 中央 3D 画框与聚光束在暗镜地面上的柔和垂直衰减倒影
                float centerReflTheta = thetaLocal - uTilt.x * 0.022;
                float mirrorFloorReflect = exp(-centerReflTheta * centerReflTheta * 3.8) *
                                           exp(-floorDepth * 2.85) *
                                           smoothstep(0.0, 0.08, floorDepth);
                float3 reflTint = float3(0.082, 0.080, 0.086) * (0.72 + devBoost * 0.55) +
                                  float3(0.048, 0.040, 0.028) * (0.32 + devBoost * 0.25);
                floorBase += reflTint * mirrorFloorReflect;

                // 地面同步承接弯曲墙面立柱分缝微弱拉长倒影（随 uWallPhase 同步旋转）
                float panelCoordF = (wallAngle / thetaStepRad) + 0.5;
                float seamRefl = 1.0 - smoothstep(0.0, 0.048, abs(fract(panelCoordF) - 0.5));
                floorBase += float3(0.018, 0.017, 0.020) * (seamRefl * exp(-floorDepth * 3.6) * floorCurveAtten * 0.48);

                // 地面前景细腻抛光光泽微粒
                float floorMicro = (wallPlasterGrain(float2(wallAngle * 24.0, floorDepth * 16.0)) - 0.5) * 0.005;
                floorBase = max(floorBase * floorContactAo + float3(floorMicro), float3(0.0));

                outRgb += floorBase * floorBand;
                outAlpha = clamp(outAlpha + floorBand * 0.92, 0.0, 1.0);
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
