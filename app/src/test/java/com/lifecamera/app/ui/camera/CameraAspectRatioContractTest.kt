package com.lifecamera.app.ui.camera

import com.lifecamera.app.camera.ViewfinderAspectContract
import com.lifecamera.app.data.CameraPreferenceContract
import com.lifecamera.app.data.CameraPreferenceSnapshot
import com.lifecamera.app.data.DualCompositeGeometryContract
import com.lifecamera.app.data.PersistedStore
import com.lifecamera.app.ui.museum.MuseumFrameAspectContract
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class CameraAspectRatioContractTest {

    @Test
    fun aspectRatios_haveExactMetadataDefaultsAndFullCycle() {
        assertEquals(4, CameraAspectRatio.entries.size)
        assertEquals(CameraAspectRatio.RATIO_1_1, CameraAspectRatioContract.DEFAULT_PICO_RATIO)
        assertEquals(CameraAspectRatio.RATIO_3_4, CameraAspectRatioContract.DEFAULT_PRO_RATIO)

        assertEquals("1:1", CameraAspectRatio.RATIO_1_1.id)
        assertEquals("1 比 1 正方形画幅", CameraAspectRatio.RATIO_1_1.talkBackLabel)
        assertEquals(1.0f, CameraAspectRatio.RATIO_1_1.ratioFloat, 0.0001f)

        assertEquals("3:4", CameraAspectRatio.RATIO_3_4.id)
        assertEquals("3 比 4 竖拍画幅", CameraAspectRatio.RATIO_3_4.talkBackLabel)
        assertEquals(0.75f, CameraAspectRatio.RATIO_3_4.ratioFloat, 0.0001f)

        assertEquals("4:3", CameraAspectRatio.RATIO_4_3.id)
        assertEquals("4 比 3 横拍画幅", CameraAspectRatio.RATIO_4_3.talkBackLabel)
        assertEquals(4f / 3f, CameraAspectRatio.RATIO_4_3.ratioFloat, 0.0001f)

        assertEquals("16:9", CameraAspectRatio.RATIO_16_9.id)
        assertEquals("16 比 9 电影宽画幅", CameraAspectRatio.RATIO_16_9.talkBackLabel)
        assertEquals(16f / 9f, CameraAspectRatio.RATIO_16_9.ratioFloat, 0.0001f)

        // 校验四档完整闭环循环切换
        var current = CameraAspectRatio.RATIO_1_1
        val visited = mutableListOf(current)
        repeat(4) {
            current = CameraAspectRatioContract.nextRatio(current)
            visited += current
        }
        assertEquals(
            listOf(
                CameraAspectRatio.RATIO_1_1,
                CameraAspectRatio.RATIO_3_4,
                CameraAspectRatio.RATIO_4_3,
                CameraAspectRatio.RATIO_16_9,
                CameraAspectRatio.RATIO_1_1,
            ),
            visited,
        )
    }

    @Test
    fun fromIdOrDefault_handlesValidVariantsAndCorruptedValuesSafely() {
        assertEquals(
            CameraAspectRatio.RATIO_1_1,
            CameraAspectRatioContract.fromIdOrDefault("1:1", CameraAspectRatio.RATIO_3_4),
        )
        assertEquals(
            CameraAspectRatio.RATIO_3_4,
            CameraAspectRatioContract.fromIdOrDefault("  3 : 4  ", CameraAspectRatio.RATIO_1_1),
        )
        assertEquals(
            CameraAspectRatio.RATIO_4_3,
            CameraAspectRatioContract.fromIdOrDefault("ratio_4_3", CameraAspectRatio.RATIO_1_1),
        )
        assertEquals(
            CameraAspectRatio.RATIO_16_9,
            CameraAspectRatioContract.fromIdOrDefault(" 16:9 ", CameraAspectRatio.RATIO_3_4),
        )

        // 损坏、空白、控制字符或未知值均安全回退，绝不抛异常
        val corruptedInputs = listOf(
            null,
            "",
            "   ",
            "21:9",
            "9:16",
            "16:9\u0000",
            "1:1\n",
            "UNKNOWN_RATIO",
        )
        for (raw in corruptedInputs) {
            assertEquals(
                "Pico 损坏值 '$raw' 必须回退至默认值",
                CameraAspectRatio.RATIO_1_1,
                CameraAspectRatioContract.fromIdOrDefault(raw, CameraAspectRatioContract.DEFAULT_PICO_RATIO),
            )
            assertEquals(
                "Pro 损坏值 '$raw' 必须回退至默认值",
                CameraAspectRatio.RATIO_3_4,
                CameraAspectRatioContract.fromIdOrDefault(raw, CameraAspectRatioContract.DEFAULT_PRO_RATIO),
            )
        }
    }

    @Test
    fun computeViewfinderBounds_fitsStrictlyInsideAllScreenContainersAndRespectsPicoZeroOverlap() {
        val containers = listOf(
            240f to 160f,
            312f to 220f,
            336f to 448f,
            356f to 475f,
            640f to 480f,
        )
        for ((cw, ch) in containers) {
            for (ratio in CameraAspectRatio.entries) {
                val (w, h) = CameraAspectRatioContract.computeViewfinderBounds(cw, ch, ratio)
                assertTrue("宽度必须 > 0 且 <= 容器宽: $w <= $cw", w > 0f && w <= cw + 0.001f)
                assertTrue("高度必须 > 0 且 <= 容器高: $h <= $ch", h > 0f && h <= ch + 0.001f)
                assertEquals(
                    "内接矩形宽高比必须严格等于 ${ratio.id}",
                    ratio.ratioFloat,
                    w / h,
                    0.001f,
                )
            }
        }

        // 异常输入安全归零
        val invalidContainers = listOf(
            0f to 200f,
            200f to 0f,
            -100f to 200f,
            Float.NaN to 200f,
            200f to Float.POSITIVE_INFINITY,
        )
        for ((cw, ch) in invalidContainers) {
            val (w, h) = CameraAspectRatioContract.computeViewfinderBounds(cw, ch, CameraAspectRatio.RATIO_16_9)
            assertEquals(0f, w, 0.0001f)
            assertEquals(0f, h, 0.0001f)
        }

        // 联动 PicoChassisLayoutContract：四档画幅全部严守 >= 12dp 零重叠与机身水平边界
        val devices = listOf(
            Triple(320f, 358f, 24f),
            Triple(360f, 448f, 24f),
            Triple(390f, 472f, 24f),
            Triple(412f, 512f, 48f),
        )
        for ((screenW, availH, bottomInset) in devices) {
            val g = PicoChassisLayoutContract.computePicoChassisGeometry(screenW, availH, bottomInset)
            val bezelTotal = if (g.viewfinderSizeDp >= 180f) 20f else 16f
            val glassSlotH = (g.viewfinderSizeDp - bezelTotal).coerceAtLeast(80f)
            val glassSlotW = (screenW - PicoChassisLayoutContract.MIN_VIEWFINDER_SIDE_MARGIN_DP * 2f - bezelTotal)
                .coerceAtLeast(glassSlotH)

            for (ratio in CameraAspectRatio.entries) {
                val (glassW, glassH) = CameraAspectRatioContract.computeViewfinderBounds(glassSlotW, glassSlotH, ratio)
                val outerW = glassW + bezelTotal
                val outerH = glassH + bezelTotal
                val centeredBottom = g.viewfinderTopDp + (g.viewfinderSizeDp + outerH) * 0.5f

                assertTrue(
                    "Pico ${ratio.id} 外框宽不得越出机身安全边距: outerW=$outerW, screenW=$screenW",
                    outerW <= screenW - PicoChassisLayoutContract.MIN_VIEWFINDER_SIDE_MARGIN_DP * 2f + 0.01f,
                )
                assertTrue(
                    "Pico ${ratio.id} 外框底边到 CNC 凹槽顶边必须 >= 12dp: wellTop=${g.controlWellTopDp}, vfBottom=$centeredBottom",
                    g.controlWellTopDp >= centeredBottom + PicoChassisLayoutContract.MIN_GAP_DP - 0.01f,
                )
            }
        }
    }

    @Test
    fun computeWysiwygCropRect_isSubPixelAccurateAndMatchesSingleAndDualPipelines() {
        val sensorFrames = listOf(
            3000 to 4000, // 竖向 3:4 传感器
            4000 to 3000, // 横向 4:3 传感器
            1080 to 1920, // 竖向 9:16 传感器
            1920 to 1080, // 横向 16:9 传感器
            2048 to 2048, // 1:1 传感器
            3023 to 4031, // 奇数边界传感器
        )

        for ((sw, sh) in sensorFrames) {
            for (ratio in CameraAspectRatio.entries) {
                val rect = CameraAspectRatioContract.computeWysiwygCropRect(sw, sh, ratio)
                assertEquals(4, rect.size)
                val left = rect[0]
                val top = rect[1]
                val cropW = rect[2]
                val cropH = rect[3]

                assertTrue("left 必须 >= 0", left >= 0)
                assertTrue("top 必须 >= 0", top >= 0)
                assertTrue("裁剪右边界不得越界", left + cropW <= sw)
                assertTrue("裁剪底边界不得越界", top + cropH <= sh)
                assertTrue("裁剪宽高必须为正", cropW > 0 && cropH > 0)

                // 与目标比例误差 < 1px
                val expectedWFromH = cropH * ratio.ratioFloat
                val expectedHFromW = cropW / ratio.ratioFloat
                assertTrue(
                    "WYSIWYG 裁剪误差必须 < 1px (src=${sw}x$sh, ratio=${ratio.id}, crop=${cropW}x$cropH)",
                    abs(cropW - expectedWFromH) <= 1.0f || abs(cropH - expectedHFromW) <= 1.0f,
                )

                // 与单摄 ViewfinderAspectContract.computeCenterCropRect 100% 像素级同源
                val legacyRect = ViewfinderAspectContract.computeCenterCropRect(sw, sh, ratio.ratioFloat)
                assertEquals(legacyRect.left, left)
                assertEquals(legacyRect.top, top)
                assertEquals(legacyRect.width, cropW)
                assertEquals(legacyRect.height, cropH)

                // 与双摄合成布局（PiP 与 50/50 分屏）100% 比例一致
                for (shape in listOf(DualLayoutShape.SQUIRCLE, DualLayoutShape.SPLIT_VERTICAL, DualLayoutShape.SPLIT_HORIZONTAL)) {
                    val dualLayout = DualCompositeGeometryContract.computeLayout(
                        primaryWidth = sw,
                        primaryHeight = sh,
                        shape = shape,
                        anchor = PipAnchor.TOP_END,
                        targetAspectRatio = ratio.ratioFloat,
                    )
                    val outRatio = dualLayout.outputWidth.toFloat() / dualLayout.outputHeight.toFloat()
                    assertEquals(
                        "双摄 ${shape.name} 输出画幅必须与 ${ratio.id} 一致",
                        ratio.ratioFloat,
                        outRatio,
                        0.01f,
                    )
                }
            }
        }
    }

    @Test
    fun cameraPreferences_sanitizePersistAndBackwardCompatDeserializeAspectRatios() {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        // 1. 旧版 JSON 缺少 pico_aspect_ratio_id / pro_aspect_ratio_id 时零报错回退至默认 1:1 / 3:4
        val legacyJson = """
            {
              "memories": [],
              "settings": {
                "soundEnabled": true,
                "preferred_camera_mode": "PRO",
                "pro_film_stock_id": "FUJI"
              }
            }
        """.trimIndent()
        val decoded = json.decodeFromString<PersistedStore>(legacyJson)
        assertEquals("1:1", decoded.settings.picoAspectRatioId)
        assertEquals("3:4", decoded.settings.proAspectRatioId)

        // 2. 清洗合法值与损坏值
        val sanitizedValid = CameraPreferenceContract.sanitizeCameraPreferences(
            CameraPreferenceSnapshot(
                picoAspectRatioId = " 16:9 ",
                proAspectRatioId = " 4 : 3 ",
            ),
        )
        assertEquals("16:9", sanitizedValid.picoAspectRatioId)
        assertEquals("4:3", sanitizedValid.proAspectRatioId)

        val sanitizedCorrupted = CameraPreferenceContract.sanitizeCameraPreferences(
            CameraPreferenceSnapshot(
                picoAspectRatioId = "BROKEN_RATIO",
                proAspectRatioId = "",
            ),
        )
        assertEquals("1:1", sanitizedCorrupted.picoAspectRatioId)
        assertEquals("3:4", sanitizedCorrupted.proAspectRatioId)

        // 3. 变更判重：仅画幅变化返回 true，空白等价返回 false
        val base = CameraPreferenceSnapshot(picoAspectRatioId = "1:1", proAspectRatioId = "3:4")
        assertFalse(
            CameraPreferenceContract.hasMeaningfulPreferenceChange(
                base,
                base.copy(picoAspectRatioId = " 1:1 ", proAspectRatioId = " 3:4 "),
            ),
        )
        assertTrue(
            CameraPreferenceContract.hasMeaningfulPreferenceChange(
                base,
                base.copy(picoAspectRatioId = "16:9"),
            ),
        )
        assertTrue(
            CameraPreferenceContract.hasMeaningfulPreferenceChange(
                base,
                base.copy(proAspectRatioId = "4:3"),
            ),
        )

        // 4. 冷启动恢复保留持久画幅并复位瞬时 EV / MF
        val initial = CameraPreferenceContract.resolveNextSessionInitialState(
            CameraPreferenceSnapshot(picoAspectRatioId = "4:3", proAspectRatioId = "16:9"),
        )
        assertEquals("4:3", initial.picoAspectRatioId)
        assertEquals("16:9", initial.proAspectRatioId)
        assertEquals(0.0f, initial.initialExposureEv, 0.0001f)
        assertFalse(initial.initialManualFocusEnabled)
    }

    @Test
    fun museumFrameAspectContract_mapsAllFourCameraAspectRatiosToExactExifLabels() {
        for (ratio in CameraAspectRatio.entries) {
            val crop = CameraAspectRatioContract.computeWysiwygCropRect(3000, 4000, ratio)
            val aspectClass = MuseumFrameAspectContract.classifyAspectRatio(crop[2].toFloat() / crop[3].toFloat())
            val badgeLabel = MuseumFrameAspectContract.formatAspectBadgeLabel(aspectClass)
            assertEquals(
                "博物馆 EXIF 铭牌画幅标签必须精准匹配 ${ratio.label}",
                ratio.label,
                badgeLabel,
            )

            val fitted = MuseumFrameAspectContract.computeFittedFrameGeometry(
                maxWidthDp = 320f,
                maxHeightDp = 420f,
                naturalWidthPx = crop[2],
                naturalHeightPx = crop[3],
            )
            assertTrue("装裱宽必须落在容器内", fitted.widthDp > 0f && fitted.widthDp <= 320.01f)
            assertTrue("装裱高必须落在容器内", fitted.heightDp > 0f && fitted.heightDp <= 420.01f)
        }
    }

    @Test
    fun staticRedlineAudit_zeroFadePrimitivesZeroPicoSapphireTextAndDynamicPipelineWired() {
        val projectRoot = locateProjectRoot()
        val auditedFiles = listOf(
            "app/src/main/java/com/lifecamera/app/ui/camera/CameraAspectRatioContract.kt",
            "app/src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt",
            "app/src/main/java/com/lifecamera/app/ui/camera/CameraHardwareSession.kt",
            "app/src/main/java/com/lifecamera/app/data/CameraPreferenceContract.kt",
            "app/src/main/java/com/lifecamera/app/data/PhotoStorage.kt",
            "app/src/main/java/com/lifecamera/app/data/DualPhotoCompositor.kt",
        )
        val forbiddenTokens = listOf("fadeIn(", "fadeOut(", "Crossfade(")
        for (relPath in auditedFiles) {
            val file = File(projectRoot, relPath)
            assertTrue("源码文件应存在: $relPath", file.exists())
            val src = file.readText()
            for (token in forbiddenTokens) {
                assertFalse("$relPath 严禁引入禁用淡入淡出原语 $token", src.contains(token))
            }
        }

        // 确认 Pico 蓝宝石取景框内部零文字红线
        val sapphireFile = File(
            projectRoot,
            "app/src/main/java/com/lifecamera/app/ui/camera/PicoCamPortableOverlay.kt",
        )
        val sapphireSrc = sapphireFile.readText()
        val fnStart = sapphireSrc.indexOf("internal fun PicoSapphireViewfinderOverlay(")
        assertTrue("应存在 PicoSapphireViewfinderOverlay", fnStart >= 0)
        assertFalse(
            "PicoSapphireViewfinderOverlay 严禁渲染任何 Text(",
            sapphireSrc.substring(fnStart).contains("Text("),
        )

        // 确认单/双摄成片管线与双形态切换按钮均已接入动态画幅契约
        val hostSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertTrue("DualFormCameraHost 必须挂载 Pico 画幅胶囊钮", hostSrc.contains("PicoAspectRatioCapsuleButton("))
        assertTrue("DualFormCameraHost 必须挂载 Pro 画幅切换钮", hostSrc.contains("ProAspectRatioToggleButton("))
        assertTrue(
            "DualFormCameraHost 必须使用 CameraAspectRatioContract.computeViewfinderBounds",
            hostSrc.contains("CameraAspectRatioContract.computeViewfinderBounds("),
        )
        assertTrue(
            "DualFormCameraHost 拍照必须读取 session.activeAspectRatio",
            hostSrc.contains("session.activeAspectRatio(inProMode = inPro)"),
        )
    }

    private fun locateProjectRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return if (File(cwd, "app/src/main/java").exists()) cwd else cwd.parentFile ?: cwd
    }
}
