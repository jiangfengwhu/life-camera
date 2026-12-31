package com.lifecamera.app.ui.album

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.R
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.data.LocalAlbumRepository
import com.lifecamera.app.ui.darkroom.BatchImportProgress
import com.lifecamera.app.ui.museum.PbrPillActionButton
import com.lifecamera.app.ui.perf.CraftRenderTier
import kotlinx.coroutines.launch

/**
 * 顶部下拉「选片台」背光灯箱物理档位与弹性回弹契约。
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

    fun computeFullExpandProgress(sheetFraction: Float): Float {
        val span = (FULL_SHEET_FRACTION - HALF_SHEET_FRACTION).coerceAtLeast(0.01f)
        return ((sheetFraction - HALF_SHEET_FRACTION) / span).coerceIn(0f, 1f)
    }

    fun computeHeaderTopPaddingDp(sheetFraction: Float, statusBarTopDp: Float): Float {
        val t = computeFullExpandProgress(sheetFraction)
        val safeStatusBarDp = statusBarTopDp.coerceAtLeast(0f)
        return BASE_HEADER_TOP_PADDING_DP + (FULL_SHEET_EXTRA_TOP_PADDING_DP + safeStatusBarDp * FULL_SHEET_STATUS_BAR_RATIO) * t
    }

    fun computeHandleToTitleGapDp(sheetFraction: Float): Float {
        val t = computeFullExpandProgress(sheetFraction)
        return BASE_HANDLE_TO_TITLE_GAP_DP + FULL_SHEET_HANDLE_TO_TITLE_EXTRA_DP * t
    }

    fun computeGalleryYieldScale(sheetFraction: Float): Float {
        val t = (sheetFraction / HALF_SHEET_FRACTION).coerceIn(0f, 1f)
        return 1f - (1f - GALLERY_MIN_SCALE) * t
    }

    fun computeGalleryYieldShiftUpDp(sheetFraction: Float): Float {
        val t = (sheetFraction / HALF_SHEET_FRACTION).coerceIn(0f, 1f)
        return GALLERY_MAX_SHIFT_UP_DP * t
    }

    fun computeScrimAlpha(sheetFraction: Float): Float {
        return (sheetFraction / FULL_SHEET_FRACTION).coerceIn(0f, 1f) * 0.52f
    }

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

enum class DarkroomMediaAccessState {
    FULL,
    PARTIAL_SELECTED,
    DENIED,
}

object DarkroomPermissionContract {
    fun resolveAccessState(
        hasFullAccess: Boolean,
        hasSelectedAccess: Boolean,
    ): DarkroomMediaAccessState = when {
        hasFullAccess -> DarkroomMediaAccessState.FULL
        hasSelectedAccess -> DarkroomMediaAccessState.PARTIAL_SELECTED
        else -> DarkroomMediaAccessState.DENIED
    }
}

/**
 * 全新洁净架构顶部下拉「选片台」背光灯箱抽屉（100% 离线 3D PBR 烘焙资产 + 零 Canvas）：
 * - 物理载体：`pbr_lightbox_tray.webp`（喷砂阳极铝外框 + 透光乳白亚克力背光漫射灯盘）；
 * - 顶部安全区 `statusBarsPadding()` 避让 + 「选片台」与「N 张」计数 + `PbrPillActionButton` 操作键；
 * - 支持相册分桶筛选、单张秒导、多选批量导入、系统照片选择器及 Android 14+ 部分授权闭环。
 */
@Composable
fun DarkroomContactSheetDrawer(
    sheetFractionAnim: Animatable<Float, AnimationVector1D>,
    importedSourceUris: Set<String>,
    importedPhotoIdsBySourceUri: Map<String, String>,
    tactile: TactileEngine,
    onSelectPhoto: (uri: Uri, dateTakenMillis: Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    batchImportProgress: BatchImportProgress? = null,
    onBatchImportPhotos: ((List<LocalAlbumPhoto>) -> Unit)? = null,
    onCancelBatchImport: (() -> Unit)? = null,
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    fun checkAccessState(): DarkroomMediaAccessState {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val full = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
            val selected = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
            DarkroomPermissionContract.resolveAccessState(full, selected)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val full = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
            DarkroomPermissionContract.resolveAccessState(full, false)
        } else {
            val full = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            DarkroomPermissionContract.resolveAccessState(full, false)
        }
    }

    var accessState by remember { mutableStateOf(checkAccessState()) }
    var photos by remember { mutableStateOf<List<LocalAlbumPhoto>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var selectedBucket by remember { mutableStateOf<String?>(null) }
    var isMultiSelectMode by remember { mutableStateOf(false) }
    val selectedUris = remember { mutableStateListOf<String>() }

    suspend fun reloadPhotos() {
        isLoading = true
        try {
            photos = LocalAlbumRepository.loadPhotosPage(context, offset = 0, limit = 240)
        } finally {
            isLoading = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        accessState = checkAccessState()
        if (accessState != DarkroomMediaAccessState.DENIED) {
            scope.launch { reloadPhotos() }
        }
    }

    val systemPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 12),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        if (uris.size == 1) {
            onSelectPhoto(uris.first(), System.currentTimeMillis())
        } else {
            val batch = uris.mapIndexed { idx, uri ->
                LocalAlbumPhoto(
                    mediaId = idx.toLong(),
                    contentUri = uri.toString(),
                    dateTakenMillis = System.currentTimeMillis(),
                    bucketId = "picker",
                    bucketName = "系统相册",
                )
            }
            onBatchImportPhotos?.invoke(batch)
        }
    }

    LaunchedEffect(accessState) {
        if (accessState != DarkroomMediaAccessState.DENIED) {
            reloadPhotos()
        }
    }

    BackHandler {
        if (isMultiSelectMode) {
            isMultiSelectMode = false
            selectedUris.clear()
        } else {
            onDismiss()
        }
    }

    val buckets = remember(photos) {
        photos.mapNotNull { it.bucketName.takeIf { name -> name.isNotBlank() } }
            .distinct()
            .take(12)
    }
    val visiblePhotos = remember(photos, selectedBucket) {
        if (selectedBucket == null) photos else photos.filter { it.bucketName == selectedBucket }
    }

    val sheetFraction = sheetFractionAnim.value.coerceIn(0f, ContactSheetDrawerPhysics.FULL_SHEET_FRACTION)
    val scrimAlpha = ContactSheetDrawerPhysics.computeScrimAlpha(sheetFraction)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val screenHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val trayHeightDp = maxHeight * sheetFraction.coerceAtLeast(0.05f)

        // 外部柔暗遮罩（轻触收起灯箱）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF1A1612).copy(alpha = scrimAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )

        // 顶部锚定 3D PBR 背光灯箱托盘
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(trayHeightDp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            // 1. 离线 3D PBR 烘焙灯箱托盘（CNC 喷砂铝框 + 透光乳白亚克力漫射底板）
            Image(
                painter = painterResource(id = R.drawable.pbr_lightbox_tray),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )

            // 2. 灯箱内部选片内容
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                // 顶栏：「选片台」+ 「N 张」+ 3D PBR 实体胶囊操作键
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "选片台",
                            color = Color(0xFF2D2822),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "${visiblePhotos.size} 张",
                            color = Color(0xFF7D7468),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onBatchImportPhotos != null && visiblePhotos.isNotEmpty()) {
                            PbrPillActionButton(
                                onClick = {
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
                                    if (isMultiSelectMode && selectedUris.isNotEmpty()) {
                                        val chosen = visiblePhotos.filter { it.contentUri.toString() in selectedUris }
                                        isMultiSelectMode = false
                                        selectedUris.clear()
                                        if (chosen.isNotEmpty()) onBatchImportPhotos(chosen)
                                    } else {
                                        isMultiSelectMode = !isMultiSelectMode
                                        if (!isMultiSelectMode) selectedUris.clear()
                                    }
                                },
                                contentDescription = if (isMultiSelectMode) "导入已选照片" else "切换多选模式",
                                height = 34.dp,
                                minWidth = 64.dp,
                                isActive = isMultiSelectMode,
                                contentPadding = PaddingValues(horizontal = 12.dp),
                            ) {
                                Text(
                                    text = if (isMultiSelectMode && selectedUris.isNotEmpty()) "导入(${selectedUris.size})" else "多选",
                                    color = Color(0xFF3A342C),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }

                        PbrPillActionButton(
                            onClick = {
                                tactile.haptic(HapticCue.CLICK)
                                systemPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            contentDescription = "打开系统照片选择器",
                            height = 34.dp,
                            minWidth = 64.dp,
                            contentPadding = PaddingValues(horizontal = 12.dp),
                        ) {
                            Text(
                                text = "系统选图",
                                color = Color(0xFF3A342C),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                // 批量导入进度条
                if (batchImportProgress != null && batchImportProgress.isRunning) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF2B2723).copy(alpha = 0.08f))
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "正在装裱 ${batchImportProgress.completedCount}/${batchImportProgress.totalCount}",
                            color = Color(0xFF453F37),
                            fontSize = 12.sp,
                        )
                        if (onCancelBatchImport != null) {
                            Text(
                                text = "取消",
                                color = Color(0xFFC83E2B),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clickable { onCancelBatchImport() },
                            )
                        }
                    }
                }

                // 相册分桶横向筛选栏（3D PBR 药丸键帽）
                if (buckets.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 8.dp)
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        PbrPillActionButton(
                            onClick = {
                                tactile.haptic(HapticCue.TICK)
                                selectedBucket = null
                            },
                            contentDescription = "显示全部照片",
                            height = 32.dp,
                            minWidth = 54.dp,
                            isActive = selectedBucket == null,
                            contentPadding = PaddingValues(horizontal = 12.dp),
                        ) {
                            Text(
                                text = "全部",
                                color = Color(0xFF3A342C),
                                fontSize = 11.5.sp,
                                fontWeight = if (selectedBucket == null) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                        buckets.forEach { bucket ->
                            val isSelected = selectedBucket == bucket
                            PbrPillActionButton(
                                onClick = {
                                    tactile.haptic(HapticCue.TICK)
                                    selectedBucket = bucket
                                },
                                contentDescription = "筛选相册 $bucket",
                                height = 32.dp,
                                minWidth = 56.dp,
                                isActive = isSelected,
                                contentPadding = PaddingValues(horizontal = 12.dp),
                            ) {
                                Text(
                                    text = bucket,
                                    color = Color(0xFF3A342C),
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(10.dp))
                }

                // 主体网格或权限引导
                if (accessState == DarkroomMediaAccessState.DENIED) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "授权读取本地相册即可在灯箱选片",
                                color = Color(0xFF6B6257),
                                fontSize = 13.5.sp,
                            )
                            PbrPillActionButton(
                                onClick = {
                                    val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                        arrayOf(
                                            Manifest.permission.READ_MEDIA_IMAGES,
                                            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
                                        )
                                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
                                    } else {
                                        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                                    }
                                    permissionLauncher.launch(perms)
                                },
                                contentDescription = "授权访问相册",
                                height = 40.dp,
                                minWidth = 118.dp,
                            ) {
                                Text(
                                    text = "允许访问相册",
                                    color = Color(0xFF2E2822),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        items(
                            items = visiblePhotos,
                            key = { it.contentUri.toString() },
                        ) { photo ->
                            val uriStr = photo.contentUri.toString()
                            val isImported = uriStr in importedSourceUris
                            val isChecked = uriStr in selectedUris
                            LightboxPhotoTile(
                                photo = photo,
                                isImported = isImported,
                                isMultiSelectMode = isMultiSelectMode,
                                isChecked = isChecked,
                                onClick = {
                                    if (isMultiSelectMode) {
                                        tactile.haptic(HapticCue.TICK)
                                        if (isChecked) selectedUris.remove(uriStr) else selectedUris.add(uriStr)
                                    } else {
                                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.78f)
                                        onSelectPhoto(Uri.parse(photo.contentUri), photo.dateTakenMillis)
                                    }
                                },
                            )
                        }
                    }
                }

                // 底部物理拖拽收起/展开拉手
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .pointerInput(screenHeightPx) {
                            var lastVelocityY = 0f
                            detectVerticalDragGestures(
                                onVerticalDrag = { _, dragAmount ->
                                    lastVelocityY = dragAmount * 60f
                                    val next = (sheetFractionAnim.value + dragAmount / screenHeightPx)
                                        .coerceIn(0f, ContactSheetDrawerPhysics.FULL_SHEET_FRACTION)
                                    scope.launch { sheetFractionAnim.snapTo(next) }
                                },
                                onDragEnd = {
                                    val target = ContactSheetDrawerPhysics.resolveSnapFraction(
                                        currentFraction = sheetFractionAnim.value,
                                        velocityYPxPerSec = lastVelocityY,
                                    )
                                    if (target <= 0.01f) {
                                        onDismiss()
                                    } else {
                                        scope.launch {
                                            sheetFractionAnim.animateTo(
                                                targetValue = target,
                                                animationSpec = ContactSheetDrawerPhysics.DrawerSpring,
                                            )
                                        }
                                    }
                                },
                            )
                        }
                        .semantics {
                            contentDescription = "拖动调节灯箱高度或收起"
                            role = Role.Button
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF4F473E).copy(alpha = 0.36f)),
                    )
                }
            }
        }
    }
}

@Composable
private fun LightboxPhotoTile(
    photo: LocalAlbumPhoto,
    isImported: Boolean,
    isMultiSelectMode: Boolean,
    isChecked: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(6.dp)
    val request = remember(photo.contentUri) {
        ImageRequest.Builder(context)
            .data(photo.contentUri)
            .size(320)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = Modifier
            .aspectRatio(0.82f)
            .clip(shape)
            .background(Color(0xFFE7E0D4))
            .then(
                if (isChecked) {
                    Modifier.border(2.5.dp, Color(0xFFEB4A2E), shape)
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        if (isMultiSelectMode) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (isChecked) Color(0xFFEB4A2E) else Color(0x8824201C))
                    .border(1.2.dp, Color.White, CircleShape),
            ) {
                if (isChecked) {
                    Text(
                        text = "✓",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        } else if (isImported) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC2B2723)),
            ) {
                Text(
                    text = "✓",
                    color = Color(0xFFF8F3EA),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
