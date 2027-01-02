package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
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
import org.junit.Assert.assertNotNull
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
import kotlin.math.abs

/**
 * 首页 3D 书架轻点明信片进入详情页的真实 Compose UI / Robolectric 交互回归测试：
 * - 覆盖单张入架 + 底部「轻点明信片，翻到背面写信留声」微引导显示期间轻点 0 号槽位；
 * - 覆盖手指按压抖动（< touchSlop）、底缘按压上浮稳定性、±15°/+25° 微偏转角、多张满架槽位精准命中；
 * - 覆盖真实首页 -> 明信片详情页端到端打开断言；
 * - 覆盖左右大幅拖拽仍正常旋转书架且绝不误触打开详情页。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class BookshelfTapToOpenDetailTest {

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

        samplePhotoFile = File(appContext.cacheDir, "tap_test_sample.jpg")
        if (!samplePhotoFile.exists()) {
            val bmp = Bitmap.createBitmap(240, 348, Bitmap.Config.ARGB_8888)
            AndroidCanvas(bmp).drawColor(AndroidColor.rgb(180, 140, 110))
            FileOutputStream(samplePhotoFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            bmp.recycle()
        }
    }

    private fun buildMemories(count: Int): List<MemoryRecord> =
        (1..count).map { idx ->
            MemoryRecord(
                id = "rec_$idx",
                photoPath = samplePhotoFile.absolutePath,
                note = "",
                location = "",
                timestampMillis = 1_735_689_600_000L + idx * 1000L,
            )
        }

    @Test
    fun tapSinglePostcardAtZeroYawWithFlipGuideVisibleOpensDetailExactlyOnce() {
        val memories = buildMemories(1)
        val selectedList = mutableListOf<MemoryRecord>()

        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = memories,
                    currentIndex = 0,
                    onCurrentIndexChange = {},
                    dimAmount = 0f,
                    tactile = tactile,
                    onSelectExhibit = { selectedList.add(it) },
                    onTriggerPullDownCamera = {},
                    onPullDownDragDelta = {},
                    onPullDownDragEnd = {},
                    onTriggerPullUpAlbum = {},
                    onPullUpDragDelta = {},
                    onPullUpDragEnd = {},
                )
            }
        }
        composeRule.waitForIdle()

        // 确认底部微引导正在显示
        composeRule.onNodeWithText("轻点明信片，翻到背面写信留声").assertExists()

        // 真实模拟屏幕坐标轻点左上 0 号明信片中心
        val cardCenter = composeRule.onNodeWithContentDescription("第 1 张明信片")
            .fetchSemanticsNode().boundsInRoot.center
        composeRule.onRoot().performTouchInput {
            click(cardCenter)
        }
        composeRule.waitForIdle()

        assertEquals("0° 正面轻点唯一明信片中心必须精准触发一次 onSelectExhibit", 1, selectedList.size)
        assertEquals("rec_1", selectedList.first().id)
    }

    @Test
    fun tapSinglePostcardWithSlightFingerJitterBelowTouchSlopOpensDetail() {
        val memories = buildMemories(1)
        val selectedList = mutableListOf<MemoryRecord>()

        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = memories,
                    currentIndex = 0,
                    onCurrentIndexChange = {},
                    dimAmount = 0f,
                    tactile = tactile,
                    onSelectExhibit = { selectedList.add(it) },
                    onTriggerPullDownCamera = {},
                    onPullDownDragDelta = {},
                    onPullDownDragEnd = {},
                    onTriggerPullUpAlbum = {},
                    onPullUpDragDelta = {},
                    onPullUpDragEnd = {},
                )
            }
        }
        composeRule.waitForIdle()

        val cardCenter = composeRule.onNodeWithContentDescription("第 1 张明信片")
            .fetchSemanticsNode().boundsInRoot.center
        composeRule.onRoot().performTouchInput {
            down(cardCenter)
            advanceEventTime(60L)
            moveBy(Offset(5f, 6f))
            advanceEventTime(60L)
            moveBy(Offset(-3f, -4f))
            advanceEventTime(40L)
            up()
        }
        composeRule.waitForIdle()

        assertEquals("手指轻微抖动 (< touchSlop) 轻点必须精准触发一次 onSelectExhibit", 1, selectedList.size)
        assertEquals("rec_1", selectedList.first().id)
    }

    @Test
    fun tapNearCardBottomEdgeHeld150msRemainsAnchoredDespitePressLift() {
        val memories = buildMemories(1)
        val selectedList = mutableListOf<MemoryRecord>()

        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = memories,
                    currentIndex = 0,
                    onCurrentIndexChange = {},
                    dimAmount = 0f,
                    tactile = tactile,
                    onSelectExhibit = { selectedList.add(it) },
                    onTriggerPullDownCamera = {},
                    onPullDownDragDelta = {},
                    onPullDownDragEnd = {},
                    onTriggerPullUpAlbum = {},
                    onPullUpDragDelta = {},
                    onPullUpDragEnd = {},
                )
            }
        }
        composeRule.waitForIdle()

        val cardBounds = composeRule.onNodeWithContentDescription("第 1 张明信片")
            .fetchSemanticsNode().boundsInRoot
        // 点击卡片靠近底边 4px 处并按住 150ms（即使视觉卡片上浮 -6dp，锚定热区也不偏移取消点击）
        val nearBottomEdge = Offset(cardBounds.center.x, cardBounds.bottom - 4f)
        composeRule.onRoot().performTouchInput {
            down(nearBottomEdge)
            advanceEventTime(150L)
            up()
        }
        composeRule.waitForIdle()

        assertEquals("卡片底缘按住 150ms 触发上浮动画后抬手仍必须精准打开详情页", 1, selectedList.size)
        assertEquals("rec_1", selectedList.first().id)
    }

    @Test
    fun tapPostcardAtPlus15DegOpensDetail() {
        assertTapAtYawAngleOpensFirstCard(15f)
    }

    @Test
    fun tapPostcardAtMinus15DegOpensDetail() {
        assertTapAtYawAngleOpensFirstCard(-15f)
    }

    @Test
    fun tapPostcardAtPlus25DegOpensDetail() {
        assertTapAtYawAngleOpensFirstCard(25f)
    }

    private fun assertTapAtYawAngleOpensFirstCard(yawDegrees: Float) {
        PostcardRackSharedState.rackYawDegrees = yawDegrees
        val memories = buildMemories(6)
        var selected: MemoryRecord? = null

        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = memories,
                    currentIndex = 0,
                    onCurrentIndexChange = {},
                    dimAmount = 0f,
                    tactile = tactile,
                    onSelectExhibit = { selected = it },
                    onTriggerPullDownCamera = {},
                    onPullDownDragDelta = {},
                    onPullDownDragEnd = {},
                    onTriggerPullUpAlbum = {},
                    onPullUpDragDelta = {},
                    onPullUpDragEnd = {},
                    motionPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f),
                )
            }
        }
        composeRule.waitForIdle()

        val cardCenter = composeRule.onNodeWithContentDescription("第 1 张明信片")
            .fetchSemanticsNode().boundsInRoot.center
        composeRule.onRoot().performTouchInput {
            click(cardCenter)
        }
        composeRule.waitForIdle()

        assertNotNull("偏转角 ${yawDegrees}° 下轻点明信片必须触发 onSelectExhibit", selected)
        assertEquals("rec_1", selected?.id)
    }

    @Test
    fun tapDifferentSlotsInFullFrontFaceOpensCorrespondingRecords() {
        val memories = buildMemories(6)
        val clickedIds = mutableListOf<String>()

        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = memories,
                    currentIndex = 0,
                    onCurrentIndexChange = {},
                    dimAmount = 0f,
                    tactile = tactile,
                    onSelectExhibit = { clickedIds.add(it.id) },
                    onTriggerPullDownCamera = {},
                    onPullDownDragDelta = {},
                    onPullDownDragEnd = {},
                    onTriggerPullUpAlbum = {},
                    onPullUpDragDelta = {},
                    onPullUpDragEnd = {},
                )
            }
        }
        composeRule.waitForIdle()

        val targetSlots = listOf(1, 2, 3, 6)
        for (oneBasedSlot in targetSlots) {
            val center = composeRule.onNodeWithContentDescription("第 $oneBasedSlot 张明信片")
                .fetchSemanticsNode().boundsInRoot.center
            composeRule.onRoot().performTouchInput {
                click(center)
            }
            composeRule.waitForIdle()
        }

        assertEquals(listOf("rec_1", "rec_2", "rec_3", "rec_6"), clickedIds)
    }

    @Test
    fun tapSinglePostcardTransitionsFromGalleryToDetailScreen() {
        val memories = buildMemories(1)
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)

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

        composeRule.onNodeWithText("轻点明信片，翻到背面写信留声").assertExists()
        val cardCenter = composeRule.onNodeWithContentDescription("第 1 张明信片")
            .fetchSemanticsNode().boundsInRoot.center
        composeRule.onRoot().performTouchInput {
            click(cardCenter)
        }
        composeRule.waitForIdle()

        // 断言已真实切换进入明信片详情页（存在详情页专属翻面交互语义节点）
        composeRule.onNodeWithContentDescription("轻触翻面查看明信片背面与留声").assertExists()
    }

    @Test
    fun horizontalDragRotatesRackWithoutTriggeringCardClick() {
        val memories = buildMemories(6)
        var selected: MemoryRecord? = null

        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = memories,
                    currentIndex = 0,
                    onCurrentIndexChange = {},
                    dimAmount = 0f,
                    tactile = tactile,
                    onSelectExhibit = { selected = it },
                    onTriggerPullDownCamera = {},
                    onPullDownDragDelta = {},
                    onPullDownDragEnd = {},
                    onTriggerPullUpAlbum = {},
                    onPullUpDragDelta = {},
                    onPullUpDragEnd = {},
                )
            }
        }
        composeRule.waitForIdle()

        val initialYaw = PostcardRackSharedState.rackYawDegrees
        composeRule.onRoot().performTouchInput {
            swipeLeft(
                startX = centerX + 180f,
                endX = centerX - 180f,
                durationMillis = 200L,
            )
        }
        composeRule.waitForIdle()

        assertNull("大幅横向拖拽旋转书架不应误触打开详情页", selected)
        assertTrue(
            "横向拖拽后书架偏航角应发生变化 (initial=$initialYaw, after=${PostcardRackSharedState.rackYawDegrees})",
            abs(PostcardRackSharedState.rackYawDegrees - initialYaw) > 10f,
        )
    }
}
