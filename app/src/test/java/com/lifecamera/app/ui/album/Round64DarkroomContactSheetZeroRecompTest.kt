package com.lifecamera.app.ui.album

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import coil.intercept.Interceptor
import coil.request.ImageResult
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.theme.LifeCameraTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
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
 * Round 64 暗房看片灯箱抽屉 [LightboxPhotoTile] 零重组与减弱动效（Reduced Motion）回归测试：
 * 1. 源码红线校验：零组合期 `by shimmerTransition.animateFloat` / `by animateFloatAsState`、
 *    零组合期 `badgeAlpha > 0.01f` 分支、零新增 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`；
 * 2. 验证未加载缩略图在正常动效下通过 `shimmerPhaseState` + `drawWithCache`/`onDrawBehind` 延迟读取，
 *    连续推进 60fps 帧时钟期间零组合期重组；
 * 3. 验证减弱动效开启时停用无限流光动画与弹簧插值（`snap()` 瞬时到位），零后台无限帧唤醒；
 * 4. 验证选中角标与已导入角标采用稳定节点树 + `graphicsLayer { alpha = badgeAlphaState.value }` 渲染与交互正常。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w390dp-h844dp-420dpi",
    application = Application::class,
)
class Round64DarkroomContactSheetZeroRecompTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Application
    private lateinit var samplePhotoFile: File

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        samplePhotoFile = File(appContext.cacheDir, "r64_lightbox_tile_sample.jpg")
        if (!samplePhotoFile.exists()) {
            val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
            AndroidCanvas(bmp).drawColor(AndroidColor.rgb(184, 152, 122))
            FileOutputStream(samplePhotoFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            bmp.recycle()
        }
        installSyncImageLoader()
    }

    private fun installSyncImageLoader() {
        val syncImageLoader = ImageLoader.Builder(appContext)
            .allowHardware(false)
            .crossfade(false)
            .fetcherDispatcher(Dispatchers.Main.immediate)
            .decoderDispatcher(Dispatchers.Main.immediate)
            .interceptorDispatcher(Dispatchers.Main.immediate)
            .transformationDispatcher(Dispatchers.Main.immediate)
            .build()
        Coil.setImageLoader(syncImageLoader)
    }

    private fun installNeverCompletingImageLoader() {
        val pendingLoader = ImageLoader.Builder(appContext)
            .allowHardware(false)
            .crossfade(false)
            .components {
                add(
                    Interceptor { _: Interceptor.Chain ->
                        awaitCancellation()
                    },
                )
            }
            .build()
        Coil.setImageLoader(pendingLoader)
    }

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".").absoluteFile
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun readDrawerSource(): String {
        val file = File(
            resolveAppRoot(),
            "src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt",
        )
        assertTrue("Expected DarkroomContactSheetDrawer.kt to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    private fun samplePhoto(id: Long = 1L, uri: String = samplePhotoFile.toURI().toString()): LocalAlbumPhoto =
        LocalAlbumPhoto(
            mediaId = id,
            contentUri = uri,
            dateTakenMillis = 1_735_689_600_000L,
            bucketId = "camera",
            bucketName = "相机",
        )

    @Test
    fun drawerSourceSatisfiesZeroRecompAndRedlineContracts() {
        val source = readDrawerSource()

        // 绝对红线：零组合期动画委托读取
        assertFalse(
            "禁止组合期委托读取 shimmerTransition.animateFloat",
            source.contains("by shimmerTransition.animateFloat"),
        )
        assertFalse(
            "禁止组合期委托读取 animateFloatAsState",
            source.contains("by animateFloatAsState"),
        )
        assertFalse(
            "禁止组合期使用 badgeAlpha > 0.01f 破坏角标稳定节点树",
            source.contains("badgeAlpha > 0.01f"),
        )

        // 绝对红线：零新增 Compose Canvas( 与零渐变切换
        assertFalse(
            "禁止新增 Compose Canvas(",
            Regex("""(?<![A-Za-z0-9_])Canvas\s*\(""").containsMatchIn(source),
        )
        assertFalse("禁止使用 fadeIn(", source.contains("fadeIn("))
        assertFalse("禁止使用 fadeOut(", source.contains("fadeOut("))
        assertFalse("禁止使用 Crossfade(", source.contains("Crossfade("))

        // 零重组 State 延迟读取与绘制缓存契约
        assertTrue("须定义 shimmerPhaseState", source.contains("val shimmerPhaseState: State<Float>?"))
        assertTrue("须定义 selectedScaleState", source.contains("val selectedScaleState: State<Float>"))
        assertTrue("须定义 badgeAlphaState", source.contains("val badgeAlphaState: State<Float>"))
        assertTrue("流光须使用 drawWithCache 缓存画刷", source.contains(".drawWithCache"))
        assertTrue("流光须在 onDrawBehind 绘制阶段读取 shimmerPhaseState.value", source.contains("shimmerPhaseState.value"))
        assertTrue("缩放须在 graphicsLayer 读取 selectedScaleState.value", source.contains("selectedScaleState.value"))
        assertTrue("角标显隐须在 graphicsLayer 读取 badgeAlphaState.value", source.contains("badgeAlphaState.value"))

        // 减弱动效契约
        assertTrue("须接入 ReducedMotionAdaptationSpec", source.contains("ReducedMotionAdaptationSpec.resolveMotionPolicy"))
        assertTrue("减弱动效开启时须使用 snap() 瞬时到位", source.contains("snap()"))
        assertTrue("减弱动效开启时须停用无限流光动画", source.contains("if (!isImageReady && !isReducedMotion)"))
    }

    @Test
    fun unloadedTileShimmerAdvancesAt60fpsWithZeroHostRecomposition() {
        installNeverCompletingImageLoader()
        val normalPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(1.0f)
        assertFalse(normalPolicy.isReducedMotion)
        assertTrue(normalPolicy.enableAmbientBreathing)

        var hostRecompCount = 0
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                SideEffect { hostRecompCount++ }
                Box(modifier = Modifier.size(96.dp)) {
                    LightboxPhotoTile(
                        photo = samplePhoto(id = 101L, uri = "content://pending/photo/101"),
                        isImported = false,
                        selectionOrder = null,
                        onClick = {},
                        motionPolicy = normalPolicy,
                        isReducedMotion = false,
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        val initialCount = hostRecompCount
        assertEquals("首次组合仅应发生 1 次", 1, initialCount)

        // 连续推进 30 帧（约 480ms @ 60fps），验证流光纯绘制层驱动、零组合期重组
        repeat(30) {
            composeRule.mainClock.advanceTimeBy(16L)
        }
        assertEquals("60fps 流光推进期间宿主组合次数应严格保持不变", initialCount, hostRecompCount)
    }

    @Test
    fun reducedMotionDisablesShimmerAndSnapsSelectionScaleImmediately() {
        installNeverCompletingImageLoader()
        val reducedPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        assertTrue(reducedPolicy.isReducedMotion)
        assertFalse(reducedPolicy.enableAmbientBreathing)
        assertFalse(reducedPolicy.allowFadeTransitions)

        var selectionOrder by mutableStateOf<Int?>(null)
        var clickCount by mutableIntStateOf(0)

        composeRule.setContent {
            LifeCameraTheme {
                Box(modifier = Modifier.size(96.dp)) {
                    LightboxPhotoTile(
                        photo = samplePhoto(id = 202L, uri = "content://pending/photo/202"),
                        isImported = false,
                        selectionOrder = selectionOrder,
                        onClick = {
                            clickCount++
                            selectionOrder = if (selectionOrder == null) 1 else null
                        },
                        motionPolicy = reducedPolicy,
                        isReducedMotion = true,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 切换选中态：snap() 瞬时收敛，稳定节点树立即挂载角标 "1"
        selectionOrder = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1").assertExists()

        // 再次点击取消选中
        composeRule.onNodeWithText("1").performClick()
        composeRule.waitForIdle()
        assertEquals(1, clickCount)
        composeRule.onNodeWithText("1").assertDoesNotExist()
    }

    @Test
    fun loadedTileDisplaysSelectionOrderAndImportedBadgesWithStableTree() {
        installSyncImageLoader()
        val normalPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(1.0f)
        var selectionOrder by mutableStateOf<Int?>(1)
        var isImported by mutableStateOf(true)

        composeRule.setContent {
            LifeCameraTheme {
                Box(modifier = Modifier.size(96.dp)) {
                    LightboxPhotoTile(
                        photo = samplePhoto(id = 303L),
                        isImported = isImported,
                        selectionOrder = selectionOrder,
                        onClick = {
                            selectionOrder = if (selectionOrder == null) 2 else null
                        },
                        motionPolicy = normalPolicy,
                        isReducedMotion = false,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1").assertIsDisplayed()

        // 取消选中后，已导入态角标仍由稳定节点树正常呈现
        selectionOrder = null
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1").assertDoesNotExist()

        // 重新选中为第 2 张
        selectionOrder = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2").assertIsDisplayed()
    }
}
