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

    @Test
    fun fullAppUltraSkeuomorphicMaterialAndCraftContractsHold() {
        // 1. 首页展台 AGSL 着色器包含棉麻经纬纤维法线、午后窗光与陀螺仪动态反光，且零屏幕偏导
        val wallShaderSrc = File("src/main/java/com/lifecamera/app/shaders/MuseumMicroCementWallShader.kt").readText()
        assertTrue(
            "首页展台必须包含棉麻经纬肌理与法线着色",
            wallShaderSrc.contains("warpThread") && wallShaderSrc.contains("cachedGyroWindowSheenBrush"),
        )
        assertFalse("首页展台 AGSL 严禁包含 dFdx", wallShaderSrc.contains("dFdx"))
        assertFalse("首页展台 AGSL 严禁包含 dFdy", wallShaderSrc.contains("dFdy"))

        // 2. 首页相卡载体具备 3D 物理厚度、亚克力折射/磁吸螺丝、搪瓷凸面清漆高光与锯齿和纸胶带
        val frameShaderSrc = File("src/main/java/com/lifecamera/app/shaders/MuseumFramePbrShader.kt").readText()
        val frameUiSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        assertTrue(
            "相卡 PBR 着色器必须具备亚克力 Fresnel 折射与糖果搪瓷清漆高光",
            frameShaderSrc.contains("fresnel") && frameShaderSrc.contains("clearcoat"),
        )
        assertTrue(
            "相卡 UI 必须具备 3D 实体侧边厚度、锯齿和纸胶带与四角机加工一字螺丝",
            frameUiSrc.contains("bottomThicknessPath") && frameUiSrc.contains("zigTooth"),
        )

        // 3. 顶部下拉相册抽屉具备磨砂亚克力看片台导光边与压凹实体相纸整理盘凹槽
        val drawerSrc = File("src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()
        assertTrue(
            "相册抽屉着色器必须具备亚克力厚板导光折射边",
            drawerSrc.contains("sidePiping") && drawerSrc.contains("bottomPiping"),
        )
        assertTrue(
            "相册抽屉照片格必须采用整理盘压凹槽 + 实体厚白边相纸卡",
            drawerSrc.contains("slotBgBrush") && drawerSrc.contains("cardCutEdgeBrush"),
        )

        // 4. 详情页背面棉麻明信片与 Walkman 实体磁带录音机具备纤维起伏、拉丝机身、四角螺丝与物理下沉机械键
        val postcardShaderSrc = File("src/main/java/com/lifecamera/app/shaders/PostcardCottonPaperShader.kt").readText()
        val cassetteSrc = File("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt").readText()
        assertTrue(
            "明信片棉麻着色器必须具备立体纤维法线与压边倒角受光",
            postcardShaderSrc.contains("topLeftCatch") && postcardShaderSrc.contains("botRightShade"),
        )
        assertTrue(
            "实体磁带录音机必须具备四角机加工螺丝、导带轮与物理按压下沉机械开关",
            cassetteSrc.contains("screwCenters") && cassetteSrc.contains("isDepressed") && cassetteSrc.contains("underShadowPath"),
        )
    }
}
