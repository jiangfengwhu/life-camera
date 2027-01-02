package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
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
import org.junit.Assert.assertNotEquals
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
import kotlin.random.Random

/**
 * Round 52（长按左上角拉丝金属状态铭牌盲抽一张旧回忆）纯 JVM + Robolectric 回归测试：
 * 1. 验证 `pickWeightedSerendipityRecord` 在 `records.size < 2` 时返回 `null`；
 * 2. 验证 `lastPickedId` 避重生效，不会连续两次抽中同一张旧回忆；
 * 3. 验证加权规则（基础 1、含语音 +3、含故事 +2、兼有最高 6）的确定性边界与统计分布；
 * 4. 验证左上角状态铭牌在 `< 2` 张时不注册长按语义，`>= 2` 张时注册 `"随机重温一张旧回忆"` 长按语义、
 *    长按触发详情页展开且连续避重、短按切面不受影响；
 * 5. 验证源码接入 `combinedClickable(onLongClick = ...)`、`HapticCue.CONFIRM`、无障碍长按语义与工程红线。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round52SerendipityMemoryDrawTest {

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
        SerendipityDrawState.resetForTests()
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
            AndroidCanvas(bmp).drawColor(AndroidColor.rgb(188, 154, 124))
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
        location = "镰仓",
        timestampMillis = 1767264000000L,
        voiceMemoPath = voiceMemoPath,
    )

    private fun fixedTicketRandom(ticket: Int): Random = object : Random() {
        override fun nextBits(bitCount: Int): Int = ticket
        override fun nextInt(until: Int): Int = ticket.coerceIn(0, (until - 1).coerceAtLeast(0))
    }

    @Test
    fun returnsNullWhenFewerThanTwoRecords() {
        assertNull("空列表应返回 null", pickWeightedSerendipityRecord(emptyList()))
        assertNull(
            "仅 1 张明信片时应返回 null 以避免误触盲抽",
            pickWeightedSerendipityRecord(listOf(sampleRecord(id = "only-1", note = "晚风"))),
        )
    }

    @Test
    fun avoidsRepeatingLastPickedRecord() {
        val recA = sampleRecord(id = "rec-a", note = "海边落日", voiceMemoPath = "/tmp/a.m4a")
        val recB = sampleRecord(id = "rec-b")
        val twoRecords = listOf(recA, recB)

        val pickedAfterA = pickWeightedSerendipityRecord(
            records = twoRecords,
            lastPickedId = recA.id,
            random = Random(42),
        )
        assertEquals("仅有 2 张且刚抽中 A 时必须避重抽中 B", recB.id, pickedAfterA?.id)

        val pickedAfterB = pickWeightedSerendipityRecord(
            records = twoRecords,
            lastPickedId = recB.id,
            random = Random(42),
        )
        assertEquals("仅有 2 张且刚抽中 B 时必须避重抽中 A", recA.id, pickedAfterB?.id)

        val multiRecords = listOf(
            sampleRecord(id = "m1"),
            sampleRecord(id = "m2", note = "街角咖啡"),
            sampleRecord(id = "m3", voiceMemoPath = "/tmp/m3.m4a"),
            sampleRecord(id = "m4", note = "雨后晴空", voiceMemoPath = "/tmp/m4.m4a"),
        )
        val seeded = Random(2026)
        var prevId: String? = null
        repeat(40) { step ->
            val next = pickWeightedSerendipityRecord(multiRecords, lastPickedId = prevId, random = seeded)
            assertNotNull("第 $step 次抽取不应返回 null", next)
            if (prevId != null) {
                assertNotEquals("第 $step 次抽取不应与上一次重复", prevId, next!!.id)
            }
            prevId = next!!.id
        }
    }

    @Test
    fun weightedDistributionFavorsVoiceAndStoryDeterministicallyAndStatistically() {
        val plain = sampleRecord(id = "plain", note = "   ", voiceMemoPath = "  ")
        val storyOnly = sampleRecord(id = "story", note = "下过雨的石板路")
        val voiceOnly = sampleRecord(id = "voice", voiceMemoPath = "/tmp/v.m4a")
        val both = sampleRecord(id = "both", note = "电车经过的声音", voiceMemoPath = "/tmp/b.m4a")
        val records = listOf(plain, storyOnly, voiceOnly, both)
        // 权重分别为 1、3、4、6，总权重 14：
        // [0] -> plain, [1..3] -> storyOnly, [4..7] -> voiceOnly, [8..13] -> both
        assertEquals("ticket=0 应命中纯照片(权重1)", plain.id, pickWeightedSerendipityRecord(records, null, fixedTicketRandom(0))?.id)
        for (ticket in 1..3) {
            assertEquals("ticket=$ticket 应命中仅故事(权重3)", storyOnly.id, pickWeightedSerendipityRecord(records, null, fixedTicketRandom(ticket))?.id)
        }
        for (ticket in 4..7) {
            assertEquals("ticket=$ticket 应命中仅语音(权重4)", voiceOnly.id, pickWeightedSerendipityRecord(records, null, fixedTicketRandom(ticket))?.id)
        }
        for (ticket in 8..13) {
            assertEquals("ticket=$ticket 应命中兼有留声与故事(权重6)", both.id, pickWeightedSerendipityRecord(records, null, fixedTicketRandom(ticket))?.id)
        }

        // 统计分布验证：14000 次采样下，both > voiceOnly > storyOnly > plain，且 both 显著高于 plain（理论 6x）
        val counts = mutableMapOf(
            plain.id to 0,
            storyOnly.id to 0,
            voiceOnly.id to 0,
            both.id to 0,
        )
        val rng = Random(777)
        repeat(14_000) {
            val hit = pickWeightedSerendipityRecord(records, lastPickedId = null, random = rng)!!
            counts[hit.id] = counts.getValue(hit.id) + 1
        }
        assertTrue(
            "兼有留声与故事(${counts[both.id]}) 须显著高于仅语音(${counts[voiceOnly.id]}) > 仅故事(${counts[storyOnly.id]}) > 纯照片(${counts[plain.id]})",
            counts.getValue(both.id) > counts.getValue(voiceOnly.id) &&
                counts.getValue(voiceOnly.id) > counts.getValue(storyOnly.id) &&
                counts.getValue(storyOnly.id) > counts.getValue(plain.id),
        )
        assertTrue(
            "兼有留声与故事抽中次数(${counts[both.id]}) 应至少为纯照片(${counts[plain.id]}) 的 4.5 倍",
            counts.getValue(both.id) >= counts.getValue(plain.id) * 4.5,
        )
    }

    @Test
    fun statusPlaqueRegistersLongClickOnlyWhenAtLeastTwoMemoriesAndDrawsWithoutRepeat() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val photoPath = createSamplePhotoFile("r52_sample.jpg")
        val singleRecord = listOf(sampleRecord(id = "single-1", note = "孤张", photoPath = photoPath))

        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = singleRecord,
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
                    motionPolicy = instantPolicy,
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("轻触旋转至下一面", substring = true)
            .assert(
                SemanticsMatcher("records.size < 2 时不应注册长按语义") { node ->
                    SemanticsActions.OnLongClick !in node.config
                },
            )
    }

    @Test
    fun longPressStatusPlaqueOpensDrawnMemoryAndShortClickStillRotatesRack() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val photoPath1 = createSamplePhotoFile("r52_multi_1.jpg")
        val photoPath2 = createSamplePhotoFile("r52_multi_2.jpg")
        val records = listOf(
            sampleRecord(id = "pair-1", note = "微风", voiceMemoPath = "/tmp/p1.m4a", photoPath = photoPath1),
            sampleRecord(id = "pair-2", note = "海浪", photoPath = photoPath2),
        )
        val selectedIds = mutableListOf<String>()
        var currentIndexUpdates = 0

        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = records,
                    currentIndex = 0,
                    onCurrentIndexChange = { currentIndexUpdates += 1 },
                    dimAmount = 0f,
                    tactile = tactile,
                    onSelectExhibit = { selectedIds.add(it.id) },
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

        val capsuleNode = composeRule.onNodeWithContentDescription("轻触旋转至下一面", substring = true)
        capsuleNode.assert(
            SemanticsMatcher("records.size >= 2 时须注册长按语义与正确标签") { node ->
                node.config.getOrNull(SemanticsActions.OnLongClick)?.label == "随机重温一张旧回忆"
            },
        )

        // 连续两次长按盲抽：均应直接展开详情页且两次结果互不相同
        capsuleNode.performTouchInput { longClick() }
        composeRule.waitForIdle()
        capsuleNode.performTouchInput { longClick() }
        composeRule.waitForIdle()

        assertEquals("连续两次长按应触发两次详情页重温", 2, selectedIds.size)
        assertNotEquals("连续两次长按盲抽不应抽中同一张明信片", selectedIds[0], selectedIds[1])
        assertEquals("应记住最后一次抽中的 ID", selectedIds[1], SerendipityDrawState.lastSerendipityRecordId)

        // 短按铭牌仍正常顺时针旋转切面（不会误触盲抽）
        val beforeShortClickDraws = selectedIds.size
        val beforeShortClickUpdates = currentIndexUpdates
        capsuleNode.performClick()
        composeRule.waitForIdle()
        assertEquals("短按状态铭牌不应误触盲抽", beforeShortClickDraws, selectedIds.size)
        assertTrue("短按状态铭牌应继续触发书架切面更新", currentIndexUpdates > beforeShortClickUpdates)
    }

    @Test
    fun sourceWiringAndEngineeringRedlinesHold() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")

        assertTrue(
            "MuseumGalleryScreen 须定义纯 Kotlin 契约 pickWeightedSerendipityRecord",
            gallerySrc.contains("internal fun pickWeightedSerendipityRecord("),
        )
        assertTrue(
            "PostcardRackEditorialHeader 须接入 combinedClickable 并透传 onLongClick 与 onLongClickLabel",
            gallerySrc.contains(".combinedClickable(") &&
                gallerySrc.contains("onLongClick = onStatusCapsuleLongClick") &&
                gallerySrc.contains("onLongClickLabel ="),
        )
        assertTrue(
            "长按盲抽须接入机械音 + HapticCue.CONFIRM 触觉确认与无障碍长按文案",
            gallerySrc.contains("HapticCue.CONFIRM") &&
                gallerySrc.contains("\"随机重温一张旧回忆\""),
        )

        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("MuseumGalleryScreen 严禁新增 Compose 绘制画布", gallerySrc.contains(forbiddenCanvas))
        assertFalse("MuseumGalleryScreen 严禁使用淡入转场", gallerySrc.contains(forbiddenFadeIn))
        assertFalse("MuseumGalleryScreen 严禁使用淡出转场", gallerySrc.contains(forbiddenFadeOut))
        assertFalse("MuseumGalleryScreen 严禁使用交叉淡入淡出", gallerySrc.contains(forbiddenCrossfade))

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
}
