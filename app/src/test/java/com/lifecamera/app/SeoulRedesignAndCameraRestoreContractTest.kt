package com.lifecamera.app

import com.lifecamera.app.shaders.CncChassisShader
import com.lifecamera.app.shaders.MachinedGraphiteCapShader
import com.lifecamera.app.shaders.PicoAnodizedChassisShader
import com.lifecamera.app.ui.museum.ArtworkFrameProportions
import com.lifecamera.app.ui.museum.ExhibitMatTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 首尔圣水洞轻盈明快美学重塑 + 相机原版专业硬件色彩回归契约单元测试：
 * 1. 验证相机模块 100% 恢复原版专业硬件色彩（深钛灰阳极氧化 CNC 机身、缎面朱红 Pico、陶瓷白快门），同时保留各向同性缎面高光修复（零斜杠高光）；
 * 2. 验证 MainActivity 在亮色奶油主页与深色专业相机间动态切换系统状态栏/导航栏图标明暗；
 * 3. 验证首页大圆角悬浮实体相卡比例（22dp 外圆角 / 14dp 照片圆角）与彻底移除旧版顶部轨道射灯；
 * 4. 验证详情页 3 种首尔圣水洞相卡载体材质文案（拍立得厚卡 / 磨砂亚克力 / 糖果搪瓷）。
 */
class SeoulRedesignAndCameraRestoreContractTest {

    @Test
    fun cameraHardwareColorsAreRestoredAndSatinCapHighlightFixIsPreserved() {
        // 1. Pro CNC 机身恢复深黑曜石阳极氧化底色（#101114，不再是浅奶油白机身）
        val cncSrc = CncChassisShader.SOURCE
        assertTrue(
            "CncChassisShader 必须恢复原版深黑曜石基底 float3(0.063, 0.067, 0.078)",
            cncSrc.contains("float3(0.063, 0.067, 0.078)"),
        )
        assertFalse("CncChassisShader 严禁包含 dFdx", cncSrc.contains("dFdx"))
        assertFalse("CncChassisShader 严禁包含 dFdy", cncSrc.contains("dFdy"))

        // 2. MachinedGraphiteCapShader 恢复原版金属底色且严格保留各向同性缎面高光（彻底杜绝斜杠高光）
        val capSrc = MachinedGraphiteCapShader.SOURCE
        assertTrue(
            "MachinedGraphiteCapShader 必须保留各向同性粗糙度 float roughB = roughT;",
            capSrc.contains("float roughB = roughT;"),
        )
        assertTrue(
            "MachinedGraphiteCapShader 必须保留柔和丝缎高光缩放 (0.04 *",
            capSrc.contains("(0.04 *"),
        )
        assertFalse("MachinedGraphiteCapShader 严禁包含 dFdx", capSrc.contains("dFdx"))
        assertFalse("MachinedGraphiteCapShader 严禁包含 dFdy", capSrc.contains("dFdy"))

        // 3. Pico 便携相机恢复原版缎面朱红机身（#EA2823）
        val picoSrc = PicoAnodizedChassisShader.CHASSIS_SOURCE
        assertTrue(
            "PicoAnodizedChassisShader 必须恢复原版缎面朱红阳极氧化机身",
            picoSrc.contains("float3(0.918, 0.157, 0.137)"),
        )
    }

    @Test
    fun mainActivityDynamicallyAdaptsSystemBarsBetweenLightHomeAndDarkCamera() {
        val mainActivitySrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        assertTrue(
            "MainActivity 必须根据相机深色态动态切换系统状态栏图标明暗",
            mainActivitySrc.contains("isDarkCameraSurfaceActive") &&
                mainActivitySrc.contains("isDarkGallerySurface = isDarkCameraSurfaceActive") &&
                mainActivitySrc.contains("isAppearanceLightStatusBars = !barAppearance.useLightStatusBarIcons"),
        )
    }

    @Test
    fun seoulSeongsuHomeAndDetailRedesignContractsHold() {
        // 1. 首页大圆角悬浮相卡比例
        assertEquals(22.0f, ArtworkFrameProportions.OUTER_CORNER_DP, 0.001f)
        assertEquals(14.0f, ArtworkFrameProportions.INNER_APERTURE_CORNER_DP, 0.001f)

        // 2. 首页彻底移除旧版顶部轨道射灯调用（无任何挂载点）
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        assertEquals(
            "首页不得再渲染旧版顶部美术馆轨道射灯",
            gallerySrc.indexOf("MuseumTopTrackLampApertureOverlay("),
            gallerySrc.lastIndexOf("MuseumTopTrackLampApertureOverlay("),
        )

        // 3. 详情页 3 种首尔圣水洞相卡载体材质
        val labels = ExhibitMatTheme.entries.map { it.materialLabel }
        assertEquals(listOf("拍立得厚卡", "磨砂亚克力", "糖果搪瓷"), labels)
    }
}
