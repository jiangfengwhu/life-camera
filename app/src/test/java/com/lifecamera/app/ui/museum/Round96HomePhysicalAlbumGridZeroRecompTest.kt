package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.view.View
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.theme.LifeCameraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 第 96 轮（`HomePhysicalAlbumGrid.kt` 清零 `ui/museum/` 最后 3 处组合期 `by animate*AsState` 委托 +
 * 封面布面/压边下沉 `Modifier.drawBehind` + 缩略图按压下沉 `graphicsLayer` + 减弱动效 `snap()` 与陀螺仪归零）单测：
 * 1. 静态契约：验证 `HomePhysicalAlbumGrid.kt` 与整个 `ui/museum/` 目录严格 0 处 `by animate*AsState` 委托；
 *    验证零新增 Compose 绘制画布、零禁用淡入淡出转场、圆角常量提升至文件级；
 * 2. 60fps 封面换肤零重组实测：切换 `PhotobookCoverTheme` 后按 16ms 步进推进 20 帧（320ms），
 *    实测 `HomePhysicalAlbumGrid` 主体与 `PhotobookPhotoTile` 均为严格 0 次额外重组且绘制层颜色平滑收敛；
 * 3. 60fps 缩略图按压零重组 + 减弱动效 `snap()` 与陀螺仪归零实测：验证按压/回弹弹簧期间 `PhotobookPhotoTile`
 *    严格 0 次额外重组；`isReducedMotion = true` 时封面换肤与按压缩放首帧即刻落位且陀螺仪微倾严格归零。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round96HomePhysicalAlbumGridZeroRecompTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun readSource(relativePath: String): String {
        val file = File(resolveAppRoot(), relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    private fun pumpDraw(view: View?) {
        val target = view ?: return
        composeRule.runOnIdle {
            val w = target.width.coerceAtLeast(1)
            val h = target.height.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                target.draw(AndroidCanvas(bmp))
            } finally {
                bmp.recycle()
            }
        }
    }

    private fun sampleMemories(count: Int): List<MemoryRecord> =
        (1..count).map { idx ->
            MemoryRecord(
                id = "r96_mem_$idx",
                photoPath = "/tmp/r96_nonexistent_$idx.jpg",
                note = "",
                location = "上海",
                timestampMillis = 1_735_700_000_000L + idx * 1_000L,
            )
        }

    @Test
    fun sourceContractVerifiesZeroAnimateDelegatesAcrossMuseumAndRedlines() {
        val gridSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/HomePhysicalAlbumGrid.kt")

        // 1. HomePhysicalAlbumGrid.kt 全文件严格 0 处组合期 by animate(Float|Dp|Color|Int|Offset)AsState 委托
        val animateAsStateDelegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")
        val gridDelegateMatches = animateAsStateDelegateRegex.findAll(gridSrc).map { it.value }.toList()
        assertEquals(
            "HomePhysicalAlbumGrid.kt 全文件须严格 0 处组合期 by animate*AsState 委托，当前残留：$gridDelegateMatches",
            0,
            gridDelegateMatches.size,
        )

        // 2. 里程碑契约：整个 ui/museum/ 目录 100% 零组合期 by animate*AsState 委托残留
        val museumDir = File(resolveAppRoot(), "src/main/java/com/lifecamera/app/ui/museum")
        assertTrue("Expected ui/museum directory to exist", museumDir.isDirectory)
        val museumKtFiles = museumDir.listFiles { file -> file.isFile && file.extension == "kt" }?.toList().orEmpty()
        assertTrue("ui/museum 目录下应包含源码文件", museumKtFiles.isNotEmpty())
        val residualAcrossMuseum = museumKtFiles.flatMap { file ->
            animateAsStateDelegateRegex.findAll(file.readText()).map { "${file.name}: ${it.value}" }.toList()
        }
        assertEquals(
            "整个 ui/museum/ 包须达成 100% 零组合期 by animate*AsState 委托，当前残留：$residualAcrossMuseum",
            0,
            residualAcrossMuseum.size,
        )

        // 3. 验证封面双色下沉 drawBehind + drawRoundRect，照片按压缩放下沉 State<Float> + graphicsLayer
        assertTrue(
            "封面布面与压边颜色须升级为 State<Color> 并在 drawBehind 中延迟读取与 drawRoundRect 绘制",
            gridSrc.contains("val animatedClothColorState: State<Color> = animateColorAsState(") &&
                gridSrc.contains("val animatedRimColorState: State<Color> = animateColorAsState(") &&
                gridSrc.contains(".drawBehind {") &&
                gridSrc.contains("animatedClothColorState.value") &&
                gridSrc.contains("animatedRimColorState.value") &&
                gridSrc.contains("drawRoundRect(") &&
                gridSrc.contains("1.dp.toPx()"),
        )
        assertTrue(
            "PhotobookPhotoTile 须升级为 pressScaleState: State<Float> 并在 graphicsLayer 中延迟读取",
            gridSrc.contains("val pressScaleState: State<Float> = animateFloatAsState(") &&
                gridSrc.contains("pressScaleState.value"),
        )

        // 4. 验证统一接入 ReducedMotionAdaptationSpec、Settings.Global.ANIMATOR_DURATION_SCALE 与 snap()
        assertTrue(
            "HomePhysicalAlbumGrid.kt 须接入 ReducedMotionAdaptationSpec.resolveMotionPolicy 与安全回退",
            gridSrc.contains("isReducedMotion: Boolean? = null") &&
                gridSrc.contains("tactile?.reducedMotionEnabled == true") &&
                gridSrc.contains("Settings.Global.ANIMATOR_DURATION_SCALE") &&
                gridSrc.contains("ReducedMotionAdaptationSpec.resolveMotionPolicy(") &&
                gridSrc.contains("ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE"),
        )
        val snapCount = Regex("""\bsnap\s*\(\s*\)""").findAll(gridSrc).count()
        assertTrue(
            "HomePhysicalAlbumGrid.kt 至少须有 3 处 snap() 减弱动效切换（布面色/压边色/按压缩放），当前为 $snapCount 处",
            snapCount >= 3,
        )

        // 5. 圆角常量提升至文件级 private val，且组合体内无重复构造
        assertTrue(
            "10.dp / 4.dp / 2.dp 圆角须提升为文件级 private val 常量",
            gridSrc.contains("private val COVER_OVERHANG_SHAPE = RoundedCornerShape(10.dp)") &&
                gridSrc.contains("private val SPREAD_PAGER_SHAPE = RoundedCornerShape(4.dp)") &&
                gridSrc.contains("private val PHOTO_TILE_SHAPE = RoundedCornerShape(2.dp)"),
        )
        val codeLinesWithoutComments = gridSrc
            .lineSequence()
            .filterNot { line ->
                val trimmed = line.trim()
                trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")
            }
            .joinToString("\n")
        val totalRoundedCornerConstructions = Regex("""RoundedCornerShape\s*\(""").findAll(codeLinesWithoutComments).count()
        assertEquals(
            "RoundedCornerShape(...) 仅允许在文件级常量定义中构造 3 次，不得在组合体内重复构造",
            3,
            totalRoundedCornerConstructions,
        )

        // 6. 工程红线：零新增 Compose 绘制画布、零禁用淡入淡出转场
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("HomePhysicalAlbumGrid.kt 严禁新增 Compose 绘制画布", gridSrc.contains(forbiddenCanvas))
        assertFalse("HomePhysicalAlbumGrid.kt 严禁使用淡入转场", gridSrc.contains(forbiddenFadeIn))
        assertFalse("HomePhysicalAlbumGrid.kt 严禁使用淡出转场", gridSrc.contains(forbiddenFadeOut))
        assertFalse("HomePhysicalAlbumGrid.kt 严禁使用交叉淡入淡出", gridSrc.contains(forbiddenCrossfade))
    }

    @Test
    fun coverThemeSwitchHasZeroRecompositionAcrossTwentySixtyFpsFrames() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val memories = sampleMemories(8)

        var hostComposeCount = 0
        var gridComposeCount = 0
        var tileComposeCount = 0
        var hostView: View? = null
        var coverTheme by mutableStateOf(PhotobookCoverTheme.PEARL_LINEN)
        val sampledClothColors = mutableListOf<Color>()
        val sampledRimColors = mutableListOf<Color>()

        homeAlbumGridComposeProbe = { tag ->
            when {
                tag == "grid" -> gridComposeCount += 1
                tag.startsWith("tile_") -> tileComposeCount += 1
            }
        }
        homeAlbumGridCoverColorProbe = { cloth, rim ->
            sampledClothColors += cloth
            sampledRimColors += rim
        }

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                hostComposeCount += 1
                hostView = LocalView.current
                val pagerState = rememberPagerState(pageCount = { 1 })
                LifeCameraTheme {
                    HomePhysicalAlbumGrid(
                        memories = memories,
                        pagerState = pagerState,
                        coverTheme = coverTheme,
                        tactile = tactile,
                        tiltXProvider = { 0f },
                        tiltYProvider = { 0f },
                        enableDynamicLight = false,
                        onSelectExhibit = {},
                        onEmptyBookTap = {},
                        modifier = Modifier.size(width = 380.dp, height = 300.dp),
                        isReducedMotion = false,
                    )
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            // 触发封面切换：PEARL_LINEN -> PINE_CLOTH，并推进首帧完成目标参数同步
            composeRule.runOnIdle {
                coverTheme = PhotobookCoverTheme.PINE_CLOTH
                Snapshot.sendApplyNotifications()
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            val baselineHostComposeCount = hostComposeCount
            val baselineGridComposeCount = gridComposeCount
            val baselineTileComposeCount = tileComposeCount
            assertTrue(
                "切换封面主题后应至少完成 1 次宿主、画册主体与照片格组合",
                baselineHostComposeCount >= 1 && baselineGridComposeCount >= 1 && baselineTileComposeCount >= 8,
            )

            // 按 16ms 步进推进 20 帧（320ms），验证主体与全部照片格均为严格 0 次额外重组
            sampledClothColors.clear()
            sampledRimColors.clear()
            repeat(20) {
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
                pumpDraw(hostView)
            }

            assertEquals(
                "320ms 封面换肤（20 帧 60fps）期间，宿主须严格保持 0 次额外重组",
                baselineHostComposeCount,
                hostComposeCount,
            )
            assertEquals(
                "320ms 封面换肤（20 帧 60fps）期间，HomePhysicalAlbumGrid 主体须严格保持 0 次额外重组",
                baselineGridComposeCount,
                gridComposeCount,
            )
            assertEquals(
                "320ms 封面换肤（20 帧 60fps）期间，PhotobookPhotoTile 须严格保持 0 次额外重组",
                baselineTileComposeCount,
                tileComposeCount,
            )

            assertTrue("20 帧绘制期间应采样到布面与压边颜色", sampledClothColors.size >= 20 && sampledRimColors.size >= 20)
            val hasIntermediateClothAlpha = sampledClothColors.any { it.alpha > 0.05f && it.alpha < 0.95f }
            assertTrue(
                "PEARL_LINEN -> PINE_CLOTH 320ms 过渡期间布面色应平滑插值演进，实际 alpha=${sampledClothColors.map { it.alpha }}",
                hasIntermediateClothAlpha,
            )

            val finalCloth = sampledClothColors.last()
            val targetCloth = PhotobookCoverTheme.PINE_CLOTH.coverClothColor
            assertEquals("布面最终 alpha 须收敛至目标值", targetCloth.alpha, finalCloth.alpha, 0.02f)
            assertEquals("布面最终 red 须收敛至目标值", targetCloth.red, finalCloth.red, 0.02f)
            assertEquals("布面最终 green 须收敛至目标值", targetCloth.green, finalCloth.green, 0.02f)
            assertEquals("布面最终 blue 须收敛至目标值", targetCloth.blue, finalCloth.blue, 0.02f)

            val finalRim = sampledRimColors.last()
            val targetRim = PhotobookCoverTheme.PINE_CLOTH.coverRimTint
            assertEquals("压边最终 red 须收敛至目标值", targetRim.red, finalRim.red, 0.02f)
            assertEquals("压边最终 green 须收敛至目标值", targetRim.green, finalRim.green, 0.02f)
            assertEquals("压边最终 blue 须收敛至目标值", targetRim.blue, finalRim.blue, 0.02f)
        } finally {
            homeAlbumGridComposeProbe = null
            homeAlbumGridCoverColorProbe = null
        }
    }

    @Test
    fun thumbnailPressZeroRecompositionAndReducedMotionSnapWithZeroGyroTilt() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val memories = sampleMemories(2)

        var tile0ComposeCount = 0
        var hostView: View? = null
        var coverTheme by mutableStateOf(PhotobookCoverTheme.PEARL_LINEN)
        var isReducedMotion by mutableStateOf(false)
        var latestClothColor: Color? = null
        var latestRimColor: Color? = null
        var latestTilt: Triple<Float, Float, Float>? = null
        val tile0Scales = mutableListOf<Float>()

        homeAlbumGridComposeProbe = { tag ->
            if (tag == "tile_0") tile0ComposeCount += 1
        }
        homeAlbumGridCoverColorProbe = { cloth, rim ->
            latestClothColor = cloth
            latestRimColor = rim
        }
        homeAlbumGridBookTiltProbe = { rotX, rotY, rotZ ->
            latestTilt = Triple(rotX, rotY, rotZ)
        }
        homeAlbumGridTilePressScaleProbe = { idx, scale ->
            if (idx == 0) tile0Scales += scale
        }

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                hostView = LocalView.current
                val pagerState = rememberPagerState(pageCount = { 1 })
                LifeCameraTheme {
                    HomePhysicalAlbumGrid(
                        memories = memories,
                        pagerState = pagerState,
                        coverTheme = coverTheme,
                        tactile = tactile,
                        tiltXProvider = { 0.8f },
                        tiltYProvider = { -0.5f },
                        enableDynamicLight = true,
                        onSelectExhibit = {},
                        onEmptyBookTap = {},
                        modifier = Modifier.size(width = 380.dp, height = 300.dp),
                        isReducedMotion = isReducedMotion,
                    )
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            // 1. 常规动效下陀螺仪微倾生效
            assertNotNull("应观测到画册 3D 倾角探针", latestTilt)
            assertTrue("常规动效下 rotationY 应响应陀螺仪微倾", latestTilt!!.second > 1f)
            assertTrue("常规动效下 rotationZ 应响应陀螺仪微倾", latestTilt!!.third > 0.1f)

            // 2. 常规动效下按压第 1 张缩略图：跨越 HorizontalPager 内 clickable 的 100ms TapIndicationDelay 后
            //    完成 isPressed=true 目标态同步，随后弹簧过渡期间 0 次额外重组
            composeRule.onNodeWithContentDescription("第 1 张照片")
                .performTouchInput { down(center) }
            composeRule.mainClock.advanceTimeBy(128L)
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            val baselinePressComposeCount = tile0ComposeCount
            assertTrue("isPressed 切换后应已完成 1 次目标参数同步组合", baselinePressComposeCount >= 2)
            tile0Scales.clear()
            repeat(15) {
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
                pumpDraw(hostView)
            }
            assertEquals(
                "按压弹簧 60fps 帧演进期间，PhotobookPhotoTile 须严格保持 0 次额外重组",
                baselinePressComposeCount,
                tile0ComposeCount,
            )
            assertTrue("按压弹簧期间应采样到多个缩放帧，实际数量=${tile0Scales.size}", tile0Scales.size >= 2)
            assertTrue(
                "按压弹簧期间应出现平滑中间缩放帧，实际采样=$tile0Scales",
                tile0Scales.any { it > 0.961f && it < 0.999f },
            )
            assertEquals("按压弹簧收敛后缩略图缩放应接近 0.96f", 0.96f, tile0Scales.last(), 0.01f)

            // 抬起回弹弹簧：同样 0 次额外重组并回到 1f
            composeRule.onNodeWithContentDescription("第 1 张照片")
                .performTouchInput { up() }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            val baselineReleaseComposeCount = tile0ComposeCount
            tile0Scales.clear()
            repeat(15) {
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
                pumpDraw(hostView)
            }
            assertEquals(
                "抬起回弹弹簧 60fps 帧演进期间，PhotobookPhotoTile 须严格保持 0 次额外重组",
                baselineReleaseComposeCount,
                tile0ComposeCount,
            )
            assertEquals("回弹收敛后缩略图缩放应恢复 1f", 1f, tile0Scales.last(), 0.01f)

            // 3. 切换至减弱动效 isReducedMotion = true：陀螺仪微倾严格归零，仅保留静态基础倾角
            composeRule.runOnIdle {
                isReducedMotion = true
                Snapshot.sendApplyNotifications()
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            assertEquals(
                "减弱动效下 rotationX 须收敛为基础展示倾角（陀螺仪微倾归零）",
                HomeAlbumGridContract.BOOK_REST_ROTATION_X_DEG,
                latestTilt!!.first,
                0.001f,
            )
            assertEquals("减弱动效下 rotationY 须严格归零", 0f, latestTilt!!.second, 0.001f)
            assertEquals("减弱动效下 rotationZ 须严格归零", 0f, latestTilt!!.third, 0.001f)

            // 4. 减弱动效下切换封面主题：snap() 首帧即刻落位目标布面色与压边色（无中间过渡帧）
            composeRule.runOnIdle {
                coverTheme = PhotobookCoverTheme.DARKROOM_OBSIDIAN
                Snapshot.sendApplyNotifications()
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeBy(16L)
            composeRule.waitForIdle()
            pumpDraw(hostView)

            val targetCloth = PhotobookCoverTheme.DARKROOM_OBSIDIAN.coverClothColor
            val targetRim = PhotobookCoverTheme.DARKROOM_OBSIDIAN.coverRimTint
            assertEquals("减弱动效下布面 alpha 须首帧瞬时落位", targetCloth.alpha, latestClothColor!!.alpha, 0.001f)
            assertEquals("减弱动效下布面 red 须首帧瞬时落位", targetCloth.red, latestClothColor!!.red, 0.001f)
            assertEquals("减弱动效下布面 green 须首帧瞬时落位", targetCloth.green, latestClothColor!!.green, 0.001f)
            assertEquals("减弱动效下布面 blue 须首帧瞬时落位", targetCloth.blue, latestClothColor!!.blue, 0.001f)
            assertEquals("减弱动效下压边 red 须首帧瞬时落位", targetRim.red, latestRimColor!!.red, 0.001f)
            assertEquals("减弱动效下压边 green 须首帧瞬时落位", targetRim.green, latestRimColor!!.green, 0.001f)
            assertEquals("减弱动效下压边 blue 须首帧瞬时落位", targetRim.blue, latestRimColor!!.blue, 0.001f)

            // 5. 减弱动效下按压与抬起缩略图：snap() 首帧即刻落位 0.96f 与 1f（严禁中间过渡帧）
            tile0Scales.clear()
            composeRule.onNodeWithContentDescription("第 1 张照片")
                .performTouchInput { down(center) }
            composeRule.mainClock.advanceTimeBy(128L)
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeBy(16L)
            composeRule.waitForIdle()
            pumpDraw(hostView)
            assertEquals("减弱动效下按压缩略图须首帧瞬时落位 0.96f", 0.96f, tile0Scales.last(), 0.001f)
            assertTrue(
                "减弱动效下按压过程严禁出现中间过渡缩放帧，实际采样=$tile0Scales",
                tile0Scales.none { it > 0.961f && it < 0.999f },
            )

            tile0Scales.clear()
            composeRule.onNodeWithContentDescription("第 1 张照片")
                .performTouchInput { up() }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeBy(16L)
            composeRule.waitForIdle()
            pumpDraw(hostView)
            assertEquals("减弱动效下抬起缩略图须首帧瞬时复位 1f", 1f, tile0Scales.last(), 0.001f)
            assertTrue(
                "减弱动效下抬起过程严禁出现中间过渡缩放帧，实际采样=$tile0Scales",
                tile0Scales.none { it > 0.961f && it < 0.999f },
            )
        } finally {
            homeAlbumGridComposeProbe = null
            homeAlbumGridCoverColorProbe = null
            homeAlbumGridBookTiltProbe = null
            homeAlbumGridTilePressScaleProbe = null
        }
    }
}
