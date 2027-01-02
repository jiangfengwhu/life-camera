package com.lifecamera.app.ui.museum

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
import androidx.compose.material3.LocalTextStyle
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
import com.lifecamera.app.audio.TactileEngine
import java.io.File
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.shaders.PbrGyroOpticsShader
import com.lifecamera.app.shaders.pbrGyroOpticsOverlay
import com.lifecamera.app.ui.detail.CassetteDeckPhase
import com.lifecamera.app.ui.detail.PostcardFlipAndCassetteContract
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
                                        text = "写点什么…",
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
                                        isRecording -> "录音中 · ${formatTp7Time(elapsedMs)}"
                                        isPlaying -> "播放中 · ${formatTp7Time(elapsedMs)}"
                                        hasVoiceMemo -> "点击播放 · ${formatTp7Time(totalDurationMs)}"
                                        else -> "轻点录音"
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
) {
    val context = LocalContext.current
    val storyFocusRequester = remember { FocusRequester() }
    val cardShape = RoundedCornerShape(1.dp)
    // 蓝本同款深藏青钢笔墨水色（#222842），摒弃机械斜体，保证清晰优雅的杂志质感
    val inkBlue = Color(0xFF222842)
    val inkMuted = Color(0xFF4B4136)
    val dividerColor = Color(0xFF9E8C75)
    val addressLineColor = Color(0xFFA99780)

    LaunchedEffect(isBackEditing) {
        if (isBackEditing) {
            runCatching { storyFocusRequester.requestFocus() }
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

    Box(
        modifier = modifier
            .shadow(
                elevation = 28.dp,
                shape = cardShape,
                ambientColor = Color(0xFF3B2816).copy(alpha = 0.42f),
                spotColor = Color(0xFF24170B).copy(alpha = 0.56f),
            )
            .clip(cardShape)
            .background(Color(0xFFDAC3A6))
            .border(
                width = 0.75.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color(0xFFFFFBF2).copy(alpha = 0.72f),
                        Color(0xFFD6C7B2).copy(alpha = 0.35f),
                        Color(0xFF7B6750).copy(alpha = 0.55f),
                    ),
                ),
                shape = cardShape,
            )
            .clickable(
                enabled = !isBackEditing,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onFlipToFront,
            ),
    ) {
        // 1. 复古再生微点纹米褐卡纸纹理底图（离线 PBR 烘焙）
        Image(
            painter = painterResource(id = R.drawable.pbr_postcard_kraft_back),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        // 2. 明信片背面排版主体（默认只读无键盘干扰 + 独立「编辑/完成」胶囊 + 底部 3D 实体磁带）
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            // 上半部分：左侧等宽 3 道地址线 + 右上复古齿孔邮票与独立「编辑/完成」按钮
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 116.dp),
            ) {
                // 右上角：复古锯齿邮票（嵌当前照片缩略图）+ 叠印波浪黑色油墨邮戳
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .width(118.dp)
                        .height(78.dp),
                ) {
                    // 齿孔邮票 1.2.dp 极轻暖棕胶贴接触微影，夯实邮票贴附在牛皮卡纸上的实体厚度
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 7.dp, end = 6.dp)
                            .width(62.dp)
                            .height(60.dp)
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
                            .width(52.dp)
                            .height(50.dp)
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
                    Image(
                        painter = painterResource(id = R.drawable.pbr_postcard_stamp_frame),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 23.dp, top = 7.dp),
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

                // 邮票下方独立精致「编辑 / 完成」胶囊按钮（不抢焦点、不与邮票冲突 + 0.92f 零重组按压弹簧与双态确认触觉）
                PostcardBackEditPill(
                    isBackEditing = isBackEditing,
                    inkBlue = inkBlue,
                    tactile = tactile,
                    onToggleBackEditing = {
                        tactile?.haptic(if (isBackEditing) HapticCue.CONFIRM else HapticCue.CLICK)
                        onToggleBackEditing()
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(top = 82.dp),
                )

                // 左上角：POST CARD + 3 道严格等宽地址横线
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
                            text = "POST CARD",
                            color = inkMuted.copy(alpha = 0.62f),
                            fontSize = 8.5.sp,
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.8.sp,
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

                    Spacer(modifier = Modifier.height(12.dp))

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

                    Spacer(modifier = Modifier.height(7.dp))

                    // 地址线 2：真实 EXIF GPS 地点 / 手动编辑地点（默认只读，仅编辑态可输入）
                    PostcardAddressRuleLine(
                        lineColor = if (isBackEditing) inkBlue.copy(alpha = 0.55f) else addressLineColor,
                    ) {
                        if (isBackEditing) {
                            val locationEditShape = RoundedCornerShape(4.dp)
                            BasicTextField(
                                value = locationDraft,
                                onValueChange = onLocationChanged,
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = inkBlue,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    fontFamily = LifeFonts.DisplaySerif,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                cursorBrush = SolidColor(inkBlue),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .bleedHorizontal(start = 6.dp, end = 0.dp)
                                    .clip(locationEditShape)
                                    .background(Color(0xFFF6EFE3).copy(alpha = 0.28f))
                                    .border(
                                        width = 0.5.dp,
                                        color = Color(0xFF8C7A64).copy(alpha = 0.34f),
                                        shape = locationEditShape,
                                    )
                                    .padding(start = 6.dp, top = 1.dp, end = 6.dp, bottom = 0.dp),
                                decorationBox = { inner ->
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        if (locationDraft.isEmpty()) {
                                            Text(
                                                text = "添加地点",
                                                color = inkBlue.copy(alpha = 0.44f),
                                                fontSize = 11.sp,
                                                lineHeight = 16.sp,
                                                fontFamily = LifeFonts.DisplaySerif,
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
                                color = if (locationDraft.isBlank()) inkBlue.copy(alpha = 0.34f) else inkBlue,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                fontFamily = LifeFonts.DisplaySerif,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(7.dp))

                    // 地址线 3：藏品编号
                    PostcardAddressRuleLine(
                        lineColor = addressLineColor,
                    ) {
                        Text(
                            text = serialLine,
                            color = inkBlue.copy(alpha = 0.90f),
                            fontSize = 10.5.sp,
                            lineHeight = 16.sp,
                            fontFamily = LifeFonts.TechMono,
                            letterSpacing = 0.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 中部通栏水平分割线（1dp, #9E8C75）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(dividerColor),
            )

            Spacer(modifier = Modifier.height(8.dp))

            // 中段深藏青钢笔墨水手写故事区（默认只读无光标，编辑态激活 BasicTextField）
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
                            fontSize = 13.5.sp,
                            fontFamily = LifeFonts.DisplaySerif,
                            lineHeight = 20.5.sp,
                        ),
                        cursorBrush = SolidColor(inkBlue),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 22.dp)
                            .bleedHorizontal(start = 6.dp, end = 6.dp)
                            .focusRequester(storyFocusRequester)
                            .clip(storyEditShape)
                            .background(Color(0xFFF6EFE3).copy(alpha = 0.28f))
                            .border(
                                width = 0.5.dp,
                                color = Color(0xFF8C7A64).copy(alpha = 0.34f),
                                shape = storyEditShape,
                            )
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        decorationBox = { inner ->
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (storyDraft.isEmpty()) {
                                    Text(
                                        text = "写点什么…",
                                        color = inkBlue.copy(alpha = 0.44f),
                                        fontSize = 13.sp,
                                        fontFamily = LifeFonts.DisplaySerif,
                                        lineHeight = 20.5.sp,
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
                        fontSize = 13.5.sp,
                        fontFamily = LifeFonts.DisplaySerif,
                        lineHeight = 20.5.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 18.dp)
                            .semantics {
                                contentDescription = "轻点书写明信片故事"
                                role = Role.Button
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    tactile?.haptic(HapticCue.TICK)
                                    onToggleBackEditing()
                                },
                            ),
                    )
                }

                Text(
                    text = "— 像诉",
                    color = inkBlue.copy(alpha = 0.72f),
                    fontSize = 11.5.sp,
                    fontFamily = LifeFonts.DisplaySerif,
                    letterSpacing = 1.2.sp,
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

            Spacer(modifier = Modifier.height(6.dp))

            // 底部高精度 3D 拟物卡式磁带录音器（双 3D 旋转齿轮卷轴 + 物理微凸微按按键 + 呼吸红灯）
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
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * 高精度 3D 拟物卡式磁带录音机：
 * - 基于离线 2× 超采样烘焙的 `pbr_cassette_body_3d` 与双 `pbr_cassette_reel_3d` 齿轮卷轴；
 * - 录音/播放时双卷轴平滑旋转，顶部标签栏内嵌呼吸红灯与等宽计时器，透明带窗展示实时电平微条；
 * - 底部内置实体微凸物理按键（REC 红点、PLAY/PAUSE、重录删除），带机械按压下沉反馈。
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
    modifier: Modifier = Modifier,
) {
    val isRecording = cassettePhase == CassetteDeckPhase.RECORDING
    val isPlaying = cassettePhase == CassetteDeckPhase.PLAYING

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

    val statusText = when {
        isRecording -> "录音中"
        isPlaying -> "播放中"
        hasVoiceMemo -> "A面 · 已录"
        else -> "A面 · 留声"
    }
    val displayTimeMs = when {
        isRecording || isPlaying -> elapsedMs
        hasVoiceMemo -> totalDurationMs
        else -> 0L
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}, // 吞掉磁带区域点击，避免误触翻面
            ),
    ) {
        // 1. 3D 磁带机身 + 双 3D 旋转齿轮卷轴 + 顶部纸标状态/计时器（接触影已离线紧贴外壳轮廓烘焙，严禁叠加外框矩形投影）
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 112.dp)
                .aspectRatio(PbrAssetLayoutSpec.CASSETTE_ASPECT_RATIO),
        ) {
            val deckW = maxWidth
            val deckH = maxHeight
            val reelSize = deckH * PbrAssetLayoutSpec.CASSETTE_REEL_DIAMETER_HEIGHT_FRAC
            val leftReelX = deckW * PbrAssetLayoutSpec.CASSETTE_LEFT_REEL_CENTER_X - reelSize / 2f
            val rightReelX = deckW * PbrAssetLayoutSpec.CASSETTE_RIGHT_REEL_CENTER_X - reelSize / 2f
            val reelY = deckH * PbrAssetLayoutSpec.CASSETTE_REEL_CENTER_Y - reelSize / 2f

            // 离线烘焙 3D 磁带外壳
            Image(
                painter = painterResource(id = R.drawable.pbr_cassette_body_3d),
                contentDescription = "3D 磁带机身",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )

            // 左侧 3D 旋转齿轮卷轴（graphicsLayer 延迟读值，60fps 零重组）
            Image(
                painter = painterResource(id = R.drawable.pbr_cassette_reel_3d),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .offset(x = leftReelX, y = reelY)
                    .size(reelSize)
                    .graphicsLayer { rotationZ = reelAngleDegProvider() },
            )

            // 右侧 3D 旋转齿轮卷轴（1.07x 差速盘绕 + 22° 初相，graphicsLayer 延迟读值零重组）
            Image(
                painter = painterResource(id = R.drawable.pbr_cassette_reel_3d),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .offset(x = rightReelX, y = reelY)
                    .size(reelSize)
                    .graphicsLayer {
                        rotationZ = PostcardFlipAndCassetteContract.computeRightReelAngleDeg(reelAngleDegProvider())
                    },
            )

            // 中央深色透明带窗实时动态电平微条（仅录音或播放时律动显示，静止态保持窗格纯净）
            if (isRecording || isPlaying) {
                val vuWidth = deckW * 0.16f
                val vuHeight = deckH * 0.14f
                val vuBarColor = if (isRecording) {
                    Color(0xFFE0533C).copy(alpha = 0.86f)
                } else {
                    Color(0xFFE2A84B).copy(alpha = 0.84f)
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = deckH * 0.56f - vuHeight)
                        .width(vuWidth)
                        .height(vuHeight),
                ) {
                    for (barIndex in 0 until 5) {
                        val sampleIndex = (barIndex * 14 / 5).coerceIn(0, 13)
                        Box(
                            modifier = Modifier
                                .width(2.2.dp)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    val rawSample = vuLevelProvider(sampleIndex)
                                    scaleY = (if (rawSample.isFinite()) rawSample else 0.14f).coerceIn(0.10f, 1f)
                                    transformOrigin = TransformOrigin(0.5f, 1f)
                                }
                                .clip(RoundedCornerShape(999.dp))
                                .background(vuBarColor),
                        )
                    }
                }
            }

            // 磁带纸标签顶栏：呼吸 LED 指示灯 + 状态文案 + 等宽计时器
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(0.76f)
                    .padding(top = deckH * 0.21f),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(10.dp),
                    ) {
                        if (isRecording || isPlaying) {
                            val ledGlowColor = if (isRecording) Color(0xFFD93B26) else Color(0xFFC58932)
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .graphicsLayer {
                                        alpha = if (isRecording) recLedAlphaState.value else 1f
                                    }
                                    .background(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                ledGlowColor.copy(alpha = 0.32f),
                                                Color.Transparent,
                                            ),
                                        ),
                                        shape = CircleShape,
                                    ),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .graphicsLayer {
                                    alpha = if (isRecording) recLedAlphaState.value else 1f
                                }
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isRecording -> Color(0xFFD93B26)
                                        isPlaying -> Color(0xFFC58932)
                                        hasVoiceMemo -> Color(0xFF6B8A5C)
                                        else -> Color(0xFF8C7E6C).copy(alpha = 0.52f)
                                    },
                                ),
                        )
                    }
                    Text(
                        text = statusText,
                        color = if (isRecording) Color(0xFFB83825) else Color(0xFF42382E),
                        fontSize = 8.5.sp,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }

                val displayTimeText = if (!isRecording && !isPlaying && hasVoiceMemo && displayTimeMs <= 0L) {
                    "--:--"
                } else {
                    formatTp7Time(displayTimeMs)
                }
                Text(
                    text = displayTimeText,
                    color = if (isRecording) Color(0xFFB83825) else Color(0xFF3A3128),
                    fontSize = 9.sp,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }

        // 2. 实体微凸物理控制键排（REC 红点、PLAY/PAUSE、删除重录）
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            CassetteTactileButton(
                label = if (isRecording) "停止" else "录音",
                contentDesc = if (isRecording) "停止录音" else "开始录音",
                isActive = isRecording,
                enabled = true,
                tactile = tactile,
                onClick = onToggleRecord,
                iconContent = {
                    Box(
                        modifier = Modifier
                            .size(if (isRecording) 7.dp else 8.dp)
                            .clip(if (isRecording) RoundedCornerShape(1.5.dp) else CircleShape)
                            .background(Color(0xFFD23D28)),
                    )
                },
            )

            CassetteTactileButton(
                label = if (isPlaying) "暂停" else "播放",
                contentDesc = if (isPlaying) "暂停播放" else "播放录音",
                isActive = isPlaying,
                enabled = hasVoiceMemo && !isRecording,
                tactile = tactile,
                onClick = onTogglePlayPause,
                iconContent = {
                    if (isPlaying) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(width = 2.5.dp, height = 8.dp)
                                    .clip(RoundedCornerShape(1.dp))
                                    .background(Color(0xFF3A3128)),
                            )
                            Box(
                                modifier = Modifier
                                    .size(width = 2.5.dp, height = 8.dp)
                                    .clip(RoundedCornerShape(1.dp))
                                    .background(Color(0xFF3A3128)),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = MuseumVectorIcons.PlayTriangle,
                            contentDescription = null,
                            tint = if (hasVoiceMemo && !isRecording) Color(0xFF3A3128) else Color(0xFF9C8F7E),
                            modifier = Modifier.size(11.dp),
                        )
                    }
                },
            )

            if (hasVoiceMemo && !isRecording) {
                CassetteTactileButton(
                    label = "重录",
                    contentDesc = "重新录制",
                    isActive = false,
                    enabled = true,
                    tactile = tactile,
                    onClick = onReRecordOrDeleteVoice,
                    iconContent = {
                        Icon(
                            imageVector = MuseumVectorIcons.Delete,
                            contentDescription = null,
                            tint = Color(0xFF9B4B39),
                            modifier = Modifier.size(11.dp),
                        )
                    },
                )
            }
        }
    }
}

/**
 * 明信片背面右上角「编辑 / 完成」独立胶囊按钮（独立作用域 + 0.92f 零重组按压弹簧）。
 */
@Composable
private fun PostcardBackEditPill(
    isBackEditing: Boolean,
    inkBlue: Color,
    tactile: TactileEngine?,
    onToggleBackEditing: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val editPillShape = RoundedCornerShape(999.dp)
    val editPillInteractionSource = remember { MutableInteractionSource() }
    val isEditPillPressed by editPillInteractionSource.collectIsPressedAsState()
    val editPillPressScaleState = animateFloatAsState(
        targetValue = if (isEditPillPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 560f),
        label = "back_edit_pill_press_scale",
    )
    LaunchedEffect(isEditPillPressed) {
        if (isEditPillPressed) tactile?.haptic(HapticCue.TICK)
    }
    val editPillBgColor by animateColorAsState(
        targetValue = if (isBackEditing) {
            Color(0xFF2B241E)
        } else {
            Color(0xFFE7D7BE).copy(alpha = 0.72f)
        },
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "back_edit_pill_bg",
    )
    val editPillBorderColor by animateColorAsState(
        targetValue = if (isBackEditing) {
            Color(0xFF2B241E)
        } else {
            Color(0xFF8C7A64).copy(alpha = 0.55f)
        },
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "back_edit_pill_border",
    )
    val editPillContentColor by animateColorAsState(
        targetValue = if (isBackEditing) Color(0xFFF6EFE3) else inkBlue,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "back_edit_pill_content",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .graphicsLayer {
                val pressScale = editPillPressScaleState.value
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(editPillShape)
            .background(editPillBgColor)
            .border(
                width = 0.6.dp,
                color = editPillBorderColor,
                shape = editPillShape,
            )
            .semantics {
                contentDescription = if (isBackEditing) "完成明信片背面编辑" else "编辑明信片背面"
                role = Role.Button
            }
            .clickable(
                interactionSource = editPillInteractionSource,
                indication = null,
                onClick = onToggleBackEditing,
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Icon(
            imageVector = if (isBackEditing) MuseumVectorIcons.Check else MuseumVectorIcons.Doodle,
            contentDescription = null,
            tint = editPillContentColor,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = if (isBackEditing) "完成" else "编辑",
            color = editPillContentColor,
            fontSize = 10.5.sp,
            fontFamily = LifeFonts.DisplaySerif,
            fontWeight = FontWeight.Medium,
        )
    }
}

/**
 * 实体微凸磁带物理小按键（按压下沉位移 + 暖白顶缘高光倒角）。
 */
@Composable
private fun CassetteTactileButton(
    label: String,
    contentDesc: String,
    isActive: Boolean,
    enabled: Boolean,
    tactile: TactileEngine? = null,
    onClick: () -> Unit,
    iconContent: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var wasPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isPressed) {
        if (isPressed && !wasPressed && enabled) {
            tactile?.haptic(HapticCue.TICK)
        }
        wasPressed = isPressed
    }
    val depressed = isPressed || isActive
    val pressOffsetYState = animateDpAsState(
        targetValue = if (depressed) 2.2.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 720f),
        label = "cassette_key_depress_y",
    )
    val keyScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 720f),
        label = "cassette_key_scale",
    )
    val keyShape = RoundedCornerShape(8.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .graphicsLayer {
                translationY = pressOffsetYState.value.toPx()
                val s = keyScaleState.value
                scaleX = s
                scaleY = s
                alpha = if (enabled) 1f else 0.48f
            }
            .shadow(
                elevation = if (depressed) 0.5.dp else 3.dp,
                shape = keyShape,
                ambientColor = Color(0xFF4A3826).copy(alpha = 0.30f),
                spotColor = Color(0xFF2E2012).copy(alpha = 0.42f),
            )
            .clip(keyShape)
            .background(
                Brush.verticalGradient(
                    if (depressed) {
                        listOf(Color(0xFFE1D5C3), Color(0xFFD5C7B2))
                    } else {
                        listOf(Color(0xFFFBF6EE), Color(0xFFEBE0CE))
                    },
                ),
            )
            .border(
                width = 0.75.dp,
                brush = if (isActive) {
                    SolidColor(Color(0xFFC84B36).copy(alpha = 0.55f))
                } else {
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFFFFFFFF).copy(alpha = 0.88f),
                            Color(0xFFBBA88E).copy(alpha = 0.65f),
                            Color(0xFF8C7961).copy(alpha = 0.75f),
                        ),
                    )
                },
                shape = keyShape,
            )
            .semantics {
                contentDescription = contentDesc
                role = Role.Button
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    tactile?.haptic(HapticCue.CLICK)
                    onClick()
                },
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        iconContent()
        Text(
            text = label,
            color = if (isActive) Color(0xFFB53B28) else Color(0xFF3C332A),
            fontSize = 9.5.sp,
            fontFamily = LifeFonts.DisplaySerif,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.5.sp,
            style = LocalTextStyle.current.copy(
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            maxLines = 1,
        )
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

