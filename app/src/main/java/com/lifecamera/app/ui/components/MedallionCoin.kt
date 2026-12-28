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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.shaders.MedallionShader
import com.lifecamera.app.ui.theme.LifeColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
 * - 通过 RuntimeShader.setInputShader("uAlbedo", ...) 与 setInputShader("uNormal", ...) 传入 AGSL
 * - 结合全局左上 40° 主光与陀螺仪倾斜向量实时计算切线空间 Blinn-Phong 高光、菲涅尔金属反光与 3D 外环倒角
 */
@Composable
fun MedallionCoin(
    moment: MomentDefinition,
    modifier: Modifier = Modifier,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    elevationDp: Float = 10f,
) {
    val context = LocalContext.current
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

    val rimBrush = remember(moment.rarity) {
        if (moment.rarityLevel() >= 1f) {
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

    Box(
        modifier = modifier
            .aspectRatio(1f)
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

            drawCircle(brush = shaderBrush)
        }
    }
}
