package com.lifecamera.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.rive.runtime.kotlin.core.Fit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * 8 叶片枪灰阳极氧化机械光圈隔膜物理与材质契约（对标 Leica M11 / Hasselblad X2D / Zeiss Planar）：
 * - 枪灰阳极氧化钢片色板：`#17191E` ~ `#242830`（绝非纯黑剪影或浅色纸片）；
 * - 8 叶片真实几何重叠旋转：附带沿叶片弧向延伸的微拉丝各向异性反光、相邻重叠叶片接触环境光遮蔽（Blade Overlap Contact AO）与内缘 `0.5.dp` 精密倒角冷银捕光；
 * - 非对称机械节拍：闭合凌厉迅捷如镜间机械快门，张开带有细腻物理回弹缓冲；
 * - 完全张开后（`closure <= 0.005f`）零像素残留、零 GPU 绘制、零触摸事件拦截。
 */
object IrisShutterContract {
    const val BLADE_COUNT: Int = 8
    const val IDLE_ZERO_RESIDUE_THRESHOLD: Float = 0.005f
    const val INNER_BEVEL_STROKE_DP: Float = 0.5f
    const val OVERLAP_AO_STROKE_DP: Float = 2.6f

    /** 枪灰阳极氧化钢片暗部/中调/亮部十六进制色值（#17191E ~ #242830） */
    const val BLADE_GUNMETAL_DARK_HEX: Long = 0xFF17191EL
    const val BLADE_GUNMETAL_MID_HEX: Long = 0xFF1D2027L
    const val BLADE_GUNMETAL_LIGHT_HEX: Long = 0xFF242830L
    const val INNER_BEVEL_SILVER_HEX: Long = 0xFFCBD5E1L
    const val OVERLAP_CONTACT_AO_HEX: Long = 0xFF07080BL

    /** 叶片闭合旋转角行程（弧度），确保闭合/张开呈真实几何重叠旋转而非简单缩放 */
    const val MECHANICAL_ROTATION_SWEEP_RAD: Float = 0.52f

    /** 判断当前闭合度是否需要绘制（<= 0.005f 完全跳过，保证零像素残留） */
    fun shouldRender(closure: Float): Boolean =
        closure.isFinite() && closure > IDLE_ZERO_RESIDUE_THRESHOLD

    /**
     * 非对称机械镜间光圈节拍映射：
     * - 闭合阶段（`isOpening = false`）：前段迅捷凌厉收拢（幂次 `0.78f`），瞬间锁定针孔；
     * - 张开阶段（`isOpening = true`）：带有细腻物理回弹阻尼缓冲（平滑 S 曲线叠加微阻尼余韵），避免机械生硬卡顿。
     */
    fun mapMechanicalClosure(rawClosure: Float, isOpening: Boolean = false): Float {
        if (!rawClosure.isFinite()) return 0f
        val c = rawClosure.coerceIn(0f, 1f)
        if (c <= IDLE_ZERO_RESIDUE_THRESHOLD) return 0f
        if (c >= 0.999f) return 1f
        return if (!isOpening) {
            // 闭合凌厉迅捷：快速加速收口
            c.pow(0.78f).coerceIn(0f, 1f)
        } else {
            // 张开细腻缓冲：平滑出槽并带柔和阻尼尾段
            val smooth = c * c * (3f - 2f * c)
            (c * 0.35f + smooth * 0.65f).coerceIn(0f, 1f)
        }
    }

    /** 计算当前闭合度下的叶片机械旋转角（弧度） */
    fun computeBladeRotationRad(mechanicalClosure: Float): Double =
        mechanicalClosure.coerceIn(0f, 1f).toDouble() * MECHANICAL_ROTATION_SWEEP_RAD
}

/**
 * 8 叶片枪灰金属机械光圈隔膜遮罩组件（Leica M11 / Hasselblad X2D / Zeiss Planar 基准）：
 * - 优先通过 [RiveMechanicalView] 加载 `res/raw/iris_shutter.riv` 状态机资产；
 * - 未内置 `.riv` 时无缝回退至零分配高精 Canvas 8 叶片枪灰阳极氧化金属隔膜渲染：
 *   1. 枪灰阳极氧化钢片（`#17191E` ~ `#242830`）+ 沿叶片弧向延伸的微拉丝各向异性反光；
 *   2. 相邻重叠叶片边缘的细腻接触环境光遮蔽（Blade Overlap Contact AO）；
 *   3. 内缘精密 `0.5.dp` 倒角捕光（掠射冷银高光）；
 * - `closure <= 0.005f` 时立即早退，完全张开后零像素残留、零触摸事件拦截。
 */
@Composable
fun IrisShutterOverlay(
    closure: Float,
    modifier: Modifier = Modifier,
    isOpening: Boolean = false,
) {
    if (!IrisShutterContract.shouldRender(closure)) return

    val mechanicalClosure = IrisShutterContract.mapMechanicalClosure(closure, isOpening = isOpening)
    if (!IrisShutterContract.shouldRender(mechanicalClosure)) return

    val context = LocalContext.current
    val riveResId = remember(context) { resolveRawRiveResId(context, "iris_shutter") }
    // 复用 8 个 Path 实例，保证动画每帧零 Path 对象分配
    val bladePaths = remember { Array(IrisShutterContract.BLADE_COUNT) { Path() } }

    RiveMechanicalView(
        rawResId = riveResId,
        stateMachineName = "ShutterStateMachine",
        inputs = RiveMechanicalState(
            numbers = mapOf("closure" to mechanicalClosure.coerceIn(0f, 1f) * 100f),
        ),
        fit = Fit.COVER,
        modifier = modifier,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            clipRect {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val maxR = hypot(cx, cy) * 1.12f
                val openR = (maxR * (1f - mechanicalClosure)).coerceAtLeast(0f)
                val bladeCount = IrisShutterContract.BLADE_COUNT
                val sectorStep = (2.0 * PI) / bladeCount
                val rotOffset = IrisShutterContract.computeBladeRotationRad(mechanicalClosure)

                val gunmetalDark = Color(IrisShutterContract.BLADE_GUNMETAL_DARK_HEX)
                val gunmetalMid = Color(IrisShutterContract.BLADE_GUNMETAL_MID_HEX)
                val gunmetalLight = Color(IrisShutterContract.BLADE_GUNMETAL_LIGHT_HEX)
                val silverBevel = Color(IrisShutterContract.INNER_BEVEL_SILVER_HEX)
                val overlapAoColor = Color(IrisShutterContract.OVERLAP_CONTACT_AO_HEX)

                val bevelStrokePx = IrisShutterContract.INNER_BEVEL_STROKE_DP.dp.toPx()
                val overlapAoStrokePx = IrisShutterContract.OVERLAP_AO_STROKE_DP.dp.toPx()
                val brushedHairlinePx = 0.55.dp.toPx()

                for (i in 0 until bladeCount) {
                    val baseAngle = i * sectorStep + rotOffset
                    val innerNextAngle = baseAngle + sectorStep
                    // 叶片外沿呈真实螺旋重叠扇形，保证旋转收拢时片片压覆严丝合缝
                    val outerStartAngle = baseAngle - 0.34
                    val outerEndAngle = baseAngle + sectorStep * 1.52
                    val outerR = maxR * 1.48f

                    val innerA = Offset(
                        x = cx + (cos(baseAngle) * openR).toFloat(),
                        y = cy + (sin(baseAngle) * openR).toFloat(),
                    )
                    val outerA = Offset(
                        x = cx + (cos(outerStartAngle) * outerR).toFloat(),
                        y = cy + (sin(outerStartAngle) * outerR).toFloat(),
                    )
                    val outerB = Offset(
                        x = cx + (cos(outerEndAngle) * outerR).toFloat(),
                        y = cy + (sin(outerEndAngle) * outerR).toFloat(),
                    )
                    val innerB = Offset(
                        x = cx + (cos(innerNextAngle) * openR).toFloat(),
                        y = cy + (sin(innerNextAngle) * openR).toFloat(),
                    )

                    val bladePath = bladePaths[i]
                    bladePath.reset()
                    bladePath.moveTo(innerA.x, innerA.y)
                    bladePath.lineTo(outerA.x, outerA.y)
                    bladePath.lineTo(outerB.x, outerB.y)
                    bladePath.lineTo(innerB.x, innerB.y)
                    bladePath.close()

                    // 1. 枪灰阳极氧化钢片各向异性微拉丝渐变（随叶片方位角产生真实光学受光差异）
                    val anisoPhase = (0.5f + 0.5f * sin(baseAngle * 2.0 + 0.65).toFloat()).coerceIn(0f, 1f)
                    val bladeMidTint = Color(
                        red = gunmetalDark.red + (gunmetalLight.red - gunmetalDark.red) * (0.38f + 0.48f * anisoPhase),
                        green = gunmetalDark.green + (gunmetalLight.green - gunmetalDark.green) * (0.38f + 0.48f * anisoPhase),
                        blue = gunmetalDark.blue + (gunmetalLight.blue - gunmetalDark.blue) * (0.42f + 0.52f * anisoPhase),
                        alpha = 1f,
                    )
                    val bladeSheenHighlight = Color(
                        red = (gunmetalLight.red + 0.045f * anisoPhase).coerceAtMost(1f),
                        green = (gunmetalLight.green + 0.048f * anisoPhase).coerceAtMost(1f),
                        blue = (gunmetalLight.blue + 0.060f * anisoPhase).coerceAtMost(1f),
                        alpha = 1f,
                    )

                    drawPath(
                        path = bladePath,
                        brush = Brush.linearGradient(
                            colorStops = arrayOf(
                                0.00f to gunmetalDark,
                                0.34f to bladeMidTint,
                                0.56f to bladeSheenHighlight,
                                0.82f to gunmetalMid,
                                1.00f to gunmetalDark,
                            ),
                            start = innerA,
                            end = outerB,
                        ),
                    )

                    // 2. 沿叶片弧向延伸的微拉丝各向异性反光线（3 条细微冷银弧向丝光）
                    val brushAlpha = (0.045f + 0.055f * anisoPhase) * mechanicalClosure
                    for (track in 1..3) {
                        val frac = track * 0.22f
                        val startPt = Offset(
                            x = innerA.x + (outerA.x - innerA.x) * frac,
                            y = innerA.y + (outerA.y - innerA.y) * frac,
                        )
                        val endPt = Offset(
                            x = innerB.x + (outerB.x - innerB.x) * (frac * 0.88f),
                            y = innerB.y + (outerB.y - innerB.y) * (frac * 0.88f),
                        )
                        drawLine(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    silverBevel.copy(alpha = brushAlpha),
                                    Color.Transparent,
                                ),
                                start = startPt,
                                end = endPt,
                            ),
                            start = startPt,
                            end = endPt,
                            strokeWidth = brushedHairlinePx,
                            cap = StrokeCap.Round,
                        )
                    }

                    // 3. 相邻重叠叶片边缘接触环境光遮蔽（Blade Overlap Contact AO）
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                overlapAoColor.copy(alpha = 0.62f),
                                overlapAoColor.copy(alpha = 0.38f),
                                overlapAoColor.copy(alpha = 0.12f),
                            ),
                            start = innerA,
                            end = outerA,
                        ),
                        start = innerA,
                        end = outerA,
                        strokeWidth = overlapAoStrokePx,
                        cap = StrokeCap.Round,
                    )
                    // 叶片压覆脊线极细金属过渡边
                    drawLine(
                        color = Color(0xFF333945).copy(alpha = 0.36f),
                        start = innerA,
                        end = outerA,
                        strokeWidth = bevelStrokePx,
                        cap = StrokeCap.Round,
                    )

                    // 4. 内缘精密 0.5.dp 倒角冷银捕光（仅在开口未完全闭合时沿内刃口呈现掠射高光）
                    if (openR > 1.5f) {
                        val bevelAlpha = (0.34f + 0.32f * anisoPhase) *
                            (1f - (mechanicalClosure - 0.88f).coerceAtLeast(0f) / 0.12f).coerceIn(0f, 1f)
                        drawLine(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    silverBevel.copy(alpha = bevelAlpha * 0.45f),
                                    silverBevel.copy(alpha = bevelAlpha),
                                    silverBevel.copy(alpha = bevelAlpha * 0.35f),
                                ),
                                start = innerA,
                                end = innerB,
                            ),
                            start = innerA,
                            end = innerB,
                            strokeWidth = bevelStrokePx,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }
    }
}
