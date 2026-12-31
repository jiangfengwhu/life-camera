package com.lifecamera.app.ui.museum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * 第 64 轮纯 Kotlin 单元测试与全仓静态红线审计：
 * 1. [GalleryNavigationRhythmContract.computeDeckIndicatorWindow] 覆盖 0/1/3/7/50/500 张照片的动态滑动窗指示点几何与单调衰减；
 * 2. [GalleryNavigationRhythmContract.canQuickReturnToLatest] 与 [GalleryNavigationRhythmContract.formatReturnToLatestAnnouncement] 边界守卫与文案；
 * 3. [GalleryNavigationRhythmContract.computeDeckCardDepthSpec] 3D 扑克卡组景深对称性、单调衰减、`NaN`/`Infinity` 防御与 `PhotoDeckPhysics` 一致性；
 * 4. 全仓静态红线审计（零 `fadeIn`/`fadeOut`/`Crossfade`、零设置页入口、零 `/100`、零「第一次/初次/首次」）。
 */
class GalleryNavigationRhythmContractTest {

    private val contract = GalleryNavigationRhythmContract

    @Test
    fun computeDeckIndicatorWindowReturnsEmptyForZeroAndOnePhotos() {
        assertTrue(contract.computeDeckIndicatorWindow(totalCount = -3, currentIndex = 0).isEmpty())
        assertTrue(contract.computeDeckIndicatorWindow(totalCount = 0, currentIndex = 0).isEmpty())
        assertTrue(contract.computeDeckIndicatorWindow(totalCount = 1, currentIndex = 0).isEmpty())
        assertTrue(contract.computeDeckIndicatorWindow(totalCount = 10, currentIndex = 2, maxVisibleDots = 0).isEmpty())
    }

    @Test
    fun computeDeckIndicatorWindowHandlesThreeAndSevenPhotosWithoutSentinels() {
        // 3 张照片：全量展示，无哨兵边缘点
        val threeMid = contract.computeDeckIndicatorWindow(totalCount = 3, currentIndex = 1)
        assertEquals(3, threeMid.size)
        assertEquals(listOf(0, 1, 2), threeMid.map { it.itemIndex })
        assertTrue(threeMid.none { it.isSentinelEdge })
        assertTrue(threeMid[1].isActive)
        assertEquals(contract.ACTIVE_PILL_WIDTH_DP, threeMid[1].widthDp, 1e-4f)
        assertEquals(contract.ACTIVE_PILL_HEIGHT_DP, threeMid[1].heightDp, 1e-4f)
        assertEquals(contract.ACTIVE_DOT_ALPHA, threeMid[1].alpha, 1e-4f)
        assertEquals(contract.NEIGHBOR_DOT_SIZE_DP, threeMid[0].widthDp, 1e-4f)
        assertEquals(contract.NEIGHBOR_DOT_SIZE_DP, threeMid[2].widthDp, 1e-4f)

        // 7 张照片：恰满窗口，无哨兵边缘点，且从活跃点向两侧单调衰减
        val sevenCenter = contract.computeDeckIndicatorWindow(totalCount = 7, currentIndex = 3)
        assertEquals(7, sevenCenter.size)
        assertEquals((0..6).toList(), sevenCenter.map { it.itemIndex })
        assertTrue(sevenCenter.none { it.isSentinelEdge })
        assertTrue(sevenCenter[3].isActive)
        assertMonotonicDecayFromActive(sevenCenter, activePos = 3)
    }

    @Test
    fun computeDeckIndicatorWindowScalesSmoothlyForFiftyAndFiveHundredPhotosWithSentinelEdges() {
        // 50 张照片：头部 / 中部 / 尾部
        val fiftyHead = contract.computeDeckIndicatorWindow(totalCount = 50, currentIndex = 0)
        assertEquals(contract.MAX_VISIBLE_DOTS, fiftyHead.size)
        assertEquals((0..6).toList(), fiftyHead.map { it.itemIndex })
        assertTrue(fiftyHead.first().isActive)
        assertFalse("头部左端无隐藏展品，不得标为哨兵", fiftyHead.first().isSentinelEdge)
        assertTrue("头部右端有 43 张隐藏展品，必须标为哨兵", fiftyHead.last().isSentinelEdge)
        assertEquals(contract.SENTINEL_EDGE_DOT_SIZE_DP, fiftyHead.last().widthDp, 1e-4f)
        assertEquals(contract.SENTINEL_EDGE_DOT_ALPHA, fiftyHead.last().alpha, 1e-4f)
        assertMonotonicDecayFromActive(fiftyHead, activePos = 0)

        val fiftyMid = contract.computeDeckIndicatorWindow(totalCount = 50, currentIndex = 25)
        assertEquals(contract.MAX_VISIBLE_DOTS, fiftyMid.size)
        assertEquals((22..28).toList(), fiftyMid.map { it.itemIndex })
        assertTrue(fiftyMid[3].isActive)
        assertTrue(fiftyMid.first().isSentinelEdge)
        assertTrue(fiftyMid.last().isSentinelEdge)
        assertEquals(contract.SENTINEL_EDGE_DOT_SIZE_DP, fiftyMid.first().widthDp, 1e-4f)
        assertEquals(contract.SENTINEL_EDGE_DOT_ALPHA, fiftyMid.first().alpha, 1e-4f)
        assertEquals(contract.SENTINEL_EDGE_DOT_SIZE_DP, fiftyMid.last().widthDp, 1e-4f)
        assertEquals(contract.SENTINEL_EDGE_DOT_ALPHA, fiftyMid.last().alpha, 1e-4f)
        assertMonotonicDecayFromActive(fiftyMid, activePos = 3)

        // 500 张照片：中部与尾部 + 越界索引钳位
        val fiveHundredMid = contract.computeDeckIndicatorWindow(totalCount = 500, currentIndex = 249)
        assertEquals(contract.MAX_VISIBLE_DOTS, fiveHundredMid.size)
        assertEquals((246..252).toList(), fiveHundredMid.map { it.itemIndex })
        assertTrue(fiveHundredMid.first().isSentinelEdge && fiveHundredMid.last().isSentinelEdge)
        assertMonotonicDecayFromActive(fiveHundredMid, activePos = 3)

        val fiveHundredTail = contract.computeDeckIndicatorWindow(totalCount = 500, currentIndex = 999)
        assertEquals(contract.MAX_VISIBLE_DOTS, fiveHundredTail.size)
        assertEquals((493..499).toList(), fiveHundredTail.map { it.itemIndex })
        assertTrue(fiveHundredTail.last().isActive)
        assertTrue(fiveHundredTail.first().isSentinelEdge)
        assertFalse(fiveHundredTail.last().isSentinelEdge)
        assertMonotonicDecayFromActive(fiveHundredTail, activePos = 6)

        // 哨兵边缘点随剩余未展示数量（1 张 vs 2 张 vs >= 3 张）平滑单调缩小与降透
        val hidden1 = contract.computeDeckIndicatorWindow(totalCount = 8, currentIndex = 4).first()
        val hidden2 = contract.computeDeckIndicatorWindow(totalCount = 9, currentIndex = 5).first()
        val hidden5 = contract.computeDeckIndicatorWindow(totalCount = 12, currentIndex = 8).first()
        assertTrue(hidden1.isSentinelEdge && hidden2.isSentinelEdge && hidden5.isSentinelEdge)
        assertTrue("隐藏越多哨兵点越小: ${hidden1.widthDp} >= ${hidden2.widthDp} >= ${hidden5.widthDp}", hidden1.widthDp >= hidden2.widthDp && hidden2.widthDp >= hidden5.widthDp)
        assertTrue("隐藏越多哨兵点越淡: ${hidden1.alpha} >= ${hidden2.alpha} >= ${hidden5.alpha}", hidden1.alpha >= hidden2.alpha && hidden2.alpha >= hidden5.alpha)
        assertEquals(contract.SENTINEL_EDGE_DOT_SIZE_DP, hidden5.widthDp, 1e-4f)
        assertEquals(contract.SENTINEL_EDGE_DOT_ALPHA, hidden5.alpha, 1e-4f)
    }

    @Test
    fun canQuickReturnToLatestGuardsIndexOverlaysDevelopingAndNonFiniteInputs() {
        // 少于 3 张或当前索引 < 2 均不可触发
        assertFalse(contract.canQuickReturnToLatest(currentIndex = 0, totalCount = 0))
        assertFalse(contract.canQuickReturnToLatest(currentIndex = 0, totalCount = 2))
        assertFalse(contract.canQuickReturnToLatest(currentIndex = 1, totalCount = 5))
        assertFalse(contract.canQuickReturnToLatest(currentIndex = -1, totalCount = 5))
        assertFalse(contract.canQuickReturnToLatest(currentIndex = 5, totalCount = 5))

        // 满足 currentIndex >= 2 且静息态允许回溯
        assertTrue(contract.canQuickReturnToLatest(currentIndex = 2, totalCount = 3))
        assertTrue(contract.canQuickReturnToLatest(currentIndex = 49, totalCount = 50))

        // 显影中 / 暗房抽屉展开 / 相机上滑展开 / 非有限值一律拒绝
        assertFalse(contract.canQuickReturnToLatest(currentIndex = 3, totalCount = 10, isDeveloping = true))
        assertFalse(contract.canQuickReturnToLatest(currentIndex = 3, totalCount = 10, albumDrawerFraction = 0.12f))
        assertFalse(contract.canQuickReturnToLatest(currentIndex = 3, totalCount = 10, cameraRevealProgress = 0.10f))
        assertFalse(contract.canQuickReturnToLatest(currentIndex = 3, totalCount = 10, albumDrawerFraction = Float.NaN))
        assertFalse(contract.canQuickReturnToLatest(currentIndex = 3, totalCount = 10, cameraRevealProgress = Float.POSITIVE_INFINITY))

        // TalkBack 播报文案清晰自然且不含禁用词
        val announcement = contract.formatReturnToLatestAnnouncement(totalCount = 12)
        assertEquals("已回到最新展品，第 1 张", announcement)
        assertFalse(announcement.contains("第一次"))
        assertFalse(announcement.contains("初次"))
        assertFalse(announcement.contains("首次"))
    }

    @Test
    fun computeDeckCardDepthSpecEnforcesSymmetryMonotonicDecayAndNanDefense() {
        // 中心主展品
        val center = contract.computeDeckCardDepthSpec(0f)
        assertEquals(1.0f, center.scale, 1e-4f)
        assertEquals(0f, center.dimAlpha, 1e-4f)
        assertEquals(0f, center.tiltWeight, 1e-4f)
        assertEquals(0f, center.signedTiltWeight, 1e-4f)
        assertEquals(1f, center.edgeAlpha, 1e-4f)

        // ±1 与 ±2 严格对称且单调衰减
        val offsets = listOf(0.25f, 0.5f, 1.0f, 1.5f, 2.0f)
        var prevScale = center.scale
        var prevDim = center.dimAlpha
        var prevTilt = center.tiltWeight
        for (d in offsets) {
            val pos = contract.computeDeckCardDepthSpec(d)
            val neg = contract.computeDeckCardDepthSpec(-d)
            assertEquals("scale 必须严格偶对称 (d=$d)", pos.scale, neg.scale, 1e-5f)
            assertEquals("dimAlpha 必须严格偶对称 (d=$d)", pos.dimAlpha, neg.dimAlpha, 1e-5f)
            assertEquals("tiltWeight 必须严格偶对称 (d=$d)", pos.tiltWeight, neg.tiltWeight, 1e-5f)
            assertEquals("signedTiltWeight 必须严格奇对称 (d=$d)", -pos.signedTiltWeight, neg.signedTiltWeight, 1e-5f)
            assertEquals("edgeAlpha 必须严格偶对称 (d=$d)", pos.edgeAlpha, neg.edgeAlpha, 1e-5f)

            assertTrue("scale 必须随偏移单调缩小 (d=$d)", pos.scale < prevScale)
            assertTrue("dimAlpha 必须随偏移单调加深 (d=$d)", pos.dimAlpha > prevDim)
            assertTrue("tiltWeight 必须随偏移单调不减 (d=$d)", pos.tiltWeight >= prevTilt)
            prevScale = pos.scale
            prevDim = pos.dimAlpha
            prevTilt = pos.tiltWeight
        }

        // 校验与 PhotoDeckPhysics 精确一致
        for (d in listOf(-1.5f, -1f, -0.4f, 0f, 0.4f, 1f, 1.5f)) {
            val spec = contract.computeDeckCardDepthSpec(d)
            assertEquals(spec.scale, PhotoDeckPhysics.computeScale(d), 1e-5f)
            assertEquals(spec.dimAlpha, PhotoDeckPhysics.computeDepthDimAlpha(d), 1e-5f)
            assertTrue(abs(PhotoDeckPhysics.computeRotationYDeg(d)) <= PhotoDeckPhysics.MAX_CARD_ROTATION_Y_DEG)
        }

        // NaN / ±Infinity 防御
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            val fallback = contract.computeDeckCardDepthSpec(bad)
            assertEquals(1.0f, fallback.scale, 1e-4f)
            assertEquals(0f, fallback.dimAlpha, 1e-4f)
            assertEquals(0f, fallback.tiltWeight, 1e-4f)
            assertEquals(0f, fallback.signedTiltWeight, 1e-4f)
            assertEquals(1f, fallback.edgeAlpha, 1e-4f)
        }
    }

    @Test
    fun staticRedlineAuditVerifiesWiringAndGlobalZeroRedlines() {
        val projectRoot = locateProjectRoot()
        val mainSrcDir = File(projectRoot, "app/src/main/java")
        assertTrue("主源码目录应存在", mainSrcDir.exists() && mainSrcDir.isDirectory)

        val allKotlinFiles = mainSrcDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue("应扫描到全部主源码 Kotlin 文件", allKotlinFiles.size >= 40)

        val forbiddenFadeTokens = listOf("fade" + "In(", "fade" + "Out(", "Cross" + "fade(")
        val forbiddenSettingsTokens = listOf("SettingsScreen", "CameraSettingsSheet", "openCameraSettings(")
        val forbiddenFirstTimeTokens = listOf("第一次", "初次", "首次")

        for (file in allKotlinFiles) {
            val relPath = file.relativeTo(projectRoot).path
            val src = file.readText()
            for (token in forbiddenFadeTokens) {
                assertFalse("$relPath 严禁出现禁用过渡原语 $token", src.contains(token))
            }
            for (token in forbiddenSettingsTokens) {
                assertFalse("$relPath 严禁出现设置页入口 $token", src.contains(token))
            }
            assertFalse("$relPath 严禁出现百分制分母 /100", src.contains("/100"))
            if (!relPath.endsWith("PhotoRatingEngine.kt")) {
                for (literal in extractKotlinStringLiterals(src)) {
                    for (word in forbiddenFirstTimeTokens) {
                        assertFalse(
                            "$relPath 字符串字面量严禁包含禁用词「$word」: $literal",
                            literal.contains(word),
                        )
                    }
                }
            }
        }

        // 验证 MuseumGalleryScreen 与 PhotoDeckPhysics 接入第 64 轮契约，同时完整保留第 46 / 53 轮核心机制
        val gallerySrc = File(mainSrcDir, "com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        assertTrue(
            "MuseumGalleryScreen 必须接入 computeDeckIndicatorWindow",
            gallerySrc.contains("GalleryNavigationRhythmContract.computeDeckIndicatorWindow("),
        )
        assertTrue(
            "MuseumGalleryScreen 必须接入 canQuickReturnToLatest",
            gallerySrc.contains("GalleryNavigationRhythmContract.canQuickReturnToLatest("),
        )
        assertTrue(
            "MuseumGalleryScreen 必须接入 formatReturnToLatestAnnouncement",
            gallerySrc.contains("GalleryNavigationRhythmContract.formatReturnToLatestAnnouncement("),
        )
        assertTrue(
            "MuseumGalleryScreen 必须接入 computeDeckCardDepthSpec",
            gallerySrc.contains("GalleryNavigationRhythmContract.computeDeckCardDepthSpec("),
        )
        assertTrue(
            "MuseumGalleryScreen 必须保留第 46 轮单次快滑精准逐张契约",
            gallerySrc.contains("GalleryDeckMomentumContract.resolveDeckFlingTarget("),
        )
        assertTrue(
            "MuseumGalleryScreen 必须保留第 53 轮底栏暗房收隐契约",
            gallerySrc.contains("OverlayChromeAvoidanceContract.computeBottomChromeAvoidance("),
        )

        val deckPhysicsSrc = File(mainSrcDir, "com/lifecamera/app/ui/museum/PhotoDeckPhysics.kt").readText()
        assertTrue(
            "PhotoDeckPhysics 必须接入 GalleryNavigationRhythmContract.computeDeckCardDepthSpec",
            deckPhysicsSrc.contains("GalleryNavigationRhythmContract.computeDeckCardDepthSpec("),
        )
    }

    @Test
    fun round68HomeGalleryHasZeroTextBelowPhotoFrameAndPreservesAccessibilitySemantics() {
        val projectRoot = locateProjectRoot()
        val gallerySrc = File(
            projectRoot,
            "app/src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
        ).readText()

        // 1. 严禁在首页画廊渲染画框下方的铭牌文字、显影文字胶囊或底部上滑文案
        assertFalse(
            "MuseumGalleryScreen 严禁再渲染 MuseumBrassPlaque 铭牌文字",
            gallerySrc.contains("MuseumBrassPlaque("),
        )
        assertFalse(
            "MuseumGalleryScreen 严禁再渲染 DevelopingStarlightBadge 显影文字胶囊",
            gallerySrc.contains("DevelopingStarlightBadge"),
        )
        assertFalse(
            "MuseumGalleryScreen 严禁再出现「正在显影」画框下方文字提示",
            gallerySrc.contains("正在显影"),
        )
        assertFalse(
            "MuseumGalleryScreen 严禁再出现「上滑拍一张」底部文字提示",
            gallerySrc.contains("上滑拍一张"),
        )
        assertFalse(
            "MuseumGalleryScreen 严禁再保留视觉底部提示常量 BOTTOM_GUIDE_TEXT",
            gallerySrc.contains("BOTTOM_GUIDE_TEXT"),
        )

        // 2. 验证底部手势区（MuseumBrassDotPagination 之后至 MuseumUndoDeleteCapsuleHost 之前）严格零 Text( 调用
        val bottomAnchor = "MuseumBrassDotPagination("
        val undoAnchor = "MuseumUndoDeleteCapsuleHost("
        val bottomStart = gallerySrc.indexOf(bottomAnchor)
        val bottomEnd = gallerySrc.indexOf(undoAnchor, startIndex = bottomStart.coerceAtLeast(0))
        assertTrue("应能定位首页底部动态微点与手势区源码段", bottomStart > 0 && bottomEnd > bottomStart)
        val bottomSectionSrc = gallerySrc.substring(bottomStart, bottomEnd)
        assertFalse(
            "首页底部微点与手势微横杠区域严禁渲染任何 Text(...) 文字组件",
            bottomSectionSrc.contains("Text("),
        )
        assertTrue(
            "首页底部必须保留纯几何手势微横杠 DarkroomFilmRailHandleVisual",
            bottomSectionSrc.contains("DarkroomFilmRailHandleVisual("),
        )
        assertTrue(
            "首页底部纯几何手势微横杠必须保留 TalkBack contentDescription 无障碍语义",
            bottomSectionSrc.contains("contentDescription = GalleryEmptyStateContract.BOTTOM_GUIDE_A11Y_DESCRIPTION"),
        )

        // 3. 验证首页画框下方彻底零孤立悬浮小圆点，保持纯净摄影棚桌面构图
        assertFalse(
            "首页单卡阴影下方严禁悬挂孤立的 PhotoRarityMicroDot（稀有度仅在详情背面展示）",
            gallerySrc.contains("PhotoRarityMicroDot("),
        )
        assertTrue(
            "首页底部 TalkBack 语义应清晰描述上滑开启相机",
            GalleryEmptyStateContract.BOTTOM_GUIDE_A11Y_DESCRIPTION.contains("上滑") &&
                GalleryEmptyStateContract.BOTTOM_GUIDE_A11Y_DESCRIPTION.contains("相机"),
        )
    }

    private fun assertMonotonicDecayFromActive(dots: List<DeckIndicatorDotSpec>, activePos: Int) {
        // 向左单调衰减
        var prevW = dots[activePos].widthDp
        var prevA = dots[activePos].alpha
        for (i in (activePos - 1) downTo 0) {
            assertTrue("左侧指示点宽度应单调递减 (i=$i)", dots[i].widthDp < prevW)
            assertTrue("左侧指示点透明度应单调递减 (i=$i)", dots[i].alpha < prevA)
            prevW = dots[i].widthDp
            prevA = dots[i].alpha
        }
        // 向右单调衰减
        prevW = dots[activePos].widthDp
        prevA = dots[activePos].alpha
        for (i in (activePos + 1) until dots.size) {
            assertTrue("右侧指示点宽度应单调递减 (i=$i)", dots[i].widthDp < prevW)
            assertTrue("右侧指示点透明度应单调递减 (i=$i)", dots[i].alpha < prevA)
            prevW = dots[i].widthDp
            prevA = dots[i].alpha
        }
    }

    private fun locateProjectRoot(): File {
        val direct = File("app/src/main/java")
        if (direct.exists()) return File(".")
        val parent = File("../app/src/main/java")
        if (parent.exists()) return File("..")
        error("无法定位项目根目录 (cwd=${File(".").absolutePath})")
    }

    private fun extractKotlinStringLiterals(src: String): List<String> {
        val literals = mutableListOf<String>()
        var i = 0
        val n = src.length
        while (i < n) {
            if (src[i] == '/' && i + 1 < n && src[i + 1] == '/') {
                i += 2
                while (i < n && src[i] != '\n') i++
                continue
            }
            if (src[i] == '/' && i + 1 < n && src[i + 1] == '*') {
                i += 2
                while (i + 1 < n && !(src[i] == '*' && src[i + 1] == '/')) i++
                i += 2
                continue
            }
            if (src[i] == '"' && i + 2 < n && src[i + 1] == '"' && src[i + 2] == '"') {
                val start = i + 3
                i += 3
                while (i + 2 < n && !(src[i] == '"' && src[i + 1] == '"' && src[i + 2] == '"')) {
                    i++
                }
                literals.add(src.substring(start, i.coerceAtMost(n)))
                i += 3
                continue
            }
            if (src[i] == '"') {
                val start = i + 1
                i++
                while (i < n && src[i] != '"') {
                    if (src[i] == '\\' && i + 1 < n) {
                        i += 2
                    } else {
                        i++
                    }
                }
                literals.add(src.substring(start, i.coerceAtMost(n)))
                i++
                continue
            }
            i++
        }
        return literals
    }
}
