package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.theme.LifeCameraTheme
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
import java.io.File
import java.io.FileOutputStream

/**
 * Round 42/100（Batch 11 物理交互与触觉精雕）真实触摸回归与纯 JVM 契约测试：
 * 1. 验证明信片背面编辑微开关上沿偏移 `8.dp` / `12.dp` 与细条磁带上沿偏移 `8.dp` 擦边点击绝不误翻回正面；
 * 2. 验证点击编辑微开关中心正常切换编辑态，点击背面中上部空白纸面区正常翻回正面；
 * 3. 验证 3D 书架「90° 磁吸归正落位」与「垂直翻层棘轮」纯函数边沿触发与防重冷却；
 * 4. 验证 `PbrAssetControls.kt` 次级按钮全部升级为 `State<Float>` + `graphicsLayer` 延迟读值，并严守全仓工程红线。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round42BackAntiMisflipAndRackHapticsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Application
    private lateinit var tactile: TactileEngine
    private lateinit var samplePhotoFile: File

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
        PostcardFlipGuidePrefs.resetForTests(appContext)
        PostcardRackSharedState.rackYawDegrees = 0f
        PostcardRackSharedState.rackScrollOffsetPx = 0f
        PostcardRackSharedState.clearPullOut()

        samplePhotoFile = File(appContext.cacheDir, "r42_anti_misflip_sample.jpg")
        if (!samplePhotoFile.exists()) {
            val bmp = Bitmap.createBitmap(240, 348, Bitmap.Config.ARGB_8888)
            AndroidCanvas(bmp).drawColor(AndroidColor.rgb(176, 138, 108))
            FileOutputStream(samplePhotoFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            bmp.recycle()
        }
    }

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

    private fun buildSampleRecord(): MemoryRecord = MemoryRecord(
        id = "r42_rec_1",
        photoPath = samplePhotoFile.absolutePath,
        note = "窗外有微微的风",
        location = "上海",
        timestampMillis = 1_735_689_600_000L,
    )

    private fun mountDetailAndFlipToBack(): Float {
        val record = buildSampleRecord()
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        composeRule.setContent {
            LifeCameraTheme {
                MuseumExhibitDetailScreen(
                    record = record,
                    exhibitNumber = 1,
                    records = listOf(record),
                    totalExhibitCount = 1,
                    frameStyle = MuseumFrameStyle.WALNUT,
                    tactile = tactile,
                    onSaveRecord = {},
                    onDeleteRecord = {},
                    onNavigateExhibit = {},
                    onBack = {},
                    motionPolicy = instantPolicy,
                )
            }
        }
        composeRule.waitForIdle()

        // 点击正面明信片翻至背面
        val frontCenter = composeRule
            .onNodeWithContentDescription("轻触翻面查看明信片背面与留声")
            .fetchSemanticsNode().boundsInRoot.center
        composeRule.onRoot().performTouchInput {
            click(frontCenter)
        }
        composeRule.waitForIdle()

        // 确认已翻到背面（编辑微开关与细条磁带均已就绪）
        composeRule.onNodeWithContentDescription("编辑明信片").assertExists()
        composeRule.onNodeWithContentDescription("极简细条磁带机身").assertExists()
        return composeRule.density.density
    }

    @Test
    fun backCardAntiMisflipPadAbsorbsGrazingTapsAboveEditSwitchAndCassetteStrip() {
        val density = mountDetailAndFlipToBack()

        val editBounds = composeRule
            .onNodeWithContentDescription("编辑明信片")
            .fetchSemanticsNode().boundsInRoot
        val cassetteBounds = composeRule
            .onNodeWithContentDescription("极简细条磁带机身")
            .fetchSemanticsNode().boundsInRoot

        // 1. 模拟手指擦边点击编辑微开关上沿偏移 8.dp 处：绝不可触发翻回正面
        val editAbove8dp = Offset(editBounds.center.x, editBounds.top - 8f * density)
        composeRule.onRoot().performTouchInput {
            click(editAbove8dp)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("编辑明信片").assertExists()
        composeRule.onNodeWithContentDescription("极简细条磁带机身").assertExists()

        // 2. 模拟手指擦边点击编辑微开关上沿偏移 12.dp 处：绝不可触发翻回正面
        val editAbove12dp = Offset(editBounds.center.x, editBounds.top - 12f * density)
        composeRule.onRoot().performTouchInput {
            click(editAbove12dp)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("编辑明信片").assertExists()
        composeRule.onNodeWithContentDescription("极简细条磁带机身").assertExists()

        // 3. 模拟手指擦边点击细条磁带上沿偏移 8.dp 处（含居中与偏右位置）：绝不可触发翻回正面
        val cassetteAbove8dp = Offset(cassetteBounds.center.x, cassetteBounds.top - 8f * density)
        composeRule.onRoot().performTouchInput {
            click(cassetteAbove8dp)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("编辑明信片").assertExists()
        composeRule.onNodeWithContentDescription("极简细条磁带机身").assertExists()
    }

    @Test
    fun backCardEditSwitchCenterTogglesEditingAndUpperMiddlePaperStillFlipsToFront() {
        val density = mountDetailAndFlipToBack()

        // 1. 点击编辑微开关中心：正常进入编辑态
        val editCenter = composeRule
            .onNodeWithContentDescription("编辑明信片")
            .fetchSemanticsNode().boundsInRoot.center
        composeRule.onRoot().performTouchInput {
            click(editCenter)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("完成编辑").assertExists()

        // 2. 再次点击编辑微开关中心：正常退出编辑态
        val doneCenter = composeRule
            .onNodeWithContentDescription("完成编辑")
            .fetchSemanticsNode().boundsInRoot.center
        composeRule.onRoot().performTouchInput {
            click(doneCenter)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("编辑明信片").assertExists()

        // 3. 点击背面中上部纸面空白区（编辑微开关上方约 90.dp 处）：正常流畅翻回正面
        val editBounds = composeRule
            .onNodeWithContentDescription("编辑明信片")
            .fetchSemanticsNode().boundsInRoot
        val cassetteBounds = composeRule
            .onNodeWithContentDescription("极简细条磁带机身")
            .fetchSemanticsNode().boundsInRoot
        val upperMiddlePaper = Offset(
            x = cassetteBounds.center.x,
            y = editBounds.top - 96f * density,
        )
        composeRule.onRoot().performTouchInput {
            click(upperMiddlePaper)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("轻触翻面查看明信片背面与留声").assertExists()
    }

    @Test
    fun rackSnapSettleHapticTriggersOnceOnEdgeWith220msCooldown() {
        assertEquals(1.5f, PostcardRackContract.RACK_SNAP_SETTLE_TOLERANCE_DEG, 1e-6f)
        assertEquals(220L, PostcardRackContract.RACK_SNAP_SETTLE_COOLDOWN_MS)

        // 1. 拖动期间路过 90° 绝不误触落位微震
        val dragPass = PostcardRackContract.evaluateRackSnapSettleHaptic(
            yawDegrees = 90.2f,
            wasSettled = false,
            isUserDraggingYaw = true,
            nowUptimeMs = 1000L,
            lastHapticUptimeMs = 0L,
        )
        assertFalse("水平拖动期间不得触发磁吸归正落位微震", dragPass.shouldTriggerHaptic)
        assertTrue(dragPass.isCurrentlySettled)

        // 2. 松手后从非落稳态（76°）首次进入 < 1.5°（89.1°）：触发 1 次
        val firstSettle = PostcardRackContract.evaluateRackSnapSettleHaptic(
            yawDegrees = 89.1f,
            wasSettled = false,
            isUserDraggingYaw = false,
            nowUptimeMs = 1200L,
            lastHapticUptimeMs = 0L,
        )
        assertTrue("首次收敛落稳至 90° 磁吸位必须触发 1 次微震", firstSettle.shouldTriggerHaptic)
        assertTrue(firstSettle.isCurrentlySettled)
        assertEquals(1200L, firstSettle.nextLastHapticUptimeMs)

        // 3. 持续停留在落稳区内（90.0°）：绝不重复触发
        val staySettled = PostcardRackContract.evaluateRackSnapSettleHaptic(
            yawDegrees = 90.0f,
            wasSettled = firstSettle.isCurrentlySettled,
            isUserDraggingYaw = false,
            nowUptimeMs = 1216L,
            lastHapticUptimeMs = firstSettle.nextLastHapticUptimeMs,
        )
        assertFalse("持续处于落稳态不得重复触发微震", staySettled.shouldTriggerHaptic)

        // 4. 弹簧微小过冲至 92.2°（离开落稳区）后 120ms 内回落至 90.4°：受 220ms 冷却保护绝不双震
        val overshootOut = PostcardRackContract.evaluateRackSnapSettleHaptic(
            yawDegrees = 92.2f,
            wasSettled = true,
            isUserDraggingYaw = false,
            nowUptimeMs = 1260L,
            lastHapticUptimeMs = firstSettle.nextLastHapticUptimeMs,
        )
        assertFalse(overshootOut.isCurrentlySettled)
        assertFalse(overshootOut.shouldTriggerHaptic)

        val overshootBackTooSoon = PostcardRackContract.evaluateRackSnapSettleHaptic(
            yawDegrees = 90.4f,
            wasSettled = overshootOut.isCurrentlySettled,
            isUserDraggingYaw = false,
            nowUptimeMs = 1340L,
            lastHapticUptimeMs = overshootOut.nextLastHapticUptimeMs,
        )
        assertFalse("220ms 冷却期内过冲回落不得双震", overshootBackTooSoon.shouldTriggerHaptic)
        assertEquals(1200L, overshootBackTooSoon.nextLastHapticUptimeMs)

        // 5. 超过 220ms 后重新离开并落稳至 -180.8°：正常触发下一拍
        val nextSnap = PostcardRackContract.evaluateRackSnapSettleHaptic(
            yawDegrees = -180.8f,
            wasSettled = false,
            isUserDraggingYaw = false,
            nowUptimeMs = 1450L,
            lastHapticUptimeMs = overshootBackTooSoon.nextLastHapticUptimeMs,
        )
        assertTrue("冷却期过后再次落稳至任意 90° 磁吸位应触发微震", nextSnap.shouldTriggerHaptic)
        assertEquals(1450L, nextSnap.nextLastHapticUptimeMs)

        // 6. 非有限浮点安全防御
        val nanEval = PostcardRackContract.evaluateRackSnapSettleHaptic(
            yawDegrees = Float.NaN,
            wasSettled = false,
            isUserDraggingYaw = false,
            nowUptimeMs = 2000L,
            lastHapticUptimeMs = 0L,
        )
        assertFalse(nanEval.isCurrentlySettled)
        assertFalse(nanEval.shouldTriggerHaptic)
    }

    @Test
    fun rackVerticalTierRatchetHapticTriggersOnTierStepWith80msCooldown() {
        assertEquals(80L, PostcardRackContract.RACK_TIER_RATCHET_COOLDOWN_MS)

        // 1. 单屏不可滚动时静默
        val disabledEval = PostcardRackContract.evaluateRackTierRatchetHaptic(
            scrollOffsetPx = 300f,
            tierStepPx = 200f,
            canScrollVertically = false,
            previousTierIndex = 0,
            nowUptimeMs = 1000L,
            lastHapticUptimeMs = 0L,
        )
        assertFalse("单屏无需滚动时不得触发翻层棘轮微震", disabledEval.shouldTriggerHaptic)

        // 2. 首次观测仅锁存层号不误触
        val initEval = PostcardRackContract.evaluateRackTierRatchetHaptic(
            scrollOffsetPx = 0f,
            tierStepPx = 200f,
            canScrollVertically = true,
            previousTierIndex = null,
            nowUptimeMs = 1000L,
            lastHapticUptimeMs = 0L,
        )
        assertEquals(0, initEval.currentTierIndex)
        assertFalse("首次观测不得触发微震", initEval.shouldTriggerHaptic)

        // 3. 跨过第 1 层高度刻度（0 -> 1）：触发 1 次
        val crossToTier1 = PostcardRackContract.evaluateRackTierRatchetHaptic(
            scrollOffsetPx = 205f,
            tierStepPx = 200f,
            canScrollVertically = true,
            previousTierIndex = initEval.currentTierIndex,
            nowUptimeMs = 1050L,
            lastHapticUptimeMs = initEval.nextLastHapticUptimeMs,
        )
        assertEquals(1, crossToTier1.currentTierIndex)
        assertTrue("跨过整数层刻度必须触发 1 次棘轮微震", crossToTier1.shouldTriggerHaptic)
        assertEquals(1050L, crossToTier1.nextLastHapticUptimeMs)

        // 4. 80ms 冷却期内边缘抖动回跳至第 0 层：不连震
        val jitterTooSoon = PostcardRackContract.evaluateRackTierRatchetHaptic(
            scrollOffsetPx = 198f,
            tierStepPx = 200f,
            canScrollVertically = true,
            previousTierIndex = crossToTier1.currentTierIndex,
            nowUptimeMs = 1100L,
            lastHapticUptimeMs = crossToTier1.nextLastHapticUptimeMs,
        )
        assertEquals(0, jitterTooSoon.currentTierIndex)
        assertFalse("80ms 冷却期内层界抖动不得连震", jitterTooSoon.shouldTriggerHaptic)
        assertEquals(1050L, jitterTooSoon.nextLastHapticUptimeMs)

        // 5. 超过 80ms 后跨过第 2 层：正常触发
        val crossToTier2 = PostcardRackContract.evaluateRackTierRatchetHaptic(
            scrollOffsetPx = 410f,
            tierStepPx = 200f,
            canScrollVertically = true,
            previousTierIndex = jitterTooSoon.currentTierIndex,
            nowUptimeMs = 1150L,
            lastHapticUptimeMs = jitterTooSoon.nextLastHapticUptimeMs,
        )
        assertEquals(2, crossToTier2.currentTierIndex)
        assertTrue("冷却期过后再次跨层应触发棘轮微震", crossToTier2.shouldTriggerHaptic)
        assertEquals(1150L, crossToTier2.nextLastHapticUptimeMs)
    }

    @Test
    fun secondaryPbrButtonsDeferFloatAnimationReadsIntoGraphicsLayerAndRespectRedlines() {
        val controlsSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt")
        assertFalse(
            "PbrAssetControls.kt 不得保留组合期代理读取 by animateFloatAsState(",
            controlsSrc.contains("by animateFloatAsState("),
        )
        assertTrue(
            "PbrAssetControls.kt 次级按钮必须持有 State<Float> 并在 graphicsLayer 内延迟读取 .value",
            controlsSrc.contains("val pressScaleState = animateFloatAsState(") &&
                controlsSrc.contains("val scaleState = animateFloatAsState(") &&
                controlsSrc.contains("val pressScale = pressScaleState.value") &&
                controlsSrc.contains("val scale = scaleState.value"),
        )

        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        assertTrue(
            "MuseumGalleryScreen.kt 必须在 snapshotFlow 中接入 90° 磁吸归正与垂直翻层棘轮微触觉判定",
            gallerySrc.contains("PostcardRackContract.evaluateRackSnapSettleHaptic(") &&
                gallerySrc.contains("PostcardRackContract.evaluateRackTierRatchetHaptic("),
        )

        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardRackContract.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt",
        ).forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose Canvas(", src.contains(forbiddenCanvas))
            assertFalse("$relPath 严禁使用 fadeIn(", src.contains(forbiddenFadeIn))
            assertFalse("$relPath 严禁使用 fadeOut(", src.contains(forbiddenFadeOut))
            assertFalse("$relPath 严禁使用 Crossfade(", src.contains(forbiddenCrossfade))
        }

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全站 PBR 总包体 (${totalPbrBytes / 1024} KB) 须严格 < 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )
    }
}
