package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 实时陀螺仪光学流光 AGSL 着色器（轻量级光学叠加层）。
 *
 * 与离线烘焙的 3D PBR 分层 WebP 资产（阴影、厚卡、磨砂、镀铬、阳极氧化铝）协同工作：
 * - 静态材质与软影 100% 由离线 3D PBR 烘焙资产提供零耗时真实质感；
 * - 本着色器仅在前景叠加以 60fps 响应陀螺仪（[tiltX], [tiltY]）或翻页倾角变化的
 *   广角柔光反射与边缘菲涅尔流光，让拍立得相纸、磨砂亚克力块、烤漆搪瓷砖、
 *   4×4 相册 PP 插袋与 TP-7 旋转唱片盘在晃动手机时呈现活生生的物理光学呼吸。
 *
 * 严格遵循 AGSL 红线：
 * 1. 严禁出现任何 `dFdx` / `dFdy` / `fwidth` 导数调用；
 * 2. 严格 Premultiplied Alpha 输出：`half4(half3(premulRgb), half(outAlpha))`；
 * 3. 引入 `0.018` TPDF 三角概率密度抖动，彻底消除 8-bit 柔光带状断层。
 */
object PbrGyroOpticsShader {

    const val MODE_POLAROID_GLOSS: Int = 0
    const val MODE_ACRYLIC_PRISM: Int = 1
    const val MODE_CERAMIC_GLAZE: Int = 2
    const val MODE_ALBUM_PP_SLEEVE: Int = 3
    const val MODE_TP7_ANISOTROPIC: Int = 4

    @Language("AGSL")
    const val SOURCE: String = """
uniform float2 uSize;
uniform float2 uTilt;
uniform float uMode;
uniform float uIntensity;
uniform float uCornerRadius;

float hash12(float2 p) {
    float3 p3 = fract(float3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float tpdfDither(float2 fragCoord) {
    float n1 = hash12(fragCoord + float2(11.3, 27.9));
    float n2 = hash12(fragCoord + float2(71.7, 13.1));
    return (n1 - n2) * 0.018;
}

float sdRoundRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 fragCoord) {
    float2 safeSize = max(uSize, float2(1.0, 1.0));
    float2 uv = fragCoord / safeSize;
    float2 centered = fragCoord - safeSize * 0.5;
    float2 halfBox = safeSize * 0.5;
    float r = clamp(uCornerRadius, 0.0, min(halfBox.x, halfBox.y));
    float sd = sdRoundRect(centered, halfBox, r);
    float mask = smoothstep(1.0, -1.0, sd);
    if (mask <= 0.001 || uIntensity <= 0.001) {
        return half4(0.0, 0.0, 0.0, 0.0);
    }

    float2 tilt = clamp(uTilt, float2(-1.0, -1.0), float2(1.0, 1.0));
    float dither = tpdfDither(fragCoord);

    float3 sheenCol = float3(1.0, 0.99, 0.97);
    float sheenAlpha = 0.0;

    if (uMode < 0.5) {
        // 0: 拍立得暖白厚卡 + 相纸微光掠射
        float diag = (uv.x * 0.72 + uv.y * 0.55) - (0.58 + tilt.x * 0.34 + tilt.y * 0.24);
        float softBand = exp(-(diag * diag) / 0.068);
        float topEdge = exp(-pow(uv.y / 0.14, 2.0)) * (0.28 + 0.18 * clamp(-tilt.y, 0.0, 1.0));
        sheenCol = float3(1.0, 0.985, 0.955);
        sheenAlpha = (softBand * 0.105 + topEdge * 0.045) * uIntensity;
    } else if (uMode < 1.5) {
        // 1: 磨砂亚克力块：斜向冷白棱镜折射 + 四周菲涅尔边缘高光
        float diag = (uv.x * 0.80 + uv.y * 0.46) - (0.54 + tilt.x * 0.42 + tilt.y * 0.28);
        float broadSheen = exp(-(diag * diag) / 0.042);
        float secondary = exp(-pow((diag + 0.22) / 0.09, 2.0)) * 0.35;
        float rimBand = smoothstep(-26.0, -1.5, sd) * (0.55 + 0.45 * clamp(dot(normalize(centered + float2(0.001)), normalize(float2(-0.55 + tilt.x * 0.6, -0.75 + tilt.y * 0.6))), 0.0, 1.0));
        sheenCol = mix(float3(0.95, 0.98, 1.0), float3(1.0, 0.995, 0.985), broadSheen);
        sheenAlpha = (broadSheen * 0.145 + secondary * 0.06 + rimBand * 0.135) * uIntensity;
    } else if (uMode < 2.5) {
        // 2: 奶油釉面糖果搪瓷：宽柔高光滚落 + 釉面清漆边缘反射
        float2 specCenter = float2(0.32 + tilt.x * 0.28, 0.22 + tilt.y * 0.24);
        float2 d = (uv - specCenter) * float2(1.0, 1.25);
        float glazeSpec = exp(-dot(d, d) / 0.14);
        float rimHighlight = smoothstep(-18.0, -2.0, sd) * smoothstep(0.65, 0.0, uv.y);
        sheenCol = float3(1.0, 0.992, 0.975);
        sheenAlpha = (glazeSpec * 0.13 + rimHighlight * 0.12) * uIntensity;
    } else if (uMode < 3.5) {
        // 3: 4x4 相册 PP 高透防刮袋：翻页与陀螺仪驱动的广角柔光窗影
        float sweep = (uv.x * 0.78 + uv.y * 0.38) - (0.52 + tilt.x * 0.46 + tilt.y * 0.22);
        float windowSheen = exp(-(sweep * sweep) / 0.055);
        float microRipple = 0.88 + 0.12 * sin((uv.x * 7.0 - uv.y * 4.0) * 3.14159);
        sheenCol = float3(0.975, 0.99, 1.0);
        sheenAlpha = windowSheen * microRipple * 0.12 * uIntensity;
    } else {
        // 4: TP-7 旋转唱片盘各向异性 45° 高光扇区（对比度强化约 30%，随角速度 ±6° 摆动）
        float2 p = centered / max(min(halfBox.x, halfBox.y), 1.0);
        float rNorm = length(p);
        float discMask = smoothstep(1.0, 0.96, rNorm) * smoothstep(0.20, 0.26, rNorm);
        float angle = atan(p.y, p.x);
        float shift = tilt.x * 0.65 - tilt.y * 0.45;
        float aniso = pow(abs(cos(angle * 2.0 - 0.78 + shift)), 5.5);
        sheenCol = float3(0.99, 0.995, 1.0);
        sheenAlpha = aniso * discMask * 0.22 * uIntensity;
    }

    float outAlpha = clamp((sheenAlpha + dither * sheenAlpha * 0.5) * mask, 0.0, 0.42);
    float3 premulRgb = clamp(sheenCol + float3(dither * 0.35), 0.0, 1.0) * outAlpha;
    return half4(half3(premulRgb), half(outAlpha));
}
"""

    fun createRuntimeShaderOrNull(): RuntimeShader? {
        if (!AgslRuntimeGuard.isAgslSupported() || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return null
        }
        return runCatching { RuntimeShader(SOURCE) }.getOrNull()
    }
}

/**
 * 为已使用离线 PBR 烘焙资产的实体载体/相册页/唱片盘叠加 60fps 实时陀螺仪光学流光。
 */
fun Modifier.pbrGyroOpticsOverlay(
    mode: Int,
    tiltX: Float,
    tiltY: Float,
    intensity: Float = 1f,
    cornerRadiusPx: Float = 0f,
): Modifier = this.drawWithCache {
    val shader = PbrGyroOpticsShader.createRuntimeShaderOrNull()
    val brush = shader?.let { ShaderBrush(it) }
    onDrawWithContent {
        drawContent()
        if (shader != null && brush != null && size.width > 1f && size.height > 1f && intensity > 0.005f) {
            shader.setFloatUniform("uSize", size.width, size.height)
            shader.setFloatUniform(
                "uTilt",
                if (tiltX.isFinite()) tiltX.coerceIn(-1f, 1f) else 0f,
                if (tiltY.isFinite()) tiltY.coerceIn(-1f, 1f) else 0f,
            )
            shader.setFloatUniform("uMode", mode.toFloat())
            shader.setFloatUniform("uIntensity", intensity.coerceIn(0f, 1.5f))
            shader.setFloatUniform("uCornerRadius", cornerRadiusPx.coerceAtLeast(0f))
            drawRect(brush = brush)
        }
    }
}
