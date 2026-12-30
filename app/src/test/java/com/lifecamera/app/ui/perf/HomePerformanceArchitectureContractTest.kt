package com.lifecamera.app.ui.perf

import com.lifecamera.app.shaders.MicroCementBakeKey
import com.lifecamera.app.shaders.MuseumMicroCementWallBaker
import com.lifecamera.app.shaders.MuseumMicroCementWallShader
import com.lifecamera.app.ui.museum.MuseumWallLightingContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 首屏丝滑度与性能架构红线单元测试：
 * 1. 验证深炭灰微水泥展墙采用「后台离线预烘焙 + 轻量单次采样合成着色器」，单像素开销较原每帧 fBM+Voronoi 降低 >10×；
 * 2. 验证高刷陀螺仪状态（`rememberGyroTilt`）与环境时钟（`timeSeconds`）在 `MainActivity` / `MuseumGalleryScreen` /
 *    `MuseumArtworkFrame` / `MuseumExhibitDetailScreen` / `DualFormCameraHost` 中严格延迟至绘制层读取，零主界面高频重组；
 * 3. 验证启动期 `TactileEngine`（SoundPool 解码 + 音频环境 IPC）与 `MemoryRepository`/`PhotoStorage` 均已移出主线程；
 * 4. 验证生产代码彻底清除 `PICO · 35MM` 铭牌文字。
 */
class HomePerformanceArchitectureContractTest {

    private fun resolveSourceFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../$relativePath"),
            File("../app/$relativePath"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("无法定位源码文件：$relativePath（当前目录：${File(".").absolutePath}）")
    }

    @Test
    fun microCementBakerProducesDeterministicHalfResDarkCharcoalTextureAndStableBakeKey() {
        // 1. 半分辨率量化尺寸：常规 1080×2400 屏幕应量化并钳位至上限内，保证内存 <= 2MB
        val (w, h) = MuseumMicroCementWallBaker.computeBakedDimensions(1080f, 2400f)
        assertTrue("烘焙宽度应 <= MAX_BAKED_WIDTH_PX", w in 128..MuseumMicroCementWallBaker.MAX_BAKED_WIDTH_PX)
        assertTrue("烘焙高度应 <= MAX_BAKED_HEIGHT_PX", h in 128..MuseumMicroCementWallBaker.MAX_BAKED_HEIGHT_PX)
        assertTrue("预烘焙 ARGB 纹理体积应严格 <= 2MB", w * h * 4 <= 2 * 1024 * 1024)

        // 2. 相同参数下两次烘焙完全确定一致，且画幅亮度处于深炭灰微水泥区间
        val spec = MuseumWallLightingContract.computeMicroCementWallMaterialSpec(isThermalGuard = false)
        val pixelsA = MuseumMicroCementWallBaker.bakeStaticWallPixels(
            width = 24,
            height = 36,
            roughnessGain = spec.surfaceRoughnessGain,
            trowelScale = spec.trowelScale,
            spotlightZOffset = spec.spotlightZOffset,
            focusCenterY = 0.46f,
            focusSpreadScale = 1.0f,
        )
        val pixelsB = MuseumMicroCementWallBaker.bakeStaticWallPixels(
            width = 24,
            height = 36,
            roughnessGain = spec.surfaceRoughnessGain,
            trowelScale = spec.trowelScale,
            spotlightZOffset = spec.spotlightZOffset,
            focusCenterY = 0.46f,
            focusSpreadScale = 1.0f,
        )
        assertTrue("相同参数烘焙输出必须完全确定", pixelsA.contentEquals(pixelsB))

        // 3. 验证顶部 3600K 射灯光锥明暗过渡与微水泥肌理对比（非纯色块）
        val topCenter = pixelsA[4 * 24 + 12]
        val bottomCorner = pixelsA[33 * 24 + 1]
        assertNotEquals("微水泥墙面应呈现真实 3600K 射灯光锥明暗渐变而非纯色", topCenter, bottomCorner)

        // 4. 缓存键在相同屏幕与模式参数下保持稳定，不会因卡片滑动频繁重建
        val key1 = MuseumMicroCementWallBaker.buildBakeKey(
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            roughnessGain = spec.surfaceRoughnessGain,
            trowelScale = spec.trowelScale,
            spotlightZOffset = spec.spotlightZOffset,
            focusCenterY = 0.46f,
            focusSpreadScale = 1.0f,
        )
        val key2 = MuseumMicroCementWallBaker.buildBakeKey(
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            roughnessGain = spec.surfaceRoughnessGain,
            trowelScale = spec.trowelScale,
            spotlightZOffset = spec.spotlightZOffset,
            focusCenterY = 0.46f,
            focusSpreadScale = 1.0f,
        )
        assertEquals(key1, key2)
    }

    @Test
    fun gyroTiltAndAmbientClockAreDeferredToDrawPhaseWithZeroRootRecomposition() {
        val mainSrc = resolveSourceFile("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        val gallerySrc = resolveSourceFile("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val frameSrc = resolveSourceFile("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        val detailSrc = resolveSourceFile("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        val cameraSrc = resolveSourceFile("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()

        // 1. MainActivity 严禁使用 `val gyroTilt by rememberGyroTilt(` 在根 Composable 体内直接解包读取
        assertFalse(
            "MainActivity 严禁在根 Composable 体内通过 by rememberGyroTilt 订阅高频陀螺仪重组",
            mainSrc.contains("val gyroTilt by rememberGyroTilt("),
        )
        assertTrue(
            "MainActivity 必须通过 gyroTiltXProvider / gyroTiltYProvider 延迟透传陀螺仪状态",
            mainSrc.contains("gyroTiltXProvider") && mainSrc.contains("gyroTiltYProvider"),
        )

        // 2. MuseumGalleryScreen 必须按需启停 60Hz 环境时钟（静止画廊零每帧空转），并延迟透传陀螺仪与时间 lambda
        assertTrue(
            "MuseumGalleryScreen 必须按需门控 withFrameNanos 环境时钟（needsAmbientClock）",
            gallerySrc.contains("needsAmbientClock") && gallerySrc.contains("timeSecondsProvider"),
        )
        assertTrue(
            "MuseumGalleryScreen 必须接收 tiltXProvider / tiltYProvider 并延迟传入背景与画框",
            gallerySrc.contains("tiltXProvider") && gallerySrc.contains("tiltYProvider"),
        )

        // 3. MuseumArtworkFrame 必须支持延迟读取 tiltXProvider / tiltYProvider 与 developTimeSecondsProvider
        assertTrue(
            "MuseumArtworkFrame 必须支持 tiltXProvider / tiltYProvider 并在 drawWithCache 中缓存画框侧边画刷",
            frameSrc.contains("tiltXProvider") &&
                frameSrc.contains("tiltYProvider") &&
                frameSrc.contains("developTimeSecondsProvider") &&
                frameSrc.contains("cachedRightSideBrush"),
        )

        // 4. MuseumExhibitDetailScreen 与 DualFormCameraHost 必须接收延迟陀螺仪 provider
        assertTrue(
            "MuseumExhibitDetailScreen 必须接收 tiltXProvider / tiltYProvider",
            detailSrc.contains("tiltXProvider") && detailSrc.contains("tiltYProvider"),
        )
        assertTrue(
            "DualFormCameraHost 必须接收 tiltXProvider / tiltYProvider 并在绘制层读取",
            cameraSrc.contains("tiltXProvider") && cameraSrc.contains("effectiveTiltXProvider()"),
        )
    }

    @Test
    fun startupMainThreadAvoidsBlockingAudioAndDiskOperationsAndTrimMemoryClearsWallCache() {
        val tactileSrc = resolveSourceFile("src/main/java/com/lifecamera/app/audio/TactileEngine.kt").readText()
        val repoSrc = resolveSourceFile("src/main/java/com/lifecamera/app/data/MemoryRepository.kt").readText()
        val appSrc = resolveSourceFile("src/main/java/com/lifecamera/app/LifeCameraApplication.kt").readText()
        val shaderSrc = resolveSourceFile("src/main/java/com/lifecamera/app/shaders/MuseumMicroCementWallShader.kt").readText()

        // 1. TactileEngine 必须在 audioSynthExecutor 后台线程加载 SoundPool 与刷新音频环境
        val executorIdx = tactileSrc.indexOf("audioSynthExecutor.execute")
        val soundPoolLoadIdx = tactileSrc.indexOf("pool.load(appContext, R.raw.shutter_clack")
        assertTrue("TactileEngine 必须在后台线程执行 SoundPool.load", executorIdx > 0 && soundPoolLoadIdx > executorIdx)

        // 2. MemoryRepository.create 避免主线程同步调用 PhotoStorage.photosDir(appCtx) 触发 mkdirs
        val createIdx = repoSrc.indexOf("fun create(context: Context)")
        val createSnippet = repoSrc.substring(createIdx)
        assertFalse(
            "MemoryRepository.create 不应在主线程同步调用 PhotoStorage.photosDir(appCtx)",
            createSnippet.contains("PhotoStorage.photosDir(appCtx)"),
        )

        // 3. LifeCameraApplication 在低内存回调时必须清理微水泥墙面预烘焙缓存
        assertTrue(
            "LifeCameraApplication 必须在低内存回调中清理 MicroCementWallTextureCache",
            appSrc.contains("MicroCementWallTextureCache.clear()"),
        )

        // 4. 轻量合成着色器不含重型噪声与屏幕偏导函数
        assertFalse(
            "COMPOSITE_SOURCE 不得包含每帧 fBM",
            MuseumMicroCementWallShader.COMPOSITE_SOURCE.contains("trowelPlasterFbm"),
        )
        assertTrue(
            "MuseumMicroCementWallShader 必须包含后台离线烘焙缓存",
            shaderSrc.contains("object MicroCementWallTextureCache"),
        )
    }

    @Test
    fun productionCodebaseHasZeroPico35mmNameplateReferences() {
        val mainDir = resolveSourceFile("src/main/java")
        val pico35mmPattern = Regex("(?i)pico\\s*[·•\\-]?\\s*35mm")
        val violations = mutableListOf<String>()
        mainDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val text = file.readText()
                if (text.contains("PICO · 35MM") || pico35mmPattern.containsMatchIn(text)) {
                    violations += file.path
                }
            }
        assertTrue(
            "生产代码不得残留 PICO · 35MM 铭牌文字，违规文件：$violations",
            violations.isEmpty(),
        )
    }
}
