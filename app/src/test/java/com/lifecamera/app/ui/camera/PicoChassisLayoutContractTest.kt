package com.lifecamera.app.ui.camera

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PicoChassisLayoutContractTest {

    @Test
    fun computePicoChassisGeometry_mainstreamPhones_zeroOverlapAndSlimWell() {
        val devices = listOf(
            Triple(360f, 448f, 24f), // 360x800 (56% 预算)
            Triple(390f, 472f, 24f), // 390x844
            Triple(412f, 512f, 24f), // 412x915
            Triple(360f, 800f, 24f), // 传入整屏高度亦保持紧凑比例
            Triple(390f, 844f, 34f), // 全面屏手势条
            Triple(412f, 915f, 48f), // 三键导航栏
        )

        for ((w, availH, bottomInset) in devices) {
            val g = PicoChassisLayoutContract.computePicoChassisGeometry(
                screenWidthDp = w,
                availableHeightDp = availH,
                bottomInsetDp = bottomInset,
            )
            assertTrue(
                "主流机型 (${w}x${availH}, inset=$bottomInset) 必须通过防重叠与瘦身胶囊校验: $g",
                PicoChassisLayoutContract.verifyNoOverlapAndSlimWell(g, w),
            )
            assertTrue(
                "取景框底边到凹槽顶边必须 >= 12dp: top=${g.controlWellTopDp}, vfBot=${g.viewfinderBottomDp}",
                g.controlWellTopDp >= g.viewfinderBottomDp + PicoChassisLayoutContract.MIN_GAP_DP - 0.01f,
            )
            assertTrue(
                "瘦身胶囊凹槽宽度必须在 216..268dp 且 <= 屏宽 72%: wellW=${g.controlWellWidthDp}, screenW=$w",
                g.controlWellWidthDp in 216f..268f && g.controlWellWidthDp <= w * 0.72f + 0.01f,
            )
            assertTrue(
                "凹槽底边必须严格高于底部安全区: wellBot=${g.controlWellBottomDp}, limit=${availH - bottomInset}",
                g.controlWellBottomDp <= availH - bottomInset + 0.01f,
            )
            assertTrue(
                "1:1 取景框必须严格位于机身水平边界之内: vf=${g.viewfinderSizeDp}, w=$w",
                g.viewfinderSizeDp <= g.chassisWidthDp - 16f,
            )
        }
    }

    @Test
    fun computePicoChassisGeometry_compact320x640AndHighNavBar_zeroOverlapAndSafeInset() {
        val compactCases = listOf(
            Triple(320f, 358f, 24f), // 320x640 标准导航栏
            Triple(320f, 358f, 48f), // 320x640 三键高导航栏
            Triple(360f, 420f, 64f), // 360dp 超高底部导航栏
            Triple(360f, 400f, 112f), // 极端底部安全区
        )

        for ((w, availH, bottomInset) in compactCases) {
            val g = PicoChassisLayoutContract.computePicoChassisGeometry(
                screenWidthDp = w,
                availableHeightDp = availH,
                bottomInsetDp = bottomInset,
            )
            assertTrue(
                "小屏/高导航栏 (${w}x${availH}, inset=$bottomInset) 必须零重叠且保持瘦身凹槽: $g",
                PicoChassisLayoutContract.verifyNoOverlapAndSlimWell(g, w),
            )
            assertTrue(
                "小屏/高导航栏下凹槽顶边仍需 >= 取景框底边 + 12dp: $g",
                g.controlWellTopDp >= g.viewfinderBottomDp + 12f - 0.01f,
            )
            assertTrue(
                "小屏/高导航栏下凹槽底边不得侵入底部安全区: wellBot=${g.controlWellBottomDp}, limit=${availH - bottomInset}",
                g.controlWellBottomDp <= availH - bottomInset + 0.01f,
            )
        }
    }

    @Test
    fun computePicoChassisGeometry_nanAndNegativeInputs_safelySanitized() {
        val invalidCases = listOf(
            Triple(Float.NaN, 440f, 24f),
            Triple(390f, Float.NaN, 24f),
            Triple(390f, 440f, Float.NaN),
            Triple(-100f, -200f, -50f),
            Triple(0f, 0f, Float.POSITIVE_INFINITY),
        )

        for ((w, availH, inset) in invalidCases) {
            val g = PicoChassisLayoutContract.computePicoChassisGeometry(w, availH, inset)
            assertTrue(
                "非法输入 ($w, $availH, $inset) 必须安全回退为合法零重叠几何: $g",
                PicoChassisLayoutContract.verifyNoOverlapAndSlimWell(g, g.chassisWidthDp),
            )
        }
    }

    @Test
    fun verifyNoOverlapAndSlimWell_rejectsOverlapAndFullWidthWell() {
        val valid = PicoChassisLayoutContract.computePicoChassisGeometry(390f, 472f, 24f)
        assertTrue(PicoChassisLayoutContract.verifyNoOverlapAndSlimWell(valid, 390f))

        // 模拟旧版重叠：凹槽顶边侵入取景框底边
        val overlapping = valid.copy(controlWellTopDp = valid.viewfinderBottomDp + 4f)
        assertFalse(PicoChassisLayoutContract.verifyNoOverlapAndSlimWell(overlapping, 390f))

        // 模拟旧版拉满全宽的肥厚 CNC 凹槽（> 72% 屏宽且 > 268dp）
        val fatWell = valid.copy(controlWellWidthDp = 354f)
        assertFalse(PicoChassisLayoutContract.verifyNoOverlapAndSlimWell(fatWell, 390f))

        // 模拟 NaN 污染
        val nanWell = valid.copy(gapDp = Float.NaN)
        assertFalse(PicoChassisLayoutContract.verifyNoOverlapAndSlimWell(nanWell, 390f))
    }

    @Test
    fun modifiedUiSources_strictlyZeroFadeInFadeOutCrossfade() {
        val projectRoot = locateProjectRoot()
        val files = listOf(
            "app/src/main/java/com/lifecamera/app/ui/camera/PicoChassisLayoutContract.kt",
            "app/src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt",
            "app/src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "app/src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt",
        )
        val forbiddenTokens = listOf("fadeIn(", "fadeOut(", "Crossfade(")
        for (relPath in files) {
            val file = File(projectRoot, relPath)
            assertTrue("源码文件应存在: $relPath", file.exists())
            val content = file.readText()
            for (token in forbiddenTokens) {
                assertFalse(
                    "源码 $relPath 严禁引入禁用淡入淡出原语 $token",
                    content.contains(token),
                )
            }
        }
    }

    private fun locateProjectRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return if (File(cwd, "app/src/main/java").exists()) cwd else cwd.parentFile ?: cwd
    }
}
