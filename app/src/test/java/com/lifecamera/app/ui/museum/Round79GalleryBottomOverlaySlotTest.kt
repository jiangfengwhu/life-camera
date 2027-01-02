package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.PendingExhibitDeletion
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.theme.LifeCameraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Round 79/100（Batch 21 · 日韩潮牌排版与视觉专家方案）契约与实渲测试套件：
 * 1. 纯 Kotlin 覆盖 [GalleryBottomOverlaySlotContract] 全部 8 种布尔状态组合（`isMemoriesEmpty × hasActiveUndoCapsule × hasStorageWarning`）的互斥与纵向间距契约；
 * 2. Robolectric + `createComposeRule()`（`w360dp-h780dp-480dpi`）实渲几何边界断言：
 *    - 空架 + 撤销态：[GalleryUndoDeletionCapsule] 可见且 `POST CARD · NO.00` 不可见（零重影），撤销结束后无缝复现；
 *    - 空架 + 低磁盘预警并存态：两者均可见，低磁盘预警浮标底缘与空架索引签顶缘严格无交集且纵向呼吸间距 ≥ 12.dp；
 *    - 撤销 + 低磁盘预警并存态：两者均可见，低磁盘预警浮标底缘与撤销胶囊顶缘严格无交集且纵向呼吸间距 ≥ 12.dp；
 * 3. 源码工程红线审计（零新增 Compose 绘制画布、零禁令转场、0 KB 新增 PBR）；
 * 4. 在传入 `-DcaptureScreenshotsDir=<dir>` 时抓取 Before/After 对比用的原生渲染 PNG。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w360dp-h780dp-480dpi",
    application = Application::class,
)
class Round79GalleryBottomOverlaySlotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun resolveAppRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            val candidate = File(dir, "app/src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
            if (candidate.isFile) return File(dir, "app")
            val direct = File(dir, "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
            if (direct.isFile) return dir
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    @Test
    fun galleryBottomOverlaySlotContractCoversAllEightBooleanCombinations() {
        data class Case(
            val isMemoriesEmpty: Boolean,
            val hasActiveUndoCapsule: Boolean,
            val hasStorageWarning: Boolean,
            val expectEmptyCard: Boolean,
            val expectUndo: Boolean,
            val expectStorage: Boolean,
            val expectStorageBottomDp: Float,
        )

        val cases = listOf(
            // 1. (false, false, false): 有图、无撤销、无预警
            Case(false, false, false, false, false, false, 44f),
            // 2. (false, false, true): 有图、无撤销、有预警 -> 默认底距 44dp
            Case(false, false, true, false, false, true, 44f),
            // 3. (false, true, false): 有图、有撤销、无预警
            Case(false, true, false, false, true, false, 96f),
            // 4. (false, true, true): 有图、有撤销、有预警 -> 预警抬升至 96dp
            Case(false, true, true, false, true, true, 96f),
            // 5. (true, false, false): 空架、无撤销、无预警 -> 仅显示空架索引签
            Case(true, false, false, true, false, false, 130f),
            // 6. (true, false, true): 空架、无撤销、有预警 -> 空架索引签 + 预警抬升至 130dp（实测间距 ~14.3dp >= 12dp）
            Case(true, false, true, true, false, true, 130f),
            // 7. (true, true, false): 空架、有撤销、无预警 -> 空架卡静默让位隐藏，仅显示撤销胶囊
            Case(true, true, false, false, true, false, 96f),
            // 8. (true, true, true): 空架、有撤销、有预警 -> 空架卡隐藏，撤销胶囊 + 预警抬升至 96dp
            Case(true, true, true, false, true, true, 96f),
        )

        assertEquals("必须完整覆盖 2^3 = 8 种布尔状态组合", 8, cases.size)
        for (c in cases) {
            val tag = "empty=${c.isMemoriesEmpty}, undo=${c.hasActiveUndoCapsule}, storage=${c.hasStorageWarning}"
            assertEquals(
                "shouldShowEmptyRackCard ($tag)",
                c.expectEmptyCard,
                GalleryBottomOverlaySlotContract.shouldShowEmptyRackCard(
                    isMemoriesEmpty = c.isMemoriesEmpty,
                    hasActiveUndoCapsule = c.hasActiveUndoCapsule,
                ),
            )
            assertEquals(
                "resolveStorageGuardBottomPaddingDp ($tag)",
                c.expectStorageBottomDp,
                GalleryBottomOverlaySlotContract.resolveStorageGuardBottomPaddingDp(
                    showEmptyRackCard = c.expectEmptyCard,
                    showUndoCapsule = c.expectUndo,
                ),
                0.0001f,
            )
            val layout = GalleryBottomOverlaySlotContract.resolveLayout(
                isMemoriesEmpty = c.isMemoriesEmpty,
                hasActiveUndoCapsule = c.hasActiveUndoCapsule,
                hasStorageWarning = c.hasStorageWarning,
            )
            assertEquals("showEmptyRackCard ($tag)", c.expectEmptyCard, layout.showEmptyRackCard)
            assertEquals("showUndoCapsule ($tag)", c.expectUndo, layout.showUndoCapsule)
            assertEquals("showStorageGuardCapsule ($tag)", c.expectStorage, layout.showStorageGuardCapsule)
            assertEquals("emptyRackCardBottomPaddingDp ($tag)", 34f, layout.emptyRackCardBottomPaddingDp, 0.0001f)
            assertEquals("undoCapsuleBottomPaddingDp ($tag)", 44f, layout.undoCapsuleBottomPaddingDp, 0.0001f)
            assertEquals("storageGuardBottomPaddingDp ($tag)", c.expectStorageBottomDp, layout.storageGuardBottomPaddingDp, 0.0001f)
            assertFalse(
                "空架索引签与撤销胶囊严禁同时显示 ($tag)",
                layout.showEmptyRackCard && layout.showUndoCapsule,
            )
        }
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun emptyRackWithActiveUndoHidesEmptyCardWithoutGhostingAndRestoresAfterUndoEnds() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val pendingState = mutableStateOf<PendingExhibitDeletion?>(
            PendingExhibitDeletion(
                recordId = "r79-del-last",
                originalIndex = 0,
                photoPath = "/tmp/nonexistent.jpg",
                requestedAtMs = 1000L,
                expiresAtMs = 5500L,
            ),
        )
        var undoClicks = 0

        try {
            composeRule.setContent {
                LifeCameraTheme {
                    MuseumGalleryScreen(
                        memories = emptyList(),
                        currentIndex = 0,
                        onCurrentIndexChange = {},
                        dimAmount = 0f,
                        tactile = tactile,
                        onSelectExhibit = {},
                        onTriggerPullDownCamera = {},
                        onPullDownDragDelta = {},
                        onPullDownDragEnd = {},
                        onTriggerPullUpAlbum = {},
                        onPullUpDragDelta = {},
                        onPullUpDragEnd = {},
                        pendingDeletion = pendingState.value,
                        onUndoPendingDeletion = { undoClicks += 1 },
                        motionPolicy = instantPolicy,
                    )
                }
            }
            composeRule.waitForIdle()

            // 空架 + 撤销态：黑曜石撤销浮标可见，空架索引签严格隐藏（零重影）
            composeRule.onNodeWithText("已移除", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("撤回", useUnmergedTree = true).assertIsDisplayed()
            assertTrue(
                "空架 + 撤销窗口内 POST CARD · NO.00 须静默隐藏以彻底消除重影",
                composeRule.onAllNodesWithText("POST CARD · NO.00", useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isEmpty(),
            )
            assertTrue(
                "空架 + 撤销窗口内「还没有明信片」须静默隐藏",
                composeRule.onAllNodesWithText("还没有明信片", useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isEmpty(),
            )

            composeRule.onNodeWithText("撤回", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            assertEquals("撤回点击回调须保持 100% 正常触发", 1, undoClicks)

            // 撤销窗口结束后，空架索引签无缝复现
            composeRule.runOnUiThread { pendingState.value = null }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("POST CARD · NO.00", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("还没有明信片", useUnmergedTree = true).assertIsDisplayed()
            assertTrue(
                "撤销窗口结束后撤销胶囊应消失",
                composeRule.onAllNodesWithText("已移除", useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isEmpty(),
            )
        } finally {
            tactile.release()
        }
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun emptyRackAndStorageGuardCoexistWithZeroOverlapAndAtLeast12dpGapOn360dp() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val storageMessage = "可用空间不足 200 MB，请清理后再拍"
        var dismissClicks = 0

        try {
            composeRule.setContent {
                LifeCameraTheme {
                    MuseumGalleryScreen(
                        memories = emptyList(),
                        currentIndex = 0,
                        onCurrentIndexChange = {},
                        dimAmount = 0f,
                        tactile = tactile,
                        onSelectExhibit = {},
                        onTriggerPullDownCamera = {},
                        onPullDownDragDelta = {},
                        onPullDownDragEnd = {},
                        onTriggerPullUpAlbum = {},
                        onPullUpDragDelta = {},
                        onPullUpDragEnd = {},
                        storageGuardNotice = storageMessage,
                        onDismissStorageGuardNotice = { dismissClicks += 1 },
                        motionPolicy = instantPolicy,
                    )
                }
            }
            composeRule.waitForIdle()

            val emptyCardNode = composeRule.onNodeWithContentDescription("还没有明信片，轻点打开相机拍摄")
            emptyCardNode.assertIsDisplayed()
            composeRule.onNodeWithText("POST CARD · NO.00", useUnmergedTree = true).assertIsDisplayed()

            val storageNode = composeRule.onNodeWithText(storageMessage, useUnmergedTree = true)
            storageNode.assertIsDisplayed()

            val emptyCardBounds = emptyCardNode.getUnclippedBoundsInRoot()
            // 定位低磁盘预警胶囊整块外框（Text 位于 vertical padding 10.dp 内，取其外层可点击容器或直接校验外框边界）
            val storageTextBounds = storageNode.getUnclippedBoundsInRoot()
            val storageCapsuleBottom = storageTextBounds.bottom + GalleryObsidianCapsuleSpec.STORAGE_VERTICAL_PADDING_DP.dp
            val verticalGapDp = emptyCardBounds.top - storageCapsuleBottom

            assertTrue(
                "空架 + 低磁盘预警并存时，预警胶囊底缘 ($storageCapsuleBottom) 须严格位于空架索引签顶缘 (${emptyCardBounds.top}) 之上且无交集",
                storageCapsuleBottom <= emptyCardBounds.top,
            )
            assertTrue(
                "空架 + 低磁盘预警纵向呼吸间距 ($verticalGapDp) 须 ≥ 12.dp（emptyCard.top=${emptyCardBounds.top}, storageBottom=$storageCapsuleBottom）",
                verticalGapDp >= GalleryBottomOverlaySlotContract.MIN_VERTICAL_BREATHING_GAP_DP.dp,
            )

            storageNode.performClick()
            composeRule.waitForIdle()
            assertEquals("低磁盘预警点击关闭回调须保持正常", 1, dismissClicks)
        } finally {
            tactile.release()
        }
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun undoCapsuleAndStorageGuardCoexistWithZeroOverlapAndAtLeast12dpGapOn360dp() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val storageMessage = "可用空间不足 200 MB，请清理后再拍"

        try {
            composeRule.setContent {
                LifeCameraTheme {
                    MuseumGalleryScreen(
                        memories = emptyList(),
                        currentIndex = 0,
                        onCurrentIndexChange = {},
                        dimAmount = 0f,
                        tactile = tactile,
                        onSelectExhibit = {},
                        onTriggerPullDownCamera = {},
                        onPullDownDragDelta = {},
                        onPullDownDragEnd = {},
                        onTriggerPullUpAlbum = {},
                        onPullUpDragDelta = {},
                        onPullUpDragEnd = {},
                        pendingDeletion = PendingExhibitDeletion(
                            recordId = "r79-del-coexist",
                            originalIndex = 0,
                            photoPath = "/tmp/nonexistent.jpg",
                            requestedAtMs = 1000L,
                            expiresAtMs = 5500L,
                        ),
                        onUndoPendingDeletion = {},
                        storageGuardNotice = storageMessage,
                        onDismissStorageGuardNotice = {},
                        motionPolicy = instantPolicy,
                    )
                }
            }
            composeRule.waitForIdle()

            // 空架索引签在撤销态下必须隐藏
            assertTrue(
                "撤销 + 低磁盘预警并存时 POST CARD · NO.00 须保持隐藏",
                composeRule.onAllNodesWithText("POST CARD · NO.00", useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isEmpty(),
            )

            val undoTextNode = composeRule.onNodeWithText("已移除", useUnmergedTree = true)
            undoTextNode.assertIsDisplayed()
            composeRule.onNodeWithText("撤回", useUnmergedTree = true).assertIsDisplayed()

            val storageTextNode = composeRule.onNodeWithText(storageMessage, useUnmergedTree = true)
            storageTextNode.assertIsDisplayed()

            val undoTextBounds = undoTextNode.getUnclippedBoundsInRoot()
            val undoCapsuleTop = undoTextBounds.top - GalleryObsidianCapsuleSpec.UNDO_VERTICAL_PADDING_DP.dp
            val storageTextBounds = storageTextNode.getUnclippedBoundsInRoot()
            val storageCapsuleBottom = storageTextBounds.bottom + GalleryObsidianCapsuleSpec.STORAGE_VERTICAL_PADDING_DP.dp
            val verticalGapDp = undoCapsuleTop - storageCapsuleBottom

            assertTrue(
                "撤销 + 低磁盘预警并存时，预警胶囊底缘 ($storageCapsuleBottom) 须严格位于撤销胶囊顶缘 ($undoCapsuleTop) 之上且无交集",
                storageCapsuleBottom <= undoCapsuleTop,
            )
            assertTrue(
                "撤销 + 低磁盘预警纵向呼吸间距 ($verticalGapDp) 须 ≥ 12.dp（undoTop=$undoCapsuleTop, storageBottom=$storageCapsuleBottom）",
                verticalGapDp >= GalleryBottomOverlaySlotContract.MIN_VERTICAL_BREATHING_GAP_DP.dp,
            )
        } finally {
            tactile.release()
        }
    }

    @Test
    fun galleryBottomOverlaySlotSourceContractAndEngineeringRedlinesHold() {
        val appRoot = resolveAppRoot()
        val gallerySrc = File(
            appRoot,
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
        ).readText()

        assertTrue(
            "MuseumGalleryScreen.kt 须定义 GalleryBottomOverlaySlotContract 与 GalleryBottomOverlaySlotLayout",
            gallerySrc.contains("internal object GalleryBottomOverlaySlotContract") &&
                gallerySrc.contains("internal data class GalleryBottomOverlaySlotLayout") &&
                gallerySrc.contains("GalleryBottomOverlaySlotContract.resolveLayout("),
        )

        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("MuseumGalleryScreen 严禁新增 Compose 绘制画布", gallerySrc.contains(forbiddenCanvas))
        assertFalse("MuseumGalleryScreen 严禁使用淡入转场", gallerySrc.contains(forbiddenFadeIn))
        assertFalse("MuseumGalleryScreen 严禁使用淡出转场", gallerySrc.contains(forbiddenFadeOut))
        assertFalse("MuseumGalleryScreen 严禁使用交叉淡入淡出", gallerySrc.contains(forbiddenCrossfade))

        val drawableDir = File(appRoot, "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 总包体 (${totalPbrBytes / 1024} KB) 须严格小于 1.5 MB",
            totalPbrBytes in 1L until (1536L * 1024L),
        )
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun captureRound79Screenshots() {
        val captureDirRaw = System.getProperty("captureScreenshotsDir")?.trim().orEmpty()
        assumeTrue("未指定 -DcaptureScreenshotsDir，跳过 Round 79 截图抓拍", captureDirRaw.isNotEmpty())
        val outDir = File(captureDirRaw).apply { mkdirs() }
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val sceneState = mutableIntStateOf(0)
        val pendingDeletion = PendingExhibitDeletion(
            recordId = "r79-del-last",
            originalIndex = 0,
            photoPath = "/tmp/nonexistent.jpg",
            requestedAtMs = 1000L,
            expiresAtMs = 5500L,
        )

        try {
            composeRule.setContent {
                LifeCameraTheme {
                    when (sceneState.intValue) {
                        0 -> {
                            MuseumGalleryScreen(
                                memories = emptyList(),
                                currentIndex = 0,
                                onCurrentIndexChange = {},
                                dimAmount = 0f,
                                tactile = tactile,
                                onSelectExhibit = {},
                                onTriggerPullDownCamera = {},
                                onPullDownDragDelta = {},
                                onPullDownDragEnd = {},
                                onTriggerPullUpAlbum = {},
                                onPullUpDragDelta = {},
                                onPullUpDragEnd = {},
                                pendingDeletion = pendingDeletion,
                                onUndoPendingDeletion = {},
                                motionPolicy = instantPolicy,
                            )
                        }
                        else -> {
                            MuseumGalleryScreen(
                                memories = emptyList(),
                                currentIndex = 0,
                                onCurrentIndexChange = {},
                                dimAmount = 0f,
                                tactile = tactile,
                                onSelectExhibit = {},
                                onTriggerPullDownCamera = {},
                                onPullDownDragDelta = {},
                                onPullDownDragEnd = {},
                                onTriggerPullUpAlbum = {},
                                onPullUpDragDelta = {},
                                onPullUpDragEnd = {},
                                storageGuardNotice = "可用空间不足 200 MB，请清理后再拍",
                                onDismissStorageGuardNotice = {},
                                motionPolicy = instantPolicy,
                            )
                        }
                    }
                }
            }

            // 1: 空架 + 删除撤销态
            captureCropped(outDir, "01_empty_rack_undo_capsule.png", topRatio = 0.68f, bottomRatio = 1.0f)

            // 2: 空架 + 低磁盘预警并存态
            composeRule.runOnUiThread { sceneState.intValue = 1 }
            captureCropped(outDir, "02_empty_rack_storage_guard.png", topRatio = 0.68f, bottomRatio = 1.0f)
        } finally {
            tactile.release()
        }
    }

    private fun captureCropped(outDir: File, fileName: String, topRatio: Float, bottomRatio: Float) {
        composeRule.waitForIdle()
        val androidRule = composeRule as? AndroidComposeTestRule<*, *>
        assertNotNull("应可获取 Activity 根视图", androidRule)
        val decorView = androidRule!!.activity.window.decorView
        val w = decorView.width.coerceAtLeast(1)
        val h = decorView.height.coerceAtLeast(1)
        val full = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        decorView.draw(AndroidCanvas(full))
        val y0 = (h * topRatio).toInt().coerceIn(0, h - 1)
        val y1 = (h * bottomRatio).toInt().coerceIn(y0 + 1, h)
        val crop = Bitmap.createBitmap(full, 0, y0, w, y1 - y0)
        try {
            FileOutputStream(File(outDir, fileName)).use { stream ->
                crop.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            crop.recycle()
            full.recycle()
        }
    }
}
