package com.lifecamera.app.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.data.LocalAlbumRepository
import com.lifecamera.app.ui.album.DarkroomMediaAccessState
import com.lifecamera.app.ui.album.DarkroomPermissionContract
import com.lifecamera.app.ui.darkroom.BatchImportProgress
import com.lifecamera.app.ui.darkroom.DarkroomBatchImportContract
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.launch

/**
 * 嵌入在 `Pico Cam` 朱红半屏机身内的「相册」页面（左右滑切换 `相机 ↔ 相册`）：
 * - 复用 `LocalAlbumRepository` 与系统照片选择器，视觉与 Pico 光学黑取景框保持一致的深底与朱红点缀；
 * - 支持单选/多选批量导入（最多 `DarkroomBatchImportContract.MAX_BATCH_SELECTION` 张）；
 * - 导入完成后自动回调关闭 `Pico Cam` 回到首页 3D 明信片架并触发原地显影。
 */
@Composable
internal fun PicoEmbeddedAlbumPage(
    importedSourceUris: Set<String>,
    tactile: TactileEngine,
    batchImportProgress: BatchImportProgress?,
    onSelectPhoto: (uri: Uri, dateTakenMillis: Long) -> Unit,
    onBatchImportPhotos: (List<LocalAlbumPhoto>) -> Unit,
    onCancelBatchImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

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
    val selectedUris = remember { mutableStateListOf<String>() }

    suspend fun reloadPhotos() {
        isLoading = true
        try {
            photos = LocalAlbumRepository.loadPhotosPage(context, offset = 0, limit = 180)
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
        contract = ActivityResultContracts.PickMultipleVisualMedia(
            maxItems = DarkroomBatchImportContract.MAX_BATCH_SELECTION,
        ),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        tactile.haptic(HapticCue.CLICK)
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
            onBatchImportPhotos(batch)
        }
    }

    LaunchedEffect(accessState) {
        if (accessState != DarkroomMediaAccessState.DENIED) {
            reloadPhotos()
        }
    }

    val isBatchRunning = batchImportProgress?.isRunning == true
    val frameShape = RoundedCornerShape(20.dp)

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. 光学深黑内嵌网格窗（与左侧相机取景框圆角与质感一脉相承）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(frameShape)
                .background(Color(0xFF141110))
                .border(
                    width = 1.dp,
                    color = Color(0xFF3E0804).copy(alpha = 0.72f),
                    shape = frameShape,
                ),
        ) {
            when {
                accessState == DarkroomMediaAccessState.DENIED -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                    ) {
                        Text(
                            text = "需要相册权限",
                            color = Color(0xFFF5EFE6),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "授权后可直接在这里挑选照片放上明信片架",
                            color = Color(0xFFCBBFB0).copy(alpha = 0.80f),
                            fontSize = 11.5.sp,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(0xFFF5EFE6))
                                    .clickable {
                                        tactile.haptic(HapticCue.CLICK)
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
                                    }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = "允许访问",
                                    color = Color(0xFF1D1714),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(0xFF2B2421))
                                    .clickable {
                                        tactile.haptic(HapticCue.CLICK)
                                        systemPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = "系统相册",
                                    color = Color(0xFFF5EFE6),
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }
                isLoading && photos.isEmpty() -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Text(
                            text = "加载相册中…",
                            color = Color(0xFFCBBFB0).copy(alpha = 0.78f),
                            fontSize = 12.sp,
                        )
                    }
                }
                photos.isEmpty() -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Text(
                            text = "相册里还没有照片",
                            color = Color(0xFFCBBFB0).copy(alpha = 0.78f),
                            fontSize = 12.sp,
                        )
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(
                            items = photos,
                            key = { it.contentUri },
                        ) { photo ->
                            val selectedIndex = selectedUris.indexOf(photo.contentUri)
                            val isSelected = selectedIndex >= 0
                            val isImported = photo.contentUri in importedSourceUris
                            val thumbReq = remember(photo.contentUri) {
                                ImageRequest.Builder(context)
                                    .data(photo.contentUri)
                                    .size(256)
                                    .precision(Precision.INEXACT)
                                    .crossfade(false)
                                    .build()
                            }
                            val tileShape = RoundedCornerShape(8.dp)

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(tileShape)
                                    .background(Color(0xFF241E1C))
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(
                                                width = 2.dp,
                                                color = Color(0xFFFFEDE4),
                                                shape = tileShape,
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = if (isSelected) {
                                            "已选中第 ${selectedIndex + 1} 张照片"
                                        } else {
                                            "选择照片"
                                        }
                                    }
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        enabled = !isBatchRunning,
                                        onClick = {
                                            tactile.haptic(HapticCue.TICK)
                                            if (isSelected) {
                                                selectedUris.remove(photo.contentUri)
                                            } else if (selectedUris.size < DarkroomBatchImportContract.MAX_BATCH_SELECTION) {
                                                selectedUris.add(photo.contentUri)
                                            }
                                        },
                                    ),
                            ) {
                                AsyncImage(
                                    model = thumbReq,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.22f)),
                                    )
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(5.dp)
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFD9381E)),
                                    ) {
                                        Text(
                                            text = "${selectedIndex + 1}",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontFamily = LifeFonts.TechMono,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                } else if (isImported) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(5.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xB8181412))
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    ) {
                                        Text(
                                            text = "已添加",
                                            color = Color(0xFFEDE4D5),
                                            fontSize = 8.5.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. 底部克制操作栏（系统相册入口 + 导入确认按钮）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(17.dp))
                    .background(Color(0xFF7D160C).copy(alpha = 0.72f))
                    .clickable(enabled = !isBatchRunning) {
                        tactile.haptic(HapticCue.CLICK)
                        systemPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    }
                    .padding(horizontal = 14.dp),
            ) {
                Text(
                    text = if (accessState == DarkroomMediaAccessState.PARTIAL_SELECTED) "管理照片" else "系统相册",
                    color = Color(0xFFFFEFE6),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            val activeBatchProgress = batchImportProgress
            if (activeBatchProgress != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "导入中 ${activeBatchProgress.completedCount}/${activeBatchProgress.totalCount}",
                        color = Color(0xFFFFEFE6),
                        fontSize = 12.sp,
                        fontFamily = LifeFonts.TechMono,
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(17.dp))
                            .background(Color(0xFF5A0E07))
                            .clickable { onCancelBatchImport() }
                            .padding(horizontal = 14.dp),
                    ) {
                        Text(
                            text = "取消",
                            color = Color(0xFFFFEFE6),
                            fontSize = 12.sp,
                        )
                    }
                }
            } else {
                val count = selectedUris.size
                val canImport = count > 0
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            if (canImport) Color(0xFFFFF4EC) else Color(0xFF7D160C).copy(alpha = 0.48f),
                        )
                        .clickable(enabled = canImport) {
                            tactile.haptic(HapticCue.CLICK)
                            val selectedPhotos = selectedUris.mapNotNull { uri ->
                                photos.firstOrNull { it.contentUri == uri }
                            }
                            if (selectedPhotos.size == 1) {
                                val single = selectedPhotos.first()
                                selectedUris.clear()
                                onSelectPhoto(Uri.parse(single.contentUri), single.dateTakenMillis)
                            } else if (selectedPhotos.size > 1) {
                                selectedUris.clear()
                                onBatchImportPhotos(selectedPhotos)
                            }
                        }
                        .padding(horizontal = 18.dp),
                ) {
                    Text(
                        text = if (canImport) "导入 ($count)" else "选择照片",
                        color = if (canImport) Color(0xFF231613) else Color(0xFFFFD8C8).copy(alpha = 0.72f),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
