package com.lifecamera.app.ui.detail

import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.museum.AmbientAuraInterpolationContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 第 56 轮画册跨页多平面视差翻页、OKLab 氛围光实时插值、相邻展品零白闪预取与出版级期号微进度线单元测试。
 */
class EditorialSpreadMotionContractTest {

    private fun sampleRecord(id: String, photoPath: String): MemoryRecord = MemoryRecord(
        id = id,
        photoPath = photoPath,
        note = "",
        location = "",
        timestampMillis = 1_798_569_000_000L,
    )

    @Test
    fun identityAndNonFiniteInputsReturnNeutralTransform() {
        val zero = EditorialSpreadMotionContract.computeSpreadParallaxTransform(
            dragFraction = 0f,
            isAtStart = false,
            isAtEnd = false,
        )
        assertEquals(EditorialSpreadMotionContract.IdentityTransform, zero)
        assertEquals(0f, zero.artworkTranslationFraction, 1e-6f)
        assertEquals(0f, zero.editorialTranslationFraction, 1e-6f)
        assertEquals(0f, zero.rotationYDeg, 1e-6f)
        assertEquals(1f, zero.scale, 1e-6f)
        assertEquals(1f, zero.editorialAlpha, 1e-6f)
        assertFalse(zero.isEdgeDamped)

        for (badValue in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            val result = EditorialSpreadMotionContract.computeSpreadParallaxTransform(
                dragFraction = badValue,
                isAtStart = true,
                isAtEnd = true,
            )
            assertEquals("非有限输入 $badValue 必须安全返回静止态", EditorialSpreadMotionContract.IdentityTransform, result)
        }
    }

    @Test
    fun dualPlaneParallaxRatioTiltClampScaleAndAlphaHoldAcrossDragRange() {
        val samples = listOf(-1.5f, -1.0f, -0.6f, -0.25f, 0.25f, 0.6f, 1.0f, 1.5f)
        for (drag in samples) {
            val transform = EditorialSpreadMotionContract.computeSpreadParallaxTransform(
                dragFraction = drag,
                isAtStart = false,
                isAtEnd = false,
            )
            assertFalse("非边界态不应触发边缘阻尼 (drag=$drag)", transform.isEdgeDamped)

            // 副视觉杂志排印层严格相对画作层 1.18× 轻微先行
            val expectedEditorial = transform.artworkTranslationFraction * EditorialSpreadMotionContract.EDITORIAL_PARALLAX_MULTIPLIER
            assertEquals(
                "副视觉排印层必须保持 1.18× 视差比例 (drag=$drag)",
                expectedEditorial,
                transform.editorialTranslationFraction,
                1e-5f,
            )
            assertTrue(
                "非零拖拽时副视觉层绝对位移必须大于主画作层 (drag=$drag)",
                abs(transform.editorialTranslationFraction) > abs(transform.artworkTranslationFraction),
            )

            // 3D 倾角严格钳位在 [-4.5°, 4.5°]
            assertTrue(
                "3D 倾角必须严格落在 [-4.5, 4.5] (drag=$drag): ${transform.rotationYDeg}",
                transform.rotationYDeg in -4.5f..4.5f,
            )
            // 微缩放严格落在 [0.975, 1.0]
            assertTrue(
                "微缩放必须严格落在 [0.975, 1.0] (drag=$drag): ${transform.scale}",
                transform.scale in 0.975f..1.0f,
            )
            // 排印透明度严格落在 [0.42, 1.0]
            assertTrue(
                "排印透明度必须严格落在 [0.42, 1.0] (drag=$drag): ${transform.editorialAlpha}",
                transform.editorialAlpha in 0.42f..1.0f,
            )
        }

        // 满幅拖拽精确验证端点极值
        val fullRight = EditorialSpreadMotionContract.computeSpreadParallaxTransform(
            dragFraction = 1.0f,
            isAtStart = false,
            isAtEnd = false,
        )
        assertEquals(1.0f, fullRight.artworkTranslationFraction, 1e-5f)
        assertEquals(1.18f, fullRight.editorialTranslationFraction, 1e-5f)
        assertEquals(4.5f, fullRight.rotationYDeg, 1e-5f)
        assertEquals(0.975f, fullRight.scale, 1e-5f)
        assertEquals(0.42f, fullRight.editorialAlpha, 1e-5f)

        val fullLeft = EditorialSpreadMotionContract.computeSpreadParallaxTransform(
            dragFraction = -1.0f,
            isAtStart = false,
            isAtEnd = false,
        )
        assertEquals(-1.0f, fullLeft.artworkTranslationFraction, 1e-5f)
        assertEquals(-1.18f, fullLeft.editorialTranslationFraction, 1e-5f)
        assertEquals(-4.5f, fullLeft.rotationYDeg, 1e-5f)
        assertEquals(0.975f, fullLeft.scale, 1e-5f)
        assertEquals(0.42f, fullLeft.editorialAlpha, 1e-5f)
    }

    @Test
    fun edgeTanhDampingIsStrictlyMonotonicBoundedAndDirectionAware() {
        // 首张右滑（正方向）触发 tanh 柔和阻尼；首张左滑（负方向）正常无阻尼
        val startLeft = EditorialSpreadMotionContract.computeSpreadParallaxTransform(
            dragFraction = -0.5f,
            isAtStart = true,
            isAtEnd = false,
        )
        assertFalse("首张向左滑看下一张不应受阻尼", startLeft.isEdgeDamped)
        assertEquals(-0.5f, startLeft.artworkTranslationFraction, 1e-5f)

        var previousStartOffset = 0f
        for (step in listOf(0.1f, 0.25f, 0.5f, 0.8f, 1.0f)) {
            val damped = EditorialSpreadMotionContract.computeSpreadParallaxTransform(
                dragFraction = step,
                isAtStart = true,
                isAtEnd = false,
            )
            assertTrue("首张右滑必须标记为边缘阻尼态 (step=$step)", damped.isEdgeDamped)
            assertTrue("首张右滑 tanh 阻尼必须严格单调递增 (step=$step)", damped.artworkTranslationFraction > previousStartOffset)
            assertTrue(
                "首张右滑 tanh 阻尼必须严格小于原位移与渐近上限 (step=$step): ${damped.artworkTranslationFraction}",
                damped.artworkTranslationFraction < step &&
                    damped.artworkTranslationFraction < EditorialSpreadMotionContract.EDGE_DAMPING_MAX_FRACTION,
            )
            assertEquals(
                damped.artworkTranslationFraction * EditorialSpreadMotionContract.EDITORIAL_PARALLAX_MULTIPLIER,
                damped.editorialTranslationFraction,
                1e-5f,
            )
            previousStartOffset = damped.artworkTranslationFraction
        }

        // 末张左滑（负方向）触发 tanh 柔和阻尼；末张右滑（正方向）正常无阻尼
        val endRight = EditorialSpreadMotionContract.computeSpreadParallaxTransform(
            dragFraction = 0.5f,
            isAtStart = false,
            isAtEnd = true,
        )
        assertFalse("末张向右滑看上一张不应受阻尼", endRight.isEdgeDamped)
        assertEquals(0.5f, endRight.artworkTranslationFraction, 1e-5f)

        var previousEndAbs = 0f
        for (step in listOf(-0.1f, -0.3f, -0.6f, -1.0f)) {
            val damped = EditorialSpreadMotionContract.computeSpreadParallaxTransform(
                dragFraction = step,
                isAtStart = false,
                isAtEnd = true,
            )
            assertTrue("末张左滑必须标记为边缘阻尼态 (step=$step)", damped.isEdgeDamped)
            assertTrue("末张左滑位移必须为负值", damped.artworkTranslationFraction < 0f)
            val absOffset = abs(damped.artworkTranslationFraction)
            assertTrue("末张左滑 tanh 阻尼幅度必须严格单调递增", absOffset > previousEndAbs)
            assertTrue(
                "末张左滑 tanh 阻尼幅度必须严格有界",
                absOffset < abs(step) && absOffset < EditorialSpreadMotionContract.EDGE_DAMPING_MAX_FRACTION,
            )
            previousEndAbs = absOffset
        }
    }

    @Test
    fun resolveEditorialSwipeAuraColorInterpolatesSmoothlyInOklabWithoutMuddyMidpoint() {
        val warmAmber = 0xFFFF6B3D.toInt()
        val cobaltBlue = 0xFF2B7FFF.toInt()
        val emeraldMint = 0xFF2EC4A6.toInt()

        // 静止态与非有限输入精确返回当前色
        assertEquals(
            warmAmber,
            EditorialSpreadMotionContract.resolveEditorialSwipeAuraColor(warmAmber, cobaltBlue, emeraldMint, 0f),
        )
        assertEquals(
            warmAmber,
            EditorialSpreadMotionContract.resolveEditorialSwipeAuraColor(warmAmber, cobaltBlue, emeraldMint, Float.NaN),
        )
        assertEquals(
            warmAmber,
            EditorialSpreadMotionContract.resolveEditorialSwipeAuraColor(warmAmber, cobaltBlue, emeraldMint, Float.POSITIVE_INFINITY),
        )

        // 端点精确收敛：+1f -> prev，-1f -> next
        assertEquals(
            cobaltBlue,
            EditorialSpreadMotionContract.resolveEditorialSwipeAuraColor(warmAmber, cobaltBlue, emeraldMint, 1f),
        )
        assertEquals(
            emeraldMint,
            EditorialSpreadMotionContract.resolveEditorialSwipeAuraColor(warmAmber, cobaltBlue, emeraldMint, -1f),
        )

        // 邻色缺失（首张右滑或末张左滑）安全保持当前色
        assertEquals(
            warmAmber,
            EditorialSpreadMotionContract.resolveEditorialSwipeAuraColor(warmAmber, null, emeraldMint, 0.7f),
        )
        assertEquals(
            warmAmber,
            EditorialSpreadMotionContract.resolveEditorialSwipeAuraColor(warmAmber, cobaltBlue, null, -0.7f),
        )

        // 互补色暖琥珀 <-> 钴蓝中点在 OKLab 最短色相弧插值下必须保持高色度（无 sRGB 发灰泥点）
        val midpoint = EditorialSpreadMotionContract.resolveEditorialSwipeAuraColor(
            currentAccentArgb = warmAmber,
            prevAccentArgb = cobaltBlue,
            nextAccentArgb = emeraldMint,
            dragFraction = 0.5f,
        )
        val okMid = AmbientAuraInterpolationContract.argbToOklab(midpoint)
        val midChroma = sqrt(okMid.a * okMid.a + okMid.b * okMid.b)
        assertTrue("OKLab 互补色中点必须保持高感知色度而非发灰发暗: chroma=$midChroma", midChroma >= 0.12f)

        // 连续性验证：沿 dragFraction ∈ [-1f, 0f] 逐步采样，相邻两步 OKLab 欧氏距离平滑无跳变
        var prevLab = AmbientAuraInterpolationContract.argbToOklab(
            EditorialSpreadMotionContract.resolveEditorialSwipeAuraColor(warmAmber, cobaltBlue, emeraldMint, 0f),
        )
        for (i in 1..20) {
            val fraction = -(i / 20f)
            val argb = EditorialSpreadMotionContract.resolveEditorialSwipeAuraColor(
                currentAccentArgb = warmAmber,
                prevAccentArgb = cobaltBlue,
                nextAccentArgb = emeraldMint,
                dragFraction = fraction,
            )
            val currentLab = AmbientAuraInterpolationContract.argbToOklab(argb)
            val dL = currentLab.l - prevLab.l
            val dA = currentLab.a - prevLab.a
            val dB = currentLab.b - prevLab.b
            val stepDistance = sqrt(dL * dL + dA * dA + dB * dB)
            assertTrue("OKLab 氛围光插值相邻步进不得跳色 (step=$i, dist=$stepDistance)", stepDistance < 0.06f)
            prevLab = currentLab
        }
    }

    @Test
    fun computeAdjacentPrefetchPathsReturnsDeduplicatedValidNeighborPaths() {
        // 空列表与单张展品返回空列表
        assertTrue(EditorialSpreadMotionContract.computeAdjacentPrefetchPaths(emptyList(), 0).isEmpty())
        assertTrue(
            EditorialSpreadMotionContract.computeAdjacentPrefetchPaths(
                listOf(sampleRecord("1", "/photos/1.jpg")),
                0,
            ).isEmpty(),
        )

        val records = listOf(
            sampleRecord("1", "/photos/1.jpg"),
            sampleRecord("2", "/photos/2.jpg"),
            sampleRecord("3", "/photos/3.jpg"),
            sampleRecord("4", "/photos/4.jpg"),
        )
        // 首张仅预取 index 1
        assertEquals(
            listOf("/photos/2.jpg"),
            EditorialSpreadMotionContract.computeAdjacentPrefetchPaths(records, 0),
        )
        // 中间项优先 +1，再 -1
        assertEquals(
            listOf("/photos/3.jpg", "/photos/1.jpg"),
            EditorialSpreadMotionContract.computeAdjacentPrefetchPaths(records, 1),
        )
        // 末张仅预取倒数第二张
        assertEquals(
            listOf("/photos/3.jpg"),
            EditorialSpreadMotionContract.computeAdjacentPrefetchPaths(records, 3),
        )
        // 越界索引安全钳位
        assertEquals(
            listOf("/photos/2.jpg"),
            EditorialSpreadMotionContract.computeAdjacentPrefetchPaths(records, -10),
        )
        assertEquals(
            listOf("/photos/3.jpg"),
            EditorialSpreadMotionContract.computeAdjacentPrefetchPaths(records, 99),
        )

        // 排除空白路径、排除与自身相同路径、对重复邻路径去重
        val noisyRecords = listOf(
            sampleRecord("a", " /photos/shared.jpg "),
            sampleRecord("b", "/photos/current.jpg"),
            sampleRecord("c", "/photos/shared.jpg"),
        )
        assertEquals(
            listOf("/photos/shared.jpg"),
            EditorialSpreadMotionContract.computeAdjacentPrefetchPaths(noisyRecords, 1),
        )

        val blankAndSelfRecords = listOf(
            sampleRecord("a", "   "),
            sampleRecord("b", "/photos/same.jpg"),
            sampleRecord("c", "/photos/same.jpg"),
        )
        assertTrue(
            EditorialSpreadMotionContract.computeAdjacentPrefetchPaths(blankAndSelfRecords, 1).isEmpty(),
        )
    }

    @Test
    fun computeIssueProgressFractionActivatesOnlyWhenMultipleExhibitsExist() {
        // 单张或零张不激活
        assertEquals(0f, EditorialSpreadMotionContract.computeIssueProgressFraction(0, 0), 1e-6f)
        assertEquals(0f, EditorialSpreadMotionContract.computeIssueProgressFraction(0, 1), 1e-6f)
        assertEquals(0f, EditorialSpreadMotionContract.computeIssueProgressFraction(-3, -2), 1e-6f)

        // 多张展品精确按 (currentIndex + 1) / totalCount 计算并安全钳位
        assertEquals(0.25f, EditorialSpreadMotionContract.computeIssueProgressFraction(0, 4), 1e-5f)
        assertEquals(0.50f, EditorialSpreadMotionContract.computeIssueProgressFraction(1, 4), 1e-5f)
        assertEquals(0.75f, EditorialSpreadMotionContract.computeIssueProgressFraction(2, 4), 1e-5f)
        assertEquals(1.00f, EditorialSpreadMotionContract.computeIssueProgressFraction(3, 4), 1e-5f)

        // 索引越界安全钳位
        assertEquals(0.25f, EditorialSpreadMotionContract.computeIssueProgressFraction(-5, 4), 1e-5f)
        assertEquals(1.00f, EditorialSpreadMotionContract.computeIssueProgressFraction(99, 4), 1e-5f)

        // 出版级微进度线视觉规范常量校验
        assertEquals(0.5f, EditorialSpreadMotionContract.ISSUE_PROGRESS_LINE_HEIGHT_DP, 1e-5f)
        assertEquals(0xFFCFCAC0.toInt(), EditorialSpreadMotionContract.ISSUE_PROGRESS_LINE_COLOR_ARGB)
        assertEquals(0.32f, EditorialSpreadMotionContract.ISSUE_PROGRESS_LINE_ALPHA, 1e-5f)
    }

    @Test
    fun staticSourceAuditVerifiesMotionContractWiringAndZeroRedLines() {
        val contractSrc = File("src/main/java/com/lifecamera/app/ui/detail/EditorialSpreadMotionContract.kt").readText()
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        val mainActivitySrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()

        // 全仓红线零违规审计
        assertTrue(
            "EditorialSpreadMotionContract 不得包含任何红线违规",
            EditorialMagazineLayoutContract.auditNoCardAndNoFadeSource(contractSrc).isEmpty(),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 不得包含任何红线违规",
            EditorialMagazineLayoutContract.auditNoCardAndNoFadeSource(detailSrc).isEmpty(),
        )

        // 详情页核心接线审计
        assertTrue("详情页必须接入 EditorialSpreadMotionContract", detailSrc.contains("EditorialSpreadMotionContract"))
        assertTrue(
            "详情页必须调用 computeSpreadParallaxTransform 驱动双平面视差",
            detailSrc.contains("EditorialSpreadMotionContract.computeSpreadParallaxTransform("),
        )
        assertTrue(
            "详情页必须调用 resolveEditorialSwipeAuraColor 联动 OKLab 氛围光",
            detailSrc.contains("EditorialSpreadMotionContract.resolveEditorialSwipeAuraColor("),
        )
        assertTrue(
            "详情页必须在 LaunchedEffect(record.id, records.size) 中通过 Coil 预取相邻展品",
            detailSrc.contains("LaunchedEffect(record.id, records.size)") &&
                detailSrc.contains("EditorialSpreadMotionContract.computeAdjacentPrefetchPaths(") &&
                detailSrc.contains("LifeCameraApplication.activeCacheBudget.maxDisplayDecodePx"),
        )
        assertTrue(
            "详情页必须接入出版级期号微进度线计算与渲染",
            detailSrc.contains("EditorialSpreadMotionContract.computeIssueProgressFraction(") &&
                detailSrc.contains("EditorialIssueProgressHairline("),
        )
        assertTrue(
            "MainActivity 必须向 MuseumExhibitDetailScreen 传递完整展品列表 records",
            mainActivitySrc.contains("records = store.memories"),
        )
    }
}
