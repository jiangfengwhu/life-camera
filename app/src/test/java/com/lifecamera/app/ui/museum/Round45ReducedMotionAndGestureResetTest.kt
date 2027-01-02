package com.lifecamera.app.ui.museum

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.accessibility.MotionAdaptationTier
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.theme.LifeCameraTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/**
 * Round 45/100（Batch 12 动效与触觉物理满分收官）纯 JVM + Robolectric 自动化回归测试：
 * 1. 验证 `ReducedMotionAdaptationSpec.resolveMotionPolicy(...)` 在 `0f`、`0.5f`、`1.0f` 及非法负值/NaN/Infinity 下的精确策略与安全夹紧；
 * 2. 验证在系统「移除动画」（`animatorDurationScale = 0f` -> `useInstantDeckSnap == true`）下：
 *    - 首页 3D 书架轻点已入架明信片可瞬时打开详情页且不卡死；
 *    - 详情页正面点击瞬时翻至背面（`编辑明信片` / `极简细条磁带机身` 立即就绪），再次点击背面中上部纸面瞬时翻回正面，且不丢失翻面触觉调用链路；
 *    - 详情页像素针瀑布显影与回架契约在降动效模式下可干净收敛，无死锁或未收敛残留；
 * 3. 源码契约断言确认 `MuseumGalleryScreen.kt` 在 `awaitFirstDown` 起点已复位 `rackHapticState.isUserDraggingYaw = false`，
 *    且全仓保持零新增 Compose 绘制画布、零渐变切换、PBR 总包体 `< 1.5 MB`。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round45ReducedMotionAndGestureResetTest {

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

        samplePhotoFile = File(appContext.cacheDir, "r45_reduced_motion_sample.jpg")
        if (!samplePhotoFile.exists()) {
            val bmp = Bitmap.createBitmap(240, 348, Bitmap.Config.ARGB_8888)
            AndroidCanvas(bmp).drawColor(AndroidColor.rgb(172, 136, 106))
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

    private fun buildSampleRecord(id: String = "r45_rec_1"): MemoryRecord = MemoryRecord(
        id = id,
        photoPath = samplePhotoFile.absolutePath,
        note = "傍晚的光落在邮戳边角",
        location = "杭州",
        timestampMillis = 1_735_689_600_000L,
    )

    @Test
    fun resolveMotionPolicyEnablesInstantDeckSnapAtZeroAndClampsBoundaryScales() {
        // 1. 系统「移除动画」0f：精准启用瞬时落位并关闭陀螺仪视差与呼吸微动
        val zeroPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        assertEquals(MotionAdaptationTier.REDUCED_INSTANT, zeroPolicy.tier)
        assertEquals(0f, zeroPolicy.effectiveDurationScale, 1e-6f)
        assertTrue(zeroPolicy.isReducedMotion)
        assertTrue(zeroPolicy.useInstantDeckSnap)
        assertTrue(zeroPolicy.useInstantCameraMorph)
        assertTrue(zeroPolicy.useInstantPixelDevelop)
        assertTrue(zeroPolicy.useInstantDrawerSnap)
        assertFalse(zeroPolicy.enableGyroParallax)
        assertFalse(zeroPolicy.enableAmbientBreathing)
        assertFalse(zeroPolicy.allowFadeTransitions)
        assertEquals(0, ReducedMotionAdaptationSpec.resolveDevelopDurationMs(1650, zeroPolicy))

        // 阈值边界 0.05f 同样进入降动效即时收敛模式
        val thresholdPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(
            ReducedMotionAdaptationSpec.REDUCED_MOTION_THRESHOLD,
        )
        assertEquals(MotionAdaptationTier.REDUCED_INSTANT, thresholdPolicy.tier)
        assertTrue(thresholdPolicy.useInstantDeckSnap)
        assertTrue(thresholdPolicy.isReducedMotion)

        // 2. 0.5f：温和缩放态，不强制瞬时跳变，但仍严格禁止淡入淡出
        val halfPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0.5f)
        assertEquals(MotionAdaptationTier.GENTLE_SCALED, halfPolicy.tier)
        assertEquals(0.5f, halfPolicy.effectiveDurationScale, 1e-6f)
        assertFalse(halfPolicy.isReducedMotion)
        assertFalse(halfPolicy.useInstantDeckSnap)
        assertFalse(halfPolicy.useInstantPixelDevelop)
        assertTrue(halfPolicy.enableGyroParallax)
        assertTrue(halfPolicy.enableAmbientBreathing)
        assertFalse(halfPolicy.allowFadeTransitions)
        assertEquals(825, ReducedMotionAdaptationSpec.resolveDevelopDurationMs(1650, halfPolicy))

        // 3. 1.0f：完整物理弹簧态
        val fullPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(1.0f)
        assertEquals(MotionAdaptationTier.FULL_PHYSICS, fullPolicy.tier)
        assertEquals(1.0f, fullPolicy.effectiveDurationScale, 1e-6f)
        assertFalse(fullPolicy.isReducedMotion)
        assertFalse(fullPolicy.useInstantDeckSnap)
        assertFalse(fullPolicy.useInstantPixelDevelop)
        assertTrue(fullPolicy.enableGyroParallax)
        assertTrue(fullPolicy.enableAmbientBreathing)
        assertFalse(fullPolicy.allowFadeTransitions)
        assertEquals(1650, ReducedMotionAdaptationSpec.resolveDevelopDurationMs(1650, fullPolicy))

        // 4. 非法负值安全夹紧至 0f（触发降动效零晕动保护）
        for (negativeScale in listOf(-0.01f, -1f, -100f)) {
            assertEquals(0f, ReducedMotionAdaptationSpec.sanitizeDurationScale(negativeScale), 1e-6f)
            val negPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(negativeScale)
            assertEquals(MotionAdaptationTier.REDUCED_INSTANT, negPolicy.tier)
            assertTrue("负值 $negativeScale 必须安全夹紧至 useInstantDeckSnap=true", negPolicy.useInstantDeckSnap)
            assertTrue(negPolicy.isReducedMotion)
            assertFalse(negPolicy.allowFadeTransitions)
        }

        // 5. NaN / ±Infinity 安全回退至 1.0f 默认物理态
        for (nonFinite in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertEquals(
                ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE,
                ReducedMotionAdaptationSpec.sanitizeDurationScale(nonFinite),
                1e-6f,
            )
            val fallbackPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(nonFinite)
            assertEquals(MotionAdaptationTier.FULL_PHYSICS, fallbackPolicy.tier)
            assertFalse(fallbackPolicy.useInstantDeckSnap)
            assertFalse(fallbackPolicy.allowFadeTransitions)
        }

        // 6. 超大倍率夹紧至 MAX_DURATION_SCALE (10.0f)
        assertEquals(
            ReducedMotionAdaptationSpec.MAX_DURATION_SCALE,
            ReducedMotionAdaptationSpec.sanitizeDurationScale(42f),
            1e-6f,
        )
        val clampedHighPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(42f)
        assertEquals(MotionAdaptationTier.FULL_PHYSICS, clampedHighPolicy.tier)
        assertEquals(10.0f, clampedHighPolicy.effectiveDurationScale, 1e-6f)
        assertFalse(clampedHighPolicy.useInstantDeckSnap)
    }

    @Test
    fun bookshelfTapOpensDetailInstantlyWithoutHangUnderReducedMotion() {
        val memories = listOf(buildSampleRecord("r45_card_1"), buildSampleRecord("r45_card_2"))
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        assertTrue(instantPolicy.useInstantDeckSnap)

        composeRule.setContent {
            LifeCameraTheme {
                var activeRecord by remember { mutableStateOf<MemoryRecord?>(null) }
                if (activeRecord == null) {
                    MuseumGalleryScreen(
                        memories = memories,
                        currentIndex = 0,
                        onCurrentIndexChange = {},
                        dimAmount = 0f,
                        tactile = tactile,
                        onSelectExhibit = { activeRecord = it },
                        onTriggerPullDownCamera = {},
                        onPullDownDragDelta = {},
                        onPullDownDragEnd = {},
                        onTriggerPullUpAlbum = {},
                        onPullUpDragDelta = {},
                        onPullUpDragEnd = {},
                        motionPolicy = instantPolicy,
                    )
                } else {
                    MuseumExhibitDetailScreen(
                        record = activeRecord!!,
                        exhibitNumber = 1,
                        records = memories,
                        totalExhibitCount = memories.size,
                        frameStyle = MuseumFrameStyle.WALNUT,
                        tactile = tactile,
                        onSaveRecord = {},
                        onDeleteRecord = {},
                        onNavigateExhibit = {},
                        onBack = { activeRecord = null },
                        motionPolicy = instantPolicy,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val cardCenter = composeRule
            .onNodeWithContentDescription("第 1 张明信片", substring = true)
            .fetchSemanticsNode().boundsInRoot.center
        composeRule.onRoot().performTouchInput {
            click(cardCenter)
        }
        composeRule.waitForIdle()

        // 瞬时打开详情页且正面翻面节点与放回按钮立即可交互
        composeRule.onNodeWithContentDescription("轻触翻面查看明信片背面与留声").assertExists()
        composeRule.onNodeWithText("放回架上").assertExists()
    }

    @Test
    fun detailFrontAndBackInstantFlipPreservesTactileFeedbackChainUnderReducedMotion() {
        val record = buildSampleRecord("r45_flip_1")
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val vibrator = (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        val shadowVibrator = Shadows.shadowOf(vibrator)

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

        // 1. 推进系统时钟避开初始化余波，清除历史震动记录后点击正面瞬时翻至背面
        ShadowSystemClock.advanceBy(Duration.ofMillis(300L))
        vibrator.cancel()
        val frontCenter = composeRule
            .onNodeWithContentDescription("轻触翻面查看明信片背面与留声")
            .fetchSemanticsNode().boundsInRoot.center
        composeRule.onRoot().performTouchInput {
            click(frontCenter)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("编辑明信片").assertExists()
        composeRule.onNodeWithContentDescription("极简细条磁带机身").assertExists()
        assertTrue(
            "降动效模式下正面翻至背面必须保留翻面触觉反馈调用链路",
            shadowVibrator.isVibrating || shadowVibrator.effectId == VibrationEffect.EFFECT_CLICK,
        )

        // 2. 清除上一次震动状态并推进节流窗口，点击背面中上部空白纸面瞬时翻回正面
        val density = composeRule.density.density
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

        ShadowSystemClock.advanceBy(Duration.ofMillis(300L))
        vibrator.cancel()
        composeRule.onRoot().performTouchInput {
            click(upperMiddlePaper)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("轻触翻面查看明信片背面与留声").assertExists()
        assertTrue(
            "降动效模式下背面翻回正面必须保留翻面触觉反馈调用链路",
            shadowVibrator.isVibrating || shadowVibrator.effectId == VibrationEffect.EFFECT_CLICK,
        )
    }

    @Test
    fun detailAutoDevelopAndPutBackConvergesCleanlyWithoutDeadlockUnderReducedMotion() {
        val record = buildSampleRecord("r45_develop_1")
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        PostcardRackSharedState.rackYawDegrees = 14f
        PostcardRackSharedState.capturePullOut(record.id, null)

        var autoBackCallbacks = 0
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
                    onBack = { autoBackCallbacks += 1 },
                    autoDevelopAndPutBack = true,
                    motionPolicy = instantPolicy,
                )
            }
        }
        composeRule.waitForIdle()

        // 降动效模式下残余偏角瞬时归正至最近 90° 整数面，且显影立即收敛至成片态不卡死
        assertEquals(0f, PostcardRackSharedState.rackYawDegrees, 0.05f)
        composeRule.onNodeWithContentDescription("轻触翻面查看明信片背面与留声").assertExists()

        // 推进 600ms 赏片停顿后自动触发回架并干净回调 onBack，无死锁、无抽卡占位残留
        composeRule.mainClock.advanceTimeBy(750L)
        composeRule.waitForIdle()

        assertEquals("降动效模式下自动显影回架必须干净收敛并回调一次 onBack", 1, autoBackCallbacks)
        assertNull("回架完成后 PostcardRackSharedState.pulledOutRecordId 必须清零", PostcardRackSharedState.pulledOutRecordId)
    }

    @Test
    fun detailManualPutBackFromFlippedBackFaceConvergesCleanlyUnderReducedMotion() {
        val record = buildSampleRecord("r45_putback_1")
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        PostcardRackSharedState.capturePullOut(record.id, null)

        var manualBackCallbacks = 0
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
                    onBack = { manualBackCallbacks += 1 },
                    motionPolicy = instantPolicy,
                )
            }
        }
        composeRule.waitForIdle()

        // 先翻到背面，再点击「放回架上」验证降动效下翻正+入槽瞬时收敛且不卡死
        val frontCenter = composeRule
            .onNodeWithContentDescription("轻触翻面查看明信片背面与留声")
            .fetchSemanticsNode().boundsInRoot.center
        composeRule.onRoot().performTouchInput {
            click(frontCenter)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("编辑明信片").assertExists()

        composeRule.onNodeWithText("放回架上").performClick()
        composeRule.waitForIdle()

        assertEquals("降动效模式下手动点击放回架上必须干净收敛并回调一次 onBack", 1, manualBackCallbacks)
        assertNull("手动回架完成后 PostcardRackSharedState.pulledOutRecordId 必须清零", PostcardRackSharedState.pulledOutRecordId)
    }

    @Test
    fun sourceContractConfirmsGestureYawResetAtAwaitFirstDownAndRepositoryRedlines() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        val awaitFirstDownIdx = gallerySrc.indexOf("val down = awaitFirstDown(")
        val touchZoneIdx = gallerySrc.indexOf("val touchZone = PostcardRackGestureContract.resolveTouchZone(")
        assertTrue("MuseumGalleryScreen.kt 必须包含 awaitFirstDown 手势起点", awaitFirstDownIdx >= 0)
        assertTrue("MuseumGalleryScreen.kt 必须包含 touchZone 判定", touchZoneIdx > awaitFirstDownIdx)

        val gestureEntryBlock = gallerySrc.substring(awaitFirstDownIdx, touchZoneIdx)
        assertTrue(
            "awaitFirstDown 起点必须复位 slotClickHandledInCurrentGesture = false",
            gestureEntryBlock.contains("slotClickHandledInCurrentGesture = false"),
        )
        assertTrue(
            "awaitFirstDown 起点必须同步复位 rackHapticState.isUserDraggingYaw = false 以封死多指异常中断残留",
            gestureEntryBlock.contains("rackHapticState.isUserDraggingYaw = false"),
        )

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "MuseumExhibitDetailScreen.kt 正反面翻面必须保留 PAPER_FLIP + HapticCue.CLICK 触觉调用链路",
            detailSrc.contains("onTapToFlip = {") &&
                detailSrc.contains("onFlipToFront = {") &&
                detailSrc.contains("tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)"),
        )

        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardRackContract.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt",
        ).forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose 绘制画布", src.contains(forbiddenCanvas))
            assertFalse("$relPath 严禁使用淡入切换", src.contains(forbiddenFadeIn))
            assertFalse("$relPath 严禁使用淡出切换", src.contains(forbiddenFadeOut))
            assertFalse("$relPath 严禁使用交叉淡变", src.contains(forbiddenCrossfade))
        }

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 总包体 (${totalPbrBytes / 1024} KB) 须严格 < 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )
    }
}
