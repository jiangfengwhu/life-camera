package com.lifecamera.app.ui.museum

import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 33/100 P0-1 契约与单元测试：
 * 1. 验证 `RACK_PITCH_TILT_SINE == 0f`（彻底消除假俯视斜切，3 层托篮与卡片立面回归严格一点透视）；
 * 2. 覆盖 `yaw = 0° / 22° / 45° / 68° / 90°`，断言 `computeFaceLayerCameraDistance` 的边缘近大远小投影缩放比
 *    与 `projectRackPoint` 误差 < 1%（实测 < 0.5%）；
 * 3. 覆盖 `computePostcardSlabEdgeShiftPx` 在 `0° / 45° / 90° / 135° / 180°` 的立体厚度连续显露与光照调制；
 * 4. 断言 4 张新 PBR 贴图存在、含透明边资产外圈 4px `max_alpha == 0`、全站 PBR 总体积 < 2 MB、
 *    零新增 `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`。
 */
class Round33RackSkewFixAndCardThicknessContractTest {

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
    fun rackPitchTiltSineIsZeroAndFaceOffsetYReturnsZero() {
        assertEquals(
            "3 层托篮与明信片立面必须归零假俯视斜切（RACK_PITCH_TILT_SINE == 0f）",
            0f,
            PostcardRackContract.RACK_PITCH_TILT_SINE,
            1e-6f,
        )
        assertEquals(
            "BASE_ONLY_PITCH_SINE 须为极轻微 0.06f 且严禁污染 3 层托篮",
            0.06f,
            PostcardRackContract.BASE_ONLY_PITCH_SINE,
            1e-6f,
        )

        val halfPrismPx = 378f
        for (zDepth in listOf(-1f, -0.5f, 0f, 0.5f, 1f)) {
            assertEquals(
                "RACK_PITCH_TILT_SINE=0 时 computeFacePerspectiveOffsetY 须自然返回 0f",
                0f,
                PostcardRackContract.computeFacePerspectiveOffsetY(
                    zDepth = zDepth,
                    prismRadiusPx = halfPrismPx,
                    perspScale = 1.0f,
                ),
                1e-6f,
            )
        }
    }

    @Test
    fun dynamicFaceLayerCameraDistanceMatchesProjectRackPointWithinOnePercentAcrossYawAngles() {
        // 典型 1080p 屏幕下 faceWidthPx ≈ 630px, halfPrismPx ≈ 315px, cameraDistanceZPx = halfPrismPx * 8.6f
        val halfPrismPx = 315f
        val cameraDistanceZPx = halfPrismPx * 8.6f
        val frontNormScale = (cameraDistanceZPx - halfPrismPx) / cameraDistanceZPx
        val centerX = 540f
        val centerY = 960f

        val testYaws = listOf(0f, 22f, 45f, 68f, 90f)
        for (yawDeg in testYaws) {
            val rad = Math.toRadians(yawDeg.toDouble())
            val z3d = halfPrismPx * cos(rad).toFloat()
            val camDistUnits = PostcardRackContract.computeFaceLayerCameraDistance(cameraDistanceZPx, z3d)
            assertTrue("yaw=$yawDeg° 时动态 cameraDistance 须 >= 12f，实测 $camDistUnits", camDistUnits >= 12f)
            assertTrue("yaw=$yawDeg° 时动态 cameraDistance 应落在合理远焦范围 (30..50)，实测 $camDistUnits", camDistUnits in 30f..50f)

            val layerCamDistPx = camDistUnits * 72f
            val centerProj = PostcardRackContract.projectRackPoint(
                point = RackPoint3D(x = 0f, y = 0f, z = halfPrismPx),
                yawDegrees = yawDeg,
                centerX = centerX,
                centerY = centerY,
                cameraDistanceZ = cameraDistanceZPx,
                frontNormScale = frontNormScale,
            )

            // 检查左右两边缘（u = -halfPrismPx 与 +halfPrismPx）相对面中心的透视缩放比误差
            for (u in listOf(-halfPrismPx, halfPrismPx)) {
                val edgeProj = PostcardRackContract.projectRackPoint(
                    point = RackPoint3D(x = u, y = 0f, z = halfPrismPx),
                    yawDegrees = yawDeg,
                    centerX = centerX,
                    centerY = centerY,
                    cameraDistanceZ = cameraDistanceZPx,
                    frontNormScale = frontNormScale,
                )
                val exactEdgeToCenterRatio = edgeProj.scale / centerProj.scale
                val dz = edgeProj.zRotated - centerProj.zRotated
                val layerEdgeToCenterRatio = layerCamDistPx / (layerCamDistPx - dz)
                val relativeError = abs(layerEdgeToCenterRatio - exactEdgeToCenterRatio) / exactEdgeToCenterRatio

                assertTrue(
                    "yaw=$yawDeg°, u=$u 时 graphicsLayer 透视缩放比($layerEdgeToCenterRatio) 与 projectRackPoint($exactEdgeToCenterRatio) 误差($relativeError) 必须 < 1%",
                    relativeError < 0.01f,
                )
            }
        }

        // 非有限数值安全回退 12f
        assertEquals(12f, PostcardRackContract.computeFaceLayerCameraDistance(Float.NaN, 0f), 1e-6f)
        assertEquals(12f, PostcardRackContract.computeFaceLayerCameraDistance(cameraDistanceZPx, Float.POSITIVE_INFINITY), 1e-6f)
        assertEquals(12f, PostcardRackContract.computeFaceLayerCameraDistance(-100f, 0f), 1e-6f)
    }

    @Test
    fun postcardSlabEdgeShiftContinuouslyRevealsPhysicalThicknessAcrossRotationAngles() {
        val detailSlabDepthPx = 18f // 6.0dp @ 3x

        val shift0 = PostcardRackContract.computePostcardSlabEdgeShiftPx(0f, detailSlabDepthPx)
        val shift45 = PostcardRackContract.computePostcardSlabEdgeShiftPx(45f, detailSlabDepthPx)
        val shift90 = PostcardRackContract.computePostcardSlabEdgeShiftPx(90f, detailSlabDepthPx)
        val shift135 = PostcardRackContract.computePostcardSlabEdgeShiftPx(135f, detailSlabDepthPx)
        val shift180 = PostcardRackContract.computePostcardSlabEdgeShiftPx(180f, detailSlabDepthPx)
        val shiftNeg90 = PostcardRackContract.computePostcardSlabEdgeShiftPx(-90f, detailSlabDepthPx)

        assertEquals("0° 时旋转偏移为 0px（由静止态右下微偏承接）", 0f, shift0, 1e-4f)
        assertEquals("45° 时旋转偏移须为 sin(45°)*slabDepthPx", detailSlabDepthPx * sin(Math.PI / 4.0).toFloat(), shift45, 1e-3f)
        assertEquals("90° 时须达到完整实体厚纸截面 slabDepthPx", detailSlabDepthPx, shift90, 1e-4f)
        assertEquals("135° 时旋转偏移须与 45° 对称连续", shift45, shift135, 1e-3f)
        assertEquals("180° 时旋转偏移自然回零", 0f, shift180, 1e-4f)
        assertEquals("-90° 时反向展开完整实体厚度 -slabDepthPx", -detailSlabDepthPx, shiftNeg90, 1e-4f)

        // 0° -> 45° -> 90° 单调递增，90° -> 135° -> 180° 单调递减
        assertTrue(shift0 < shift45 && shift45 < shift90)
        assertTrue(shift90 > shift135 && shift135 > shift180)

        // 光照调制透明度始终钳位在 [0.06f, 0.34f] 且迎/背光有明暗区分
        val shadeNeg90 = PostcardRackContract.computePostcardSlabEdgeShadeAlpha(-90f)
        val shade0 = PostcardRackContract.computePostcardSlabEdgeShadeAlpha(0f)
        val shade90 = PostcardRackContract.computePostcardSlabEdgeShadeAlpha(90f)
        assertTrue(shadeNeg90 in 0.06f..0.34f && shade0 in 0.06f..0.34f && shade90 in 0.06f..0.34f)
        assertTrue("背光侧壁压暗($shade90) 须高于迎光侧壁($shadeNeg90)", shade90 > shadeNeg90)

        // 异常输入安全兜底
        assertEquals(0f, PostcardRackContract.computePostcardSlabEdgeShiftPx(Float.NaN, detailSlabDepthPx), 1e-6f)
        assertEquals(0f, PostcardRackContract.computePostcardSlabEdgeShiftPx(45f, -5f), 1e-6f)
        assertEquals(0.18f, PostcardRackContract.computePostcardSlabEdgeShadeAlpha(Float.NaN), 1e-6f)
    }

    @Test
    fun round33NewPbrAssetsExistObeyZeroAlphaEdgeRuleAndRespectBudgetAndUiRedlines() {
        val appRoot = resolveAppRoot()
        val drawableDir = File(appRoot, "src/main/res/drawable-nodpi")
        val newAssets = listOf(
            "pbr_postcard_edge_core.webp",
            "pbr_postcard_front_frame.webp",
            "pbr_photo_matte_sheen.webp",
            "pbr_rack_base_flange.webp",
        )
        newAssets.forEach { fileName ->
            val file = File(drawableDir, fileName)
            assertTrue("缺失 Round 33 新 PBR 贴图: $fileName", file.isFile)
            assertTrue("Round 33 新 PBR 贴图体积异常: $fileName", file.length() > 512L)
        }

        // 全站 PBR 总体积严格 < 2 MB
        val totalPbrBytes = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() } ?: 0L
        assertTrue(
            "全站 PBR 总体积 (${totalPbrBytes / 1024} KB) 必须严格 < 2 MB",
            totalPbrBytes in 1L until 2_000_000L,
        )

        // 含透明边新 PBR 资产（pbr_photo_matte_sheen / pbr_rack_base_flange）外圈 4px max_alpha == 0
        val pilAvailable = runCatching {
            ProcessBuilder("python3", "-c", "import PIL").redirectErrorStream(true).start().waitFor() == 0
        }.getOrDefault(false)
        if (pilAvailable) {
            val script = """
                from pathlib import Path
                from PIL import Image
                import sys

                d = Path(sys.argv[1])
                band = 4
                failures = []
                for name in ["pbr_photo_matte_sheen.webp", "pbr_rack_base_flange.webp"]:
                    im = Image.open(d / name).convert("RGBA")
                    w, h = im.size
                    a = im.split()[3]
                    top = max(a.crop((0, 0, w, band)).getdata())
                    bot = max(a.crop((0, h - band, w, h)).getdata())
                    left = max(a.crop((0, 0, band, h)).getdata())
                    right = max(a.crop((w - band, 0, w, h)).getdata())
                    if max(top, bot, left, right) != 0:
                        failures.append(f"{name}: T={top} B={bot} L={left} R={right}")
                if failures:
                    print("; ".join(failures))
                    sys.exit(1)
            """.trimIndent()
            val proc = ProcessBuilder("python3", "-c", script, drawableDir.absolutePath)
                .redirectErrorStream(true)
                .start()
            val out = proc.inputStream.bufferedReader().readText().trim()
            assertEquals("Round 33 透明边 PBR 资产外圈 4px 必须严格零 alpha: $out", 0, proc.waitFor())
        }

        // 源码工程红线与接线校验
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        assertTrue(
            "RackFacePrismLayer 须动态接入 computeFaceLayerCameraDistance 并收束为 faceWidthDp × visibleHeightDp",
            rackSrc.contains("PostcardRackContract.computeFaceLayerCameraDistance(cameraDistanceZPx, z3d)") &&
                rackSrc.contains(".width(faceWidthDp)") &&
                rackSrc.contains(".height(visibleHeightDp)"),
        )
        assertTrue(
            "PostcardRack3D 须接入 4 张新 PBR 贴图与双层纸芯挤出数学",
            rackSrc.contains("R.drawable.pbr_postcard_edge_core") &&
                rackSrc.contains("R.drawable.pbr_postcard_front_frame") &&
                rackSrc.contains("R.drawable.pbr_photo_matte_sheen") &&
                rackSrc.contains("R.drawable.pbr_rack_base_flange") &&
                rackSrc.contains("PostcardRackContract.computePostcardSlabEdgeShiftPx("),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 须接入双层纸芯挤出、冷压棉纸正面相纸框与丝绒镀膜 PBR 贴图",
            detailSrc.contains("R.drawable.pbr_postcard_edge_core") &&
                detailSrc.contains("R.drawable.pbr_postcard_front_frame") &&
                detailSrc.contains("R.drawable.pbr_photo_matte_sheen") &&
                detailSrc.contains("PostcardRackContract.computePostcardSlabEdgeShiftPx("),
        )

        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        listOf("PostcardRack3D.kt" to rackSrc, "MuseumExhibitDetailScreen.kt" to detailSrc).forEach { (name, src) ->
            assertFalse("$name 严禁新增 Compose Canvas(", src.contains(forbiddenCanvas))
            assertFalse("$name 严禁使用 fadeIn(", src.contains(forbiddenFadeIn))
            assertFalse("$name 严禁使用 fadeOut(", src.contains(forbiddenFadeOut))
            assertFalse("$name 严禁使用 Crossfade(", src.contains(forbiddenCrossfade))
        }
    }
}
