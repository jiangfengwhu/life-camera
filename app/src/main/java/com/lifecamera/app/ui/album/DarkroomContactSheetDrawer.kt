package com.lifecamera.app.ui.album

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.RuntimeShader
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.ContactSheetContract
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.data.LocalAlbumRepository
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.launch
import kotlin.math.abs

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

    /** 根据松手时的展开高度占比与纵向速度解析目标停靠档位（关闭 / 半屏 0.58 / 全屏 0.92）。 */
    fun resolveSnapFraction(currentFraction: Float, velocityYPxPerSec: Float): Float {
        return when {
            velocityYPxPerSec < -FLING_VELOCITY_THRESHOLD_PX -> {
                if (currentFraction < HALF_SHEET_FRACTION * 0.72f) HALF_SHEET_FRACTION else FULL_SHEET_FRACTION
            }
            velocityYPxPerSec > FLING_VELOCITY_THRESHOLD_PX -> {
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

private val SheetSurfaceBg = Color(0xFF0B0B0F)
private val SheetTopRimHighlight = Color(0xFFF2F6FF)
private val SheetTopRimColor = Color(0xFFE6EAF5).copy(alpha = 0.22f)
private val SheetHairline = Color(0xFF23252E)
private val SheetTitleInk = Color(0xFFF3F5FA)
private val SheetMutedInk = Color(0xFF8C92A3)
private val SheetChipBg = Color(0xFF15161D)
private val SheetChipActiveBg = Color(0xFF232632)
private val ContactSheetFilmFrameBorder = Color.White.copy(alpha = 0.08f)

/**
 * 暗房接触印相抽屉磨砂黑曜石玻璃着色器（AGSL）：
 * - 顶缘微弱自上而下环境漫射衰减（`topDiffuseGlow`，消除死板纯色矩形弹窗感）；
 * - 微颗粒暗房磨砂质感（`darkroomMicroGrain`）；
 * - OLED 暗部 8-bit 消色带高频微抖动（系数 `0.018`、零 dFdx/dFdy、Premultiplied Alpha）。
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
            float3 baseTop = float3(0.062, 0.066, 0.084);
            float3 baseBot = float3(0.036, 0.037, 0.049);
            float3 col = mix(baseTop, baseBot, smoothstep(0.0, 1.0, uv.y));
            // 顶缘自上而下微弱环境漫射衰减（暗房磨砂黑曜石玻璃顶边呼吸光感）
            float topDiffuseGlow = exp(-uv.y * 9.5) * 0.034;
            float edgeVignette = 1.0 - 0.18 * pow(abs(uv.x - 0.5) * 2.0, 2.0);
            col += float3(0.76, 0.84, 1.0) * (topDiffuseGlow * edgeVignette);
            // 微颗粒暗房磨砂质感 + 0.018 OLED 暗部消色带微抖动
            float n1 = hash21(floor(fragCoord) + float2(19.0, 37.0));
            float n2 = hash21(floor(fragCoord) + float2(83.0, 11.0));
            float darkroomMicroGrain = (hash21(floor(fragCoord * 0.5) + float2(41.0, 73.0)) - 0.5) * 0.008;
            float dither = (n1 - n2) * (0.018 * 0.25);
            float3 finalRgb = clamp(col + float3(darkroomMicroGrain + dither), 0.0, 1.0);
            float alpha = 1.0;
            float3 premulRgb = finalRgb * alpha;
            return half4(half3(premulRgb), half(alpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

/**
 * 暗房接触印相抽屉（Darkroom Contact Sheet Drawer）：
 * - 深炭黑磨砂层 `#0B0B0F`（顶边 `0.5.dp` 银色高光描边、顶部大圆角 `28.dp`）；
 * - 真实 `MediaStore.Images.Media` 分页异步读取 + `READ_MEDIA_IMAGES` 权限闭环 + 零权限 `PickVisualMedia` 备选入口；
 * - 顶部极简相册桶胶囊（`全部照片` / 具体相册桶）+ 3 列 / 4 列接触印相密度切换；
 * - 按日期分组展示胶片边码日期头（`2026 · 12 · 29` + 细暗线 + `N FRAMES`）与 `3:4` 紧凑暗房网格；
 * - 已导入画廊的底片右上角仅点缀一颗 `5.dp` 克制实心白点防重复导入。
 */
@Composable
fun DarkroomContactSheetDrawer(
    sheetFractionAnim: Animatable<Float, *>,
    importedSourceUris: Set<String>,
    tactile: TactileEngine,
    onSelectPhoto: (uri: Uri, dateTakenMillis: Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }.coerceAtLeast(1f)

    var hasMediaPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_IMAGES,
            ) == PackageManager.PERMISSION_GRANTED,
        )
    }

    var photos by remember { mutableStateOf<List<LocalAlbumPhoto>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(true) }
    var selectedBucketId by remember { mutableStateOf(ContactSheetContract.BUCKET_ALL_ID) }
    var columnCount by remember { mutableIntStateOf(3) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasMediaPermission = granted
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

    // 抽屉打开且具备权限时异步加载首批相册底片
    LaunchedEffect(hasMediaPermission) {
        if (hasMediaPermission && photos.isEmpty()) {
            isLoading = true
            val page = LocalAlbumRepository.loadPhotosPage(context, offset = 0, limit = 180)
            photos = page
            hasMore = page.size >= 180
            isLoading = false
        }
    }

    val buckets = remember(photos) { ContactSheetContract.buildBuckets(photos) }
    val filteredPhotos = remember(photos, selectedBucketId) {
        ContactSheetContract.filterByBucket(photos, selectedBucketId)
    }
    val dateGroups = remember(filteredPhotos) { ContactSheetContract.groupByDate(filteredPhotos) }

    val gridState = rememberLazyGridState()
    val shouldLoadMore by remember(hasMore, isLoading, photos.size) {
        derivedStateOf {
            if (!hasMore || isLoading || photos.isEmpty()) return@derivedStateOf false
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val totalItems = gridState.layoutInfo.totalItemsCount
            totalItems > 0 && lastVisible >= totalItems - 18
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore && hasMediaPermission) {
            isLoading = true
            val nextPage = LocalAlbumRepository.loadPhotosPage(
                context = context,
                offset = photos.size,
                limit = 180,
            )
            if (nextPage.isEmpty()) {
                hasMore = false
            } else {
                val existingIds = photos.asSequence().map { it.mediaId }.toHashSet()
                val merged = photos + nextPage.filterNot { it.mediaId in existingIds }
                photos = merged
                hasMore = nextPage.size >= 180
            }
            isLoading = false
        }
    }

    val currentFraction = sheetFractionAnim.value.coerceIn(0f, 1f)
    val statusBarTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp().value }
    val dynamicHeaderTopPaddingDp = ContactSheetDrawerPhysics.computeHeaderTopPaddingDp(
        sheetFraction = currentFraction,
        statusBarTopDp = statusBarTopDp,
    )
    val dynamicHandleToTitleGapDp = ContactSheetDrawerPhysics.computeHandleToTitleGapDp(currentFraction)
    val scrimAlpha = ContactSheetDrawerPhysics.computeScrimAlpha(currentFraction)
    val sheetHeightDp = with(density) { (screenHeightPx * ContactSheetDrawerPhysics.FULL_SHEET_FRACTION).toDp() }
    val sheetOffsetYPx = ((ContactSheetDrawerPhysics.FULL_SHEET_FRACTION - currentFraction) * screenHeightPx)
        .coerceAtLeast(0f)

    Box(modifier = modifier.fillMaxSize()) {
        // 外部暗幕遮罩（轻触顺滑收回）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF010102).copy(alpha = scrimAlpha))
                .pointerInput(Unit) {
                    detectTapGestures { onDismiss() }
                },
        )

        // 暗房接触印相抽屉主体（AGSL 0.018 高频噪声微抖动底板消除 OLED 暗灰 8-bit 色带）
        val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        val ditherShader = remember { DarkroomSurfaceDitherShader.createRuntimeShader() }
        val ditherBrush = remember(ditherShader) { ShaderBrush(ditherShader) }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(sheetHeightDp)
                .graphicsLayer {
                    translationY = sheetOffsetYPx
                }
                .clip(sheetShape)
                .background(SheetSurfaceBg)
                .drawBehind {
                    ditherShader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                    drawRect(brush = ditherBrush)
                    val r = 28.dp.toPx()
                    // 0.5.dp 冷白高光顶沿（顶部冷白掠射高光沿圆角柔和衰减至深暗）
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to SheetTopRimHighlight.copy(alpha = 0.42f),
                                0.035f to SheetTopRimColor,
                                0.14f to SheetTopRimHighlight.copy(alpha = 0.05f),
                                1.00f to Color.Transparent,
                            ),
                            startY = 0f,
                            endY = size.height,
                        ),
                        topLeft = Offset(0.5.dp.toPx(), 0.25.dp.toPx()),
                        size = Size(size.width - 1.dp.toPx(), size.height),
                        cornerRadius = CornerRadius(r, r),
                        style = Stroke(width = DarkroomSurfaceDitherShader.TOP_RIM_HIGHLIGHT_DP.dp.toPx()),
                    )
                }
                .navigationBarsPadding(),
        ) {
            // 顶部拖拽把手与标题操作栏（支持半屏 58% ↔ 全屏 92% 顺滑拖拽切换或向下收回）
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(screenHeightPx) {
                        var velocityY = 0f
                        detectVerticalDragGestures(
                            onDragEnd = {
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
                                velocityY = 0f
                            },
                            onDragCancel = {
                                val target = ContactSheetDrawerPhysics.resolveSnapFraction(
                                    currentFraction = sheetFractionAnim.value,
                                    velocityYPxPerSec = 0f,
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
                                velocityY = 0f
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                velocityY = dragAmount * 60f
                                val next = (sheetFractionAnim.value - dragAmount / screenHeightPx)
                                    .coerceIn(0f, ContactSheetDrawerPhysics.FULL_SHEET_FRACTION)
                                scope.launch { sheetFractionAnim.snapTo(next) }
                            },
                        )
                    }
                    .padding(top = dynamicHeaderTopPaddingDp.dp, bottom = 10.dp),
            ) {
                // 极简暗房胶片光轨把手
                DarkroomFilmRailHandleVisual()

                Spacer(modifier = Modifier.height(dynamicHandleToTitleGapDp.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                ) {
                    Column {
                        Text(
                            text = "暗房底片库",
                            color = SheetTitleInk,
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            letterSpacing = 0.5.sp,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (hasMediaPermission && photos.isNotEmpty()) {
                                "CONTACT SHEET · ${ContactSheetContract.formatFramesLabel(filteredPhotos.size)}"
                            } else {
                                "CONTACT SHEET · 35MM"
                            },
                            color = SheetMutedInk,
                            style = TextStyle(
                                fontFamily = LifeFonts.TechMono,
                                fontSize = 9.5.sp,
                                letterSpacing = 0.95.sp,
                                fontFeatureSettings = "tnum",
                            ),
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        // 3 列 / 4 列网格密度切换极简按钮
                        if (hasMediaPermission && photos.isNotEmpty()) {
                            GridDensityToggleChip(
                                columnCount = columnCount,
                                onToggle = {
                                    tactile.haptic(HapticCue.TICK)
                                    columnCount = if (columnCount == 3) 4 else 3
                                },
                            )
                        }

                        // 零权限系统照片选择器快捷入口
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(SheetChipBg)
                                .border(0.75.dp, SheetHairline, RoundedCornerShape(999.dp))
                                .pointerInput(Unit) {
                                    detectTapGestures { launchSystemPicker() }
                                }
                                .padding(horizontal = 13.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = "系统选图",
                                color = SheetTitleInk.copy(alpha = 0.88f),
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                letterSpacing = 0.3.sp,
                            )
                        }
                    }
                }
            }

            // 顶部极简相册桶胶囊条（仅已授权且存在多个相册桶时显示）
            if (hasMediaPermission && buckets.size > 1) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                ) {
                    buckets.forEach { bucket ->
                        val active = bucket.id == selectedBucketId
                        val bg by animateColorAsState(
                            targetValue = if (active) SheetChipActiveBg else SheetChipBg,
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                            label = "bucket_bg_${bucket.id}",
                        )
                        val borderCol by animateColorAsState(
                            targetValue = if (active) Color(0xFFE6EAF5).copy(alpha = 0.34f) else SheetHairline,
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                            label = "bucket_border_${bucket.id}",
                        )
                        val textCol by animateColorAsState(
                            targetValue = if (active) SheetTitleInk else SheetMutedInk,
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                            label = "bucket_text_${bucket.id}",
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(bg)
                                .border(0.75.dp, borderCol, RoundedCornerShape(999.dp))
                                .pointerInput(bucket.id) {
                                    detectTapGestures {
                                        if (selectedBucketId != bucket.id) {
                                            tactile.haptic(HapticCue.TICK)
                                            selectedBucketId = bucket.id
                                        }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 5.5.dp),
                        ) {
                            Text(
                                text = bucket.displayName,
                                color = textCol,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = 11.5.sp,
                                letterSpacing = 0.25.sp,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }

            // 主体内容区：未授权态 / 空相册态 / 接触印相日期分组网格
            when {
                !hasMediaPermission -> {
                    DarkroomPermissionPrompt(
                        onRequestPermission = {
                            tactile.haptic(HapticCue.TICK)
                            permissionLauncher.launch(Manifest.permission.READ_MEDIA_IMAGES)
                        },
                        onLaunchSystemPicker = { launchSystemPicker() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
                }
                !isLoading && filteredPhotos.isEmpty() -> {
                    DarkroomEmptyAlbumState(
                        onLaunchSystemPicker = { launchSystemPicker() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
                }
                else -> {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(columnCount),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        dateGroups.forEach { group ->
                            item(
                                key = "header_${group.dateKey}",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                ContactSheetDateHeaderRow(
                                    filmEdgeHeader = group.filmEdgeHeader,
                                    framesLabel = group.framesLabel,
                                )
                            }
                            items(
                                items = group.photos,
                                key = { it.mediaId },
                            ) { photo ->
                                val imported = ContactSheetContract.isAlreadyImported(
                                    contentUri = photo.contentUri,
                                    importedSourceUris = importedSourceUris,
                                )
                                ContactSheetPhotoTile(
                                    photo = photo,
                                    isImported = imported,
                                    onClick = {
                                        tactile.haptic(HapticCue.TICK)
                                        onSelectPhoto(Uri.parse(photo.contentUri), photo.dateTakenMillis)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 极简暗房胶片光轨把手视觉组件（`36.dp × 3.dp` 微亮胶囊 + 左右各 2 颗极微弱胶片齿孔点）。
 */
@Composable
fun DarkroomFilmRailHandleVisual(
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier,
    ) {
        // 左侧 2 颗极微弱胶片齿孔点
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SprocketMicroDot(alpha = 0.24f)
            SprocketMicroDot(alpha = 0.40f)
        }

        // 中央 36.dp × 3.dp 微亮胶囊光轨
        Canvas(modifier = Modifier.size(width = 36.dp, height = 3.dp)) {
            val r = size.height * 0.5f
            drawRoundRect(
                color = Color(0xFFD6DCE8).copy(alpha = 0.44f),
                cornerRadius = CornerRadius(r, r),
            )
        }

        // 右侧 2 颗极微弱胶片齿孔点
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SprocketMicroDot(alpha = 0.40f)
            SprocketMicroDot(alpha = 0.24f)
        }
    }
}

@Composable
private fun SprocketMicroDot(alpha: Float) {
    Canvas(modifier = Modifier.size(width = 3.dp, height = 2.dp)) {
        val r = size.height * 0.5f
        drawRoundRect(
            color = Color(0xFF9EA6BA).copy(alpha = alpha),
            cornerRadius = CornerRadius(r, r),
        )
    }
}

@Composable
private fun GridDensityToggleChip(
    columnCount: Int,
    onToggle: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(SheetChipBg)
            .border(0.75.dp, SheetHairline, RoundedCornerShape(999.dp))
            .pointerInput(columnCount) {
                detectTapGestures { onToggle() }
            }
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = if (columnCount == 3) "3 列" else "4 列",
            color = SheetMutedInk,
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
            color = Color(0xFFD2D8E6),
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
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF333847).copy(alpha = 0.72f),
                            Color(0xFF282B36).copy(alpha = 0.90f),
                            Color(0xFF333847).copy(alpha = 0.45f),
                        ),
                    ),
                ),
        )
        Text(
            text = framesLabel,
            color = SheetMutedInk.copy(alpha = 0.82f),
            style = TextStyle(
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.Normal,
                fontSize = 9.5.sp,
                letterSpacing = 0.95.sp,
                fontFeatureSettings = "tnum",
            ),
        )
    }
}

@Composable
private fun ContactSheetPhotoTile(
    photo: LocalAlbumPhoto,
    isImported: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pressScale = remember(photo.mediaId) { Animatable(1f) }
    val request = remember(photo.contentUri) {
        ImageRequest.Builder(context)
            .data(photo.contentUri)
            .size(320, 426)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.DISABLED)
            .crossfade(false)
            .build()
    }
    val tileShape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(3f / 4f)
            .graphicsLayer {
                val s = pressScale.value
                scaleX = s
                scaleY = s
            }
            .clip(tileShape)
            .background(Color(0xFF14151B))
            .pointerInput(photo.mediaId) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            pressScale.animateTo(0.965f, spring(dampingRatio = 0.78f, stiffness = 900f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            pressScale.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = 560f))
                        }
                        if (released) onClick()
                    },
                )
            },
    ) {
        AsyncImage(
            model = request,
            contentDescription = "相册底片",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // 每张 3:4 底片四周叠加极细微暗房胶片框描边（0.5.dp rgba(255,255,255,0.08)）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(
                    width = DarkroomSurfaceDitherShader.FILM_TILE_BORDER_DP.dp,
                    color = ContactSheetFilmFrameBorder,
                    shape = tileShape,
                ),
        )
        // 已导入画廊的本地照片：右上角极克制暗房光点角标（微暗底托 + 冷白光核微晕）
        if (isImported) {
            Canvas(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(9.dp),
            ) {
                val c = Offset(size.width * 0.5f, size.height * 0.5f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.55f),
                            Color.Transparent,
                        ),
                        center = c,
                        radius = size.minDimension * 0.50f,
                    ),
                    radius = size.minDimension * 0.50f,
                    center = c,
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFF6F9FF).copy(alpha = 0.42f),
                            Color.Transparent,
                        ),
                        center = c,
                        radius = size.minDimension * 0.44f,
                    ),
                    radius = size.minDimension * 0.44f,
                    center = c,
                )
                drawCircle(
                    color = Color(0xFFF7FAFF).copy(alpha = 0.94f),
                    radius = 2.1.dp.toPx(),
                    center = c,
                )
            }
        }
    }
}

@Composable
private fun DarkroomPermissionPrompt(
    onRequestPermission: () -> Unit,
    onLaunchSystemPicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier.padding(horizontal = 32.dp),
    ) {
        Text(
            text = "打开本地暗房底片库",
            color = SheetTitleInk,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            letterSpacing = 0.4.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "授权后可按胶片日期接触印相浏览相册照片，点选即可直接显影装裱上墙。",
            color = SheetMutedInk,
            fontSize = 12.5.sp,
            lineHeight = 19.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(20.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xFFF2F4FA))
                .pointerInput(Unit) {
                    detectTapGestures { onRequestPermission() }
                }
                .padding(horizontal = 24.dp, vertical = 11.dp),
        ) {
            Text(
                text = "开启相册底片库",
                color = Color(0xFF0B0B0F),
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.5.sp,
                letterSpacing = 0.4.sp,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(SheetChipBg)
                .border(0.75.dp, SheetHairline, RoundedCornerShape(999.dp))
                .pointerInput(Unit) {
                    detectTapGestures { onLaunchSystemPicker() }
                }
                .padding(horizontal = 20.dp, vertical = 9.dp),
        ) {
            Text(
                text = "从系统相册直接挑选",
                color = SheetTitleInk.copy(alpha = 0.86f),
                fontWeight = FontWeight.Medium,
                fontSize = 12.5.sp,
                letterSpacing = 0.3.sp,
            )
        }
    }
}

@Composable
private fun DarkroomEmptyAlbumState(
    onLaunchSystemPicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier.padding(horizontal = 32.dp),
    ) {
        Text(
            text = "底片库里还没有照片",
            color = SheetTitleInk,
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp,
            letterSpacing = 0.4.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "也可以直接从系统相册挑选任意照片装进画框。",
            color = SheetMutedInk,
            fontSize = 12.5.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(18.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(SheetChipActiveBg)
                .border(0.75.dp, Color(0xFFE6EAF5).copy(alpha = 0.28f), RoundedCornerShape(999.dp))
                .pointerInput(Unit) {
                    detectTapGestures { onLaunchSystemPicker() }
                }
                .padding(horizontal = 20.dp, vertical = 9.dp),
        ) {
            Text(
                text = "打开系统照片选择器",
                color = SheetTitleInk,
                fontWeight = FontWeight.Medium,
                fontSize = 12.5.sp,
                letterSpacing = 0.3.sp,
            )
        }
    }
}
