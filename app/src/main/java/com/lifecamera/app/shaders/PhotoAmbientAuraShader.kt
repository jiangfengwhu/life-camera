package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 照片主色环境光晕视差散射（Photo-Chromatic Ambient Aura Parallax Scatter）原生 AGSL 着色器 v2：
 * - 严守 Android 13+ AGSL 生产红线：minSdk = 33、零 dFdx/dFdy、严格 Premultiplied Alpha、API 33 安全回退；
 * - 叠于 `#010102` 纯黑劳斯莱斯星空顶之上、3D 扇形照片卡组之下；
 * - 对标 Shadertoy / Apple Music / Glass / Cosmos 环境光色散射美学：
 *   1. 新增 `uParallaxOffset` 与 `uSwipeVelocity` 平滑视差输入，水平滑动 3D 照片卡组时 3 个非对称散射光瓣
 *      呈现分层景深视差滞后流动，宛如真实画框背投灯在丝绒暗壁上滑移；
 *   2. 顶部星空顶区域（`y < 0.24`）通过 `topStarlightGuard` 严格衰减归零，100% 保护顶部纯黑劳斯莱斯星空顶纯净度；
 *   3. 中心偏下画框背后形成柔和、低饱和、高通透的三点立体漫射光场（主光色 + 辅助光色 + 暖暗微反光），不发脏不过曝；
 *   4. 采用标准 `0.018` 三角形概率密度分布（TPDF）OLED 暗部防色带抖动。
 */
object PhotoAmbientAuraShader {

    /** 顶部劳斯莱斯星空顶纯净保护截止线（uv.y < 0.24 严格归零） */
    const val TOP_STARLIGHT_GUARD_CUTOFF_Y: Float = 0.24f

    /** 标准 OLED 暗部三角形概率密度分布（TPDF）消色带抖动系数 */
    const val OLED_TPDF_DITHER_AMPLITUDE: Float = 0.018f

    /** 视差位移归一化上限（严格克制，杜绝眩晕感） */
    const val MAX_PARALLAX_OFFSET: Float = 1.0f

    /** 滑动速度归一化上限（用于温和景深滞后流动） */
    const val MAX_SWIPE_VELOCITY: Float = 1.0f

    /**
     * 将 3D 照片卡组相对位移（槽位差 `deckPosition - settledIndex`）软饱和压缩到克制的 `[-1, 1]` 视差区间。
     */
    fun computeClampedParallaxOffset(rawDeckDelta: Float): Float {
        if (!rawDeckDelta.isFinite()) return 0f
        return (rawDeckDelta * 0.72f).coerceIn(-MAX_PARALLAX_OFFSET, MAX_PARALLAX_OFFSET)
    }

    /**
     * 将 3D 照片卡组水平滑动速度（槽位/秒）压缩到克制的 `[-1, 1]` 滞后流动系数。
     */
    fun computeClampedSwipeVelocity(slotsPerSecond: Float): Float {
        if (!slotsPerSecond.isFinite()) return 0f
        return (slotsPerSecond / 5.5f).coerceIn(-MAX_SWIPE_VELOCITY, MAX_SWIPE_VELOCITY)
    }

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uTime;
        uniform float2 uTilt;
        uniform float3 uPrimaryColor;
        uniform float3 uSecondaryColor;
        uniform float3 uAccentColor;
        uniform float uDimAmount;
        uniform float uDevelopGlow;
        uniform float uAuraIntensity;
        uniform float uParallaxOffset;
        uniform float uSwipeVelocity;

        float hash21(float2 p) {
            float3 p3 = fract(float3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        // 柔和低饱和色彩提纯：保留照片情绪色相，避免高饱和照片在暗壁上浑浊发脏
        float3 refineAtmosphericTint(float3 rgb, float saturationScale) {
            float luma = dot(rgb, float3(0.2126, 0.7152, 0.0722));
            return clamp(mix(float3(luma), rgb, saturationScale), 0.0, 1.0);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;

            // 1. 顶部劳斯莱斯星空顶绝对纯净保护（y < 0.24 严格归零，零污染顶棚光纤星空）
            float topStarlightGuard = smoothstep(0.24, 0.44, uv.y);
            if (topStarlightGuard <= 0.0001) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            // 极柔和克制的有机呼吸节奏（双频微呼吸，零频闪）
            float breatheMain = 0.90 + 0.06 * sin(uTime * 0.78) + 0.04 * sin(uTime * 1.26 + 0.9);
            float breatheSub = 0.88 + 0.07 * cos(uTime * 0.58 + 1.15) + 0.05 * sin(uTime * 0.94 + 2.1);
            float breatheBounce = 0.86 + 0.14 * sin(uTime * 0.48 + 2.35);

            // 3D 卡组滑动视差漂移（Parallax Drift）+ 陀螺仪微景深
            float parallax = clamp(uParallaxOffset, -1.0, 1.0);
            float velocity = clamp(uSwipeVelocity, -1.0, 1.0);
            float driftX = sin(uTime * 0.38) * 0.018 + uTilt.x * 0.032;
            float driftY = cos(uTime * 0.32) * 0.014 + uTilt.y * 0.022;

            // 滑动时背投光场产生细腻的分层景深滞后与轻微水平拉伸
            float stretchX = 1.0 - abs(velocity) * 0.12;
            float mainParallaxX = -parallax * 0.075 - velocity * 0.026;
            float subAParallaxX = -parallax * 0.115 - velocity * 0.038;
            float subBParallaxX = -parallax * 0.048 + velocity * 0.018;

            // 2. 三点非对称立体漫射光瓣（精准聚焦于中下画框背后）
            // 2A. 主光色散射瓣（中偏下画框正后方核心背投光）
            float2 mainCenter = float2(0.50 + driftX + mainParallaxX, 0.55 + driftY);
            float2 mainVec = (uv - mainCenter) * float2(1.38 * stretchX, 1.14);
            float mainLobe = exp(-dot(mainVec, mainVec) * 2.65) * breatheMain;

            // 2B. 辅助光色散射瓣（左下景深层，较大视差位移营造空间流动感）
            float2 subCenterA = float2(0.30 - driftX * 0.80 + subAParallaxX, 0.66 - driftY * 0.55);
            float2 subVecA = (uv - subCenterA) * float2(1.52 * stretchX, 1.28);
            float subLobeA = exp(-dot(subVecA, subVecA) * 2.85) * breatheSub;

            // 2C. 暖暗微反光散射瓣（右侧中下暗部丝绒回弹微光，托起画框立体纵深）
            float2 subCenterB = float2(0.72 + driftX * 0.65 + subBParallaxX, 0.52 + driftY * 0.70);
            float2 subVecB = (uv - subCenterB) * float2(1.68, 1.38);
            float subLobeB = exp(-dot(subVecB, subVecB) * 3.10) * breatheBounce;

            // 3. 空间衰减包络（顶部 y < 0.24 严格为 0，底缘与四周自然融回纯黑丝绒）
            float bottomSoftGuard = 1.0 - smoothstep(0.84, 1.02, uv.y) * 0.60;
            float radialVignette = 1.0 - smoothstep(0.42, 1.06, length((uv - float2(0.50, 0.56)) * float2(1.18, 1.06))) * 0.74;
            float spatialEnvelope = clamp(topStarlightGuard * bottomSoftGuard * radialVignette, 0.0, 1.0);

            // 4. 低饱和高通透三色光场混合（OKLab 实时插值主光色 + 辅助光色 + 暖暗点缀反光）
            float3 cleanPrimary = refineAtmosphericTint(uPrimaryColor, 0.82);
            float3 cleanSecondary = refineAtmosphericTint(uSecondaryColor, 0.78);
            float3 cleanAccent = refineAtmosphericTint(uAccentColor, 0.80);
            float3 warmDarkBounce = mix(cleanAccent, cleanPrimary, 0.28);

            float devBoost = clamp(uDevelopGlow, 0.0, 1.0);
            float intensity = clamp(uAuraIntensity, 0.0, 1.2) * (1.0 + devBoost * 0.34);

            float3 auraRgb = cleanPrimary * (mainLobe * 0.78 + subLobeB * 0.14)
                + cleanSecondary * (subLobeA * 0.54 + subLobeB * 0.16)
                + warmDarkBounce * (subLobeB * 0.34 + mainLobe * 0.08);

            // 轻柔色彩归一化防过曝，维持丝绒暗壁通透感
            auraRgb = auraRgb / (float3(1.0) + auraRgb * 0.35);

            // 消融重建能量呼应：极克制的暖金琥珀中心微晕
            if (devBoost > 0.001) {
                float2 coreVec = (uv - float2(0.50 + mainParallaxX * 0.5, 0.57)) * float2(1.65, 1.32);
                float coreAura = exp(-dot(coreVec, coreVec) * 2.85) * devBoost;
                auraRgb += float3(0.96, 0.76, 0.46) * (coreAura * 0.20);
            }

            float rawEnergy = clamp(
                (mainLobe * 0.39 + subLobeA * 0.21 + subLobeB * 0.15 + devBoost * 0.11) * spatialEnvelope * intensity,
                0.0,
                0.52
            );

            // 下拉相机时的自然压暗
            float dim = clamp(uDimAmount, 0.0, 0.65);
            float alpha = rawEnergy * (1.0 - dim);

            // 标准 0.018 三角形概率密度分布（TPDF）OLED 暗部抖动，彻底消除 8-bit 色带
            float tpdfA = hash21(floor(fragCoord) + float2(13.0, 41.0));
            float tpdfB = hash21(floor(fragCoord) + float2(71.0, 29.0));
            float dither = (tpdfA - tpdfB) * (0.018 * 0.25);
            float3 finalRgb = clamp(auraRgb * (1.0 - dim) + float3(dither), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float3 premulRgb = finalRgb * alpha;
            return half4(half3(premulRgb), half(alpha));
        }
    """

    /** 判断当前系统版本是否支持 AGSL `RuntimeShader`（Android 13 / API 33+）。 */
    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        AgslRuntimeGuard.isAgslSupported(sdkInt)

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    /** API 33 以下安全回退构造入口：不支持时返回 `null`。 */
    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? =
        AgslRuntimeGuard.createRuntimeShaderOrNull(SOURCE, sdkInt)
}

/**
 * 照片主色环境光晕视差散射背景修饰符（叠于纯黑劳斯莱斯星空顶之上、3D 扇形照片卡组之下，`remember` 缓存零分配）。
 */
fun Modifier.photoAmbientAuraOverlay(
    timeSeconds: Float,
    primaryColor: Color,
    secondaryColor: Color,
    accentColor: Color = Color(0xFF5A452C),
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    dimAmount: Float = 0f,
    developGlow: Float = 0f,
    auraIntensity: Float = 0.88f,
    parallaxOffset: Float = 0f,
    swipeVelocity: Float = 0f,
): Modifier = composed {
    val shader = remember { PhotoAmbientAuraShader.createRuntimeShaderOrNull() }
    val brush = remember(shader) { shader?.let { ShaderBrush(it) } }
    drawBehind {
        if (shader != null && brush != null) {
            shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            shader.setFloatUniform("uTime", timeSeconds)
            shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
            shader.setFloatUniform("uPrimaryColor", primaryColor.red, primaryColor.green, primaryColor.blue)
            shader.setFloatUniform("uSecondaryColor", secondaryColor.red, secondaryColor.green, secondaryColor.blue)
            shader.setFloatUniform("uAccentColor", accentColor.red, accentColor.green, accentColor.blue)
            shader.setFloatUniform("uDimAmount", dimAmount.coerceIn(0f, 0.65f))
            shader.setFloatUniform("uDevelopGlow", developGlow.coerceIn(0f, 1f))
            shader.setFloatUniform("uAuraIntensity", auraIntensity.coerceIn(0f, 1.2f))
            shader.setFloatUniform(
                "uParallaxOffset",
                parallaxOffset.coerceIn(
                    -PhotoAmbientAuraShader.MAX_PARALLAX_OFFSET,
                    PhotoAmbientAuraShader.MAX_PARALLAX_OFFSET,
                ),
            )
            shader.setFloatUniform(
                "uSwipeVelocity",
                swipeVelocity.coerceIn(
                    -PhotoAmbientAuraShader.MAX_SWIPE_VELOCITY,
                    PhotoAmbientAuraShader.MAX_SWIPE_VELOCITY,
                ),
            )
            drawRect(brush = brush)
        }
    }
}
