package com.lifecamera.app.ui.album

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.Disposable
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.ContactSheetContract
import com.lifecamera.app.data.DarkroomBucketContract
import com.lifecamera.app.data.LocalAlbumBucket
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.data.LocalAlbumRepository
import com.lifecamera.app.data.PaperJournalStorage
import com.lifecamera.app.data.ThumbnailDecodeSize
import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.accessibility.AppAccessibilityLabelSpec
import com.lifecamera.app.ui.camera.DualCameraResilienceContract
import com.lifecamera.app.ui.camera.PermissionUiState
import com.lifecamera.app.ui.darkroom.BatchImportProgress
import com.lifecamera.app.ui.darkroom.BatchSelectionState
import com.lifecamera.app.ui.darkroom.DarkroomBatchImportContract
import com.lifecamera.app.ui.darkroom.DarkroomLightboxCraftContract
import com.lifecamera.app.ui.darkroom.DarkroomScrollDirection
import com.lifecamera.app.ui.darkroom.DarkroomScrollPerformanceAndTactileContract
import com.lifecamera.app.ui.darkroom.DarkroomTactileEvent
import com.lifecamera.app.ui.layout.EdgeToEdgeInsetsContract
import com.lifecamera.app.ui.museum.DarkroomJournalInkDotSpec
import com.lifecamera.app.ui.museum.GalleryAndDarkroomFlowCohesionContract
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.ContrastTypographyContract
import com.lifecamera.app.ui.theme.LifeFonts
import com.lifecamera.app.ui.theme.MuseumTypographyTokens
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 暗房接触印相抽屉（Darkroom Contact Sheet Drawer）物理弹簧与两段展开契约（支持 JVM 单测校验）：
 * - 沉稳阻尼弹簧：`dampingRatio = 0.88f, stiffness = 380f`；
 * - 两段式高度：半屏快选态 `0.58f` ↔ 全屏灯箱态 `0.92f`；
 * - 抽屉升起时，上方 3D 画框柔和微缩退让：`scale 1.0f -> 0.94f`。
 */
object ContactSheetDrawerPhysics {
    const val CLOSED_FRACTION: Float = 0f
    const val HALF_SHEET_FRACTION: Float = 0.58f
    const val FULL_SHEET_FRACTION: Float = 0.92f
    const val GALLERY_MIN_SCALE: Float = 0.94f
    const val GALLERY_MAX_SHIFT_UP_DP: Float = 32f
    const val SPRING_DAMPING_RATIO: Float = 0.88f
    const val SPRING_STIFFNESS: Float = 380f
    const val FLING_VELOCITY_THRESHOLD_PX: Float = 680f
    const val BASE_HEADER_TOP_PADDING_DP: Float = 10f
    const val FULL_SHEET_EXTRA_TOP_PADDING_DP: Float = 10f
    const val FULL_SHEET_STATUS_BAR_RATIO: Float = 0.35f
    const val BASE_HANDLE_TO_TITLE_GAP_DP: Float = 12f
    const val FULL_SHEET_HANDLE_TO_TITLE_EXTRA_DP: Float = 2f

    val DrawerSpring = spring<Float>(
        dampingRatio = SPRING_DAMPING_RATIO,
        stiffness = SPRING_STIFFNESS,
    )

    /** 计算由半屏（58%）向全屏灯箱态（92%）过渡的归一化展开进度（`0f..1f`）。 */
    fun computeFullExpandProgress(sheetFraction: Float): Float {
        val span = (FULL_SHEET_FRACTION - HALF_SHEET_FRACTION).coerceAtLeast(0.01f)
        return ((sheetFraction - HALF_SHEET_FRACTION) / span).coerceIn(0f, 1f)
    }

    /**
     * 计算抽屉顶栏动态安全内距（dp）：
     * - 半屏态（<= 58%）保持紧致利落的 `10.dp`；
     * - 展开至全屏灯箱态（92%）时平滑叠加约 `10.dp` 顶部呼吸留白与状态栏比例安全距，彻底避开系统状态栏。
     */
    fun computeHeaderTopPaddingDp(sheetFraction: Float, statusBarTopDp: Float): Float {
        val t = computeFullExpandProgress(sheetFraction)
        val safeStatusBarDp = statusBarTopDp.coerceAtLeast(0f)
        return BASE_HEADER_TOP_PADDING_DP + (FULL_SHEET_EXTRA_TOP_PADDING_DP + safeStatusBarDp * FULL_SHEET_STATUS_BAR_RATIO) * t
    }

    /** 计算胶片光轨把手与「暗房底片库」标题之间的动态垂直留白（dp）。 */
    fun computeHandleToTitleGapDp(sheetFraction: Float): Float {
        val t = computeFullExpandProgress(sheetFraction)
        return BASE_HANDLE_TO_TITLE_GAP_DP + FULL_SHEET_HANDLE_TO_TITLE_EXTRA_DP * t
    }

    /** 计算抽屉展开进度对应的画廊中央 3D 画框微缩比例（`1.0f -> 0.94f`）。 */
    fun computeGalleryYieldScale(sheetFraction: Float): Float {
        val t = (sheetFraction / HALF_SHEET_FRACTION).coerceIn(0f, 1f)
        return 1f - (1f - GALLERY_MIN_SCALE) * t
    }

    /** 计算抽屉升起时画廊中央 3D 画框的柔和上移退让距离（dp）。 */
    fun computeGalleryYieldShiftUpDp(sheetFraction: Float): Float {
        val t = (sheetFraction / HALF_SHEET_FRACTION).coerceIn(0f, 1f)
        return GALLERY_MAX_SHIFT_UP_DP * t
    }

    /** 计算外部暗幕遮罩透明度（柔和压暗，不突兀）。 */
    fun computeScrimAlpha(sheetFraction: Float): Float {
        return (sheetFraction / FULL_SHEET_FRACTION).coerceIn(0f, 1f) * 0.52f
    }

    /** 根据松手时的展开高度占比与纵向速度解析顶部下拉抽屉目标停靠档位（关闭 / 半屏 0.58 / 全屏 0.92）。 */
    fun resolveSnapFraction(currentFraction: Float, velocityYPxPerSec: Float): Float {
        return when {
            velocityYPxPerSec > FLING_VELOCITY_THRESHOLD_PX -> {
                if (currentFraction < HALF_SHEET_FRACTION * 0.72f) HALF_SHEET_FRACTION else FULL_SHEET_FRACTION
            }
            velocityYPxPerSec < -FLING_VELOCITY_THRESHOLD_PX -> {
                if (currentFraction > (HALF_SHEET_FRACTION + FULL_SHEET_FRACTION) * 0.52f) {
                    HALF_SHEET_FRACTION
                } else {
                    CLOSED_FRACTION
                }
            }
            currentFraction < 0.24f -> CLOSED_FRACTION
            currentFraction < 0.75f -> HALF_SHEET_FRACTION
            else -> FULL_SHEET_FRACTION
        }
    }
}

/**
 * 暗房接触印相网格项稳定 `contentType` 枚举（保障 LazyVerticalGrid 120fps 节点复用零抖动）。
 */
internal enum class ContactSheetItemContentType {
    DATE_HEADER,
    PHOTO_TILE,
}

/**
 * 暗房底片库媒体访问权限状态（覆盖 Android 14+ 部分授权 Selected Photos Access 闭环）。
 */
enum class DarkroomMediaAccessState {
    FULL,
    PARTIAL_SELECTED,
    DENIED,
}

/**
 * 暗房权限状态纯 Kotlin 契约（支持 JVM 单测）。
 */
object DarkroomPermissionContract {
    fun resolveAccessState(
        hasFullAccess: Boolean,
        hasSelectedAccess: Boolean,
    ): DarkroomMediaAccessState = when {
        hasFullAccess -> DarkroomMediaAccessState.FULL
        hasSelectedAccess -> DarkroomMediaAccessState.PARTIAL_SELECTED
        else -> DarkroomMediaAccessState.DENIED
    }

    fun canReadLocalPhotos(state: DarkroomMediaAccessState): Boolean {
        return state == DarkroomMediaAccessState.FULL || state == DarkroomMediaAccessState.PARTIAL_SELECTED
    }
}

/**
 * 暗房抽屉（58% ↔ 92%）与内部 `LazyVerticalGrid` 的嵌套滑动仲裁纯 Kotlin 契约（支持 JVM 单测）：
 * - 抽屉未展开至 92% 时，向上滑动优先展开抽屉，平滑过渡至全屏灯箱态后再滚动网格；
 * - 网格处于顶部且继续向下滑动时，交由抽屉接管平滑收起，绝不卡死或误触；
 * - 网格已向下滚动时，向下滑动优先回滚网格内容，触顶后再无缝衔接抽屉下拉。
 */
object DarkroomNestedScrollContract {
    const val EXPANDED_EPSILON: Float = 0.005f

    fun shouldDrawerConsumePreScroll(
        deltaY: Float,
        currentFraction: Float,
        isGridAtTop: Boolean,
    ): Boolean {
        if (!deltaY.isFinite() || deltaY == 0f) return false
        return when {
            deltaY > 0f -> currentFraction < ContactSheetDrawerPhysics.FULL_SHEET_FRACTION - EXPANDED_EPSILON
            deltaY < 0f -> isGridAtTop
            else -> false
        }
    }

    fun computeNextFractionFromDrag(
        currentFraction: Float,
        deltaY: Float,
        screenHeightPx: Float,
    ): Float {
        val safeHeight = if (screenHeightPx.isFinite() && screenHeightPx > 1f) screenHeightPx else 1f
        val safeDelta = if (deltaY.isFinite()) deltaY else 0f
        return (currentFraction + safeDelta / safeHeight)
            .coerceIn(ContactSheetDrawerPhysics.CLOSED_FRACTION, ContactSheetDrawerPhysics.FULL_SHEET_FRACTION)
    }

    fun shouldDrawerInterceptFling(
        currentFraction: Float,
        velocityY: Float,
        isGridAtTop: Boolean,
        wasDraggingDrawer: Boolean,
    ): Boolean {
        if (wasDraggingDrawer) return true
        if (!velocityY.isFinite()) return false
        val notFull = currentFraction < ContactSheetDrawerPhysics.FULL_SHEET_FRACTION - 0.01f
        if (notFull && velocityY > 0f) return true
        if (isGridAtTop && velocityY < 0f) return true
        return false
    }
}

/**
 * 暗房抽屉灵动年轻中文文案契约（支持 JVM 单测全量红线扫描，严守零古风/老人味词、零禁用词）。
 */
object DarkroomCopyContract {
    const val DRAWER_TITLE: String = "选片台"
    const val SYSTEM_PICKER_SHORT: String = "系统选图"
    const val PERMISSION_TITLE: String = "开启相册选片台"
    const val PERMISSION_BODY: String = "授权后就能在柔光观片台上按日期快速挑片，轻点直接显影进画框。"
    const val PERMISSION_PRIMARY_CTA: String = "开启相册选片台"
    const val PERMISSION_SECONDARY_CTA: String = "直接从系统相册挑"
    const val PARTIAL_ACCESS_HINT: String = "已选部分照片 · 可继续补充"
    const val PARTIAL_ACCESS_ACTION: String = "增选照片"
    const val EMPTY_ALL_TITLE: String = "观片台还是空的"
    const val EMPTY_ALL_BODY: String = "拍下眼前这一刻，或者从系统相册挑一张喜欢的照片装框吧。"
    const val EMPTY_BUCKET_TITLE: String = "这个相册里暂时空空的"
    const val EMPTY_BUCKET_BODY: String = "换个相册分桶看看，或直接从系统相册挑一张。"
    const val EMPTY_SHOW_ALL_CTA: String = "切回全部照片"
    const val EMPTY_PICKER_CTA: String = "从系统相册挑一张"

    fun allUiTexts(): List<String> = listOf(
        DRAWER_TITLE,
        SYSTEM_PICKER_SHORT,
        PERMISSION_TITLE,
        PERMISSION_BODY,
        PERMISSION_PRIMARY_CTA,
        PERMISSION_SECONDARY_CTA,
        PARTIAL_ACCESS_HINT,
        PARTIAL_ACCESS_ACTION,
        EMPTY_ALL_TITLE,
        EMPTY_ALL_BODY,
        EMPTY_BUCKET_TITLE,
        EMPTY_BUCKET_BODY,
        EMPTY_SHOW_ALL_CTA,
        EMPTY_PICKER_CTA,
    )
}

private val SheetSurfaceBg = Color(0xFFFFFDF9)
private val SheetTopRimHighlight = Color(0xFFFFFFFF)
private val SheetTopRimColor = Color(0xFFE7DFD3).copy(alpha = 0.88f)
private val SheetHairline = Color(0xFFE8E0D4)
private val SheetTitleInk = Color(0xFF1F1D1B)
private val SheetMutedInk = Color(0xFF6B655D)
private val SheetChipBg = Color(0xFFF5EFE4)
private val SheetChipActiveBg = Color(0xFFFFDF6B)
private val SheetChipActiveBorder = Color(0xFFEBC646)
private val SheetGlassCardBg = Color(0xFFFFFDF9)
private val SheetGlassCardRim = Color(0xFFE7DFD3).copy(alpha = 0.90f)
private val ContactSheetFilmFrameBorder = Color(0xFFFFFDF9).copy(alpha = 0.88f)
private val ContactSheetTileSlotBg = Color(0xFFF3ECE1)
private val ContactSheetTileShape = RoundedCornerShape(14.dp)
private val SheetBottomRoundedShape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
private val PillShape = RoundedCornerShape(999.dp)
private val GlassCardShape = RoundedCornerShape(22.dp)
private val BucketChipSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 460f)
private val BucketColorSpring = spring<Color>(dampingRatio = 0.86f, stiffness = 440f)
private val BatchSelectionGold = Color(0xFFFF7D6B)
private val BatchSelectionBadgeInk = Color(0xFFFFFDF9)
private val BatchFloatingCapsuleBg = Color(0xFFFFFDF9).copy(alpha = 0.96f)
private val BatchFloatingCapsuleRim = Color(0xFFFF7D6B).copy(alpha = 0.44f)
private val BatchProgressTrackBg = Color(0xFFEAE3D8)
private val BatchSelectionSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 460f)
private val DateScrubberSpring = spring<Float>(dampingRatio = 0.86f, stiffness = 480f)
private val DateScrubberThumbIdleColor = Color(0xFF8C857C).copy(alpha = 0.72f)
private val DateScrubberThumbActiveColor = Color(0xFFFF7D6B)
private val DateScrubberCapsuleBg = Color(0xFFFFFDF9).copy(alpha = 0.96f)
private val DateScrubberCapsuleRim = Color(0xFFFF7D6B).copy(alpha = 0.48f)
private val LoupePeekSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
)
private val LoupePreviewShape = RoundedCornerShape(20.dp)
private val LoupeScrimBaseColor = Color(0xFFFBF8F1)
private val LoupeFrameBorderColor = Color(0xFFFFFDF9).copy(alpha = 0.92f)
private val LoupeActionCapsuleBg = Color(0xFFFF7D6B)
private val LoupeActionCapsuleRim = Color(0xFFFFFDF9).copy(alpha = 0.65f)

private fun selectionIdOf(photo: LocalAlbumPhoto): String =
    if (photo.mediaId > 0L) photo.mediaId.toString() else photo.contentUri

/**
 * 选片台奶油阳极铝框 + 磨砂背光观片玻璃托盘着色器（AGSL）：
 * - 外圈 CNC 奶油阳极氧化铝倒角边框，内嵌微发光暖白均光背光磨砂观片台（`topDiffuseGlow` + 柔光漫散均匀背光）；
 * - 微颗粒磨砂玻璃质感（`darkroomMicroGrain`）；
 * - 8-bit 消色带高频微抖动（系数 `0.018`、零屏幕偏导函数、严格 Premultiplied Alpha）。
 */
internal object DarkroomSurfaceDitherShader {
    const val DITHER_AMPLITUDE: Float = 0.018f
    const val TOP_RIM_HIGHLIGHT_DP: Float = 0.5f
    const val FILM_TILE_BORDER_DP: Float = 0.5f
    const val FILM_TILE_BORDER_ALPHA: Float = 0.08f

    const val SOURCE: String = """
        uniform float2 uResolution;

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;

            // 1. 奶油阳极氧化铝外框基色与内部柔光磨砂观片玻璃背光盘
            float3 aluTop = float3(0.9608, 0.9451, 0.9176); // #F5F1EA 奶油阳极铝
            float3 aluBot = float3(0.9216, 0.8980, 0.8588); // #EBE5DB
            float3 col = mix(aluTop, aluBot, smoothstep(0.0, 1.0, uv.y));

            // 2. 观片玻璃暖白背光均光场（中央通透柔亮、四周微弱铝框凹槽压暗）
            float2 centerVec = (uv - float2(0.50, 0.54)) * float2(1.35, 1.15);
            float backlightGlow = exp(-dot(centerVec, centerVec) * 0.85);
            float topDiffuseGlow = exp(-uv.y * 7.5) * 0.026;
            float sideInsetShadow = (1.0 - smoothstep(0.0, 0.032, uv.x)) + (1.0 - smoothstep(0.0, 0.032, 1.0 - uv.x));
            col += float3(1.00, 0.992, 0.968) * (backlightGlow * 0.048 + topDiffuseGlow);
            col *= (1.0 - sideInsetShadow * 0.055);

            // 3. 细腻磨砂玻璃微颗粒 + 阳极铝水平微拉丝 + 0.018 TPDF 防色带抖动
            float n1 = hash21(floor(fragCoord) + float2(19.0, 37.0));
            float n2 = hash21(floor(fragCoord) + float2(83.0, 11.0));
            float darkroomMicroGrain = (hash21(floor(fragCoord * 0.5) + float2(41.0, 73.0)) - 0.5) * 0.008;
            float fineBrush = (hash21(float2(floor(fragCoord.x * 0.08), floor(fragCoord.y))) - 0.5) * 0.004;
            float dither = (n1 - n2) * (0.018 * 0.25);
            float3 finalRgb = clamp(col + float3(darkroomMicroGrain + fineBrush + dither), 0.0, 1.0);
            float alpha = 0.97;
            float3 premulRgb = finalRgb * alpha;
            return half4(half3(premulRgb), half(alpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    /** API 33 以下安全回退构造入口：不支持时返回 `null`。 */
    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? =
        com.lifecamera.app.shaders.AgslRuntimeGuard.createRuntimeShaderOrNull(SOURCE, sdkInt)
}

private fun queryCurrentMediaAccessState(context: Context): DarkroomMediaAccessState {
    val hasFull = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_MEDIA_IMAGES,
    ) == PackageManager.PERMISSION_GRANTED
    val hasSelected = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        false
    }
    return DarkroomPermissionContract.resolveAccessState(
        hasFullAccess = hasFull,
        hasSelectedAccess = hasSelected,
    )
}

private fun requiredMediaPermissions(): Array<String> {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
    } else {
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    }
}

/**
 * 暗房接触印相抽屉（Darkroom Contact Sheet Drawer）：
 * - 深炭黑磨砂层 `#0B0B0F`（`DarkroomSurfaceDitherShader` + 顶边 `0.5.dp` 冷白高光描边、顶部大圆角 `28.dp`）；
 * - 真实 `MediaStore.Images.Media` 分页异步读取 + Android 14+ 全量/部分照片授权闭环 + 零权限 `PickVisualMedia` 备选入口；
 * - 顶部磨砂相册分桶胶囊条（`全部底片` + 真实相册分桶 + `tnum` 计数微标 + 弹簧选中指示）+ 3 列 / 4 列接触印相密度切换；
 * - 120fps `LazyVerticalGrid` 全量绑定稳定 `key` 与 `contentType`，精确按物理槽位像素采样缩略图（`<= 512px`）零卡顿解码；
 * - 抽屉 58% ↔ 92% 拖动手势与内部网格通过 `NestedScrollConnection` 无缝仲裁，已导入底片右上角点缀暗房冷白光点防重复导入。
 */
@Composable
fun DarkroomContactSheetDrawer(
    sheetFractionAnim: Animatable<Float, *>,
    importedSourceUris: Set<String>,
    tactile: TactileEngine,
    onSelectPhoto: (uri: Uri, dateTakenMillis: Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    importedPhotoIdsBySourceUri: Map<String, String> = emptyMap(),
    batchImportProgress: BatchImportProgress = BatchImportProgress(),
    onBatchImportPhotos: (List<LocalAlbumPhoto>) -> Unit = {},
    onCancelBatchImport: () -> Unit = {},
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }.coerceAtLeast(1f)
    val journalRevision by PaperJournalStorage.journalRevision.collectAsState()

    var accessState by remember { mutableStateOf(queryCurrentMediaAccessState(context)) }
    val canReadPhotos = DarkroomPermissionContract.canReadLocalPhotos(accessState)
    var hasRequestedMediaPermissionOnce by remember { mutableStateOf(false) }
    var permissionSyncNonce by remember { mutableIntStateOf(0) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    val mediaPermissionUiState = remember(
        accessState,
        hasRequestedMediaPermissionOnce,
        permissionSyncNonce,
    ) {
        val activity = findDarkroomActivity(context)
        val shouldShowRationale = activity != null &&
            ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                Manifest.permission.READ_MEDIA_IMAGES,
            )
        DualCameraResilienceContract.resolvePermissionUiState(
            isGranted = accessState == DarkroomMediaAccessState.FULL,
            isPartialVisualGranted = accessState == DarkroomMediaAccessState.PARTIAL_SELECTED,
            hasRequestedOnce = hasRequestedMediaPermissionOnce,
            shouldShowRationale = shouldShowRationale,
        )
    }

    var photos by remember { mutableStateOf<List<LocalAlbumPhoto>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(true) }
    var selectedBucketId by remember { mutableStateOf(DarkroomBucketContract.ALL_BUCKET_ID) }
    var columnCount by remember { mutableIntStateOf(3) }
    var selectionState by remember { mutableStateOf(BatchSelectionState()) }
    var loupePeekState by remember { mutableStateOf(DarkroomLoupePeekContract.dismissPeek()) }
    var isScrubbingDate by remember { mutableStateOf(false) }
    val isBatchImporting = batchImportProgress.isRunning

    // 进入多选态或批导入进行中时，自动收回光学检片浮层，确保手势零冲突
    LaunchedEffect(selectionState.isMultiSelectMode, isBatchImporting) {
        if ((selectionState.isMultiSelectMode || isBatchImporting) && loupePeekState.isActive) {
            loupePeekState = DarkroomLoupePeekContract.dismissPeek()
        }
    }

    // 多选态或批导入进行中按返回键优先退出多选 / 取消批导入，绝不直接误关抽屉
    BackHandler(enabled = selectionState.isMultiSelectMode || isBatchImporting) {
        if (isBatchImporting) {
            tactile.haptic(HapticCue.TICK)
            onCancelBatchImport()
        } else {
            tactile.playDarkroomTactileEvent(
                event = DarkroomTactileEvent.SELECT_ALL_OR_CLEAR,
                renderTier = renderTier,
            )
            selectionState = DarkroomBatchImportContract.clearSelection()
        }
    }

    // 批量导入从运行态转为完成态时触发统一防抖礼成触觉声景
    var wasBatchImporting by remember { mutableStateOf(false) }
    LaunchedEffect(batchImportProgress.isRunning, batchImportProgress.succeededCount) {
        if (wasBatchImporting && !batchImportProgress.isRunning && batchImportProgress.succeededCount > 0) {
            tactile.playDarkroomTactileEvent(
                event = DarkroomTactileEvent.BATCH_IMPORT_COMPLETE,
                renderTier = renderTier,
            )
        }
        wasBatchImporting = batchImportProgress.isRunning
    }

    // 暗房光学放大镜检片浮层激活时，系统返回键优先丝滑收回检片浮层
    BackHandler(enabled = loupePeekState.isActive) {
        tactile.haptic(HapticCue.TICK)
        loupePeekState = DarkroomLoupePeekContract.dismissPeek()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        hasRequestedMediaPermissionOnce = true
        val updated = queryCurrentMediaAccessState(context)
        accessState = updated
        permissionSyncNonce++
        if (DarkroomPermissionContract.canReadLocalPhotos(updated)) {
            reloadNonce++
        }
    }

    // 从系统设置页授权返回后立即同步相册权限并拉取底片
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val updated = queryCurrentMediaAccessState(context)
                val becameReadable = !DarkroomPermissionContract.canReadLocalPhotos(accessState) &&
                    DarkroomPermissionContract.canReadLocalPhotos(updated)
                accessState = updated
                permissionSyncNonce++
                if (becameReadable) {
                    reloadNonce++
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun openMediaAppSettings() {
        tactile.haptic(HapticCue.TICK)
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse(DualCameraResilienceContract.buildAppSettingsUriSpec(context.packageName)),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    val systemPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            tactile.haptic(HapticCue.TICK)
            onSelectPhoto(uri, System.currentTimeMillis())
        }
    }

    fun launchSystemPicker() {
        tactile.haptic(HapticCue.TICK)
        systemPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    fun requestMediaAccess() {
        tactile.haptic(HapticCue.TICK)
        permissionLauncher.launch(requiredMediaPermissions())
    }

    // 抽屉打开且具备相册读取权限（全量或部分授权）时异步加载首批底片
    LaunchedEffect(canReadPhotos, reloadNonce) {
        if (canReadPhotos) {
            isLoading = true
            try {
                val page = LocalAlbumRepository.loadPhotosPage(context, offset = 0, limit = 180)
                photos = DarkroomBucketContract.deduplicatePhotos(page)
                hasMore = page.size >= 180
            } finally {
                isLoading = false
            }
        }
    }

    val buckets = remember(photos) { DarkroomBucketContract.aggregateBuckets(photos) }
    val activeBucketId = remember(buckets, selectedBucketId) {
        DarkroomBucketContract.resolveActiveBucketId(buckets, selectedBucketId)
    }
    LaunchedEffect(activeBucketId) {
        if (selectedBucketId != activeBucketId) {
            selectedBucketId = activeBucketId
        }
    }
    val filteredPhotos = remember(photos, activeBucketId) {
        DarkroomBucketContract.filterPhotosByBucket(photos, activeBucketId)
    }
    val dateGroups = remember(filteredPhotos) { ContactSheetContract.groupByDate(filteredPhotos) }
    val (gridItemTimestampsEpochSec, orderedGridPhotos, gridIndexToPhotoIndex) = remember(dateGroups) {
        val totalGridCount = filteredPhotos.size + dateGroups.size
        val timestamps = ArrayList<Long>(totalGridCount)
        val ordered = ArrayList<LocalAlbumPhoto>(filteredPhotos.size)
        val indexMap = IntArray(totalGridCount) { -1 }
        var gridIdx = 0
        for (group in dateGroups) {
            val headerEpochSec = (group.photos.firstOrNull()?.dateTakenMillis ?: 0L) / 1000L
            timestamps.add(headerEpochSec)
            indexMap[gridIdx] = -1
            gridIdx++
            for (photo in group.photos) {
                timestamps.add(photo.dateTakenMillis / 1000L)
                indexMap[gridIdx] = ordered.size
                ordered.add(photo)
                gridIdx++
            }
        }
        Triple(timestamps, ordered, indexMap)
    }
    val dateAnchors = remember(gridItemTimestampsEpochSec) {
        DarkroomDateScrubberContract.buildDateAnchors(gridItemTimestampsEpochSec)
    }
    val thumbnailDecodeSize = remember(configuration.screenWidthDp, density.density, columnCount, renderTier) {
        val baseSize = DarkroomBucketContract.computeThumbnailDecodeSize(
            screenWidthDp = configuration.screenWidthDp.toFloat(),
            density = density.density,
            columnCount = columnCount,
        )
        val budgetedDims = DarkroomScrollPerformanceAndTactileContract.computeThumbnailDecodeDimensions(
            screenWidthDp = configuration.screenWidthDp.toFloat(),
            density = density.density,
            columnCount = columnCount,
            renderTier = renderTier,
        )
        ThumbnailDecodeSize(
            widthPx = minOf(baseSize.widthPx, budgetedDims.widthPx).coerceAtLeast(1),
            heightPx = minOf(baseSize.heightPx, budgetedDims.heightPx).coerceAtLeast(1),
        )
    }

    val gridState = rememberLazyGridState()
    var lastObservedFirstVisibleIndex by remember(activeBucketId) { mutableIntStateOf(0) }
    var activeScrollDirection by remember(activeBucketId) { mutableStateOf(DarkroomScrollDirection.IDLE) }
    val visiblePhotoWindow by remember(gridState, gridIndexToPhotoIndex) {
        derivedStateOf {
            val visibleItems = gridState.layoutInfo.visibleItemsInfo
            var minPhotoIdx = Int.MAX_VALUE
            var maxPhotoIdx = -1
            for (item in visibleItems) {
                val idx = item.index
                if (idx in gridIndexToPhotoIndex.indices) {
                    val photoIdx = gridIndexToPhotoIndex[idx]
                    if (photoIdx >= 0) {
                        if (photoIdx < minPhotoIdx) minPhotoIdx = photoIdx
                        if (photoIdx > maxPhotoIdx) maxPhotoIdx = photoIdx
                    }
                }
            }
            if (maxPhotoIdx >= 0) minPhotoIdx to maxPhotoIdx else -1 to -1
        }
    }

    // 暗房大库可见窗热感知缩略图预取：ULTRA 向前 6 / 向后 3，THERMAL_GUARD 收缩至向前 2 / 向后 1，滑离自动取消
    LaunchedEffect(
        visiblePhotoWindow,
        orderedGridPhotos.size,
        activeBucketId,
        renderTier,
        thumbnailDecodeSize.widthPx,
        thumbnailDecodeSize.heightPx,
    ) {
        val (firstVisiblePhoto, lastVisiblePhoto) = visiblePhotoWindow
        if (firstVisiblePhoto < 0 || lastVisiblePhoto < 0 || orderedGridPhotos.isEmpty()) {
            return@LaunchedEffect
        }
        val direction = when {
            firstVisiblePhoto > lastObservedFirstVisibleIndex -> DarkroomScrollDirection.FORWARD
            firstVisiblePhoto < lastObservedFirstVisibleIndex -> DarkroomScrollDirection.BACKWARD
            else -> activeScrollDirection
        }
        lastObservedFirstVisibleIndex = firstVisiblePhoto
        activeScrollDirection = direction

        val prefetchSpec = DarkroomScrollPerformanceAndTactileContract.computeDarkroomPrefetchWindow(
            firstVisibleIndex = firstVisiblePhoto,
            lastVisibleIndex = lastVisiblePhoto,
            totalCount = orderedGridPhotos.size,
            scrollDirection = direction,
            renderTier = renderTier,
            screenWidthDp = configuration.screenWidthDp.toFloat(),
            density = density.density,
            columnCount = columnCount,
        )
        if (!prefetchSpec.hasPrefetchWork) return@LaunchedEffect

        val imageLoader = context.imageLoader
        val disposables = ArrayList<Disposable>(prefetchSpec.prefetchIndices.size)
        try {
            for (photoIndex in prefetchSpec.prefetchIndices) {
                val targetPhoto = orderedGridPhotos.getOrNull(photoIndex) ?: continue
                val prefetchRequest = ImageRequest.Builder(context)
                    .data(targetPhoto.contentUri)
                    .size(prefetchSpec.targetDecodeWidthPx, prefetchSpec.targetDecodeHeightPx)
                    .precision(Precision.INEXACT)
                    .bitmapConfig(Bitmap.Config.RGB_565)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.DISABLED)
                    .crossfade(false)
                    .build()
                disposables.add(imageLoader.enqueue(prefetchRequest))
            }
            awaitCancellation()
        } finally {
            for (disposable in disposables) {
                disposable.dispose()
            }
        }
    }
    val isThermalGuard = renderTier == CraftRenderTier.THERMAL_GUARD
    val gridScrollOffsetPx by remember(gridState) {
        derivedStateOf {
            if (gridState.firstVisibleItemIndex > 0) {
                DarkroomLightboxCraftContract.SCROLL_DEPTH_SATURATION_PX
            } else {
                gridState.firstVisibleItemScrollOffset.toFloat().coerceAtLeast(0f)
            }
        }
    }
    val loupeBackdropProgress by animateFloatAsState(
        targetValue = if (loupePeekState.isActive) 1f else 0f,
        animationSpec = LoupePeekSpring,
        label = "darkroom_loupe_backdrop_dim",
    )
    val safelightRimSpec = remember(gridScrollOffsetPx, isThermalGuard) {
        DarkroomLightboxCraftContract.computeDarkroomSafelightRimSpec(
            expandProgress = ContactSheetDrawerPhysics.computeFullExpandProgress(
                sheetFractionAnim.value.coerceIn(0f, 1f),
            ).coerceAtLeast(0.55f),
            scrollOffsetPx = gridScrollOffsetPx,
            isThermalGuard = isThermalGuard,
        )
    }
    LaunchedEffect(activeBucketId) {
        if (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0) {
            gridState.scrollToItem(0)
        }
    }

    val shouldLoadMore by remember(hasMore, isLoading, photos.size) {
        derivedStateOf {
            if (!hasMore || isLoading || photos.isEmpty()) return@derivedStateOf false
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val totalItems = gridState.layoutInfo.totalItemsCount
            totalItems > 0 && lastVisible >= totalItems - 18
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore && canReadPhotos) {
            isLoading = true
            try {
                val nextPage = LocalAlbumRepository.loadPhotosPage(
                    context = context,
                    offset = photos.size,
                    limit = 180,
                )
                if (nextPage.isEmpty()) {
                    hasMore = false
                } else {
                    photos = DarkroomBucketContract.deduplicatePhotos(photos + nextPage)
                    hasMore = nextPage.size >= 180
                }
            } finally {
                isLoading = false
            }
        }
    }

    fun settleDrawer(velocityY: Float) {
        val target = ContactSheetDrawerPhysics.resolveSnapFraction(
            currentFraction = sheetFractionAnim.value,
            velocityYPxPerSec = velocityY,
        )
        scope.launch {
            if (target <= 0.01f) {
                onDismiss()
            } else {
                val isExpandedLatch = target >= ContactSheetDrawerPhysics.FULL_SHEET_FRACTION - 0.05f
                tactile.playDarkroomDrawerLatch(expanded = isExpandedLatch)
                sheetFractionAnim.animateTo(
                    targetValue = target,
                    animationSpec = ContactSheetDrawerPhysics.DrawerSpring,
                )
            }
        }
    }

    // 顶部下拉抽屉 58% ↔ 92% 拖动手势与内部 LazyVerticalGrid 滚动的嵌套滑动仲裁连接器
    val nestedScrollConnection = remember(screenHeightPx, gridState, scope) {
        var isDraggingDrawer = false
        object : NestedScrollConnection {
            private fun isGridAtDismissEdge(): Boolean {
                return !gridState.canScrollForward
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val deltaY = available.y
                if (source != NestedScrollSource.UserInput || deltaY == 0f) return Offset.Zero
                val current = sheetFractionAnim.value
                val shouldConsume = DarkroomNestedScrollContract.shouldDrawerConsumePreScroll(
                    deltaY = deltaY,
                    currentFraction = current,
                    isGridAtTop = isGridAtDismissEdge(),
                )
                if (!shouldConsume) return Offset.Zero

                isDraggingDrawer = true
                val next = DarkroomNestedScrollContract.computeNextFractionFromDrag(
                    currentFraction = current,
                    deltaY = deltaY,
                    screenHeightPx = screenHeightPx,
                )
                scope.launch { sheetFractionAnim.snapTo(next) }
                return Offset(0f, deltaY)
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val deltaY = available.y
                if (source != NestedScrollSource.UserInput || deltaY >= 0f) return Offset.Zero
                isDraggingDrawer = true
                val next = DarkroomNestedScrollContract.computeNextFractionFromDrag(
                    currentFraction = sheetFractionAnim.value,
                    deltaY = deltaY,
                    screenHeightPx = screenHeightPx,
                )
                scope.launch { sheetFractionAnim.snapTo(next) }
                return Offset(0f, deltaY)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val intercept = DarkroomNestedScrollContract.shouldDrawerInterceptFling(
                    currentFraction = sheetFractionAnim.value,
                    velocityY = available.y,
                    isGridAtTop = isGridAtDismissEdge(),
                    wasDraggingDrawer = isDraggingDrawer,
                )
                isDraggingDrawer = false
                if (!intercept) return Velocity.Zero
                settleDrawer(available.y)
                return available
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (isDraggingDrawer) {
                    isDraggingDrawer = false
                    settleDrawer(available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    val layoutDirection = LocalLayoutDirection.current
    val safeArea = EdgeToEdgeInsetsContract.computeSafeAreaInsetsDp(
        statusBarTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp().value },
        displayCutoutTopDp = with(density) { WindowInsets.displayCutout.getTop(this).toDp().value },
        navigationBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(this).toDp().value },
        cutoutStartDp = with(density) { WindowInsets.displayCutout.getLeft(this, layoutDirection).toDp().value },
        cutoutEndDp = with(density) { WindowInsets.displayCutout.getRight(this, layoutDirection).toDp().value },
    )
    val statusBarTopDp = safeArea.topDp
    val sheetHeightDp = with(density) { (screenHeightPx * ContactSheetDrawerPhysics.FULL_SHEET_FRACTION).toDp() }
    val ditherShader = remember { DarkroomSurfaceDitherShader.createRuntimeShaderOrNull() }
    val ditherBrush = remember(ditherShader) { ditherShader?.let(::ShaderBrush) }

    Box(modifier = modifier.fillMaxSize()) {
        // 外部暗幕遮罩（动画值读取下沉至 drawBehind，拖拽抽屉零整树重组）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val currentFraction = sheetFractionAnim.value.coerceIn(0f, 1f)
                    val scrimAlpha = ContactSheetDrawerPhysics.computeScrimAlpha(currentFraction)
                    drawRect(Color(0xFF010102).copy(alpha = scrimAlpha))
                }
                .pointerInput(isBatchImporting) {
                    detectTapGestures {
                        if (!isBatchImporting) {
                            onDismiss()
                        }
                    }
                },
        )

        // 顶部下拉「选片台」抽屉主体（严格锚定顶部 y = 0、动态高度展开，彻底杜绝半展开时标题栏被顶出屏幕与照片撞击状态栏）
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val currentFraction = sheetFractionAnim.value.coerceIn(0f, ContactSheetDrawerPhysics.FULL_SHEET_FRACTION)
                    val minMeasuredFraction = 0.28f
                    val targetHeightPx = (screenHeightPx * maxOf(currentFraction, minMeasuredFraction))
                        .toInt()
                        .coerceIn(1, constraints.maxHeight.coerceAtLeast(1))
                    val placeable = measurable.measure(
                        constraints.copy(minHeight = targetHeightPx, maxHeight = targetHeightPx),
                    )
                    layout(placeable.width, placeable.height) {
                        placeable.place(0, 0)
                    }
                }
                .graphicsLayer {
                    val currentFraction = sheetFractionAnim.value.coerceIn(0f, ContactSheetDrawerPhysics.FULL_SHEET_FRACTION)
                    val minMeasuredFraction = 0.28f
                    translationY = if (currentFraction < minMeasuredFraction) {
                        -((minMeasuredFraction - currentFraction) * screenHeightPx)
                    } else {
                        0f
                    }
                }
                .clip(SheetBottomRoundedShape)
                .background(SheetSurfaceBg)
                .drawWithCache {
                    val w = size.width.coerceAtLeast(1f)
                    val h = size.height.coerceAtLeast(1f)
                    ditherShader?.setFloatUniform("uResolution", w, h)
                    val r = 28.dp.toPx()
                    val rimTopLeft = Offset(0.6.dp.toPx(), -r)
                    val rimSize = Size(w - 1.2.dp.toPx(), h + r - 0.6.dp.toPx())
                    val rimCorner = CornerRadius(r, r)
                    val rimStroke = Stroke(width = 1.35.dp.toPx())
                    // 3D 阳极氧化奶油铝外框厚度与底缘磨砂亚克力折射高光
                    val rimBrush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.80f to Color(0xFFD7CEC0).copy(alpha = 0.26f),
                            0.955f to Color(0xFFCBBFA9).copy(alpha = 0.72f),
                            1.00f to Color.White.copy(alpha = 0.82f),
                        ),
                        startY = 0f,
                        endY = h,
                    )
                    val bottomAcrylicRefractH = 14.dp.toPx()
                    val bottomAcrylicRefractBrush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.34f),
                            Color(0xFFE7DEC9).copy(alpha = 0.45f),
                        ),
                        startY = (h - bottomAcrylicRefractH).coerceAtLeast(0f),
                        endY = h,
                    )
                    // 暗房顶部哑光黑曜石金属导轨与 2400K 暗房琥珀安全灯边缘微辉（严格 <= 0.085f，零每帧分配）
                    val safelightColor = Color(safelightRimSpec.safelightColorArgb)
                    val railColor = Color(safelightRimSpec.railHighlightColorArgb)
                    val safelightHeightPx = safelightRimSpec.rimGlowHeightDp.dp.toPx().coerceAtLeast(1f)
                    val safelightGlowAlpha = safelightRimSpec.rimGlowAlpha
                    val safelightBrush = if (safelightGlowAlpha > 0.001f) {
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to safelightColor.copy(alpha = safelightGlowAlpha),
                                0.42f to safelightColor.copy(alpha = safelightGlowAlpha * 0.42f),
                                1.00f to Color.Transparent,
                            ),
                            startY = 0f,
                            endY = safelightHeightPx,
                        )
                    } else {
                        null
                    }
                    val topRailStrokePx = safelightRimSpec.topRailLineWidthDp.dp.toPx().coerceAtLeast(0.5f)
                    val topRailBrush = Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.18f to railColor.copy(alpha = safelightRimSpec.topRailLineAlpha * 0.55f),
                            0.50f to railColor.copy(alpha = safelightRimSpec.topRailLineAlpha),
                            0.82f to railColor.copy(alpha = safelightRimSpec.topRailLineAlpha * 0.55f),
                            1.00f to Color.Transparent,
                        ),
                        startX = 0f,
                        endX = w,
                    )
                    onDrawBehind {
                        if (ditherBrush != null) {
                            drawRect(brush = ditherBrush)
                        } else {
                            drawRect(color = SheetSurfaceBg)
                        }
                        if (safelightBrush != null) {
                            drawRect(
                                brush = safelightBrush,
                                topLeft = Offset.Zero,
                                size = Size(w, safelightHeightPx),
                            )
                        }
                        if (safelightRimSpec.topRailLineAlpha > 0.001f) {
                            drawLine(
                                brush = topRailBrush,
                                start = Offset(0f, topRailStrokePx * 0.5f),
                                end = Offset(w, topRailStrokePx * 0.5f),
                                strokeWidth = topRailStrokePx,
                            )
                        }
                        // 底缘磨砂亚克力光学折射带与 3D 奶油铝外框倒角高光
                        drawRect(
                            brush = bottomAcrylicRefractBrush,
                            topLeft = Offset(0f, (h - bottomAcrylicRefractH).coerceAtLeast(0f)),
                            size = Size(w, bottomAcrylicRefractH),
                        )
                        drawRoundRect(
                            brush = rimBrush,
                            topLeft = rimTopLeft,
                            size = rimSize,
                            cornerRadius = rimCorner,
                            style = rimStroke,
                        )
                    }
                }
                .nestedScroll(nestedScrollConnection),
        ) {
            // 顶部拖拽把手与标题操作栏（仅局部读取展开比例，不触发下方网格重组）
            DarkroomDrawerHeader(
                sheetFractionProvider = { sheetFractionAnim.value.coerceIn(0f, 1f) },
                statusBarTopDp = statusBarTopDp,
                screenHeightPx = screenHeightPx,
                canReadPhotos = canReadPhotos,
                totalPhotosEmpty = photos.isEmpty(),
                filteredPhotoCount = filteredPhotos.size,
                columnCount = columnCount,
                isMultiSelectMode = selectionState.isMultiSelectMode,
                selectedCount = selectionState.selectedCount,
                isBatchImporting = isBatchImporting,
                onToggleMultiSelect = {
                    if (!isBatchImporting) {
                        if (loupePeekState.isActive) {
                            loupePeekState = DarkroomLoupePeekContract.dismissPeek()
                        }
                        if (selectionState.isMultiSelectMode) {
                            tactile.playDarkroomTactileEvent(
                                event = DarkroomTactileEvent.SELECT_ALL_OR_CLEAR,
                                renderTier = renderTier,
                            )
                            selectionState = DarkroomBatchImportContract.clearSelection()
                        } else {
                            tactile.playDarkroomTactileEvent(
                                event = DarkroomTactileEvent.MULTI_SELECT_TOGGLE,
                                renderTier = renderTier,
                            )
                            selectionState = DarkroomBatchImportContract.enterMultiSelect()
                        }
                    }
                },
                onToggleColumns = {
                    tactile.haptic(HapticCue.TICK)
                    columnCount = if (columnCount == 3) 4 else 3
                },
                onLaunchSystemPicker = { launchSystemPicker() },
                onDragDelta = { dragAmount ->
                    val next = DarkroomNestedScrollContract.computeNextFractionFromDrag(
                        currentFraction = sheetFractionAnim.value,
                        deltaY = dragAmount,
                        screenHeightPx = screenHeightPx,
                    )
                    scope.launch { sheetFractionAnim.snapTo(next) }
                },
                onDragSettle = { velocityY -> settleDrawer(velocityY) },
            )

            // 顶部相册分桶磨砂胶囊筛选条（真实设备相册分桶 + 弹簧选中高亮 + tnum 计数）
            if (canReadPhotos && buckets.size > 1) {
                DarkroomAlbumBucketBar(
                    buckets = buckets,
                    selectedBucketId = activeBucketId,
                    onSelectBucket = { bucketId ->
                        if (selectedBucketId != bucketId) {
                            tactile.haptic(HapticCue.TICK)
                            selectedBucketId = bucketId
                        }
                    },
                )
                Spacer(modifier = Modifier.height(6.dp))
            }

            // Android 14+ 部分授权（Selected Photos Access）克制磨砂增选提示条
            if (accessState == DarkroomMediaAccessState.PARTIAL_SELECTED) {
                DarkroomPartialAccessBanner(
                    onManageMore = { requestMediaAccess() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            // 主体内容区：未授权态 / 空相册或空分桶态 / 120fps 接触印相日期分组网格
            when {
                !canReadPhotos -> {
                    DarkroomPermissionPrompt(
                        permissionUiState = mediaPermissionUiState,
                        onRequestPermission = { requestMediaAccess() },
                        onOpenAppSettings = { openMediaAppSettings() },
                        onLaunchSystemPicker = { launchSystemPicker() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(
                                bottom = safeArea.bottomDp.dp,
                                start = safeArea.startDp.dp,
                                end = safeArea.endDp.dp,
                            ),
                    )
                }
                !isLoading && filteredPhotos.isEmpty() -> {
                    val isSpecificBucket = activeBucketId != DarkroomBucketContract.ALL_BUCKET_ID
                    DarkroomEmptyAlbumState(
                        isSpecificBucket = isSpecificBucket,
                        onShowAllBuckets = {
                            tactile.haptic(HapticCue.TICK)
                            selectedBucketId = DarkroomBucketContract.ALL_BUCKET_ID
                        },
                        onLaunchSystemPicker = { launchSystemPicker() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(
                                bottom = safeArea.bottomDp.dp,
                                start = safeArea.startDp.dp,
                                end = safeArea.endDp.dp,
                            ),
                    )
                }
                else -> {
                    val (gridStartDp, gridEndDp) = EdgeToEdgeInsetsContract.computeSafeHorizontalInsetsDp(
                        cutoutStartDp = safeArea.startDp,
                        cutoutEndDp = safeArea.endDp,
                        basePaddingDp = 12f,
                    )
                    val showFloatingBatchBar = selectionState.isMultiSelectMode || isBatchImporting
                    val gridBottomPaddingDp = EdgeToEdgeInsetsContract.computeSafeBottomInsetDp(
                        navigationBarBottomDp = safeArea.bottomDp,
                        extraClearanceDp = if (showFloatingBatchBar) 96f else 24f,
                    )
                    val floatingCapsuleBottomDp = EdgeToEdgeInsetsContract.computeSafeBottomInsetDp(
                        navigationBarBottomDp = safeArea.bottomDp,
                        extraClearanceDp = 14f,
                    )
                    val loupeBackdropDimAlpha = DarkroomLightboxCraftContract.computeDarkroomLoupeBackdropDim(
                        loupeProgress = loupeBackdropProgress,
                        isThermalGuard = isThermalGuard,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .drawWithCache {
                                val shadowHeightPx = 14.dp.toPx()
                                val scrollShadowAlpha = safelightRimSpec.scrollDepthShadowAlpha
                                val topScrollShadowBrush = if (scrollShadowAlpha > 0.001f) {
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color(0xFF040508).copy(alpha = scrollShadowAlpha),
                                            Color.Transparent,
                                        ),
                                        startY = 0f,
                                        endY = shadowHeightPx,
                                    )
                                } else {
                                    null
                                }
                                val dimColor = Color(0xFF050609).copy(alpha = loupeBackdropDimAlpha)
                                onDrawWithContent {
                                    drawContent()
                                    if (topScrollShadowBrush != null) {
                                        drawRect(
                                            brush = topScrollShadowBrush,
                                            topLeft = Offset.Zero,
                                            size = Size(size.width, shadowHeightPx),
                                        )
                                    }
                                    if (loupeBackdropDimAlpha > 0.001f) {
                                        drawRect(color = dimColor)
                                    }
                                }
                            },
                    ) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(columnCount),
                            contentPadding = PaddingValues(
                                start = gridStartDp.dp,
                                end = gridEndDp.dp,
                                top = 4.dp,
                                bottom = gridBottomPaddingDp.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            dateGroups.forEach { group ->
                                item(
                                    key = "header_${group.dateKey}",
                                    span = { GridItemSpan(maxLineSpan) },
                                    contentType = ContactSheetItemContentType.DATE_HEADER,
                                ) {
                                    ContactSheetDateHeaderRow(
                                        filmEdgeHeader = group.filmEdgeHeader,
                                        framesLabel = group.framesLabel,
                                    )
                                }
                                items(
                                    items = group.photos,
                                    key = { it.mediaId },
                                    contentType = { ContactSheetItemContentType.PHOTO_TILE },
                                ) { photo ->
                                    val imported = ContactSheetContract.isAlreadyImported(
                                        contentUri = photo.contentUri,
                                        importedSourceUris = importedSourceUris,
                                    )
                                    val photoSelectionId = selectionIdOf(photo)
                                    val ordinal = if (selectionState.isMultiSelectMode) {
                                        DarkroomBatchImportContract.selectionOrdinal(selectionState, photoSelectionId)
                                    } else {
                                        null
                                    }
                                    val isLoupeTarget = loupePeekState.isActive && loupePeekState.photoId == photo.mediaId
                                    val isLoupeBackdropDimmed = loupePeekState.isActive && !isLoupeTarget
                                    val importedRecordId = importedPhotoIdsBySourceUri[photo.contentUri]
                                    val cachedJournalDoc = remember(importedRecordId, journalRevision) {
                                        importedRecordId?.let { PaperJournalStorage.peekCachedDocument(it) }
                                    }
                                    val journalInkDotSpec = remember(
                                        cachedJournalDoc,
                                        selectionState.isMultiSelectMode,
                                        ordinal,
                                    ) {
                                        GalleryAndDarkroomFlowCohesionContract.computeDarkroomJournalInkDotSpec(
                                            cachedDocument = cachedJournalDoc,
                                            isMultiSelectMode = selectionState.isMultiSelectMode,
                                            selectionOrdinal = ordinal,
                                        )
                                    }
                                    ContactSheetPhotoTile(
                                        photo = photo,
                                        decodeSize = thumbnailDecodeSize,
                                        isImported = imported,
                                        isMultiSelectMode = selectionState.isMultiSelectMode,
                                        selectionOrdinal = ordinal,
                                        journalInkDotSpec = journalInkDotSpec,
                                        isLoupeTarget = isLoupeTarget,
                                        isLoupeBackdropDimmed = isLoupeBackdropDimmed,
                                        isBatchImporting = isBatchImporting,
                                        onClick = {
                                            if (isBatchImporting) return@ContactSheetPhotoTile
                                            if (selectionState.isMultiSelectMode) {
                                                val next = DarkroomBatchImportContract.toggleSelection(
                                                    state = selectionState,
                                                    mediaId = photoSelectionId,
                                                )
                                                if (next != selectionState) {
                                                    selectionState = next
                                                    tactile.playDarkroomTactileEvent(
                                                        event = DarkroomTactileEvent.MULTI_SELECT_TOGGLE,
                                                        renderTier = renderTier,
                                                    )
                                                } else {
                                                    // 已达 9 张上限：清脆阻尼提示触觉
                                                    tactile.haptic(HapticCue.HEAVY_THUD)
                                                }
                                            } else {
                                                tactile.haptic(HapticCue.TICK)
                                                onSelectPhoto(Uri.parse(photo.contentUri), photo.dateTakenMillis)
                                            }
                                        },
                                        onLongPress = {
                                            if (isBatchImporting) return@ContactSheetPhotoTile
                                            if (DarkroomLightboxCraftContract.canEnterLoupePeek(
                                                    isMultiSelectMode = selectionState.isMultiSelectMode,
                                                    isBatchImporting = isBatchImporting,
                                                    isScrubbingDate = isScrubbingDate,
                                                ) &&
                                                DarkroomLoupePeekContract.canActivatePeek(
                                                    isMultiSelectMode = selectionState.isMultiSelectMode,
                                                    isScrubbingDate = isScrubbingDate,
                                                )
                                            ) {
                                                tactile.playDarkroomTactileEvent(
                                                    event = DarkroomTactileEvent.LOUPE_PEEK_ACTIVATE,
                                                    renderTier = renderTier,
                                                )
                                                loupePeekState = DarkroomLoupePeekContract.activatePeek(
                                                    photoId = photo.mediaId,
                                                    uriString = photo.contentUri,
                                                    widthPx = photo.width,
                                                    heightPx = photo.height,
                                                    dateTakenEpochSec = photo.dateTakenMillis / 1000L,
                                                )
                                            } else if (selectionState.isMultiSelectMode) {
                                                val next = DarkroomBatchImportContract.toggleSelection(
                                                    state = selectionState,
                                                    mediaId = photoSelectionId,
                                                )
                                                if (next != selectionState) {
                                                    selectionState = next
                                                    tactile.playDarkroomTactileEvent(
                                                        event = DarkroomTactileEvent.MULTI_SELECT_TOGGLE,
                                                        renderTier = renderTier,
                                                    )
                                                } else {
                                                    tactile.haptic(HapticCue.HEAVY_THUD)
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        // 底部浮现深黑磨砂「导入 N 张底片」行动胶囊 / 实时批导入进度胶囊（避让 Edge-to-Edge 安全区）
                        DarkroomBatchActionCapsule(
                            visible = showFloatingBatchBar,
                            selectionState = selectionState,
                            batchImportProgress = batchImportProgress,
                            onTriggerBatchImport = {
                                if (isBatchImporting || selectionState.isEmpty) return@DarkroomBatchActionCapsule
                                val photoById = photos.associateBy { selectionIdOf(it) }
                                val orderedPhotos = selectionState.selectedOrderIds.mapNotNull { photoById[it] }
                                if (orderedPhotos.isNotEmpty()) {
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.76f)
                                    onBatchImportPhotos(orderedPhotos)
                                }
                            },
                            onCancelBatchImport = {
                                tactile.haptic(HapticCue.TICK)
                                onCancelBatchImport()
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(
                                    start = gridStartDp.dp,
                                    end = gridEndDp.dp,
                                    bottom = floatingCapsuleBottomDp.dp,
                                ),
                        )

                        // 大库右侧极简物理日期快速滑条与深黑磨砂月份胶囊（小库完全隐藏，静止 1200ms 自动收隐）
                        DarkroomDateScrubberOverlay(
                            gridState = gridState,
                            totalPhotosCount = filteredPhotos.size,
                            totalGridItems = gridItemTimestampsEpochSec.size,
                            dateAnchors = dateAnchors,
                            tactile = tactile,
                            onScrubbingStateChanged = { scrubbing ->
                                isScrubbingDate = scrubbing
                                if (scrubbing && loupePeekState.isActive) {
                                    loupePeekState = DarkroomLoupePeekContract.dismissPeek()
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .padding(
                                    top = 8.dp,
                                    bottom = if (showFloatingBatchBar) 92.dp else 20.dp,
                                ),
                        )
                    }
                }
            }

            // 顶部下拉暗房抽屉底沿金属拖拽把手（向下拉展开至 92%，向上推流畅收回）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(screenHeightPx) {
                        var velocityY = 0f
                        detectVerticalDragGestures(
                            onDragEnd = {
                                val finalVelocity = velocityY
                                velocityY = 0f
                                settleDrawer(finalVelocity)
                            },
                            onDragCancel = {
                                velocityY = 0f
                                settleDrawer(0f)
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                velocityY = dragAmount * 60f
                                val next = DarkroomNestedScrollContract.computeNextFractionFromDrag(
                                    currentFraction = sheetFractionAnim.value,
                                    deltaY = dragAmount,
                                    screenHeightPx = screenHeightPx,
                                )
                                scope.launch { sheetFractionAnim.snapTo(next) }
                            },
                        )
                    }
                    .padding(top = 8.dp, bottom = 12.dp),
            ) {
                DarkroomFilmRailHandleVisual()
            }
        }

        // 长按无侵入式暗房光学放大镜检片浮层（纯黑磨砂 + 原比例未裁切高清预览 + 单行 tnum 元信息 + 唯一「选入画廊」微胶囊）
        DarkroomLoupePeekOverlay(
            peekState = loupePeekState,
            safeTopDp = safeArea.topDp,
            safeBottomDp = safeArea.bottomDp,
            onDismiss = {
                tactile.haptic(HapticCue.TICK)
                loupePeekState = DarkroomLoupePeekContract.dismissPeek()
            },
            onSelectIntoGallery = { activeState ->
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
                loupePeekState = DarkroomLoupePeekContract.dismissPeek()
                val matchedPhoto = photos.firstOrNull {
                    (activeState.photoId > 0L && it.mediaId == activeState.photoId) ||
                        it.contentUri == activeState.uriString
                }
                val resolvedDateTakenMillis = when {
                    matchedPhoto != null -> matchedPhoto.dateTakenMillis
                    activeState.dateTakenEpochSec > 0L -> activeState.dateTakenEpochSec * 1000L
                    else -> System.currentTimeMillis()
                }
                onSelectPhoto(Uri.parse(activeState.uriString), resolvedDateTakenMillis)
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun DarkroomDrawerHeader(
    sheetFractionProvider: () -> Float,
    statusBarTopDp: Float,
    screenHeightPx: Float,
    canReadPhotos: Boolean,
    totalPhotosEmpty: Boolean,
    filteredPhotoCount: Int,
    columnCount: Int,
    isMultiSelectMode: Boolean,
    selectedCount: Int,
    isBatchImporting: Boolean,
    onToggleMultiSelect: () -> Unit,
    onToggleColumns: () -> Unit,
    onLaunchSystemPicker: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragSettle: (Float) -> Unit,
) {
    val extraCutoutDp = (statusBarTopDp - with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp().value })
        .coerceAtLeast(0f)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .pointerInput(screenHeightPx) {
                var velocityY = 0f
                detectVerticalDragGestures(
                    onDragEnd = {
                        val finalVelocity = velocityY
                        velocityY = 0f
                        onDragSettle(finalVelocity)
                    },
                    onDragCancel = {
                        velocityY = 0f
                        onDragSettle(0f)
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        velocityY = dragAmount * 60f
                        onDragDelta(dragAmount)
                    },
                )
            }
            .padding(top = (extraCutoutDp + 12f).dp, bottom = 10.dp),
    ) {

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            Column {
                Text(
                    text = DarkroomCopyContract.DRAWER_TITLE,
                    color = SheetTitleInk,
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    letterSpacing = 0.5.sp,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when {
                        isMultiSelectMode ->
                            "已选 $selectedCount / ${DarkroomBatchImportContract.MAX_BATCH_SELECTION} 张"
                        canReadPhotos && !totalPhotosEmpty ->
                            "柔光观片台 · 共 $filteredPhotoCount 张"
                        else -> "柔光观片台"
                    },
                    color = if (isMultiSelectMode) BatchSelectionGold else SheetMutedInk,
                    style = TextStyle(
                        fontFamily = LifeFonts.TechMono,
                        fontSize = 10.sp,
                        letterSpacing = 0.65.sp,
                        fontFeatureSettings = ContrastTypographyContract.TabularNumFeature,
                    ),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // 3 列 / 4 列网格密度切换极简按钮
                if (canReadPhotos && !totalPhotosEmpty) {
                    GridDensityToggleChip(
                        columnCount = columnCount,
                        onToggle = onToggleColumns,
                    )

                    // 顶栏极简「多选 / 取消」胶囊按钮（满足 >= 48dp 隐形触控热区）
                    MultiSelectToggleChip(
                        isMultiSelectMode = isMultiSelectMode,
                        isBatchImporting = isBatchImporting,
                        onToggle = onToggleMultiSelect,
                    )
                }

                // 零权限系统照片选择器快捷入口（多选模式下收敛让位，避免窄屏拥挤）
                if (!isMultiSelectMode) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .semantics(mergeDescendants = true) {
                                role = Role.Button
                                contentDescription = "打开系统相册选择照片"
                                onClick(label = DarkroomCopyContract.SYSTEM_PICKER_SHORT) {
                                    onLaunchSystemPicker()
                                    true
                                }
                            }
                            .pointerInput(Unit) {
                                detectTapGestures { onLaunchSystemPicker() }
                            },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .drawBehind {
                                    val r = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                                    // 1px 机械暗缝 + 1.6dp 实体键帽底壁
                                    drawRoundRect(
                                        color = Color(0xFF473F35).copy(alpha = 0.24f),
                                        topLeft = Offset(-0.8.dp.toPx(), -0.8.dp.toPx()),
                                        size = Size(size.width + 1.6.dp.toPx(), size.height + 2.8.dp.toPx()),
                                        cornerRadius = CornerRadius(9.8.dp.toPx(), 9.8.dp.toPx()),
                                    )
                                    drawRoundRect(
                                        color = Color(0xFFD2C8B8),
                                        topLeft = Offset(0f, 1.5.dp.toPx()),
                                        size = size,
                                        cornerRadius = r,
                                    )
                                    drawRoundRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(Color(0xFFFCF9F2), Color(0xFFF0E9DC)),
                                        ),
                                        cornerRadius = r,
                                    )
                                    drawRoundRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(Color.White.copy(alpha = 0.92f), Color.Transparent),
                                        ),
                                        cornerRadius = r,
                                        style = Stroke(width = 0.9.dp.toPx()),
                                    )
                                }
                                .padding(horizontal = 11.dp, vertical = 6.5.dp),
                        ) {
                            Text(
                                text = DarkroomCopyContract.SYSTEM_PICKER_SHORT,
                                color = SheetTitleInk.copy(alpha = 0.90f),
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                letterSpacing = 0.3.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MultiSelectToggleChip(
    isMultiSelectMode: Boolean,
    isBatchImporting: Boolean,
    onToggle: () -> Unit,
) {
    val label = if (isMultiSelectMode) {
        DarkroomBatchImportContract.MULTI_SELECT_EXIT_LABEL
    } else {
        DarkroomBatchImportContract.MULTI_SELECT_ENTER_LABEL
    }
    val desc = AccessibilitySemanticsContract.buildCameraControlDescription(
        controlName = "暗房多选批量导入",
        stateLabel = if (isMultiSelectMode) "当前已开启多选模式，点击退出" else "点击进入多选模式",
    )
    val bgColor by animateColorAsState(
        targetValue = if (isMultiSelectMode) SheetChipActiveBg else SheetChipBg,
        animationSpec = BucketColorSpring,
        label = "multi_select_chip_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isMultiSelectMode) BatchSelectionGold.copy(alpha = 0.56f) else SheetHairline,
        animationSpec = BucketColorSpring,
        label = "multi_select_chip_border",
    )
    val textColor by animateColorAsState(
        targetValue = if (isMultiSelectMode) BatchSelectionGold else SheetTitleInk.copy(alpha = 0.88f),
        animationSpec = BucketColorSpring,
        label = "multi_select_chip_text",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = desc
                stateDescription = if (isMultiSelectMode) "多选模式已开启" else "单选模式"
                onClick(label = label) {
                    if (!isBatchImporting) onToggle()
                    true
                }
            }
            .pointerInput(isMultiSelectMode, isBatchImporting) {
                detectTapGestures {
                    if (!isBatchImporting) onToggle()
                }
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .drawBehind {
                    val r = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                    val pressedDrop = if (isMultiSelectMode) 1.2.dp.toPx() else 0f
                    drawRoundRect(
                        color = Color(0xFF473F35).copy(alpha = 0.24f),
                        topLeft = Offset(-0.8.dp.toPx(), -0.8.dp.toPx()),
                        size = Size(size.width + 1.6.dp.toPx(), size.height + 2.8.dp.toPx()),
                        cornerRadius = CornerRadius(9.8.dp.toPx(), 9.8.dp.toPx()),
                    )
                    drawRoundRect(
                        color = if (isMultiSelectMode) Color(0xFFCBBBA2) else Color(0xFFD2C8B8),
                        topLeft = Offset(0f, 1.5.dp.toPx()),
                        size = size,
                        cornerRadius = r,
                    )
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = if (isMultiSelectMode) {
                                listOf(Color(0xFFEDE4D4), Color(0xFFF6F0E5))
                            } else {
                                listOf(Color(0xFFFCF9F2), Color(0xFFF0E9DC))
                            },
                        ),
                        topLeft = Offset(0f, pressedDrop),
                        size = size,
                        cornerRadius = r,
                    )
                    drawRoundRect(
                        color = if (isMultiSelectMode) borderColor else Color.White.copy(alpha = 0.88f),
                        topLeft = Offset(0f, pressedDrop),
                        size = size,
                        cornerRadius = r,
                        style = Stroke(width = 0.9.dp.toPx()),
                    )
                }
                .padding(horizontal = 11.dp, vertical = 6.5.dp),
        ) {
            Text(
                text = label,
                color = textColor,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                letterSpacing = 0.3.sp,
            )
        }
    }
}

/**
 * 顶部相册分桶磨砂胶囊筛选栏：
 * - 支持水平流畅滑动、平滑物理弹簧选中高亮与等宽 `tnum` 数量微标；
 * - 零硬编码假数据，全部由设备真实 MediaStore 分桶聚合而来。
 */
@Composable
private fun DarkroomAlbumBucketBar(
    buckets: List<LocalAlbumBucket>,
    selectedBucketId: String,
    onSelectBucket: (String) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(
            items = buckets,
            key = { it.id },
            contentType = { "darkroom_bucket_chip" },
        ) { bucket ->
            val active = bucket.id == selectedBucketId
            val chipScale by animateFloatAsState(
                targetValue = if (active) 1.0f else 0.97f,
                animationSpec = BucketChipSpring,
                label = "bucket_scale_${bucket.id}",
            )
            val bg by animateColorAsState(
                targetValue = if (active) SheetChipActiveBg else SheetChipBg,
                animationSpec = BucketColorSpring,
                label = "bucket_bg_${bucket.id}",
            )
            val borderCol by animateColorAsState(
                targetValue = if (active) SheetChipActiveBorder else SheetHairline,
                animationSpec = BucketColorSpring,
                label = "bucket_border_${bucket.id}",
            )
            val textCol by animateColorAsState(
                targetValue = if (active) SheetTitleInk else SheetMutedInk,
                animationSpec = BucketColorSpring,
                label = "bucket_text_${bucket.id}",
            )
            val countCol by animateColorAsState(
                targetValue = if (active) Color(0xFFD95341) else SheetMutedInk,
                animationSpec = BucketColorSpring,
                label = "bucket_count_${bucket.id}",
            )
            val bucketDesc = "${bucket.displayName}相簿，共 ${bucket.count} 张，${if (active) "当前已选中" else "点击筛选"}"
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .semantics(mergeDescendants = true) {
                        role = Role.Tab
                        selected = active
                        contentDescription = bucketDesc
                        stateDescription = if (active) "已选中" else "未选中"
                        onClick(label = "筛选${bucket.displayName}") {
                            onSelectBucket(bucket.id)
                            true
                        }
                    }
                    .pointerInput(bucket.id) {
                        detectTapGestures { onSelectBucket(bucket.id) }
                    },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = chipScale
                            scaleY = chipScale
                            translationY = if (active) 1.dp.toPx() else 0f
                        }
                        .drawBehind {
                            val r = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                            drawRoundRect(
                                color = Color(0xFF473F35).copy(alpha = 0.22f),
                                topLeft = Offset(-0.7.dp.toPx(), -0.7.dp.toPx()),
                                size = Size(size.width + 1.4.dp.toPx(), size.height + 2.4.dp.toPx()),
                                cornerRadius = CornerRadius(9.7.dp.toPx(), 9.7.dp.toPx()),
                            )
                            drawRoundRect(
                                color = if (active) Color(0xFFCBBBA4) else Color(0xFFD5CBBB),
                                topLeft = Offset(0f, if (active) 0.8.dp.toPx() else 1.5.dp.toPx()),
                                size = size,
                                cornerRadius = r,
                            )
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = if (active) {
                                        listOf(Color(0xFFEDE4D4), Color(0xFFF6F1E7))
                                    } else {
                                        listOf(Color(0xFFFCF9F2), Color(0xFFF1EADE))
                                    },
                                ),
                                cornerRadius = r,
                            )
                            drawRoundRect(
                                color = if (active) BatchSelectionGold.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.88f),
                                cornerRadius = r,
                                style = Stroke(width = 0.85.dp.toPx()),
                            )
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = bucket.displayName,
                        color = textCol,
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 11.5.sp,
                        letterSpacing = 0.2.sp,
                    )
                    Text(
                        text = bucket.count.toString(),
                        color = countCol,
                        style = TextStyle(
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                            fontSize = 10.sp,
                            letterSpacing = 0.3.sp,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkroomPartialAccessBanner(
    onManageMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(SheetGlassCardBg)
            .border(0.5.dp, SheetGlassCardRim, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Text(
            text = DarkroomCopyContract.PARTIAL_ACCESS_HINT,
            color = SheetMutedInk,
            fontFamily = FontFamily.SansSerif,
            fontSize = 11.5.sp,
            letterSpacing = 0.2.sp,
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = "管理已授权的照片范围"
                    onClick(label = DarkroomCopyContract.PARTIAL_ACCESS_ACTION) {
                        onManageMore()
                        true
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { onManageMore() }
                },
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(PillShape)
                    .background(SheetChipActiveBg)
                    .border(0.5.dp, SheetTopRimHighlight.copy(alpha = 0.24f), PillShape)
                    .padding(horizontal = 11.dp, vertical = 4.5.dp),
            ) {
                Text(
                    text = DarkroomCopyContract.PARTIAL_ACCESS_ACTION,
                    color = SheetTitleInk,
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

/**
 * 精密物理压印单条拉手凹槽视觉组件（彻底摒弃旧版四颗马卡龙装饰彩点，消除与页码指示排的双排堆叠感）。
 */
@Composable
fun DarkroomFilmRailHandleVisual(
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(width = 40.dp, height = 4.dp)) {
        val r = size.height * 0.5f
        // 底部 1px 受光回弹亮线（压印物理拉槽下唇）
        drawRoundRect(
            color = Color(0xFFFFFDF8).copy(alpha = 0.82f),
            topLeft = Offset(0f, 0.9.dp.toPx()),
            size = size,
            cornerRadius = CornerRadius(r, r),
        )
        // 主压印哑光金属微槽
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF9F9483).copy(alpha = 0.78f),
                    Color(0xFFC2B7A6).copy(alpha = 0.86f),
                ),
            ),
            cornerRadius = CornerRadius(r, r),
        )
    }
}

@Composable
private fun GridDensityToggleChip(
    columnCount: Int,
    onToggle: () -> Unit,
) {
    val densityDesc = AccessibilitySemanticsContract.buildCameraControlDescription(
        controlName = "暗房网格密度",
        stateLabel = "当前每行 $columnCount 列，点击切换",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = densityDesc
                stateDescription = "$columnCount 列"
                onClick(label = "切换网格列数") {
                    onToggle()
                    true
                }
            }
            .pointerInput(columnCount) {
                detectTapGestures { onToggle() }
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .drawBehind {
                    val r = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                    drawRoundRect(
                        color = Color(0xFF473F35).copy(alpha = 0.24f),
                        topLeft = Offset(-0.8.dp.toPx(), -0.8.dp.toPx()),
                        size = Size(size.width + 1.6.dp.toPx(), size.height + 2.8.dp.toPx()),
                        cornerRadius = CornerRadius(9.8.dp.toPx(), 9.8.dp.toPx()),
                    )
                    drawRoundRect(
                        color = Color(0xFFD2C8B8),
                        topLeft = Offset(0f, 1.5.dp.toPx()),
                        size = size,
                        cornerRadius = r,
                    )
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFFFCF9F2), Color(0xFFF0E9DC)),
                        ),
                        cornerRadius = r,
                    )
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.92f), Color.Transparent),
                        ),
                        cornerRadius = r,
                        style = Stroke(width = 0.9.dp.toPx()),
                    )
                }
                .padding(horizontal = 11.dp, vertical = 6.5.dp),
        ) {
            Text(
                text = if (columnCount == 3) "3 列" else "4 列",
                color = SheetTitleInk.copy(alpha = 0.84f),
                style = TextStyle(
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.5.sp,
                    letterSpacing = 0.45.sp,
                    fontFeatureSettings = "tnum",
                ),
            )
        }
    }
}

private val DateHeaderDividerBrush = Brush.horizontalGradient(
    colors = listOf(
        Color(0xFFE5DFD5).copy(alpha = 0.72f),
        Color(0xFFDCD5C9).copy(alpha = 0.90f),
        Color(0xFFE5DFD5).copy(alpha = 0.45f),
    ),
)

@Composable
private fun ContactSheetDateHeaderRow(
    filmEdgeHeader: String,
    framesLabel: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 9.dp, start = 2.dp, end = 2.dp),
    ) {
        Text(
            text = filmEdgeHeader,
            color = SheetTitleInk.copy(alpha = 0.86f),
            style = TextStyle(
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.Medium,
                fontSize = 10.5.sp,
                letterSpacing = 1.15.sp,
                fontFeatureSettings = "tnum",
            ),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(0.5.dp)
                .background(DateHeaderDividerBrush),
        )
        Text(
            text = framesLabel,
            color = SheetMutedInk,
            style = MuseumTypographyTokens.microMonoMetaStyle.copy(
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.95.sp,
                fontFeatureSettings = "tnum",
            ),
        )
    }
}

@Composable
private fun ContactSheetPhotoTile(
    photo: LocalAlbumPhoto,
    decodeSize: ThumbnailDecodeSize,
    isImported: Boolean,
    isMultiSelectMode: Boolean,
    selectionOrdinal: Int?,
    journalInkDotSpec: DarkroomJournalInkDotSpec = DarkroomJournalInkDotSpec(visible = false),
    isLoupeTarget: Boolean,
    isLoupeBackdropDimmed: Boolean,
    isBatchImporting: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pressScale = remember(photo.mediaId) { Animatable(1f) }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentIsBatchImporting by rememberUpdatedState(isBatchImporting)

    val isSelected = selectionOrdinal != null
    val cellSpec = remember(isSelected, selectionOrdinal, isLoupeTarget, isLoupeBackdropDimmed) {
        DarkroomLightboxCraftContract.computeContactSheetCellSpec(
            isSelected = isSelected,
            selectionOrdinal = selectionOrdinal,
            isLoupeTarget = isLoupeTarget,
            isLoupeBackdropDimmed = isLoupeBackdropDimmed,
        )
    }
    val selectedScale by animateFloatAsState(
        targetValue = cellSpec.tileScale,
        animationSpec = BatchSelectionSpring,
        label = "tile_selected_scale_${photo.mediaId}",
    )
    val tileBorderColor by animateColorAsState(
        targetValue = if (isSelected || isLoupeTarget) {
            BatchSelectionGold.copy(alpha = cellSpec.borderHighlightAlpha)
        } else {
            ContactSheetFilmFrameBorder.copy(alpha = cellSpec.borderHighlightAlpha)
        },
        animationSpec = BucketColorSpring,
        label = "tile_border_color_${photo.mediaId}",
    )
    val tileBorderWidthDp = cellSpec.borderWidthDp.dp

    val request = remember(photo.contentUri, decodeSize.widthPx, decodeSize.heightPx) {
        ImageRequest.Builder(context)
            .data(photo.contentUri)
            .size(decodeSize.widthPx, decodeSize.heightPx)
            .precision(Precision.INEXACT)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.DISABLED)
            .crossfade(false)
            .build()
    }
    val tileSemanticSpec = remember(
        photo.dateTakenMillis,
        photo.bucketName,
        isImported,
        journalInkDotSpec.visible,
        isMultiSelectMode,
        selectionOrdinal,
    ) {
        val dateText = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
            .format(java.util.Date(photo.dateTakenMillis))
        AppAccessibilityLabelSpec.darkroomTileSemantics(
            dateLabel = dateText,
            bucketName = photo.bucketName,
            isImported = isImported,
            hasJournalInkDot = journalInkDotSpec.visible,
            isMultiSelectMode = isMultiSelectMode,
            selectionOrdinal = selectionOrdinal,
        )
    }

    val tileAccessibilityDesc = remember(tileSemanticSpec, selectionOrdinal, isMultiSelectMode) {
        DarkroomBatchImportContract.buildSelectionAccessibilityLabel(
            baseLabel = tileSemanticSpec.contentDescription,
            ordinal = selectionOrdinal,
            isMultiSelectMode = isMultiSelectMode,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(3f / 4f)
            .graphicsLayer {
                val s = pressScale.value * selectedScale
                scaleX = s
                scaleY = s
            }
            .clip(ContactSheetTileShape)
            .background(ContactSheetTileSlotBg)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = tileAccessibilityDesc
                if (isMultiSelectMode) {
                    selected = isSelected
                }
                tileSemanticSpec.stateDescription?.let { stateDescription = it }
                onClick(
                    label = tileSemanticSpec.clickActionLabel ?: "导入画廊",
                ) {
                    currentOnClick()
                    true
                }
            }
            .pointerInput(photo.mediaId) {
                detectTapGestures(
                    onPress = {
                        if (!currentIsBatchImporting) {
                            scope.launch {
                                pressScale.animateTo(0.965f, spring(dampingRatio = 0.78f, stiffness = 900f))
                            }
                            tryAwaitRelease()
                            scope.launch {
                                pressScale.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = 560f))
                            }
                        }
                    },
                    onTap = {
                        currentOnClick()
                    },
                    onLongPress = {
                        currentOnLongPress()
                    },
                )
            },
    ) {
        // 内嵌于背光观片凹槽中的实体相片印样（四边 2.dp 微凹光槽）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(2.dp)
                .clip(RoundedCornerShape(10.dp)),
        ) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // 观片台内凹光槽阴影 + 选中态珊瑚橘指示框（drawWithCache 零每帧分配）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width.coerceAtLeast(1f)
                    val h = size.height.coerceAtLeast(1f)
                    val selectedScrimColor = Color(0xFFFFFDF9).copy(alpha = cellSpec.selectedScrimAlpha * 0.28f)
                    val borderStrokePx = (tileBorderWidthDp.toPx() * if (isSelected || isLoupeTarget) 1.55f else 1.25f)
                        .coerceAtLeast(1.0f)
                    val cornerRadiusPx = 12.dp.toPx()
                    val borderStroke = Stroke(width = borderStrokePx)
                    val slotDebossBrush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF6B5F4E).copy(alpha = 0.56f),
                            Color(0xFFCBC0AD).copy(alpha = 0.18f),
                            Color.White.copy(alpha = 0.94f),
                        ),
                        start = Offset.Zero,
                        end = Offset(w, h),
                    )
                    val topRecessShadowH = 4.2.dp.toPx()
                    val leftRecessShadowW = 3.6.dp.toPx()
                    val topRecessBrush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF5D5244).copy(alpha = 0.34f),
                            Color.Transparent,
                        ),
                        startY = 0f,
                        endY = topRecessShadowH,
                    )
                    val leftRecessBrush = Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF5D5244).copy(alpha = 0.24f),
                            Color.Transparent,
                        ),
                        startX = 0f,
                        endX = leftRecessShadowW,
                    )
                    val innerRimStroke = Stroke(width = 1.25.dp.toPx())
                    onDrawBehind {
                        if (cellSpec.selectedScrimAlpha > 0.001f) {
                            drawRect(color = selectedScrimColor)
                        }
                        // 观片台 3D 嵌入式凹槽顶部与左侧真实内阴影
                        drawRect(
                            brush = topRecessBrush,
                            topLeft = Offset.Zero,
                            size = Size(w, topRecessShadowH),
                        )
                        drawRect(
                            brush = leftRecessBrush,
                            topLeft = Offset.Zero,
                            size = Size(leftRecessShadowW, h),
                        )
                        // 外缘凹槽倒角光影或选中态珊瑚橘高亮框
                        if (isSelected || isLoupeTarget) {
                            drawRoundRect(
                                color = tileBorderColor,
                                topLeft = Offset(borderStrokePx * 0.5f, borderStrokePx * 0.5f),
                                size = Size(
                                    (w - borderStrokePx).coerceAtLeast(0f),
                                    (h - borderStrokePx).coerceAtLeast(0f),
                                ),
                                cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                                style = borderStroke,
                            )
                        } else {
                            drawRoundRect(
                                brush = slotDebossBrush,
                                topLeft = Offset(0.6f, 0.6f),
                                size = Size((w - 1.2f).coerceAtLeast(0f), (h - 1.2f).coerceAtLeast(0f)),
                                cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                                style = innerRimStroke,
                            )
                        }
                    }
                },
        )
        // 已导入画廊的本地照片：普通态右上角、多选态避让至左上角，避免与序号圆标重叠
        if (isImported) {
            Box(
                modifier = Modifier
                    .align(if (isMultiSelectMode) Alignment.TopStart else Alignment.TopEnd)
                    .padding(5.dp)
                    .size(9.dp)
                    .drawWithCache {
                        val c = Offset(size.width * 0.5f, size.height * 0.5f)
                        val shadowR = size.minDimension * 0.50f
                        val haloR = size.minDimension * 0.44f
                        val coreR = 2.1.dp.toPx()
                        val shadowBrush = Brush.radialGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent),
                            center = c,
                            radius = shadowR,
                        )
                        val haloBrush = Brush.radialGradient(
                            colors = listOf(Color(0xFFF6F9FF).copy(alpha = 0.42f), Color.Transparent),
                            center = c,
                            radius = haloR,
                        )
                        val coreColor = Color(0xFFF7FAFF).copy(alpha = 0.94f)
                        onDrawBehind {
                            drawCircle(brush = shadowBrush, radius = shadowR, center = c)
                            drawCircle(brush = haloBrush, radius = haloR, center = c)
                            drawCircle(color = coreColor, radius = coreR, center = c)
                        }
                    },
            )
        }
        // 已留有非空 iOS Paper 手账创作的底片：右下角极克制 4.dp 暖象牙微光墨点（零文字、零容器边框、多选态自动互斥让位）
        if (journalInkDotSpec.visible) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(journalInkDotSpec.cornerPaddingDp.dp)
                    .size((journalInkDotSpec.dotDiameterDp + 4f).dp)
                    .drawWithCache {
                        val c = Offset(size.width * 0.5f, size.height * 0.5f)
                        val shadowR = size.minDimension * 0.50f
                        val haloR = size.minDimension * 0.44f
                        val coreR = (journalInkDotSpec.dotDiameterDp * 0.5f).dp.toPx()
                        val shadowBrush = Brush.radialGradient(
                            colors = listOf(Color(journalInkDotSpec.shadowColorArgb), Color.Transparent),
                            center = c,
                            radius = shadowR,
                        )
                        val haloBrush = Brush.radialGradient(
                            colors = listOf(Color(journalInkDotSpec.haloColorArgb), Color.Transparent),
                            center = c,
                            radius = haloR,
                        )
                        val coreColor = Color(journalInkDotSpec.dotColorArgb)
                        onDrawBehind {
                            drawCircle(brush = shadowBrush, radius = shadowR, center = c)
                            drawCircle(brush = haloBrush, radius = haloR, center = c)
                            drawCircle(color = coreColor, radius = coreR, center = c)
                        }
                    },
            )
        }
        // 多选模式右上角：已选展示等宽 tnum 暖金序号圆标，未选展示极克制空心圆环
        if (isMultiSelectMode) {
            if (selectionOrdinal != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(21.dp)
                        .graphicsLayer {
                            scaleX = cellSpec.ordinalBadgeScale
                            scaleY = cellSpec.ordinalBadgeScale
                        }
                        .clip(CircleShape)
                        .background(BatchSelectionGold)
                        .border(0.75.dp, BatchSelectionBadgeInk.copy(alpha = 0.85f), CircleShape),
                ) {
                    Text(
                        text = selectionOrdinal.toString(),
                        color = BatchSelectionBadgeInk,
                        style = TextStyle(
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.sp,
                            fontFeatureSettings = ContrastTypographyContract.TabularNumFeature,
                        ),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(19.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0B0B0F).copy(alpha = 0.44f))
                        .border(1.dp, SheetTitleInk.copy(alpha = 0.56f), CircleShape),
                )
            }
        }
    }
}

/**
 * 暗房底部深黑磨砂多选行动 / 批量导入实时进度胶囊（零 fadeIn/fadeOut/Crossfade，纯物理弹簧滑入）：
 * - 多选待导入态：展示「导入 N 张底片」主按钮，满 9 张时呈现克制暖金上限轻提示；
 * - 批导入进行态：实时转为「正在显影导入 X / Y」进度条胶囊并支持随时取消。
 */
@Composable
private fun DarkroomBatchActionCapsule(
    visible: Boolean,
    selectionState: BatchSelectionState,
    batchImportProgress: BatchImportProgress,
    onTriggerBatchImport: () -> Unit,
    onCancelBatchImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val revealProgress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = BatchSelectionSpring,
        label = "batch_capsule_reveal",
    )
    if (!visible && revealProgress <= 0.01f) return

    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 44.dp.toPx() }
    val isRunning = batchImportProgress.isRunning
    val canImport = !isRunning && selectionState.selectedCount > 0
    val isAtLimit = !isRunning && DarkroomBatchImportContract.isSelectionLimitReached(selectionState)
    val animatedFillFraction by animateFloatAsState(
        targetValue = batchImportProgress.progressFraction,
        animationSpec = BatchSelectionSpring,
        label = "batch_import_progress_fraction",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = revealProgress.coerceIn(0f, 1f)
                translationY = (1f - p) * slideOffsetPx
                alpha = p
                val s = 0.94f + 0.06f * p
                scaleX = s
                scaleY = s
            },
    ) {
        if (isAtLimit) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(PillShape)
                    .background(Color(0xFFFFFDF9).copy(alpha = 0.96f))
                    .border(0.5.dp, BatchSelectionGold.copy(alpha = 0.42f), PillShape)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = DarkroomBatchImportContract.LIMIT_REACHED_HINT,
                    color = BatchSelectionGold,
                    style = TextStyle(
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 10.sp,
                        letterSpacing = 0.4.sp,
                        fontFeatureSettings = ContrastTypographyContract.TabularNumFeature,
                    ),
                )
            }
        }

        if (isRunning) {
            val progressText = DarkroomBatchImportContract.formatProgressLabel(batchImportProgress)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(PillShape)
                    .background(BatchFloatingCapsuleBg)
                    .border(0.75.dp, BatchFloatingCapsuleRim, PillShape)
                    .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = progressText,
                        color = SheetTitleInk,
                        style = TextStyle(
                            fontFamily = LifeFonts.ModernSans,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            letterSpacing = 0.3.sp,
                            fontFeatureSettings = ContrastTypographyContract.TabularNumFeature,
                        ),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(PillShape)
                            .background(BatchProgressTrackBg),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedFillFraction.coerceIn(0.06f, 1f))
                                .height(3.dp)
                                .clip(PillShape)
                                .background(BatchSelectionGold),
                        )
                    }
                }

                val cancelBatchSemantic = remember { AppAccessibilityLabelSpec.darkroomCancelBatchImportSemantics() }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .semantics(mergeDescendants = true) {
                            role = Role.Button
                            contentDescription = cancelBatchSemantic.contentDescription
                            cancelBatchSemantic.stateDescription?.let { stateDescription = it }
                            onClick(label = cancelBatchSemantic.clickActionLabel ?: DarkroomBatchImportContract.CANCEL_IMPORT_LABEL) {
                                onCancelBatchImport()
                                true
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { onCancelBatchImport() }
                        },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(PillShape)
                            .background(SheetChipActiveBg)
                            .border(0.5.dp, SheetTopRimHighlight.copy(alpha = 0.22f), PillShape)
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = DarkroomBatchImportContract.CANCEL_IMPORT_LABEL,
                            color = SheetTitleInk,
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        } else {
            val actionLabel = DarkroomBatchImportContract.formatImportActionLabel(selectionState.selectedCount)
            val batchActionSemantic = remember(selectionState.selectedCount) {
                AppAccessibilityLabelSpec.darkroomBatchImportSemantics(
                    selectedCount = selectionState.selectedCount,
                    isBatchImporting = false,
                )
            }
            val actionBorder = if (canImport) BatchFloatingCapsuleRim else SheetHairline
            val actionTextColor = if (canImport) SheetTitleInk else SheetMutedInk
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(PillShape)
                    .background(BatchFloatingCapsuleBg)
                    .border(0.75.dp, actionBorder, PillShape)
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = batchActionSemantic.contentDescription
                        batchActionSemantic.stateDescription?.let { stateDescription = it }
                        onClick(label = batchActionSemantic.clickActionLabel ?: actionLabel) {
                            if (canImport) onTriggerBatchImport()
                            canImport
                        }
                    }
                    .pointerInput(canImport) {
                        detectTapGestures {
                            if (canImport) onTriggerBatchImport()
                        }
                    }
                    .padding(horizontal = 20.dp, vertical = 13.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (canImport) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(BatchSelectionGold),
                        ) {
                            Text(
                                text = selectionState.selectedCount.toString(),
                                color = BatchSelectionBadgeInk,
                                style = TextStyle(
                                    fontFamily = LifeFonts.TechMono,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.5.sp,
                                    fontFeatureSettings = ContrastTypographyContract.TabularNumFeature,
                                ),
                            )
                        }
                    }
                    Text(
                        text = actionLabel,
                        color = actionTextColor,
                        style = TextStyle(
                            fontFamily = LifeFonts.ModernSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            letterSpacing = 0.35.sp,
                            fontFeatureSettings = ContrastTypographyContract.TabularNumFeature,
                        ),
                    )
                }
            }
        }
    }
}

/**
 * 暗房底片库右侧极简物理日期快速滑条与悬浮深黑磨砂月份胶囊：
 * - 仅在 [DarkroomDateScrubberContract.shouldShowDateScrubber] 为真且发生网格滚动或拖拽时弹簧滑入；
 * - 静止 1200ms 后平滑收隐至右缘，小库彻底不占位；
 * - `>= 48.dp` 隐形触控热区仅随 `3.dp × 36.dp` 金属微滑块纵向定位，绝不遮挡底片缩略图与右上角多选序号圆标；
 * - 拖拽时严格消费纵向手势，不与 [DarkroomNestedScrollContract] 抽屉上推收起冲突；
 * - 跨月瞬间通过 [DarkroomDateScrubberContract.hasMonthBoundaryCrossed] 精准触发一次机械棘轮微震。
 */
@Composable
private fun DarkroomDateScrubberOverlay(
    gridState: LazyGridState,
    totalPhotosCount: Int,
    totalGridItems: Int,
    dateAnchors: List<DarkroomDateAnchor>,
    tactile: TactileEngine,
    onScrubbingStateChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val visiblePhotoCount by remember(gridState) {
        derivedStateOf {
            gridState.layoutInfo.visibleItemsInfo.count {
                it.contentType == ContactSheetItemContentType.PHOTO_TILE
            }
        }
    }
    val visibleGridItemCount by remember(gridState) {
        derivedStateOf { gridState.layoutInfo.visibleItemsInfo.size }
    }
    val isEligible = remember(totalPhotosCount, visiblePhotoCount, dateAnchors) {
        dateAnchors.isNotEmpty() &&
            DarkroomDateScrubberContract.shouldShowDateScrubber(
                totalItems = totalPhotosCount,
                visibleItemCount = visiblePhotoCount,
            )
    }

    var isDraggingScrubber by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var scrubberVisible by remember { mutableStateOf(false) }
    var trackHeightPx by remember { mutableFloatStateOf(0f) }
    val latestOnScrubbingStateChanged by rememberUpdatedState(onScrubbingStateChanged)

    LaunchedEffect(isDraggingScrubber) {
        latestOnScrubbingStateChanged(isDraggingScrubber)
    }

    val isGridScrolling by remember(gridState) {
        derivedStateOf { gridState.isScrollInProgress }
    }

    LaunchedEffect(isEligible, isGridScrolling, isDraggingScrubber) {
        if (!isEligible) {
            isDraggingScrubber = false
            scrubberVisible = false
            return@LaunchedEffect
        }
        if (isGridScrolling || isDraggingScrubber) {
            scrubberVisible = true
        } else if (scrubberVisible) {
            delay(DarkroomDateScrubberContract.AUTO_HIDE_DELAY_MS)
            scrubberVisible = false
        }
    }

    val syncedFraction by remember(gridState, totalGridItems) {
        derivedStateOf {
            DarkroomDateScrubberContract.computeThumbFraction(
                firstVisibleIndex = gridState.firstVisibleItemIndex,
                totalItems = totalGridItems,
                visibleItemCount = visibleGridItemCount,
            )
        }
    }
    val activeFraction = if (isDraggingScrubber) dragFraction else syncedFraction
    val activeItemIndex = if (isDraggingScrubber) {
        DarkroomDateScrubberContract.resolveTargetIndexFromFraction(dragFraction, totalGridItems)
    } else {
        gridState.firstVisibleItemIndex
    }
    val activeDateLabel = remember(activeItemIndex, dateAnchors) {
        DarkroomDateScrubberContract.resolveDateLabelForIndex(activeItemIndex, dateAnchors)
    }

    val scrubberReveal by animateFloatAsState(
        targetValue = if (isEligible && (scrubberVisible || isDraggingScrubber)) 1f else 0f,
        animationSpec = DateScrubberSpring,
        label = "darkroom_date_scrubber_reveal",
    )
    val capsuleReveal by animateFloatAsState(
        targetValue = if (isEligible && isDraggingScrubber && activeDateLabel.isNotEmpty()) 1f else 0f,
        animationSpec = DateScrubberSpring,
        label = "darkroom_date_capsule_reveal",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (isDraggingScrubber) DateScrubberThumbActiveColor else DateScrubberThumbIdleColor,
        animationSpec = BucketColorSpring,
        label = "darkroom_date_scrubber_thumb_color",
    )

    if (!isEligible && scrubberReveal <= 0.01f) return

    val touchHotzoneWidthDp = DarkroomDateScrubberContract.TOUCH_TARGET_MIN_DP.dp
    val touchHotzoneHeightDp = 56.dp
    val touchHotzoneHeightPx = with(density) { touchHotzoneHeightDp.toPx() }
    val capsuleEstimatedHeightPx = with(density) { 34.dp.toPx() }
    val maxThumbTravelPx = (trackHeightPx - touchHotzoneHeightPx).coerceAtLeast(1f)
    val thumbTopPx = (activeFraction.coerceIn(0f, 1f) * maxThumbTravelPx).roundToInt()
    val maxCapsuleTopPx = (trackHeightPx - capsuleEstimatedHeightPx).coerceAtLeast(0f)
    val capsuleTopPx = (thumbTopPx + (touchHotzoneHeightPx - capsuleEstimatedHeightPx) * 0.5f)
        .coerceIn(0f, maxCapsuleTopPx)
        .roundToInt()

    val latestTotalGridItems by rememberUpdatedState(totalGridItems)
    val latestDateAnchors by rememberUpdatedState(dateAnchors)
    val latestMaxThumbTravelPx by rememberUpdatedState(maxThumbTravelPx)
    val latestSyncedFraction by rememberUpdatedState(syncedFraction)
    val latestActiveDateLabel by rememberUpdatedState(activeDateLabel)

    val scrubberAccessibilityDesc = remember(activeDateLabel) {
        DarkroomDateScrubberContract.formatAccessibilityDescription(activeDateLabel)
    }

    Box(
        modifier = modifier
            .onSizeChanged { trackHeightPx = it.height.toFloat() },
    ) {
        // 滑块左侧深黑磨砂月份胶囊（等宽 tnum 2026.12 + 0.5dp 暖金微描边 + WCAG AAA 对比度）
        if (capsuleReveal > 0.01f && activeDateLabel.isNotEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 20.dp)
                    .offset { IntOffset(0, capsuleTopPx) }
                    .graphicsLayer {
                        val p = capsuleReveal.coerceIn(0f, 1f)
                        alpha = p
                        val s = 0.88f + 0.12f * p
                        scaleX = s
                        scaleY = s
                        translationX = (1f - p) * 14.dp.toPx()
                    }
                    .clip(PillShape)
                    .background(DateScrubberCapsuleBg)
                    .border(0.5.dp, DateScrubberCapsuleRim, PillShape)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = activeDateLabel,
                    color = ContrastTypographyContract.GalleryTextPrimary,
                    style = TextStyle(
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        letterSpacing = 0.9.sp,
                        fontFeatureSettings = ContrastTypographyContract.TabularNumFeature,
                    ),
                )
            }
        }

        // 右缘极简金属微滑块（>= 48.dp 隐形触控热区，静止收隐时不拦截右侧底片点击）
        val isInteractive = isEligible && (scrubberVisible || isDraggingScrubber)
        val thumbGestureModifier = if (isInteractive) {
            Modifier.pointerInput(Unit) {
                var currentDragY = 0f
                var lastHapticMonthLabel: String? = null
                detectVerticalDragGestures(
                    onDragStart = {
                        isDraggingScrubber = true
                        scrubberVisible = true
                        val startFraction = latestSyncedFraction.coerceIn(0f, 1f)
                        dragFraction = startFraction
                        currentDragY = startFraction * latestMaxThumbTravelPx
                        lastHapticMonthLabel = latestActiveDateLabel.ifEmpty { null }
                    },
                    onDragEnd = {
                        isDraggingScrubber = false
                        lastHapticMonthLabel = null
                    },
                    onDragCancel = {
                        isDraggingScrubber = false
                        lastHapticMonthLabel = null
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        val travel = latestMaxThumbTravelPx.coerceAtLeast(1f)
                        currentDragY = (currentDragY + dragAmount).coerceIn(0f, travel)
                        val nextFraction = (currentDragY / travel).coerceIn(0f, 1f)
                        dragFraction = nextFraction

                        val targetIndex = DarkroomDateScrubberContract.resolveTargetIndexFromFraction(
                            fraction = nextFraction,
                            totalItems = latestTotalGridItems,
                        )
                        scope.launch {
                            gridState.scrollToItem(targetIndex)
                        }

                        val newLabel = DarkroomDateScrubberContract.resolveDateLabelForIndex(
                            index = targetIndex,
                            anchors = latestDateAnchors,
                        )
                        if (DarkroomDateScrubberContract.hasMonthBoundaryCrossed(lastHapticMonthLabel, newLabel)) {
                            lastHapticMonthLabel = newLabel
                            val normalizedVel = (abs(dragAmount) / 36f).coerceIn(0.18f, 0.85f)
                            tactile.playKnurledWheelTick(normalizedVel)
                        } else if (lastHapticMonthLabel == null && newLabel.isNotEmpty()) {
                            lastHapticMonthLabel = newLabel
                        }
                    },
                )
            }
        } else {
            Modifier
        }

        Box(
            contentAlignment = Alignment.CenterEnd,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, thumbTopPx) }
                .size(width = touchHotzoneWidthDp, height = touchHotzoneHeightDp)
                .then(
                    if (isInteractive) {
                        Modifier.semantics(mergeDescendants = true) {
                            contentDescription = scrubberAccessibilityDesc
                            if (activeDateLabel.isNotEmpty()) {
                                stateDescription = activeDateLabel
                            }
                        }
                    } else {
                        Modifier
                    },
                )
                .then(thumbGestureModifier)
                .graphicsLayer {
                    val p = scrubberReveal.coerceIn(0f, 1f)
                    translationX = (1f - p) * 10.dp.toPx()
                    alpha = p
                },
        ) {
            // 3.dp × 36.dp 拉丝金属微滑块，紧贴右侧 12.dp 留白内缘，零遮挡照片内容
            Box(
                modifier = Modifier
                    .padding(end = 3.dp)
                    .size(
                        width = DarkroomDateScrubberContract.THUMB_WIDTH_DP.dp,
                        height = DarkroomDateScrubberContract.THUMB_HEIGHT_DP.dp,
                    )
                    .graphicsLayer {
                        val activeScaleX = if (isDraggingScrubber) 1.32f else 1f
                        scaleX = activeScaleX
                    }
                    .clip(PillShape)
                    .background(thumbColor),
            )
        }
    }
}

private fun findDarkroomActivity(context: Context): Activity? {
    var current: Context? = context
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

@Composable
private fun DarkroomPermissionPrompt(
    permissionUiState: PermissionUiState,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onLaunchSystemPicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isPermanentlyDenied = permissionUiState == PermissionUiState.PERMANENTLY_DENIED
    val recoveryCopy = DualCameraResilienceContract.PermissionRecoveryCopy
    val titleText = if (isPermanentlyDenied) {
        recoveryCopy.DARKROOM_PERMANENTLY_DENIED_TITLE
    } else {
        DarkroomCopyContract.PERMISSION_TITLE
    }
    val bodyText = if (isPermanentlyDenied) {
        recoveryCopy.DARKROOM_PERMANENTLY_DENIED_BODY
    } else {
        DarkroomCopyContract.PERMISSION_BODY
    }
    val primaryCtaText = if (isPermanentlyDenied) {
        recoveryCopy.DARKROOM_PERMANENTLY_DENIED_CTA
    } else {
        DarkroomCopyContract.PERMISSION_PRIMARY_CTA
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.padding(horizontal = 24.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .clip(GlassCardShape)
                .background(Color(DualCameraResilienceContract.GALLERY_CARD_BG_HEX))
                .border(
                    DualCameraResilienceContract.GALLERY_CARD_BORDER_DP.dp,
                    SheetGlassCardRim,
                    GlassCardShape,
                )
                .padding(horizontal = 24.dp, vertical = 28.dp),
        ) {
            Text(
                text = titleText,
                color = SheetTitleInk,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                letterSpacing = 0.4.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = bodyText,
                color = SheetMutedInk,
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(22.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(PillShape)
                    .background(Color(0xFF1F1D1B))
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = primaryCtaText
                        onClick(label = primaryCtaText) {
                            if (isPermanentlyDenied) onOpenAppSettings() else onRequestPermission()
                            true
                        }
                    }
                    .pointerInput(isPermanentlyDenied) {
                        detectTapGestures {
                            if (isPermanentlyDenied) onOpenAppSettings() else onRequestPermission()
                        }
                    }
                    .padding(horizontal = 24.dp, vertical = 11.dp),
            ) {
                Text(
                    text = primaryCtaText,
                    color = Color(0xFFFFFDF9),
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    letterSpacing = 0.35.sp,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(PillShape)
                    .background(SheetChipBg)
                    .border(0.75.dp, SheetHairline, PillShape)
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = DarkroomCopyContract.PERMISSION_SECONDARY_CTA
                        onClick(label = DarkroomCopyContract.PERMISSION_SECONDARY_CTA) {
                            onLaunchSystemPicker()
                            true
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { onLaunchSystemPicker() }
                    }
                    .padding(horizontal = 20.dp, vertical = 9.dp),
            ) {
                Text(
                    text = DarkroomCopyContract.PERMISSION_SECONDARY_CTA,
                    color = SheetTitleInk.copy(alpha = 0.86f),
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp,
                    letterSpacing = 0.25.sp,
                )
            }
        }
    }
}

@Composable
private fun DarkroomEmptyAlbumState(
    isSpecificBucket: Boolean,
    onShowAllBuckets: () -> Unit,
    onLaunchSystemPicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.padding(horizontal = 24.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .clip(GlassCardShape)
                .background(SheetGlassCardBg)
                .border(0.5.dp, SheetGlassCardRim, GlassCardShape)
                .padding(horizontal = 24.dp, vertical = 26.dp),
        ) {
            Text(
                text = if (isSpecificBucket) {
                    DarkroomCopyContract.EMPTY_BUCKET_TITLE
                } else {
                    DarkroomCopyContract.EMPTY_ALL_TITLE
                },
                color = SheetTitleInk,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                letterSpacing = 0.35.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (isSpecificBucket) {
                    DarkroomCopyContract.EMPTY_BUCKET_BODY
                } else {
                    DarkroomCopyContract.EMPTY_ALL_BODY
                },
                color = SheetMutedInk,
                fontFamily = FontFamily.SansSerif,
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(20.dp))
            if (isSpecificBucket) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(PillShape)
                        .background(Color(0xFF1F1D1B))
                        .semantics(mergeDescendants = true) {
                            role = Role.Button
                            contentDescription = DarkroomCopyContract.EMPTY_SHOW_ALL_CTA
                            onClick(label = DarkroomCopyContract.EMPTY_SHOW_ALL_CTA) {
                                onShowAllBuckets()
                                true
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { onShowAllBuckets() }
                        }
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = DarkroomCopyContract.EMPTY_SHOW_ALL_CTA,
                        color = Color(0xFFFFFDF9),
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        letterSpacing = 0.3.sp,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(PillShape)
                    .background(SheetChipActiveBg)
                    .border(0.75.dp, SheetTopRimHighlight.copy(alpha = 0.24f), PillShape)
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = DarkroomCopyContract.EMPTY_PICKER_CTA
                        onClick(label = DarkroomCopyContract.EMPTY_PICKER_CTA) {
                            onLaunchSystemPicker()
                            true
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { onLaunchSystemPicker() }
                    }
                    .padding(horizontal = 20.dp, vertical = 9.dp),
            ) {
                Text(
                    text = DarkroomCopyContract.EMPTY_PICKER_CTA,
                    color = SheetTitleInk,
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp,
                    letterSpacing = 0.25.sp,
                )
            }
        }
    }
}

/**
 * 暗房长按无侵入式光学放大镜检片浮层（零 fadeIn/fadeOut/Crossfade，纯物理弹簧 `graphicsLayer` 浮起与收回）：
 * - 纯黑磨砂暗房遮罩 + 居中未裁切原比例高清预览（`ContentScale.Fit` + `0.5.dp` 暖金微描边 + 深邃投影）；
 * - 预览图正下方展示极克制出版级单行 `tnum` 拍摄时刻与画幅比例；
 * - 下方提供唯一极简动作微胶囊「选入画廊」（`>= 48.dp` 触控热区、WCAG AAA 对比度），一键冲印入画廊；
 * - 轻点纯黑磨砂背景或按系统返回键丝滑收回。
 */
@Composable
private fun DarkroomLoupePeekOverlay(
    peekState: DarkroomLoupePeekState,
    safeTopDp: Float,
    safeBottomDp: Float,
    onDismiss: () -> Unit,
    onSelectIntoGallery: (DarkroomLoupePeekState) -> Unit,
    modifier: Modifier = Modifier,
) {
    var lastActiveState by remember { mutableStateOf(peekState) }
    if (peekState.isActive) {
        lastActiveState = peekState
    }

    val revealProgress by animateFloatAsState(
        targetValue = if (peekState.isActive) 1f else 0f,
        animationSpec = LoupePeekSpring,
        label = "darkroom_loupe_peek_reveal",
    )
    if (!peekState.isActive && revealProgress <= 0.01f) return
    if (lastActiveState.uriString.isBlank()) return

    val context = LocalContext.current
    val activeState = lastActiveState
    val captionText = remember(
        activeState.dateTakenEpochSec,
        activeState.widthPx,
        activeState.heightPx,
    ) {
        DarkroomLoupePeekContract.formatDarkroomPeekCaption(
            dateTakenEpochSec = activeState.dateTakenEpochSec,
            widthPx = activeState.widthPx,
            heightPx = activeState.heightPx,
        )
    }
    val overlayAccessibilityDesc = remember(activeState.dateTakenEpochSec) {
        DarkroomLoupePeekContract.formatPeekAccessibilityDescription(
            dateTakenEpochSec = activeState.dateTakenEpochSec,
        )
    }
    val actionAccessibilityDesc = remember {
        DarkroomLoupePeekContract.formatPeekActionAccessibilityDescription()
    }
    val highResRequest = remember(activeState.uriString) {
        ImageRequest.Builder(context)
            .data(activeState.uriString)
            .size(1440)
            .precision(Precision.AUTOMATIC)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.DISABLED)
            .crossfade(false)
            .build()
    }

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .drawBehind {
                val p = revealProgress.coerceIn(0f, 1f)
                drawRect(LoupeScrimBaseColor.copy(alpha = 0.90f * p))
            }
            .semantics {
                contentDescription = overlayAccessibilityDesc
            }
            .pointerInput(peekState.isActive) {
                detectTapGestures {
                    if (peekState.isActive) {
                        onDismiss()
                    }
                }
            },
    ) {
        val topPadDp = safeTopDp.coerceAtLeast(16f) + 12f
        val bottomPadDp = safeBottomDp.coerceAtLeast(16f) + 16f
        val bounds = remember(
            activeState.widthPx,
            activeState.heightPx,
            maxWidth,
            maxHeight,
            topPadDp,
            bottomPadDp,
        ) {
            DarkroomLoupePeekContract.computeLoupePreviewBounds(
                photoWidthPx = activeState.widthPx,
                photoHeightPx = activeState.heightPx,
                containerWidthDp = maxWidth.value,
                containerHeightDp = (maxHeight.value - topPadDp - bottomPadDp).coerceAtLeast(120f),
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = topPadDp.dp, bottom = bottomPadDp.dp)
                .graphicsLayer {
                    val p = revealProgress.coerceIn(0f, 1f)
                    val s = 0.90f + 0.10f * p
                    scaleX = s
                    scaleY = s
                    alpha = p
                },
        ) {
            // 未裁切原比例高清悬浮奶油预览卡（大圆角 + 轻盈暖日光投影）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(
                        width = bounds.widthDp.dp,
                        height = bounds.heightDp.dp,
                    )
                    .shadow(
                        elevation = 20.dp,
                        shape = LoupePreviewShape,
                        ambientColor = Color(0xFF9A8B7A).copy(alpha = 0.24f),
                        spotColor = Color(0xFF9A8B7A).copy(alpha = 0.26f),
                    )
                    .clip(LoupePreviewShape)
                    .background(Color(0xFFFFFDF9))
                    .pointerInput(activeState.photoId) {
                        detectTapGestures { /* 轻点照片本体不误关检片浮层 */ }
                    },
            ) {
                AsyncImage(
                    model = highResRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(
                            width = 1.5.dp,
                            color = LoupeFrameBorderColor,
                            shape = LoupePreviewShape,
                        ),
                )
            }

            if (captionText.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = captionText,
                    color = SheetMutedInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.5.sp,
                        letterSpacing = 0.95.sp,
                        fontFeatureSettings = ContrastTypographyContract.TabularNumFeature,
                    ),
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 唯一极简动作微胶囊「选入画廊」（>= 48.dp 触控热区、鲜明珊瑚橘点缀）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = DarkroomLoupePeekContract.LOUPE_ACTION_TOUCH_MIN_DP.dp)
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = actionAccessibilityDesc
                        onClick(label = DarkroomLoupePeekContract.LOUPE_SELECT_ACTION_LABEL) {
                            if (peekState.isActive) {
                                onSelectIntoGallery(activeState)
                            }
                            true
                        }
                    }
                    .pointerInput(activeState.photoId, peekState.isActive) {
                        detectTapGestures {
                            if (peekState.isActive) {
                                onSelectIntoGallery(activeState)
                            }
                        }
                    },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(PillShape)
                        .background(LoupeActionCapsuleBg)
                        .border(1.dp, LoupeActionCapsuleRim, PillShape)
                        .padding(horizontal = 26.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = DarkroomLoupePeekContract.LOUPE_SELECT_ACTION_LABEL,
                        color = Color(0xFFFFFDF9),
                        style = TextStyle(
                            fontFamily = LifeFonts.ModernSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            letterSpacing = 0.45.sp,
                        ),
                    )
                }
            }
        }
    }
}
