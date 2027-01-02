package com.lifecamera.app.ui.museum

import com.lifecamera.app.PbrWebpAlphaVerifier
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 39/100（Batch 10 次轮：零重组收官、回架交接窗收窄与微雕清零）契约与单元测试：
 * 1. 验证 `PostcardRack3D.kt` 槽位卡片按压弹簧改为 `pressLiftDpState` / `pressScaleState` 并在 `graphicsLayer` 延迟读值；
 * 2. 验证晒图预览层「复制配文」「保存晒图卡」色罩改用 `State<Color>` + `Modifier.drawBehind` 延迟绘制，且滚花拨杆具备阻尼微弹与 `HapticCue.TICK`；
 * 3. 验证 `PutBackHandoffMath.PUT_BACK_HANDOFF_START_PROGRESS == 0.06f` 及正面留声微胶囊 `0.35f -> 0.15f` 提前淡出公式与 `graphicsLayer` 延迟读值；
 * 4. 验证 Pico 相册「清空」胶囊水平内边距扩至 `18.dp`（+6.dp），`pbr_btn_edit_keycap_active.webp` 外沿 4px 严格 `max_alpha == 0` 且全站 PBR 总包体 `< 1.5 MB`；
 * 5. 守护工程红线：零新增 `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、保留暖奶油白基调，严禁调用 `python3` / `PIL`。
 */
class Round39MotionZeroRecompAndMicroPolishContractTest {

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

    @Test
    fun postcardRack3dDefersPressLiftAndScaleIntoGraphicsLayer() {
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        assertFalse(
            "PostcardRack3D.kt 不得保留组合期代理读取 val pressLiftDp by animateFloatAsState",
            rackSrc.contains("val pressLiftDp by animateFloatAsState("),
        )
        assertFalse(
            "PostcardRack3D.kt 不得保留组合期代理读取 val pressScale by animateFloatAsState",
            rackSrc.contains("val pressScale by animateFloatAsState("),
        )
        assertTrue(
            "PostcardRack3D.kt 必须持有 pressLiftDpState / pressScaleState 并在 graphicsLayer 中延迟读取 .value",
            rackSrc.contains("val pressLiftDpState = animateFloatAsState(") &&
                rackSrc.contains("val pressScaleState = animateFloatAsState(") &&
                rackSrc.contains("pressLiftDpState.value") &&
                rackSrc.contains("pressScaleState.value"),
        )
    }

    @Test
    fun sharePreviewTintOverlayUsesDrawBehindAndKnurledToggleHasDetentBounce() {
        val controlsSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt")
        assertTrue(
            "PbrHardwarePillButton 必须提供 capTintOverlayProvider 并在 Modifier.drawBehind 中延迟读取绘制",
            controlsSrc.contains("capTintOverlayProvider: () -> Color") &&
                controlsSrc.contains(".drawBehind {") &&
                controlsSrc.contains("val tint = capTintOverlayProvider()"),
        )

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertFalse(
            "copyTintOverlay 不得再使用组合期代理 by animateColorAsState",
            detailSrc.contains("val copyTintOverlay by animateColorAsState("),
        )
        assertFalse(
            "saveCapTintOverlay 不得再使用组合期代理 by animateColorAsState",
            detailSrc.contains("val saveCapTintOverlay by animateColorAsState("),
        )
        assertTrue(
            "copyTintOverlayState / saveCapTintOverlayState 须经 capTintOverlayProvider 延迟传入",
            detailSrc.contains("val copyTintOverlayState = animateColorAsState(") &&
                detailSrc.contains("capTintOverlayProvider = { copyTintOverlayState.value }") &&
                detailSrc.contains("val saveCapTintOverlayState = animateColorAsState(") &&
                detailSrc.contains("capTintOverlayProvider = { saveCapTintOverlayState.value }"),
        )

        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue("应存在 ShareCardPreviewOverlay 定义", overlayStart > 0)
        val overlaySrc = detailSrc.substring(overlayStart)
        assertTrue(
            "双风格滚花拨杆须具备机械档位阻尼微弹（DampingRatioMediumBouncy + graphicsLayer detentPulse）且保留 HapticCue.TICK",
            overlaySrc.contains("Spring.DampingRatioMediumBouncy") &&
                overlaySrc.contains("val detentPulse = sin(") &&
                detailSrc.contains("tactile.haptic(HapticCue.TICK)"),
        )
    }

    @Test
    fun putBackHandoffNarrowedTo006AndFrontVoiceCapsuleFadesBetween035And015() {
        assertEquals(0.06f, PutBackHandoffMath.PUT_BACK_HANDOFF_START_PROGRESS, 1e-6f)
        assertEquals(0.35f, PutBackHandoffMath.VOICE_CAPSULE_FADE_START_PROGRESS, 1e-6f)
        assertEquals(0.15f, PutBackHandoffMath.VOICE_CAPSULE_FADE_END_PROGRESS, 1e-6f)

        // 非回架态恒为 1f
        listOf(0f, 0.15f, 0.25f, 0.35f, 1.0f).forEach { p ->
            assertEquals(
                "非回架态 p=$p 正面留声微胶囊须保持完全不透明 1f",
                1f,
                PutBackHandoffMath.computeFrontVoiceCapsulePutBackAlpha(p, isReturningToRack = false),
                1e-6f,
            )
        }

        // 回架态：>= 0.35f 为 1f，0.25f 为 0.5f，<= 0.15f 为 0f
        assertEquals(1f, PutBackHandoffMath.computeFrontVoiceCapsulePutBackAlpha(1.0f, isReturningToRack = true), 1e-6f)
        assertEquals(1f, PutBackHandoffMath.computeFrontVoiceCapsulePutBackAlpha(0.35f, isReturningToRack = true), 1e-6f)
        assertEquals(0.5f, PutBackHandoffMath.computeFrontVoiceCapsulePutBackAlpha(0.25f, isReturningToRack = true), 1e-5f)
        assertEquals(0f, PutBackHandoffMath.computeFrontVoiceCapsulePutBackAlpha(0.15f, isReturningToRack = true), 1e-6f)
        assertEquals(0f, PutBackHandoffMath.computeFrontVoiceCapsulePutBackAlpha(0.06f, isReturningToRack = true), 1e-6f)
        assertEquals(0f, PutBackHandoffMath.computeFrontVoiceCapsulePutBackAlpha(0.0f, isReturningToRack = true), 1e-6f)
        assertEquals(0f, PutBackHandoffMath.computeFrontVoiceCapsulePutBackAlpha(Float.NaN, isReturningToRack = true), 1e-6f)

        // 单调递增无跳变
        var prev = -1f
        for (i in 0..100) {
            val p = i / 100f
            val alpha = PutBackHandoffMath.computeFrontVoiceCapsulePutBackAlpha(p, isReturningToRack = true)
            assertTrue("留声微胶囊透明度须落在 [0, 1]，实测 $alpha", alpha in 0f..1f)
            assertTrue("留声微胶囊透明度须随 p 单调不减 (p=$p)", alpha >= prev - 1e-6f)
            prev = alpha
        }

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "PostcardRackFrontCard 必须在 graphicsLayer 内延迟计算留声微胶囊回架淡出透明度",
            detailSrc.contains("alpha = PutBackHandoffMath.computeFrontVoiceCapsulePutBackAlpha("),
        )
    }

    @Test
    fun picoAlbumClearPillExpandedAndEditActiveKeycapPassesZeroAlphaAndSizeBudget() {
        val albumSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")
        val clearIdx = albumSrc.indexOf("contentDescription = \"清空已选照片\"")
        assertTrue("应存在 Pico 相册清空按钮", clearIdx > 0)
        val clearBlock = albumSrc.substring(clearIdx, (clearIdx + 360).coerceAtMost(albumSrc.length))
        assertTrue(
            "Pico 相册顶栏「清空」胶囊须扩充 +6.dp 水平内边距至 18.dp 且最小宽度微扩至 66.dp",
            clearBlock.contains("contentPadding = PaddingValues(horizontal = 18.dp)") &&
                clearBlock.contains("minWidth = 66.dp"),
        )
        assertTrue(
            "须严守 Pico 相册暖奶油白 #FBF7F0 底色基调",
            albumSrc.contains("Color(0xFFFBF7F0)"),
        )

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val activeKeycap = File(drawableDir, "pbr_btn_edit_keycap_active.webp")
        assertTrue("pbr_btn_edit_keycap_active.webp 必须存在且非空", activeKeycap.isFile && activeKeycap.length() > 128L)

        val decoded = PbrWebpAlphaVerifier.decodeWebp(activeKeycap)
        assertEquals("pbr_btn_edit_keycap_active.webp 宽度须为 144px", 144, decoded.width)
        assertEquals("pbr_btn_edit_keycap_active.webp 高度须为 144px", 144, decoded.height)

        PbrWebpAlphaVerifier.assertOuterEdgeZeroAlpha(
            drawableDir = drawableDir,
            assetNames = listOf("pbr_btn_edit_keycap_active.webp"),
            bandPx = 4,
            failureMessagePrefix = "Round 39 重烘焙 pbr_btn_edit_keycap_active.webp 外沿 4px 须严格 max_alpha == 0",
        )

        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全站 PBR 总包体 (${totalPbrBytes / 1024} KB) 须严格 < 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )
    }

    @Test
    fun round39RespectsEngineeringRedlines() {
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("

        listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
        ).forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose Canvas(", src.contains(forbiddenCanvas))
            assertFalse("$relPath 严禁使用 fadeIn(", src.contains(forbiddenFadeIn))
            assertFalse("$relPath 严禁使用 fadeOut(", src.contains(forbiddenFadeOut))
            assertFalse("$relPath 严禁使用 Crossfade(", src.contains(forbiddenCrossfade))
        }
    }
}
