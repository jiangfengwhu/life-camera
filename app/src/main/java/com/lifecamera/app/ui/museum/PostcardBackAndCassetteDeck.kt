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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.R
import java.io.File
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.shaders.PbrGyroOpticsShader
import com.lifecamera.app.shaders.pbrGyroOpticsOverlay
import com.lifecamera.app.ui.detail.CassetteDeckPhase
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.LifeFonts
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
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
        modifier = modifier.fillMaxWidth(),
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
                // 1. 顶部极简手记抬头与保存状态
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "XIANGSU · LETTER",
                        color = FomzLetterDetailContract.IMPRINT_GRAY.copy(alpha = 0.78f),
                        fontSize = 9.5.sp,
                        fontFamily = LifeFonts.TechMono,
                        letterSpacing = 0.12.em,
                    )
                    if (isStorySaving) {
                        Text(
                            text = "已保存",
                            color = FomzLetterDetailContract.GOLD_ACCENT_DEEP,
                            fontSize = 10.sp,
                            fontFamily = LifeFonts.TechMono,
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
                                        color = FomzLetterDetailContract.IMPRINT_GRAY.copy(alpha = 0.72f),
                                        fontSize = 14.5.sp,
                                        fontFamily = LifeFonts.DisplaySerif,
                                        lineHeight = 26.sp,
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
                                        isRecording -> "REC  ${formatTp7Time(elapsedMs)}"
                                        isPlaying -> "PLAY ${formatTp7Time(elapsedMs)}"
                                        hasVoiceMemo -> "VOICE ${formatTp7Time(totalDurationMs)}"
                                        else -> "轻触录下此刻声音"
                                    },
                                    color = if (isRecording) Color(0xFFC43925) else Color(0xFF453F37),
                                    fontSize = 11.sp,
                                    fontFamily = if (hasVoiceMemo || isRecording) LifeFonts.TechMono else LifeFonts.DisplaySerif,
                                    fontWeight = FontWeight.Medium,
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
                                color = Color(0xFF5A5247),
                                fontSize = 9.5.sp,
                                fontFamily = LifeFonts.TechMono,
                                fontWeight = FontWeight.SemiBold,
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

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = dateImprint,
                            color = FomzLetterDetailContract.IMPRINT_GRAY,
                            fontSize = 9.5.sp,
                            fontFamily = LifeFonts.TechMono,
                            letterSpacing = 0.06.em,
                            textAlign = TextAlign.End,
                        )
                        Spacer(modifier = Modifier.height(1.5.dp))
                        Text(
                            text = filmImprint,
                            color = FomzLetterDetailContract.IMPRINT_GRAY,
                            fontSize = 9.5.sp,
                            fontFamily = LifeFonts.TechMono,
                            letterSpacing = 0.06.em,
                            textAlign = TextAlign.End,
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

/**
 * 1:1 复刻 `docs/书架.mp4` (`k12_9.05s.png`) 的复古明信片背面 + 「像诉」内嵌留声条（零 Compose Canvas 绘制）：
 * - 铺设 `pbr_postcard_kraft_back` 暖米褐再生微点纹卡纸（`#DAC3A6`），严格与正面明信片 100% 等宽等高；
 * - 左上角跟踪大写微字 `POST CARD · 像诉`；
 * - 右上角复古锯齿邮票（嵌当前照片缩略图）+ `pbr_postcard_stamp_frame` 波浪形黑色油墨邮戳圆印（显示日期与 `XIANGSU`）；
 * - 左上 3 道纤细地址横线 + 深蓝钢笔墨水体（`#232B42`）显示拍摄日期、可编辑场景/地点与编号；
 * - 中部 `1.dp` `#9E8C75` 贯通横分割线；
 * - 下半部分深蓝墨水手写故事区（默认占位 `写下这一刻的声音与故事…`，右下署名 `— 像诉`）；
 * - 底部内嵌紧凑复古纸质风「像诉」留声条（支持一键录音、播放/暂停、波形进度与时长显示）。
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
    cassettePhase: CassetteDeckPhase,
    vuBars: List<Float>,
    elapsedMs: Long,
    totalDurationMs: Long,
    hasVoiceMemo: Boolean,
    onToggleRecord: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onReRecordOrDeleteVoice: () -> Unit,
    onFlipToFront: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val cardShape = RoundedCornerShape(1.dp)
    // 纯正深藏青钢笔墨韵（#212742），摒弃机械斜体，手写纸感更高级清晰
    val inkBlue = Color(0xFF212742)
    val terracottaDotColor = Color(0xFFC2483A)
    val inkMuted = Color(0xFF4B4136)
    val dividerColor = Color(0xFF9E8C75)
    val addressLineColor = Color(0xFFA99780)

    val dateLine = remember(record.timestampMillis) {
        PostcardRackContract.formatChineseShortDate(record.timestampMillis)
    }
    val postmarkDate = remember(record.timestampMillis) {
        PostcardRackContract.formatPostmarkDate(record.timestampMillis)
    }
    val serialLine = remember(exhibitNumber) {
        "NO.%02d · 像诉明信片".format(exhibitNumber.coerceAtLeast(1))
    }
    val stampPhotoRequest = remember(record.photoPath) {
        ImageRequest.Builder(context)
            .data(File(record.photoPath))
            .size(220)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }

    val isRecording = cassettePhase == CassetteDeckPhase.RECORDING
    val isPlaying = cassettePhase == CassetteDeckPhase.PLAYING

    // 录音或播放时让迷你黑胶小唱盘柔和旋转
    val vinylSpinDeg = if (isRecording || isPlaying) {
        val infiniteTransition = rememberInfiniteTransition(label = "vintagePostcardVinylSpin")
        val angle by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = androidx.compose.animation.core.LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "vintagePostcardVinylAngle",
        )
        angle
    } else {
        0f
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = 24.dp,
                shape = cardShape,
                ambientColor = Color(0xFF3E2D1D).copy(alpha = 0.34f),
                spotColor = Color(0xFF2B1F14).copy(alpha = 0.44f),
            )
            .clip(cardShape)
            .background(Color(0xFFDAC3A6)),
    ) {
        // 1. 复古再生微点纹米褐卡纸纹理底图（离线 PBR 烘焙）
        Image(
            painter = painterResource(id = R.drawable.pbr_postcard_kraft_back),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        // 2. 明信片背面排版主体（1:1 复刻 k12_9.05s.png 比例与留白，彻底消除第 3 行垂直裁切）
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            // 上半部分：自适应高度（不再硬编码 126.dp 裁切第 3 行），左侧等宽 3 道地址线严格收短于邮票左侧
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 134.dp),
            ) {
                // 右上角：复古锯齿邮票（嵌当前照片缩略图）+ 叠印波浪黑色油墨邮戳
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .width(122.dp)
                        .height(82.dp),
                ) {
                    // 邮票窗内真实照片缩略图（与 pbr_postcard_stamp_frame 齿孔内窗 UV 精确对齐）
                    AsyncImage(
                        model = stampPhotoRequest,
                        contentDescription = "邮票缩略图",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 13.dp, end = 12.dp)
                            .width(54.dp)
                            .height(52.dp)
                            .clip(RoundedCornerShape(1.dp)),
                    )
                    // 复古齿孔邮票纸框 + 波浪油墨销票线 + 双环圆印
                    Image(
                        painter = painterResource(id = R.drawable.pbr_postcard_stamp_frame),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // 圆形邮戳中心实时日期与 XIANGSU 印字
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 24.dp, top = 8.dp),
                    ) {
                        Text(
                            text = "XIANGSU",
                            color = Color(0xFF28231E).copy(alpha = 0.82f),
                            fontSize = 5.5.sp,
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.4.sp,
                        )
                        Text(
                            text = postmarkDate.take(6),
                            color = Color(0xFF28231E).copy(alpha = 0.78f),
                            fontSize = 5.2.sp,
                            fontFamily = LifeFonts.TechMono,
                        )
                    }
                }

                // 左上角：POST CARD · 像诉 + 3 道严格等宽地址横线（收短在邮票左侧，行高舒展零截断）
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth(0.55f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "POST CARD · 像诉",
                            color = inkMuted,
                            fontSize = 8.5.sp,
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.1.sp,
                        )
                        if (isStorySaving) {
                            Text(
                                text = "已保存",
                                color = Color(0xFF7B5A38),
                                fontSize = 8.sp,
                                fontFamily = LifeFonts.TechMono,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    // 地址线 1：拍摄日期
                    PostcardAddressRuleLine(
                        lineColor = addressLineColor,
                    ) {
                        Text(
                            text = dateLine,
                            color = inkBlue,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            fontFamily = LifeFonts.DisplaySerif,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // 地址线 2：场景/地点（点击直接编辑）
                    PostcardAddressRuleLine(
                        lineColor = addressLineColor,
                    ) {
                        BasicTextField(
                            value = locationDraft,
                            onValueChange = onLocationChanged,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = inkBlue,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                fontFamily = LifeFonts.DisplaySerif,
                            ),
                            cursorBrush = SolidColor(inkBlue),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    if (locationDraft.isEmpty()) {
                                        Text(
                                            text = "记录地点或此刻场景…",
                                            color = inkBlue.copy(alpha = 0.44f),
                                            fontSize = 11.sp,
                                            lineHeight = 16.sp,
                                            fontFamily = LifeFonts.DisplaySerif,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // 地址线 3：藏品编号（充足行高与内边距，彻底消除下半截裁切）
                    PostcardAddressRuleLine(
                        lineColor = addressLineColor,
                    ) {
                        Text(
                            text = serialLine,
                            color = inkBlue.copy(alpha = 0.94f),
                            fontSize = 10.5.sp,
                            lineHeight = 16.sp,
                            fontFamily = LifeFonts.DisplaySerif,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // 地址栏与通栏水平分割线之间留足呼吸间距（1:1 复刻 k12_9.05s.png）
            Spacer(modifier = Modifier.height(14.dp))

            // 中部通栏水平分割线（1dp, #9E8C75）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(dividerColor),
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 下半部分深藏青钢笔墨水手写故事区（去机械斜体 + 右下署名「— 像诉」）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                BasicTextField(
                    value = storyDraft,
                    onValueChange = onStoryChanged,
                    textStyle = TextStyle(
                        color = inkBlue,
                        fontSize = 14.sp,
                        fontFamily = LifeFonts.DisplaySerif,
                        lineHeight = 21.5.sp,
                    ),
                    cursorBrush = SolidColor(inkBlue),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 22.dp),
                    decorationBox = { inner ->
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (storyDraft.isEmpty()) {
                                Text(
                                    text = "写下这一刻的声音与故事…",
                                    color = inkBlue.copy(alpha = 0.44f),
                                    fontSize = 13.5.sp,
                                    fontFamily = LifeFonts.DisplaySerif,
                                    lineHeight = 21.5.sp,
                                )
                            }
                            inner()
                        }
                    },
                )

                Text(
                    text = "— 像诉",
                    color = inkBlue.copy(alpha = 0.94f),
                    fontSize = 12.sp,
                    fontFamily = LifeFonts.DisplaySerif,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .semantics { contentDescription = "翻回照片正面" }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onFlipToFront,
                        ),
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 底部活版凹压纸槽「像诉留声」黑胶微件（无硬描边外框，贴合复古牛皮纸面的实体压印机关）
            val slotShape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(slotShape)
                    .background(Color(0xFFCDB596).copy(alpha = 0.48f)),
            ) {
                // 顶边极细活版凹压内暗影 + 底边微弱暖亮边
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(1.5.dp)
                        .background(
                            Brush.verticalGradient(
                                0f to Color(0xFF7B6349).copy(alpha = 0.34f),
                                1f to Color.Transparent,
                            ),
                        ),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(0.6.dp)
                        .background(Color(0xFFF3E6D3).copy(alpha = 0.48f)),
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    // 精致陶土红 / 古铜黑胶小唱盘（一键录音 / 播放 / 暂停）
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    0.0f to if (isRecording) Color(0xFFC44935) else Color(0xFF9C6E49),
                                    0.55f to if (isRecording) Color(0xFFA23826) else Color(0xFF6B4C35),
                                    1.0f to if (isRecording) Color(0xFF7D2719) else Color(0xFF473324),
                                ),
                            )
                            .semantics {
                                contentDescription = when {
                                    isRecording -> "停止留声录制"
                                    isPlaying -> "暂停留声播放"
                                    hasVoiceMemo -> "播放留声"
                                    else -> "录制明信片留声"
                                }
                                role = Role.Button
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    if (hasVoiceMemo && !isRecording) {
                                        onTogglePlayPause()
                                    } else {
                                        onToggleRecord()
                                    }
                                },
                            ),
                    ) {
                        // 黑胶内圈唱片纹理环
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .border(
                                    width = 0.6.dp,
                                    color = Color(0xFFEBD9BE).copy(alpha = 0.34f),
                                    shape = CircleShape,
                                )
                                .graphicsLayer { rotationZ = vinylSpinDeg },
                        ) {
                            when {
                                isRecording -> {
                                    Box(
                                        modifier = Modifier
                                            .size(8.5.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(Color(0xFFFAF2E6)),
                                    )
                                }
                                isPlaying -> {
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.5.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .width(2.2.dp)
                                                .height(9.5.dp)
                                                .clip(RoundedCornerShape(1.dp))
                                                .background(Color(0xFFFAF2E6)),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .width(2.2.dp)
                                                .height(9.5.dp)
                                                .clip(RoundedCornerShape(1.dp))
                                                .background(Color(0xFFFAF2E6)),
                                        )
                                    }
                                }
                                else -> {
                                    Icon(
                                        imageVector = MuseumVectorIcons.MiniVinyl,
                                        contentDescription = null,
                                        tint = Color(0xFFFAF2E6).copy(alpha = 0.92f),
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }

                    // 中部清晰中文引导或录音/播放状态文案
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .weight(1f)
                            .height(18.dp),
                    ) {
                        val displayMs = if (isRecording || isPlaying) elapsedMs else totalDurationMs
                        val statusLabel = when {
                            isRecording -> "正在留声 · ${formatTp7Time(displayMs)}"
                            isPlaying -> "留声播放 · ${formatTp7Time(displayMs)}"
                            hasVoiceMemo -> "像诉留声 · ${formatTp7Time(displayMs)}"
                            else -> "轻触录下此刻声音"
                        }
                        Text(
                            text = statusLabel,
                            color = if (isRecording) terracottaDotColor else inkBlue.copy(alpha = if (hasVoiceMemo) 0.92f else 0.78f),
                            fontSize = 10.5.sp,
                            fontFamily = if (isRecording || hasVoiceMemo) LifeFonts.TechMono else LifeFonts.DisplaySerif,
                            fontWeight = if (isRecording || isPlaying) FontWeight.Medium else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // 右侧：6 根极纤细复古声波竖条（静态优雅错落，录音/播放随 vuBars 实时跃动）+ 5dp 陶土红微点 (#C2483A)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.2.dp),
                        modifier = Modifier.height(16.dp),
                    ) {
                        val idleBarHeightsDp = listOf(4.5f, 9.0f, 13.0f, 6.5f, 10.5f, 5.5f)
                        val activeBars = if (isRecording || isPlaying) {
                            val src = vuBars.takeLast(6)
                            List(6) { idx ->
                                val lv = src.getOrElse(idx) { 0.25f }.coerceIn(0.10f, 1f)
                                3.5f + lv * 11.5f
                            }
                        } else {
                            idleBarHeightsDp
                        }
                        activeBars.forEachIndexed { idx, hDp ->
                            val barColor = when {
                                isRecording -> terracottaDotColor.copy(alpha = 0.88f)
                                isPlaying -> inkBlue.copy(alpha = 0.86f)
                                idx % 2 == 0 -> inkBlue.copy(alpha = 0.46f)
                                else -> Color(0xFF6E5742).copy(alpha = 0.56f)
                            }
                            Box(
                                modifier = Modifier
                                    .width(1.6.dp)
                                    .height(hDp.dp)
                                    .clip(RoundedCornerShape(1.dp))
                                    .background(barColor),
                            )
                        }
                        Spacer(modifier = Modifier.width(3.dp))
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    terracottaDotColor.copy(
                                        alpha = if (isRecording) 1.0f else 0.84f,
                                    ),
                                ),
                        )
                    }

                    // 已有录音时提供克制的重录/清除按钮
                    if (hasVoiceMemo && !isRecording) {
                        Text(
                            text = "重录",
                            color = Color(0xFF7B5A38),
                            fontSize = 9.5.sp,
                            fontFamily = LifeFonts.TechMono,
                            modifier = Modifier
                                .semantics {
                                    contentDescription = "清除并重新录制留声"
                                    role = Role.Button
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onReRecordOrDeleteVoice,
                                )
                                .padding(horizontal = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PostcardAddressRuleLine(
    lineColor: Color,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            contentAlignment = Alignment.BottomStart,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 1.dp, bottom = 3.dp),
        ) {
            content()
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(lineColor),
        )
    }
}

