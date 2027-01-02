package com.lifecamera.app.ui.museum

import android.content.Context
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.R
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import java.io.File
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.shaders.PbrGyroOpticsShader
import com.lifecamera.app.shaders.pbrGyroOpticsOverlay
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.detail.CassetteDeckPhase
import com.lifecamera.app.ui.detail.PostcardFlipAndCassetteContract
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.ContrastTypographyContract
import com.lifecamera.app.ui.theme.LifeFonts
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * 详情页底部 5 枚圆角相纸/相框风格（暖棉纸高定视觉系统）：
 * 1. [FILM_STRIP]：深炭黑经典胶片齿孔卡；
 * 2. [POLAROID]：经典暖白拍立得棉纸框（与既有 `CREAM_OAK` 兼容）；
 * 3. [BLUSH_DREAM]：复古暖杏亚麻暗金框；
 * 4. [POSTCARD]：复古邮戳手写明信片；
 * 5. [MAGAZINE_STORY]：极简杂志画册衬线白卡。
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
        backPaperColor = Color(0xFFF8F6F1),
    ),
    POLAROID(
        storageKey = MemoryRecord.MAT_THEME_CREAM_OAK,
        displayName = "经典拍立得棉纸框",
        filmImprintName = "XIANGSU",
        thumbnailRes = R.drawable.pbr_fomz_style_2_polaroid,
        mappedMatTheme = ExhibitMatTheme.CREAM_OAK,
        backPaperColor = Color(0xFFF8F6F1),
    ),
    BLUSH_DREAM(
        storageKey = "FOMZ_BLUSH_DREAM",
        displayName = "复古暖杏亚麻暗金框",
        filmImprintName = "WARM LINEN",
        thumbnailRes = R.drawable.pbr_fomz_style_3_blush,
        mappedMatTheme = ExhibitMatTheme.MINT_SALT,
        backPaperColor = Color(0xFFF5EFE4),
    ),
    POSTCARD(
        storageKey = "FOMZ_POSTCARD",
        displayName = "复古邮戳明信片",
        filmImprintName = "POSTCARD",
        thumbnailRes = R.drawable.pbr_fomz_style_4_postcard,
        mappedMatTheme = ExhibitMatTheme.CREAM_OAK,
        backPaperColor = Color(0xFFFAF6EC),
    ),
    MAGAZINE_STORY(
        storageKey = "FOMZ_MAGAZINE_STORY",
        displayName = "极简杂志白卡",
        filmImprintName = "STORY",
        thumbnailRes = R.drawable.pbr_fomz_style_5_story,
        mappedMatTheme = ExhibitMatTheme.PURE_MINIMAL,
        backPaperColor = Color(0xFFF8F6F1),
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
    /** 哑光暗金与暖棉纸墨色系。 */
    val GOLD_ACCENT: Color = Color(0xFFD4A843)
    val GOLD_ACCENT_DEEP: Color = Color(0xFFC59632)
    val LETTER_INK: Color = Color(0xFF3A352E)
    val IMPRINT_GRAY: Color = Color(0xFF9A9286)
    val RULED_LINE_COLOR: Color = Color(0xFFE8E1D5)
    /** 背面写信卡片保持完全端正居中（0°），严禁引入斜放倾角。 */
    const val CARD_TILT_DEG: Float = 0f

    fun formatLetterDate(timestampMillis: Long): String {
        val safeMillis = if (timestampMillis > 0L) timestampMillis else 0L
        val fmt = SimpleDateFormat("yyyy/MM/dd", Locale.US)
        return "DATE: ${fmt.format(Date(safeMillis))}"
    }

    fun formatLetterFilm(style: FomzCardStyle): String = "FILM: ${style.filmImprintName}"
}

/**
 * 背面棉纸写信与留声卡片（与正面卡片完全一致的 `0.88f` × `0.78f` × `10.dp` 几何尺寸）：
 * - **无卡内重复顶栏**：由外层暗房全局顶栏常驻提供返回、页码、3D 翻面、分享与更多菜单；
 * - **暖象牙棉纸肌理**：`#F8F6F1` 基底叠加 `pbr_fomz_paper_surface` 纤维颗粒、顶边 `0.5.dp` 暖白高光与底边 `1.dp` 裁纸暗边；
 * - **淡雅手写信笺区**：极细 `0.5.dp` `#E8E1D5` 暖灰信笺横线（纯 Box 零 Canvas）+ 中文衬线手记输入；
 * - **常驻紧凑迷你 TP-7 / MD Vinyl 留声条**：一键录/播，右端可平滑展开完整阳极铝 TP-7 转盘留声微件；
 * - **底部暗金精简动作与右下 `DATE:` / `FILM:` 暗印**：聚焦书写、手账涂鸦、切换风格、翻回照片正面。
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
    onFlipToFront: () -> Unit,
    onCycleCardStyle: () -> Unit,
    onOpenJournalDoodle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    var isVoiceExpanded by remember(record.id) { mutableStateOf(false) }

    val dateImprint = remember(record.timestampMillis) {
        FomzLetterDetailContract.formatLetterDate(record.timestampMillis)
    }
    val filmImprint = remember(cardStyle) {
        FomzLetterDetailContract.formatLetterFilm(cardStyle)
    }

    val goldTint = FomzLetterDetailContract.GOLD_ACCENT
    val cardShape = RoundedCornerShape(10.dp)
    val isPlaying = cassettePhase == CassetteDeckPhase.PLAYING
    val isRecording = cassettePhase == CassetteDeckPhase.RECORDING

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .imePadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .aspectRatio(0.78f)
                .shadow(
                    elevation = 22.dp,
                    shape = cardShape,
                    ambientColor = Color.Black.copy(alpha = 0.50f),
                    spotColor = Color.Black.copy(alpha = 0.62f),
                )
                .clip(cardShape)
                .background(cardStyle.backPaperColor),
        ) {
            // 暖象牙棉纸细微纤维颗粒肌理层（离线 PBR 烘焙，2.5% 纸纹微噪点）
            Image(
                painter = painterResource(id = R.drawable.pbr_fomz_paper_surface),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.42f },
            )

            // 风格化微妙纸面氛围（暖杏亚麻暗金框 / 复古邮戳 / 极简杂志 story 水印）
            FomzLetterPaperAtmosphere(cardStyle = cardStyle)

            // 纸卡顶边 0.5.dp 暖白高光切边 + 底边 1.dp 裁纸厚度暗边
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(Color(0xFFFFFDF8).copy(alpha = 0.85f)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFF9C9284).copy(alpha = 0.36f)),
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                // 1. 顶部极简手记抬头与保存状态（光学中线齐平 + 窄屏防撞约束）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "XIANGSU · LETTER",
                        color = Color(PostcardBackTp7TypographyContract.LETTER_EYEBROW_INK_ARGB),
                        fontSize = PostcardBackTp7TypographyContract.LETTER_EYEBROW_FONT_SIZE_SP.sp,
                        lineHeight = PostcardBackTp7TypographyContract.LETTER_HEADER_LINE_HEIGHT_SP.sp,
                        fontFamily = LifeFonts.TechMono,
                        letterSpacing = PostcardBackTp7TypographyContract.LETTER_EYEBROW_LETTER_SPACING_EM.em,
                        style = TextStyle(
                            fontFeatureSettings = PostcardBackTp7TypographyContract.TABULAR_NUMERALS_FEATURE,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        maxLines = PostcardBackTp7TypographyContract.SINGLE_LINE_MAX_LINES,
                        softWrap = PostcardBackTp7TypographyContract.SINGLE_LINE_SOFT_WRAP,
                        overflow = PostcardBackTp7TypographyContract.SINGLE_LINE_OVERFLOW,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(end = PostcardBackTp7TypographyContract.HEADER_COLLISION_GAP_DP.dp),
                    )
                    if (isStorySaving) {
                        Text(
                            text = "已保存",
                            color = Color(PostcardBackTp7TypographyContract.LETTER_SAVING_INK_ARGB),
                            fontSize = PostcardBackTp7TypographyContract.LETTER_SAVING_FONT_SIZE_SP.sp,
                            lineHeight = PostcardBackTp7TypographyContract.LETTER_HEADER_LINE_HEIGHT_SP.sp,
                            fontFamily = LifeFonts.TechMono,
                            style = TextStyle(
                                fontFeatureSettings = PostcardBackTp7TypographyContract.TABULAR_NUMERALS_FEATURE,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            maxLines = PostcardBackTp7TypographyContract.SINGLE_LINE_MAX_LINES,
                            softWrap = PostcardBackTp7TypographyContract.SINGLE_LINE_SOFT_WRAP,
                            overflow = PostcardBackTp7TypographyContract.SINGLE_LINE_OVERFLOW,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 2. 卡内棉纸信笺正文区（极淡 0.5.dp #E8E1D5 暖灰横线 + 优雅中文衬线体）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    // 极淡暖灰信笺横线（纯 Box 排列，零 Canvas）
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(25.5.dp),
                    ) {
                        repeat(if (isVoiceExpanded) 3 else 6) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(0.5.dp)
                                    .background(FomzLetterDetailContract.RULED_LINE_COLOR),
                            )
                        }
                    }

                    BasicTextField(
                        value = storyDraft,
                        onValueChange = onStoryChanged,
                        textStyle = TextStyle(
                            color = FomzLetterDetailContract.LETTER_INK,
                            fontSize = 15.sp,
                            fontFamily = LifeFonts.DisplaySerif,
                            lineHeight = 26.sp,
                            letterSpacing = 0.02.em,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        cursorBrush = SolidColor(FomzLetterDetailContract.GOLD_ACCENT_DEEP),
                        modifier = Modifier
                            .fillMaxSize()
                            .focusRequester(focusRequester),
                        decorationBox = { innerTextField ->
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (storyDraft.isEmpty()) {
                                    Text(
                                        text = "写点什么…",
                                        color = FomzLetterDetailContract.IMPRINT_GRAY.copy(alpha = 0.72f),
                                        fontSize = 14.5.sp,
                                        fontFamily = LifeFonts.DisplaySerif,
                                        lineHeight = 26.sp,
                                        style = TextStyle(
                                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        ),
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 3. 常驻紧凑迷你 TP-7 / MD Vinyl 黑胶留声胶囊条（一键录/播，可展开完整阳极铝转盘）
                if (isVoiceExpanded) {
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
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                } else {
                    val capsuleShape = RoundedCornerShape(14.dp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(capsuleShape)
                            .background(
                                Brush.horizontalGradient(
                                    0.0f to Color(0xFFF1EAE0),
                                    1.0f to Color(0xFFEBE3D6),
                                ),
                            )
                            .border(
                                width = 0.75.dp,
                                color = if (hasVoiceMemo || isRecording) {
                                    goldTint.copy(alpha = 0.58f)
                                } else {
                                    Color(0xFFD5CCBE).copy(alpha = 0.75f)
                                },
                                shape = capsuleShape,
                            )
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        // 左侧：一键录/播旋转迷你黑胶与时长显示
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = PostcardBackTp7TypographyContract.CAPSULE_COLLISION_GAP_DP.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = {
                                        if (hasVoiceMemo && !isRecording) {
                                            onTogglePlayPause()
                                        } else {
                                            onToggleRecord()
                                        }
                                    },
                                )
                                .semantics {
                                    contentDescription = when {
                                        isRecording -> "停止语音留声录制"
                                        isPlaying -> "暂停语音留声播放"
                                        hasVoiceMemo -> "播放语音留声"
                                        else -> "轻触录制语音留声"
                                    }
                                },
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isRecording -> Color(0xFFDF442E)
                                            hasVoiceMemo -> Color(0xFF282522)
                                            else -> Color(0xFF3E3A35)
                                        },
                                    ),
                            ) {
                                Icon(
                                    imageVector = MuseumVectorIcons.MiniVinyl,
                                    contentDescription = null,
                                    tint = if (isRecording) Color(0xFFFFF8F5) else Color(0xFFE8C87A),
                                    modifier = Modifier
                                        .size(16.dp)
                                        .graphicsLayer { rotationZ = reelAngleDeg },
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = when {
                                        isRecording -> "录音中 · ${formatTp7Time(elapsedMs)}"
                                        isPlaying -> "播放中 · ${formatTp7Time(elapsedMs)}"
                                        hasVoiceMemo -> "点击播放 · ${formatTp7Time(totalDurationMs)}"
                                        else -> "轻点录音"
                                    },
                                    color = Color(
                                        if (isRecording) {
                                            PostcardBackTp7TypographyContract.CAPSULE_RECORDING_INK_ARGB
                                        } else {
                                            PostcardBackTp7TypographyContract.CAPSULE_IDLE_INK_ARGB
                                        },
                                    ),
                                    fontSize = PostcardBackTp7TypographyContract.CAPSULE_STATUS_FONT_SIZE_SP.sp,
                                    lineHeight = PostcardBackTp7TypographyContract.CAPSULE_STATUS_LINE_HEIGHT_SP.sp,
                                    fontFamily = if (hasVoiceMemo || isRecording) LifeFonts.TechMono else LifeFonts.DisplaySerif,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(
                                        fontFeatureSettings = PostcardBackTp7TypographyContract.TABULAR_NUMERALS_FEATURE,
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    ),
                                    maxLines = PostcardBackTp7TypographyContract.SINGLE_LINE_MAX_LINES,
                                    softWrap = PostcardBackTp7TypographyContract.SINGLE_LINE_SOFT_WRAP,
                                    overflow = PostcardBackTp7TypographyContract.SINGLE_LINE_OVERFLOW,
                                )
                                // 极简迷你声波条（纯 Box，零 Canvas）
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val barHeights = if (isRecording || isPlaying) {
                                        vuBars.takeLast(8).map { (3f + it * 6f).dp }
                                    } else {
                                        listOf(3.dp, 5.dp, 4.dp, 7.dp, 5.dp, 6.dp, 4.dp, 3.dp)
                                    }
                                    barHeights.forEach { barH ->
                                        Box(
                                            modifier = Modifier
                                                .size(width = 1.8.dp, height = barH)
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        isRecording -> Color(0xFFDF442E).copy(alpha = 0.82f)
                                                        hasVoiceMemo -> FomzLetterDetailContract.GOLD_ACCENT_DEEP.copy(alpha = 0.82f)
                                                        else -> Color(0xFFA89F92).copy(alpha = 0.55f)
                                                    },
                                                ),
                                        )
                                    }
                                }
                            }
                        }

                        // 右侧：展开完整 TP-7 转盘留声微件按钮
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFFE4DACB).copy(alpha = 0.72f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = { isVoiceExpanded = true },
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .semantics { contentDescription = "展开留声录音微件" },
                        ) {
                            Text(
                                text = "TP-7",
                                color = Color(PostcardBackTp7TypographyContract.TP7_BADGE_INK_ARGB),
                                fontSize = PostcardBackTp7TypographyContract.TP7_BADGE_FONT_SIZE_SP.sp,
                                lineHeight = PostcardBackTp7TypographyContract.TP7_BADGE_LINE_HEIGHT_SP.sp,
                                fontFamily = LifeFonts.TechMono,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(
                                    fontFeatureSettings = PostcardBackTp7TypographyContract.TABULAR_NUMERALS_FEATURE,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                maxLines = PostcardBackTp7TypographyContract.SINGLE_LINE_MAX_LINES,
                                softWrap = PostcardBackTp7TypographyContract.SINGLE_LINE_SOFT_WRAP,
                                overflow = PostcardBackTp7TypographyContract.SINGLE_LINE_OVERFLOW,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 4. 底部左侧精简手记微操作 + 右下角 DATE / FILM 等宽暗印
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // 聚焦写信
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(28.dp)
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
                                tint = Color(0xFF7D7262),
                                modifier = Modifier.size(17.dp),
                            )
                        }

                        // 收起完整 TP-7（仅展开时显示）或涂鸦入口
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(28.dp)
                                .semantics {
                                    contentDescription = if (isVoiceExpanded) "收起留声录音微件" else "打开手账涂鸦"
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = {
                                        if (isVoiceExpanded) {
                                            isVoiceExpanded = false
                                        } else {
                                            onOpenJournalDoodle()
                                        }
                                    },
                                ),
                        ) {
                            Icon(
                                imageVector = if (isVoiceExpanded) MuseumVectorIcons.ChevronDown else MuseumVectorIcons.Doodle,
                                contentDescription = null,
                                tint = Color(0xFF7D7262),
                                modifier = Modifier.size(17.dp),
                            )
                        }

                        // 切换相纸风格
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(28.dp)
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
                                tint = Color(0xFF7D7262),
                                modifier = Modifier.size(17.dp),
                            )
                        }

                        // 翻回照片正面（保留语义与单手便捷翻转入口）
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(28.dp)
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
                                tint = FomzLetterDetailContract.GOLD_ACCENT_DEEP,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(start = PostcardBackTp7TypographyContract.HEADER_COLLISION_GAP_DP.dp),
                    ) {
                        Text(
                            text = dateImprint,
                            color = Color(PostcardBackTp7TypographyContract.LETTER_IMPRINT_INK_ARGB),
                            fontSize = PostcardBackTp7TypographyContract.LETTER_IMPRINT_FONT_SIZE_SP.sp,
                            lineHeight = PostcardBackTp7TypographyContract.LETTER_IMPRINT_LINE_HEIGHT_SP.sp,
                            fontFamily = LifeFonts.TechMono,
                            letterSpacing = PostcardBackTp7TypographyContract.LETTER_IMPRINT_LETTER_SPACING_EM.em,
                            textAlign = TextAlign.End,
                            style = TextStyle(
                                fontFeatureSettings = PostcardBackTp7TypographyContract.TABULAR_NUMERALS_FEATURE,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            maxLines = PostcardBackTp7TypographyContract.SINGLE_LINE_MAX_LINES,
                            softWrap = PostcardBackTp7TypographyContract.SINGLE_LINE_SOFT_WRAP,
                            overflow = PostcardBackTp7TypographyContract.SINGLE_LINE_OVERFLOW,
                        )
                        Spacer(modifier = Modifier.height(1.5.dp))
                        Text(
                            text = filmImprint,
                            color = Color(PostcardBackTp7TypographyContract.LETTER_IMPRINT_INK_ARGB),
                            fontSize = PostcardBackTp7TypographyContract.LETTER_IMPRINT_FONT_SIZE_SP.sp,
                            lineHeight = PostcardBackTp7TypographyContract.LETTER_IMPRINT_LINE_HEIGHT_SP.sp,
                            fontFamily = LifeFonts.TechMono,
                            letterSpacing = PostcardBackTp7TypographyContract.LETTER_IMPRINT_LETTER_SPACING_EM.em,
                            textAlign = TextAlign.End,
                            style = TextStyle(
                                fontFeatureSettings = PostcardBackTp7TypographyContract.TABULAR_NUMERALS_FEATURE,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            maxLines = PostcardBackTp7TypographyContract.SINGLE_LINE_MAX_LINES,
                            softWrap = PostcardBackTp7TypographyContract.SINGLE_LINE_SOFT_WRAP,
                            overflow = PostcardBackTp7TypographyContract.SINGLE_LINE_OVERFLOW,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 背面信笺纸品微妙氛围装饰（纯 Compose 零 Canvas）：
 * - [FomzCardStyle.BLUSH_DREAM]：复古暖杏亚麻暗金细框；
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
                    .padding(8.dp)
                    .border(
                        width = 0.85.dp,
                        color = Color(0xFFB8965A).copy(alpha = 0.42f),
                        shape = RoundedCornerShape(6.dp),
                    ),
            )
        }
        FomzCardStyle.POSTCARD -> {
            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 18.dp, end = 20.dp),
                ) {
                    repeat(5) {
                        Box(
                            modifier = Modifier
                                .size(width = 9.dp, height = 11.dp)
                                .border(0.7.dp, Color(0xFFC8BFB2).copy(alpha = 0.52f)),
                        )
                    }
                }
            }
        }
        FomzCardStyle.MAGAZINE_STORY -> {
            Box(modifier = Modifier.fillMaxSize()) {
                Text(
                    text = "story",
                    color = Color(0xFFCFC8BC).copy(alpha = 0.42f),
                    fontSize = 34.sp,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Light,
                    style = TextStyle(
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    maxLines = PostcardBackTp7TypographyContract.SINGLE_LINE_MAX_LINES,
                    softWrap = PostcardBackTp7TypographyContract.SINGLE_LINE_SOFT_WRAP,
                    overflow = PostcardBackTp7TypographyContract.SINGLE_LINE_OVERFLOW,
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
    isReducedMotion: Boolean? = null,
) {
    val context = LocalContext.current
    val resolvedReducedMotion = isReducedMotion ?: remember(context) {
        ReducedMotionAdaptationSpec.resolveMotionPolicy(
            readCassetteSystemAnimatorDurationScale(context),
        ).isReducedMotion
    }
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
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = PostcardBackTp7TypographyContract.TP7_OLED_ROW_COLLISION_GAP_DP.dp),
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
                        color = Color(PostcardBackTp7TypographyContract.TP7_OLED_STATUS_INK_ARGB),
                        fontSize = PostcardBackTp7TypographyContract.TP7_OLED_STATUS_FONT_SIZE_SP.sp,
                        lineHeight = PostcardBackTp7TypographyContract.TP7_OLED_STATUS_LINE_HEIGHT_SP.sp,
                        letterSpacing = PostcardBackTp7TypographyContract.TP7_OLED_STATUS_LETTER_SPACING_SP.sp,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(
                            fontFeatureSettings = PostcardBackTp7TypographyContract.TABULAR_NUMERALS_FEATURE,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        maxLines = PostcardBackTp7TypographyContract.SINGLE_LINE_MAX_LINES,
                        softWrap = PostcardBackTp7TypographyContract.SINGLE_LINE_SOFT_WRAP,
                        overflow = PostcardBackTp7TypographyContract.SINGLE_LINE_OVERFLOW,
                    )
                }
                Text(
                    text = formatTp7Time(if (isRecording || isPlaying) elapsedMs else totalDurationMs),
                    color = Color(PostcardBackTp7TypographyContract.TP7_OLED_TIMECODE_INK_ARGB),
                    fontSize = PostcardBackTp7TypographyContract.TP7_OLED_TIMECODE_FONT_SIZE_SP.sp,
                    lineHeight = PostcardBackTp7TypographyContract.TP7_OLED_TIMECODE_LINE_HEIGHT_SP.sp,
                    letterSpacing = PostcardBackTp7TypographyContract.TP7_OLED_TIMECODE_LETTER_SPACING_SP.sp,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(
                        fontFeatureSettings = PostcardBackTp7TypographyContract.TABULAR_NUMERALS_FEATURE,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    maxLines = PostcardBackTp7TypographyContract.SINGLE_LINE_MAX_LINES,
                    softWrap = PostcardBackTp7TypographyContract.SINGLE_LINE_SOFT_WRAP,
                    overflow = PostcardBackTp7TypographyContract.SINGLE_LINE_OVERFLOW,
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
                isReducedMotion = resolvedReducedMotion,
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
                isReducedMotion = resolvedReducedMotion,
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
                isReducedMotion = resolvedReducedMotion,
            )
        }
    }
}

internal val Tp7HardwareKeyCornerRadiusDp: Dp = 6.dp
internal val Tp7HardwareKeyShape: RoundedCornerShape = RoundedCornerShape(Tp7HardwareKeyCornerRadiusDp)
private val Tp7HardwareKeyBorderWidthDp: Dp = 1.1.dp
private val Tp7HardwareKeyBorderInsetDp: Dp = 3.dp
private const val TP7_KEY_GLOW_ALPHA_SCALE: Float = 0.68f
private const val TP7_KEY_REDUCED_MOTION_STATIC_GLOW_ALPHA: Float = 0.52f * 0.68f

@Composable
internal fun Tp7PbrHardwareKey(
    @DrawableRes upDrawableRes: Int,
    @DrawableRes downDrawableRes: Int,
    isLatched: Boolean,
    latchGlowColor: Color,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isReducedMotion: Boolean = false,
    onKeyComposed: (() -> Unit)? = null,
    onGraphicsLayerEvaluated: ((scale: Float, depressDp: Dp) -> Unit)? = null,
    onGlowDrawn: ((glowAlpha: Float) -> Unit)? = null,
) {
    onKeyComposed?.invoke()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressedOrLatched = isPressed || isLatched
    val scaleState: State<Float> = animateFloatAsState(
        targetValue = when {
            isPressed -> 0.955f
            isLatched -> 0.985f
            else -> 1f
        },
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.78f,
                stiffness = Spring.StiffnessHigh,
            )
        },
        label = "tp7KeyPress",
    )
    val latchDepressDpState: State<Dp> = animateDpAsState(
        targetValue = if (pressedOrLatched) 2.dp else 0.dp,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.76f,
                stiffness = 520f,
            )
        },
        label = "tp7KeyLatchDepress",
    )
    val hasLatchGlow = isLatched && latchGlowColor.alpha > 0f
    val pulseAlphaState: State<Float>? = if (hasLatchGlow && !isReducedMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "tp7KeyPulse")
        infiniteTransition.animateFloat(
            initialValue = 0.28f,
            targetValue = 0.78f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 880, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "tp7KeyPulseAlpha",
        )
    } else {
        null
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                val currentScale = scaleState.value
                val currentDepressDp = latchDepressDpState.value
                scaleX = currentScale
                scaleY = currentScale
                translationY = currentDepressDp.toPx()
                onGraphicsLayerEvaluated?.invoke(currentScale, currentDepressDp)
            }
            .drawWithCache {
                val insetPx = Tp7HardwareKeyBorderInsetDp.toPx()
                val strokeWidthPx = Tp7HardwareKeyBorderWidthDp.toPx()
                val halfStrokePx = strokeWidthPx * 0.5f
                val totalInsetPx = insetPx + halfStrokePx
                val cornerRadiusPx = (Tp7HardwareKeyCornerRadiusDp.toPx() - halfStrokePx).coerceAtLeast(0f)
                val borderStroke = Stroke(width = strokeWidthPx)
                val borderCornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx)
                onDrawWithContent {
                    drawContent()
                    if (pressedOrLatched && hasLatchGlow) {
                        val glowAlpha = if (isReducedMotion) {
                            TP7_KEY_REDUCED_MOTION_STATIC_GLOW_ALPHA
                        } else {
                            (pulseAlphaState?.value ?: 0f) * TP7_KEY_GLOW_ALPHA_SCALE
                        }
                        if (glowAlpha > 0.005f) {
                            val rectWidth = (size.width - totalInsetPx * 2f).coerceAtLeast(0f)
                            val rectHeight = (size.height - totalInsetPx * 2f).coerceAtLeast(0f)
                            if (rectWidth > 0f && rectHeight > 0f) {
                                drawRoundRect(
                                    color = latchGlowColor.copy(alpha = glowAlpha),
                                    topLeft = Offset(totalInsetPx, totalInsetPx),
                                    size = Size(rectWidth, rectHeight),
                                    cornerRadius = borderCornerRadius,
                                    style = borderStroke,
                                )
                            }
                            onGlowDrawn?.invoke(glowAlpha)
                        }
                    } else {
                        onGlowDrawn?.invoke(0f)
                    }
                }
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
    }
}

private fun formatTp7Time(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%02d:%02d".format(min, sec)
}

/**
 * Round 36 优雅留白复古明信片背面（Postalco / Kinfolk 极简排版 + 零横线 + 真实手写体 + 极致拟物微开关 + 46dp 极简 PBR 细条磁带）：
 * - 铺设 `pbr_postcard_kraft_back` 暖米褐再生微点纹卡纸（`#DAC3A6`），严格与正面明信片 100% 等宽等高；
 * - **零多余横线**：彻底移除日期/地点/编号下方 3 道横线及中段 1dp 分隔横线，以黄金三段式留白（Top 22% : Writing 62% : Slim Cassette 16%）撑起版面；
 * - **真实中英文手写体（`LifeFonts.Handwriting`）**：正文（16sp/26sp）、地点（13sp）、底部落款 `— 像诉`（13sp）均采用悠哉手写体与深藏青钢笔墨色 `#242D42`；
 * - **只读态点文字绝不触发编辑**：轻触背面任意文字或空白处干脆利落翻回明信片正面，唯有点击左下角纯图标无文字 PBR 物理编辑微开关才可切换编辑态；
 * - **46dp 极简 PBR 精密细条磁带**：阳极氧化拉丝铝细条机身 + 左侧 34dp 立体物理录/播圆钮与微 LED + 中段 24dp 烟熏亚克力双 16dp 旋转微卷轴窗 + 右侧 28dp 纯图标重录微键。
 */
@Composable
internal fun PostcardRackVintageBackCard(
    record: MemoryRecord,
    exhibitNumber: Int,
    locationDraft: String,
    onLocationChanged: (String) -> Unit,
    storyDraft: String,
    isStorySaving: Boolean,
    onStoryChanged: (String) -> Unit,
    isBackEditing: Boolean,
    onToggleBackEditing: () -> Unit,
    cassettePhase: CassetteDeckPhase,
    reelAngleDegProvider: () -> Float = { 0f },
    vuLevelProvider: (Int) -> Float = { 0.14f },
    elapsedMs: Long,
    totalDurationMs: Long,
    hasVoiceMemo: Boolean,
    onToggleRecord: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onReRecordOrDeleteVoice: () -> Unit,
    onFlipToFront: () -> Unit,
    modifier: Modifier = Modifier,
    tactile: TactileEngine? = null,
    flipRotationProvider: () -> Float = { 180f },
    useInstantDeckSnap: Boolean? = null,
    voiceDeleteGuardState: VoiceDeleteGuardState = VoiceDeleteGuardState.IDLE,
) {
    val context = LocalContext.current
    val resolvedInstantDeckSnap = useInstantDeckSnap ?: remember(context) {
        ReducedMotionAdaptationSpec.resolveMotionPolicy(
            readCassetteSystemAnimatorDurationScale(context),
        ).useInstantDeckSnap
    }
    val storyFocusRequester = remember { FocusRequester() }
    val storyScrollState = rememberScrollState()
    val cardShape = RoundedCornerShape(1.dp)
    val inkBlue = Color(0xFF242D42)
    val letterpressHeaderInk = Color(0xFF766959)
    val dateMonoInk = Color(0xFF3D342B)

    LaunchedEffect(isBackEditing) {
        if (isBackEditing) {
            runCatching { storyFocusRequester.requestFocus() }
        } else if (storyScrollState.value > 0) {
            if (resolvedInstantDeckSnap) {
                storyScrollState.scrollTo(0)
            } else {
                storyScrollState.animateScrollTo(0)
            }
        }
    }

    val dateLine = remember(record.timestampMillis) {
        PostcardRackContract.formatDotDate(record.timestampMillis)
    }
    val postmarkDate = remember(record.timestampMillis) {
        PostcardRackContract.formatPostmarkDate(record.timestampMillis)
    }
    val serialLine = remember(exhibitNumber) {
        String.format(Locale.US, "NO.%02d", exhibitNumber.coerceAtLeast(1))
    }
    val stampPhotoRequest = remember(record.photoPath) {
        ImageRequest.Builder(context)
            .data(File(record.photoPath))
            .size(220)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }

    val postmarkMultiplyPaint = remember {
        Paint().apply {
            blendMode = BlendMode.Multiply
            alpha = PostcardBackStampCraftContract.POSTMARK_INK_ABSORPTION_ALPHA
        }
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = 28.dp,
                shape = cardShape,
                ambientColor = Color(0xFF3B2816).copy(alpha = 0.42f),
                spotColor = Color(0xFF24170B).copy(alpha = 0.56f),
            )
            .clip(cardShape)
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .background(Color(0xFFDAC3A6))
            .drawWithCache {
                val bevelThicknessPx = PostcardBackStockAndReRecordKeySpec.CARD_BEVEL_THICKNESS_DP.dp.toPx()
                val bevelEdges = PostcardBackStockAndReRecordKeySpec.computeZeroOverlapBevelEdges(
                    widthPx = size.width,
                    heightPx = size.height,
                    thicknessPx = bevelThicknessPx,
                )
                val topLeftColor = Color(PostcardBackStockAndReRecordKeySpec.CARD_BEVEL_TOP_LEFT_ARGB)
                    .copy(alpha = PostcardBackStockAndReRecordKeySpec.CARD_BEVEL_TOP_LEFT_ALPHA)
                val bottomRightColor = Color(PostcardBackStockAndReRecordKeySpec.CARD_BEVEL_BOTTOM_RIGHT_ARGB)
                    .copy(alpha = PostcardBackStockAndReRecordKeySpec.CARD_BEVEL_BOTTOM_RIGHT_ALPHA)
                onDrawWithContent {
                    drawContent()
                    if (bevelEdges.topEdge.hasPositiveArea()) {
                        drawRect(
                            color = topLeftColor,
                            topLeft = Offset(bevelEdges.topEdge.left, bevelEdges.topEdge.top),
                            size = Size(bevelEdges.topEdge.width, bevelEdges.topEdge.height),
                        )
                    }
                    if (bevelEdges.leftEdge.hasPositiveArea()) {
                        drawRect(
                            color = topLeftColor,
                            topLeft = Offset(bevelEdges.leftEdge.left, bevelEdges.leftEdge.top),
                            size = Size(bevelEdges.leftEdge.width, bevelEdges.leftEdge.height),
                        )
                    }
                    if (bevelEdges.bottomEdge.hasPositiveArea()) {
                        drawRect(
                            color = bottomRightColor,
                            topLeft = Offset(bevelEdges.bottomEdge.left, bevelEdges.bottomEdge.top),
                            size = Size(bevelEdges.bottomEdge.width, bevelEdges.bottomEdge.height),
                        )
                    }
                    if (bevelEdges.rightEdge.hasPositiveArea()) {
                        drawRect(
                            color = bottomRightColor,
                            topLeft = Offset(bevelEdges.rightEdge.left, bevelEdges.rightEdge.top),
                            size = Size(bevelEdges.rightEdge.width, bevelEdges.rightEdge.height),
                        )
                    }
                }
            }
            .clickable(
                enabled = !isBackEditing,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onFlipToFront,
            ),
    ) {
        // 1. 复古再生微点纹米褐卡纸纹理底图（离线 PBR 烘焙）+ 顶部 0%..18% 暖白自然窗光微漫射
        Image(
            painter = painterResource(id = R.drawable.pbr_postcard_kraft_back),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val lightStartY = size.height * PostcardBackStockAndReRecordKeySpec.WINDOW_LIGHT_TOP_FRACTION
                    val lightEndY = size.height * PostcardBackStockAndReRecordKeySpec.WINDOW_LIGHT_BOTTOM_FRACTION
                    val lightHeight = (lightEndY - lightStartY).coerceAtLeast(0f)
                    val windowLightColor = Color(PostcardBackStockAndReRecordKeySpec.WINDOW_LIGHT_ARGB)
                    val windowLightBrush = Brush.verticalGradient(
                        colors = listOf(
                            windowLightColor.copy(alpha = PostcardBackStockAndReRecordKeySpec.WINDOW_LIGHT_START_ALPHA),
                            windowLightColor.copy(alpha = PostcardBackStockAndReRecordKeySpec.WINDOW_LIGHT_END_ALPHA),
                        ),
                        startY = lightStartY,
                        endY = lightEndY,
                    )
                    onDrawWithContent {
                        drawContent()
                        if (lightHeight > 0f) {
                            drawRect(
                                brush = windowLightBrush,
                                topLeft = Offset(0f, lightStartY),
                                size = Size(size.width, lightHeight),
                            )
                        }
                    }
                },
        )

        // 2. 黄金三段式留白构图（零横线，全 5 态锁高对齐零跳变）
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    horizontal = PostcardBackAllStatesLayoutSpec.CARD_HORIZONTAL_PADDING_DP.dp,
                    vertical = PostcardBackAllStatesLayoutSpec.CARD_VERTICAL_PADDING_DP.dp,
                ),
        ) {
            // === 顶部信息区（彻底无任何横线，无邮票下方文字胶囊） ===
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 80.dp),
            ) {
                // 左侧：活版眉标 POST CARD · NO.01 + ✓ 已存 -> 8dp -> 等宽 tnum 日期 -> 3dp -> 手写体地点
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth(PostcardBackAllStatesLayoutSpec.TOP_LEFT_COLUMN_WIDTH_FRACTION),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "POST CARD  ·  $serialLine",
                            color = letterpressHeaderInk,
                            fontSize = 8.5.sp,
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.6.sp,
                            lineHeight = PostcardBackTypographyParitySpec.EYEBROW_LINE_HEIGHT_SP.sp,
                            style = TextStyle(
                                fontFeatureSettings = PostcardBackTypographyParitySpec.TABULAR_NUMERALS_FEATURE,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isStorySaving) {
                            Text(
                                text = PostcardBackTypographyParitySpec.SAVING_BADGE_TEXT,
                                color = Color(PostcardBackTypographyParitySpec.SAVING_BADGE_TERRACOTTA_INK_ARGB),
                                fontSize = PostcardBackTypographyParitySpec.SAVING_BADGE_FONT_SIZE_SP.sp,
                                lineHeight = PostcardBackTypographyParitySpec.SAVING_BADGE_LINE_HEIGHT_SP.sp,
                                letterSpacing = PostcardBackTypographyParitySpec.SAVING_BADGE_LETTER_SPACING_SP.sp,
                                fontFamily = LifeFonts.TechMono,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = dateLine,
                        color = dateMonoInk,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        fontFamily = LifeFonts.TechMono,
                        style = TextStyle(
                            fontFeatureSettings = "tnum",
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(modifier = Modifier.height(3.dp))

                    if (isBackEditing) {
                        val locationEditShape = RoundedCornerShape(4.dp)
                        BasicTextField(
                            value = locationDraft,
                            onValueChange = onLocationChanged,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = inkBlue.copy(alpha = 0.88f),
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                fontFamily = LifeFonts.Handwriting,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            cursorBrush = SolidColor(inkBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bleedHorizontal(start = 6.dp, end = 6.dp)
                                .bleedInsets(
                                    top = PostcardBackTypographyParitySpec.LOCATION_EDIT_VERTICAL_BLEED_DP.dp,
                                    bottom = PostcardBackTypographyParitySpec.LOCATION_EDIT_VERTICAL_BLEED_DP.dp,
                                )
                                .clip(locationEditShape)
                                .background(Color(0xFFF6EFE3).copy(alpha = 0.22f))
                                .postcardEditSlotPaperIndent()
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            decorationBox = { inner ->
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    if (locationDraft.isEmpty()) {
                                        Text(
                                            text = "记下这一处地点…",
                                            color = inkBlue.copy(alpha = 0.42f),
                                            fontSize = 13.sp,
                                            lineHeight = 19.sp,
                                            fontFamily = LifeFonts.Handwriting,
                                            style = TextStyle(
                                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                    } else {
                        Text(
                            text = locationDraft.ifBlank { "未记地点" },
                            color = if (locationDraft.isBlank()) {
                                inkBlue.copy(alpha = 0.36f)
                            } else {
                                inkBlue.copy(alpha = 0.88f)
                            },
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            fontFamily = LifeFonts.Handwriting,
                            style = TextStyle(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // 右侧：116dp × 76dp 锯齿邮票（3D 翻面接触微影呼吸）+ 波浪油墨邮戳（棉纸吸墨 Multiply 融纸工艺）
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .width(116.dp)
                        .height(76.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 7.dp, end = 6.dp)
                            .width(60.dp)
                            .height(58.dp)
                            .graphicsLayer {
                                val shadowState = PostcardBackStampCraftContract.computeStampFlipContactShadow(
                                    flipRotationDeg = flipRotationProvider(),
                                )
                                translationX = shadowState.offsetXDp.dp.toPx()
                                alpha = shadowState.primaryLayerAlpha
                            }
                            .shadow(
                                elevation = 1.2.dp,
                                shape = RoundedCornerShape(2.dp),
                                ambientColor = Color(0xFF3A2816).copy(alpha = 0.12f),
                                spotColor = Color(0xFF3A2816).copy(alpha = 0.26f),
                            ),
                    )
                    // 3D 翻面斜角加深补偿接触影层（静止 0°/180° 时 alpha == 0f，仅在 densityMultiplier > 1.0f 时平滑叠增至 1.15x）
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 7.dp, end = 6.dp)
                            .width(60.dp)
                            .height(58.dp)
                            .graphicsLayer {
                                val shadowState = PostcardBackStampCraftContract.computeStampFlipContactShadow(
                                    flipRotationDeg = flipRotationProvider(),
                                )
                                translationX = shadowState.offsetXDp.dp.toPx()
                                alpha = shadowState.boostLayerAlpha
                            }
                            .shadow(
                                elevation = 1.2.dp,
                                shape = RoundedCornerShape(2.dp),
                                ambientColor = Color(0xFF3A2816).copy(alpha = 0.12f),
                                spotColor = Color(0xFF3A2816).copy(alpha = 0.26f),
                            ),
                    )
                    val stampPhotoShape = RoundedCornerShape(1.dp)
                    AsyncImage(
                        model = stampPhotoRequest,
                        contentDescription = "邮票缩略图",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 12.dp, end = 11.dp)
                            .width(50.dp)
                            .height(48.dp)
                            .clip(stampPhotoShape)
                            .border(
                                width = 0.5.dp,
                                brush = Brush.verticalGradient(
                                    listOf(
                                        Color(0xFF2E2216).copy(alpha = 0.18f),
                                        Color.White.copy(alpha = 0.32f),
                                    ),
                                ),
                                shape = stampPhotoShape,
                            ),
                    )
                    // 右侧锯齿邮票纸框（保留暖白棉纸齿孔质感）
                    Image(
                        painter = painterResource(id = R.drawable.pbr_postcard_stamp_frame),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                clipRect(
                                    left = size.width * PostcardBackStampCraftContract.POSTMARK_STAMP_SPLIT_FRACTION,
                                ) {
                                    this@drawWithContent.drawContent()
                                }
                            },
                    )
                    // 左侧棉纸邮戳油墨层（Offscreen + BlendMode.Multiply + 0.88f 柔化吸墨，与暖棉纸纤维自然微融）
                    Image(
                        painter = painterResource(id = R.drawable.pbr_postcard_stamp_frame),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                val splitX = size.width * PostcardBackStampCraftContract.POSTMARK_STAMP_SPLIT_FRACTION
                                val inkBounds = Rect(0f, 0f, splitX, size.height)
                                drawContext.canvas.saveLayer(inkBounds, postmarkMultiplyPaint)
                                try {
                                    clipRect(right = splitX) {
                                        this@drawWithContent.drawContent()
                                    }
                                } finally {
                                    drawContext.canvas.restore()
                                }
                            },
                    )
                    // 邮戳圆心文字油墨层（与波浪邮戳一致的 Offscreen Multiply 融纸合成，兼顾纸纹渗透与清晰可读）
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 22.dp, top = 7.dp)
                            .drawWithContent {
                                val textBounds = Rect(0f, 0f, size.width, size.height)
                                drawContext.canvas.saveLayer(textBounds, postmarkMultiplyPaint)
                                try {
                                    this@drawWithContent.drawContent()
                                } finally {
                                    drawContext.canvas.restore()
                                }
                            },
                    ) {
                        Text(
                            text = "XIANGSU",
                            color = Color(0xFF28231E).copy(alpha = 0.84f),
                            fontSize = 5.5.sp,
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.4.sp,
                            style = TextStyle(
                                fontFeatureSettings = PostcardBackTp7TypographyContract.TABULAR_NUMERALS_FEATURE,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            maxLines = PostcardBackTp7TypographyContract.SINGLE_LINE_MAX_LINES,
                            softWrap = PostcardBackTp7TypographyContract.SINGLE_LINE_SOFT_WRAP,
                            overflow = PostcardBackTp7TypographyContract.SINGLE_LINE_OVERFLOW,
                        )
                        Text(
                            text = postmarkDate.take(6),
                            color = Color(0xFF28231E).copy(alpha = 0.80f),
                            fontSize = 5.2.sp,
                            fontFamily = LifeFonts.TechMono,
                            style = TextStyle(
                                fontFeatureSettings = PostcardBackTypographyParitySpec.TABULAR_NUMERALS_FEATURE,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            maxLines = PostcardBackTp7TypographyContract.SINGLE_LINE_MAX_LINES,
                            softWrap = PostcardBackTp7TypographyContract.SINGLE_LINE_SOFT_WRAP,
                            overflow = PostcardBackTp7TypographyContract.SINGLE_LINE_OVERFLOW,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(PostcardBackAllStatesLayoutSpec.TOP_TO_STORY_GAP_DP.dp))

            // === 中段书写区（Modifier.weight(1f)，只读态点文字绝不触发编辑，编辑态支持垂直滚动防长文遮挡） ===
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                if (isBackEditing) {
                    val storyEditShape = RoundedCornerShape(6.dp)
                    BasicTextField(
                        value = storyDraft,
                        onValueChange = onStoryChanged,
                        textStyle = TextStyle(
                            color = inkBlue,
                            fontSize = 16.sp,
                            fontFamily = LifeFonts.Handwriting,
                            lineHeight = 26.sp,
                            letterSpacing = 0.6.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        cursorBrush = SolidColor(inkBlue),
                        modifier = Modifier
                            .fillMaxSize()
                            .bleedHorizontal(start = 6.dp, end = 6.dp)
                            .bleedInsets(
                                top = PostcardBackTypographyParitySpec.STORY_EDIT_VERTICAL_BLEED_DP.dp,
                                bottom = PostcardBackTypographyParitySpec.STORY_EDIT_VERTICAL_BLEED_DP.dp,
                            )
                            .focusRequester(storyFocusRequester)
                            .clip(storyEditShape)
                            .background(Color(0xFFF6EFE3).copy(alpha = 0.22f))
                            .postcardEditSlotPaperIndent()
                            .verticalScroll(storyScrollState)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        decorationBox = { inner ->
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (storyDraft.isEmpty()) {
                                    Text(
                                        text = "写下这一刻的声音与故事…",
                                        color = inkBlue.copy(alpha = 0.42f),
                                        fontSize = 16.sp,
                                        fontFamily = LifeFonts.Handwriting,
                                        lineHeight = 26.sp,
                                        letterSpacing = 0.6.sp,
                                        style = TextStyle(
                                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        ),
                                    )
                                }
                                inner()
                            }
                        },
                    )
                } else {
                    Text(
                        text = storyDraft.ifBlank { "留白给这一刻…" },
                        color = if (storyDraft.isBlank()) inkBlue.copy(alpha = 0.36f) else inkBlue,
                        fontSize = 16.sp,
                        fontFamily = LifeFonts.Handwriting,
                        lineHeight = 26.sp,
                        letterSpacing = 0.6.sp,
                        style = TextStyle(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Spacer(modifier = Modifier.height(PostcardBackAllStatesLayoutSpec.STORY_TO_SIGNATURE_ROW_GAP_DP.dp))

            // === 底部控件带「隐形防误翻保护垫」（顶部及外沿无痕外扩 16.dp 消费擦边轻触，零视觉偏移、不阻挡按键点击与横向拖拽翻面） ===
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .bleedInsets(
                        start = POSTCARD_BACK_ANTI_MISFLIP_PAD_HORIZONTAL_DP.dp,
                        top = POSTCARD_BACK_ANTI_MISFLIP_PAD_TOP_DP.dp,
                        end = POSTCARD_BACK_ANTI_MISFLIP_PAD_HORIZONTAL_DP.dp,
                        bottom = POSTCARD_BACK_ANTI_MISFLIP_PAD_BOTTOM_DP.dp,
                    )
                    .pointerInput(isBackEditing) {
                        if (!isBackEditing) {
                            detectTapGestures(onTap = {})
                        }
                    }
                    .padding(
                        start = POSTCARD_BACK_ANTI_MISFLIP_PAD_HORIZONTAL_DP.dp,
                        top = POSTCARD_BACK_ANTI_MISFLIP_PAD_TOP_DP.dp,
                        end = POSTCARD_BACK_ANTI_MISFLIP_PAD_HORIZONTAL_DP.dp,
                        bottom = POSTCARD_BACK_ANTI_MISFLIP_PAD_BOTTOM_DP.dp,
                    ),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // === 书写区底栏（左下角纯图标 PBR 物理编辑微开关 + 右下角手写体落款 — 像诉，严格锁高 44dp） ===
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(PostcardBackAllStatesLayoutSpec.SIGNATURE_ROW_HEIGHT_DP.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PostcardPhysicalEditMicroSwitch(
                            isBackEditing = isBackEditing,
                            tactile = tactile,
                            onToggleBackEditing = {
                                tactile?.haptic(if (isBackEditing) HapticCue.CONFIRM else HapticCue.CLICK)
                                onToggleBackEditing()
                            },
                            modifier = Modifier.offset(
                                x = (-PostcardBackAllStatesLayoutSpec.EDIT_SWITCH_OPTICAL_LEFT_OFFSET_DP).dp,
                            ),
                        )

                        Text(
                            text = "— 像诉",
                            color = inkBlue.copy(alpha = 0.68f),
                            fontSize = 13.sp,
                            lineHeight = PostcardBackTypographyParitySpec.SIGNATURE_LINE_HEIGHT_SP.sp,
                            fontFamily = LifeFonts.Handwriting,
                            letterSpacing = 1.0.sp,
                            style = TextStyle(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            maxLines = PostcardBackTp7TypographyContract.SINGLE_LINE_MAX_LINES,
                            softWrap = PostcardBackTp7TypographyContract.SINGLE_LINE_SOFT_WRAP,
                            overflow = PostcardBackTp7TypographyContract.SINGLE_LINE_OVERFLOW,
                            modifier = Modifier
                                .semantics { contentDescription = "翻回照片正面" }
                                .clickable(
                                    enabled = !isBackEditing,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onFlipToFront,
                                ),
                        )
                    }

                    Spacer(modifier = Modifier.height(PostcardBackAllStatesLayoutSpec.SIGNATURE_TO_CASSETTE_GAP_DP.dp))

                    // === 底部 46dp 极简 PBR 精密细条磁带 ===
                    PostcardCassetteTapeDeck(
                        cassettePhase = cassettePhase,
                        reelAngleDegProvider = reelAngleDegProvider,
                        vuLevelProvider = vuLevelProvider,
                        elapsedMs = elapsedMs,
                        totalDurationMs = totalDurationMs,
                        hasVoiceMemo = hasVoiceMemo,
                        onToggleRecord = onToggleRecord,
                        onTogglePlayPause = onTogglePlayPause,
                        onReRecordOrDeleteVoice = onReRecordOrDeleteVoice,
                        tactile = tactile,
                        useInstantDeckSnap = resolvedInstantDeckSnap,
                        voiceDeleteGuardState = voiceDeleteGuardState,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/**
 * Teenage Engineering / Leica 级纯图标无文字极致拟物物理编辑微开关：
 * - 视觉尺寸 34dp，透明点击热区 44dp × 44dp；
 * - 底座 `pbr_btn_edit_well` + 凸起拉丝黄铜/暖胶木立体键帽 `pbr_btn_edit_keycap_idle` / 锁定下陷暖琥珀 LED 态 `pbr_btn_edit_keycap_active`；
 * - 按下通过 `graphicsLayer` 零重组下沉 `+1.5.dp`、`scale = 0.94f`。
 */
@Composable
private fun PostcardPhysicalEditMicroSwitch(
    isBackEditing: Boolean,
    tactile: TactileEngine?,
    onToggleBackEditing: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var wasPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isPressed) {
        if (isPressed && !wasPressed) {
            tactile?.haptic(HapticCue.TICK)
        }
        wasPressed = isPressed
    }
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 620f),
        label = "edit_micro_switch_scale",
    )
    val pressSinkDpState = animateDpAsState(
        targetValue = when {
            isPressed -> 1.5.dp
            isBackEditing -> 0.8.dp
            else -> 0.dp
        },
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 640f),
        label = "edit_micro_switch_sink",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(PbrAssetLayoutSpec.EDIT_MICRO_SWITCH_TOUCH_DP.dp)
            .semantics {
                contentDescription = if (isBackEditing) "完成编辑" else "编辑明信片"
                role = Role.Button
                selected = isBackEditing
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onToggleBackEditing,
            ),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(PbrAssetLayoutSpec.EDIT_MICRO_SWITCH_VISUAL_DP.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.pbr_btn_edit_well),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
            Image(
                painter = painterResource(
                    id = if (isBackEditing) {
                        R.drawable.pbr_btn_edit_keycap_active
                    } else {
                        R.drawable.pbr_btn_edit_keycap_idle
                    },
                ),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = pressScaleState.value
                        scaleX = s
                        scaleY = s
                        translationY = pressSinkDpState.value.toPx()
                    },
            )
        }
    }
}

/**
 * Round 36 46dp 极简 PBR 精密细条磁带（三段式工业布局 + 3 张新 PBR 贴图）：
 * - 外壳：`pbr_cassette_strip_shell`（暖枪灰阳极氧化拉丝铝细条机身）；
 * - 左侧：38dp 凹槽内嵌 34dp 立体物理圆钮（无音频/录音态赤陶红 `#C63D2D`，有音频态拉丝银播放/暂停，+1.5dp 行程）+ 4dp 钻孔微 LED；
 * - 中段：24dp 高内陷烟熏亚克力观察窗（叠加 `pbr_cassette_strip_glass` 38° 斜向折光）+ 左右 16dp `pbr_cassette_micro_reel` 旋转微卷轴 + 1.5dp 深氧化铁磁带丝 + 右侧 `tnum` 时长读数；
 * - 右侧：有音频时显示 28dp 纯图标物理重录微键（无文字，两段式触觉）。
 */
@Composable
private fun PostcardCassetteTapeDeck(
    cassettePhase: CassetteDeckPhase,
    reelAngleDegProvider: () -> Float = { 0f },
    vuLevelProvider: (Int) -> Float = { 0.14f },
    elapsedMs: Long,
    totalDurationMs: Long,
    hasVoiceMemo: Boolean,
    onToggleRecord: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onReRecordOrDeleteVoice: () -> Unit,
    tactile: TactileEngine? = null,
    useInstantDeckSnap: Boolean = false,
    voiceDeleteGuardState: VoiceDeleteGuardState = VoiceDeleteGuardState.IDLE,
    modifier: Modifier = Modifier,
) {
    val isRecording = cassettePhase == CassetteDeckPhase.RECORDING
    val isPlaying = cassettePhase == CassetteDeckPhase.PLAYING
    val isVoiceDeleteArmed = hasVoiceMemo && !isRecording && voiceDeleteGuardState == VoiceDeleteGuardState.ARMED_CONFIRM

    // 停播 180ms 飞轮惯性滑行偏角（仅在 graphicsLayer 延迟读值，零重组、零常驻协程，降动效态瞬停）
    val reelCoastOffsetDeg = remember { Animatable(0f) }
    var wasPlaying by remember { mutableStateOf(isPlaying) }
    LaunchedEffect(isPlaying, useInstantDeckSnap) {
        val stoppedFromPlaying = wasPlaying && !isPlaying
        wasPlaying = isPlaying
        val coastDeltaDeg = resolveCassetteStopCoastDeltaDeg(useInstantDeckSnap = useInstantDeckSnap)
        if (stoppedFromPlaying && coastDeltaDeg > 0f) {
            reelCoastOffsetDeg.animateTo(
                targetValue = reelCoastOffsetDeg.value + coastDeltaDeg,
                animationSpec = tween(
                    durationMillis = CASSETTE_STOP_COAST_DURATION_MS,
                    easing = FastOutSlowInEasing,
                ),
            )
        }
    }

    // 录音中柔和呼吸红灯动画（保留 State 引用在 graphicsLayer 阶段延迟读值，零重组）
    val recBlinkTransition = rememberInfiniteTransition(label = "cassette_rec_led")
    val recLedAlphaState = recBlinkTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 620, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "cassette_rec_led_alpha",
    )

    val timerDisplay = CassetteRecordingCountdownSpec.resolveTimerDisplay(
        isRecording = isRecording,
        isPlaying = isPlaying,
        hasVoiceMemo = hasVoiceMemo,
        elapsedMs = elapsedMs,
        totalDurationMs = totalDurationMs,
    )

    // 60 秒录音末段 5 秒（55s..60s）每跨越 1 个整数剩余秒触发一次轻触觉 HapticCue.TICK（严格去重、绝对零音频防串音）
    var lastCountdownTickSec by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(isRecording, timerDisplay.remainingCountdownSec) {
        val currentSec = timerDisplay.remainingCountdownSec
        if (!isRecording || currentSec == null) {
            lastCountdownTickSec = null
        } else if (
            CassetteRecordingCountdownSpec.shouldTriggerCountdownTick(
                isRecording = isRecording,
                remainingCountdownSec = currentSec,
                lastTickedRemainingSec = lastCountdownTickSec,
            )
        ) {
            lastCountdownTickSec = currentSec
            tactile?.haptic(HapticCue.TICK)
        }
    }

    val handlePrimaryToggle: () -> Unit = {
        if (hasVoiceMemo && !isRecording) {
            onTogglePlayPause()
        } else {
            onToggleRecord()
        }
    }
    val windowContentDesc = resolveCassetteWindowContentDescription(
        hasVoiceMemo = hasVoiceMemo,
        isRecording = isRecording,
        isPlaying = isPlaying,
    )

    val stripShape = RoundedCornerShape(PbrAssetLayoutSpec.CASSETTE_STRIP_CORNER_DP.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(PbrAssetLayoutSpec.CASSETTE_STRIP_HEIGHT_DP.dp)
            .clip(stripShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}, // 吞掉磁带细条区域点击，避免误触翻面
            ),
    ) {
        // 1. 暖枪灰/阳极氧化拉丝铝极简细长机身 PBR 底图
        Image(
            painter = painterResource(id = R.drawable.pbr_cassette_strip_shell),
            contentDescription = "极简细条磁带机身",
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )

        // 2. 三段式精密工业布局（校准左右内边距 8dp 与段间 6dp，确保光学居中且为 360dp 窄屏释放观察窗宽度）
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PostcardBackAllStatesLayoutSpec.STRIP_SECTION_GAP_DP.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = PostcardBackAllStatesLayoutSpec.STRIP_HORIZONTAL_PADDING_DP.dp),
        ) {
            // === 左侧：38dp 凹槽内嵌 34dp 立体物理圆钮 + 4dp 钻孔微 LED ===
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PostcardBackAllStatesLayoutSpec.PRIMARY_TO_LED_GAP_DP.dp),
            ) {
                CassetteStripPrimaryRoundButton(
                    isRecording = isRecording,
                    isPlaying = isPlaying,
                    hasVoiceMemo = hasVoiceMemo,
                    tactile = tactile,
                    onClick = handlePrimaryToggle,
                )

                // 4dp 钻孔录/放微 LED
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(6.dp),
                ) {
                    if (isRecording || isPlaying) {
                        val glowColor = if (isRecording) Color(0xFFDF442E) else Color(0xFFE2A84B)
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .graphicsLayer {
                                    alpha = if (isRecording) recLedAlphaState.value else 0.9f
                                }
                                .background(
                                    brush = Brush.radialGradient(
                                        colors = listOf(glowColor.copy(alpha = 0.52f), Color.Transparent),
                                    ),
                                    shape = CircleShape,
                                ),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .graphicsLayer {
                                alpha = if (isRecording) recLedAlphaState.value else 1f
                            }
                            .clip(CircleShape)
                            .background(
                                when {
                                    isRecording -> Color(0xFFE64833)
                                    isPlaying -> Color(0xFFE5AE52)
                                    hasVoiceMemo -> Color(0xFF7CA36C)
                                    else -> Color(0xFF6B655D)
                                },
                            ),
                    )
                }
            }

            // === 中段：26dp 高内陷烟熏亚克力观察窗（自适应 360dp 窄屏与 1.35× 大字号，卷轴/波形/tnum 时间码光学垂直居中） ===
            val windowShape = RoundedCornerShape(PostcardBackAllStatesLayoutSpec.WINDOW_CORNER_DP.dp)
            val triggerWindowPrimaryAction: () -> Unit = {
                val acousticPolicy = resolveCassettePrimaryAcousticPolicy(
                    hasVoiceMemo = hasVoiceMemo,
                    isRecording = isRecording,
                    isPlaying = isPlaying,
                )
                val latchSound = acousticPolicy.sound
                if (latchSound != null) {
                    tactile?.feedback(latchSound, acousticPolicy.haptic, volume = acousticPolicy.volume)
                } else {
                    tactile?.haptic(acousticPolicy.haptic)
                }
                handlePrimaryToggle()
            }
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .height(PostcardBackAllStatesLayoutSpec.WINDOW_HEIGHT_DP.dp)
                    .clip(windowShape)
                    .background(Color(0xFF1A1715))
                    .border(
                        width = 0.6.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                Color(0xFF0E0C0A).copy(alpha = 0.85f),
                                Color(0xFF6F685F).copy(alpha = 0.42f),
                            ),
                        ),
                        shape = windowShape,
                    )
                    .semantics(mergeDescendants = true) {
                        contentDescription = windowContentDesc
                        role = Role.Button
                        selected = isRecording || isPlaying
                    }
                    .pointerInput(hasVoiceMemo, isRecording, isPlaying, tactile) {
                        detectTapGestures(
                            onTap = { tapOffset ->
                                val inWindowBounds = tapOffset.x in 0f..size.width.toFloat() &&
                                    tapOffset.y in 0f..size.height.toFloat()
                                if (inWindowBounds) {
                                    triggerWindowPrimaryAction()
                                }
                            },
                        )
                    },
            ) {
                val windowLayout = PostcardBackAllStatesLayoutSpec.resolveWindowContentLayout(
                    windowWidthDp = maxWidth.value,
                )
                val reelSizeDp = if (windowLayout.usesFullMicroReel) {
                    PbrAssetLayoutSpec.CASSETTE_MICRO_REEL_DP.dp
                } else {
                    windowLayout.reelSizeDp.dp
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(windowLayout.contentGapDp.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = windowLayout.horizontalPaddingDp.dp),
                ) {
                    // 左微卷轴 + 深氧化铁磁带丝/实时电平脉动 + （宽裕态）右微卷轴
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.pbr_cassette_micro_reel),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(reelSizeDp)
                                .graphicsLayer { rotationZ = reelAngleDegProvider() + reelCoastOffsetDeg.value },
                        )

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        ) {
                            // 1.5dp 深氧化铁磁带丝（绝对垂直居中）
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.5.dp)
                                    .background(Color(0xFF563A2A)),
                            )
                            // 录/放态微弱实时电平脉动（光学居中对齐磁带丝，graphicsLayer 延迟读值零重组）
                            if (isRecording || isPlaying) {
                                val vuBarColor = if (isRecording) {
                                    Color(0xFFE0533C).copy(alpha = 0.82f)
                                } else {
                                    Color(0xFFE2A84B).copy(alpha = 0.78f)
                                }
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(
                                        windowLayout.vuBarGapDp.dp,
                                        Alignment.CenterHorizontally,
                                    ),
                                    modifier = Modifier
                                        .height(PostcardBackAllStatesLayoutSpec.WINDOW_VU_HEIGHT_DP.dp)
                                        .offset(y = (-PostcardBackAllStatesLayoutSpec.WINDOW_VU_OPTICAL_LIFT_DP).dp),
                                ) {
                                    for (barIndex in 0 until windowLayout.vuBarCount) {
                                        val sampleIndex = (barIndex * 14 / windowLayout.vuBarCount.coerceAtLeast(1))
                                            .coerceIn(0, 13)
                                        Box(
                                            modifier = Modifier
                                                .width(PostcardBackAllStatesLayoutSpec.WINDOW_VU_BAR_WIDTH_DP.dp)
                                                .fillMaxHeight()
                                                .graphicsLayer {
                                                    val rawSample = vuLevelProvider(sampleIndex)
                                                    scaleY = (if (rawSample.isFinite()) rawSample else 0.14f)
                                                        .coerceIn(0.12f, 1f)
                                                    transformOrigin = TransformOrigin(0.5f, 1f)
                                                }
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(vuBarColor),
                                        )
                                    }
                                }
                            }
                        }

                        if (windowLayout.showRightReel) {
                            Image(
                                painter = painterResource(id = R.drawable.pbr_cassette_micro_reel),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(reelSizeDp)
                                    .graphicsLayer {
                                        rotationZ = PostcardFlipAndCassetteContract.computeRightReelAngleDeg(reelAngleDegProvider()) +
                                            reelCoastOffsetDeg.value
                                    },
                            )
                        }
                    }

                    // 右侧等宽 tnum 时长读数（武装待确认态原位切换暖赤陶红「再点确认」，显式 lineHeight + includeFontPadding=false 保证零跳动）
                    Text(
                        text = if (isVoiceDeleteArmed) VoiceDeleteGuardContract.ARMED_WINDOW_HINT_TEXT else timerDisplay.text,
                        color = if (isVoiceDeleteArmed) {
                            Color(VoiceDeleteGuardContract.ARMED_WINDOW_LABEL_ARGB)
                        } else {
                            Color(timerDisplay.textColorArgb)
                        },
                        fontSize = PostcardBackAllStatesLayoutSpec.WINDOW_TIMER_FONT_SIZE_SP.sp,
                        lineHeight = PostcardBackAllStatesLayoutSpec.WINDOW_TIMER_LINE_HEIGHT_SP.sp,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = if (isVoiceDeleteArmed) FontWeight.SemiBold else FontWeight.Medium,
                        style = TextStyle(
                            fontFeatureSettings = "tnum",
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // 烟熏亚克力窗左内壁 18.dp LED 侧向微光漫射层（录音暖红 #D93B26 / 播放暖绿 #4CAF72，峰值 0.16f，零重组）
                if (isRecording || isPlaying) {
                    val baseGlowColor = Color(
                        if (isRecording) {
                            CassetteWindowLedGlowSpec.RECORDING_GLOW_ARGB
                        } else {
                            CassetteWindowLedGlowSpec.PLAYING_GLOW_ARGB
                        },
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(CassetteWindowLedGlowSpec.GLOW_WIDTH_DP.dp)
                            .fillMaxHeight()
                            .graphicsLayer {
                                val glowState = CassetteWindowLedGlowSpec.resolve(
                                    phase = cassettePhase,
                                    recordingPulseFactor = recLedAlphaState.value,
                                    useInstantDeckSnap = useInstantDeckSnap,
                                )
                                alpha = if (glowState.peakAlpha > 0f) {
                                    (glowState.effectiveAlpha / glowState.peakAlpha).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                            }
                            .drawWithCache {
                                val glowBrush = Brush.horizontalGradient(
                                    0.0f to baseGlowColor.copy(alpha = CassetteWindowLedGlowSpec.PEAK_ALPHA),
                                    0.45f to baseGlowColor.copy(alpha = CassetteWindowLedGlowSpec.PEAK_ALPHA * 0.42f),
                                    1.0f to baseGlowColor.copy(alpha = 0f),
                                )
                                onDrawBehind {
                                    drawRect(brush = glowBrush)
                                }
                            },
                    )
                }

                // 38° 斜向烟熏亚克力玻璃折光 PBR 覆盖层
                Image(
                    painter = painterResource(id = R.drawable.pbr_cassette_strip_glass),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // === 右侧：有音频时显示 28dp 纯图标物理重录微键（无文字，两段式防误删确认触觉） ===
            if (hasVoiceMemo && !isRecording) {
                CassetteStripReRecordMicroButton(
                    tactile = tactile,
                    onClick = onReRecordOrDeleteVoice,
                    isReducedMotion = useInstantDeckSnap,
                    isDeleteArmed = isVoiceDeleteArmed,
                )
            }
        }
    }
}

/**
 * 极简细条磁带左侧 38dp 凹槽 + 34dp 立体物理录/播圆钮（+1.5dp 行程，零重组 graphicsLayer 动效）。
 */
@Composable
private fun CassetteStripPrimaryRoundButton(
    isRecording: Boolean,
    isPlaying: Boolean,
    hasVoiceMemo: Boolean,
    tactile: TactileEngine?,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var wasPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isPressed) {
        if (isPressed && !wasPressed) {
            tactile?.haptic(HapticCue.TICK)
        }
        wasPressed = isPressed
    }
    val depressed = isPressed || isRecording
    val pressOffsetYState = animateDpAsState(
        targetValue = if (depressed) CassettePrimaryKeyRecessShadowSpec.PRESS_TRAVEL_DP.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.64f, stiffness = 700f),
        label = "strip_primary_btn_y",
    )
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.64f, stiffness = 700f),
        label = "strip_primary_btn_scale",
    )
    val recessShadowProgressState: State<Float> = animateFloatAsState(
        targetValue = if (depressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.64f, stiffness = 700f),
        label = "strip_primary_recess_shadow",
    )

    val isRecordStyle = !hasVoiceMemo || isRecording
    val contentDesc = when {
        isRecording -> "停止录音"
        isPlaying -> "暂停播放"
        hasVoiceMemo -> "播放录音"
        else -> "开始录音"
    }

    // 38dp 精密金属凹槽
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF1D1A18), Color(0xFF332F2B)),
                ),
            )
            .border(
                width = 0.6.dp,
                brush = Brush.verticalGradient(
                    listOf(Color(0xFF12100E), Color(0xFF6B655D).copy(alpha = 0.62f)),
                ),
                shape = CircleShape,
            )
            .semantics {
                contentDescription = contentDesc
                role = Role.Button
                selected = isRecording || isPlaying
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    val acousticPolicy = resolveCassettePrimaryAcousticPolicy(
                        hasVoiceMemo = hasVoiceMemo,
                        isRecording = isRecording,
                        isPlaying = isPlaying,
                    )
                    val latchSound = acousticPolicy.sound
                    if (latchSound != null) {
                        tactile?.feedback(latchSound, acousticPolicy.haptic, volume = acousticPolicy.volume)
                    } else {
                        tactile?.haptic(acousticPolicy.haptic)
                    }
                    onClick()
                },
            ),
    ) {
        // 按压下陷时凹槽内壁柔和暖暗影收紧层（经 State<Float> 延迟读取，峰值 alpha = 0.08f，零重组）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val shadowAlpha = CassettePrimaryKeyRecessShadowSpec.resolveRecessShadowAlpha(
                        pressFraction = recessShadowProgressState.value,
                    )
                    alpha = if (CassettePrimaryKeyRecessShadowSpec.RECESS_SHADOW_MAX_ALPHA > 0f) {
                        (shadowAlpha / CassettePrimaryKeyRecessShadowSpec.RECESS_SHADOW_MAX_ALPHA).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                }
                .drawWithCache {
                    val warmShadowColor = Color(CassettePrimaryKeyRecessShadowSpec.RECESS_SHADOW_WARM_ARGB)
                    val innerWallShadowBrush = Brush.verticalGradient(
                        0.0f to warmShadowColor.copy(alpha = CassettePrimaryKeyRecessShadowSpec.RECESS_SHADOW_MAX_ALPHA),
                        0.55f to warmShadowColor.copy(alpha = CassettePrimaryKeyRecessShadowSpec.RECESS_SHADOW_MAX_ALPHA * 0.65f),
                        1.0f to warmShadowColor.copy(alpha = CassettePrimaryKeyRecessShadowSpec.RECESS_SHADOW_MAX_ALPHA * 0.25f),
                    )
                    onDrawBehind {
                        drawCircle(brush = innerWallShadowBrush)
                    }
                },
        )

        // 34dp 立体物理圆钮（无音频/录音态为赤陶红 #C63D2D，有音频态为拉丝银）
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .graphicsLayer {
                    translationY = pressOffsetYState.value.toPx()
                    val s = pressScaleState.value
                    scaleX = s
                    scaleY = s
                }
                .shadow(
                    elevation = if (depressed) 0.6.dp else 2.5.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.45f),
                    spotColor = Color.Black.copy(alpha = 0.58f),
                )
                .clip(CircleShape)
                .background(
                    if (isRecordStyle) {
                        Brush.verticalGradient(
                            listOf(Color(0xFFD85240), Color(0xFFC63D2D), Color(0xFF9B2C1F)),
                        )
                    } else {
                        Brush.verticalGradient(
                            listOf(Color(0xFFF3EFE8), Color(0xFFD7D0C5), Color(0xFFB5ADA0)),
                        )
                    },
                )
                .border(
                    width = 0.75.dp,
                    brush = Brush.verticalGradient(
                        if (isRecordStyle) {
                            listOf(Color(0xFFFFB8AC).copy(alpha = 0.62f), Color(0xFF6D1B12).copy(alpha = 0.80f))
                        } else {
                            listOf(Color.White.copy(alpha = 0.88f), Color(0xFF7B7368).copy(alpha = 0.72f))
                        },
                    ),
                    shape = CircleShape,
                ),
        ) {
            when {
                isRecording -> {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFFFFF6F2)),
                    )
                }
                !hasVoiceMemo -> {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFFF3EE).copy(alpha = 0.92f)),
                    )
                }
                isPlaying -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.5.dp)) {
                        Box(
                            modifier = Modifier
                                .size(width = 2.6.dp, height = 9.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(Color(0xFF2B2520)),
                        )
                        Box(
                            modifier = Modifier
                                .size(width = 2.6.dp, height = 9.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(Color(0xFF2B2520)),
                        )
                    }
                }
                else -> {
                    Icon(
                        imageVector = MuseumVectorIcons.PlayTriangle,
                        contentDescription = null,
                        tint = Color(0xFF2B2520),
                        modifier = Modifier
                            .size(13.dp)
                            .offset(x = 1.dp),
                    )
                }
            }
        }
    }
}

/**
 * 极简细条磁带右侧 28dp 纯图标物理重录微键（无文字，凹槽 + 立体微键帽，两段式触觉）。
 */
@Composable
private fun CassetteStripReRecordMicroButton(
    tactile: TactileEngine?,
    onClick: () -> Unit,
    isReducedMotion: Boolean = false,
    isDeleteArmed: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var wasPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isPressed) {
        if (isPressed && !wasPressed) {
            tactile?.haptic(HapticCue.TICK)
        }
        wasPressed = isPressed
    }
    val pressOffsetYState = animateDpAsState(
        targetValue = if (isPressed) 1.5.dp else 0.dp,
        animationSpec = if (isReducedMotion) snap() else spring(dampingRatio = 0.64f, stiffness = 700f),
        label = "strip_rerecord_btn_y",
    )
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = if (isReducedMotion) snap() else spring(dampingRatio = 0.64f, stiffness = 700f),
        label = "strip_rerecord_btn_scale",
    )
    val recessShadowProgressState: State<Float> = animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = if (isReducedMotion) snap() else spring(dampingRatio = 0.64f, stiffness = 700f),
        label = "strip_rerecord_recess_shadow",
    )
    // 待确认武装态微脉冲边框透明度（保留 State 引用在 drawWithCache 内延迟读取，零重组；降动效态保持静态光环不闪烁）
    val armedPulseAlphaState: State<Float>? = if (isDeleteArmed && !isReducedMotion) {
        val armedPulseTransition = rememberInfiniteTransition(label = "strip_rerecord_armed_pulse")
        armedPulseTransition.animateFloat(
            initialValue = VoiceDeleteGuardContract.ARMED_RING_PULSE_ALPHA_MIN,
            targetValue = VoiceDeleteGuardContract.ARMED_RING_PULSE_ALPHA_MAX,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = VoiceDeleteGuardContract.ARMED_PULSE_HALF_DURATION_MS,
                    easing = FastOutSlowInEasing,
                ),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "strip_rerecord_armed_pulse_alpha",
        )
    } else {
        null
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF1D1A18), Color(0xFF332F2B)),
                ),
            )
            .drawWithCache {
                val strokePx = PostcardBackStockAndReRecordKeySpec.RERECORD_WELL_BEVEL_WIDTH_DP.dp.toPx()
                val bevelRadius = ((size.minDimension - strokePx) * 0.5f).coerceAtLeast(0f)
                val wellBevelStroke = Stroke(width = strokePx)
                val wellBevelBrush = Brush.verticalGradient(
                    listOf(
                        Color(PostcardBackStockAndReRecordKeySpec.RERECORD_WELL_TOP_SHADOW_ARGB)
                            .copy(alpha = PostcardBackStockAndReRecordKeySpec.RERECORD_WELL_TOP_SHADOW_ALPHA),
                        Color(PostcardBackStockAndReRecordKeySpec.RERECORD_WELL_BOTTOM_LIGHT_ARGB)
                            .copy(alpha = PostcardBackStockAndReRecordKeySpec.RERECORD_WELL_BOTTOM_LIGHT_ALPHA),
                    ),
                )
                val armedStrokePx = VoiceDeleteGuardContract.ARMED_RING_STROKE_DP.dp.toPx()
                val armedRingRadius = ((size.minDimension - armedStrokePx) * 0.5f).coerceAtLeast(0f)
                val armedRingStroke = Stroke(width = armedStrokePx)
                val armedRingColor = Color(VoiceDeleteGuardContract.ARMED_RING_COLOR_ARGB)
                val warmShadowColor = Color(PostcardBackStockAndReRecordKeySpec.RERECORD_RECESS_SHADOW_WARM_ARGB)
                val recessShadowBrush = Brush.verticalGradient(
                    0.0f to warmShadowColor.copy(alpha = PostcardBackStockAndReRecordKeySpec.RERECORD_RECESS_SHADOW_MAX_ALPHA),
                    0.55f to warmShadowColor.copy(alpha = PostcardBackStockAndReRecordKeySpec.RERECORD_RECESS_SHADOW_MAX_ALPHA * 0.65f),
                    1.0f to warmShadowColor.copy(alpha = PostcardBackStockAndReRecordKeySpec.RERECORD_RECESS_SHADOW_MAX_ALPHA * 0.25f),
                )
                onDrawWithContent {
                    drawContent()
                    val shadowAlpha = PostcardBackStockAndReRecordKeySpec.resolveReRecordRecessShadowAlpha(
                        pressFraction = recessShadowProgressState.value,
                    )
                    if (shadowAlpha > 0f && PostcardBackStockAndReRecordKeySpec.RERECORD_RECESS_SHADOW_MAX_ALPHA > 0f) {
                        val normalizedAlpha = (shadowAlpha / PostcardBackStockAndReRecordKeySpec.RERECORD_RECESS_SHADOW_MAX_ALPHA)
                            .coerceIn(0f, 1f)
                        drawCircle(brush = recessShadowBrush, alpha = normalizedAlpha)
                    }
                    if (bevelRadius > 0f) {
                        drawCircle(
                            brush = wellBevelBrush,
                            radius = bevelRadius,
                            style = wellBevelStroke,
                        )
                    }
                    if (isDeleteArmed && armedRingRadius > 0f) {
                        val ringAlpha = armedPulseAlphaState?.value
                            ?: VoiceDeleteGuardContract.ARMED_RING_REDUCED_MOTION_ALPHA
                        drawCircle(
                            color = armedRingColor,
                            radius = armedRingRadius,
                            alpha = ringAlpha.coerceIn(0f, 1f),
                            style = armedRingStroke,
                        )
                    }
                }
            }
            .semantics {
                contentDescription = VoiceDeleteGuardContract.resolveContentDescription(isDeleteArmed)
                role = Role.Button
                selected = isDeleteArmed
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    val acousticPolicy = resolveCassetteReRecordAcousticPolicy()
                    val cue = if (isDeleteArmed) HapticCue.CONFIRM else HapticCue.TICK
                    val tickSound = acousticPolicy.sound
                    if (tickSound != null) {
                        tactile?.feedback(tickSound, cue, volume = acousticPolicy.volume)
                    } else {
                        tactile?.haptic(cue)
                    }
                    onClick()
                },
            ),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    translationY = pressOffsetYState.value.toPx()
                    val s = pressScaleState.value
                    scaleX = s
                    scaleY = s
                }
                .clip(CircleShape)
                .background(
                    if (isDeleteArmed) {
                        Brush.verticalGradient(
                            listOf(
                                Color(VoiceDeleteGuardContract.ARMED_KEYCAP_TOP_ARGB),
                                Color(VoiceDeleteGuardContract.ARMED_KEYCAP_BOTTOM_ARGB),
                            ),
                        )
                    } else {
                        Brush.verticalGradient(
                            listOf(Color(0xFF56504A), Color(0xFF3A3530)),
                        )
                    },
                )
                .border(
                    width = 0.6.dp,
                    brush = Brush.verticalGradient(
                        if (isDeleteArmed) {
                            listOf(Color(0xFFFFC1B4).copy(alpha = 0.72f), Color(0xFF6B1E11).copy(alpha = 0.85f))
                        } else {
                            listOf(Color(0xFFA8A096).copy(alpha = 0.55f), Color(0xFF1B1815).copy(alpha = 0.80f))
                        },
                    ),
                    shape = CircleShape,
                ),
        ) {
            Icon(
                imageVector = MuseumVectorIcons.Delete,
                contentDescription = null,
                tint = if (isDeleteArmed) Color(VoiceDeleteGuardContract.ARMED_ICON_TINT_ARGB) else Color(0xFFE08C77),
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

internal const val POSTCARD_BACK_ANTI_MISFLIP_PAD_TOP_DP: Float = 16f
internal const val POSTCARD_BACK_ANTI_MISFLIP_PAD_HORIZONTAL_DP: Float = 16f
internal const val POSTCARD_BACK_ANTI_MISFLIP_PAD_BOTTOM_DP: Float = 16f

/** 背面微缩磁带条主控圆钮播放/暂停机械锁扣音量（VELVET_LATCH）。 */
internal const val CASSETTE_PRIMARY_LATCH_VOLUME: Float = 0.56f

/** 背面微缩磁带条次级重录微键机械刻度音量（DIAL_TICK）。 */
internal const val CASSETTE_RERECORD_TICK_VOLUME: Float = 0.46f

/** 停播微卷轴飞轮惯性滑行角度增量（度）与减速时长（毫秒）。 */
internal const val CASSETTE_STOP_COAST_DEG: Float = 16f
internal const val CASSETTE_STOP_COAST_DURATION_MS: Int = 180

/**
 * 背面微缩磁带条机械按键声学与触觉策略契约（纯 Kotlin 不可变数据）：
 * - [sound] 为 `null` 时严格静音，仅触发触觉，彻底杜绝录音启动/停止时的麦克风串音；
 * - [haptic] 指定触觉原语；
 * - [volume] 指定机械音效增益（静音态恒为 `0f`）。
 */
internal data class CassetteButtonAcousticPolicy(
    val sound: MechanicalSound?,
    val haptic: HapticCue,
    val volume: Float,
)

/**
 * 解析主控圆钮的防串音机械声学策略：
 * - 播放/暂停态（`hasVoiceMemo && !isRecording`）：`VELVET_LATCH` @ `0.56f` + `HapticCue.CLICK`；
 * - 开始录音或录音中停录态（`!hasVoiceMemo || isRecording`）：严格静音（`sound = null, volume = 0f`），仅 `HapticCue.CLICK`。
 */
internal fun resolveCassettePrimaryAcousticPolicy(
    hasVoiceMemo: Boolean,
    isRecording: Boolean,
    isPlaying: Boolean,
): CassetteButtonAcousticPolicy {
    val isPlaybackToggle = hasVoiceMemo && !isRecording
    return if (isPlaybackToggle) {
        CassetteButtonAcousticPolicy(
            sound = MechanicalSound.VELVET_LATCH,
            haptic = HapticCue.CLICK,
            volume = CASSETTE_PRIMARY_LATCH_VOLUME,
        )
    } else {
        CassetteButtonAcousticPolicy(
            sound = null,
            haptic = HapticCue.CLICK,
            volume = 0f,
        )
    }
}

/**
 * 解析次级重录微键的机械声学策略：`DIAL_TICK` @ `0.46f` + `HapticCue.CLICK`。
 */
internal fun resolveCassetteReRecordAcousticPolicy(): CassetteButtonAcousticPolicy =
    CassetteButtonAcousticPolicy(
        sound = MechanicalSound.DIAL_TICK,
        haptic = HapticCue.CLICK,
        volume = CASSETTE_RERECORD_TICK_VOLUME,
    )

/**
 * 解析停播瞬间微卷轴飞轮惯性滑行角度增量：
 * - 正常动效态返回 [CASSETTE_STOP_COAST_DEG]（`16f`）；
 * - 系统降动效态（`useInstantDeckSnap == true`）返回 `0f` 瞬停。
 */
internal fun resolveCassetteStopCoastDeltaDeg(useInstantDeckSnap: Boolean): Float =
    if (useInstantDeckSnap) 0f else CASSETTE_STOP_COAST_DEG

/**
 * 烟熏亚克力磁带窗左内壁 LED 侧向微光漫射状态（纯 Kotlin 不可变数据）：
 * - [colorArgb]：微光色相（录音态暖红 `0xFFD93B26L`，播放态暖绿 `0xFF4CAF72L`，空闲态 `0L`）；
 * - [widthDp]：水平漫射宽度（恒为 `18f` dp）；
 * - [peakAlpha]：左内壁峰值透明度（恒为 `0.16f`）；
 * - [effectiveAlpha]：结合当前脉冲系数与降动效策略后的有效峰值透明度（空闲态恒为 `0f`）；
 * - [isVisible]：是否需要渲染微光层（空闲态恒为 `false`）。
 */
internal data class CassetteWindowLedGlowState(
    val colorArgb: Long,
    val widthDp: Float,
    val peakAlpha: Float,
    val effectiveAlpha: Float,
    val isVisible: Boolean,
)

/**
 * 46.dp 极简 PBR 细条磁带机烟熏亚克力窗内壁 LED 侧向微光漫射纯 Kotlin 契约（供 JVM 单测校验）：
 * - 录音态：暖红 `#D93B26`，随 LED 呼吸脉冲在左内壁峰值 `0.16f` 内平滑联动，系统降动效态保持稳定 `0.16f`；
 * - 播放态：暖绿 `#4CAF72`，稳定保持左内壁峰值 `0.16f` 向右自然衰减至 `0f`；
 * - 空闲/暂停/异常态：有效透明度恒为 `0f`，不触发渲染。
 */
internal object CassetteWindowLedGlowSpec {
    const val RECORDING_GLOW_ARGB: Long = 0xFFD93B26L
    const val PLAYING_GLOW_ARGB: Long = 0xFF4CAF72L
    const val GLOW_WIDTH_DP: Float = 18f
    const val PEAK_ALPHA: Float = 0.16f

    fun resolve(
        phase: CassetteDeckPhase,
        recordingPulseFactor: Float = 1f,
        useInstantDeckSnap: Boolean = false,
    ): CassetteWindowLedGlowState {
        val safePulse = if (recordingPulseFactor.isFinite()) {
            recordingPulseFactor.coerceIn(0f, 1f)
        } else {
            1f
        }
        return when (phase) {
            CassetteDeckPhase.RECORDING -> {
                val factor = if (useInstantDeckSnap) 1f else safePulse
                val alpha = (PEAK_ALPHA * factor).coerceIn(0f, PEAK_ALPHA)
                CassetteWindowLedGlowState(
                    colorArgb = RECORDING_GLOW_ARGB,
                    widthDp = GLOW_WIDTH_DP,
                    peakAlpha = PEAK_ALPHA,
                    effectiveAlpha = alpha,
                    isVisible = alpha > 0f,
                )
            }
            CassetteDeckPhase.PLAYING -> CassetteWindowLedGlowState(
                colorArgb = PLAYING_GLOW_ARGB,
                widthDp = GLOW_WIDTH_DP,
                peakAlpha = PEAK_ALPHA,
                effectiveAlpha = PEAK_ALPHA,
                isVisible = true,
            )
            else -> CassetteWindowLedGlowState(
                colorArgb = 0L,
                widthDp = GLOW_WIDTH_DP,
                peakAlpha = PEAK_ALPHA,
                effectiveAlpha = 0f,
                isVisible = false,
            )
        }
    }
}

/**
 * 左侧实体金属圆键按压下陷与凹槽内壁暖暗影收紧纯 Kotlin 契约（供 JVM 单测校验）：
 * - 按压键程：`1.8.dp`；
 * - 凹槽内壁暖暗影基色：`#140D08`，按下收紧峰值透明度 `0.08f`。
 */
internal object CassettePrimaryKeyRecessShadowSpec {
    const val PRESS_TRAVEL_DP: Float = 1.8f
    const val RECESS_SHADOW_WARM_ARGB: Long = 0xFF140D08L
    const val RECESS_SHADOW_MAX_ALPHA: Float = 0.08f

    fun resolveRecessShadowAlpha(pressFraction: Float): Float {
        if (!pressFraction.isFinite()) return 0f
        return (RECESS_SHADOW_MAX_ALPHA * pressFraction.coerceIn(0f, 1f))
            .coerceIn(0f, RECESS_SHADOW_MAX_ALPHA)
    }
}

/**
 * 46dp 极简磁带观察窗右侧时间码渲染快照（纯 Kotlin 不可变数据）：
 * - [text]：等宽 `tnum` 时间码字符串（常规 `MM:SS`、已录未知时长 `--:--`、录音末段 5 秒倒计 `-00:05`..`-00:01`）；
 * - [isCountdownWarning]：是否处于 60 秒录音末段 5 秒（`55_000L..60_000L`）硬件余量倒计预警态；
 * - [remainingCountdownSec]：倒计预警态剩余整秒（`5..1`），非倒计态为 `null`；
 * - [textColorArgb]：时间码显示色（空闲/播放 `#E6DCCE`、常规录音 `#F28572`、末段倒计暖朱红 `#E0523A`）。
 */
internal data class CassetteTimerDisplayState(
    val text: String,
    val isCountdownWarning: Boolean,
    val remainingCountdownSec: Int?,
    val textColorArgb: Long,
)

/**
 * Round 69 60 秒录音末段 5 秒（`55_000L..60_000L`）硬件余量倒计与每秒轻 `HapticCue.TICK` 纯 Kotlin 契约（零 Android/Compose 依赖）：
 * - 录音进行中且 `elapsedMs >= 55_000L` 时无缝切换为 `-00:05` → `-00:01` 与暖朱红 `#E0523A`，与左壁暖红 LED 呼应；
 * - 录音 `< 55_000L` 及播放/空闲态 100% 保持既有 `MM:SS` / `--:--` 与配色不变；
 * - [shouldTriggerCountdownTick] 严格按整数剩余秒（5→4→3→2→1）去重，确保每秒仅触发一次纯触觉 `HapticCue.TICK` 且绝对零音频。
 */
internal object CassetteRecordingCountdownSpec {
    const val MAX_RECORDING_DURATION_MS: Long = 60_000L
    const val COUNTDOWN_THRESHOLD_MS: Long = 55_000L
    const val COUNTDOWN_WINDOW_SECONDS: Int = 5

    const val NORMAL_IDLE_TEXT_ARGB: Long = 0xFFE6DCCEL
    const val NORMAL_RECORDING_TEXT_ARGB: Long = 0xFFF28572L
    const val COUNTDOWN_WARNING_TEXT_ARGB: Long = 0xFFE0523AL

    fun resolveTimerDisplay(
        isRecording: Boolean,
        isPlaying: Boolean,
        hasVoiceMemo: Boolean,
        elapsedMs: Long,
        totalDurationMs: Long,
    ): CassetteTimerDisplayState {
        if (isRecording) {
            val safeElapsed = elapsedMs.coerceAtLeast(0L)
            if (safeElapsed >= COUNTDOWN_THRESHOLD_MS) {
                val clampedMs = safeElapsed.coerceAtMost(MAX_RECORDING_DURATION_MS)
                val remainingSec = (((MAX_RECORDING_DURATION_MS - clampedMs + 999L) / 1000L).toInt())
                    .coerceIn(1, COUNTDOWN_WINDOW_SECONDS)
                return CassetteTimerDisplayState(
                    text = "-00:%02d".format(Locale.US, remainingSec),
                    isCountdownWarning = true,
                    remainingCountdownSec = remainingSec,
                    textColorArgb = COUNTDOWN_WARNING_TEXT_ARGB,
                )
            }
            return CassetteTimerDisplayState(
                text = formatTp7Time(safeElapsed),
                isCountdownWarning = false,
                remainingCountdownSec = null,
                textColorArgb = NORMAL_RECORDING_TEXT_ARGB,
            )
        }
        val displayTimeMs = when {
            isPlaying -> elapsedMs
            hasVoiceMemo -> totalDurationMs
            else -> 0L
        }
        val displayText = if (!isPlaying && hasVoiceMemo && displayTimeMs <= 0L) {
            "--:--"
        } else {
            formatTp7Time(displayTimeMs)
        }
        return CassetteTimerDisplayState(
            text = displayText,
            isCountdownWarning = false,
            remainingCountdownSec = null,
            textColorArgb = NORMAL_IDLE_TEXT_ARGB,
        )
    }

    fun shouldTriggerCountdownTick(
        isRecording: Boolean,
        remainingCountdownSec: Int?,
        lastTickedRemainingSec: Int?,
    ): Boolean {
        if (!isRecording || remainingCountdownSec == null) return false
        if (remainingCountdownSec !in 1..COUNTDOWN_WINDOW_SECONDS) return false
        return remainingCountdownSec != lastTickedRemainingSec
    }
}

/**
 * 格式化 46dp 极简磁带观察窗时间码的纯 Kotlin 便捷入口（委托至 [CassetteRecordingCountdownSpec.resolveTimerDisplay]）。
 */
internal fun formatCassetteTimerDisplay(
    isRecording: Boolean,
    isPlaying: Boolean,
    hasVoiceMemo: Boolean,
    elapsedMs: Long,
    totalDurationMs: Long = 0L,
): CassetteTimerDisplayState = CassetteRecordingCountdownSpec.resolveTimerDisplay(
    isRecording = isRecording,
    isPlaying = isPlaying,
    hasVoiceMemo = hasVoiceMemo,
    elapsedMs = elapsedMs,
    totalDurationMs = totalDurationMs,
)

/**
 * 解析 46dp 极简磁带烟熏亚克力观察窗四态无障碍语义文案。
 */
internal fun resolveCassetteWindowContentDescription(
    hasVoiceMemo: Boolean,
    isRecording: Boolean,
    isPlaying: Boolean,
): String = when {
    isRecording -> "轻点观察窗停止录音"
    isPlaying -> "轻点观察窗暂停播放"
    hasVoiceMemo -> "轻点观察窗播放语音"
    else -> "轻点观察窗录制语音"
}

private fun readCassetteSystemAnimatorDurationScale(context: Context): Float {
    return runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE,
        )
    }.getOrDefault(ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE)
}

/**
 * 明信片背面锯齿邮票在 3D 翻面角度下的接触微影状态（纯 Kotlin 不可变数据）：
 * - [offsetXDp]：水平接触投影微移（`[-0.6f, +0.6f]` dp），静止 `0°` / `180°` 严格归零；
 * - [densityMultiplier]：柔和阴影浓度倍率（`[0.85f, 1.15f]`），静止 `0°` / `180°` 严格为 `1.0f`；
 * - [primaryLayerAlpha]：主 `1.2.dp` 接触影层透明度（`[0.85f, 1.0f]`）；
 * - [boostLayerAlpha]：斜角受光加深补偿层透明度（`[0.0f, 0.15f]`），静止及减淡侧严格为 `0f`，使有效总浓度精确覆盖 `0.85f..1.15f`。
 */
internal data class PostcardBackStampShadowState(
    val offsetXDp: Float,
    val densityMultiplier: Float,
    val primaryLayerAlpha: Float,
    val boostLayerAlpha: Float,
)

/**
 * Round 43 明信片背面微距材质契约（纯 Kotlin，零 Android/Compose 依赖，供 JVM 单元测试校验）：
 * 1. 邮戳油墨与暖棉纸纤维微融参数：`BlendMode.Multiply` + `CompositingStrategy.Offscreen` + `0.88f` 吸墨实度；
 * 2. 锯齿邮票 3D 翻面接触微影呼吸：静止 `0°`/`180°` 维持精致 `1.2.dp` 贴合接触影，斜角按 `sin(deltaFromBack)`
 *    产生克制的 `±0.6.dp` 水平投影微移与 `0.85f..1.15f` 柔和阴影浓度呼吸。
 */
internal object PostcardBackStampCraftContract {
    /** 邮戳油墨叠印在暖棉纸上的吸墨实度（`0.86f..0.90f` 区间，兼顾融纸感与文字波浪清晰度）。 */
    const val POSTMARK_INK_ABSORPTION_ALPHA: Float = 0.88f

    /** `pbr_postcard_stamp_frame` 左侧纯邮戳区与右侧锯齿邮票纸框的水平分界比例（邮票左齿孔始于 0.42）。 */
    const val POSTMARK_STAMP_SPLIT_FRACTION: Float = 0.418f

    /** 锯齿邮票静止态胶贴接触微影高度（dp）。 */
    const val STAMP_CONTACT_SHADOW_ELEVATION_DP: Float = 1.2f

    /** 3D 翻面斜角受光下的水平投影微移上限（`±0.6.dp`）。 */
    const val STAMP_SHADOW_MAX_OFFSET_X_DP: Float = 0.6f

    /** 3D 翻面斜角受光下的阴影浓度呼吸区间（`0.85f..1.15f`）。 */
    const val STAMP_SHADOW_MIN_DENSITY_MULTIPLIER: Float = 0.85f
    const val STAMP_SHADOW_MAX_DENSITY_MULTIPLIER: Float = 1.15f

    /**
     * 根据 3D 翻面角度（`flipRotationDeg`，`0°` 正面静止、`180°` 背面静止）计算锯齿邮票接触微影偏移与浓度。
     * - 静止 `0°` / `180°`：`offsetXDp == 0f`、`densityMultiplier == 1f`、`primaryLayerAlpha == 1f`、`boostLayerAlpha == 0f`；
     * - 斜角 `135°` / `225°`：相对 `180°` 产生精确对称的 `∓0.4243.dp` 偏移与 `0.894f / 1.106f` 浓度轻呼吸；
     * - 非有限值或任意越界角度：安全夹紧至 `[-0.6f, +0.6f]` dp 与 `[0.85f, 1.15f]`。
     */
    fun computeStampFlipContactShadow(flipRotationDeg: Float): PostcardBackStampShadowState {
        if (!flipRotationDeg.isFinite()) {
            return PostcardBackStampShadowState(
                offsetXDp = 0f,
                densityMultiplier = 1f,
                primaryLayerAlpha = 1f,
                boostLayerAlpha = 0f,
            )
        }
        val deltaFromBackDeg = flipRotationDeg - 180f
        val rawSin = sin(deltaFromBackDeg * PI / 180.0).toFloat()
        val cleanSin = if (abs(rawSin) < 1e-5f) 0f else rawSin.coerceIn(-1f, 1f)
        val offsetXDp = (cleanSin * STAMP_SHADOW_MAX_OFFSET_X_DP)
            .coerceIn(-STAMP_SHADOW_MAX_OFFSET_X_DP, STAMP_SHADOW_MAX_OFFSET_X_DP)
        val densityAmplitude = (STAMP_SHADOW_MAX_DENSITY_MULTIPLIER - 1f)
            .coerceAtMost(1f - STAMP_SHADOW_MIN_DENSITY_MULTIPLIER)
        val densityMultiplier = (1f + cleanSin * densityAmplitude)
            .coerceIn(STAMP_SHADOW_MIN_DENSITY_MULTIPLIER, STAMP_SHADOW_MAX_DENSITY_MULTIPLIER)
        val primaryLayerAlpha = densityMultiplier.coerceIn(0f, 1f)
        val boostLayerAlpha = (densityMultiplier - 1f).coerceIn(0f, STAMP_SHADOW_MAX_DENSITY_MULTIPLIER - 1f)
        return PostcardBackStampShadowState(
            offsetXDp = offsetXDp,
            densityMultiplier = densityMultiplier,
            primaryLayerAlpha = primaryLayerAlpha,
            boostLayerAlpha = boostLayerAlpha,
        )
    }
}

/**
 * 明信片背面正文（只读态 / 编辑态 / 占位符）排版几何与光学基线参数快照（纯 Kotlin，供 JVM 单测校验）。
 */
internal data class PostcardBackStoryTextMetrics(
    val fontSizeSp: Float,
    val lineHeightSp: Float,
    val letterSpacingSp: Float,
    val includeFontPadding: Boolean,
    val netHorizontalInsetDp: Float,
    val netVerticalInsetDp: Float,
)

/**
 * 明信片背面眉标、保存态微标、日期与右下落款光学排版参数快照（纯 Kotlin，供 JVM 单测校验）。
 */
internal data class PostcardBackChromeTypographyMetrics(
    val includeFontPadding: Boolean,
    val usesTabularNumerals: Boolean,
    val fontSizeSp: Float,
    val lineHeightSp: Float,
    val letterSpacingSp: Float,
)

/**
 * Round 67 明信片背面日韩潮牌纸品店排版光学锁定纯 Kotlin 契约（零 Android/Compose 依赖，供 JVM 单测校验）：
 * 1. 正文只读态 `Text`、编辑态 `BasicTextField` 及其占位符统一关闭 `includeFontPadding`（`false`），
 *    锁定 `16.sp` 字号 / `26.sp` 行高 / `0.6.sp` 字距，并通过 `bleedHorizontal(6.dp)` + `bleedInsets(top = 4.dp, bottom = 4.dp)`
 *    完全抵消编辑框 `padding(horizontal = 6.dp, vertical = 4.dp)`，使切入/退出手写编辑态正文 0px 跳动；
 * 2. 地点行同步通过 `bleedHorizontal(6.dp)` + `bleedInsets(top = 2.dp, bottom = 2.dp)` 抵消 `padding(horizontal = 6.dp, vertical = 2.dp)`；
 * 3. 左上活版眉标 `POST CARD · NO.xx`、日期行与邮戳日期统一启用 `fontFeatureSettings = "tnum"`，
 *    连同保存态微标 `✓ 已存`（微陶土墨色 `#8C5338`）与右下 `— 像诉` 落款全部关闭 `includeFontPadding`，
 *    实现眉标行、日期行与右下落款相对左下编辑微开关中心的绝对光学齐平。
 */
internal object PostcardBackTypographyParitySpec {
    const val INCLUDE_FONT_PADDING: Boolean = false
    const val TABULAR_NUMERALS_FEATURE: String = "tnum"

    const val STORY_FONT_SIZE_SP: Float = 16f
    const val STORY_LINE_HEIGHT_SP: Float = 26f
    const val STORY_LETTER_SPACING_SP: Float = 0.6f
    const val STORY_EDIT_HORIZONTAL_PADDING_DP: Float = 6f
    const val STORY_EDIT_HORIZONTAL_BLEED_DP: Float = 6f
    const val STORY_EDIT_VERTICAL_PADDING_DP: Float = 4f
    const val STORY_EDIT_VERTICAL_BLEED_DP: Float = 4f

    const val LOCATION_EDIT_HORIZONTAL_PADDING_DP: Float = 6f
    const val LOCATION_EDIT_HORIZONTAL_BLEED_DP: Float = 6f
    const val LOCATION_EDIT_VERTICAL_PADDING_DP: Float = 2f
    const val LOCATION_EDIT_VERTICAL_BLEED_DP: Float = 2f

    const val EYEBROW_FONT_SIZE_SP: Float = 8.5f
    const val EYEBROW_LINE_HEIGHT_SP: Float = 11f
    const val EYEBROW_LETTER_SPACING_SP: Float = 1.6f

    const val SAVING_BADGE_TEXT: String = "✓ 已存"
    const val SAVING_BADGE_TERRACOTTA_INK_ARGB: Long = 0xFF8C5338L
    const val SAVING_BADGE_FONT_SIZE_SP: Float = 8f
    const val SAVING_BADGE_LINE_HEIGHT_SP: Float = 11f
    const val SAVING_BADGE_LETTER_SPACING_SP: Float = 0.4f

    const val DATE_FONT_SIZE_SP: Float = 11.5f
    const val DATE_LINE_HEIGHT_SP: Float = 16f
    const val DATE_LETTER_SPACING_SP: Float = 0f

    const val SIGNATURE_FONT_SIZE_SP: Float = 13f
    const val SIGNATURE_LINE_HEIGHT_SP: Float = 16f
    const val SIGNATURE_LETTER_SPACING_SP: Float = 1.0f

    fun readonlyStoryMetrics(): PostcardBackStoryTextMetrics = PostcardBackStoryTextMetrics(
        fontSizeSp = STORY_FONT_SIZE_SP,
        lineHeightSp = STORY_LINE_HEIGHT_SP,
        letterSpacingSp = STORY_LETTER_SPACING_SP,
        includeFontPadding = INCLUDE_FONT_PADDING,
        netHorizontalInsetDp = 0f,
        netVerticalInsetDp = 0f,
    )

    fun editStoryMetrics(): PostcardBackStoryTextMetrics = PostcardBackStoryTextMetrics(
        fontSizeSp = STORY_FONT_SIZE_SP,
        lineHeightSp = STORY_LINE_HEIGHT_SP,
        letterSpacingSp = STORY_LETTER_SPACING_SP,
        includeFontPadding = INCLUDE_FONT_PADDING,
        netHorizontalInsetDp = STORY_EDIT_HORIZONTAL_PADDING_DP - STORY_EDIT_HORIZONTAL_BLEED_DP,
        netVerticalInsetDp = STORY_EDIT_VERTICAL_PADDING_DP - STORY_EDIT_VERTICAL_BLEED_DP,
    )

    fun editStoryPlaceholderMetrics(): PostcardBackStoryTextMetrics = editStoryMetrics()

    fun netLocationEditVerticalInsetDp(): Float =
        LOCATION_EDIT_VERTICAL_PADDING_DP - LOCATION_EDIT_VERTICAL_BLEED_DP

    fun netLocationEditHorizontalInsetDp(): Float =
        LOCATION_EDIT_HORIZONTAL_PADDING_DP - LOCATION_EDIT_HORIZONTAL_BLEED_DP

    fun hasZeroPixelStoryJump(): Boolean {
        val readonly = readonlyStoryMetrics()
        val edit = editStoryMetrics()
        val placeholder = editStoryPlaceholderMetrics()
        return readonly == edit &&
            edit == placeholder &&
            !readonly.includeFontPadding &&
            readonly.netHorizontalInsetDp == 0f &&
            readonly.netVerticalInsetDp == 0f
    }

    fun eyebrowMetrics(): PostcardBackChromeTypographyMetrics = PostcardBackChromeTypographyMetrics(
        includeFontPadding = INCLUDE_FONT_PADDING,
        usesTabularNumerals = true,
        fontSizeSp = EYEBROW_FONT_SIZE_SP,
        lineHeightSp = EYEBROW_LINE_HEIGHT_SP,
        letterSpacingSp = EYEBROW_LETTER_SPACING_SP,
    )

    fun savingBadgeMetrics(): PostcardBackChromeTypographyMetrics = PostcardBackChromeTypographyMetrics(
        includeFontPadding = INCLUDE_FONT_PADDING,
        usesTabularNumerals = false,
        fontSizeSp = SAVING_BADGE_FONT_SIZE_SP,
        lineHeightSp = SAVING_BADGE_LINE_HEIGHT_SP,
        letterSpacingSp = SAVING_BADGE_LETTER_SPACING_SP,
    )

    fun dateMetrics(): PostcardBackChromeTypographyMetrics = PostcardBackChromeTypographyMetrics(
        includeFontPadding = INCLUDE_FONT_PADDING,
        usesTabularNumerals = true,
        fontSizeSp = DATE_FONT_SIZE_SP,
        lineHeightSp = DATE_LINE_HEIGHT_SP,
        letterSpacingSp = DATE_LETTER_SPACING_SP,
    )

    fun signatureMetrics(): PostcardBackChromeTypographyMetrics = PostcardBackChromeTypographyMetrics(
        includeFontPadding = INCLUDE_FONT_PADDING,
        usesTabularNumerals = false,
        fontSizeSp = SIGNATURE_FONT_SIZE_SP,
        lineHeightSp = SIGNATURE_LINE_HEIGHT_SP,
        letterSpacingSp = SIGNATURE_LETTER_SPACING_SP,
    )
}

/**
 * Round 90 纯 Kotlin 半开矩形边界模型（零 Android/Compose 依赖，供四边零重叠微倒角与纸槽压痕单测使用）。
 */
internal data class PostcardBevelRectBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    fun hasPositiveArea(): Boolean = right > left && bottom > top

    /** 计算两个半开矩形的交集面积（共享边界不计重叠，恒为 >= 0f）。 */
    fun intersectionArea(other: PostcardBevelRectBounds): Float {
        if (!hasPositiveArea() || !other.hasPositiveArea()) return 0f
        val overlapW = (minOf(right, other.right) - maxOf(left, other.left)).coerceAtLeast(0f)
        val overlapH = (minOf(bottom, other.bottom) - maxOf(top, other.top)).coerceAtLeast(0f)
        return overlapW * overlapH
    }
}

/**
 * Round 90 四边零重叠微倒角几何快照：
 * 顶/底边覆盖完整宽度 `[0, w)`，左/右边严格收缩在 `[t, h - t)` 之间，确保四个内角交集面积恒为 `0f`。
 */
internal data class PostcardZeroOverlapBevelEdges(
    val topEdge: PostcardBevelRectBounds,
    val bottomEdge: PostcardBevelRectBounds,
    val leftEdge: PostcardBevelRectBounds,
    val rightEdge: PostcardBevelRectBounds,
    val effectiveThicknessPx: Float,
)

/**
 * Round 90 明信片背面再生卡纸外沿微倒角 + 顶部窗光漫射 + 重录微键 CNC 凹槽倒角/按压暗影收紧 + 编辑态纸槽压痕
 * 纯 Kotlin 工业材质契约（零 Android/Compose 依赖，100% JVM 可单测）：
 * 1. 背面再生卡纸外沿：`0.75.dp` 四边零重叠微倒角（顶/左 `#FFF9EE @ 0.45f`、底/右 `#3B2A1A @ 0.28f`）+ 顶部 `0%..18%` 暖白窗光漫射（`#FFFDF6 @ 0.045f → 0f`）；
 * 2. 重录微键 CNC 凹槽倒角：`0.6.dp` 垂直凹槽倒角（上沿 `#120F0D @ 0.72f` → 下沿 `#A89E92 @ 0.46f`）+ 按压暖暗影收紧（`#140F0A`，峰值 `0.08f`）；
 * 3. 编辑态纸面书写槽微压痕：`0.6.dp` 四边零重叠内微影（顶/左 `#5C4530 @ 0.14f`、底/右 `#FFFDF8 @ 0.34f`），零内边距/行高/字体改动。
 */
internal object PostcardBackStockAndReRecordKeySpec {
    // 1. 背面再生卡纸外沿零重叠微倒角与顶部窗光漫射
    const val CARD_BEVEL_THICKNESS_DP: Float = 0.75f
    const val CARD_BEVEL_TOP_LEFT_ARGB: Long = 0xFFFFF9EEL
    const val CARD_BEVEL_TOP_LEFT_ALPHA: Float = 0.45f
    const val CARD_BEVEL_BOTTOM_RIGHT_ARGB: Long = 0xFF3B2A1AL
    const val CARD_BEVEL_BOTTOM_RIGHT_ALPHA: Float = 0.28f

    const val WINDOW_LIGHT_TOP_FRACTION: Float = 0.0f
    const val WINDOW_LIGHT_BOTTOM_FRACTION: Float = 0.18f
    const val WINDOW_LIGHT_ARGB: Long = 0xFFFFFDF6L
    const val WINDOW_LIGHT_START_ALPHA: Float = 0.045f
    const val WINDOW_LIGHT_END_ALPHA: Float = 0.0f

    // 2. 重录微键 CNC 凹槽垂直倒角与按压暖暗影收紧
    const val RERECORD_WELL_BEVEL_WIDTH_DP: Float = 0.6f
    const val RERECORD_WELL_TOP_SHADOW_ARGB: Long = 0xFF120F0DL
    const val RERECORD_WELL_TOP_SHADOW_ALPHA: Float = 0.72f
    const val RERECORD_WELL_BOTTOM_LIGHT_ARGB: Long = 0xFFA89E92L
    const val RERECORD_WELL_BOTTOM_LIGHT_ALPHA: Float = 0.46f

    const val RERECORD_RECESS_SHADOW_WARM_ARGB: Long = 0xFF140F0AL
    const val RERECORD_RECESS_SHADOW_MAX_ALPHA: Float = 0.08f

    // 3. 编辑态纸面书写槽四边零重叠微压痕
    const val EDIT_SLOT_INDENT_THICKNESS_DP: Float = 0.6f
    const val EDIT_SLOT_INDENT_TOP_LEFT_ARGB: Long = 0xFF5C4530L
    const val EDIT_SLOT_INDENT_TOP_LEFT_ALPHA: Float = 0.14f
    const val EDIT_SLOT_INDENT_BOTTOM_RIGHT_ARGB: Long = 0xFFFFFDF8L
    const val EDIT_SLOT_INDENT_BOTTOM_RIGHT_ALPHA: Float = 0.34f

    /**
     * 计算四边零重叠微倒角/压痕的精确半开矩形边界：
     * - 顶边 `[0, w) × [0, t)`、底边 `[0, w) × [h - t, h)`；
     * - 左边 `[0, t) × [t, h - t)`、右边 `[w - t, w) × [t, h - t)`；
     * - 任意两边内角交集面积恒为 `0f`。
     */
    fun computeZeroOverlapBevelEdges(
        widthPx: Float,
        heightPx: Float,
        thicknessPx: Float,
    ): PostcardZeroOverlapBevelEdges {
        val safeW = if (widthPx.isFinite()) widthPx.coerceAtLeast(0f) else 0f
        val safeH = if (heightPx.isFinite()) heightPx.coerceAtLeast(0f) else 0f
        val rawT = if (thicknessPx.isFinite()) thicknessPx.coerceAtLeast(0f) else 0f
        val t = rawT.coerceAtMost(minOf(safeW, safeH) * 0.5f)
        if (t <= 0f || safeW <= 0f || safeH <= 0f) {
            val empty = PostcardBevelRectBounds(0f, 0f, 0f, 0f)
            return PostcardZeroOverlapBevelEdges(
                topEdge = empty,
                bottomEdge = empty,
                leftEdge = empty,
                rightEdge = empty,
                effectiveThicknessPx = 0f,
            )
        }
        val innerTop = t
        val innerBottom = (safeH - t).coerceAtLeast(innerTop)
        return PostcardZeroOverlapBevelEdges(
            topEdge = PostcardBevelRectBounds(0f, 0f, safeW, t),
            bottomEdge = PostcardBevelRectBounds(0f, safeH - t, safeW, safeH),
            leftEdge = PostcardBevelRectBounds(0f, innerTop, t, innerBottom),
            rightEdge = PostcardBevelRectBounds(safeW - t, innerTop, safeW, innerBottom),
            effectiveThicknessPx = t,
        )
    }

    /**
     * 解析重录微键按压凹槽暖暗影收紧透明度（`pressFraction ∈ [0f, 1f]` 单调递增至 `0.08f`，非有限或负值安全归零）。
     */
    fun resolveReRecordRecessShadowAlpha(pressFraction: Float): Float {
        if (!pressFraction.isFinite()) return 0f
        return (RERECORD_RECESS_SHADOW_MAX_ALPHA * pressFraction.coerceIn(0f, 1f))
            .coerceIn(0f, RERECORD_RECESS_SHADOW_MAX_ALPHA)
    }
}

/**
 * Round 95 等宽铭牌与实时时间码字型规范快照（纯 Kotlin 不可变数据，供 JVM 单测与排版审计使用）。
 */
internal data class PostcardBackTp7TextSpec(
    val id: String,
    val fontSizeSp: Float,
    val lineHeightSp: Float,
    val letterSpacingSp: Float,
    val fontFeatureSettings: String,
    val includeFontPadding: Boolean,
    val maxLines: Int,
    val softWrap: Boolean,
    val overflow: TextOverflow,
    val foregroundArgb: Int,
    val referenceSurfaceArgb: Int,
)

/**
 * Round 95 明信片背面信笺与 TP-7 留声卡座排版光学基线契约（纯 Kotlin，100% JVM 可单测）：
 * 1. 统一锁定 `fontFeatureSettings = "tnum"`、`PlatformTextStyle(includeFontPadding = false)`、
 *    单行省略策略（`maxLines = 1`、`softWrap = false`、`overflow = TextOverflow.Ellipsis`）；
 * 2. 保证 TP-7 OLED 状态铭牌/时间码、迷你留声胶囊、信笺抬头/保存态/暗印在各自纸面/金属基底上
 *    均满足 WCAG 2.1 AA 对比度（`>= 4.5:1`）；
 * 3. 定义 360dp@1.35× 窄屏大字号下状态标与时间码、抬头与保存态之间的防撞间距常量。
 */
internal object PostcardBackTp7TypographyContract {
    const val TABULAR_NUMERALS_FEATURE: String = "tnum"
    const val INCLUDE_FONT_PADDING: Boolean = false
    const val SINGLE_LINE_MAX_LINES: Int = 1
    const val SINGLE_LINE_SOFT_WRAP: Boolean = false
    val SINGLE_LINE_OVERFLOW: TextOverflow = TextOverflow.Ellipsis
    const val MIN_WCAG_AA_CONTRAST_RATIO: Double = ContrastTypographyContract.WCAG_AA_NORMAL_TEXT_MIN

    // 窄屏防撞间距（dp）
    const val TP7_OLED_ROW_COLLISION_GAP_DP: Float = 4f
    const val HEADER_COLLISION_GAP_DP: Float = 8f
    const val CAPSULE_COLLISION_GAP_DP: Float = 6f

    // 参考表面基底色（用于 WCAG AA 静态与单测数学验证）
    const val TP7_OLED_SURFACE_ARGB: Int = 0xFFECE6DC.toInt()
    const val CAPSULE_SURFACE_ARGB: Int = 0xFFEBE3D6.toInt()
    const val TP7_BADGE_SURFACE_ARGB: Int = 0xFFE4DACB.toInt()
    const val LETTER_PAPER_SURFACE_ARGB: Int = 0xFFF5EFE4.toInt()

    // TP-7 OLED 状态铭牌与实时时间码
    const val TP7_OLED_STATUS_INK_ARGB: Int = 0xFF5A5147.toInt()
    const val TP7_OLED_STATUS_FONT_SIZE_SP: Float = 8f
    const val TP7_OLED_STATUS_LINE_HEIGHT_SP: Float = 10f
    const val TP7_OLED_STATUS_LETTER_SPACING_SP: Float = 0.6f

    const val TP7_OLED_TIMECODE_INK_ARGB: Int = 0xFF2B2620.toInt()
    const val TP7_OLED_TIMECODE_FONT_SIZE_SP: Float = 10f
    const val TP7_OLED_TIMECODE_LINE_HEIGHT_SP: Float = 12f
    const val TP7_OLED_TIMECODE_LETTER_SPACING_SP: Float = 0.4f

    // 迷你留声胶囊实时状态/时间码与 TP-7 铭牌
    const val CAPSULE_RECORDING_INK_ARGB: Int = 0xFFB5301E.toInt()
    const val CAPSULE_IDLE_INK_ARGB: Int = 0xFF453F37.toInt()
    const val CAPSULE_STATUS_FONT_SIZE_SP: Float = 11f
    const val CAPSULE_STATUS_LINE_HEIGHT_SP: Float = 14f

    const val TP7_BADGE_INK_ARGB: Int = 0xFF5A5247.toInt()
    const val TP7_BADGE_FONT_SIZE_SP: Float = 9.5f
    const val TP7_BADGE_LINE_HEIGHT_SP: Float = 11f

    // 信笺顶部抬头、保存态与右下暗印
    const val LETTER_EYEBROW_INK_ARGB: Int = 0xFF6B6256.toInt()
    const val LETTER_EYEBROW_FONT_SIZE_SP: Float = 9.5f
    const val LETTER_EYEBROW_LETTER_SPACING_EM: Float = 0.12f

    const val LETTER_SAVING_INK_ARGB: Int = 0xFF8A6218.toInt()
    const val LETTER_SAVING_FONT_SIZE_SP: Float = 10f
    const val LETTER_HEADER_LINE_HEIGHT_SP: Float = 12f

    const val LETTER_IMPRINT_INK_ARGB: Int = 0xFF6E6559.toInt()
    const val LETTER_IMPRINT_FONT_SIZE_SP: Float = 9.5f
    const val LETTER_IMPRINT_LINE_HEIGHT_SP: Float = 11.5f
    const val LETTER_IMPRINT_LETTER_SPACING_EM: Float = 0.06f

    fun tp7OledStatusSpec(): PostcardBackTp7TextSpec = PostcardBackTp7TextSpec(
        id = "tp7_oled_status",
        fontSizeSp = TP7_OLED_STATUS_FONT_SIZE_SP,
        lineHeightSp = TP7_OLED_STATUS_LINE_HEIGHT_SP,
        letterSpacingSp = TP7_OLED_STATUS_LETTER_SPACING_SP,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        includeFontPadding = INCLUDE_FONT_PADDING,
        maxLines = SINGLE_LINE_MAX_LINES,
        softWrap = SINGLE_LINE_SOFT_WRAP,
        overflow = SINGLE_LINE_OVERFLOW,
        foregroundArgb = TP7_OLED_STATUS_INK_ARGB,
        referenceSurfaceArgb = TP7_OLED_SURFACE_ARGB,
    )

    fun tp7OledTimecodeSpec(): PostcardBackTp7TextSpec = PostcardBackTp7TextSpec(
        id = "tp7_oled_timecode",
        fontSizeSp = TP7_OLED_TIMECODE_FONT_SIZE_SP,
        lineHeightSp = TP7_OLED_TIMECODE_LINE_HEIGHT_SP,
        letterSpacingSp = TP7_OLED_TIMECODE_LETTER_SPACING_SP,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        includeFontPadding = INCLUDE_FONT_PADDING,
        maxLines = SINGLE_LINE_MAX_LINES,
        softWrap = SINGLE_LINE_SOFT_WRAP,
        overflow = SINGLE_LINE_OVERFLOW,
        foregroundArgb = TP7_OLED_TIMECODE_INK_ARGB,
        referenceSurfaceArgb = TP7_OLED_SURFACE_ARGB,
    )

    fun capsuleRecordingStatusSpec(): PostcardBackTp7TextSpec = PostcardBackTp7TextSpec(
        id = "capsule_recording_status",
        fontSizeSp = CAPSULE_STATUS_FONT_SIZE_SP,
        lineHeightSp = CAPSULE_STATUS_LINE_HEIGHT_SP,
        letterSpacingSp = 0f,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        includeFontPadding = INCLUDE_FONT_PADDING,
        maxLines = SINGLE_LINE_MAX_LINES,
        softWrap = SINGLE_LINE_SOFT_WRAP,
        overflow = SINGLE_LINE_OVERFLOW,
        foregroundArgb = CAPSULE_RECORDING_INK_ARGB,
        referenceSurfaceArgb = CAPSULE_SURFACE_ARGB,
    )

    fun capsuleIdleStatusSpec(): PostcardBackTp7TextSpec = PostcardBackTp7TextSpec(
        id = "capsule_idle_status",
        fontSizeSp = CAPSULE_STATUS_FONT_SIZE_SP,
        lineHeightSp = CAPSULE_STATUS_LINE_HEIGHT_SP,
        letterSpacingSp = 0f,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        includeFontPadding = INCLUDE_FONT_PADDING,
        maxLines = SINGLE_LINE_MAX_LINES,
        softWrap = SINGLE_LINE_SOFT_WRAP,
        overflow = SINGLE_LINE_OVERFLOW,
        foregroundArgb = CAPSULE_IDLE_INK_ARGB,
        referenceSurfaceArgb = CAPSULE_SURFACE_ARGB,
    )

    fun tp7BadgeSpec(): PostcardBackTp7TextSpec = PostcardBackTp7TextSpec(
        id = "tp7_badge",
        fontSizeSp = TP7_BADGE_FONT_SIZE_SP,
        lineHeightSp = TP7_BADGE_LINE_HEIGHT_SP,
        letterSpacingSp = 0f,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        includeFontPadding = INCLUDE_FONT_PADDING,
        maxLines = SINGLE_LINE_MAX_LINES,
        softWrap = SINGLE_LINE_SOFT_WRAP,
        overflow = SINGLE_LINE_OVERFLOW,
        foregroundArgb = TP7_BADGE_INK_ARGB,
        referenceSurfaceArgb = TP7_BADGE_SURFACE_ARGB,
    )

    fun letterEyebrowSpec(): PostcardBackTp7TextSpec = PostcardBackTp7TextSpec(
        id = "letter_eyebrow",
        fontSizeSp = LETTER_EYEBROW_FONT_SIZE_SP,
        lineHeightSp = LETTER_HEADER_LINE_HEIGHT_SP,
        letterSpacingSp = LETTER_EYEBROW_FONT_SIZE_SP * LETTER_EYEBROW_LETTER_SPACING_EM,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        includeFontPadding = INCLUDE_FONT_PADDING,
        maxLines = SINGLE_LINE_MAX_LINES,
        softWrap = SINGLE_LINE_SOFT_WRAP,
        overflow = SINGLE_LINE_OVERFLOW,
        foregroundArgb = LETTER_EYEBROW_INK_ARGB,
        referenceSurfaceArgb = LETTER_PAPER_SURFACE_ARGB,
    )

    fun letterSavingSpec(): PostcardBackTp7TextSpec = PostcardBackTp7TextSpec(
        id = "letter_saving",
        fontSizeSp = LETTER_SAVING_FONT_SIZE_SP,
        lineHeightSp = LETTER_HEADER_LINE_HEIGHT_SP,
        letterSpacingSp = 0f,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        includeFontPadding = INCLUDE_FONT_PADDING,
        maxLines = SINGLE_LINE_MAX_LINES,
        softWrap = SINGLE_LINE_SOFT_WRAP,
        overflow = SINGLE_LINE_OVERFLOW,
        foregroundArgb = LETTER_SAVING_INK_ARGB,
        referenceSurfaceArgb = LETTER_PAPER_SURFACE_ARGB,
    )

    fun letterImprintSpec(): PostcardBackTp7TextSpec = PostcardBackTp7TextSpec(
        id = "letter_imprint",
        fontSizeSp = LETTER_IMPRINT_FONT_SIZE_SP,
        lineHeightSp = LETTER_IMPRINT_LINE_HEIGHT_SP,
        letterSpacingSp = LETTER_IMPRINT_FONT_SIZE_SP * LETTER_IMPRINT_LETTER_SPACING_EM,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        includeFontPadding = INCLUDE_FONT_PADDING,
        maxLines = SINGLE_LINE_MAX_LINES,
        softWrap = SINGLE_LINE_SOFT_WRAP,
        overflow = SINGLE_LINE_OVERFLOW,
        foregroundArgb = LETTER_IMPRINT_INK_ARGB,
        referenceSurfaceArgb = LETTER_PAPER_SURFACE_ARGB,
    )

    fun allSpecs(): List<PostcardBackTp7TextSpec> = listOf(
        tp7OledStatusSpec(),
        tp7OledTimecodeSpec(),
        capsuleRecordingStatusSpec(),
        capsuleIdleStatusSpec(),
        tp7BadgeSpec(),
        letterEyebrowSpec(),
        letterSavingSpec(),
        letterImprintSpec(),
    )

    fun computeContrastRatio(spec: PostcardBackTp7TextSpec): Double =
        ContrastTypographyContract.computeContrastRatio(
            foregroundArgb = spec.foregroundArgb,
            backgroundArgb = spec.referenceSurfaceArgb,
        )

    fun meetsWcagAa(spec: PostcardBackTp7TextSpec): Boolean =
        computeContrastRatio(spec) >= MIN_WCAG_AA_CONTRAST_RATIO

    fun monoTabularTextStyle(): TextStyle = TextStyle(
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
        platformStyle = PlatformTextStyle(includeFontPadding = INCLUDE_FONT_PADDING),
    )
}

/**
 * 编辑态纸面书写槽内沿 0.6.dp 四边零重叠微压痕（`drawWithCache { onDrawWithContent }` 零重组绘制，
 * 绝不改动任何内边距、行高与字体参数，100% 保持 R67 零像素文字跳动契约）。
 */
private fun Modifier.postcardEditSlotPaperIndent(): Modifier = this.drawWithCache {
    val indentThicknessPx = PostcardBackStockAndReRecordKeySpec.EDIT_SLOT_INDENT_THICKNESS_DP.dp.toPx()
    val edges = PostcardBackStockAndReRecordKeySpec.computeZeroOverlapBevelEdges(
        widthPx = size.width,
        heightPx = size.height,
        thicknessPx = indentThicknessPx,
    )
    val topLeftShadowColor = Color(PostcardBackStockAndReRecordKeySpec.EDIT_SLOT_INDENT_TOP_LEFT_ARGB)
        .copy(alpha = PostcardBackStockAndReRecordKeySpec.EDIT_SLOT_INDENT_TOP_LEFT_ALPHA)
    val bottomRightLightColor = Color(PostcardBackStockAndReRecordKeySpec.EDIT_SLOT_INDENT_BOTTOM_RIGHT_ARGB)
        .copy(alpha = PostcardBackStockAndReRecordKeySpec.EDIT_SLOT_INDENT_BOTTOM_RIGHT_ALPHA)
    onDrawWithContent {
        drawContent()
        if (edges.topEdge.hasPositiveArea()) {
            drawRect(
                color = topLeftShadowColor,
                topLeft = Offset(edges.topEdge.left, edges.topEdge.top),
                size = Size(edges.topEdge.width, edges.topEdge.height),
            )
        }
        if (edges.leftEdge.hasPositiveArea()) {
            drawRect(
                color = topLeftShadowColor,
                topLeft = Offset(edges.leftEdge.left, edges.leftEdge.top),
                size = Size(edges.leftEdge.width, edges.leftEdge.height),
            )
        }
        if (edges.bottomEdge.hasPositiveArea()) {
            drawRect(
                color = bottomRightLightColor,
                topLeft = Offset(edges.bottomEdge.left, edges.bottomEdge.top),
                size = Size(edges.bottomEdge.width, edges.bottomEdge.height),
            )
        }
        if (edges.rightEdge.hasPositiveArea()) {
            drawRect(
                color = bottomRightLightColor,
                topLeft = Offset(edges.rightEdge.left, edges.rightEdge.top),
                size = Size(edges.rightEdge.width, edges.rightEdge.height),
            )
        }
    }
}

/**
 * 四向无痕外扩修饰符：将透明防误翻触摸保护垫向四周外扩指定 dp 并按负坐标放置，
 * 对外回报的布局宽高与原控件 100% 一致，确保零视觉布局偏移。
 */
private fun Modifier.bleedInsets(
    start: Dp = 0.dp,
    top: Dp = 0.dp,
    end: Dp = 0.dp,
    bottom: Dp = 0.dp,
): Modifier = this.layout { measurable, constraints ->
    val startPx = start.roundToPx()
    val topPx = top.roundToPx()
    val endPx = end.roundToPx()
    val bottomPx = bottom.roundToPx()
    val extraWidthPx = startPx + endPx
    val extraHeightPx = topPx + bottomPx
    val expandedConstraints = constraints.copy(
        minWidth = (constraints.minWidth + extraWidthPx).coerceAtLeast(0),
        maxWidth = if (constraints.hasBoundedWidth) {
            (constraints.maxWidth + extraWidthPx).coerceAtLeast(0)
        } else {
            constraints.maxWidth
        },
        minHeight = (constraints.minHeight + extraHeightPx).coerceAtLeast(0),
        maxHeight = if (constraints.hasBoundedHeight) {
            (constraints.maxHeight + extraHeightPx).coerceAtLeast(0)
        } else {
            constraints.maxHeight
        },
    )
    val placeable = measurable.measure(expandedConstraints)
    val reportedWidth = (placeable.width - extraWidthPx).coerceIn(constraints.minWidth, constraints.maxWidth)
    val reportedHeight = (placeable.height - extraHeightPx).coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(reportedWidth, reportedHeight) {
        placeable.placeRelative(x = -startPx, y = -topPx)
    }
}

/**
 * 水平方向外扩补偿修饰符：将编辑态轻纸底框向左/右外扩指定 dp 并按负坐标放置，
 * 使内部文字左基准与只读态 100% 严丝合缝零跳动且不裁切圆角或右侧文字。
 */
private fun Modifier.bleedHorizontal(
    start: Dp = 0.dp,
    end: Dp = 0.dp,
): Modifier = this.layout { measurable, constraints ->
    val startPx = start.roundToPx()
    val endPx = end.roundToPx()
    val extraPx = startPx + endPx
    val expandedConstraints = if (constraints.hasBoundedWidth) {
        constraints.copy(
            minWidth = (constraints.minWidth + extraPx).coerceAtLeast(0),
            maxWidth = (constraints.maxWidth + extraPx).coerceAtLeast(0),
        )
    } else {
        constraints
    }
    val placeable = measurable.measure(expandedConstraints)
    val reportedWidth = (placeable.width - extraPx).coerceIn(constraints.minWidth, constraints.maxWidth)
    layout(reportedWidth, placeable.height) {
        placeable.placeRelative(x = -startPx, y = 0)
    }
}

/**
 * 明信片背面全 5 态枚举（纯 Kotlin，供排版标尺契约与全 5 态回归测试共用）。
 */
internal enum class PostcardBackVisualState {
    /** ① 空白无故事无录音态 */
    EMPTY,
    /** ② 只读有故事无录音态 */
    READ_ONLY_NO_VOICE,
    /** ③ 编辑中态（含软键盘避让） */
    EDITING,
    /** ④ 录音中态 */
    RECORDING,
    /** ⑤ 已留声播放态 */
    HAS_VOICE_PLAYING,
}

/**
 * 明信片背面垂直分带锁高快照（纯 Kotlin 不可变数据）：
 * 全部 5 种状态在相同卡高下共享完全一致的 [storyTopDp]、[storyBottomDp]、[signatureRowTopDp]、[cassetteTopDp]、[cassetteBottomDp]，
 * 保证状态切换严丝合缝、零上下跳变。
 */
internal data class PostcardBackVerticalBandBudget(
    val state: PostcardBackVisualState,
    val cardHeightDp: Float,
    val topInfoTopDp: Float,
    val topInfoBottomDp: Float,
    val storyTopDp: Float,
    val storyBottomDp: Float,
    val signatureRowTopDp: Float,
    val signatureRowBottomDp: Float,
    val cassetteTopDp: Float,
    val cassetteBottomDp: Float,
    val bottomBreathingDp: Float,
) {
    val cassetteHeightDp: Float get() = cassetteBottomDp - cassetteTopDp
    val signatureToCassetteGapDp: Float get() = cassetteTopDp - signatureRowBottomDp
    val storyToSignatureGapDp: Float get() = signatureRowTopDp - storyBottomDp
}

/**
 * 细条磁带机烟熏亚克力观察窗窄屏/大字号自适应排版快照（纯 Kotlin 不可变数据）。
 */
internal data class CassetteWindowAdaptiveLayout(
    val reelSizeDp: Float,
    val usesFullMicroReel: Boolean,
    val showRightReel: Boolean,
    val vuBarCount: Int,
    val vuBarGapDp: Float,
    val horizontalPaddingDp: Float,
    val contentGapDp: Float,
)

/**
 * R109/130 明信片背面全 5 态排版与细条磁带机间距标尺统一契约（纯 Kotlin，零 Android/Compose 依赖）：
 * 1. **外边距与呼吸感标尺**：左右 `22.dp` 严格与信笺文本同宽对齐，上下 `18.dp` 保持工整卡纸边呼吸感；
 *    顶部信息区锁底 `80.dp` -> `18.dp` -> 书写区 -> `8.dp` -> 签名/编辑行锁高 `44.dp` -> `12.dp` -> 细条磁带 `46.dp` -> `18.dp` 底边；
 * 2. **细条磁带机内部光学居中标尺**：左右内边距 `8.dp`、三段间距 `6.dp`、观察窗高度 `26.dp`、
 *    时间码 `10.sp / 12.sp` 等宽 `tnum` 与 `includeFontPadding = false`，波形光学中轴对齐磁带丝；
 * 3. **360dp 窄屏与 1.35× 大字号自适应解算**：根据观察窗实测可用宽度自动切换标准双卷轴 / 紧凑双卷轴 / 单卷轴防挤压态，
 *    确保卷轴永不变形、波形常驻可读、时间码永不截断折行；
 * 4. **软键盘避让精细上抬倍率**：与外层条件 `Modifier.imePadding()` 协同，避免双重上推越出顶栏。
 */
internal object PostcardBackAllStatesLayoutSpec {
    // 1. 明信片背面全局外边距与分带标尺（dp）
    const val CARD_HORIZONTAL_PADDING_DP: Float = 22f
    const val CARD_VERTICAL_PADDING_DP: Float = 18f
    const val TOP_INFO_MIN_HEIGHT_DP: Float = 80f
    const val TOP_LEFT_COLUMN_WIDTH_FRACTION: Float = 0.74f
    const val TOP_TO_STORY_GAP_DP: Float = 18f
    const val STORY_TO_SIGNATURE_ROW_GAP_DP: Float = 8f
    const val SIGNATURE_ROW_HEIGHT_DP: Float = PbrAssetLayoutSpec.EDIT_MICRO_SWITCH_TOUCH_DP.toFloat() // 44f
    const val EDIT_SWITCH_OPTICAL_LEFT_OFFSET_DP: Float =
        (PbrAssetLayoutSpec.EDIT_MICRO_SWITCH_TOUCH_DP - PbrAssetLayoutSpec.EDIT_MICRO_SWITCH_VISUAL_DP) * 0.5f // 5f
    const val SIGNATURE_TO_CASSETTE_GAP_DP: Float = 12f
    const val CASSETTE_STRIP_HEIGHT_DP: Float = PbrAssetLayoutSpec.CASSETTE_STRIP_HEIGHT_DP.toFloat() // 46f

    // 2. 细条磁带机内部间距与光学居中标尺（dp / sp）
    const val STRIP_HORIZONTAL_PADDING_DP: Float = 8f
    const val STRIP_SECTION_GAP_DP: Float = 6f
    const val PRIMARY_TO_LED_GAP_DP: Float = 5f
    const val PRIMARY_WELL_SIZE_DP: Float = 38f
    const val LED_CONTAINER_SIZE_DP: Float = 6f
    const val RERECORD_WELL_SIZE_DP: Float = 28f

    const val WINDOW_HEIGHT_DP: Float = 26f
    const val WINDOW_CORNER_DP: Float = 6f
    const val WINDOW_VU_HEIGHT_DP: Float = 11f
    const val WINDOW_VU_BAR_WIDTH_DP: Float = 1.8f
    const val WINDOW_VU_OPTICAL_LIFT_DP: Float = 1.5f
    const val WINDOW_TIMER_FONT_SIZE_SP: Float = 10f
    const val WINDOW_TIMER_LINE_HEIGHT_SP: Float = 12f

    // 3. 观察窗自适应窄屏/大字号阈值（dp）
    const val WINDOW_FULL_DUAL_REEL_MIN_WIDTH_DP: Float = 112f
    const val WINDOW_COMPACT_DUAL_REEL_MIN_WIDTH_DP: Float = 94f

    // 4. 背面编辑态与 imePadding() 协同的精细上抬倍率与封顶（dp）
    const val IME_FINE_LIFT_RATIO: Float = 0.14f
    const val IME_FINE_LIFT_MAX_DP: Float = 96f

    /**
     * 计算指定卡片总高度下，任意背面状态 [state] 的精确垂直分带坐标（全 5 态严格同高、零跳动）。
     */
    fun computeVerticalBandBudget(
        cardHeightDp: Float,
        state: PostcardBackVisualState,
    ): PostcardBackVerticalBandBudget {
        val safeHeight = if (cardHeightDp.isFinite()) cardHeightDp.coerceAtLeast(260f) else 394f
        val topInfoTop = CARD_VERTICAL_PADDING_DP
        val topInfoBottom = topInfoTop + TOP_INFO_MIN_HEIGHT_DP
        val storyTop = topInfoBottom + TOP_TO_STORY_GAP_DP

        val cassetteBottom = safeHeight - CARD_VERTICAL_PADDING_DP
        val cassetteTop = cassetteBottom - CASSETTE_STRIP_HEIGHT_DP
        val signatureRowBottom = cassetteTop - SIGNATURE_TO_CASSETTE_GAP_DP
        val signatureRowTop = signatureRowBottom - SIGNATURE_ROW_HEIGHT_DP
        val storyBottom = (signatureRowTop - STORY_TO_SIGNATURE_ROW_GAP_DP).coerceAtLeast(storyTop)

        return PostcardBackVerticalBandBudget(
            state = state,
            cardHeightDp = safeHeight,
            topInfoTopDp = topInfoTop,
            topInfoBottomDp = topInfoBottom,
            storyTopDp = storyTop,
            storyBottomDp = storyBottom,
            signatureRowTopDp = signatureRowTop,
            signatureRowBottomDp = signatureRowBottom,
            cassetteTopDp = cassetteTop,
            cassetteBottomDp = cassetteBottom,
            bottomBreathingDp = safeHeight - cassetteBottom,
        )
    }

    /**
     * 计算不同卡宽及是否展示重录键时，细条磁带观察窗的可用宽度（dp）。
     */
    fun estimateWindowAvailableWidthDp(
        cardWidthDp: Float,
        showReRecordKey: Boolean,
    ): Float {
        if (!cardWidthDp.isFinite() || cardWidthDp <= 0f) return 0f
        val stripWidth = (cardWidthDp - CARD_HORIZONTAL_PADDING_DP * 2f).coerceAtLeast(0f)
        val innerWidth = (stripWidth - STRIP_HORIZONTAL_PADDING_DP * 2f).coerceAtLeast(0f)
        val leftGroup = PRIMARY_WELL_SIZE_DP + PRIMARY_TO_LED_GAP_DP + LED_CONTAINER_SIZE_DP
        val rightGroup = if (showReRecordKey) RERECORD_WELL_SIZE_DP else 0f
        val sectionGaps = if (showReRecordKey) STRIP_SECTION_GAP_DP * 2f else STRIP_SECTION_GAP_DP
        return (innerWidth - leftGroup - rightGroup - sectionGaps).coerceAtLeast(0f)
    }

    /**
     * 根据烟熏亚克力观察窗可用宽度 [windowWidthDp]，解析无挤压、无截断的卷轴/波形/间距排版配置。
     */
    fun resolveWindowContentLayout(windowWidthDp: Float): CassetteWindowAdaptiveLayout {
        val safeWidth = if (windowWidthDp.isFinite()) windowWidthDp.coerceAtLeast(0f) else 0f
        return when {
            safeWidth >= WINDOW_FULL_DUAL_REEL_MIN_WIDTH_DP -> CassetteWindowAdaptiveLayout(
                reelSizeDp = PbrAssetLayoutSpec.CASSETTE_MICRO_REEL_DP.toFloat(),
                usesFullMicroReel = true,
                showRightReel = true,
                vuBarCount = 5,
                vuBarGapDp = 2f,
                horizontalPaddingDp = 6f,
                contentGapDp = 5f,
            )
            safeWidth >= WINDOW_COMPACT_DUAL_REEL_MIN_WIDTH_DP -> CassetteWindowAdaptiveLayout(
                reelSizeDp = 14f,
                usesFullMicroReel = false,
                showRightReel = true,
                vuBarCount = 4,
                vuBarGapDp = 1.6f,
                horizontalPaddingDp = 5f,
                contentGapDp = 4f,
            )
            else -> CassetteWindowAdaptiveLayout(
                reelSizeDp = 14f,
                usesFullMicroReel = false,
                showRightReel = false,
                vuBarCount = 3,
                vuBarGapDp = 1.6f,
                horizontalPaddingDp = 5f,
                contentGapDp = 4f,
            )
        }
    }
}


