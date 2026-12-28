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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
 * 严格 1:1 正圆形真 PBR 法线贴图 3D 金属浮雕徽章：
 * - 加载对应徽章的 albedoBitmap 与 normalBitmap 为 Android BitmapShader
 * - 耦合实时旋转角 uRotYRad / uRotXRad 与过冲扫光 uSweepBoost
 * - 在 |sin(rotationY)| > 0.35f 时叠加 4 层沿 X 轴错位 ±1.2dp * sin(rotationY) 的暗金/亮银厚边层，消除 90° 侧看“纸片”破绽
 * - 翻转至背面（cos(rotationY) < 0）时呈现金属拉丝与篆刻年份/铭文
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

    val isGold = moment.rarityLevel() >= 1f
    val rimBrush = remember(isGold) {
        if (isGold) {
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFFFFF8E8),
                    Color(0xFFE7BA5C),
                    Color(0xFF9F7326),
                )
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFFFFFFFF),
                    Color(0xFFD7D2C8),
                    Color(0xFF979084),
                )
            )
        }
    }

    val rotYRad = (rotationYDeg * PI / 180.0).toFloat()
    val rotXRad = (rotationXDeg * PI / 180.0).toFloat()
    val sinY = sin(rotYRad)
    val showThicknessRim = abs(sinY) > 0.35f
    val isBackFace = LifeCameraMotion.isBadgeBackFaceVisible(rotationYDeg)

    val edgeColors = remember(isGold) {
        if (isGold) {
            listOf(
                Color(0xFF8C621B),
                Color(0xFFB58632),
                Color(0xFFD6A84E),
                Color(0xFF7D5615),
            )
        } else {
            listOf(
                Color(0xFF8B857B),
                Color(0xFFB5B0A6),
                Color(0xFFDCD8D0),
                Color(0xFF7A746B),
            )
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.aspectRatio(1f),
    ) {
        // 3D 金属厚边挤出层：|sin(rotationY)| > 0.35f 时叠加 4 层沿 X 轴错位 ±1.2dp * sin(rotationY) 的暗金/亮银厚边
        if (showThicknessRim) {
            val offsets = floatArrayOf(-1.2f, -0.4f, 0.4f, 1.2f)
            offsets.forEachIndexed { idx, factor ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            cameraDistance = 12f * density
                            rotationY = rotationYDeg
                            rotationX = rotationXDeg
                            translationX = (factor * sinY).dp.toPx()
                        }
                        .clip(CircleShape)
                        .background(edgeColors[idx])
                        .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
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
                    ambientColor = LifeColors.InkCharcoal.copy(alpha = 0.42f),
                    spotColor = LifeColors.WarmShadow.copy(alpha = 0.56f),
                )
                .clip(CircleShape)
                .border(
                    width = 1.6.dp,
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

                    drawCircle(brush = shaderBrush)
                }
            } else {
                // 背面：金属拉丝与篆刻年份/铭文（水平翻转校正，使文字正向可读）
                MedallionEngravedBackFace(
                    moment = moment,
                    isGold = isGold,
                    inscriptionYear = inscriptionYear,
                    tiltX = tiltX,
                    tiltY = tiltY,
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
    isGold: Boolean,
    inscriptionYear: String,
    tiltX: Float,
    tiltY: Float,
    modifier: Modifier = Modifier,
) {
    val baseColors = remember(isGold) {
        if (isGold) {
            listOf(Color(0xFFF3D999), Color(0xFFD5A94E), Color(0xFFA67926))
        } else {
            listOf(Color(0xFFF2F0EC), Color(0xFFD1CCC2), Color(0xFF9C968B))
        }
    }
    val inkColor = if (isGold) Color(0xFF4D340B) else Color(0xFF2B2A28)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.5f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            // 金属拉丝底面渐变
            drawCircle(
                brush = Brush.linearGradient(
                    colors = baseColors,
                    start = Offset(size.width * (0.15f + tiltX * 0.12f), size.height * (0.10f + tiltY * 0.12f)),
                    end = Offset(size.width * 0.88f, size.height * 0.90f),
                ),
                radius = r,
                center = center,
            )
            // 细密同心车削金属拉丝纹
            for (ring in 1..6) {
                val frac = 0.24f + ring * 0.105f
                drawCircle(
                    color = Color.White.copy(alpha = if (ring % 2 == 0) 0.16f else 0.08f),
                    radius = r * frac,
                    center = center,
                    style = Stroke(width = 0.8.dp.toPx()),
                )
            }
            // 内嵌篆刻双环边线
            drawCircle(
                color = inkColor.copy(alpha = 0.34f),
                radius = r * 0.80f,
                center = center,
                style = Stroke(width = 1.1.dp.toPx()),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.45f),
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
                text = "人生相机 · 典藏",
                color = inkColor.copy(alpha = 0.72f),
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.Medium,
                fontSize = 10.sp,
                letterSpacing = 1.6.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = moment.title,
                color = inkColor,
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                letterSpacing = 1.8.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "EST · $inscriptionYear",
                color = inkColor.copy(alpha = 0.78f),
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 1.4.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}
