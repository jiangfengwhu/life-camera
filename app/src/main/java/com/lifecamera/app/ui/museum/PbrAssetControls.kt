package com.lifecamera.app.ui.museum

import android.content.Context
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lifecamera.app.R
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec

/**
 * 与离线 3D PBR 烘焙脚本 `scripts/generate_pbr_ui_assets.py` 严格 1:1 同步的归一化 UV 坐标与资源映射。
 *
 * 所有相框窗孔、4×4 插袋网格、TP-7 旋转唱片盘/OLED/三颗键槽都按以下归一化比例与烘焙 WebP 资产精准对齐，
 * 确保在任意屏幕密度与分辨率下实现零偏移、零黑边、零裁切的物理契合。
 */
object PbrAssetLayoutSpec {

    data class NormalizedRect(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    ) {
        val widthFraction: Float get() = right - left
        val heightFraction: Float get() = bottom - top
    }

    // --- 3 大物理相片载体 (900 x 1120) ---
    /** 相卡实体外轮廓区域（用于精确约束 AGSL 陀螺仪流光与正面铭牌，彻底杜绝透明阴影外缘的 90° 硬直角底块）。 */
    val CARRIER_CARD_BODY = NormalizedRect(left = 0.075f, top = 0.048f, right = 0.925f, bottom = 0.918f)
    val POLAROID_PHOTO_WELL = NormalizedRect(left = 0.130f, top = 0.098f, right = 0.870f, bottom = 0.742f)
    val ACRYLIC_PHOTO_WELL = NormalizedRect(left = 0.145f, top = 0.115f, right = 0.855f, bottom = 0.855f)
    val CERAMIC_PHOTO_WELL = NormalizedRect(left = 0.160f, top = 0.130f, right = 0.840f, bottom = 0.835f)

    // --- 详情页背面棉纸明信片 5 条信笺横线精确 UV (900 x 1120) ---
    const val POSTCARD_LINE_LEFT: Float = 0.115f
    const val POSTCARD_LINE_RIGHT: Float = 0.885f
    const val POSTCARD_FIRST_LINE_Y: Float = 0.220f
    const val POSTCARD_LINE_STEP_Y: Float = 0.0635f

    // --- 4×4 实体插袋相册纸页 (840 x 1320，微缩外边距与列间距略微拓宽单格风景画幅) ---
    val ALBUM_GRID_RECT = NormalizedRect(left = 0.128f, top = 0.052f, right = 0.954f, bottom = 0.948f)
    const val ALBUM_GRID_GAP_X: Float = 0.015f
    const val ALBUM_GRID_GAP_Y: Float = 0.015f

    // --- 翻页纸页相对硬壳底衬的对齐区域 (900 x 1400 -> 840 x 1320) ---
    val ALBUM_PAGE_IN_COVER = NormalizedRect(left = 0.058f, top = 0.036f, right = 0.902f, bottom = 0.936f)

    // --- Popsa 3D 精装画册跨页对齐区域 (1200 x 920) ---
    const val PHOTOBOOK_SPREAD_ASPECT_RATIO: Float = 1200f / 920f
    val PHOTOBOOK_SPREAD_RECT = NormalizedRect(left = 0.088f, top = 0.098f, right = 0.912f, bottom = 0.856f)

    // --- MD Vinyl 留声机 + TP-7 物理按键底座 (960 x 440) ---
    const val TP7_ASPECT_RATIO: Float = 960f / 440f
    const val TP7_PLATTER_CENTER_X: Float = 0.245f
    const val TP7_PLATTER_CENTER_Y: Float = 0.490f
    const val TP7_PLATTER_DIAMETER_HEIGHT_FRAC: Float = 0.775f
    const val MDVINYL_TONEARM_PIVOT_X: Float = 0.425f
    const val MDVINYL_TONEARM_PIVOT_Y: Float = 0.255f
    const val MDVINYL_TONEARM_WIDTH_FRAC: Float = 0.145f
    const val MDVINYL_TONEARM_HEIGHT_FRAC: Float = 0.720f
    const val MDVINYL_TONEARM_ORIGIN_Y: Float = 0.180f
    val TP7_OLED_WINDOW = NormalizedRect(left = 0.495f, top = 0.145f, right = 0.938f, bottom = 0.495f)
    val TP7_KEYS_ROW = NormalizedRect(left = 0.495f, top = 0.592f, right = 0.936f, bottom = 0.865f)

    // --- Round 36 极简 46dp PBR 细条磁带与物理编辑微开关 ---
    const val CASSETTE_STRIP_HEIGHT_DP: Int = 46
    const val CASSETTE_STRIP_CORNER_DP: Int = 10
    const val CASSETTE_MICRO_REEL_DP: Int = 16
    const val EDIT_MICRO_SWITCH_VISUAL_DP: Int = 34
    const val EDIT_MICRO_SWITCH_TOUCH_DP: Int = 44

    fun photoWellForTheme(theme: ExhibitMatTheme): NormalizedRect = when (theme) {
        ExhibitMatTheme.CREAM_OAK -> POLAROID_PHOTO_WELL
        ExhibitMatTheme.PURE_MINIMAL -> ACRYLIC_PHOTO_WELL
        ExhibitMatTheme.MINT_SALT -> CERAMIC_PHOTO_WELL
    }

    @DrawableRes
    fun carrierBaseDrawable(theme: ExhibitMatTheme): Int = when (theme) {
        ExhibitMatTheme.CREAM_OAK -> R.drawable.pbr_carrier_polaroid_base
        ExhibitMatTheme.PURE_MINIMAL -> R.drawable.pbr_carrier_acrylic_base
        ExhibitMatTheme.MINT_SALT -> R.drawable.pbr_carrier_ceramic_base
    }

    @DrawableRes
    fun carrierOverlayDrawable(theme: ExhibitMatTheme): Int = when (theme) {
        ExhibitMatTheme.CREAM_OAK -> R.drawable.pbr_carrier_polaroid_overlay
        ExhibitMatTheme.PURE_MINIMAL -> R.drawable.pbr_carrier_acrylic_overlay
        ExhibitMatTheme.MINT_SALT -> R.drawable.pbr_carrier_ceramic_overlay
    }

    @DrawableRes
    fun swatchDrawable(theme: ExhibitMatTheme): Int = when (theme) {
        ExhibitMatTheme.CREAM_OAK -> R.drawable.pbr_swatch_polaroid
        ExhibitMatTheme.PURE_MINIMAL -> R.drawable.pbr_swatch_acrylic
        ExhibitMatTheme.MINT_SALT -> R.drawable.pbr_swatch_ceramic
    }
}

/**
 * 摄影棚自然光奶油洞石桌台背景资产层。
 */
@Composable
fun PbrStudioDeskBackground(
    modifier: Modifier = Modifier,
    alpha: Float = 0.94f,
) {
    Image(
        painter = painterResource(id = R.drawable.pbr_studio_desk_bg),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha },
    )
}

/** 仅用于单测观测组合与绘制/变换帧读值的零开销内部探针；生产环境恒为 null。 */
internal var pbrControlsComposeProbe: ((String) -> Unit)? = null
internal var pbrControlsTintColorProbe: ((Color) -> Unit)? = null
internal var pbrControlsTransformProbe: ((String, Float) -> Unit)? = null

private fun readPbrControlsSystemAnimatorDurationScale(context: Context): Float =
    runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE,
        )
    }.getOrDefault(ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE)

/**
 * 统一解析全站 PBR 硬件控件库的减弱动效策略：
 * - 显式传入 [isReducedMotionOverride] 时优先采用覆写值；
 * - 否则融合 `tactile?.reducedMotionEnabled == true` 与系统 `Settings.Global.ANIMATOR_DURATION_SCALE`
 *   经 [ReducedMotionAdaptationSpec.resolveMotionPolicy] 解析结果，无权限/异常时安全回退 `1f`。
 */
@Composable
fun rememberPbrControlsReducedMotion(
    tactile: TactileEngine? = null,
    isReducedMotionOverride: Boolean? = null,
): Boolean {
    if (isReducedMotionOverride != null) return isReducedMotionOverride
    if (tactile?.reducedMotionEnabled == true) return true
    val context = LocalContext.current
    val policy = remember(context) {
        ReducedMotionAdaptationSpec.resolveMotionPolicy(
            readPbrControlsSystemAnimatorDurationScale(context),
        )
    }
    return policy.isReducedMotion
}

/**
 * Popsa 暖珍珠摄影棚画廊背景（#F9F7F3 -> #EFECE6，离线 3D PBR 烘焙资产，支持布面主题平滑过渡）。
 */
@Composable
fun PbrPopsaGalleryBackground(
    modifier: Modifier = Modifier,
    tintOverlay: Color = Color.Transparent,
    isReducedMotion: Boolean? = null,
) {
    val composeProbe = pbrControlsComposeProbe
    if (composeProbe != null) {
        SideEffect { composeProbe("popsaGalleryBg") }
    }
    val resolvedReducedMotion = rememberPbrControlsReducedMotion(
        isReducedMotionOverride = isReducedMotion,
    )
    val animatedTintState: State<Color> = animateColorAsState(
        targetValue = tintOverlay,
        animationSpec = if (resolvedReducedMotion) snap() else tween(durationMillis = 320),
        label = "popsaGalleryBgTint",
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithContent {
                drawContent()
                val tint = animatedTintState.value
                pbrControlsTintColorProbe?.invoke(tint)
                if (tint.alpha > 0.001f) {
                    drawRect(color = tint)
                }
            },
    ) {
        Image(
            painter = painterResource(id = R.drawable.pbr_popsa_gallery_bg),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * 暖阳地中海灰泥墙背景（`pbr_rack_sunlit_wall`，1:1 复刻 `docs/书架.mp4` 暖阳斜射窗光与顶部 22% 奶油柔雾）。
 */
@Composable
fun PbrRackSunlitWallBackground(
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(id = R.drawable.pbr_rack_sunlit_wall),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.fillMaxSize(),
    )
}

/**
 * Fomz 深邃哑光暗房炭黑底色背景（#141414 + 极细微哑光颗粒，离线 PBR 烘焙资产）。
 */
@Composable
fun PbrFomzDarkroomBackground(
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(id = R.drawable.pbr_fomz_darkroom_bg),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.fillMaxSize(),
    )
}

/**
 * Popsa 经典底部纯白立体悬浮圆形按钮（按压 `scale = 0.92f` + `TextHandleMove` 触觉反馈）。
 */
@Composable
fun PopsaFloatingCircleButton(
    onClick: () -> Unit,
    contentDescription: String,
    @DrawableRes backgroundRes: Int,
    size: Dp,
    modifier: Modifier = Modifier,
    isReducedMotion: Boolean? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val resolvedReducedMotion = rememberPbrControlsReducedMotion(
        isReducedMotionOverride = isReducedMotion,
    )
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = if (resolvedReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.78f,
                stiffness = Spring.StiffnessHigh,
            )
        },
        label = "popsaCircleBtnScale",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val pressScale = pressScaleState.value
                scaleX = pressScale
                scaleY = pressScale
                clip = false
            }
            .semantics {
                this.contentDescription = contentDescription
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
    ) {
        Image(
            painter = painterResource(id = backgroundRes),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = if (isPressed) 1.dp.toPx() else (-1.5).dp.toPx()
                },
            content = content,
        )
    }
}

/**
 * 通用 3D PBR 烘焙圆形实体按键（`pbr_btn_circle_up` / `pbr_btn_circle_down`）。
 *
 * 按下瞬间切换至凹陷态资产并伴随微幅物理键程阻尼回弹，零 `Canvas` 绘制、零闪烁。
 */
@Composable
fun PbrCircleActionButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    isActive: Boolean = false,
    enabled: Boolean = true,
    isReducedMotion: Boolean? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val resolvedReducedMotion = rememberPbrControlsReducedMotion(
        isReducedMotionOverride = isReducedMotion,
    )
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressedOrActive = isPressed || isActive
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = if (resolvedReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.78f,
                stiffness = Spring.StiffnessHigh,
            )
        },
        label = "pbrCirclePressScale",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val pressScale = pressScaleState.value
                scaleX = pressScale
                scaleY = pressScale
                alpha = if (enabled) 1f else 0.48f
            }
            .semantics {
                this.contentDescription = contentDescription
                this.selected = isActive
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Image(
            painter = painterResource(
                id = if (pressedOrActive) R.drawable.pbr_btn_circle_down else R.drawable.pbr_btn_circle_up,
            ),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = if (pressedOrActive) 0.8.dp.toPx() else 0f
                },
            content = content,
        )
    }
}

/**
 * 通用 3D PBR 烘焙长条胶囊实体按钮（`pbr_btn_pill_up` / `pbr_btn_pill_down`）。
 */
@Composable
fun PbrPillActionButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    minWidth: Dp = 84.dp,
    isActive: Boolean = false,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
    isReducedMotion: Boolean? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val resolvedReducedMotion = rememberPbrControlsReducedMotion(
        isReducedMotionOverride = isReducedMotion,
    )
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressedOrActive = isPressed || isActive
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.965f else 1f,
        animationSpec = if (resolvedReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.80f,
                stiffness = Spring.StiffnessHigh,
            )
        },
        label = "pbrPillPressScale",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(height)
            .widthIn(min = minWidth)
            .graphicsLayer {
                val pressScale = pressScaleState.value
                scaleX = pressScale
                scaleY = pressScale
                alpha = if (enabled) 1f else 0.48f
            }
            .semantics {
                this.contentDescription = contentDescription
                this.selected = isActive
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Image(
            painter = painterResource(
                id = if (pressedOrActive) R.drawable.pbr_btn_pill_down else R.drawable.pbr_btn_pill_up,
            ),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(contentPadding)
                .graphicsLayer {
                    translationY = if (pressedOrActive) 0.7.dp.toPx() else 0f
                },
            content = content,
        )
    }
}

/**
 * 3D PBR 烘焙微缩材质圆粒（拍立得厚卡 / 磨砂亚克力 / 糖果搪瓷）。
 */
@Composable
fun PbrMaterialSwatchButton(
    theme: ExhibitMatTheme,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    isReducedMotion: Boolean? = null,
) {
    val resolvedReducedMotion = rememberPbrControlsReducedMotion(
        isReducedMotionOverride = isReducedMotion,
    )
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = when {
            isPressed -> 0.92f
            selected -> 1.07f
            else -> 0.95f
        },
        animationSpec = if (resolvedReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.76f,
                stiffness = Spring.StiffnessMedium,
            )
        },
        label = "pbrSwatchScale",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val scale = scaleState.value
                pbrControlsTransformProbe?.invoke("swatch_${theme.name}", scale)
                scaleX = scale
                scaleY = scale
                alpha = if (selected) 1f else 0.78f
            }
            .semantics {
                this.contentDescription = theme.materialLabel
                this.selected = selected
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            ),
    ) {
        Image(
            painter = painterResource(id = PbrAssetLayoutSpec.swatchDrawable(theme)),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * 零文字拉丝香槟金黑胶+声波微雕铭牌（同时用于首页已录音拍立得宽下巴右下角与详情页正面右下角）：
 * - 100% 零文字、零 Compose Canvas 绘制，由 `MuseumVectorIcons.MiniVinyl` 与 3 根圆角声波竖条组成；
 * - 让用户打开 App 第 1 秒即可一眼识别「会发声的拍立得」。
 */
@Composable
internal fun PolaroidVoiceVinylBadge(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentDescription: String = "此照片包含语音留声",
) {
    val badgeShape = RoundedCornerShape(10.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.5.dp),
        modifier = modifier
            .shadow(
                elevation = 2.dp,
                shape = badgeShape,
                ambientColor = Color(0xFF5A4933).copy(alpha = 0.22f),
                spotColor = Color(0xFF5A4933).copy(alpha = 0.26f),
            )
            .clip(badgeShape)
            .background(
                Brush.linearGradient(
                    0.0f to Color(0xFFF3E8D3),
                    0.48f to Color(0xFFE5D2B2),
                    1.0f to Color(0xFFD8BE96),
                ),
            )
            .border(
                width = 0.85.dp,
                brush = Brush.verticalGradient(
                    0.0f to Color(0xFFFFFDF8).copy(alpha = 0.88f),
                    1.0f to Color(0xFFB3986F).copy(alpha = 0.72f),
                ),
                shape = badgeShape,
            )
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .semantics {
                this.contentDescription = contentDescription
            },
    ) {
        Icon(
            imageVector = MuseumVectorIcons.MiniVinyl,
            contentDescription = null,
            tint = Color(0xFF4E3F2C),
            modifier = Modifier.size(13.5.dp),
        )
        // 3 根低饱和微声波竖条（纯 Box，零 Canvas）
        Row(
            horizontalArrangement = Arrangement.spacedBy(1.5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 1.5.dp, height = 4.5.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF9C4B38).copy(alpha = 0.78f)),
            )
            Box(
                modifier = Modifier
                    .size(width = 1.5.dp, height = 8.5.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF9C4B38).copy(alpha = 0.92f)),
            )
            Box(
                modifier = Modifier
                    .size(width = 1.5.dp, height = 5.5.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF9C4B38).copy(alpha = 0.78f)),
            )
        }
    }
}

/**
 * Round 37/38 全站 4 层极致拟物 PBR 实体硬件长键材质风格（Teenage Engineering / Braun / Leica 工艺）。
 */
enum class PbrHardwarePillStyle(
    @DrawableRes val capRes: Int,
    @DrawableRes val wellRes: Int = R.drawable.pbr_btn_pill_obsidian_well,
    val defaultContentColor: Color = Color(0xFF1C1612),
) {
    /** 黑曜石阳极氧化拉丝铝实体长键帽 */
    OBSIDIAN(
        capRes = R.drawable.pbr_btn_pill_obsidian_cap,
        defaultContentColor = Color(0xFFFBF7F0),
    ),

    /** 暖象牙微哑陶瓷立体长键帽 */
    IVORY(
        capRes = R.drawable.pbr_btn_pill_ivory_cap,
        defaultContentColor = Color(0xFF241C16),
    ),

    /** 暖黄铜/暖赤陶黄铜车削金属立体长键帽（锁定高对比深炭 #1C1612 字色） */
    BRASS(
        capRes = R.drawable.pbr_btn_pill_brass_cap,
        defaultContentColor = Color(0xFF1C1612),
    ),

    /** 宽比例通栏暖古铜陶土阳极氧化金属长键（640×112 专属凹槽与键帽，呼应 #C25B3A 色相） */
    TERRACOTTA_BAR(
        capRes = R.drawable.pbr_btn_bar_terracotta_cap,
        wellRes = R.drawable.pbr_btn_bar_terracotta_well,
        defaultContentColor = Color(0xFFFFFDF9),
    ),

    /** 宽比例通栏暖象牙微哑陶瓷长键（640×112 专属象牙键帽 + 宽比例凹槽，消除通栏禁用态左右圆角拉伸畸变） */
    IVORY_BAR(
        capRes = R.drawable.pbr_btn_bar_ivory_cap,
        wellRes = R.drawable.pbr_btn_bar_terracotta_well,
        defaultContentColor = Color(0xFF241C16),
    ),
}

/**
 * Round 94 实体硬件按键按压光学契约（纯 Kotlin，零 Android 依赖）：
 * - 键帽顶沿 `0.6.dp` 动态受光微倒角：静止态按 5 大材质与圆键分别给出基准微光，按压下陷后平滑收敛至 `35%`（乘子 `1f - 0.65f * p`），模拟键帽沉入 CNC 金属凹槽避开顶光；
 * - 槽内暖暗影收紧：按压下陷时线性叠投 `#140F0A` 暖暗影（胶囊长键 `0f -> 0.09f`，圆形金属键 `0f -> 0.10f`）。
 */
internal object PbrHardwareKeyPressOpticsSpec {
    const val TOP_BEVEL_WIDTH_DP: Float = 0.6f
    const val TOP_BEVEL_PRESSED_ATTENUATION: Float = 0.65f
    const val TOP_BEVEL_PRESSED_MIN_FACTOR: Float = 0.35f

    const val OBSIDIAN_TOP_BEVEL_ARGB: Long = 0xFFFFF8EEL
    const val OBSIDIAN_TOP_BEVEL_BASE_ALPHA: Float = 0.14f

    const val IVORY_TOP_BEVEL_ARGB: Long = 0xFFFFFFFFL
    const val IVORY_TOP_BEVEL_BASE_ALPHA: Float = 0.34f

    const val BRASS_TOP_BEVEL_ARGB: Long = 0xFFFFF3D6L
    const val BRASS_TOP_BEVEL_BASE_ALPHA: Float = 0.28f

    const val TERRACOTTA_BAR_TOP_BEVEL_ARGB: Long = 0xFFFFEDE0L
    const val TERRACOTTA_BAR_TOP_BEVEL_BASE_ALPHA: Float = 0.24f

    const val ROUND_TOP_BEVEL_ARGB: Long = 0xFFFFF8EEL
    const val ROUND_TOP_BEVEL_BASE_ALPHA: Float = 0.22f

    const val RECESS_SHADOW_WARM_ARGB: Long = 0xFF140F0AL
    const val PILL_RECESS_SHADOW_MAX_ALPHA: Float = 0.09f
    const val ROUND_RECESS_SHADOW_MAX_ALPHA: Float = 0.10f

    fun clampPressProgress(pressProgress: Float): Float =
        if (!pressProgress.isFinite()) 0f else pressProgress.coerceIn(0f, 1f)

    fun topBevelColorArgb(style: PbrHardwarePillStyle): Long = when (style) {
        PbrHardwarePillStyle.OBSIDIAN -> OBSIDIAN_TOP_BEVEL_ARGB
        PbrHardwarePillStyle.IVORY, PbrHardwarePillStyle.IVORY_BAR -> IVORY_TOP_BEVEL_ARGB
        PbrHardwarePillStyle.BRASS -> BRASS_TOP_BEVEL_ARGB
        PbrHardwarePillStyle.TERRACOTTA_BAR -> TERRACOTTA_BAR_TOP_BEVEL_ARGB
    }

    fun baseTopBevelAlpha(style: PbrHardwarePillStyle): Float = when (style) {
        PbrHardwarePillStyle.OBSIDIAN -> OBSIDIAN_TOP_BEVEL_BASE_ALPHA
        PbrHardwarePillStyle.IVORY, PbrHardwarePillStyle.IVORY_BAR -> IVORY_TOP_BEVEL_BASE_ALPHA
        PbrHardwarePillStyle.BRASS -> BRASS_TOP_BEVEL_BASE_ALPHA
        PbrHardwarePillStyle.TERRACOTTA_BAR -> TERRACOTTA_BAR_TOP_BEVEL_BASE_ALPHA
    }

    fun resolveTopBevelAlpha(style: PbrHardwarePillStyle, pressProgress: Float): Float {
        val clampedP = clampPressProgress(pressProgress)
        return baseTopBevelAlpha(style) * (1f - TOP_BEVEL_PRESSED_ATTENUATION * clampedP)
    }

    fun resolveRoundTopBevelAlpha(pressProgress: Float): Float {
        val clampedP = clampPressProgress(pressProgress)
        return ROUND_TOP_BEVEL_BASE_ALPHA * (1f - TOP_BEVEL_PRESSED_ATTENUATION * clampedP)
    }

    fun resolveRecessShadowAlpha(isRoundKey: Boolean, pressProgress: Float): Float {
        val clampedP = clampPressProgress(pressProgress)
        val maxAlpha = if (isRoundKey) ROUND_RECESS_SHADOW_MAX_ALPHA else PILL_RECESS_SHADOW_MAX_ALPHA
        return maxAlpha * clampedP
    }
}

/**
 * 4 层极致拟物 PBR 实体硬件长键（零 Compose 绘制画布、零高频重组）：
 * 1. 精密 CNC 凹槽底座（`pbr_btn_pill_obsidian_well`）；
 * 2. 立体微拱车削键帽（`pbr_btn_pill_obsidian_cap` / `pbr_btn_pill_ivory_cap` / `pbr_btn_pill_brass_cap`），
 *    带 2.2~2.5dp 立体侧壁裙边与 0.75dp 顶面微倒角高光；
 * 3. 清晰内雕图标/标签内容层；
 * 4. 按下瞬间在 `graphicsLayer` 零重组下沉 `+1.8.dp` + `scale = 0.985f`，并伴随上升沿 `HapticCue.TICK`。
 */
@Composable
fun PbrHardwarePillButton(
    onClick: () -> Unit,
    contentDescription: String,
    style: PbrHardwarePillStyle,
    modifier: Modifier = Modifier,
    height: Dp = 46.dp,
    minWidth: Dp = 84.dp,
    enabled: Boolean = true,
    tactile: TactileEngine? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp),
    capTintOverlay: Color = Color.Transparent,
    capTintOverlayProvider: () -> Color = { capTintOverlay },
    capOverlayContent: (@Composable BoxScope.() -> Unit)? = null,
    extraScaleProvider: () -> Float = { 1f },
    pressLabel: String = "pbrHardwarePillPress",
    isReducedMotion: Boolean? = null,
    pressProgressOverrideForPreview: Float? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val resolvedReducedMotion = rememberPbrControlsReducedMotion(
        tactile = tactile,
        isReducedMotionOverride = isReducedMotion,
    )
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var wasPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isPressed, enabled) {
        if (isPressed && !wasPressed && enabled) {
            tactile?.haptic(HapticCue.TICK)
        }
        wasPressed = isPressed
    }
    val pressProgressState = animateFloatAsState(
        targetValue = if (isPressed && enabled) 1f else 0f,
        animationSpec = if (resolvedReducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.72f, stiffness = 560f)
        },
        label = pressLabel,
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(height)
            .widthIn(min = minWidth)
            .graphicsLayer {
                val extraScale = extraScaleProvider()
                scaleX = extraScale
                scaleY = extraScale
                alpha = if (enabled) 1f else 0.56f
            }
            .semantics {
                this.contentDescription = contentDescription
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        // 层 ①：精密 CNC 凹槽底座 Well（支持宽比例通栏专属凹槽）
        Image(
            painter = painterResource(id = style.wellRes),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.matchParentSize(),
        )
        // 层 ② + ③：立体微拱键帽 Cap + 内雕图标/文案（按下时 graphicsLayer 零重组下沉 +1.8.dp + 0.985f）
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    val p = pressProgressState.value
                    val effectiveP = if (pressProgressOverrideForPreview != null) {
                        PbrHardwareKeyPressOpticsSpec.clampPressProgress(pressProgressOverrideForPreview)
                    } else {
                        p
                    }
                    pbrControlsTransformProbe?.invoke(pressLabel, effectiveP)
                    translationY = effectiveP * 1.8.dp.toPx()
                    val s = 1f - 0.015f * effectiveP
                    scaleX = s
                    scaleY = s
                },
        ) {
            Image(
                painter = painterResource(id = style.capRes),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.matchParentSize(),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .padding(horizontal = 6.dp, vertical = 5.dp)
                    .clip(CircleShape)
                    .drawBehind {
                        val tint = capTintOverlayProvider()
                        if (tint.alpha > 0.001f) {
                            drawRect(color = tint)
                        }
                    }
                    .drawWithCache {
                        val bevelStrokePx = PbrHardwareKeyPressOpticsSpec.TOP_BEVEL_WIDTH_DP.dp.toPx()
                        val halfStroke = bevelStrokePx * 0.5f
                        val bevelW = (size.width - bevelStrokePx).coerceAtLeast(0f)
                        val bevelH = (size.height - bevelStrokePx).coerceAtLeast(0f)
                        val bevelCornerRadius = CornerRadius((bevelH * 0.5f).coerceAtLeast(0f))
                        val bevelStroke = Stroke(width = bevelStrokePx)
                        val bevelBaseColor = Color(PbrHardwareKeyPressOpticsSpec.topBevelColorArgb(style))
                        val topBevelBrush = Brush.verticalGradient(
                            0.0f to bevelBaseColor,
                            0.38f to bevelBaseColor.copy(alpha = 0.32f),
                            0.62f to Color.Transparent,
                            1.0f to Color.Transparent,
                        )
                        val warmShadowColor = Color(PbrHardwareKeyPressOpticsSpec.RECESS_SHADOW_WARM_ARGB)
                        val recessShadowBrush = Brush.verticalGradient(
                            0.0f to warmShadowColor.copy(alpha = PbrHardwareKeyPressOpticsSpec.PILL_RECESS_SHADOW_MAX_ALPHA),
                            0.55f to warmShadowColor.copy(alpha = PbrHardwareKeyPressOpticsSpec.PILL_RECESS_SHADOW_MAX_ALPHA * 0.68f),
                            1.0f to warmShadowColor.copy(alpha = PbrHardwareKeyPressOpticsSpec.PILL_RECESS_SHADOW_MAX_ALPHA * 0.28f),
                        )
                        onDrawWithContent {
                            drawContent()
                            val p = if (pressProgressOverrideForPreview != null) {
                                PbrHardwareKeyPressOpticsSpec.clampPressProgress(pressProgressOverrideForPreview)
                            } else {
                                pressProgressState.value
                            }
                            val recessAlpha = PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(
                                isRoundKey = false,
                                pressProgress = p,
                            )
                            if (recessAlpha > 0.0005f) {
                                drawRect(
                                    brush = recessShadowBrush,
                                    alpha = (recessAlpha / PbrHardwareKeyPressOpticsSpec.PILL_RECESS_SHADOW_MAX_ALPHA)
                                        .coerceIn(0f, 1f),
                                )
                            }
                            val topBevelAlpha = PbrHardwareKeyPressOpticsSpec.resolveTopBevelAlpha(
                                style = style,
                                pressProgress = p,
                            )
                            if (topBevelAlpha > 0.0005f && bevelW > 0f && bevelH > 0f) {
                                drawRoundRect(
                                    brush = topBevelBrush,
                                    topLeft = Offset(halfStroke, halfStroke),
                                    size = Size(bevelW, bevelH),
                                    cornerRadius = bevelCornerRadius,
                                    alpha = topBevelAlpha.coerceIn(0f, 1f),
                                    style = bevelStroke,
                                )
                            }
                        }
                    },
            ) {
                capOverlayContent?.invoke(this)
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(contentPadding)
                    .graphicsLayer {
                        translationY = (-0.8).dp.toPx()
                    },
                content = content,
            )
        }
    }
}

/**
 * 4 层极致拟物 PBR 实体硬件圆形功能键（复用精密圆凹槽 `pbr_btn_edit_well` + 车削拉丝圆键帽 `pbr_btn_round_metal_cap`）：
 * - 按下瞬间在 `graphicsLayer` 零重组下沉 `+1.8.dp` + `scale = 0.985f`，零 Compose 绘制画布。
 */
@Composable
fun PbrHardwareRoundButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    enabled: Boolean = true,
    tactile: TactileEngine? = null,
    pressLabel: String = "pbrHardwareRoundPress",
    isReducedMotion: Boolean? = null,
    pressProgressOverrideForPreview: Float? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val resolvedReducedMotion = rememberPbrControlsReducedMotion(
        tactile = tactile,
        isReducedMotionOverride = isReducedMotion,
    )
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var wasPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isPressed, enabled) {
        if (isPressed && !wasPressed && enabled) {
            tactile?.haptic(HapticCue.TICK)
        }
        wasPressed = isPressed
    }
    val pressProgressState = animateFloatAsState(
        targetValue = if (isPressed && enabled) 1f else 0f,
        animationSpec = if (resolvedReducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.70f, stiffness = 560f)
        },
        label = pressLabel,
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                alpha = if (enabled) 1f else 0.52f
            }
            .semantics {
                this.contentDescription = contentDescription
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        // 层 ①：精密圆形凹槽底座 Well（0 KB 增量复用 pbr_btn_edit_well）
        Image(
            painter = painterResource(id = R.drawable.pbr_btn_edit_well),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
        // 层 ② + ③：车削拉丝圆键帽 Cap + 内雕图标（graphicsLayer 零重组下沉 +1.8.dp + 0.985f）
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = pressProgressState.value
                    val effectiveP = if (pressProgressOverrideForPreview != null) {
                        PbrHardwareKeyPressOpticsSpec.clampPressProgress(pressProgressOverrideForPreview)
                    } else {
                        p
                    }
                    pbrControlsTransformProbe?.invoke(pressLabel, effectiveP)
                    translationY = effectiveP * 1.8.dp.toPx()
                    val s = 1f - 0.015f * effectiveP
                    scaleX = s
                    scaleY = s
                },
        ) {
            Image(
                painter = painterResource(id = R.drawable.pbr_btn_round_metal_cap),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize(0.704f)
                    .graphicsLayer {
                        translationY = (-0.6).dp.toPx()
                    }
                    .clip(CircleShape)
                    .drawWithCache {
                        val bevelStrokePx = PbrHardwareKeyPressOpticsSpec.TOP_BEVEL_WIDTH_DP.dp.toPx()
                        val bevelRadius = ((this.size.minDimension - bevelStrokePx) * 0.5f).coerceAtLeast(0f)
                        val bevelStroke = Stroke(width = bevelStrokePx)
                        val bevelBaseColor = Color(PbrHardwareKeyPressOpticsSpec.ROUND_TOP_BEVEL_ARGB)
                        val topBevelBrush = Brush.verticalGradient(
                            0.0f to bevelBaseColor,
                            0.38f to bevelBaseColor.copy(alpha = 0.32f),
                            0.62f to Color.Transparent,
                            1.0f to Color.Transparent,
                        )
                        val warmShadowColor = Color(PbrHardwareKeyPressOpticsSpec.RECESS_SHADOW_WARM_ARGB)
                        val recessShadowBrush = Brush.verticalGradient(
                            0.0f to warmShadowColor.copy(alpha = PbrHardwareKeyPressOpticsSpec.ROUND_RECESS_SHADOW_MAX_ALPHA),
                            0.55f to warmShadowColor.copy(alpha = PbrHardwareKeyPressOpticsSpec.ROUND_RECESS_SHADOW_MAX_ALPHA * 0.68f),
                            1.0f to warmShadowColor.copy(alpha = PbrHardwareKeyPressOpticsSpec.ROUND_RECESS_SHADOW_MAX_ALPHA * 0.28f),
                        )
                        onDrawWithContent {
                            drawContent()
                            val p = if (pressProgressOverrideForPreview != null) {
                                PbrHardwareKeyPressOpticsSpec.clampPressProgress(pressProgressOverrideForPreview)
                            } else {
                                pressProgressState.value
                            }
                            val recessAlpha = PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(
                                isRoundKey = true,
                                pressProgress = p,
                            )
                            if (recessAlpha > 0.0005f) {
                                drawCircle(
                                    brush = recessShadowBrush,
                                    alpha = (recessAlpha / PbrHardwareKeyPressOpticsSpec.ROUND_RECESS_SHADOW_MAX_ALPHA)
                                        .coerceIn(0f, 1f),
                                )
                            }
                            val topBevelAlpha = PbrHardwareKeyPressOpticsSpec.resolveRoundTopBevelAlpha(
                                pressProgress = p,
                            )
                            if (topBevelAlpha > 0.0005f && bevelRadius > 0f) {
                                drawCircle(
                                    brush = topBevelBrush,
                                    radius = bevelRadius,
                                    alpha = topBevelAlpha.coerceIn(0f, 1f),
                                    style = bevelStroke,
                                )
                            }
                        }
                    },
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = (-0.6).dp.toPx()
                    },
                content = content,
            )
        }
    }
}
