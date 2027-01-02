package com.lifecamera.app.ui.camera

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.PbrWebpAlphaVerifier
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.ui.album.DarkroomMediaAccessState
import com.lifecamera.app.ui.darkroom.DarkroomBatchImportContract
import com.lifecamera.app.ui.theme.LifeCameraTheme
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Round 55/100（材质 + 动效双联精雕 · Pico 相册禁用态宽比例象牙长键 PBR + 选片入架/清空声学对称与满额轻阻微抖）单测：
 * 1. 纯 JVM 验证 `pbr_btn_bar_ivory_cap.webp` 尺寸（640×112）、紧凑体积、外沿 4px `max_alpha == 0`（使用 `PbrWebpAlphaVerifier`）、
 *    烘焙脚本 `edge_check_assets` 注册与全仓 PBR `< 1.5 MB`；
 * 2. 验证入架/清空机械声学对称契约（`PAPER_FLIP + CONFIRM @ 0.72f` / `DIAL_TICK + CLICK @ 0.42f`）；
 * 3. 验证满额触顶水平阻尼微抖数学契约 `computeAlbumLimitShakeOffsetDp(...)`（`±4.dp` 有界、双向阻尼衰减、端点归零、降动效严格 `0f`）；
 * 4. Robolectric Compose 验证满额再点未选缩略图不越界、清空重置与入架回调；
 * 5. 源码红线校验（保留暖奶油色系、零 `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round55PicoAlbumBarCapAndTactileTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Application
    private lateinit var tactile: TactileEngine

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        val syncImageLoader = ImageLoader.Builder(appContext)
            .allowHardware(false)
            .crossfade(false)
            .fetcherDispatcher(Dispatchers.Main.immediate)
            .decoderDispatcher(Dispatchers.Main.immediate)
            .interceptorDispatcher(Dispatchers.Main.immediate)
            .transformationDispatcher(Dispatchers.Main.immediate)
            .build()
        Coil.setImageLoader(syncImageLoader)
        tactile = TactileEngine(appContext)
    }

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun resolveRepoRoot(): File {
        val appRoot = resolveAppRoot()
        return if (appRoot.name == "app" && appRoot.parentFile != null) appRoot.parentFile else appRoot
    }

    private fun readSource(relativePath: String): String {
        val file = File(resolveAppRoot(), relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    private fun buildDummyPhotos(count: Int): List<LocalAlbumPhoto> =
        (0 until count).map { idx ->
            LocalAlbumPhoto(
                mediaId = idx.toLong() + 1L,
                contentUri = Uri.fromFile(File(appContext.cacheDir, "r55_dummy_$idx.jpg")).toString(),
                dateTakenMillis = 1767264000000L - idx * 60_000L,
                bucketId = "r55_bucket",
                bucketName = "胶片印样",
            )
        }

    @Test
    fun wideIvoryBarCapAssetMatchesSpecPasses4pxZeroAlphaAndKeepsTotalPbrUnder1_5Mb() {
        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val assetName = "pbr_btn_bar_ivory_cap.webp"
        val assetFile = File(drawableDir, assetName)
        assertTrue("缺失 Round 55 宽比例象牙长键 PBR 资产: $assetName", assetFile.isFile)

        // 体积控制在 ~4~8 KB（留安全容差上限 12 KB，确保轻量化）
        val fileBytes = assetFile.length()
        assertTrue(
            "$assetName 体积 (${fileBytes / 1024.0} KB) 须落在紧凑范围 [1 KB, 12 KB]",
            fileBytes in 1_024L..12_288L,
        )

        // 纯 JVM 解码校验尺寸 640×112 与外沿 4px max_alpha == 0
        val decoded = PbrWebpAlphaVerifier.decodeWebp(assetFile)
        assertEquals("$assetName 宽度须为 640px", 640, decoded.width)
        assertEquals("$assetName 高度须为 112px", 112, decoded.height)

        PbrWebpAlphaVerifier.assertOuterEdgeZeroAlpha(
            drawableDir = drawableDir,
            assetNames = listOf(assetName),
            bandPx = 4,
            failureMessagePrefix = "Round 55 宽比例象牙长键 PBR 外沿 4px 须严格 max_alpha == 0",
        )

        // 全仓 PBR 总包体 < 1.5 MB
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 资产总体积 (${totalPbrBytes / 1024} KB) 须严格小于 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )

        // 烘焙脚本 edge_check_assets 必须注册 pbr_btn_bar_ivory_cap.webp
        val bakerScript = File(resolveRepoRoot(), "scripts/generate_pbr_ui_assets.py")
        assertTrue("离线 PBR 烘焙脚本必须存在", bakerScript.isFile)
        val bakerSource = bakerScript.readText()
        val edgeCheckAnchor = bakerSource.indexOf("edge_check_assets")
        assertTrue("烘焙脚本必须包含 edge_check_assets 清单", edgeCheckAnchor > 0)
        val edgeCheckSection = bakerSource.substring(edgeCheckAnchor)
        assertTrue(
            "edge_check_assets 必须注册 $assetName",
            edgeCheckSection.contains("\"$assetName\""),
        )
    }

    @Test
    fun acousticSymmetryContractMatchesImportAndClearSpecs() {
        val importSpec = PicoAlbumTactileContract.resolveAcoustic(PicoAlbumAction.IMPORT_TO_RACK)
        assertEquals(MechanicalSound.PAPER_FLIP, importSpec.sound)
        assertEquals(HapticCue.CONFIRM, importSpec.haptic)
        assertEquals(0.72f, importSpec.volume, 0.0001f)

        val clearSpec = PicoAlbumTactileContract.resolveAcoustic(PicoAlbumAction.CLEAR_SELECTION)
        assertEquals(MechanicalSound.DIAL_TICK, clearSpec.sound)
        assertEquals(HapticCue.CLICK, clearSpec.haptic)
        assertEquals(0.42f, clearSpec.volume, 0.0001f)
    }

    @Test
    fun limitShakeOffsetContractIsDampedBoundedAndZeroUnderReducedMotion() {
        assertEquals(4f, PicoAlbumTactileContract.LIMIT_SHAKE_AMPLITUDE_DP, 0.0001f)
        assertEquals(140, PicoAlbumTactileContract.LIMIT_SHAKE_DURATION_MS)

        // 端点与非法值严格归零
        assertEquals(0f, computeAlbumLimitShakeOffsetDp(0f), 0.0001f)
        assertEquals(0f, computeAlbumLimitShakeOffsetDp(1f), 0.0001f)
        assertEquals(0f, computeAlbumLimitShakeOffsetDp(-0.2f), 0.0001f)
        assertEquals(0f, computeAlbumLimitShakeOffsetDp(1.5f), 0.0001f)
        assertEquals(0f, computeAlbumLimitShakeOffsetDp(Float.NaN), 0.0001f)
        assertEquals(0f, computeAlbumLimitShakeOffsetDp(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(0f, computeAlbumLimitShakeOffsetDp(0.25f, amplitudeDp = 0f), 0.0001f)
        assertEquals(0f, computeAlbumLimitShakeOffsetDp(0.25f, amplitudeDp = -2f), 0.0001f)

        var maxPos = 0f
        var minNeg = 0f
        var firstHalfPeak = 0f
        var secondHalfPeak = 0f
        for (step in 1 until 100) {
            val p = step / 100f
            val offset = computeAlbumLimitShakeOffsetDp(p, reducedMotion = false)
            assertTrue("微抖位移必须为有限数值", offset.isFinite())
            assertTrue("微抖位移 ($offset) 须严格限定在 ±4.dp 以内", abs(offset) <= 4f + 0.0001f)
            if (offset > maxPos) maxPos = offset
            if (offset < minNeg) minNeg = offset
            if (p <= 0.5f && abs(offset) > firstHalfPeak) firstHalfPeak = abs(offset)
            if (p > 0.5f && abs(offset) > secondHalfPeak) secondHalfPeak = abs(offset)

            // 系统减弱动效下全程严格 0f
            assertEquals(
                "减弱动效模式下 progress=$p 须严格返回 0f",
                0f,
                computeAlbumLimitShakeOffsetDp(p, reducedMotion = true),
                0.0f,
            )
        }

        assertTrue("正常动效下须有明显正向微抖峰 (maxPos=$maxPos)", maxPos >= 3.0f)
        assertTrue("正常动效下须有明显负向回弹峰 (minNeg=$minNeg)", minNeg <= -2.0f)
        assertTrue(
            "微抖须呈阻尼衰减（前半程峰 $firstHalfPeak > 后半程峰 $secondHalfPeak）",
            firstHalfPeak > secondHalfPeak,
        )
    }

    @Test
    fun limitReachedTapPreservesMaxSelectionAndClearAndImportWork() {
        val maxLimit = DarkroomBatchImportContract.MAX_BATCH_SELECTION
        val photos = buildDummyPhotos(maxLimit + 1)
        val initialSelected = photos.take(maxLimit).map { it.contentUri }
        var importedSingleUri: Uri? = null

        val previewOverride = PicoAlbumPreviewOverride(
            accessState = DarkroomMediaAccessState.FULL,
            photos = photos,
            initialSelectedUris = initialSelected,
        )

        composeRule.setContent {
            LifeCameraTheme {
                PicoEmbeddedAlbumPage(
                    importedSourceUris = emptySet(),
                    tactile = tactile,
                    batchImportProgress = null,
                    onSelectPhoto = { uri, _ -> importedSingleUri = uri },
                    onBatchImportPhotos = {},
                    onCancelBatchImport = {},
                    previewOverride = previewOverride,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("已选 $maxLimit 张", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("放入架上 ($maxLimit)", useUnmergedTree = true).assertIsDisplayed()

        // 满额时点击第 10 张未选缩略图：触发轻阻微抖，但不突破上限
        composeRule.onAllNodesWithContentDescription("选择照片")[0].performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("已选 $maxLimit 张", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("放入架上 ($maxLimit)", useUnmergedTree = true).assertIsDisplayed()

        // 点击「清空」后归零并切回禁用态「选择照片」通栏长键
        composeRule.onNodeWithContentDescription("清空已选照片").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("挑选照片", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("选择照片", useUnmergedTree = true).assertIsDisplayed()

        // 重新选 1 张并点击「放入架上 (1)」触发单张入架回调
        composeRule.onAllNodesWithContentDescription("选择照片")[0].performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("放入架上 1 张").performClick()
        composeRule.waitForIdle()
        assertEquals(Uri.parse(photos.first().contentUri), importedSingleUri)
    }

    @Test
    fun sourceContractsAndEngineeringRedlinesHold() {
        val controlsSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt")
        val albumSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")

        assertTrue(
            "PbrAssetControls.kt 须定义宽比例象牙通栏样式 IVORY_BAR 并指向 pbr_btn_bar_ivory_cap",
            controlsSrc.contains("IVORY_BAR(") &&
                controlsSrc.contains("R.drawable.pbr_btn_bar_ivory_cap") &&
                controlsSrc.contains("R.drawable.pbr_btn_bar_terracotta_well"),
        )

        assertTrue(
            "PicoEmbeddedAlbumPage.kt 底部禁用态通栏长键须采用 PbrHardwarePillStyle.IVORY_BAR",
            albumSrc.contains("PbrHardwarePillStyle.IVORY_BAR"),
        )

        assertTrue(
            "PicoEmbeddedAlbumPage.kt 须保留 Pico Cam 暖奶油色系 (#FBF7F0 / #F0E7DA)",
            albumSrc.contains("Color(0xFFFBF7F0)") && albumSrc.contains("Color(0xFFF0E7DA)"),
        )

        assertTrue(
            "PicoEmbeddedAlbumPage.kt 须在 graphicsLayer 零重组叠加满额微抖位移并接入入架/清空声学对称",
            albumSrc.contains("computeAlbumLimitShakeOffsetDp(") &&
                albumSrc.contains("PicoAlbumAction.IMPORT_TO_RACK") &&
                albumSrc.contains("PicoAlbumAction.CLEAR_SELECTION") &&
                albumSrc.contains("tactile.feedback("),
        )

        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        listOf(
            "PbrAssetControls.kt" to controlsSrc,
            "PicoEmbeddedAlbumPage.kt" to albumSrc,
        ).forEach { (name, src) ->
            assertFalse("$name 严禁新增 Compose Canvas(", src.contains(forbiddenCanvas))
            assertFalse("$name 严禁使用 fadeIn(", src.contains(forbiddenFadeIn))
            assertFalse("$name 严禁使用 fadeOut(", src.contains(forbiddenFadeOut))
            assertFalse("$name 严禁使用 Crossfade(", src.contains(forbiddenCrossfade))
        }
    }
}
