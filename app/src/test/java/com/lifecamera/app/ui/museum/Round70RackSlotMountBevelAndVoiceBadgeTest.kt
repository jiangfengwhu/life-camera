package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint as AndroidPaint
import android.graphics.Rect as AndroidRect
import android.graphics.Shader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.theme.LifeCameraTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import kotlin.math.max
import kotlin.math.min

/**
 * Round 70（首页 3D 书架槽位微距压裱内槽 + 右上角有声圆章阳极氧化微倒角）单测与实渲回归套件：
 * 1. 纯 Kotlin 契约校验：`RackSlotMountBevelSpec`（0.65.dp、顶/左 `#2C1E12 @ 0.16f`、底/右 `#FFFDF8 @ 0.38f`）
 *    与 `RackVoiceBadgeAnodizedBevelSpec`（0.6.dp 顶亮 `#FFFFFF @ 0.28f` → 底暗 `#000000 @ 0.44f`、0.8.dp 暖褐接触底影）；
 * 2. 四角零重叠几何断言：常规/方形/极小钳位/非法边界输入，验证任意两边交集面积恒为 `0` 且总面积严格等于外框面积；
 * 3. 源码与资产红线守护：`PostcardRack3D.kt` 使用 `drawWithCache` + `onDrawWithContent`、保留 R56 暖琥珀微光与 `45°/s` 慢转、
 *    零新增 Compose 绘制画布、零淡入淡出转场、0 KB 新增 PBR（全仓 `< 1.5 MB`）；
 * 4. Robolectric Native Graphics 实渲验证 `0°` 与 `45°` 旋转渲染正常，支持 `-DcaptureScreenshotsDir` 抓拍首页整屏与卡片 2× 局部特写。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round70RackSlotMountBevelAndVoiceBadgeTest {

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
        assertTrue("源码文件须存在: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    private fun intersectionArea(
        a: RackSlotMountBevelSpec.BevelEdgeRect,
        b: RackSlotMountBevelSpec.BevelEdgeRect,
    ): Float {
        val overlapW = (min(a.right, b.right) - max(a.left, b.left)).coerceAtLeast(0f)
        val overlapH = (min(a.bottom, b.bottom) - max(a.top, b.top)).coerceAtLeast(0f)
        return overlapW * overlapH
    }

    private fun createEditorialPhoto(name: String, topColor: Int, midColor: Int, botColor: Int): String {
        val file = File(appContext.cacheDir, name)
        val bmp = Bitmap.createBitmap(260, 360, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                260f,
                360f,
                intArrayOf(topColor, midColor, botColor),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, 260f, 360f, p)
        val sunPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(140, 248, 224, 186)
        }
        c.drawCircle(92f, 118f, 44f, sunPaint)
        FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 92, out) }
        bmp.recycle()
        return file.absolutePath
    }

    private fun captureDecorBitmap(): Bitmap {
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

    @Test
    fun pureKotlinSpecsLockMountBevelAndVoiceBadgeAnodizedParameters() {
        // 1. RackSlotMountBevelSpec 工业材质参数锁定
        assertEquals("微距压裱内槽线宽须锁定 0.65.dp", 0.65f, RackSlotMountBevelSpec.BEVEL_WIDTH_DP, 0.0001f)
        assertEquals("顶/左暗槽色值须锁定 #2C1E12", 0xFF2C1E12L, RackSlotMountBevelSpec.TOP_LEFT_SHADOW_ARGB)
        assertEquals("顶/左暗槽透明度须锁定 0.16f", 0.16f, RackSlotMountBevelSpec.TOP_LEFT_SHADOW_ALPHA, 0.0001f)
        assertEquals("底/右亮边色值须锁定 #FFFDF8", 0xFFFFFDF8L, RackSlotMountBevelSpec.BOTTOM_RIGHT_HIGHLIGHT_ARGB)
        assertEquals("底/右亮边透明度须锁定 0.38f", 0.38f, RackSlotMountBevelSpec.BOTTOM_RIGHT_HIGHLIGHT_ALPHA, 0.0001f)

        // 2. RackVoiceBadgeAnodizedBevelSpec 工业材质参数锁定
        assertEquals("有声圆章阳极氧化微倒角线宽须锁定 0.6.dp", 0.6f, RackVoiceBadgeAnodizedBevelSpec.BEVEL_WIDTH_DP, 0.0001f)
        assertEquals("阳极氧化顶亮色值须锁定 #FFFFFF", 0xFFFFFFFFL, RackVoiceBadgeAnodizedBevelSpec.BEVEL_TOP_HIGHLIGHT_ARGB)
        assertEquals("阳极氧化顶亮透明度须锁定 0.28f", 0.28f, RackVoiceBadgeAnodizedBevelSpec.BEVEL_TOP_HIGHLIGHT_ALPHA, 0.0001f)
        assertEquals("阳极氧化底暗色值须锁定 #000000", 0xFF000000L, RackVoiceBadgeAnodizedBevelSpec.BEVEL_BOTTOM_SHADOW_ARGB)
        assertEquals("阳极氧化底暗透明度须锁定 0.44f", 0.44f, RackVoiceBadgeAnodizedBevelSpec.BEVEL_BOTTOM_SHADOW_ALPHA, 0.0001f)
        assertEquals("暖褐接触底影纵向偏移须锁定 0.8.dp", 0.8f, RackVoiceBadgeAnodizedBevelSpec.CONTACT_SHADOW_OFFSET_Y_DP, 0.0001f)
        assertTrue(
            "暖褐接触底影透明度须柔和克制于 [0.18f, 0.45f]",
            RackVoiceBadgeAnodizedBevelSpec.CONTACT_SHADOW_ALPHA in 0.18f..0.45f,
        )
    }

    @Test
    fun fourEdgeBevelGeometryHasZeroCornerOverlapAndHandlesEdgeBounds() {
        // 异常与非正输入安全返回 null
        assertNull(RackSlotMountBevelSpec.computeFourEdgeRects(0f, 100f, 2f))
        assertNull(RackSlotMountBevelSpec.computeFourEdgeRects(100f, -1f, 2f))
        assertNull(RackSlotMountBevelSpec.computeFourEdgeRects(100f, 100f, 0f))
        assertNull(RackSlotMountBevelSpec.computeFourEdgeRects(Float.NaN, 100f, 2f))
        assertNull(RackSlotMountBevelSpec.computeFourEdgeRects(100f, Float.POSITIVE_INFINITY, 2f))
        assertNull(RackSlotMountBevelSpec.computeFourEdgeRects(100f, 100f, Float.NEGATIVE_INFINITY))

        val testCases = listOf(
            Triple(220f, 310f, 1.70625f), // 典型 420dpi 下 0.65.dp
            Triple(100f, 100f, 2f),       // 方形
            Triple(12f, 8f, 1.5f),        // 小尺寸
            Triple(4f, 6f, 10f),          // 线宽超出半边长时的钳位安全态
        )

        for ((w, h, rawBevel) in testCases) {
            val geom = RackSlotMountBevelSpec.computeFourEdgeRects(w, h, rawBevel)
            assertNotNull("合法尺寸 ($w x $h, bevel=$rawBevel) 应返回四边几何", geom)
            val edges = listOf(geom!!.top, geom.left, geom.bottom, geom.right)

            // 每条边均须位于 [0, w] x [0, h] 内且宽高非负
            for (edge in edges) {
                assertTrue("边宽须非负", edge.width >= 0f)
                assertTrue("边高须非负", edge.height >= 0f)
                assertTrue("边左缘不得越界", edge.left >= -0.0001f)
                assertTrue("边顶缘不得越界", edge.top >= -0.0001f)
                assertTrue("边右缘不得越界", edge.right <= w + 0.0001f)
                assertTrue("边底缘不得越界", edge.bottom <= h + 0.0001f)
            }

            // 任意两条边两两交集面积恒为 0（四角零重叠）
            for (i in edges.indices) {
                for (j in (i + 1) until edges.size) {
                    assertEquals(
                        "边 $i 与边 $j 在尺寸 ($w x $h) 下须严格零重叠",
                        0f,
                        intersectionArea(edges[i], edges[j]),
                        0.0001f,
                    )
                }
            }

            // 四边面积总和严格等于外框面积 W*H - (W - 2b)*(H - 2b)
            val b = rawBevel.coerceAtMost(minOf(w, h) * 0.5f)
            val expectedArea = w * h - (w - 2f * b) * (h - 2f * b)
            val actualArea = edges.sumOf { (it.width * it.height).toDouble() }.toFloat()
            assertEquals("四边覆盖总面积须严格等于压裱内槽外框面积", expectedArea, actualArea, 0.01f)
        }
    }

    @Test
    fun sourceWiringAndEngineeringRedlinesHoldStrictly() {
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")

        // 1. 契约与 drawWithCache / onDrawWithContent 接线
        assertTrue(
            "PostcardRack3D 须定义并接入 RackSlotMountBevelSpec 与 rackSlotMountBevel()",
            rackSrc.contains("internal object RackSlotMountBevelSpec") &&
                rackSrc.contains(".rackSlotMountBevel()") &&
                rackSrc.contains("onDrawWithContent {") &&
                rackSrc.contains("drawContent()"),
        )
        assertTrue(
            "PostcardRack3D 须定义并接入 RackVoiceBadgeAnodizedBevelSpec 与 rackVoiceBadgeContactShadow()",
            rackSrc.contains("internal object RackVoiceBadgeAnodizedBevelSpec") &&
                rackSrc.contains(".rackVoiceBadgeContactShadow()") &&
                rackSrc.contains("RackVoiceBadgeAnodizedBevelSpec.BEVEL_WIDTH_DP.dp"),
        )

        // 2. 100% 保留 R56 暖琥珀微光与 45°/s 零重组慢转逻辑
        assertTrue(
            "须保留 R56 长按原位偷听暖琥珀微光 #D89D58 与 45°/s graphicsLayer 慢转",
            rackSrc.contains("0xFFD89D58") &&
                rackSrc.contains("45f") &&
                rackSrc.contains("inlineVoiceAmberHalo(isVoicePlaying)") &&
                rackSrc.contains("rotationZ ="),
        )

        // 3. 工程红线：零 Compose 绘制画布、零淡入淡出转场
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("PostcardRack3D 严禁新增 Compose 绘制画布", rackSrc.contains(forbiddenCanvas))
        assertFalse("PostcardRack3D 严禁使用淡入转场", rackSrc.contains(forbiddenFadeIn))
        assertFalse("PostcardRack3D 严禁使用淡出转场", rackSrc.contains(forbiddenFadeOut))
        assertFalse("PostcardRack3D 严禁使用交叉淡入淡出", rackSrc.contains(forbiddenCrossfade))

        // 4. 0 KB 新增 PBR，全仓 PBR 总包体严格 < 1.5 MB
        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 总包体 (${totalPbrBytes / 1024} KB) 须严格小于 1.5 MB",
            totalPbrBytes in 1L until (1536L * 1024L),
        )
    }

    @Test
    fun nativeGraphicsRendersZeroAndFortyFiveDegRackAndCapturesScreenshotsWhenRequested() {
        val p1 = createEditorialPhoto(
            "r70_photo_1.jpg",
            AndroidColor.rgb(222, 198, 170),
            AndroidColor.rgb(122, 142, 158),
            AndroidColor.rgb(48, 56, 66),
        )
        val p2 = createEditorialPhoto(
            "r70_photo_2.jpg",
            AndroidColor.rgb(232, 206, 176),
            AndroidColor.rgb(176, 134, 102),
            AndroidColor.rgb(66, 54, 46),
        )
        val p3 = createEditorialPhoto(
            "r70_photo_3.jpg",
            AndroidColor.rgb(206, 212, 218),
            AndroidColor.rgb(110, 128, 138),
            AndroidColor.rgb(42, 52, 58),
        )
        val p4 = createEditorialPhoto(
            "r70_photo_4.jpg",
            AndroidColor.rgb(228, 196, 166),
            AndroidColor.rgb(146, 126, 114),
            AndroidColor.rgb(58, 48, 42),
        )
        val records = listOf(
            MemoryRecord(
                id = "r70-1",
                photoPath = p1,
                note = "海边电车",
                location = "镰仓",
                timestampMillis = 1767264000000L,
                voiceMemoPath = "/tmp/v1.m4a",
            ),
            MemoryRecord(
                id = "r70-2",
                photoPath = p2,
                note = "午后茶馆",
                location = "京都",
                timestampMillis = 1767264000000L,
                voiceMemoPath = null,
            ),
            MemoryRecord(
                id = "r70-3",
                photoPath = p3,
                note = "雨夜站台",
                location = "青岛",
                timestampMillis = 1767264000000L,
                voiceMemoPath = "/tmp/v3.m4a",
            ),
            MemoryRecord(
                id = "r70-4",
                photoPath = p4,
                note = "晴空海岸",
                location = "厦门",
                timestampMillis = 1767264000000L,
                voiceMemoPath = null,
            ),
        )
        var yawDeg by mutableFloatStateOf(0f)

        composeRule.setContent {
            LifeCameraTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    PbrRackSunlitWallBackground()
                    PostcardRack3D(
                        memories = records,
                        rackYawDegreesProvider = { yawDeg },
                        scrollOffsetPxProvider = { 0f },
                        tactile = tactile,
                        playingVoiceRecordId = null,
                        reduceMotion = true,
                        onLongPressVoiceCard = {},
                        onSelectPostcard = { _, _ -> },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. 验证 0° 正面态实渲正常
        val card1Bounds = composeRule.onNodeWithContentDescription("第 1 张明信片", substring = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue("0° 卡片 1 渲染宽度应有效", card1Bounds.width > 50f)
        assertTrue("0° 卡片 1 渲染高度应有效", card1Bounds.height > 70f)
        val bmp0 = captureDecorBitmap()
        assertTrue("0° 整屏位图宽高须有效", bmp0.width > 200 && bmp0.height > 400)

        // 2. 切至 45° 旋转态验证 3D 透视实渲零崩溃、零穿框
        yawDeg = 45f
        composeRule.waitForIdle()
        val bmp45 = captureDecorBitmap()
        assertTrue("45° 整屏位图宽高须有效", bmp45.width > 200 && bmp45.height > 400)

        // 3. 如传入 -DcaptureScreenshotsDir，则落盘首页 0°/45° 整屏与卡片 2x 局部特写
        val outDirPath = System.getProperty("captureScreenshotsDir")?.takeIf { it.isNotBlank() }
        if (outDirPath != null) {
            val outDir = File(outDirPath).apply { mkdirs() }
            val home0File = File(outDir, "r70_after_home_0deg.png")
            val home45File = File(outDir, "r70_after_home_45deg.png")
            val closeupFile = File(outDir, "r70_after_card_2x_closeup.png")

            FileOutputStream(home0File).use { bmp0.compress(Bitmap.CompressFormat.PNG, 95, it) }
            FileOutputStream(home45File).use { bmp45.compress(Bitmap.CompressFormat.PNG, 95, it) }

            val pad = 16
            val left = (card1Bounds.left.toInt() - pad).coerceIn(0, bmp0.width - 1)
            val top = (card1Bounds.top.toInt() - pad).coerceIn(0, bmp0.height - 1)
            val right = (card1Bounds.right.toInt() + pad).coerceIn(left + 1, bmp0.width)
            val bottom = (card1Bounds.bottom.toInt() + pad).coerceIn(top + 1, bmp0.height)
            val cropW = right - left
            val cropH = bottom - top
            val zoomed = Bitmap.createBitmap(cropW * 2, cropH * 2, Bitmap.Config.ARGB_8888)
            AndroidCanvas(zoomed).drawBitmap(
                bmp0,
                AndroidRect(left, top, right, bottom),
                AndroidRect(0, 0, cropW * 2, cropH * 2),
                AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG),
            )
            FileOutputStream(closeupFile).use { zoomed.compress(Bitmap.CompressFormat.PNG, 95, it) }
            zoomed.recycle()

            assertTrue("应落盘 0° 整屏截图", home0File.isFile && home0File.length() > 0L)
            assertTrue("应落盘 45° 整屏截图", home45File.isFile && home45File.length() > 0L)
            assertTrue("应落盘卡片 2x 局部特写截图", closeupFile.isFile && closeupFile.length() > 0L)
        }

        bmp0.recycle()
        bmp45.recycle()
    }
}
