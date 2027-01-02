package com.lifecamera.app.ui.museum

import android.app.Application
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.theme.LifeCameraTheme
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 3D 书架后仰倾角、350gsm 实体卡纸厚度与详情页「放回架上」物理三段动效及零每帧重组验证测试。
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class PostcardRackTiltAndPutBackPhysicsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun slotRestTiltRotationXAndAdaptiveCameraDistanceMatchPhysicalTaper() {
        val frontTilt = PostcardRackContract.computeSlotCardRestRotationX(isBackFacing = false)
        val backTilt = PostcardRackContract.computeSlotCardRestRotationX(isBackFacing = true)

        assertTrue(
            "槽位静态后仰倾角幅值须落在 11.5°..13.0°，实测 ${PostcardRackContract.SLOT_CARD_REST_TILT_X_DEG}",
            PostcardRackContract.SLOT_CARD_REST_TILT_X_DEG in 11.5f..13.0f,
        )
        assertEquals(
            "正面槽位须施加负向 rotationX 使顶边真实向后仰靠（上窄下宽）",
            -PostcardRackContract.SLOT_CARD_REST_TILT_X_DEG,
            frontTilt,
            1e-5f,
        )
        assertEquals("背向面后仰倾角须与正面镜像对称", -frontTilt, backTilt, 1e-5f)

        // 验证 0° 正视在 420dpi (density = 2.625f) 下顶部产生 4%~6% 梯形收窄，且槽位小卡与详情大卡严格一致
        val density = 2.625f
        val slotHeightPx = 388f
        val detailHeightPx = 1034f
        val slotCamPx = PostcardRackContract.computeSlotCardTiltCameraDistance(slotHeightPx, density) * 72f * density
        val detailCamPx = PostcardRackContract.computeSlotCardTiltCameraDistance(detailHeightPx, density) * 72f * density
        val sinTilt = sin(Math.toRadians(abs(frontTilt).toDouble())).toFloat()

        val slotTopScale = slotCamPx / (slotCamPx + slotHeightPx * sinTilt)
        val detailTopScale = detailCamPx / (detailCamPx + detailHeightPx * sinTilt)
        assertEquals(
            "槽位小卡与详情大卡后仰顶部透视缩放比须严格一致（尾帧零跳变）",
            slotTopScale,
            detailTopScale,
            1e-4f,
        )
        val taperPercent = (1f - slotTopScale) * 100f
        assertTrue("0° 正视顶边梯形收窄须落在 4%..6%，实测 $taperPercent%", taperPercent in 4f..6f)

        // 验证 35° 斜视下明信片侧边相对竖直中轴呈现清晰 6°~9° 后仰夹角（顶边向中心主轴倾斜）
        val leanAtLeftFace35 = PostcardRackContract.computeSlotCardScreenLeanDeg(relativeYawDeg = -35f)
        val leanAtRightFace35 = PostcardRackContract.computeSlotCardScreenLeanDeg(relativeYawDeg = 35f)
        assertTrue("35° 左侧展面顶边须向右（中心主轴方向）斜靠 6°..9°，实测 $leanAtLeftFace35°", leanAtLeftFace35 in 6f..9f)
        assertEquals("±35° 左右对称展面斜靠夹角须镜像对称", -leanAtLeftFace35, leanAtRightFace35, 1e-4f)
        assertEquals("0° 正视水平斜切夹角须为 0°", 0f, PostcardRackContract.computeSlotCardScreenLeanDeg(0f), 1e-5f)

        // 异常高度安全兜底
        assertEquals(8.4f, PostcardRackContract.computeSlotCardTiltCameraDistance(Float.NaN), 1e-5f)
        assertEquals(8.4f, PostcardRackContract.computeSlotCardTiltCameraDistance(-10f), 1e-5f)
    }

    @Test
    fun cardstock350gsmSlabGeometryContractProvidesVisibleThickness() {
        assertTrue(
            "0° 顶缘厚切面厚度须落在 2.2dp..2.8dp，实测 ${PostcardRackContract.SLOT_CARD_TOP_BEVEL_DEPTH_DP}",
            PostcardRackContract.SLOT_CARD_TOP_BEVEL_DEPTH_DP in 2.2f..2.8f,
        )
        assertTrue("正面 0° 静止右下厚度偏移须 >= 1.4dp 避免被阴影吞没", PostcardRackContract.SLOT_CARD_REST_SLAB_OFFSET_X_DP >= 1.4f)

        // 35° 斜角旋转经 cos(35°) 投影后侧缘三层厚纸宽度须落在 3.2dp..4.2dp
        val localShift35 = abs(
            PostcardRackContract.computePostcardSlabEdgeShiftPx(
                rotationYDeg = 35f,
                slabDepthPx = PostcardRackContract.SLOT_CARD_SLAB_DEPTH_DP,
            ),
        )
        val screenShift35Dp = localShift35 * kotlin.math.cos(Math.toRadians(35.0)).toFloat()
        assertTrue("35° 旋转视角下侧缘厚纸屏幕宽度须落在 3.2dp..4.2dp，实测 $screenShift35Dp dp", screenShift35Dp in 3.2f..4.2f)
    }

    @Test
    fun putBackThreeStageCurvesLockAtSlotBoundaryAndEngageFrontWireOcclusion() {
        // 1. 空间位置收敛进度在 p <= 0.06f 严格归零，彻底消除交接双影
        assertEquals(1f, PostcardRackContract.computePutBackPositionProgress(1.0f), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackPositionProgress(0.06f), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackPositionProgress(0.05f), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackPositionProgress(0.0f), 1e-5f)

        // 2. 放回后仰倾角：p = 1.0 为 0°，p: 0.72 -> 0.36 完成主要倾转，p <= 0.28f 完全锁定至槽位后仰角
        val restTilt = PostcardRackContract.computeSlotCardRestRotationX(isBackFacing = false)
        assertEquals(0f, PostcardRackContract.computePutBackTiltRotationX(1.0f), 1e-5f)
        val tilt72 = abs(PostcardRackContract.computePutBackTiltRotationX(0.72f))
        val tilt42 = abs(PostcardRackContract.computePutBackTiltRotationX(0.42f))
        val tilt36 = abs(PostcardRackContract.computePutBackTiltRotationX(0.36f))
        val tilt28 = PostcardRackContract.computePutBackTiltRotationX(0.28f)
        val tilt18 = PostcardRackContract.computePutBackTiltRotationX(0.18f)
        val tilt05 = PostcardRackContract.computePutBackTiltRotationX(0.05f)
        val tilt00 = PostcardRackContract.computePutBackTiltRotationX(0.0f)
        assertTrue(
            "倾角幅值须在 p: 0.72 -> 0.36 单调增大: $tilt72 < $tilt42 < $tilt36 <= ${abs(restTilt)}",
            tilt72 < tilt42 && tilt42 < tilt36 && tilt36 <= abs(restTilt),
        )
        assertEquals("p = 0.28 须锁定至槽位后仰角", restTilt, tilt28, 1e-4f)
        assertEquals("p = 0.18 须锁定至槽位后仰角", restTilt, tilt18, 1e-4f)
        assertEquals("p = 0.05 须锁定至槽位后仰角", restTilt, tilt05, 1e-4f)
        assertEquals("p = 0.00 须锁定至槽位后仰角", restTilt, tilt00, 1e-4f)

        // 3. 前景挡丝遮挡层：p = 0.42（仍在槽口上方）严格为 0f，p = 0.20（向下插槽）严格为 1f
        assertEquals(0f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(1.0f), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.72f), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.42f), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.38f), 1e-5f)
        val wire31 = PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.31f)
        assertTrue("p = 0.31 入槽口时挡丝应平滑接入，实测 $wire31", wire31 in 0.2f..0.8f)
        assertEquals(1f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.24f), 1e-5f)
        assertEquals(1f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.20f), 1e-5f)
        assertEquals(1f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.18f), 1e-5f)
        assertEquals(1f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.05f), 1e-5f)
        assertEquals(1f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.0f), 1e-5f)

        // 4. 详情留声胶囊（p: 0.88 -> 0.65 淡出至 0）与浮卡右上角槽位留声微标（p: 0.24 -> 0.08 淡入至 1）
        assertEquals(1f, PostcardRackContract.computePutBackVoiceCapsuleAlpha(1.0f, true), 1e-5f)
        assertEquals(1f, PostcardRackContract.computePutBackVoiceCapsuleAlpha(0.88f, true), 1e-5f)
        assertTrue(PostcardRackContract.computePutBackVoiceCapsuleAlpha(0.76f, true) in 0.1f..0.9f)
        assertEquals(0f, PostcardRackContract.computePutBackVoiceCapsuleAlpha(0.65f, true), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackVoiceCapsuleAlpha(0.42f, true), 1e-5f)

        assertEquals(0f, PostcardRackContract.computePutBackSlotVoiceBadgeAlpha(1.0f, true), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackSlotVoiceBadgeAlpha(0.24f, true), 1e-5f)
        assertTrue(PostcardRackContract.computePutBackSlotVoiceBadgeAlpha(0.16f, true) in 0.1f..0.9f)
        assertEquals(1f, PostcardRackContract.computePutBackSlotVoiceBadgeAlpha(0.08f, true), 1e-5f)
        assertEquals(1f, PostcardRackContract.computePutBackSlotVoiceBadgeAlpha(0.05f, true), 1e-5f)
        assertEquals(1f, PostcardRackContract.computePutBackSlotVoiceBadgeAlpha(0.00f, true), 1e-5f)
    }

    @Test
    fun putBackTwoStageKinematicsSlidesStrictlyDownwardIntoAllThreeRows() {
        val density = 2.625f
        val slotHeightPx = 148f * density
        val startScale = 0.37f
        val startOffsetXPx = -60f * density
        val rowStartOffsetsDp = listOf(-210f, 0f, 210f)

        // 对第 1 行 (-210dp)、第 2 行 (0dp)、第 3 行 (+210dp) 全部执行硬断言
        for (startOffsetYDp in rowStartOffsetsDp) {
            val startOffsetYPx = startOffsetYDp * density

            // p = 1.00 位于屏幕中心，未缩放
            val kStart = PostcardRackContract.computePutBackKinematics(
                progress = 1.0f,
                startOffsetXPx = startOffsetXPx,
                startOffsetYPx = startOffsetYPx,
                startScale = startScale,
                slotCardHeightPx = slotHeightPx,
                density = density,
            )
            assertEquals(0f, kStart.translationXPx, 1e-4f)
            assertEquals(0f, kStart.translationYPx, 1e-4f)
            assertEquals(1f, kStart.scale, 1e-4f)

            // p = 0.42 已完成水平对齐与槽宽缩放，且严格悬停在槽口上方（ty < startOffsetY）
            val k42 = PostcardRackContract.computePutBackKinematics(
                progress = 0.42f,
                startOffsetXPx = startOffsetXPx,
                startOffsetYPx = startOffsetYPx,
                startScale = startScale,
                slotCardHeightPx = slotHeightPx,
                density = density,
            )
            assertEquals("行 $startOffsetYDp dp 在 p=0.42 须已水平对齐槽位中心", startOffsetXPx, k42.translationXPx, 1e-3f)
            assertEquals("行 $startOffsetYDp dp 在 p=0.42 须已收敛至槽位尺寸", startScale, k42.scale, 1e-4f)
            assertTrue(
                "行 $startOffsetYDp dp 在 p=0.42 须位于槽口上方 (ty=${k42.translationYPx} < startY=$startOffsetYPx)",
                k42.translationYPx < startOffsetYPx - 20f * density,
            )

            // 入槽段 p ∈ [0.06f, 0.44f]：严格满足 animatedTy(p) <= startOffsetY，且随 p 减小 animatedTy 单调递增（自上而下落槽）
            var prevTy = Float.NEGATIVE_INFINITY
            val sampleSteps = 38 // 从 0.44 步进 0.01 降至 0.06
            for (step in 0..sampleSteps) {
                val p = (0.44f - step * 0.01f).coerceAtLeast(0.06f)
                val k = PostcardRackContract.computePutBackKinematics(
                    progress = p,
                    startOffsetXPx = startOffsetXPx,
                    startOffsetYPx = startOffsetYPx,
                    startScale = startScale,
                    slotCardHeightPx = slotHeightPx,
                    density = density,
                )
                assertTrue(
                    "行 $startOffsetYDp dp 在入槽段 p=$p 须满足 ty(${k.translationYPx}) <= startOffsetY($startOffsetYPx)",
                    k.translationYPx <= startOffsetYPx + 1e-3f,
                )
                assertTrue(
                    "行 $startOffsetYDp dp 随 p 减小 ty 须单调递增（自上而下落槽）: p=$p, prev=$prevTy, curr=${k.translationYPx}",
                    k.translationYPx >= prevTy - 1e-3f,
                )
                prevTy = k.translationYPx
            }

            // 落槽锁定段 p <= 0.06f：ty == startOffsetY
            for (p in listOf(0.06f, 0.05f, 0.0f)) {
                val kLock = PostcardRackContract.computePutBackKinematics(
                    progress = p,
                    startOffsetXPx = startOffsetXPx,
                    startOffsetYPx = startOffsetYPx,
                    startScale = startScale,
                    slotCardHeightPx = slotHeightPx,
                    density = density,
                )
                assertEquals("行 $startOffsetYDp dp 在 p=$p 须锁定 startOffsetX", startOffsetXPx, kLock.translationXPx, 1e-4f)
                assertEquals("行 $startOffsetYDp dp 在 p=$p 须锁定 startOffsetY", startOffsetYPx, kLock.translationYPx, 1e-4f)
                assertEquals("行 $startOffsetYDp dp 在 p=$p 须锁定 startScale", startScale, kLock.scale, 1e-4f)
            }
        }
    }

    @Test
    fun postcardRackFrontCardHasZeroPerFrameRecompositionDuringPutBackAnimation() {
        val progressState = mutableFloatStateOf(1.0f)
        var compositionCount = 0
        val record = MemoryRecord(
            id = "zero_recomp_putback_test",
            photoPath = "/tmp/nonexistent_test_photo.jpg",
            note = "测试零重组",
            location = "上海",
            timestampMillis = 1_767_139_200_000L,
            voiceMemoPath = null,
            voiceDurationMs = 0L,
        )

        composeRule.setContent {
            LifeCameraTheme {
                PostcardRackFrontCardForTest(
                    record = record,
                    hasVoiceMemo = false,
                    isVoicePlaying = false,
                    isReducedMotion = true,
                    pullOutProgressProvider = { progressState.floatValue },
                    isReturningToRack = true,
                    onCardComposed = { compositionCount++ },
                )
            }
        }
        composeRule.waitForIdle()
        val initialCount = compositionCount
        assertEquals("初始组合应仅发生 1 次", 1, initialCount)

        // 模拟放回动画连续驱动 6 关键帧与多帧微步，验证 PostcardRackFrontCard 严格零重组
        val frames = listOf(0.92f, 0.72f, 0.56f, 0.42f, 0.28f, 0.18f, 0.08f, 0.05f, 0.02f, 0.0f)
        for (p in frames) {
            composeRule.runOnUiThread {
                progressState.floatValue = p
            }
            composeRule.waitForIdle()
        }

        assertEquals(
            "pullOutProgress 动画逐帧变化期间，PostcardRackFrontCard 必须严格零重组（compositionCount 保持 1）",
            initialCount,
            compositionCount,
        )
    }
}
