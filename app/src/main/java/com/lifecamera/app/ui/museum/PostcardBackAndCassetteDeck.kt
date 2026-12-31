package com.lifecamera.app.ui.museum

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.R
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.shaders.PbrGyroOpticsShader
import com.lifecamera.app.shaders.pbrGyroOpticsOverlay
import com.lifecamera.app.ui.detail.CassetteDeckPhase
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.LifeFonts
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * 1:1 复刻 `fomz_08_photo_back_letter.jpg` 屏幕最底部 5 枚圆角相纸/相框风格：
 * 1. [FILM_STRIP]：经典黑色胶片边；
 * 2. [POLAROID]：经典拍立得白框（与既有 `CREAM_OAK` 兼容）；
 * 3. [BLUSH_DREAM]：梦幻腮红粉渐层信纸；
 * 4. [POSTCARD]：复古韩系邮戳明信片；
 * 5. [MAGAZINE_STORY]：极简杂志 `story` 白卡。
 */
enum class FomzCardStyle(
    val storageKey: String,
    val displayName: String,
    val filmImprintName: String,
    @DrawableRes val thumbnailRes: Int,
    val mappedMatTheme: ExhibitMatTheme,
    val backPaperColor: Color,
) {
    FILM_STRIP(
        storageKey = "FOMZ_FILM_STRIP",
        displayName = "经典黑色胶片边",
        filmImprintName = "XIANGSU 400",
        thumbnailRes = R.drawable.pbr_fomz_style_1_film,
        mappedMatTheme = ExhibitMatTheme.PURE_MINIMAL,
        backPaperColor = Color(0xFFFFFFFF),
    ),
    POLAROID(
        storageKey = MemoryRecord.MAT_THEME_CREAM_OAK,
        displayName = "经典拍立得白框",
        filmImprintName = "XIANGSU",
        thumbnailRes = R.drawable.pbr_fomz_style_2_polaroid,
        mappedMatTheme = ExhibitMatTheme.CREAM_OAK,
        backPaperColor = Color(0xFFFFFFFF),
    ),
    BLUSH_DREAM(
        storageKey = "FOMZ_BLUSH_DREAM",
        displayName = "梦幻腮红粉信纸",
        filmImprintName = "BLUSH DREAM",
        thumbnailRes = R.drawable.pbr_fomz_style_3_blush,
        mappedMatTheme = ExhibitMatTheme.MINT_SALT,
        backPaperColor = Color(0xFFFFF8FA),
    ),
    POSTCARD(
        storageKey = "FOMZ_POSTCARD",
        displayName = "复古邮戳明信片",
        filmImprintName = "POSTCARD",
        thumbnailRes = R.drawable.pbr_fomz_style_4_postcard,
        mappedMatTheme = ExhibitMatTheme.CREAM_OAK,
        backPaperColor = Color(0xFFFFFDF8),
    ),
    MAGAZINE_STORY(
        storageKey = "FOMZ_MAGAZINE_STORY",
        displayName = "极简杂志白卡",
        filmImprintName = "STORY",
        thumbnailRes = R.drawable.pbr_fomz_style_5_story,
        mappedMatTheme = ExhibitMatTheme.PURE_MINIMAL,
        backPaperColor = Color(0xFFFAFBFD),
    );

    fun next(): FomzCardStyle {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun resolveForRecord(record: MemoryRecord): FomzCardStyle {
            val key = record.matTheme.trim()
            entries.firstOrNull { it.storageKey == key }?.let { return it }
            return when (key) {
                MemoryRecord.MAT_THEME_PURE_MINIMAL -> FILM_STRIP
                MemoryRecord.MAT_THEME_MINT_SALT -> BLUSH_DREAM
                else -> POLAROID
            }
        }
    }
}

/**
 * 详情页背面写信卡片日期与胶片暗印格式化契约（纯 Kotlin，供 JVM 单元测试校验）。
 */
object FomzLetterDetailContract {
    /** 金黄纤细图标与文字主色（1:1 对标 `fomz_08_photo_back_letter.jpg`）。 */
    val GOLD_ACCENT: Color = Color(0xFFD4A843)
    val GOLD_ACCENT_DEEP: Color = Color(0xFFC9A03C)
    val LETTER_INK: Color = Color(0xFF3E3E40)
    val IMPRINT_GRAY: Color = Color(0xFFA0A0A4)
    const val CARD_TILT_DEG: Float = 4.2f

    fun formatLetterDate(timestampMillis: Long): String {
        val safeMillis = if (timestampMillis > 0L) timestampMillis else 0L
        val fmt = SimpleDateFormat("yyyy/MM/dd", Locale.US)
        return "DATE: ${fmt.format(Date(safeMillis))}"
    }

    fun formatLetterFilm(style: FomzCardStyle): String = "FILM: ${style.filmImprintName}"
}

/**
 * 1:1 复刻 `docs/copied-reference/04-detail-and-voice/fomz_08_photo_back_letter.jpg` 背面写信卡片：
 * - **双层微倾叠影结构**：后层为微微左偏露出的原照片温暖边角，前层为微倾 `4.2°` 的 `18.dp` 圆角纯白/风格信笺卡；
 * - **卡内金黄顶栏**：左上 `< 像诉` + 小相机（点击返回画册网格），右上分享 `↗` + 更多 `•••`（收纳保存相册、涂鸦手账、删除照片）；
 * - **卡内正文区**：极度干净纯粹的无横线纯白信纸留白，中文衬线体手记正文，点击即原地编辑；
 * - **卡内右下等宽暗印**：`DATE: YYYY/MM/DD` 与 `FILM: <NAME>`；
 * - **可展开/收起迷你 TP-7 / MD Vinyl 留声微件**：有录音且收起时仅展示精致小巧的黑胶时长胶囊，不挤占纯净信纸空间；
 * - **卡内底部 4 枚金黄线性图标**：留声/语音、翻回正面相机、切换相纸风格、聚焦编辑文字。
 */
@Composable
internal fun FomzLetterBackCard(
    record: MemoryRecord,
    cardStyle: FomzCardStyle,
    storyDraft: String,
    isStorySaving: Boolean,
    onStoryChanged: (String) -> Unit,
    cassettePhase: CassetteDeckPhase,
    reelAngleDeg: Float,
    platterAngularVelocity: Float,
    vuBars: List<Float>,
    elapsedMs: Long,
    totalDurationMs: Long,
    hasVoiceMemo: Boolean,
    onToggleRecord: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onReRecordOrDeleteVoice: () -> Unit,
    onScrubPlaybackDeltaMs: (Long) -> Unit,
    renderTier: CraftRenderTier,
    onBackToGrid: () -> Unit,
    onFlipToFront: () -> Unit,
    onCycleCardStyle: () -> Unit,
    onOpenJournalDoodle: () -> Unit,
    onSaveToGallery: () -> Unit,
    onSharePhoto: () -> Unit,
    onDeleteExhibit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focusRequester = remember { FocusRequester() }
    var isVoiceExpanded by remember(record.id) { mutableStateOf(false) }
    var isMoreMenuOpen by remember(record.id) { mutableStateOf(false) }

    val dateImprint = remember(record.timestampMillis) {
        FomzLetterDetailContract.formatLetterDate(record.timestampMillis)
    }
    val filmImprint = remember(cardStyle) {
        FomzLetterDetailContract.formatLetterFilm(cardStyle)
    }

    val goldTint = FomzLetterDetailContract.GOLD_ACCENT
    val cardShape = RoundedCornerShape(18.dp)
    val photoBackShape = RoundedCornerShape(14.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(0.76f),
    ) {
        // 后层：正后方微微左偏露出原照片温暖边角（1:1 复刻“照片在后、白卡翻在前”的实体层叠感）
        Box(
            modifier = Modifier
                .fillMaxWidth(0.78f)
                .fillMaxHeight(0.84f)
                .align(Alignment.CenterStart)
                .offset(x = 6.dp, y = 10.dp)
                .zIndex(0f)
                .shadow(
                    elevation = 14.dp,
                    shape = photoBackShape,
                    ambientColor = Color.Black.copy(alpha = 0.55f),
                    spotColor = Color.Black.copy(alpha = 0.65f),
                )
                .clip(photoBackShape)
                .background(Color(0xFF262320)),
        ) {
            if (record.photoPath.isNotBlank()) {
                val request = remember(record.photoPath) {
                    ImageRequest.Builder(context)
                        .data(File(record.photoPath))
                        .size(720)
                        .precision(Precision.INEXACT)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // 极轻微暗角压暗，确保白卡边缘高反差浮起
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.14f)),
            )
        }

        // 前层：有机微倾 4.2° 的纯白圆角信笺卡片
        Box(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .fillMaxHeight(0.92f)
                .align(Alignment.CenterEnd)
                .offset(x = (-4).dp, y = (-4).dp)
                .zIndex(1f)
                .graphicsLayer {
                    rotationZ = FomzLetterDetailContract.CARD_TILT_DEG
                    clip = false
                }
                .shadow(
                    elevation = 20.dp,
                    shape = cardShape,
                    ambientColor = Color.Black.copy(alpha = 0.45f),
                    spotColor = Color.Black.copy(alpha = 0.58f),
                )
                .clip(cardShape)
                .background(cardStyle.backPaperColor),
        ) {
            // 风格化微妙纸面氛围（腮红粉渐层 / 复古邮戳 / 极简杂志 story 水印）
            FomzLetterPaperAtmosphere(cardStyle = cardStyle)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                // 1. 卡内金黄顶栏：左上 < 像诉 + 小相机，右上分享 + 更多菜单
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = onBackToGrid,
                            )
                            .padding(vertical = 4.dp, horizontal = 2.dp)
                            .semantics { contentDescription = "返回画册首页" },
                    ) {
                        Icon(
                            imageVector = MuseumVectorIcons.Back,
                            contentDescription = null,
                            tint = goldTint,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "像诉",
                            color = goldTint,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.04.em,
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = MuseumVectorIcons.MiniCamera,
                            contentDescription = null,
                            tint = goldTint,
                            modifier = Modifier.size(15.dp),
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .semantics { contentDescription = "分享明信片" }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = onSharePhoto,
                                ),
                        ) {
                            Icon(
                                imageVector = MuseumVectorIcons.Share,
                                contentDescription = null,
                                tint = goldTint,
                                modifier = Modifier.size(19.dp),
                            )
                        }

                        Box {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(30.dp)
                                    .semantics { contentDescription = "更多操作菜单" }
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button,
                                        onClick = { isMoreMenuOpen = true },
                                    ),
                            ) {
                                Icon(
                                    imageVector = MuseumVectorIcons.MoreCircle,
                                    contentDescription = null,
                                    tint = goldTint,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            DropdownMenu(
                                expanded = isMoreMenuOpen,
                                onDismissRequest = { isMoreMenuOpen = false },
                                modifier = Modifier.background(Color(0xFF222224)),
                            ) {
                                DropdownMenuItem(
                                    text = { Text("保存到系统相册", color = Color(0xFFF4F1EA), fontSize = 13.5.sp) },
                                    onClick = {
                                        isMoreMenuOpen = false
                                        onSaveToGallery()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("手账涂鸦", color = Color(0xFFF4F1EA), fontSize = 13.5.sp) },
                                    onClick = {
                                        isMoreMenuOpen = false
                                        onOpenJournalDoodle()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("删除照片", color = Color(0xFFE07A68), fontSize = 13.5.sp) },
                                    onClick = {
                                        isMoreMenuOpen = false
                                        onDeleteExhibit()
                                    },
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 2. 卡内纯净无横线手记正文区（优雅中文衬线体，宽松行高）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                ) {
                    BasicTextField(
                        value = storyDraft,
                        onValueChange = onStoryChanged,
                        textStyle = TextStyle(
                            color = FomzLetterDetailContract.LETTER_INK,
                            fontSize = 15.5.sp,
                            fontFamily = LifeFonts.DisplaySerif,
                            lineHeight = 26.sp,
                            letterSpacing = 0.02.em,
                        ),
                        cursorBrush = SolidColor(FomzLetterDetailContract.GOLD_ACCENT_DEEP),
                        modifier = Modifier
                            .fillMaxSize()
                            .focusRequester(focusRequester),
                        decorationBox = { innerTextField ->
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (storyDraft.isEmpty()) {
                                    Text(
                                        text = "写下此刻的光线、声音或心情…",
                                        color = FomzLetterDetailContract.IMPRINT_GRAY.copy(alpha = 0.78f),
                                        fontSize = 15.sp,
                                        fontFamily = LifeFonts.DisplaySerif,
                                        lineHeight = 26.sp,
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )

                    if (isStorySaving) {
                        Text(
                            text = "已保存",
                            color = FomzLetterDetailContract.IMPRINT_GRAY,
                            fontSize = 10.sp,
                            fontFamily = LifeFonts.TechMono,
                            modifier = Modifier.align(Alignment.TopEnd),
                        )
                    }
                }

                // 3. 可展开/收起的极简迷你 TP-7 / MD Vinyl 留声微件（不挤占纯净信纸空间）
                if (isVoiceExpanded) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Tp7EmbeddedVoiceRecorder(
                        phase = cassettePhase,
                        platterAngleDeg = reelAngleDeg,
                        platterAngularVelocity = platterAngularVelocity,
                        vuBars = vuBars,
                        elapsedMs = elapsedMs,
                        totalDurationMs = totalDurationMs,
                        hasVoiceMemo = hasVoiceMemo,
                        enableGyroOptics = renderTier != CraftRenderTier.THERMAL_GUARD,
                        onToggleRecord = onToggleRecord,
                        onTogglePlayPause = onTogglePlayPause,
                        onStopOrDelete = onReRecordOrDeleteVoice,
                        onScrubDeltaMs = onScrubPlaybackDeltaMs,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                    )
                } else if (hasVoiceMemo || cassettePhase == CassetteDeckPhase.RECORDING) {
                    // 收起态且已有录音时，呈现精致小巧的黑胶声波时长胶囊
                    val isPlaying = cassettePhase == CassetteDeckPhase.PLAYING
                    val isRecording = cassettePhase == CassetteDeckPhase.RECORDING
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFFF6F2E8))
                            .border(0.8.dp, goldTint.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = onTogglePlayPause,
                            )
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                    ) {
                        Icon(
                            imageVector = MuseumVectorIcons.MiniVinyl,
                            contentDescription = null,
                            tint = if (isRecording) Color(0xFFDF442E) else FomzLetterDetailContract.GOLD_ACCENT_DEEP,
                            modifier = Modifier
                                .size(15.dp)
                                .graphicsLayer { rotationZ = reelAngleDeg },
                        )
                        Text(
                            text = when {
                                isRecording -> "REC ${formatTp7Time(elapsedMs)}"
                                isPlaying -> "PLAY ${formatTp7Time(elapsedMs)}"
                                else -> "留声 ${formatTp7Time(totalDurationMs)}"
                            },
                            color = Color(0xFF5A5247),
                            fontSize = 10.5.sp,
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 4. 卡内右下角等宽暗印时间戳：DATE + FILM
                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 4.dp),
                ) {
                    Text(
                        text = dateImprint,
                        color = FomzLetterDetailContract.IMPRINT_GRAY,
                        fontSize = 10.5.sp,
                        fontFamily = LifeFonts.TechMono,
                        letterSpacing = 0.06.em,
                        textAlign = TextAlign.End,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = filmImprint,
                        color = FomzLetterDetailContract.IMPRINT_GRAY,
                        fontSize = 10.5.sp,
                        fontFamily = LifeFonts.TechMono,
                        letterSpacing = 0.06.em,
                        textAlign = TextAlign.End,
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 5. 卡内底部 4 枚金黄纤细线性工具栏图标（1:1 对齐 fomz_08_photo_back_letter.jpg）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 1. 留声/语音条图标（展开/收起迷你 TP-7 留声微件）
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .semantics {
                                contentDescription = if (isVoiceExpanded) "收起留声录音微件" else "展开留声录音微件"
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = { isVoiceExpanded = !isVoiceExpanded },
                            ),
                    ) {
                        Icon(
                            imageVector = MuseumVectorIcons.VoiceBars,
                            contentDescription = null,
                            tint = if (isVoiceExpanded) FomzLetterDetailContract.GOLD_ACCENT_DEEP else goldTint,
                            modifier = Modifier.size(21.dp),
                        )
                        if (hasVoiceMemo && !isVoiceExpanded) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = (-3).dp, y = 4.dp)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFDF442E)),
                            )
                        }
                    }

                    // 2. 翻回正面/相机图标（3D 翻回照片正面）
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .semantics { contentDescription = "翻回照片正面" }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = onFlipToFront,
                            ),
                    ) {
                        Icon(
                            imageVector = MuseumVectorIcons.MiniCamera,
                            contentDescription = null,
                            tint = goldTint,
                            modifier = Modifier.size(21.dp),
                        )
                    }

                    // 3. 相纸/主题风格图标（循环切换 5 种相纸风格）
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .semantics { contentDescription = "切换相纸与相框风格" }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = onCycleCardStyle,
                            ),
                    ) {
                        Icon(
                            imageVector = MuseumVectorIcons.StyleCompass,
                            contentDescription = null,
                            tint = goldTint,
                            modifier = Modifier.size(21.dp),
                        )
                    }

                    // 4. 编辑文字图标（聚焦输入法原地写信）
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .semantics { contentDescription = "编辑背面手记文字" }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = { focusRequester.requestFocus() },
                            ),
                    ) {
                        Icon(
                            imageVector = MuseumVectorIcons.EditSquare,
                            contentDescription = null,
                            tint = goldTint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 背面信笺纸品微妙氛围装饰（纯 Compose 零 Canvas，不添加生硬横线）：
 * - [FomzCardStyle.BLUSH_DREAM]：极轻柔腮红粉中央氛围晕染；
 * - [FomzCardStyle.POSTCARD]：极淡复古邮编框印记；
 * - [FomzCardStyle.MAGAZINE_STORY]：右侧极淡竖排 `story` 杂志水印。
 */
@Composable
private fun FomzLetterPaperAtmosphere(cardStyle: FomzCardStyle) {
    when (cardStyle) {
        FomzCardStyle.BLUSH_DREAM -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            0.0f to Color(0xFFFFB7C8).copy(alpha = 0.28f),
                            0.62f to Color(0xFFFFDDE6).copy(alpha = 0.12f),
                            1.0f to Color.Transparent,
                        ),
                    ),
            )
        }
        FomzCardStyle.POSTCARD -> {
            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 50.dp, end = 20.dp),
                ) {
                    repeat(5) {
                        Box(
                            modifier = Modifier
                                .size(width = 9.dp, height = 11.dp)
                                .border(0.7.dp, Color(0xFFC8BFB2).copy(alpha = 0.48f)),
                        )
                    }
                }
            }
        }
        FomzCardStyle.MAGAZINE_STORY -> {
            Box(modifier = Modifier.fillMaxSize()) {
                Text(
                    text = "story",
                    color = Color(0xFFD5DAE3).copy(alpha = 0.42f),
                    fontSize = 36.sp,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Light,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 6.dp)
                        .graphicsLayer { rotationZ = 90f },
                )
            }
        }
        else -> Unit
    }
}

/**
 * Teenage Engineering TP-7 阳极氧化铝微型留声机（100% 离线 3D PBR 烘焙资产，零 Canvas）：
 * - 机身底板：`pbr_tp7_chassis.webp`
 * - 左侧旋转车削铝转盘：`pbr_tp7_platter.webp`（支持单指圆周拖动搓盘快进/倒带 + 实时拉丝金属高光）
 * - 右上齐平蓝宝石 OLED 窗：等宽数字计时、状态标与 Box LED 点阵电平条
 * - 右下三枚独立物理铝键：`pbr_tp7_key_{rec,play,stop}_{up,down}.webp`
 */
@Composable
internal fun Tp7EmbeddedVoiceRecorder(
    phase: CassetteDeckPhase,
    platterAngleDeg: Float,
    vuBars: List<Float>,
    elapsedMs: Long,
    totalDurationMs: Long,
    hasVoiceMemo: Boolean,
    enableGyroOptics: Boolean,
    onToggleRecord: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStopOrDelete: () -> Unit,
    onScrubDeltaMs: (Long) -> Unit,
    modifier: Modifier = Modifier,
    platterAngularVelocity: Float = 0f,
) {
    val isRecording = phase == CassetteDeckPhase.RECORDING
    val isPlaying = phase == CassetteDeckPhase.PLAYING

    BoxWithConstraints(
        modifier = modifier.aspectRatio(PbrAssetLayoutSpec.TP7_ASPECT_RATIO),
    ) {
        val chassisW = maxWidth
        val chassisH = maxHeight

        // 1. TP-7 CNC 喷砂阳极氧化铝机身
        Image(
            painter = painterResource(id = R.drawable.pbr_tp7_chassis),
            contentDescription = "TP-7 语音留声机",
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )

        // 2. 左侧旋转同心车削转盘（支持圆周手指搓盘快进/倒带）
        val platterDiameter = chassisH * PbrAssetLayoutSpec.TP7_PLATTER_DIAMETER_HEIGHT_FRAC
        val platterLeft = chassisW * PbrAssetLayoutSpec.TP7_PLATTER_CENTER_X - platterDiameter * 0.5f
        val platterTop = chassisH * PbrAssetLayoutSpec.TP7_PLATTER_CENTER_Y - platterDiameter * 0.5f
        var lastScrubAngle by remember { mutableFloatStateOf(Float.NaN) }

        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = platterLeft, y = platterTop)
                .size(platterDiameter)
                .pointerInput(hasVoiceMemo, totalDurationMs) {
                    if (!hasVoiceMemo || totalDurationMs <= 0L) return@pointerInput
                    detectDragGestures(
                        onDragStart = { start ->
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            lastScrubAngle = atan2(start.y - cy, start.x - cx)
                        },
                        onDragEnd = { lastScrubAngle = Float.NaN },
                        onDragCancel = { lastScrubAngle = Float.NaN },
                        onDrag = { change, _ ->
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            val currentAngle = atan2(change.position.y - cy, change.position.x - cx)
                            if (!lastScrubAngle.isNaN()) {
                                var deltaRad = currentAngle - lastScrubAngle
                                if (deltaRad > PI) deltaRad -= (2.0 * PI).toFloat()
                                if (deltaRad < -PI) deltaRad += (2.0 * PI).toFloat()
                                // 每旋转 360° 对应 6 秒快进/倒带
                                val deltaMs = ((deltaRad / (2.0 * PI)) * 6000.0).toLong()
                                if (deltaMs != 0L) {
                                    change.consume()
                                    onScrubDeltaMs(deltaMs)
                                }
                            }
                            lastScrubAngle = currentAngle
                        },
                    )
                },
        ) {
            Image(
                painter = painterResource(id = R.drawable.pbr_tp7_platter),
                contentDescription = "留声机旋转转盘，可单指拖动快进或倒带",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = platterAngleDeg },
            )
            if (enableGyroOptics) {
                val speedFactor = (platterAngularVelocity / 200f).coerceIn(0f, 1f)
                val angleRad = platterAngleDeg * (PI.toFloat() / 180f)
                val wobbleAmp = 0.04f + 0.22f * speedFactor
                val eccentricX = 0.14f + sin(angleRad) * wobbleAmp
                val eccentricY = -0.10f + cos(angleRad) * (wobbleAmp * 0.78f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .pbrGyroOpticsOverlay(
                            mode = PbrGyroOpticsShader.MODE_TP7_ANISOTROPIC,
                            tiltX = eccentricX,
                            tiltY = eccentricY,
                        ),
                )
            }
        }

        // 2B. MD Vinyl 独立分层 3D 唱臂
        val isArmEngaged = isRecording || isPlaying
        val tonearmAngleAnim = remember { Animatable(if (isArmEngaged) 21f else -4f) }
        val tonearmLiftAnim = remember { Animatable(0f) }
        LaunchedEffect(isArmEngaged) {
            val targetAngle = if (isArmEngaged) 21f else -4f
            if (kotlin.math.abs(tonearmAngleAnim.value - targetAngle) < 0.2f) {
                tonearmLiftAnim.snapTo(0f)
                return@LaunchedEffect
            }
            if (isArmEngaged) {
                tonearmLiftAnim.animateTo(1f, tween(120, easing = FastOutSlowInEasing))
                tonearmAngleAnim.animateTo(targetAngle, spring(dampingRatio = 0.78f, stiffness = 240f))
                tonearmLiftAnim.animateTo(0f, tween(160, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
            } else {
                tonearmLiftAnim.animateTo(1f, tween(140, easing = FastOutSlowInEasing))
                tonearmAngleAnim.animateTo(targetAngle, tween(280, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
                tonearmLiftAnim.animateTo(0f, tween(140, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
            }
        }
        val armW = chassisW * PbrAssetLayoutSpec.MDVINYL_TONEARM_WIDTH_FRAC
        val armH = chassisH * PbrAssetLayoutSpec.MDVINYL_TONEARM_HEIGHT_FRAC
        val armLeft = chassisW * PbrAssetLayoutSpec.MDVINYL_TONEARM_PIVOT_X - armW * 0.5f
        val armTop = chassisH * PbrAssetLayoutSpec.MDVINYL_TONEARM_PIVOT_Y - armH * PbrAssetLayoutSpec.MDVINYL_TONEARM_ORIGIN_Y
        Image(
            painter = painterResource(id = R.drawable.pbr_mdvinyl_tonearm),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = armLeft, y = armTop)
                .size(width = armW, height = armH)
                .graphicsLayer {
                    val lift = tonearmLiftAnim.value
                    val liftScale = 1f + 0.045f * lift
                    transformOrigin = TransformOrigin(0.5f, PbrAssetLayoutSpec.MDVINYL_TONEARM_ORIGIN_Y)
                    rotationZ = tonearmAngleAnim.value
                    scaleX = liftScale
                    scaleY = liftScale
                    translationY = -2.5.dp.toPx() * lift
                },
        )

        // 3. 右上亮色微凹极简等宽时间读数与微电平条
        val oledRect = PbrAssetLayoutSpec.TP7_OLED_WINDOW
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = chassisW * oledRect.left, y = chassisH * oledRect.top)
                .size(
                    width = chassisW * oledRect.widthFraction,
                    height = chassisH * oledRect.heightFraction,
                )
                .padding(horizontal = 8.dp, vertical = 5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isRecording -> Color(0xFFDF442E)
                                    isPlaying -> Color(0xFF2E9E66)
                                    hasVoiceMemo -> Color(0xFF6B6258)
                                    else -> Color(0xFFB5ACA0)
                                },
                            ),
                    )
                    Text(
                        text = when {
                            isRecording -> "REC"
                            isPlaying -> "PLAY"
                            hasVoiceMemo -> "VINYL"
                            else -> "READY"
                        },
                        color = Color(0xFF5A5147),
                        fontSize = 8.sp,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = formatTp7Time(if (isRecording || isPlaying) elapsedMs else totalDurationMs),
                    color = Color(0xFF2B2620),
                    fontSize = 10.sp,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            val barCount = 12
            val peakHolds = remember { mutableStateListOf<Float>().apply { repeat(barCount) { add(0.12f) } } }
            LaunchedEffect(vuBars, isRecording, isPlaying, hasVoiceMemo) {
                for (i in 0 until barCount) {
                    val sample = vuBars.getOrNull(i % vuBars.size.coerceAtLeast(1)) ?: 0.12f
                    val target = when {
                        isRecording || isPlaying -> sample.coerceIn(0.16f, 1f)
                        hasVoiceMemo -> 0.20f
                        else -> 0.10f
                    }
                    val currentPeak = peakHolds[i]
                    peakHolds[i] = if (target >= currentPeak) target else (currentPeak - 0.032f).coerceAtLeast(target)
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                for (i in 0 until barCount) {
                    val sample = vuBars.getOrNull(i % vuBars.size.coerceAtLeast(1)) ?: 0.12f
                    val activeLevel = if (isRecording || isPlaying) {
                        sample.coerceIn(0.16f, 1f)
                    } else if (hasVoiceMemo) {
                        0.20f
                    } else {
                        0.10f
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .fillMaxHeight(activeLevel)
                                .clip(RoundedCornerShape(1.dp))
                                .background(
                                    when {
                                        isRecording -> Color(0xFFDF442E)
                                        isPlaying -> Color(0xFF3E3830)
                                        else -> Color(0xFFC8BFB2)
                                    },
                                ),
                        )
                    }
                }
            }
        }

        // 4. 右下三颗独立 3D PBR 铝制机械键帽（REC / PLAY / STOP）
        val keysRect = PbrAssetLayoutSpec.TP7_KEYS_ROW
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = chassisW * keysRect.left, y = chassisH * keysRect.top)
                .size(
                    width = chassisW * keysRect.widthFraction,
                    height = chassisH * keysRect.heightFraction,
                ),
        ) {
            Tp7PbrHardwareKey(
                upDrawableRes = R.drawable.pbr_tp7_key_rec_up,
                downDrawableRes = R.drawable.pbr_tp7_key_rec_down,
                isLatched = isRecording,
                latchGlowColor = Color(0xFFDF442E),
                contentDescription = if (isRecording) "停止录音" else "开始录音",
                onClick = onToggleRecord,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            Tp7PbrHardwareKey(
                upDrawableRes = R.drawable.pbr_tp7_key_play_up,
                downDrawableRes = R.drawable.pbr_tp7_key_play_down,
                isLatched = isPlaying,
                latchGlowColor = Color(0xFFD99646),
                contentDescription = if (isPlaying) "暂停播放留声" else "播放留声",
                onClick = onTogglePlayPause,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            Tp7PbrHardwareKey(
                upDrawableRes = R.drawable.pbr_tp7_key_stop_up,
                downDrawableRes = R.drawable.pbr_tp7_key_stop_down,
                isLatched = false,
                latchGlowColor = Color.Transparent,
                contentDescription = if (hasVoiceMemo) "重置或重录留声" else "停止",
                onClick = onStopOrDelete,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun Tp7PbrHardwareKey(
    @DrawableRes upDrawableRes: Int,
    @DrawableRes downDrawableRes: Int,
    isLatched: Boolean,
    latchGlowColor: Color,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressedOrLatched = isPressed || isLatched
    val scale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.955f
            isLatched -> 0.985f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "tp7KeyPress",
    )
    val latchDepressDp by animateDpAsState(
        targetValue = if (pressedOrLatched) 2.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = 0.76f,
            stiffness = 520f,
        ),
        label = "tp7KeyLatchDepress",
    )
    val pulseAlpha = if (isLatched && latchGlowColor.alpha > 0f) {
        val infiniteTransition = rememberInfiniteTransition(label = "tp7KeyPulse")
        val animated by infiniteTransition.animateFloat(
            initialValue = 0.28f,
            targetValue = 0.78f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 880, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "tp7KeyPulseAlpha",
        )
        animated
    } else {
        0f
    }
    val keyShape = RoundedCornerShape(6.dp)

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = latchDepressDp.toPx()
            }
            .semantics {
                this.contentDescription = contentDescription
                this.role = Role.Button
                this.selected = isLatched
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Image(
            painter = painterResource(id = if (pressedOrLatched) downDrawableRes else upDrawableRes),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
        if (pressedOrLatched && pulseAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 3.dp, vertical = 3.dp)
                    .clip(keyShape)
                    .border(1.1.dp, latchGlowColor.copy(alpha = pulseAlpha * 0.68f), keyShape),
            )
        }
    }
}

private fun formatTp7Time(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%02d:%02d".format(min, sec)
}
