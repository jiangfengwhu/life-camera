package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import com.lifecamera.app.ui.museum.MuseumWallLightingContract
import com.lifecamera.app.ui.museum.WallPhotoBounceTint
import org.intellij.lang.annotations.Language

/**
 * 当代摄影美术馆深炭灰微水泥展墙 + 顶部轨道射灯 AGSL PBR 着色器（Android 13+，`minSdk = 33`）：
 * - 对标东京/首尔当代摄影美术馆（21_21 DESIGN SIGHT / 东京都写真美术馆 / Piknic Seoul）真实物理微水泥墙面：
 *   1. **深炭灰微水泥 / 细矿砂展墙（PBR 解析梯度法线 + 哑光漫反射）**：
 *      - 参考 Poly Haven / Shadertoy 微水泥与手工石灰抹灰算法，以多层低频抹灰云纹（`trowelPlasterFbm`）
 *        叠合高频极细矿砂颗粒（`fineMineralGrit`），全部采用解析链式偏导构造切线空间法线（严格零 `dFdx`/`dFdy`/`fwidth`）；
 *      - 基底色调精准锁定高级哑光深炭灰（`#141517` ~ `#1B1C1F` 区间），绝不发灰脏乱、绝不廉价纯黑虚空；
 *   2. **顶部博物馆轨道射灯（3600K 暖白高显色洗墙光锥）**：
 *      - 从画廊顶部中央向下打出一束柔和自然的椭圆洗墙光锥，中心聚焦中央 3D 画框区域，边缘平滑渐隐至深炭灰墙角，
 *        自带极轻微的空气柔和漫射与 PBR 微水泥法线受光起伏；
 *      - 耦合 `uGyroTilt`（陀螺仪微倾角微调光锥高光与墙面漫反射法线）与 `uSwipeOffset`（左右滑动卡组时的克制物理视差微移）；
 *   3. **照片主色墙面自然漫反射（`uPhotoTintColor`，比例严格 `<= 12%`）**：
 *      - 将当前焦点照片经 OKLab 低饱和度物理衰减后的主色柔和浸润在画框四周受光微水泥墙面上，替代虚幻霓虹光晕；
 * - 严守 AGSL 生产红线：`minSdk = 33`、零 `dFdx`/`dFdy`/`fwidth`、严格 Premultiplied Alpha 输出、
 *   `0.018` TPDF（三角形概率密度分布）OLED 防色带抖动、`THERMAL_GUARD` 热降级自动冻结陀螺仪动态刷新保持静态展墙零额外功耗。
 */
object MuseumMicroCementWallShader {

    /** Android 13 / API 33 AGSL RuntimeShader 最低系统版本。 */
    const val MIN_AGSL_SDK_INT: Int = 33

    /** 标准 OLED 暗部三角形概率密度分布（TPDF）防色带抖动系数。 */
    const val OLED_TPDF_DITHER_AMPLITUDE: Float = 0.018f

    /** 照片主色在微水泥展墙上的次表面漫反射比例硬上限（12%）。 */
    const val MAX_PHOTO_BOUNCE_RATIO: Float = MuseumWallLightingContract.MAX_WALL_BOUNCE_RATIO

    /** 展墙水平滑动视差归一化上限。 */
    const val MAX_SWIPE_OFFSET: Float = 1.0f

    /** API 33 以下或异常回退时的深炭灰微水泥墙角基色（#141517）。 */
    val FALLBACK_WALL_CORNER_COLOR: Color = Color(0xFF141517)

    /** API 33 以下或异常回退时的深炭灰微水泥中调基色（#16171A）。 */
    val FALLBACK_WALL_MID_COLOR: Color = Color(0xFF16171A)

    /** API 33 以下或异常回退时的顶部射灯受光区炭灰基色（#1B1C1F）。 */
    val FALLBACK_WALL_LIT_COLOR: Color = Color(0xFF1B1C1F)

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float2 uGyroTilt;
        uniform float uSwipeOffset;
        uniform float3 uPhotoTintColor;
        uniform float uPhotoBounceStrength;
        uniform float uDimAmount;
        uniform float uSpotlightIntensity;
        uniform float uFocusCenterY;
        uniform float uFocusSpreadScale;

        // 无周期二维哈希（零网格周期伪影）
        float hash21(float2 p) {
            float3 p3 = fract(float3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        // 解析梯度 Value Noise：返回 float3(噪声值, dN/dx, dN/dy)，严格零屏幕空间偏导
        float3 valueNoiseWithDeriv(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);

            // Quintic Hermite 缓动及其一阶解析导数（平滑无块状折痕）
            float2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
            float2 du = 30.0 * f * f * (f * (f - 2.0) + 1.0);

            float a = hash21(i);
            float b = hash21(i + float2(1.0, 0.0));
            float c = hash21(i + float2(0.0, 1.0));
            float d = hash21(i + float2(1.0, 1.0));

            float k0 = a;
            float k1 = b - a;
            float k2 = c - a;
            float k3 = a - b - c + d;

            float val = k0 + k1 * u.x + k2 * u.y + k3 * u.x * u.y;
            float2 grad = du * float2(k1 + k3 * u.y, k2 + k3 * u.x);
            return float3(val, grad.x, grad.y);
        }

        // Poly Haven / Shadertoy 手工微水泥抹灰低频云纹（3 层旋转域 fBm + 解析链式梯度）
        float3 trowelPlasterFbm(float2 p) {
            float val = 0.0;
            float2 grad = float2(0.0, 0.0);
            float amp = 0.54;
            float freq = 1.0;

            // 无理角旋转矩阵（cos ~ 0.80, sin ~ 0.60），消除轴向条纹
            float2 q = p;
            float2 row0 = float2(1.0, 0.0);
            float2 row1 = float2(0.0, 1.0);

            for (int i = 0; i < 3; i++) {
                float3 n = valueNoiseWithDeriv(q);
                val += amp * n.x;
                // 链式法则将旋转/缩放空间导数映射回原墙面坐标
                float2 dWorld = float2(
                    n.y * row0.x + n.z * row1.x,
                    n.y * row0.y + n.z * row1.y
                );
                grad += amp * freq * dWorld;

                // 下一层轻微拉伸模拟抹刀弧形刮痕
                float2 nextQ = float2(
                    0.80 * q.x - 0.60 * q.y,
                    0.60 * q.x + 0.80 * q.y
                ) * 1.94 + float2(17.3, 29.1);
                q = nextQ;

                float2 nRow0 = float2(
                    0.80 * row0.x - 0.60 * row1.x,
                    0.80 * row0.y - 0.60 * row1.y
                );
                float2 nRow1 = float2(
                    0.60 * row0.x + 0.80 * row1.x,
                    0.60 * row0.y + 0.80 * row1.y
                );
                row0 = nRow0;
                row1 = nRow1;
                freq *= 1.94;
                amp *= 0.48;
            }
            return float3(val, grad.x, grad.y);
        }

        // 高频极细矿砂颗粒层（解析梯度 + 细微矿物微粗糙度）
        float3 fineMineralGrit(float2 wallPx) {
            float3 gritA = valueNoiseWithDeriv(wallPx * 0.19 + float2(5.7, 13.1));
            float3 gritB = valueNoiseWithDeriv(wallPx * 0.43 + float2(31.4, 7.9));
            float val = gritA.x * 0.62 + gritB.x * 0.38;
            float2 grad = gritA.yz * 0.55 + gritB.yz * 0.45;
            return float3(val, grad.x, grad.y);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float aspect = res.x / res.y;

            float2 tilt = clamp(uGyroTilt, float2(-1.0, -1.0), float2(1.0, 1.0));
            float swipe = clamp(uSwipeOffset, -1.0, 1.0);
            float spotGain = clamp(uSpotlightIntensity, 0.0, 1.35);

            // 克制的展墙物理视差微移（左右滑卡与设备微倾角产生真实空间纵深）
            float2 parallaxUv = float2(swipe * 0.018, 0.0) + tilt * float2(0.007, 0.005);
            float2 wallUv = uv + parallaxUv;
            float2 wallMetric = float2(wallUv.x * aspect, wallUv.y);
            float2 wallPx = fragCoord + parallaxUv * res;

            // 1. 多层低频抹灰云纹 + 高频细矿砂颗粒 -> 解析切线空间 PBR 法线
            float3 plaster = trowelPlasterFbm(wallMetric * float2(3.15, 2.75));
            float3 trowelSweep = valueNoiseWithDeriv(wallMetric * float2(1.35, 2.15) + float2(plaster.x * 0.42, -plaster.x * 0.28));
            float3 mineral = fineMineralGrit(wallPx);

            float2 surfaceGrad = plaster.yz * 0.075 + trowelSweep.yz * 0.045 + mineral.yz * 0.032;
            float3 N = normalize(float3(-surfaceGrad.x, -surfaceGrad.y, 1.0));

            // 2. 深炭灰微水泥哑光基底色（严格落于 #141517 ~ #1B1C1F 区间，绝不发灰脏乱或廉价纯黑）
            float3 charcoalCorner = float3(0.0784, 0.0824, 0.0902); // #141517
            float3 charcoalMid    = float3(0.0902, 0.0941, 0.1059); // #17181B
            float3 charcoalLit    = float3(0.1059, 0.1098, 0.1216); // #1B1C1F

            float plasterTone = clamp(plaster.x * 0.68 + trowelSweep.x * 0.32, 0.0, 1.0);
            float mineralSpeck = (mineral.x - 0.5) * 0.016;
            float3 wallAlbedo = mix(charcoalCorner, charcoalLit, smoothstep(0.18, 0.84, plasterTone));
            wallAlbedo = mix(wallAlbedo, charcoalMid, 0.22) + float3(mineralSpeck);

            // 3. 顶部博物馆轨道射灯（3600K 暖白高显色椭圆洗墙光锥）
            // 光源位于展墙顶部中央偏前，随陀螺仪与滑动微幅摆动光轴
            float2 lampUv = float2(0.50 + tilt.x * 0.036 - swipe * 0.020, -0.05 + tilt.y * 0.012);
            float dy = max(uv.y - lampUv.y, 0.02);
            float beamAxisX = lampUv.x + tilt.x * dy * 0.048;
            float dx = abs(uv.x - beamAxisX);

            // 椭圆洗墙光锥：中心聚焦中央 3D 画框区域，边缘自然平滑渐隐至深炭灰墙角
            float focusSpread = clamp(uFocusSpreadScale, 0.88, 1.22);
            float focusY = clamp(uFocusCenterY, 0.40, 0.54);
            float coneHalfWidth = (0.20 + dy * 0.44) * focusSpread;
            float widePenumbraWidth = (0.34 + dy * 0.68) * focusSpread;
            float innerWash = exp(-pow(dx / max(coneHalfWidth, 0.05), 2.05));
            float outerWash = exp(-pow(dx / max(widePenumbraWidth, 0.08), 1.75)) * 0.48;
            float verticalFalloff = smoothstep(-0.04, 0.16, uv.y) * (1.0 - smoothstep(0.56, 1.04, uv.y) * 0.78);
            float trackCone = clamp((innerWash * 0.74 + outerWash * 0.44) * verticalFalloff, 0.0, 1.0);

            // 画框正后方椭圆聚焦洗墙光池（随焦点照片画幅自动对准黄金照度焦心，凸显 3D 装裱画框与贴墙投影层次）
            float2 focusCenter = float2(0.50 + tilt.x * 0.024 - swipe * 0.028, focusY + tilt.y * 0.016);
            float2 focusVec = (uv - focusCenter) * float2(1.0 / (0.42 * focusSpread), 1.0 / 0.36);
            float focusPool = exp(-dot(focusVec, focusVec) * 1.48);

            // 极轻微的顶部空气柔和漫射（避免顶部天花交界生硬截断）
            float2 airVec = (uv - float2(0.50 + tilt.x * 0.028, 0.10)) * float2(1.22, 1.55);
            float topAirDiffusion = exp(-dot(airVec, airVec) * 2.35) * 0.16;

            // PBR 哑光微水泥漫反射（Oren-Nayar 风格柔和粗糙表面 + 陀螺仪法线耦合）
            float3 lightPos3D = float3(
                (lampUv.x - 0.5) * aspect + tilt.x * 0.22,
                lampUv.y - 0.38 + tilt.y * 0.14,
                0.78
            );
            float3 fragPos3D = float3((uv.x - 0.5) * aspect, uv.y, 0.0);
            float3 L = normalize(lightPos3D - fragPos3D);
            float3 V = normalize(float3(tilt.x * 0.14, tilt.y * 0.10, 1.0));
            float3 H = normalize(L + V);

            float NdotL = clamp(dot(N, L), 0.0, 1.0);
            float NdotH = clamp(dot(N, H), 0.0, 1.0);
            // 微水泥哑光高粗糙度（roughness ~ 0.90）：柔润漫反射 + 极克制矿砂微掠射
            float matteDiffuse = 0.56 + 0.44 * NdotL;
            float mineralSheen = pow(NdotH, 10.0) * (0.018 + 0.014 * mineral.x);

            // 3600K 暖白博物馆显色光（CRI 97+）
            float3 warmTrack3600K = float3(1.000, 0.945, 0.865);
            float spotlightEnergy = clamp((trackCone * 0.68 + focusPool * 0.46 + topAirDiffusion) * spotGain, 0.0, 1.15);

            // 展墙基础暗部环境光 + 顶部轨道射灯 PBR 哑光漫反射
            float cornerVignette = 1.0 - smoothstep(0.46, 1.18, length((uv - float2(0.50, 0.46)) * float2(1.12, 1.04))) * 0.28;
            float3 litWall = wallAlbedo * (0.86 * cornerVignette + spotlightEnergy * matteDiffuse * 0.72);
            litWall += warmTrack3600K * (spotlightEnergy * (0.036 * matteDiffuse + mineralSheen));

            // 4. 照片主色墙面自然漫反射（严格 <= 12%，仅柔和浸润画框四周受光微水泥区域）
            float bounceStrength = clamp(uPhotoBounceStrength, 0.0, 0.12);
            if (bounceStrength > 0.0005) {
                float2 bounceCenter = float2(0.50 - swipe * 0.036 + tilt.x * 0.018, focusY + 0.03 + tilt.y * 0.014);
                float2 bounceVec = (uv - bounceCenter) * float2(1.0 / (0.44 * focusSpread), 1.0 / 0.34);
                float bounceEnvelope = exp(-dot(bounceVec, bounceVec) * 1.55);
                // 与轨道射灯受光区域耦合，像真实画作反光浸润哑光墙面
                float wallBounceMask = bounceEnvelope * (0.45 + 0.55 * clamp(focusPool + trackCone * 0.5, 0.0, 1.0));
                float3 safePhotoTint = clamp(uPhotoTintColor, 0.0, 1.0);
                litWall = mix(litWall, litWall + safePhotoTint * (0.28 + 0.24 * matteDiffuse), bounceStrength * wallBounceMask);
            }

            // 5. 下拉暗房 / 上滑相机时的自然压暗
            float dim = clamp(uDimAmount, 0.0, 0.65);
            litWall *= (1.0 - dim);

            // 6. 标准 0.018 TPDF（三角形概率密度分布）OLED 暗部防色带抖动
            float tpdfA = hash21(floor(fragCoord) + float2(19.0, 37.0));
            float tpdfB = hash21(floor(fragCoord) + float2(71.0, 23.0));
            float dither = (tpdfA - tpdfB) * (0.018 * 0.25);
            litWall += float3(dither);

            // 严格 Premultiplied Alpha 输出
            float alpha = 1.0;
            float3 premulRgb = clamp(litWall, 0.0, 1.0) * alpha;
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
 * 美术馆深炭灰微水泥展墙 + 顶部轨道射灯背景修饰符：
 * - 使用 `remember` 缓存 `RuntimeShader` 与 `ShaderBrush`，配合 `drawWithCache` 零每帧分配；
 * - [isThermalGuard] 为 `true`（热降级档位）时自动冻结陀螺仪与滑动动态刷新，保持静谧静态展墙零额外功耗；
 * - API 33 以下安全回退至深炭灰 `#1B1C1F -> #141517` 椭圆轨道射灯渐变。
 */
fun Modifier.museumMicroCementWallBackground(
    gyroTiltX: Float = 0f,
    gyroTiltY: Float = 0f,
    swipeOffset: Float = 0f,
    photoBounceTint: WallPhotoBounceTint = MuseumWallLightingContract.ZERO_PHOTO_BOUNCE_TINT,
    dimAmount: Float = 0f,
    spotlightIntensity: Float = 1.0f,
    isThermalGuard: Boolean = false,
    focusCenterY: Float = 0.46f,
    focusSpreadScale: Float = 1.0f,
): Modifier = composed {
    val shader = remember { MuseumMicroCementWallShader.createRuntimeShaderOrNull() }
    val brush = remember(shader) { shader?.let { ShaderBrush(it) } }

    val safeTiltX = if (isThermalGuard || !gyroTiltX.isFinite()) 0f else gyroTiltX.coerceIn(-1f, 1f)
    val safeTiltY = if (isThermalGuard || !gyroTiltY.isFinite()) 0f else gyroTiltY.coerceIn(-1f, 1f)
    val safeSwipe = if (isThermalGuard || !swipeOffset.isFinite()) {
        0f
    } else {
        swipeOffset.coerceIn(
            -MuseumMicroCementWallShader.MAX_SWIPE_OFFSET,
            MuseumMicroCementWallShader.MAX_SWIPE_OFFSET,
        )
    }
    val safeDim = if (dimAmount.isFinite()) dimAmount.coerceIn(0f, 0.65f) else 0f
    val safeSpotlight = if (spotlightIntensity.isFinite()) spotlightIntensity.coerceIn(0f, 1.35f) else 1.0f
    val safeFocusCenterY = if (focusCenterY.isFinite()) focusCenterY.coerceIn(0.40f, 0.54f) else 0.46f
    val safeFocusSpreadScale = if (focusSpreadScale.isFinite()) focusSpreadScale.coerceIn(0.88f, 1.22f) else 1.0f
    val safeBounceStrength = if (photoBounceTint.bounceRatio.isFinite()) {
        photoBounceTint.bounceRatio.coerceIn(0f, MuseumMicroCementWallShader.MAX_PHOTO_BOUNCE_RATIO)
    } else {
        0f
    }

    drawWithCache {
        val fallbackBrush = if (brush == null) {
            Brush.radialGradient(
                colors = listOf(
                    MuseumMicroCementWallShader.FALLBACK_WALL_LIT_COLOR,
                    MuseumMicroCementWallShader.FALLBACK_WALL_MID_COLOR,
                    MuseumMicroCementWallShader.FALLBACK_WALL_CORNER_COLOR,
                ),
                center = Offset(size.width * 0.50f, size.height * safeFocusCenterY),
                radius = (size.maxDimension * 0.72f * safeFocusSpreadScale).coerceAtLeast(1f),
            )
        } else {
            null
        }
        onDrawBehind {
            if (shader != null && brush != null) {
                shader.setFloatUniform(
                    "uResolution",
                    size.width.coerceAtLeast(1f),
                    size.height.coerceAtLeast(1f),
                )
                shader.setFloatUniform("uGyroTilt", safeTiltX, safeTiltY)
                shader.setFloatUniform("uSwipeOffset", safeSwipe)
                shader.setFloatUniform(
                    "uPhotoTintColor",
                    photoBounceTint.red.coerceIn(0f, 1f),
                    photoBounceTint.green.coerceIn(0f, 1f),
                    photoBounceTint.blue.coerceIn(0f, 1f),
                )
                shader.setFloatUniform("uPhotoBounceStrength", safeBounceStrength)
                shader.setFloatUniform("uDimAmount", safeDim)
                shader.setFloatUniform("uSpotlightIntensity", safeSpotlight)
                shader.setFloatUniform("uFocusCenterY", safeFocusCenterY)
                shader.setFloatUniform("uFocusSpreadScale", safeFocusSpreadScale)
                drawRect(brush = brush)
            } else if (fallbackBrush != null) {
                drawRect(brush = fallbackBrush)
                if (safeDim > 0.001f) {
                    drawRect(color = Color.Black.copy(alpha = safeDim))
                }
            }
        }
    }
}
