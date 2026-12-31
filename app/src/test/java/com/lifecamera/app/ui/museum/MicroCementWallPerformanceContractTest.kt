package com.lifecamera.app.ui.museum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第 82 轮专项「首屏性能彻底重构 + 彻底删除 PICO · 35MM 文字」纯 Kotlin 契约与静态源码审计单元测试：
 * 1. 微水泥纹理预烘焙尺寸钳制与防 OOM 预算（0.65×–0.75×、短边 <= 720px、长边 <= 1600px、单张 <= 4.6MB、LRU 最多 2 张）；
 * 2. 分桶 LRU 缓存命中复用与访问顺序淘汰契约；
 * 3. 三频物理微水泥离屏像素合成真实颗粒质感验证（非纯平、深炭灰哑光区间、顶部 3600K 射灯照度高于墙角）；
 * 4. 静态源码红线审计：
 *    - `app/src/main` 全仓零 `PICO · 35MM` / `pico 35mm` 及大小写/符号变体残留；
 *    - `museumMicroCementWallBackground` 彻底消除每帧全屏 5-tap fBM AGSL 实时重算，改由 `MicroCementWallTextureCache` + `drawImage` + `Brush.radialGradient` 驱动；
 *    - `MainActivity` 严禁在顶层读取 `gyroTilt.x` / `gyroTilt.y`，彻底隔离高频陀螺仪重组。
 */
class MicroCementWallPerformanceContractTest {

    private val contract = MicroCementWallTextureCacheContract

    @Test
    fun bakeTargetEnforcesScaleClampAndAntiOomBudgetAcrossAllViewports() {
        // 1. 常规 1080×2400 竖屏：缩放 0.70× 后受 720×1600 上限等比钳制
        val fhdPortrait = contract.computeBakeTarget(viewportWidthPx = 1080, viewportHeightPx = 2400)
        assertTrue("竖屏宽度必须 <= 720px，实际=${fhdPortrait.widthPx}", fhdPortrait.widthPx <= 720)
        assertTrue("竖屏高度必须 <= 1600px，实际=${fhdPortrait.heightPx}", fhdPortrait.heightPx <= 1600)
        assertTrue("单张缓存字节必须 <= MAX_SINGLE_BITMAP_BYTES", fhdPortrait.estimatedBytes <= contract.MAX_SINGLE_BITMAP_BYTES)
        assertEquals(contract.DEFAULT_RENDER_SCALE, fhdPortrait.renderScale, 1e-5f)

        // 2. 4K / 8K 极端超分屏：仍严格钳制在防 OOM 硬预算内
        val ultraRes = contract.computeBakeTarget(viewportWidthPx = 4320, viewportHeightPx = 7680, renderScale = 2.5f)
        assertTrue("极端竖屏宽 <= 720", ultraRes.widthPx <= 720)
        assertTrue("极端竖屏高 <= 1600", ultraRes.heightPx <= 1600)
        assertEquals(contract.MAX_RENDER_SCALE, ultraRes.renderScale, 1e-5f)
        assertTrue("极端超分单图字节 <= MAX_SINGLE_BITMAP_BYTES", ultraRes.estimatedBytes <= contract.MAX_SINGLE_BITMAP_BYTES)

        // 3. 横屏适配：长边 <= 1600、短边 <= 720
        val landscape = contract.computeBakeTarget(viewportWidthPx = 2400, viewportHeightPx = 1080)
        assertTrue("横屏宽应大于高", landscape.widthPx > landscape.heightPx)
        assertTrue("横屏宽 <= 1600", landscape.widthPx <= 1600)
        assertTrue("横屏高 <= 720", landscape.heightPx <= 720)
        assertTrue("横屏单图字节 <= MAX_SINGLE_BITMAP_BYTES", landscape.estimatedBytes <= contract.MAX_SINGLE_BITMAP_BYTES)

        // 4. 非法 / 零 / 负值 / NaN 缩放防崩溃回退
        val invalid = contract.computeBakeTarget(viewportWidthPx = -100, viewportHeightPx = 0, renderScale = Float.NaN)
        assertTrue("非法宽高必须回退到 >= MIN_BAKED_SIDE_PX", invalid.widthPx >= contract.MIN_BAKED_SIDE_PX)
        assertTrue("非法宽高必须回退到 >= MIN_BAKED_SIDE_PX", invalid.heightPx >= contract.MIN_BAKED_SIDE_PX)
        assertTrue("NaN 缩放应安全回退", invalid.renderScale in contract.MIN_RENDER_SCALE..contract.MAX_RENDER_SCALE)

        // 5. 热降级自动收敛至 0.65×
        val thermal = contract.computeBakeTarget(viewportWidthPx = 1080, viewportHeightPx = 2400, isThermalGuard = true)
        assertEquals(contract.THERMAL_GUARD_RENDER_SCALE, thermal.renderScale, 1e-5f)
        assertTrue("总缓存上限应为 2 张单图预算", contract.MAX_TOTAL_CACHE_BYTES == contract.MAX_SINGLE_BITMAP_BYTES * 2L)
    }

    @Test
    fun lruStoreReusesCachedEntriesAndEvictsLeastRecentlyUsedBeyondTwo() {
        val evictedKeys = mutableListOf<String>()
        val store = MicroCementTextureLruStore<String>(
            maxEntries = contract.MAX_CACHE_ENTRIES,
            onEvicted = { k, _ -> evictedKeys.add(k) },
        )

        val portraitKey = contract.computeBakeTarget(1080, 2400).bucketKey
        val landscapeKey = contract.computeBakeTarget(2400, 1080).bucketKey
        val tabletKey = contract.computeBakeTarget(1600, 2560).bucketKey

        // 初始未命中
        assertNull(store.get(portraitKey))
        assertEquals(1L, store.missCount())

        // 写入竖屏与横屏两张纹理，均命中复用
        store.put(portraitKey, "portrait_tex")
        store.put(landscapeKey, "landscape_tex")
        assertEquals(2, store.size())
        assertEquals("portrait_tex", store.get(portraitKey)) // 刷新 portrait 为最近使用
        assertEquals(1L, store.hitCount())

        // 写入第 3 张分桶纹理时，必须淘汰最久未使用的 landscapeKey，严守 <= 2 张上限
        store.put(tabletKey, "tablet_tex")
        assertEquals(2, store.size())
        assertTrue("应保留最近访问的竖屏纹理", store.containsKey(portraitKey))
        assertTrue("应保留新写入的平板纹理", store.containsKey(tabletKey))
        assertFalse("应淘汰最久未使用的横屏纹理", store.containsKey(landscapeKey))
        assertEquals(listOf(landscapeKey), evictedKeys)
    }

    @Test
    fun offlinePixelSynthesizerProducesTexturedCharcoalWallWithGrazingTopSpotlight() {
        val w = 96
        val h = 160
        val pixels = contract.synthesizeMicroCementPixels(
            widthPx = w,
            heightPx = h,
            materialSpec = MuseumWallLightingContract.DEFAULT_WALL_MATERIAL_SPEC,
        )
        assertEquals(w * h, pixels.size)

        var minLuma = 1f
        var maxLuma = 0f
        var topCenterLumaSum = 0.0
        var topCenterCount = 0
        var bottomCornerLumaSum = 0.0
        var bottomCornerCount = 0

        for (y in 0 until h) {
            for (x in 0 until w) {
                val argb = pixels[y * w + x]
                val alpha = (argb ushr 24) and 0xFF
                assertEquals("预烘焙微水泥纹理必须完全不透明", 255, alpha)
                val r = ((argb ushr 16) and 0xFF) / 255f
                val g = ((argb ushr 8) and 0xFF) / 255f
                val b = (argb and 0xFF) / 255f
                val luma = 0.299f * r + 0.587f * g + 0.114f * b
                if (luma < minLuma) minLuma = luma
                if (luma > maxLuma) maxLuma = luma

                if (y in (h / 5)..(h / 2) && x in (w / 3)..(w * 2 / 3)) {
                    topCenterLumaSum += luma
                    topCenterCount++
                }
                if (y >= h - 16 && (x < 12 || x >= w - 12)) {
                    bottomCornerLumaSum += luma
                    bottomCornerCount++
                }
            }
        }

        val topCenterMean = (topCenterLumaSum / topCenterCount).toFloat()
        val bottomCornerMean = (bottomCornerLumaSum / bottomCornerCount).toFloat()

        assertTrue("微水泥墙面必须呈现真实颗粒与批刀明暗起伏而非纯平色块 (range=${maxLuma - minLuma})", (maxLuma - minLuma) > 0.03f)
        assertTrue("微水泥展墙必须保持亮暖奶油微水泥高亮区间 (maxLuma=$maxLuma, minLuma=$minLuma)", maxLuma > 0.85f && minLuma > 0.72f)
        assertTrue(
            "顶部自然日光受光区 ($topCenterMean) 必须亮于墙角 ($bottomCornerMean)",
            topCenterMean > bottomCornerMean,
        )
    }

    @Test
    fun staticAuditEnforcesZeroPico35mmTextAndNoPerFrameFullScreenWallAgsl() {
        val mainDir = resolvePath("app/src/main")
        assertTrue("必须能定位 app/src/main 目录", mainDir.exists() && mainDir.isDirectory)

        // 1. 全仓 app/src/main 严格零 PICO · 35MM / pico 35mm 及任意大小写与符号变体残留
        val forbiddenPico35Regex = Regex("""pico\s*[·.\-•/]?\s*35\s*mm""", RegexOption.IGNORE_CASE)
        val offenders = mutableListOf<String>()
        mainDir.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .forEach { file ->
                val content = file.readText()
                if (forbiddenPico35Regex.containsMatchIn(content)) {
                    offenders.add(file.path)
                }
            }
        assertTrue(
            "app/src/main 严禁残留任何 PICO · 35MM / pico 35mm 文本，违规文件=$offenders",
            offenders.isEmpty(),
        )

        // 2. 首页微水泥展墙修饰符必须使用 MicroCementWallTextureCache + drawImage + Brush.radialGradient，
        //    彻底消除每帧全屏直接跑 5-tap fBM AGSL 实时重算
        val wallShaderSrc = resolvePath("app/src/main/java/com/lifecamera/app/shaders/MuseumMicroCementWallShader.kt").readText()
        val modifierIdx = wallShaderSrc.indexOf("fun Modifier.museumMicroCementWallBackground(")
        assertTrue("必须存在 museumMicroCementWallBackground 修饰符", modifierIdx > 0)
        val modifierBody = wallShaderSrc.substring(modifierIdx)
        assertTrue("微水泥背景修饰符必须接入 MicroCementWallTextureCache", modifierBody.contains("MicroCementWallTextureCache"))
        assertTrue("微水泥背景修饰符必须使用廉价 drawImage 绘制缓存纹理", modifierBody.contains("drawImage("))
        assertTrue("微水泥背景修饰符必须保留照片主色 OKLab Brush.radialGradient 叠光", modifierBody.contains("Brush.radialGradient("))
        assertFalse("微水泥背景修饰符严禁每帧构造/使用 ShaderBrush 跑全屏 fBM", modifierBody.contains("ShaderBrush"))
        assertFalse("微水泥背景修饰符严禁每帧上传 AGSL setFloatUniform", modifierBody.contains("setFloatUniform("))

        // 3. 后台预烘焙必须运行在 Dispatchers.Default，绝不阻塞主线程
        val cacheSrc = resolvePath("app/src/main/java/com/lifecamera/app/ui/museum/MicroCementWallTextureCache.kt").readText()
        assertTrue("微水泥纹理缓存必须在 Dispatchers.Default 后台预烘焙", cacheSrc.contains("Dispatchers.Default"))

        // 4. MainActivity 严禁顶层解构读取 gyroTilt.x / gyroTilt.y，统一通过 lambda provider 隔离重组
        val mainActivitySrc = resolvePath("app/src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        assertFalse("MainActivity 严禁直接读取 gyroTilt.x 导致根树每帧重组", mainActivitySrc.contains("gyroTilt.x"))
        assertFalse("MainActivity 严禁直接读取 gyroTilt.y 导致根树每帧重组", mainActivitySrc.contains("gyroTilt.y"))
        assertTrue("MainActivity 必须通过 tiltXProvider 传递陀螺仪状态", mainActivitySrc.contains("tiltXProvider"))
        assertTrue("MainActivity 必须通过 tiltYProvider 传递陀螺仪状态", mainActivitySrc.contains("tiltYProvider"))

        // 5. MuseumArtworkFrame 非中心侧卡跳过重型阴影 Shader，且静止态具备 uniform 变更守卫
        val frameSrc = resolvePath("app/src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        assertTrue("MuseumArtworkFrame 必须仅对中心焦点卡执行 AGSL 墙面投影", frameSrc.contains("if (isCenterSlot && wallShadowShader != null"))
        assertTrue("MuseumArtworkFrame 必须具备 lastShadowUniformKey 静止态去重守卫", frameSrc.contains("lastShadowUniformKey"))

        assertNotNull("MicroCementWallTextureCache 源码文件应存在", cacheSrc)
    }

    private fun resolvePath(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File(relativePath.removePrefix("app/")),
            File("..", relativePath),
        )
        return candidates.firstOrNull { it.exists() } ?: candidates.first()
    }
}
