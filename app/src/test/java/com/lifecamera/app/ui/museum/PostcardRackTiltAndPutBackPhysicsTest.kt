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

        assertTrue("槽位后仰倾角须落在自然物理区间 +7°..+11°，实测 $frontTilt", frontTilt in 7f..11f)
        assertEquals("背向面后仰倾角须与正面镜像对称", -frontTilt, backTilt, 1e-5f)

        // 验证槽位小卡与详情大卡使用 computeSlotCardTiltCameraDistance 后，顶部透视收窄比 100% 恒等
        val slotHeightPx = 360f
        val detailHeightPx = 920f
        val slotCamPx = PostcardRackContract.computeSlotCardTiltCameraDistance(slotHeightPx) * 72f
        val detailCamPx = PostcardRackContract.computeSlotCardTiltCameraDistance(detailHeightPx) * 72f
        val sinTilt = sin(Math.toRadians(frontTilt.toDouble())).toFloat()

        val slotTopScale = slotCamPx / (slotCamPx + slotHeightPx * sinTilt)
        val detailTopScale = detailCamPx / (detailCamPx + detailHeightPx * sinTilt)
        assertEquals(
            "槽位小卡与详情大卡后仰顶部透视缩放比须严格一致（尾帧零跳变）",
            slotTopScale,
            detailTopScale,
            1e-4f,
        )
        assertTrue("后仰后顶部透视应自然收窄 (< 0.98)", slotTopScale in 0.90f..0.98f)

        // 异常高度安全兜底
        assertEquals(14f, PostcardRackContract.computeSlotCardTiltCameraDistance(Float.NaN), 1e-5f)
        assertEquals(14f, PostcardRackContract.computeSlotCardTiltCameraDistance(-10f), 1e-5f)
    }

    @Test
    fun cardstock350gsmSlabGeometryContractProvidesVisibleThickness() {
        assertTrue("350gsm 卡纸侧缘挤出深度须 >= 4.5dp", PostcardRackContract.SLOT_CARD_SLAB_DEPTH_DP >= 4.5f)
        assertTrue("正面 0° 静止右下厚度偏移须 >= 1.4dp 避免被阴影吞没", PostcardRackContract.SLOT_CARD_REST_SLAB_OFFSET_X_DP >= 1.4f)
        assertTrue("顶缘受光斜切厚棱高度须 >= 1.5dp", PostcardRackContract.SLOT_CARD_TOP_BEVEL_DEPTH_DP >= 1.5f)

        // 35° 斜角旋转时侧缘挤出清晰可见
        val shift35 = PostcardRackContract.computePostcardSlabEdgeShiftPx(
            rotationYDeg = 35f,
            slabDepthPx = PostcardRackContract.SLOT_CARD_SLAB_DEPTH_DP,
        )
        assertTrue("35° 旋转视角下侧缘厚纸挤出须 > 2.5dp，实测 $shift35", shift35 > 2.5f)
    }

    @Test
    fun putBackThreeStageCurvesLockAtSlotBoundaryAndEngageFrontWireOcclusion() {
        // 1. 空间位置收敛进度在 p <= 0.06f 严格归零，彻底消除交接双影
        assertEquals(1f, PostcardRackContract.computePutBackPositionProgress(1.0f), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackPositionProgress(0.06f), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackPositionProgress(0.05f), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackPositionProgress(0.0f), 1e-5f)

        // 2. 放回后仰倾角：p = 1.0 为 0°，中段单调倾转，p <= 0.14f 完全对齐槽位 +9.5°
        assertEquals(0f, PostcardRackContract.computePutBackTiltRotationX(1.0f), 1e-5f)
        val tilt72 = PostcardRackContract.computePutBackTiltRotationX(0.72f)
        val tilt42 = PostcardRackContract.computePutBackTiltRotationX(0.42f)
        val tilt18 = PostcardRackContract.computePutBackTiltRotationX(0.18f)
        val tilt05 = PostcardRackContract.computePutBackTiltRotationX(0.05f)
        val tilt00 = PostcardRackContract.computePutBackTiltRotationX(0.0f)
        assertTrue("倾角须随放回进度单调递增至槽位后仰角: $tilt72 < $tilt42 < $tilt18 <= $tilt05", tilt72 < tilt42 && tilt42 < tilt18 && tilt18 <= tilt05)
        assertEquals(PostcardRackContract.SLOT_CARD_REST_TILT_X_DEG, tilt05, 1e-4f)
        assertEquals(PostcardRackContract.SLOT_CARD_REST_TILT_X_DEG, tilt00, 1e-4f)

        // 3. 前景挡丝遮挡层：高空越丝期（p >= 0.30f）为 0f，入槽期（p <= 0.20f）为 1f
        assertEquals(0f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(1.0f), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.72f), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.42f), 1e-5f)
        val wire25 = PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.25f)
        assertTrue("p = 0.25 过丝口时挡丝应平滑接入，实测 $wire25", wire25 in 0.2f..0.8f)
        assertEquals(1f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.18f), 1e-5f)
        assertEquals(1f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.05f), 1e-5f)
        assertEquals(1f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.0f), 1e-5f)

        // 4. 越丝起弧轨迹：起止及落槽窗严格为 0，中段向上抬升（负值）
        assertEquals(0f, PostcardRackContract.computePutBackThreeStageArcOffsetDp(1.0f), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackThreeStageArcOffsetDp(0.06f), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackThreeStageArcOffsetDp(0.05f), 1e-5f)
        assertEquals(0f, PostcardRackContract.computePutBackThreeStageArcOffsetDp(0.0f), 1e-5f)
        val arc72 = PostcardRackContract.computePutBackThreeStageArcOffsetDp(0.72f)
        val arc42 = PostcardRackContract.computePutBackThreeStageArcOffsetDp(0.42f)
        assertTrue("越丝阶段须明显向上起弧抬升，实测 arc72=$arc72, arc42=$arc42", arc72 < -8f && arc42 < -14f)
        assertTrue("起弧抬升峰值应合理不过度", abs(arc42) <= 24f)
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
