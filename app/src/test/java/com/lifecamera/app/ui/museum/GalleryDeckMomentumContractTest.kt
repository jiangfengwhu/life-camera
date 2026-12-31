package com.lifecamera.app.ui.museum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GalleryDeckMomentumContractTest {

    private val cardWidthPx = 840f

    @Test
    fun highSpeedRightFlingFromThirdCardStepsExactlyOneToSecondCardNeverSkipsToFirst() {
        // 实机问题 ③ 核心回归：3 张照片下从 NO.03 (index = 2) 向右快甩，无论速度多快（位移未超 1.65× 宽），
        // 必须精准落位 NO.02 (index = 1)，绝不可跨跳 2 张直落 NO.01 (index = 0)。
        val velocities = listOf(750f, 1500f, 2800f, 5500f, 12000f)
        for (vx in velocities) {
            val decision = GalleryDeckMomentumContract.resolveDeckFlingTarget(
                startIndex = 2,
                totalCount = 3,
                dragOffsetPx = cardWidthPx * 0.42f,
                velocityPxPerSec = vx,
                cardWidthPx = cardWidthPx,
            )
            assertEquals("高速向右快甩 (vx=$vx) 必须精准落位 index 1 (NO.02)", 1, decision.targetIndex)
            assertEquals("单次快甩 stepDelta 必须严格为 -1", -1, decision.stepDelta)
            assertTrue("切张时应触发翻牌棘轮触觉", decision.shouldTriggerDetentHaptic)
            assertTrue(
                "切张弹簧阻尼比应保持高阻尼零过冲",
                decision.springDampingRatio in GalleryDeckMomentumContract.BASE_SWITCH_DAMPING_RATIO..1.0f,
            )
        }
    }

    @Test
    fun highSpeedLeftFlingFromFirstCardStepsExactlyOneToSecondCardNeverSkipsToThird() {
        val velocities = listOf(-700f, -1900f, -4500f, -9000f)
        for (vx in velocities) {
            val decision = GalleryDeckMomentumContract.resolveDeckFlingTarget(
                startIndex = 0,
                totalCount = 5,
                dragOffsetPx = -cardWidthPx * 0.90f,
                velocityPxPerSec = vx,
                cardWidthPx = cardWidthPx,
            )
            assertEquals("高速向左快甩 (vx=$vx) 必须精准落位 index 1", 1, decision.targetIndex)
            assertEquals("单次快甩 stepDelta 必须严格为 +1", 1, decision.stepDelta)
            assertTrue(decision.shouldTriggerDetentHaptic)
        }

        // 即使拖到 1.64× 卡宽并叠加极高速度，仍在 1.65× 单张红线内，必须严格钳制为 1 张
        val nearCapDecision = GalleryDeckMomentumContract.resolveDeckFlingTarget(
            startIndex = 2,
            totalCount = 5,
            dragOffsetPx = cardWidthPx * 1.64f,
            velocityPxPerSec = 6000f,
            cardWidthPx = cardWidthPx,
        )
        assertEquals(1, nearCapDecision.targetIndex)
        assertEquals(-1, nearCapDecision.stepDelta)
    }

    @Test
    fun lightNudgeBelowThresholdsSnapsBackToStartIndexWithoutDetentHaptic() {
        // 位移 < 0.26×cardWidthPx 且速度 <= 620 px/s，干脆阻尼回正
        val rightNudge = GalleryDeckMomentumContract.resolveDeckFlingTarget(
            startIndex = 1,
            totalCount = 3,
            dragOffsetPx = cardWidthPx * 0.20f,
            velocityPxPerSec = 420f,
            cardWidthPx = cardWidthPx,
        )
        assertEquals(1, rightNudge.targetIndex)
        assertEquals(0, rightNudge.stepDelta)
        assertFalse(rightNudge.shouldTriggerDetentHaptic)
        assertEquals(
            GalleryDeckMomentumContract.RETURN_SPRING_DAMPING_RATIO,
            rightNudge.springDampingRatio,
            1e-4f,
        )

        val leftNudge = GalleryDeckMomentumContract.resolveDeckFlingTarget(
            startIndex = 1,
            totalCount = 3,
            dragOffsetPx = -cardWidthPx * 0.25f,
            velocityPxPerSec = -620f,
            cardWidthPx = cardWidthPx,
        )
        assertEquals(1, leftNudge.targetIndex)
        assertEquals(0, leftNudge.stepDelta)
        assertFalse(leftNudge.shouldTriggerDetentHaptic)
    }

    @Test
    fun slowDragBeyondDistanceThresholdSwitchesExactlyOneCard() {
        val leftDrag = GalleryDeckMomentumContract.resolveDeckFlingTarget(
            startIndex = 0,
            totalCount = 3,
            dragOffsetPx = -cardWidthPx * 0.30f,
            velocityPxPerSec = 0f,
            cardWidthPx = cardWidthPx,
        )
        assertEquals(1, leftDrag.targetIndex)
        assertEquals(1, leftDrag.stepDelta)
        assertTrue(leftDrag.shouldTriggerDetentHaptic)

        val rightDrag = GalleryDeckMomentumContract.resolveDeckFlingTarget(
            startIndex = 2,
            totalCount = 3,
            dragOffsetPx = cardWidthPx * 0.27f,
            velocityPxPerSec = 50f,
            cardWidthPx = cardWidthPx,
        )
        assertEquals(1, rightDrag.targetIndex)
        assertEquals(-1, rightDrag.stepDelta)
        assertTrue(rightDrag.shouldTriggerDetentHaptic)
    }

    @Test
    fun oppositeVelocityJitterPreventsAccidentalCardSwitch() {
        // 轻微向右拖但松手瞬间向左反向抖动高速：方向不一致，禁止误切
        val oppositeSmallDrag = GalleryDeckMomentumContract.resolveDeckFlingTarget(
            startIndex = 1,
            totalCount = 3,
            dragOffsetPx = cardWidthPx * 0.10f,
            velocityPxPerSec = -980f,
            cardWidthPx = cardWidthPx,
        )
        assertEquals(1, oppositeSmallDrag.targetIndex)
        assertEquals(0, oppositeSmallDrag.stepDelta)
        assertFalse(oppositeSmallDrag.shouldTriggerDetentHaptic)

        // 拖过 0.26× 后中途反悔强反向甩回：干脆回正原卡
        val cancelledDrag = GalleryDeckMomentumContract.resolveDeckFlingTarget(
            startIndex = 1,
            totalCount = 3,
            dragOffsetPx = -cardWidthPx * 0.40f,
            velocityPxPerSec = 1100f,
            cardWidthPx = cardWidthPx,
        )
        assertEquals(1, cancelledDrag.targetIndex)
        assertEquals(0, cancelledDrag.stepDelta)
        assertFalse(cancelledDrag.shouldTriggerDetentHaptic)
    }

    @Test
    fun boundaryClampingPreventsOutOfRangeAndSuppressesHapticAtEnds() {
        // 首张（index = 0）继续向右甩：严格钳位 0
        val startBoundary = GalleryDeckMomentumContract.resolveDeckFlingTarget(
            startIndex = 0,
            totalCount = 3,
            dragOffsetPx = cardWidthPx * 0.50f,
            velocityPxPerSec = 2400f,
            cardWidthPx = cardWidthPx,
        )
        assertEquals(0, startBoundary.targetIndex)
        assertEquals(0, startBoundary.stepDelta)
        assertFalse(startBoundary.shouldTriggerDetentHaptic)

        // 末张（index = 2）继续向左甩：严格钳位 2
        val endBoundary = GalleryDeckMomentumContract.resolveDeckFlingTarget(
            startIndex = 2,
            totalCount = 3,
            dragOffsetPx = -cardWidthPx * 0.50f,
            velocityPxPerSec = -2400f,
            cardWidthPx = cardWidthPx,
        )
        assertEquals(2, endBoundary.targetIndex)
        assertEquals(0, endBoundary.stepDelta)
        assertFalse(endBoundary.shouldTriggerDetentHaptic)
    }

    @Test
    fun emptySingleCardAndInvalidNumericInputsAreSafelyDefended() {
        // 空库与单卡
        val empty = GalleryDeckMomentumContract.resolveDeckFlingTarget(0, 0, -300f, -1500f, cardWidthPx)
        assertEquals(0, empty.targetIndex)
        assertEquals(0, empty.stepDelta)
        assertFalse(empty.shouldTriggerDetentHaptic)

        val negativeCount = GalleryDeckMomentumContract.resolveDeckFlingTarget(3, -2, 300f, 1500f, cardWidthPx)
        assertEquals(0, negativeCount.targetIndex)
        assertEquals(0, negativeCount.stepDelta)

        val single = GalleryDeckMomentumContract.resolveDeckFlingTarget(0, 1, -300f, -1500f, cardWidthPx)
        assertEquals(0, single.targetIndex)
        assertEquals(0, single.stepDelta)
        assertFalse(single.shouldTriggerDetentHaptic)

        // cardWidthPx <= 0 / NaN / Infinity 防御
        val zeroWidth = GalleryDeckMomentumContract.resolveDeckFlingTarget(1, 3, -400f, -1500f, 0f)
        assertEquals(1, zeroWidth.targetIndex)
        assertEquals(0, zeroWidth.stepDelta)

        val negWidth = GalleryDeckMomentumContract.resolveDeckFlingTarget(1, 3, -400f, -1500f, -100f)
        assertEquals(1, negWidth.targetIndex)
        assertEquals(0, negWidth.stepDelta)

        val nanWidth = GalleryDeckMomentumContract.resolveDeckFlingTarget(1, 3, -400f, -1500f, Float.NaN)
        assertEquals(1, nanWidth.targetIndex)
        assertEquals(0, nanWidth.stepDelta)

        val nanDragVel = GalleryDeckMomentumContract.resolveDeckFlingTarget(
            startIndex = 1,
            totalCount = 3,
            dragOffsetPx = Float.NaN,
            velocityPxPerSec = Float.POSITIVE_INFINITY,
            cardWidthPx = cardWidthPx,
        )
        assertEquals(1, nanDragVel.targetIndex)
        assertEquals(0, nanDragVel.stepDelta)
        assertTrue(nanDragVel.springStiffness.isFinite())
        assertTrue(nanDragVel.springDampingRatio.isFinite())

        val negInfDrag = GalleryDeckMomentumContract.resolveDeckFlingTarget(
            startIndex = 99,
            totalCount = 3,
            dragOffsetPx = Float.NEGATIVE_INFINITY,
            velocityPxPerSec = Float.NEGATIVE_INFINITY,
            cardWidthPx = cardWidthPx,
        )
        assertEquals(2, negInfDrag.targetIndex)
        assertEquals(0, negInfDrag.stepDelta)
    }

    @Test
    fun springTuningScalesSmoothlyWithEntryVelocityWithoutOvershoot() {
        val slowSwitch = GalleryDeckMomentumContract.resolveDeckFlingTarget(
            startIndex = 0,
            totalCount = 4,
            dragOffsetPx = -cardWidthPx * 0.35f,
            velocityPxPerSec = -200f,
            cardWidthPx = cardWidthPx,
        )
        val fastSwitch = GalleryDeckMomentumContract.resolveDeckFlingTarget(
            startIndex = 0,
            totalCount = 4,
            dragOffsetPx = -cardWidthPx * 0.35f,
            velocityPxPerSec = -2600f,
            cardWidthPx = cardWidthPx,
        )
        assertTrue(
            "高速入场弹簧刚度应高于慢速入场",
            fastSwitch.springStiffness > slowSwitch.springStiffness,
        )
        assertTrue(
            "高速入场阻尼比应不低于慢速入场，确保零过冲震荡",
            fastSwitch.springDampingRatio >= slowSwitch.springDampingRatio,
        )
        assertTrue(fastSwitch.springStiffness <= GalleryDeckMomentumContract.MAX_SPRING_STIFFNESS)
        assertTrue(fastSwitch.springDampingRatio <= GalleryDeckMomentumContract.MAX_SWITCH_DAMPING_RATIO)
    }

    private fun resolveSourceFile(relativeFromRepoRoot: String): File {
        val direct = File(relativeFromRepoRoot)
        if (direct.exists()) return direct
        val fromAppDir = File(relativeFromRepoRoot.removePrefix("app/"))
        if (fromAppDir.exists()) return fromAppDir
        val fromParent = File("..", relativeFromRepoRoot)
        if (fromParent.exists()) return fromParent
        return direct
    }
}
