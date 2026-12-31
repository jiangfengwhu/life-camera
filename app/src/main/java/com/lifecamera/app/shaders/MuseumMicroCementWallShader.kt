package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.lifecamera.app.ui.museum.GalleryAmbientOpticsCohesionContract
import com.lifecamera.app.ui.museum.GalleryWallTintBlendSpec
import com.lifecamera.app.ui.museum.MicroCementWallMaterialSpec
import com.lifecamera.app.ui.museum.MicroCementWallTextureCache
import com.lifecamera.app.ui.museum.MicroCementWallTextureCacheContract
import com.lifecamera.app.ui.museum.MuseumWallLightingContract
import com.lifecamera.app.ui.museum.PixelNeedleDevelopChoreographyContract
import com.lifecamera.app.ui.museum.WallPhotoBounceTint
import org.intellij.lang.annotations.Language
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 当代摄影美术馆深炭灰微水泥展墙 + 3600K 轨道射灯大角度掠射光 AGSL PBR 着色器（Android 13+，`minSdk = 33`）：
 * - 对标 Poly Haven / ambientCG 真实微水泥与手工石灰抹灰 PBR 材质：
 *   1. **三频真实物理高度场 `cementHeight(posPx)`（彻底消除光滑数字渐变感）**：
 *      - **宏观批刀抹灰层（Macro Trowel / Spatula Swipes）**：低频域扭曲旋转 fBm（`trowelPlasterFbm`）模拟手工批刀斜向涂抹留下的柔和厚薄起伏与深浅矿灰哑光色斑，零机械网格伪影；
 *      - **中频矿泥气孔与骨料层（Meso Aggregate & Micro-Pores）**：中频蜂窝/噪点模拟真实水泥干燥后的微小凹坑（Pits）、浅色石英微骨料点与局部凹腔吸光（Cavity AO）；
 *      - **高频粗粝矿砂颗粒层（Micro Mineral Sand Grit）**：以真实屏幕像素坐标（`posPx`）采样的锐利细砂凹凸颗粒（`fineMineralGrit`），在 1080p/2K 屏幕上清晰可见触手可及的粗粝矿砂颗粒，绝不糊成一片；
 *   2. **中心差分程序化三维法线 + 3600K 轨道射灯大角度掠射光（Grazing Light）+ Oren-Nayar 粗糙漫反射**：
 *      - 全程通过中心差分与解析梯度计算表面扰动法线 `N = normalize(float3(-dhdx * bumpScale, -dhdy * bumpScale, 1.0))`，严格零屏幕空间偏导函数；
 *      - 顶部 3600K 轨道射灯位于墙面正上方略偏前 `zLight`（可由 `uSpotlightZOffset` 调控并随陀螺仪/焦点微偏移），大角度掠射光真正咬住批刀横纹与矿砂颗粒：向光顶面捕获微暖光、背光底面形成极微颗粒自阴影；
 *      - 空间变化物理粗糙度（Roughness `0.76..0.95`）：批刀抹平高点极克制干性矿石微光，凹腔与砂槽强吸光（Cavity AO）；暗部自然沉入深炭灰哑光微水泥（`#141517`–`#222428`）；
 *   3. **照片主色墙面自然漫反射（`uPhotoTintColor`，比例严格 `<= 12%`）与 `THERMAL_GUARD` 热降级简化路径**：
 *      - 保留 OKLab 低饱和度环境反光染色；在 `THERMAL_GUARD` 下冻结动态偏移并切入轻量差分路径，仍保持肉眼可见粗粝矿砂质感；
 * - 严守 AGSL 生产红线：`minSdk = 33`、严格 Premultiplied Alpha 输出、`0.018` TPDF（三角形概率密度分布）OLED 防色带抖动、`remember` + `drawWithCache` 零每帧分配。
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

    /** API 33 以下或异常回退时的暖奶油微水泥墙角基色（#F2ECE2）。 */
    val FALLBACK_WALL_CORNER_COLOR: Color = Color(0xFFF2ECE2)

    /** API 33 以下或异常回退时的暖奶油微水泥中调基色（#FAF7F2）。 */
    val FALLBACK_WALL_MID_COLOR: Color = Color(0xFFFAF7F2)

    /** API 33 以下或异常回退时的顶部自然天光受光区纯奶油基色（#FFFDF9）。 */
    val FALLBACK_WALL_LIT_COLOR: Color = Color(0xFFFFFDF9)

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
        uniform float uSurfaceRoughnessGain;
        uniform float uTrowelScale;
        uniform float uSpotlightZOffset;
        uniform float uThermalGuard;

        // 无周期二维哈希（零网格周期伪影）
        float hash21(float2 p) {
            float3 p3 = fract(float3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        float2 hash22(float2 p) {
            float3 p3 = fract(float3(p.xyx) * float3(0.1031, 0.1030, 0.0973));
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.xx + p3.yz) * p3.zy);
        }

        // 解析梯度 Value Noise：返回 float3(噪声值, dN/dx, dN/dy)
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

        // 轻量 Value Noise（用于高度场高频采样，降低 ALU 开销）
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

        // 1. 宏观批刀抹灰层（Macro Trowel / Spatula Swipes）：域扭曲旋转 fBm 模拟手工批刀斜向涂抹厚薄起伏
        float3 trowelPlasterFbm(float2 p) {
            float val = 0.0;
            float2 grad = float2(0.0, 0.0);
            float amp = 0.54;
            float freq = 1.0;

            // 斜向批刀轻微各向异性拉伸（模拟工匠 22 度角左右弧形批抹，非机械水平条纹）
            float2 q = float2(
                0.927 * p.x - 0.375 * p.y,
                0.375 * p.x + 0.927 * p.y
            ) * float2(0.84, 1.24);
            float2 row0 = float2(1.0, 0.0);
            float2 row1 = float2(0.0, 1.0);

            for (int i = 0; i < 3; i++) {
                float3 n = valueNoiseWithDeriv(q);
                val += amp * n.x;
                float2 dWorld = float2(
                    n.y * row0.x + n.z * row1.x,
                    n.y * row0.y + n.z * row1.y
                );
                grad += amp * freq * dWorld;

                float2 nextQ = float2(
                    0.80 * q.x - 0.60 * q.y,
                    0.60 * q.x + 0.80 * q.y
                ) * 1.96 + float2(17.3, 29.1);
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
                freq *= 1.96;
                amp *= 0.48;
            }
            return float3(val, grad.x, grad.y);
        }

        // 2. 中频矿泥气孔与微骨料层（Meso Aggregate & Micro-Pores）：返回 float3(高度贡献, 气孔凹腔深度, 石英微骨料点)
        float3 mesoAggregateAndPores(float2 posPx) {
            // 域扭曲打破一切周期网格感，构造稀疏自然的水泥干燥微气孔（pinholes）
            float wX = valueNoise(posPx * 0.015 + float2(7.1, 19.3)) - 0.5;
            float wY = valueNoise(posPx * 0.015 + float2(31.7, 5.9)) - 0.5;
            float2 cellSpace = posPx * 0.036 + float2(wX, wY) * 1.35;
            float2 cellId = floor(cellSpace);
            float2 cellLocal = fract(cellSpace);

            float minDist = 1.6;
            float pitSeed = 0.0;
            for (int y = -1; y <= 1; y++) {
                for (int x = -1; x <= 1; x++) {
                    float2 neighbor = float2(float(x), float(y));
                    float2 rnd = hash22(cellId + neighbor);
                    float2 diff = neighbor + rnd * 0.84 + 0.08 - cellLocal;
                    float dist = length(diff);
                    if (dist < minDist) {
                        minDist = dist;
                        pitSeed = rnd.x;
                    }
                }
            }

            // 仅极少数随机气泡点在水泥干燥后形成细小自然凹坑（绝无规则点阵感）
            float hasPit = step(0.84, pitSeed);
            float pitRadius = mix(0.06, 0.16, fract(pitSeed * 17.3));
            float pitProfile = (1.0 - smoothstep(0.0, pitRadius, minDist)) * hasPit;

            // 中频骨料起伏（6~14px 尺度矿泥颗粒团簇）
            float clumpA = valueNoise(posPx * 0.088 + float2(11.3, 4.7));
            float clumpB = valueNoise(posPx * 0.165 + float2(27.9, 19.4));
            float mesoBump = (clumpA * 0.58 + clumpB * 0.42) - 0.5;

            // 稀疏浅色石英微骨料点（肉眼细看时呈现真实矿物斑点）
            float quartzNoise = hash21(floor(posPx * 0.36) + float2(41.2, 83.6));
            float quartzSpeck = smoothstep(0.968, 0.996, quartzNoise);

            float heightContrib = mesoBump * 0.34 - pitProfile * 0.36 + quartzSpeck * 0.12;
            return float3(heightContrib, pitProfile, quartzSpeck);
        }

        // 3. 高频粗粝矿砂颗粒层（Micro Mineral Sand Grit）：严格以真实屏幕像素坐标采样，确保 1080p/2K 清晰触感
        float3 fineMineralGrit(float2 wallPx) {
            // 双尺度锐利像素级矿砂颗粒（~1.5px 与 ~3.1px 细砂混合，带轻微棱角锐化）
            float3 gritCoarse = valueNoiseWithDeriv(wallPx * 0.34 + float2(5.7, 13.1));
            float3 gritFine = valueNoiseWithDeriv(wallPx * 0.72 + float2(31.4, 7.9));
            // 像素级微砂尖峰（模拟真实微水泥 0.2mm 硅砂颗粒的细微锐利粗糙度）
            float microGrain = hash21(floor(wallPx * 0.92) + float2(17.3, 53.9));

            // 轻度棱角对比塑形，消除软糊高斯噪声感
            float sharpenedCoarse = smoothstep(0.14, 0.86, gritCoarse.x);
            float sharpenedFine = smoothstep(0.12, 0.88, gritFine.x);
            float val = sharpenedCoarse * 0.44 + sharpenedFine * 0.38 + microGrain * 0.18;
            float2 grad = gritCoarse.yz * 0.46 + gritFine.yz * 0.54;
            return float3(val, grad.x, grad.y);
        }

        // 三频真实物理微水泥高度场 cementHeight(posPx)：融合宏观批刀起伏 + 中频矿泥气孔骨料 + 高频像素级矿砂颗粒
        float cementHeight(float2 posPx) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float minDim = max(min(res.x, res.y), 1.0);
            float trowelScale = clamp(uTrowelScale, 0.65, 1.55);

            // 物理世界归一化比例（跨 1080p / 2K 屏幕保持一致的批刀幅度，而高频砂砾保持像素锐度）
            float2 macroCoord = (posPx / minDim) * (2.65 * trowelScale);

            // 域扭曲（Domain Warping）模拟工匠批刀来回抹压的柔和弧形厚度起伏
            float warpA = valueNoise(macroCoord * 1.15 + float2(3.7, 8.2));
            float warpB = valueNoise(macroCoord * 1.15 + float2(19.4, 14.1));
            float2 warpedMacro = macroCoord + float2(warpA - 0.5, warpB - 0.5) * 0.58;

            // 宏观批刀横纹脊线与缓慢厚薄坡度
            float macroBase = valueNoise(warpedMacro * float2(0.85, 1.35)) * 0.58
                + valueNoise(warpedMacro * float2(1.92, 2.75) + float2(11.2, 5.4)) * 0.28
                + valueNoise(warpedMacro * float2(3.85, 4.90) + float2(23.1, 17.8)) * 0.14;
            float trowelRidge = 1.0 - abs(macroBase * 2.0 - 1.0);
            float macroHeight = macroBase * 0.44 + trowelRidge * 0.18;

            // 中频矿泥气孔与骨料起伏
            float mesoClump = valueNoise(posPx * 0.088 + float2(11.3, 4.7)) * 0.60
                + valueNoise(posPx * 0.165 + float2(27.9, 19.4)) * 0.40;
            // 轻量中频小凹坑调制（用于法线边缘捕捉掠射光）
            float pitMask = smoothstep(0.76, 0.94, valueNoise(posPx * 0.115 + float2(61.4, 29.8)));
            float mesoHeight = (mesoClump - 0.5) * 0.24 - pitMask * 0.16;

            // 高频像素级粗粝矿砂颗粒
            float gritA = valueNoise(posPx * 0.34 + float2(5.7, 13.1));
            float gritB = valueNoise(posPx * 0.72 + float2(31.4, 7.9));
            float microHeight = ((gritA * 0.52 + gritB * 0.48) - 0.5) * 0.30;

            return macroHeight + mesoHeight + microHeight;
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float aspect = res.x / res.y;
            float minDim = max(min(res.x, res.y), 1.0);

            float thermal = step(0.5, uThermalGuard);
            float2 tilt = clamp(uGyroTilt, float2(-1.0, -1.0), float2(1.0, 1.0)) * (1.0 - thermal);
            float swipe = clamp(uSwipeOffset, -1.0, 1.0) * (1.0 - thermal);
            float spotGain = clamp(uSpotlightIntensity, 0.0, 1.35);
            float roughnessGain = clamp(uSurfaceRoughnessGain, 0.55, 1.45);
            float trowelScale = clamp(uTrowelScale, 0.65, 1.55);
            float zLight = clamp(uSpotlightZOffset, 0.18, 0.55);

            // 克制的展墙物理视差微移（左右滑卡与设备微倾角产生真实空间纵深）
            float2 parallaxUv = float2(swipe * 0.018, 0.0) + tilt * float2(0.007, 0.005);
            float2 wallUv = uv + parallaxUv;
            float2 wallPx = fragCoord + parallaxUv * res;
            float2 macroCoord = (wallPx / minDim) * (2.65 * trowelScale);

            // 1. 三频高度场采样 + 中心差分程序化三维法线（THERMAL_GUARD 下切入轻量前向差分）
            float eps = 1.15;
            float hC = cementHeight(wallPx);
            float hR = cementHeight(wallPx + float2(eps, 0.0));
            float hU = cementHeight(wallPx + float2(0.0, eps));
            float dhdx = 0.0;
            float dhdy = 0.0;
            float laplacian = 0.0;

            if (thermal < 0.5) {
                float hL = cementHeight(wallPx - float2(eps, 0.0));
                float hD = cementHeight(wallPx - float2(0.0, eps));
                dhdx = (hR - hL) / (2.0 * eps);
                dhdy = (hU - hD) / (2.0 * eps);
                // 局部拉普拉斯曲率：凹槽/砂沟为负，颗粒顶峰/批刀脊为正
                laplacian = hC - 0.25 * (hR + hL + hU + hD);
            } else {
                dhdx = (hR - hC) / eps;
                dhdy = (hU - hC) / eps;
                laplacian = hC - 0.5 * (hR + hU);
            }

            // 宏观批刀云纹 + 中频矿泥气孔与骨料 + 高频像素级矿砂颗粒辅助特征
            float3 plaster = trowelPlasterFbm(macroCoord);
            float3 meso = mesoAggregateAndPores(wallPx);
            float3 mineral = fineMineralGrit(wallPx);

            // 强物理凹凸法线（确保掠射光真正咬住矿砂颗粒与批刀横纹，告别光滑塑料平面）
            float bumpScale = 3.45 * roughnessGain;
            float2 extraGritGrad = mineral.yz * (0.28 * roughnessGain) + plaster.yz * (0.14 * roughnessGain);
            float3 N = normalize(float3(
                -dhdx * bumpScale - extraGritGrad.x,
                -dhdy * bumpScale - extraGritGrad.y,
                1.0
            ));

            // 局部凹腔遮蔽（Cavity AO）：浅色奶油灰泥克制吸光，保持轻盈明快空气感
            float pitDepth = meso.y;
            float quartzSpeck = meso.z;
            float grooveConcavity = clamp(-laplacian * 9.0, 0.0, 1.0);
            float cavityAo = clamp(
                1.0 - pitDepth * 0.065 - grooveConcavity * 0.075 - (1.0 - mineral.x) * 0.032,
                0.86,
                1.0
            );

            // 空间变化粗糙度（Roughness 0.76..0.95）：批刀抹平高点极轻柔干性微光，凹腔柔哑吸光
            float burnishedHigh = smoothstep(0.48, 0.84, plaster.x) * (1.0 - pitDepth) * smoothstep(0.35, 0.80, mineral.x);
            float roughness = clamp(
                mix(0.95, 0.76, burnishedHigh * 0.80) + pitDepth * 0.06 + grooveConcavity * 0.06,
                0.76,
                0.95
            );

            // 2. 暖奶油灰泥微水泥哑光基底色（#F2ECE2 ~ #FAF7F2 ~ #FFFDF9 圣水洞画廊奶油灰泥区间）
            float3 creamCorner = float3(0.9451, 0.9216, 0.8824); // #F1EBE1
            float3 creamMid    = float3(0.9647, 0.9451, 0.9059); // #F6F1E7
            float3 creamLit    = float3(0.9922, 0.9804, 0.9569); // #FCF9F3

            // 手工批刀深浅奶油云斑（柔和自然哑光色差）
            float plasterMottle = clamp(plaster.x * 0.76 + (hC - 0.18) * 0.46, 0.0, 1.0);
            float3 wallAlbedo = mix(creamCorner, creamLit, smoothstep(0.18, 0.84, plasterMottle));
            wallAlbedo = mix(wallAlbedo, creamMid, 0.26);

            // 柔和矿砂明暗 + 稀疏亮奶油微骨料点 + 轻微气孔影
            float gritAlbedoContrast = (mineral.x - 0.5) * (0.020 * roughnessGain);
            float3 quartzColor = float3(0.998, 0.994, 0.986);
            wallAlbedo += float3(gritAlbedoContrast);
            wallAlbedo = mix(wallAlbedo, quartzColor, quartzSpeck * 0.22);
            wallAlbedo *= mix(1.0, 0.972, pitDepth);

            // 3. 顶部 3600K 轨道射灯大角度掠射光（Grazing Light）+ Oren-Nayar 粗糙漫反射
            float2 lampUv = float2(0.50 + tilt.x * 0.042 - swipe * 0.024, -0.06 + tilt.y * 0.014);
            float dy = max(uv.y - lampUv.y, 0.02);
            float beamAxisX = lampUv.x + tilt.x * dy * 0.052;
            float dx = abs(uv.x - beamAxisX);

            // 椭圆洗墙光锥：中心聚焦中央 3D 画框区域，边缘自然平滑渐隐至深炭灰墙角
            float focusSpread = clamp(uFocusSpreadScale, 0.88, 1.22);
            float focusY = clamp(uFocusCenterY, 0.40, 0.54);
            float coneHalfWidth = (0.21 + dy * 0.43) * focusSpread;
            float widePenumbraWidth = (0.35 + dy * 0.66) * focusSpread;
            float innerWash = exp(-pow(dx / max(coneHalfWidth, 0.05), 2.05));
            float outerWash = exp(-pow(dx / max(widePenumbraWidth, 0.08), 1.75)) * 0.46;
            float verticalFalloff = smoothstep(-0.04, 0.14, uv.y) * (1.0 - smoothstep(0.54, 1.04, uv.y) * 0.80);
            float trackCone = clamp((innerWash * 0.76 + outerWash * 0.42) * verticalFalloff, 0.0, 1.0);

            // 画框正后方椭圆聚焦洗墙光池
            float2 focusCenter = float2(0.50 + tilt.x * 0.024 - swipe * 0.028, focusY + tilt.y * 0.016);
            float2 focusVec = (uv - focusCenter) * float2(1.0 / (0.42 * focusSpread), 1.0 / 0.36);
            float focusPool = exp(-dot(focusVec, focusVec) * 1.48);

            // 极轻微顶部空气柔和漫射
            float2 airVec = (uv - float2(0.50 + tilt.x * 0.028, 0.09)) * float2(1.22, 1.55);
            float topAirDiffusion = exp(-dot(airVec, airVec) * 2.35) * 0.14;

            // 构建从顶部轨道射灯（位于墙面正上方略偏前 zLight 处）斜射而下的真实 3D 入射光向量 L
            float3 lightPos3D = float3(
                (lampUv.x - 0.5) * aspect + tilt.x * 0.24,
                lampUv.y - 0.14 + tilt.y * 0.12,
                zLight
            );
            float3 fragPos3D = float3((uv.x - 0.5) * aspect, uv.y, 0.0);
            float3 L = normalize(lightPos3D - fragPos3D);
            float3 V = normalize(float3(tilt.x * 0.14, tilt.y * 0.10, 1.0));
            float3 H = normalize(L + V);

            // Oren-Nayar 粗糙漫反射（能量守恒、真实矿物哑光回落）
            float sigma2 = roughness * roughness;
            float onA = 1.0 - 0.5 * (sigma2 / (sigma2 + 0.33));
            float onB = 0.45 * (sigma2 / (sigma2 + 0.09));
            float NdotL = clamp(dot(N, L), 0.0, 1.0);
            float NdotV = clamp(dot(N, V), 0.0, 1.0);
            float NdotH = clamp(dot(N, H), 0.0, 1.0);
            float flatNdotL = clamp(L.z, 0.05, 1.0);

            float onS = dot(L, V) - NdotL * NdotV;
            float onT = mix(1.0, max(NdotL, NdotV), step(0.0, onS));
            float orenNayar = NdotL * (onA + onB * onS / max(onT, 0.001));

            // 掠射光颗粒立体咬合（Grazing Relief）：
            // 向光颗粒顶面（NdotL > flatNdotL）捕获 3600K 微暖光；背光底面（NdotL < flatNdotL）形成极微颗粒自阴影
            float grazingDelta = (NdotL - flatNdotL) / max(flatNdotL, 0.18);
            float microLitCrest = clamp(grazingDelta, 0.0, 1.25);
            float microSelfShadow = clamp(-grazingDelta, 0.0, 1.0);
            float grainShadowFactor = 1.0 - microSelfShadow * (0.10 * roughnessGain);

            // 批刀抹平高点的极轻柔干性灰泥微光
            float specExp = mix(7.0, 18.0, (0.95 - roughness) / 0.19);
            float dryMineralSheen = pow(max(NdotH, 0.0001), specExp)
                * (0.008 + 0.014 * burnishedHigh)
                * (1.0 - pitDepth * 0.65)
                * (0.65 + 0.35 * mineral.x);

            // 柔和自然天光暖白漫射
            float3 warmDaylight = float3(1.000, 0.986, 0.954);
            float spotlightEnergy = clamp((trackCone * 0.68 + focusPool * 0.46 + topAirDiffusion) * spotGain, 0.0, 1.15);

            // 暖奶油灰泥自然受光层次（通透明亮，墙角极轻柔和收边）
            float cornerVignette = 1.0 - smoothstep(0.52, 1.26, length((uv - float2(0.50, 0.46)) * float2(1.10, 1.04))) * 0.048;
            float ambientTerm = 0.948 * cornerVignette * cavityAo;
            float directDiffuse = spotlightEnergy * (0.036 + 0.062 * orenNayar) * cavityAo * grainShadowFactor;

            float3 litWall = wallAlbedo * clamp(ambientTerm + directDiffuse, 0.88, 1.03);
            // 柔和掠射天光咬住批刀横纹与细砂顶面
            float grazingHighlight = spotlightEnergy * (0.010 * orenNayar + 0.020 * microLitCrest * (0.55 + 0.45 * mineral.x) + dryMineralSheen) * cavityAo;
            litWall += warmDaylight * grazingHighlight;

            // 4. 照片主色墙面自然漫反射（严格 <= 12%，浅奶油墙面上呈通透柔粉彩反光、绝不脏灰）
            float bounceStrength = clamp(uPhotoBounceStrength, 0.0, 0.12);
            if (bounceStrength > 0.0005) {
                float2 bounceCenter = float2(0.50 - swipe * 0.036 + tilt.x * 0.018, focusY + 0.03 + tilt.y * 0.014);
                float2 bounceVec = (uv - bounceCenter) * float2(1.0 / (0.44 * focusSpread), 1.0 / 0.34);
                float bounceEnvelope = exp(-dot(bounceVec, bounceVec) * 1.55);
                float wallBounceMask = bounceEnvelope * (0.45 + 0.55 * clamp(focusPool + trackCone * 0.5, 0.0, 1.0));
                float3 safePhotoTint = clamp(uPhotoTintColor, 0.0, 1.0);
                litWall = mix(litWall, safePhotoTint, bounceStrength * wallBounceMask);
            }

            // 5. 下拉暗房 / 上滑相机时的柔和轻度压暗
            float dim = clamp(uDimAmount, 0.0, 0.65);
            litWall *= (1.0 - dim * 0.38);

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
 * 美术馆深炭灰微水泥展墙 + 3600K 轨道射灯掠射光背景修饰符（第 82 轮静态预烘焙高性能架构）：
 * - 通过 [MicroCementWallTextureCache] 在 `Dispatchers.Default` 后台线程按 `0.65×–0.75×`（硬上限 `720×1600` 防 OOM）
 *   一次性离线预烘焙三频物理微水泥底纹（宏观批刀起伏 + 中频骨料气孔 + 高频矿砂颗粒 + 4-tap 有限差分法线 +
 *   3600K 顶光掠射与 Oren-Nayar 粗糙质感），并按宽高分桶 LRU 缓存最多 2 张；
 * - 未烘焙完成前立即绘制极轻量深炭灰 `#141517` + 3600K 顶部径向微光渐变，零首帧阻塞、零闪烁；
 * - 烘焙就绪后每帧仅执行单次廉价 `drawImage` 绘制缓存微水泥纹理 + 极轻量照片主色 OKLab 漫反射
 *   `Brush.radialGradient`（严格 `<= 12%` 叠光），**每帧零全屏 AGSL 5-tap fBM 重算**；
 * - 支持 [gyroTiltXProvider] / [gyroTiltYProvider] / [swipeOffsetProvider] / [dimAmountProvider] 仅在绘制阶段读取，
 *   彻底消除高频状态变化引发的 Composable 重组。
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
    materialSpec: MicroCementWallMaterialSpec = MuseumWallLightingContract.computeMicroCementWallMaterialSpec(
        isThermalGuard = isThermalGuard,
    ),
    gyroTiltXProvider: (() -> Float)? = null,
    gyroTiltYProvider: (() -> Float)? = null,
    swipeOffsetProvider: (() -> Float)? = null,
    dimAmountProvider: (() -> Float)? = null,
    wallTintBlendProvider: (() -> GalleryWallTintBlendSpec)? = null,
    spotlightBreathGainProvider: (() -> Float)? = null,
): Modifier = composed {
    val effectiveThermalGuard = isThermalGuard || materialSpec.isThermalGuard
    val safeSpotlight = if (spotlightIntensity.isFinite()) spotlightIntensity.coerceIn(0f, 1.35f) else 1.0f
    val safeFocusCenterY = if (focusCenterY.isFinite()) focusCenterY.coerceIn(0.40f, 0.54f) else 0.46f
    val safeFocusSpreadScale = if (focusSpreadScale.isFinite()) focusSpreadScale.coerceIn(0.88f, 1.22f) else 1.0f
    val safeBounceStrength = if (photoBounceTint.bounceRatio.isFinite()) {
        photoBounceTint.bounceRatio.coerceIn(0f, MuseumMicroCementWallShader.MAX_PHOTO_BOUNCE_RATIO)
    } else {
        0f
    }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val bakeTarget = remember(
        viewportSize.width,
        viewportSize.height,
        effectiveThermalGuard,
        materialSpec.surfaceRoughnessGain,
        materialSpec.trowelScale,
        materialSpec.spotlightZOffset,
    ) {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) {
            null
        } else {
            MicroCementWallTextureCacheContract.computeBakeTarget(
                viewportWidthPx = viewportSize.width,
                viewportHeightPx = viewportSize.height,
                isThermalGuard = effectiveThermalGuard,
                materialSpec = materialSpec,
            )
        }
    }

    var bakedWallBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    // 命中 LRU 缓存时直接复用，零闪烁；未命中时在 Dispatchers.Default 后台异步预烘焙，绝不阻塞主线程
    val cachedNow = bakeTarget?.let { MicroCementWallTextureCache.getCached(it) }
    val activeWallBitmap = cachedNow ?: bakedWallBitmap

    LaunchedEffect(bakeTarget?.bucketKey) {
        val target = bakeTarget ?: return@LaunchedEffect
        val existing = MicroCementWallTextureCache.getCached(target)
        if (existing != null) {
            bakedWallBitmap = existing
            return@LaunchedEffect
        }
        val baked = MicroCementWallTextureCache.getOrBakeAsync(
            target = target,
            materialSpec = materialSpec,
            spotlightIntensity = 1.0f,
            focusCenterY = 0.46f,
            focusSpreadScale = 1.0f,
        )
        bakedWallBitmap = baked
    }

    val bounceColor = remember(
        photoBounceTint.red,
        photoBounceTint.green,
        photoBounceTint.blue,
    ) {
        Color(
            red = photoBounceTint.red.coerceIn(0f, 1f),
            green = photoBounceTint.green.coerceIn(0f, 1f),
            blue = photoBounceTint.blue.coerceIn(0f, 1f),
            alpha = 1f,
        )
    }

    this
        .onSizeChanged { newSize ->
            if (newSize.width > 0 && newSize.height > 0 && newSize != viewportSize) {
                viewportSize = newSize
            }
        }
        .drawWithCache {
            val instantTopGlowBrush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to MuseumMicroCementWallShader.FALLBACK_WALL_LIT_COLOR.copy(
                        alpha = (0.92f * safeSpotlight).coerceIn(0f, 1.0f),
                    ),
                    0.46f to MuseumMicroCementWallShader.FALLBACK_WALL_MID_COLOR.copy(alpha = 0.90f),
                    1.00f to MuseumMicroCementWallShader.FALLBACK_WALL_CORNER_COLOR,
                ),
                center = Offset(size.width * 0.50f, size.height * (safeFocusCenterY * 0.72f)),
                radius = (size.maxDimension * 0.76f * safeFocusSpreadScale).coerceAtLeast(1f),
            )
            val bounceCenter = Offset(size.width * 0.50f, size.height * (safeFocusCenterY + 0.03f))
            val bounceRadius = (size.maxDimension * 0.56f * safeFocusSpreadScale).coerceAtLeast(1f)
            val cachedSpotlightBreathBrush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to Color(0xFFFFFDF4),
                    0.46f to Color(0xFFFFF4D6).copy(alpha = 0.45f),
                    1.00f to Color.Transparent,
                ),
                center = Offset(size.width * 0.50f, size.height * (safeFocusCenterY * 0.72f)),
                radius = (size.maxDimension * 0.68f * safeFocusSpreadScale).coerceAtLeast(1f),
            )
            val bounceOverlayBrush = if (wallTintBlendProvider == null && safeBounceStrength > 0.0005f) {
                Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to bounceColor.copy(alpha = safeBounceStrength),
                        0.55f to bounceColor.copy(alpha = safeBounceStrength * 0.45f),
                        1.00f to Color.Transparent,
                    ),
                    center = bounceCenter,
                    radius = bounceRadius,
                )
            } else {
                null
            }
            var cachedDynamicTintArgb = 0
            var cachedDynamicBounceWeight = -1f
            var cachedDynamicBounceBrush: Brush? = null

            onDrawBehind {
                val rawTiltX = gyroTiltXProvider?.invoke() ?: gyroTiltX
                val rawTiltY = gyroTiltYProvider?.invoke() ?: gyroTiltY
                val rawSwipe = swipeOffsetProvider?.invoke() ?: swipeOffset
                val rawDim = dimAmountProvider?.invoke() ?: dimAmount

                val safeTiltX = if (effectiveThermalGuard || !rawTiltX.isFinite()) 0f else rawTiltX.coerceIn(-1f, 1f)
                val safeTiltY = if (effectiveThermalGuard || !rawTiltY.isFinite()) 0f else rawTiltY.coerceIn(-1f, 1f)
                val safeSwipe = if (effectiveThermalGuard || !rawSwipe.isFinite()) {
                    0f
                } else {
                    rawSwipe.coerceIn(
                        -MuseumMicroCementWallShader.MAX_SWIPE_OFFSET,
                        MuseumMicroCementWallShader.MAX_SWIPE_OFFSET,
                    )
                }
                val safeDim = if (rawDim.isFinite()) rawDim.coerceIn(0f, 0.65f) else 0f

                val wallImage = activeWallBitmap
                if (wallImage != null) {
                    // 单次廉价 drawImage 绘制预烘焙静态微水泥纹理（微幅过扫以承载克制视差偏移，零黑边）
                    val overscanX = if (effectiveThermalGuard) 0 else (size.width * 0.016f).roundToInt()
                    val overscanY = if (effectiveThermalGuard) 0 else (size.height * 0.010f).roundToInt()
                    val shiftX = if (effectiveThermalGuard) {
                        0
                    } else {
                        ((safeSwipe * 0.012f + safeTiltX * 0.004f) * size.width)
                            .roundToInt()
                            .coerceIn(-overscanX, overscanX)
                    }
                    val shiftY = if (effectiveThermalGuard) {
                        0
                    } else {
                        (safeTiltY * 0.004f * size.height)
                            .roundToInt()
                            .coerceIn(-overscanY, overscanY)
                    }
                    drawImage(
                        image = wallImage,
                        dstOffset = IntOffset(-overscanX - shiftX, -overscanY - shiftY),
                        dstSize = IntSize(
                            width = (size.width.roundToInt() + overscanX * 2).coerceAtLeast(1),
                            height = (size.height.roundToInt() + overscanY * 2).coerceAtLeast(1),
                        ),
                        filterQuality = FilterQuality.Low,
                    )
                } else {
                    // 后台预烘焙尚未完成前：瞬时绘制深炭灰 #141517 + 3600K 顶部径向微光渐变，零首帧阻塞与闪烁
                    drawRect(color = MuseumMicroCementWallShader.FALLBACK_WALL_CORNER_COLOR)
                    drawRect(brush = instantTopGlowBrush)
                }

                // 极轻量照片主色 OKLab 漫反射叠光（严格 <= 12%）：
                // 优先在绘制期延迟读取 wallTintBlendProvider（零组合期重组，静止态命中缓存零堆分配）
                val activeBounceBrush = if (wallTintBlendProvider != null) {
                    val dynamicSpec = wallTintBlendProvider()
                    val clampedWeight = if (dynamicSpec.bounceWeight.isFinite()) {
                        dynamicSpec.bounceWeight.coerceIn(0f, GalleryAmbientOpticsCohesionContract.MAX_WALL_BOUNCE_WEIGHT)
                    } else {
                        0f
                    }
                    if (clampedWeight <= 0.0005f || dynamicSpec.isThermalStaticFallback) {
                        null
                    } else {
                        if (cachedDynamicBounceBrush == null ||
                            dynamicSpec.tintArgb != cachedDynamicTintArgb ||
                            abs(clampedWeight - cachedDynamicBounceWeight) > 0.0005f
                        ) {
                            val tintColor = Color(dynamicSpec.tintArgb)
                            cachedDynamicTintArgb = dynamicSpec.tintArgb
                            cachedDynamicBounceWeight = clampedWeight
                            cachedDynamicBounceBrush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.00f to tintColor.copy(alpha = clampedWeight),
                                    0.55f to tintColor.copy(alpha = clampedWeight * 0.45f),
                                    1.00f to Color.Transparent,
                                ),
                                center = bounceCenter,
                                radius = bounceRadius,
                            )
                        }
                        cachedDynamicBounceBrush
                    }
                } else {
                    bounceOverlayBrush
                }
                if (activeBounceBrush != null) {
                    drawRect(brush = activeBounceBrush)
                }

                // 显影同步 3600K 轨道射灯微呼吸增益（严格 <= 0.06f，零每帧堆分配，THERMAL_GUARD 自动静默跳过）
                if (!effectiveThermalGuard && spotlightBreathGainProvider != null) {
                    val rawBreath = spotlightBreathGainProvider()
                    val clampedBreath = if (rawBreath.isFinite()) {
                        rawBreath.coerceIn(0f, PixelNeedleDevelopChoreographyContract.MAX_WALL_SPOTLIGHT_BREATH_GAIN)
                    } else {
                        0f
                    }
                    if (clampedBreath > 0.0005f) {
                        drawRect(
                            brush = cachedSpotlightBreathBrush,
                            alpha = clampedBreath,
                        )
                    }
                }

                // 暗房/相机展开时的轻柔暖灰半透明遮罩（保持浅奶油墙面透气感）
                if (safeDim > 0.001f) {
                    drawRect(color = Color(0xFF1F1D1B).copy(alpha = safeDim * 0.42f))
                }
            }
        }
}
