package com.lifecamera.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.data.BadgeRarity
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.shaders.MedallionShader
import com.lifecamera.app.ui.motion.LifeCameraMotion
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * 生成 3D 徽章翻面后的统一中文标识前缀（与整机年轻中文语境保持一致，零古风词）。
 */
fun formatMedallionBackHeader(rarity: BadgeRarity): String = "人生相机 · ${rarity.displayName}"

/**
 * 进程级 PBR 徽章位图缓存（避免 16 套 Albedo/Normal 贴图重复解码）。
 */
private object MedallionBitmapCache {
    private val cache = LruCache<String, Bitmap>(40)

    val fallbackAlbedo: Bitmap by lazy {
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(228, 198, 138))
        }
    }

    val fallbackNormal: Bitmap by lazy {
        // 切线空间平坦法线 (0.5, 0.5, 1.0) -> RGB(128, 128, 255)
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(128, 128, 255))
        }
    }

    fun getCached(path: String): Bitmap? = cache.get(path)

    fun decodeAsset(context: Context, path: String, fallbackPath: String): Bitmap? {
        cache.get(path)?.let { return it }
        val decoded = decodeSingle(context, path) ?: decodeSingle(context, fallbackPath)
        if (decoded != null) {
            cache.put(path, decoded)
        }
        return decoded
    }

    private fun decodeSingle(context: Context, path: String): Bitmap? {
        if (path.isBlank()) return null
        return runCatching {
            context.assets.open(path).use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }.getOrNull()
    }
}

/**
 * 严格 1:1 正圆形真 PBR 法线贴图 3D 金属浮雕徽章（7 级稀有度同构分色版）：
 * - 加载对应徽章的 albedoBitmap 与 normalBitmap 为 Android BitmapShader
 * - 将 7 级 BadgeRarity 的金属基色、高光棱与全息棱镜权重同步注入 MedallionShader、外金属环与 4 层 3D 厚边
 * - 翻转至背面（cos(rotationY) < 0）时呈现对应稀有度拉丝金属底面与篆刻场景名/稀有度/年份
 */
@Composable
fun MedallionCoin(
    moment: MomentDefinition,
    modifier: Modifier = Modifier,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    elevationDp: Float = 10f,
    rotationYDeg: Float = 0f,
    rotationXDeg: Float = 0f,
    sweepBoost: Float = 0f,
    inscriptionYear: String = "2026",
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val rarity = remember(moment.rarity) { moment.resolvedRarity() }
    val albedoPath = remember(moment.albedoAsset) { moment.normalizedAlbedoAsset() }
    val normalPath = remember(moment.albedoAsset, moment.normalAsset) { moment.normalizedNormalAsset() }

    var albedoBitmap by remember(albedoPath) {
        mutableStateOf(MedallionBitmapCache.getCached(albedoPath) ?: MedallionBitmapCache.fallbackAlbedo)
    }
    var normalBitmap by remember(normalPath) {
        mutableStateOf(MedallionBitmapCache.getCached(normalPath) ?: MedallionBitmapCache.fallbackNormal)
    }

    LaunchedEffect(albedoPath, normalPath) {
        val loaded = withContext(Dispatchers.IO) {
            val a = MedallionBitmapCache.decodeAsset(context, albedoPath, "badges/first_steps_albedo.png")
            val n = MedallionBitmapCache.decodeAsset(context, normalPath, "badges/first_steps_normal.png")
            a to n
        }
        loaded.first?.let { albedoBitmap = it }
        loaded.second?.let { normalBitmap = it }
    }

    val shader = remember { MedallionShader.createRuntimeShader() }
    val shaderBrush = remember(shader) { ShaderBrush(shader) }
    val albedoShader = remember(albedoBitmap) {
        BitmapShader(albedoBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }
    val normalShader = remember(normalBitmap) {
        BitmapShader(normalBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }
    val albedoMatrix = remember { Matrix() }
    val normalMatrix = remember { Matrix() }

    val infinite = rememberInfiniteTransition(label = "medallion_time")
    val time by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 62.83f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "medallion_phase",
    )

    // 7 级稀有度轻 3D 珠宝糖果外金属环渐变（增强日光奶油白底上的边缘高光反射对比度）
    val rimBrush = remember(rarity) {
        Brush.linearGradient(
            colorStops = arrayOf(
                0.00f to lerp(rarity.highlightRim, Color.White, 0.42f),
                0.28f to rarity.highlightRim,
                0.68f to rarity.metalBase,
                1.00f to lerp(rarity.shadowEdge, Color(0xFF1A1816), 0.14f),
            )
        )
    }

    val rotYRad = (rotationYDeg * PI / 180.0).toFloat()
    val rotXRad = (rotationXDeg * PI / 180.0).toFloat()
    val sinY = sin(rotYRad)
    val isBackFace = LifeCameraMotion.isBadgeBackFaceVisible(rotationYDeg)

    // 7 级稀有度 4 层 3D 侧壁厚棱颜色
    val edgeColors = remember(rarity) {
        listOf(
            lerp(rarity.shadowEdge, Color.Black, 0.22f),
            rarity.shadowEdge,
            lerp(rarity.shadowEdge, rarity.metalBase, 0.58f),
            lerp(rarity.metalBase, rarity.highlightRim, 0.42f),
        )
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.aspectRatio(1f),
    ) {
        // 连续无跳变 3D 金属单侧厚边挤出层：沿 -sign(sinY) 方向随 |sinY| 连续生长，消除阈值突变
        if (abs(sinY) > 0.005f) {
            val extrudeDir = if (sinY >= 0f) -1f else 1f
            val depthStepsDp = floatArrayOf(3.2f, 2.3f, 1.4f, 0.6f)
            depthStepsDp.forEachIndexed { idx, depthDp ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            cameraDistance = 12f * density
                            rotationY = rotationYDeg
                            rotationX = rotationXDeg
                            translationX = (extrudeDir * depthDp * abs(sinY)).dp.toPx()
                        }
                        .clip(CircleShape)
                        .background(edgeColors[idx])
                        .border(0.8.dp, rarity.highlightRim.copy(alpha = 0.24f), CircleShape)
                )
            }
        }

        // 主 1:1 正圆金属徽章面（正面真 PBR 法线渲染 / 背面拉丝金属与篆刻铭文）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    cameraDistance = 12f * density
                    rotationY = rotationYDeg
                    rotationX = rotationXDeg
                }
                .shadow(
                    elevation = elevationDp.dp,
                    shape = CircleShape,
                    clip = false,
                    ambientColor = Color(0xFF2A2622).copy(alpha = 0.28f),
                    spotColor = rarity.shadowEdge.copy(alpha = 0.50f),
                )
                .clip(CircleShape)
                .border(
                    width = 2.0.dp,
                    brush = rimBrush,
                    shape = CircleShape,
                )
        ) {
            if (!isBackFace) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width.coerceAtLeast(1f)
                    val h = size.height.coerceAtLeast(1f)

                    albedoMatrix.reset()
                    albedoMatrix.setScale(
                        w / albedoBitmap.width.coerceAtLeast(1).toFloat(),
                        h / albedoBitmap.height.coerceAtLeast(1).toFloat(),
                    )
                    albedoShader.setLocalMatrix(albedoMatrix)

                    normalMatrix.reset()
                    normalMatrix.setScale(
                        w / normalBitmap.width.coerceAtLeast(1).toFloat(),
                        h / normalBitmap.height.coerceAtLeast(1).toFloat(),
                    )
                    normalShader.setLocalMatrix(normalMatrix)

                    shader.setInputShader("uAlbedo", albedoShader)
                    shader.setInputShader("uNormal", normalShader)
                    shader.setFloatUniform("uResolution", w, h)
                    shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
                    shader.setFloatUniform("uTime", time)
                    shader.setFloatUniform("uRarity", moment.rarityLevel())
                    shader.setFloatUniform("uRotYRad", rotYRad)
                    shader.setFloatUniform("uRotXRad", rotXRad)
                    shader.setFloatUniform("uSweepBoost", sweepBoost.coerceIn(0f, 1.5f))
                    shader.setFloatUniform("uMetalTint", rarity.metalBase.red, rarity.metalBase.green, rarity.metalBase.blue)
                    shader.setFloatUniform("uHighlightTint", rarity.highlightRim.red, rarity.highlightRim.green, rarity.highlightRim.blue)
                    shader.setFloatUniform("uPrismFactor", rarity.prismFactor)

                    drawCircle(brush = shaderBrush)
                }
            } else {
                // 背面：7 级稀有度拉丝金属与篆刻场景名/年份（水平翻转校正，耦合 rotationYDeg 动态扫光）
                MedallionEngravedBackFace(
                    moment = moment,
                    rarity = rarity,
                    inscriptionYear = inscriptionYear,
                    tiltX = tiltX,
                    tiltY = tiltY,
                    rotationYDeg = rotationYDeg,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { scaleX = -1f },
                )
            }
        }
    }
}

@Composable
private fun MedallionEngravedBackFace(
    moment: MomentDefinition,
    rarity: BadgeRarity,
    inscriptionYear: String,
    tiltX: Float,
    tiltY: Float,
    rotationYDeg: Float,
    modifier: Modifier = Modifier,
) {
    val baseColors = remember(rarity) {
        listOf(
            rarity.highlightRim,
            rarity.metalBase,
            rarity.shadowEdge,
        )
    }
    val inkColor = remember(rarity) {
        lerp(rarity.shadowEdge, Color(0xFF141210), 0.62f)
    }
    val sweepShift = sin(rotationYDeg * PI / 180.0).toFloat()

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.5f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            // 7 级金属拉丝底面渐变（随旋转角与陀螺仪动态流动）
            drawCircle(
                brush = Brush.linearGradient(
                    colors = baseColors,
                    start = Offset(
                        size.width * (0.15f + tiltX * 0.14f + sweepShift * 0.22f),
                        size.height * (0.10f + tiltY * 0.14f),
                    ),
                    end = Offset(
                        size.width * (0.88f + sweepShift * 0.12f),
                        size.height * 0.90f,
                    ),
                ),
                radius = r,
                center = center,
            )
            // 耦合旋转角的斜向金属高光扫带（强化日光下的通透珠宝光泽）
            val bandCenter = (0.5f + sweepShift * 0.36f + tiltX * 0.14f).coerceIn(0.08f, 0.92f)
            drawCircle(
                brush = Brush.linearGradient(
                    colorStops = arrayOf(
                        (bandCenter - 0.24f).coerceIn(0f, 1f) to Color.Transparent,
                        bandCenter to lerp(rarity.highlightRim, Color.White, 0.32f).copy(alpha = 0.42f),
                        (bandCenter + 0.24f).coerceIn(0f, 1f) to Color.Transparent,
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height),
                ),
                radius = r,
                center = center,
            )
            // 细密同心车削金属拉丝纹
            for (ring in 1..6) {
                val frac = 0.24f + ring * 0.105f
                drawCircle(
                    color = Color.White.copy(alpha = if (ring % 2 == 0) 0.18f else 0.08f),
                    radius = r * frac,
                    center = center,
                    style = Stroke(width = 0.8.dp.toPx()),
                )
            }
            // 内嵌篆刻双环边线
            drawCircle(
                color = inkColor.copy(alpha = 0.36f),
                radius = r * 0.80f,
                center = center,
                style = Stroke(width = 1.1.dp.toPx()),
            )
            drawCircle(
                color = rarity.highlightRim.copy(alpha = 0.52f),
                radius = r * 0.77f,
                center = center,
                style = Stroke(width = 0.8.dp.toPx()),
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 18.dp),
        ) {
            Text(
                text = formatMedallionBackHeader(rarity),
                color = inkColor.copy(alpha = 0.80f),
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 0.8.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = moment.title,
                color = inkColor,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                letterSpacing = 0.6.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "EST · $inscriptionYear",
                color = inkColor.copy(alpha = 0.80f),
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 1.4.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}
