package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.Rect as AndroidRect
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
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
import org.junit.Assert.assertNull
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
 * Round 56（3D 书架「长按有声明信片 · 原位偷听」）纯 JVM + Robolectric 回归测试：
 * 1. 无语音卡片（`null` / 空串 / 空白）不触发原位试听、不注册长按语义；
 * 2. 长按同一张有声明信片在播放/停止间切换；
 * 3. 长按另一张有声明信片无缝切换播放目标；
 * 4. 滑架/抽卡/切相机/相册/播完/出错/离场自动收声契约与 `45°/s`（降动效固定 `0°`）微章旋转数学；
 * 5. Compose 无障碍长按语义（`"原位试听明信片留声"` / `"停止原位试听"`）、短按抽卡与 3D 拖转不受影响；
 * 6. 源码接线与工程红线（零 `Canvas(`、零淡入淡出、PBR 资产 `< 1.5 MB`）全绿。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round56RackInlineVoicePreviewTest {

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
        PostcardFlipGuidePrefs.resetForTests(appContext)
        PostcardRackSharedState.rackYawDegrees = 0f
        PostcardRackSharedState.rackScrollOffsetPx = 0f
        PostcardRackSharedState.clearPullOut()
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

    private fun createSamplePhotoFile(name: String): String {
        val photoFile = File(appContext.cacheDir, name)
        if (!photoFile.exists()) {
            val bmp = Bitmap.createBitmap(160, 224, Bitmap.Config.ARGB_8888)
            AndroidCanvas(bmp).drawColor(AndroidColor.rgb(184, 152, 122))
            FileOutputStream(photoFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            bmp.recycle()
        }
        return photoFile.absolutePath
    }

    private fun sampleRecord(
        id: String,
        note: String = "",
        voiceMemoPath: String? = null,
        photoPath: String = "/tmp/$id.jpg",
    ): MemoryRecord = MemoryRecord(
        id = id,
        photoPath = photoPath,
        note = note,
        location = "京都",
        timestampMillis = 1767264000000L,
        voiceMemoPath = voiceMemoPath,
    )

    @Test
    fun silentCardsAreIgnoredAndLongPressTogglesOrSwitchesVoiceTarget() {
        val silentNull = sampleRecord(id = "s1", voiceMemoPath = null)
        val silentBlank = sampleRecord(id = "s2", voiceMemoPath = "   ")
        val voiceA = sampleRecord(id = "vA", voiceMemoPath = "/tmp/voice_a.m4a")
        val voiceB = sampleRecord(id = "vB", voiceMemoPath = "/tmp/voice_b.m4a")

        // 无语音卡片不触发原位试听
        assertEquals(RackInlineVoiceActionKind.IGNORE, resolveRackLongPressVoiceAction(null, null).kind)
        assertEquals(RackInlineVoiceActionKind.IGNORE, resolveRackLongPressVoiceAction(null, silentNull).kind)
        assertEquals(RackInlineVoiceActionKind.IGNORE, resolveRackLongPressVoiceAction(null, silentBlank).kind)
        assertEquals(RackInlineVoiceActionKind.IGNORE, resolveRackLongPressVoiceAction(voiceA.id, silentBlank).kind)

        // 空闲态长按有声卡 A -> 开始播放 A
        var state = RackInlineVoicePreviewState.IDLE
        val startA = resolveRackLongPressVoiceAction(state.playingRecordId, voiceA)
        assertEquals(RackInlineVoiceActionKind.START_OR_SWITCH, startA.kind)
        assertEquals(voiceA.id, startA.targetRecordId)
        assertEquals("/tmp/voice_a.m4a", startA.voiceMemoPath)
        state = state.onPlaybackStarted(startA.targetRecordId!!)
        assertTrue(state.isPlaying)
        assertTrue(state.isPlayingRecord(voiceA.id))
        assertFalse(state.isPlayingRecord(voiceB.id))

        // 正在播放 A 时长按另一张有声卡 B -> 无缝切至 B
        val switchToB = resolveRackLongPressVoiceAction(state.playingRecordId, voiceB)
        assertEquals(RackInlineVoiceActionKind.START_OR_SWITCH, switchToB.kind)
        assertEquals(voiceB.id, switchToB.targetRecordId)
        assertEquals("/tmp/voice_b.m4a", switchToB.voiceMemoPath)
        state = state.onPlaybackStarted(switchToB.targetRecordId!!)
        assertTrue(state.isPlayingRecord(voiceB.id))
        assertFalse(state.isPlayingRecord(voiceA.id))

        // 正在播放 B 时再次长按同一张卡 B -> 切换为停止
        val stopB = resolveRackLongPressVoiceAction(state.playingRecordId, voiceB)
        assertEquals(RackInlineVoiceActionKind.STOP, stopB.kind)
        assertEquals(voiceB.id, stopB.targetRecordId)
        state = state.onStopped(RackInlineVoiceStopReason.USER_TOGGLE_STOP)
        assertFalse(state.isPlaying)
        assertNull(state.playingRecordId)
    }

    @Test
    fun autoStopContractCoversDragDetailCameraAlbumAndLifecycleEvents() {
        // 所有自动收声原因均应确定性清空 playingRecordId
        for (reason in RackInlineVoiceStopReason.entries) {
            val active = RackInlineVoicePreviewState.IDLE.onPlaybackStarted("voice-rec-1")
            val stopped = active.onStopped(reason)
            assertFalse("原因 $reason 须清空播放态", stopped.isPlaying)
            assertNull("原因 $reason 须将 playingRecordId 归零", stopped.playingRecordId)
        }

        // 外部相机/相册/暗幕进入判断
        assertFalse(shouldAutoStopRackInlineVoice())
        assertFalse(shouldAutoStopRackInlineVoice(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NaN))
        assertTrue("打开相机揭示进度 > 1% 须自动收声", shouldAutoStopRackInlineVoice(cameraRevealProgress = 0.05f))
        assertTrue("展开相册抽屉进度 > 1% 须自动收声", shouldAutoStopRackInlineVoice(albumDrawerFraction = 0.12f))
        assertTrue("下拉位移 > 4px 须自动收声", shouldAutoStopRackInlineVoice(pullDownOffsetYPx = 12f))
        assertTrue("暗幕透明度 > 1% 须自动收声", shouldAutoStopRackInlineVoice(dimAmount = 0.15f))
    }

    @Test
    fun inlineVoiceVinylSpinMathRunsAt45DegPerSecAndFreezesInReducedMotion() {
        assertEquals(0f, PostcardRack3DMetrics.computeInlineVoiceVinylRotationDeg(0f, reduceMotion = false), 0.001f)
        assertEquals(45f, PostcardRack3DMetrics.computeInlineVoiceVinylRotationDeg(1f, reduceMotion = false), 0.001f)
        assertEquals(90f, PostcardRack3DMetrics.computeInlineVoiceVinylRotationDeg(2f, reduceMotion = false), 0.001f)
        assertEquals(0f, PostcardRack3DMetrics.computeInlineVoiceVinylRotationDeg(8f, reduceMotion = false), 0.001f)
        assertEquals(45f, PostcardRack3DMetrics.computeInlineVoiceVinylRotationDeg(9f, reduceMotion = false), 0.001f)

        // 降动效态保持静态暖琥珀微光，旋转角恒为 0°
        assertEquals(0f, PostcardRack3DMetrics.computeInlineVoiceVinylRotationDeg(3.5f, reduceMotion = true), 0.001f)
        assertEquals(0f, PostcardRack3DMetrics.computeInlineVoiceVinylRotationDeg(-2f, reduceMotion = false), 0.001f)
        assertEquals(0f, PostcardRack3DMetrics.computeInlineVoiceVinylRotationDeg(Float.NaN, reduceMotion = false), 0.001f)
    }

    @Test
    fun postcardRackLongPressSemanticsAndToggleWorkOnlyForVoiceCards() {
        val photo1 = createSamplePhotoFile("r56_voice_1.jpg")
        val photo2 = createSamplePhotoFile("r56_silent_2.jpg")
        val photo3 = createSamplePhotoFile("r56_voice_3.jpg")
        val voiceCard1 = sampleRecord(id = "v1", note = "海边电车", voiceMemoPath = "/tmp/v1.m4a", photoPath = photo1)
        val silentCard = sampleRecord(id = "s2", note = "静谧午后", voiceMemoPath = null, photoPath = photo2)
        val voiceCard2 = sampleRecord(id = "v3", note = "雨夜钢琴", voiceMemoPath = "/tmp/v3.m4a", photoPath = photo3)
        val records = listOf(voiceCard1, silentCard, voiceCard2)

        var playingId by mutableStateOf<String?>(null)
        val longPressedIds = mutableListOf<String>()
        val selectedIds = mutableListOf<String>()

        composeRule.setContent {
            LifeCameraTheme {
                PostcardRack3D(
                    memories = records,
                    rackYawDegreesProvider = { 0f },
                    scrollOffsetPxProvider = { 0f },
                    tactile = tactile,
                    playingVoiceRecordId = playingId,
                    reduceMotion = true,
                    onLongPressVoiceCard = { rec ->
                        longPressedIds.add(rec.id)
                        val action = resolveRackLongPressVoiceAction(playingId, rec)
                        playingId = when (action.kind) {
                            RackInlineVoiceActionKind.START_OR_SWITCH -> action.targetRecordId
                            RackInlineVoiceActionKind.STOP -> null
                            RackInlineVoiceActionKind.IGNORE -> playingId
                        }
                    },
                    onSelectPostcard = { rec, _ ->
                        selectedIds.add(rec.id)
                    },
                )
            }
        }
        composeRule.waitForIdle()

        val voiceNode1 = composeRule.onNodeWithContentDescription("第 1 张明信片", substring = true)
        val silentNode = composeRule.onNodeWithContentDescription("第 2 张明信片", substring = true)
        val voiceNode2 = composeRule.onNodeWithContentDescription("第 3 张明信片", substring = true)

        // 无语音卡片严禁注册长按语义，且长按不触发原位回调
        silentNode.assert(
            SemanticsMatcher("无语音明信片不应注册 OnLongClick 语义") { node ->
                SemanticsActions.OnLongClick !in node.config
            },
        )
        silentNode.performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertTrue("长按无语音卡片不应触发 onLongPressVoiceCard", longPressedIds.isEmpty())
        selectedIds.clear()

        // 有声明信片 1：空闲态长按语义为“原位试听明信片留声”
        voiceNode1.assert(
            SemanticsMatcher("有声明信片空闲态须注册原位试听语义") { node ->
                node.config.getOrNull(SemanticsActions.OnLongClick)?.label == "原位试听明信片留声"
            },
        )

        // 长按有声明信片 1 -> 切入原位播放态，且不误触短按抽卡
        voiceNode1.performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertEquals(listOf(voiceCard1.id), longPressedIds)
        assertEquals(voiceCard1.id, playingId)
        assertTrue("长按原位试听不应误触抽卡详情页", selectedIds.isEmpty())
        voiceNode1.assert(
            SemanticsMatcher("正在原位试听的明信片长按语义须切为停止原位试听") { node ->
                node.config.getOrNull(SemanticsActions.OnLongClick)?.label == "停止原位试听"
            },
        )

        // 长按另一张有声明信片 3 -> 无缝切换播放目标至 v3
        voiceNode2.performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertEquals(voiceCard2.id, playingId)
        voiceNode1.assert(
            SemanticsMatcher("被切走的原卡片语义应恢复为原位试听明信片留声") { node ->
                node.config.getOrNull(SemanticsActions.OnLongClick)?.label == "原位试听明信片留声"
            },
        )
        voiceNode2.assert(
            SemanticsMatcher("新切换的有声卡语义须为停止原位试听") { node ->
                node.config.getOrNull(SemanticsActions.OnLongClick)?.label == "停止原位试听"
            },
        )

        // 再次长按 v3 -> 停止原位试听
        voiceNode2.performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertNull("再次长按同一张卡须停止原位试听", playingId)

        // 短按有声卡与无声卡仍正常抽卡进入详情页
        voiceNode1.performClick()
        silentNode.performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(voiceCard1.id, silentCard.id), selectedIds)
    }

    @Test
    fun galleryScreenLongPressDoesNotOpenDetailAndSwipeRotationStillWorks() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val photo1 = createSamplePhotoFile("r56_gallery_1.jpg")
        val photo2 = createSamplePhotoFile("r56_gallery_2.jpg")
        val records = listOf(
            sampleRecord(id = "g-voice", note = "晚风", voiceMemoPath = "/tmp/g_voice.m4a", photoPath = photo1),
            sampleRecord(id = "g-plain", note = "晴空", voiceMemoPath = null, photoPath = photo2),
        )
        val openedIds = mutableListOf<String>()

        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = records,
                    currentIndex = 0,
                    onCurrentIndexChange = {},
                    dimAmount = 0f,
                    tactile = tactile,
                    onSelectExhibit = { openedIds.add(it.id) },
                    onTriggerPullDownCamera = {},
                    onPullDownDragDelta = {},
                    onPullDownDragEnd = {},
                    onTriggerPullUpAlbum = {},
                    onPullUpDragDelta = {},
                    onPullUpDragEnd = {},
                    motionPolicy = instantPolicy,
                )
            }
        }
        composeRule.waitForIdle()

        // 首页长按有声卡绝不误触兜底轻点打开详情页
        composeRule.onNodeWithContentDescription("第 1 张明信片", substring = true)
            .performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertTrue("首页长按有声明信片不应误开详情页", openedIds.isEmpty())

        // 左右大幅拖转 3D 书架不受影响，且不误开详情页
        composeRule.onRoot().performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertTrue("横向拖转 3D 书架不应误开详情页", openedIds.isEmpty())

        // 复位偏航角后短按卡片仍正常打开详情页
        PostcardRackSharedState.rackYawDegrees = 0f
        composeRule.onNodeWithContentDescription("第 1 张明信片", substring = true)
            .performClick()
        composeRule.waitForIdle()
        assertEquals("短按有声明信片仍须正常打开详情页", listOf("g-voice"), openedIds)
    }

    @Test
    fun sourceWiringAndEngineeringRedlinesHold() {
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")

        // PostcardRack3D 接线与视觉/触觉/零重组红线
        assertTrue(
            "PostcardRack3D 须扩展向后兼容参数 playingVoiceRecordId 与 onLongPressVoiceCard",
            rackSrc.contains("playingVoiceRecordId: String? = null") &&
                rackSrc.contains("onLongPressVoiceCard: ((MemoryRecord) -> Unit)? = null"),
        )
        assertTrue(
            "长按有声明信片须触发 MechanicalSound.VELVET_LATCH @ 0.50f + HapticCue.CLICK",
            rackSrc.contains("MechanicalSound.VELVET_LATCH") &&
                rackSrc.contains("HapticCue.CLICK") &&
                rackSrc.contains("0.50f"),
        )
        assertTrue(
            "播放态黑胶微章须使用暖琥珀 #D89D58 与 graphicsLayer rotationZ 45°/s 匀速慢转",
            rackSrc.contains("0xFFD89D58") &&
                rackSrc.contains("45f") &&
                rackSrc.contains("rotationZ =") &&
                rackSrc.contains("\"原位试听明信片留声\"") &&
                rackSrc.contains("\"停止原位试听\""),
        )

        // MuseumGalleryScreen 生命周期与自动收声接线
        assertTrue(
            "MuseumGalleryScreen 须复用 CassetteAudioController 并接入 DisposableEffect 与 LifecycleEventObserver",
            gallerySrc.contains("CassetteAudioController(context)") &&
                gallerySrc.contains("DisposableEffect(") &&
                gallerySrc.contains("LifecycleEventObserver") &&
                gallerySrc.contains("resolveRackLongPressVoiceAction(") &&
                gallerySrc.contains("shouldAutoStopRackInlineVoice("),
        )

        // 工程红线：零 Canvas(、零淡入淡出、PBR 资产 < 1.5 MB
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        listOf("PostcardRack3D.kt" to rackSrc, "MuseumGalleryScreen.kt" to gallerySrc).forEach { (name, src) ->
            assertFalse("$name 严禁新增 Compose Canvas(", src.contains(forbiddenCanvas))
            assertFalse("$name 严禁使用 fadeIn(", src.contains(forbiddenFadeIn))
            assertFalse("$name 严禁使用 fadeOut(", src.contains(forbiddenFadeOut))
            assertFalse("$name 严禁使用 Crossfade(", src.contains(forbiddenCrossfade))
        }

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 资产总体积 (${totalPbrBytes / 1024} KB) 须严格小于 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )
    }

    @Test
    fun captureStaticVsInlineVoicePlayingComparisonWhenRequested() {
        val outDirPath = System.getProperty("captureScreenshotsDir")?.takeIf { it.isNotBlank() } ?: return
        val outDir = File(outDirPath).apply { mkdirs() }
        val photo1 = createSamplePhotoFile("r56_cmp_1.jpg")
        val photo2 = createSamplePhotoFile("r56_cmp_2.jpg")
        fun captureDecorBitmap(): Bitmap {
            val androidRule = composeRule as? AndroidComposeTestRule<*, *>
            return if (androidRule != null) {
                val decorView = androidRule.activity.window.decorView
                val dw = decorView.width.coerceAtLeast(1)
                val dh = decorView.height.coerceAtLeast(1)
                Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888).also { bmp ->
                    decorView.draw(AndroidCanvas(bmp))
                }
            } else {
                composeRule.onRoot().captureToImage().asAndroidBitmap()
            }
        }

        // 用深暖胶片色调示例照凸显右上角黑胶微章静态态 vs 暖琥珀微光态对比
        val darkPhotoFile = File(appContext.cacheDir, "r56_cmp_dark_1.jpg").apply {
            val bmp = Bitmap.createBitmap(240, 340, Bitmap.Config.ARGB_8888)
            val c = AndroidCanvas(bmp)
            c.drawColor(AndroidColor.rgb(52, 62, 74))
            val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.rgb(176, 128, 86)
            }
            c.drawCircle(90f, 230f, 75f, p)
            FileOutputStream(this).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 90, out) }
            bmp.recycle()
        }
        val records = listOf(
            sampleRecord(id = "cmp-v1", note = "海边电车", voiceMemoPath = "/tmp/cmp_v1.m4a", photoPath = darkPhotoFile.absolutePath),
            sampleRecord(id = "cmp-s2", note = "晴空", voiceMemoPath = null, photoPath = photo2),
        )
        var playingId by mutableStateOf<String?>(null)

        composeRule.setContent {
            LifeCameraTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    PbrRackSunlitWallBackground()
                    PostcardRack3D(
                        memories = records,
                        rackYawDegreesProvider = { 0f },
                        scrollOffsetPxProvider = { 0f },
                        tactile = tactile,
                        playingVoiceRecordId = playingId,
                        reduceMotion = true,
                        onLongPressVoiceCard = {},
                        onSelectPostcard = { _, _ -> },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val card1Bounds = composeRule.onNodeWithContentDescription("第 1 张明信片", substring = true)
            .fetchSemanticsNode().boundsInRoot
        val beforeBmp = captureDecorBitmap()

        playingId = "cmp-v1"
        composeRule.waitForIdle()
        val afterBmp = captureDecorBitmap()

        val w = beforeBmp.width
        val h = beforeBmp.height
        val gap = 24
        val headerH = 72
        val zoomBoxH = 260
        val combined = Bitmap.createBitmap(w * 2 + gap, h + headerH + zoomBoxH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(combined)
        canvas.drawColor(AndroidColor.rgb(244, 236, 224))
        val textPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(36, 28, 22)
            textSize = 32f
            textAlign = AndroidPaint.Align.CENTER
        }
        canvas.drawText("BEFORE: Static Vinyl Badge", w / 2f, 48f, textPaint)
        canvas.drawText("AFTER: Inline Voice Preview (#D89D58)", w + gap + w / 2f, 48f, textPaint)
        canvas.drawBitmap(beforeBmp, 0f, headerH.toFloat(), null)
        canvas.drawBitmap(afterBmp, (w + gap).toFloat(), headerH.toFloat(), null)

        // 底部附卡片 1 右上角黑胶微章 4x 局部放大对比
        val cropSize = 96
        val cropRight = (card1Bounds.right.toInt() + 8).coerceIn(cropSize, w)
        val cropTop = (card1Bounds.top.toInt() - 8).coerceIn(0, (h - cropSize).coerceAtLeast(0))
        val srcRect = AndroidRect(cropRight - cropSize, cropTop, cropRight, cropTop + cropSize)
        val dstSize = 200
        val zoomTop = headerH + h + 36
        val leftDst = AndroidRect((w - dstSize) / 2, zoomTop, (w + dstSize) / 2, zoomTop + dstSize)
        val rightDst = AndroidRect(w + gap + (w - dstSize) / 2, zoomTop, w + gap + (w + dstSize) / 2, zoomTop + dstSize)
        canvas.drawText("4x Zoom: Static Badge", w / 2f, (zoomTop - 10).toFloat(), textPaint.apply { textSize = 24f })
        canvas.drawText("4x Zoom: Warm Amber Glow (#D89D58)", w + gap + w / 2f, (zoomTop - 10).toFloat(), textPaint)
        canvas.drawBitmap(beforeBmp, srcRect, leftDst, null)
        canvas.drawBitmap(afterBmp, srcRect, rightDst, null)

        val outFile = File(outDir, "r56_rack_inline_voice_preview_compare.png")
        FileOutputStream(outFile).use { fos ->
            combined.compress(Bitmap.CompressFormat.PNG, 95, fos)
        }
        combined.recycle()
        beforeBmp.recycle()
        afterBmp.recycle()
        assertTrue("Comparison PNG should exist", outFile.isFile && outFile.length() > 0L)
    }
}
