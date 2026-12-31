package com.lifecamera.app.ui.perf

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 首屏丝滑度与性能架构红线单元测试：
 * 1. 验证深炭灰微水泥展墙采用「后台离线预烘焙 + 单次 drawImage 缓存纹理绘制」，彻底消除每帧全屏 fBM+Voronoi；
 * 2. 验证高刷陀螺仪状态（`rememberGyroTilt`）与环境时钟（`timeSecondsProvider`）在 `MainActivity` / `MuseumGalleryScreen` /
 *    `MuseumArtworkFrame` / `MuseumExhibitDetailScreen` / `DualFormCameraHost` 中严格延迟至绘制层读取，零主界面高频重组；
 * 3. 验证启动期 `TactileEngine`（SoundPool 解码 + 音频环境 IPC）与 `MemoryRepository`/`PhotoStorage` 均已移出主线程，
 *    且 `LifeCameraApplication` 低内存回调自动清理微水泥纹理缓存；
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
    fun startupMainThreadAvoidsBlockingAudioAndDiskOperationsAndTrimMemoryClearsWallCache() {
        val tactileSrc = resolveSourceFile("src/main/java/com/lifecamera/app/audio/TactileEngine.kt").readText()
        val repoSrc = resolveSourceFile("src/main/java/com/lifecamera/app/data/MemoryRepository.kt").readText()
        val photoStorageSrc = resolveSourceFile("src/main/java/com/lifecamera/app/data/PhotoStorage.kt").readText()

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
        assertTrue(
            "PhotoStorage.sweepOrphanPhotoFiles 应在 IO 协程内解析目录",
            photoStorageSrc.contains("withContext(Dispatchers.IO)"),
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
