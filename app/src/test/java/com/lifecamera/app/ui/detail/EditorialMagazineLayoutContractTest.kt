package com.lifecamera.app.ui.detail

import com.lifecamera.app.data.PhotoExifSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第 50 轮高级杂志风照片详情页排版契约与源码红线回归单元测试。
 */
class EditorialMagazineLayoutContractTest {

    @Test
    fun formatPlateNumberFormatsZeroBasedAndGuardsNegative() {
        assertEquals("PLATE 01", EditorialMagazineLayoutContract.formatPlateNumber(0))
        assertEquals("PLATE 01", EditorialMagazineLayoutContract.formatPlateNumber(-5))
        assertEquals("PLATE 09", EditorialMagazineLayoutContract.formatPlateNumber(8))
        assertEquals("PLATE 10", EditorialMagazineLayoutContract.formatPlateNumber(9))
        assertEquals("PLATE 100", EditorialMagazineLayoutContract.formatPlateNumber(99))
    }

    @Test
    fun formatIssueFractionAndRunningHeadClampSafely() {
        assertEquals("01 / 03", EditorialMagazineLayoutContract.formatIssueFraction(0, 3))
        assertEquals("03 / 03", EditorialMagazineLayoutContract.formatIssueFraction(2, 3))
        assertEquals("03 / 03", EditorialMagazineLayoutContract.formatIssueFraction(99, 3))
        assertEquals("01 / 01", EditorialMagazineLayoutContract.formatIssueFraction(-1, 0))
        assertEquals("NO. 01 / 03", EditorialMagazineLayoutContract.formatRunningHeadIssue(0, 3))
        assertEquals("NO. 12 / 24", EditorialMagazineLayoutContract.formatRunningHeadIssue(11, 24))
    }

    @Test
    fun buildEditorialColophonRowsProducesFourPrecisionRows() {
        val snapshot = PhotoExifSnapshot(
            focalLengthMm = "24mm",
            aperture = "f/4.0",
            shutterSpeed = "1/100s",
            iso = "ISO 200",
            cameraModel = "Pixel 9 Pro",
            resolution = "960 × 960",
            captureDateTime = "2026.12.29 18:30",
        )
        val rows = EditorialMagazineLayoutContract.buildEditorialColophonRows(
            exifSnapshot = snapshot,
            aspectBadgeLabel = "1:1",
            timestampMillis = 1_798_569_000_000L,
            frameMaterialLabel = "黑胡桃木",
            naturalWidthPx = 960,
            naturalHeightPx = 960,
        )

        assertEquals(4, rows.size)
        assertEquals("光学", rows[0].label)
        assertEquals("OPTICS", rows[0].technicalTag)
        assertEquals("24mm · f/4.0 · 1/100s · ISO 200", rows[0].value)

        assertEquals("画幅", rows[1].label)
        assertEquals("FORMAT", rows[1].technicalTag)
        assertEquals("1:1 · 960×960", rows[1].value)

        assertEquals("时刻", rows[2].label)
        assertEquals("CAPTURED", rows[2].technicalTag)
        assertEquals("2026.12.29 · 18:30", rows[2].value)

        assertEquals("装裱", rows[3].label)
        assertEquals("MOUNTING", rows[3].technicalTag)
        assertEquals("黑胡桃木", rows[3].value)
    }

    @Test
    fun buildEditorialColophonRowsHandlesMissingExifGracefully() {
        val rows = EditorialMagazineLayoutContract.buildEditorialColophonRows(
            exifSnapshot = null,
            aspectBadgeLabel = "3:4",
            timestampMillis = 1_798_569_000_000L,
            frameMaterialLabel = EditorialMagazineLayoutContract.formatFrameMaterialLabel("MATTE_EBONY"),
            naturalWidthPx = 1200,
            naturalHeightPx = 1600,
        )

        assertEquals(4, rows.size)
        assertEquals("原片直出", rows[0].value)
        assertEquals("3:4 · 1200×1600", rows[1].value)
        assertTrue(rows[2].value.matches(Regex("\\d{4}\\.\\d{2}\\.\\d{2} · \\d{2}:\\d{2}")))
        assertEquals("阳极黑曜石", rows[3].value)
    }

    @Test
    fun typographySpecAndAsymmetricGridHoldAcrossScreenWidths() {
        val defaultSpec = EditorialMagazineLayoutContract.DefaultTypographySpec
        assertTrue("默认杂志排版规格必须合法", defaultSpec.isValid())
        assertTrue("衬线主标题字号应 >= 26.sp", defaultSpec.headlineSizeSp >= 26f)
        assertTrue("正文行高比应 >= 1.55", defaultSpec.bodyLineHeightRatio >= 1.55f)
        assertTrue("导语行高比应 >= 1.55", defaultSpec.leadLineHeightRatio >= 1.55f)
        assertTrue("左副栏宽比应位于 0.18..0.24", defaultSpec.leftRailRatio in 0.18f..0.24f)

        val invalidHeadlineSpec = EditorialTypographySpec(headlineSizeSp = 20f)
        assertFalse("过小标题字号必须被拒绝", invalidHeadlineSpec.isValid())

        val invalidLineHeightSpec = EditorialTypographySpec(bodySizeSp = 16f, bodyLineHeightSp = 20f)
        assertFalse("过紧行高比必须被拒绝", invalidLineHeightSpec.isValid())

        val testWidths = listOf(320f, 360f, 390f, 412f, 480f, 600f, 840f, Float.NaN, -100f)
        for (width in testWidths) {
            val metrics = EditorialMagazineLayoutContract.computeSpreadGridMetrics(width)
            assertTrue("左副栏宽比必须在 0.18..0.24 区间 (width=$width): ${metrics.leftRailRatio}", metrics.leftRailRatio in 0.18f..0.24f)
            assertTrue("右侧内容栏必须具备充足排印空间 (width=$width)", metrics.rightContentWidthDp >= 120f)
            assertTrue("左右页边距必须 >= 20dp (width=$width)", metrics.horizontalMarginDp >= 20f)
        }
    }

    @Test
    fun copyGuardDetectsForbiddenTermsAndPassesCleanEditorialCopy() {
        assertTrue(
            EditorialMagazineLayoutContract.validateEditorialCopy("海风吹过窗台，光线刚好落在桌角。").isEmpty(),
        )
        assertTrue(
            EditorialMagazineLayoutContract.validateEditorialCopy(EditorialMagazineLayoutContract.EMPTY_NOTE_HINT).isEmpty(),
        )
        assertFalse(
            EditorialMagazineLayoutContract.validateEditorialCopy("评分 95/100").isEmpty(),
        )
        assertFalse(
            EditorialMagazineLayoutContract.validateEditorialCopy("这是第一次拍到日落").isEmpty(),
        )
    }

    @Test
    fun staticSourceAuditVerifiesEditorialRedesignAndPreservedCapabilities() {
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        val contractSrc = File("src/main/java/com/lifecamera/app/ui/detail/EditorialMagazineLayoutContract.kt").readText()

        // 1. 零卡片、零渐隐、零禁用词红线审计
        val violations = EditorialMagazineLayoutContract.auditNoCardAndNoFadeSource(detailSrc)
        assertTrue("MuseumExhibitDetailScreen 不得包含任何红线违规: $violations", violations.isEmpty())
        assertTrue("EditorialMagazineLayoutContract 不得包含任何红线违规", EditorialMagazineLayoutContract.auditNoCardAndNoFadeSource(contractSrc).isEmpty())

        // 2. 高级杂志风核心架构接入确认
        assertTrue("必须接入 EditorialMagazineLayoutContract", detailSrc.contains("EditorialMagazineLayoutContract"))
        assertTrue("主标题必须使用 FontFamily.Serif 衬线体", detailSrc.contains("FontFamily.Serif"))
        assertTrue("必须采用纯黑 #010102 底纸", detailSrc.contains("0xFF010102"))
        assertTrue("必须使用 0.5.dp 建筑级分割线", detailSrc.contains("EditorialHairlineRule"))
        assertTrue("必须包含非对称杂志跨页区", detailSrc.contains("AsymmetricEditorialSpreadSection"))
        assertTrue("必须包含顶部杂志眉标栏 Running Head", detailSrc.contains("EditorialRunningHead"))
        assertTrue("必须使用无框 BasicTextField 原地编辑", detailSrc.contains("BasicTextField("))
        assertFalse("严禁使用 OutlinedTextField 方框", detailSrc.contains("OutlinedTextField("))
        assertFalse("必须彻底移除旧版横/竖版切换控件", detailSrc.contains("EditorialLayoutSegmentedToggle"))
        assertFalse("必须彻底移除旧版深灰堆叠卡片底色 GalleryCardSurface", detailSrc.contains("GalleryCardSurface"))

        // 3. 完整保留全部既有核心能力
        assertTrue("必须保留共享元素入场", detailSrc.contains("isSharedTransitionEntering = true"))
        assertTrue("必须保留光学放大镜契约", detailSrc.contains("ExhibitLoupeContract.computeDoubleTapTarget(") && detailSrc.contains("ExhibitLoupeContract.computePinchUpdate("))
        assertTrue("必须保留左右滑切页契约", detailSrc.contains("ExhibitPagerGestureContract.canStartHorizontalSwipe(") && detailSrc.contains("ExhibitPagerGestureContract.decideSwipeAction("))
        assertTrue("必须保留下拉弹性退回画廊", detailSrc.contains("ExhibitLoupeContract.computePullToDismissFeedback("))
        assertTrue("必须保留 3 材质 3D 画框色票切换", detailSrc.contains("ExhibitFrameMaterialSwatchRow("))
        assertTrue("必须保留 MediaStore 存入系统相册", detailSrc.contains("PhotoStorage.exportPhotoToSystemGallery("))
        assertTrue("必须保留 FileProvider 分享", detailSrc.contains("PhotoStorage.createShareablePhotoUri("))
        assertTrue("必须保留可撤销移出画廊回调", detailSrc.contains("onDeleteRecord"))
        assertTrue("必须保留 TalkBack 语义与 >= 48dp 热区", detailSrc.contains("minimumInteractiveComponentSize()") && detailSrc.contains("AccessibilitySemanticsContract"))
        assertTrue("顶栏期号必须严格锚定 Alignment.Center 并受限于安全宽", detailSrc.contains("Alignment.CenterStart") && detailSrc.contains("Alignment.CenterEnd") && detailSrc.contains("computeRunningHeadCenterMaxWidthDp("))
    }

    @Test
    fun colophonOpticsSanitizesTinyUncalibratedFocalLengthAndPreventsTrailingOrphanDot() {
        // 1. 过滤模拟器异常 1mm 与 < 8mm 未校准物理焦段
        assertEquals(null, com.lifecamera.app.data.PhotoExifContract.formatFocalLength(rawFocalLength35mm = null, rawFocalLengthMm = 1.0))
        assertEquals(null, com.lifecamera.app.data.PhotoExifContract.formatFocalLength(rawFocalLength35mm = 1, rawFocalLengthMm = 1.0))
        assertEquals(null, com.lifecamera.app.data.PhotoExifContract.sanitizeColophonFocalLength("1mm"))
        assertEquals(null, com.lifecamera.app.data.PhotoExifContract.sanitizeColophonFocalLength("4.2mm"))
        assertEquals(null, com.lifecamera.app.data.PhotoExifContract.sanitizeColophonFocalLength("7.9mm"))
        assertEquals("8mm", com.lifecamera.app.data.PhotoExifContract.sanitizeColophonFocalLength("8mm"))
        assertEquals("35mm", com.lifecamera.app.data.PhotoExifContract.sanitizeColophonFocalLength("35mm"))

        // 2. 模拟器典型 EXIF（1mm · f/4.0 · 1/100s · ISO 200）：必须剔除 1mm 并自动两行分组，绝无行尾悬孤中点
        val emulatorSnapshot = PhotoExifSnapshot(
            focalLengthMm = "1mm",
            aperture = "f/4.0",
            shutterSpeed = "1/100s",
            iso = "ISO 200",
            resolution = "960 × 960",
        )
        val emulatorRows = EditorialMagazineLayoutContract.buildEditorialColophonRows(
            exifSnapshot = emulatorSnapshot,
            aspectBadgeLabel = "1:1",
            timestampMillis = 1_798_569_000_000L,
            frameMaterialLabel = "黑胡桃木",
        )
        val emulatorOptics = emulatorRows[0]
        assertFalse("Colophon 光学栏绝不能显示荒谬的 1mm", emulatorOptics.value.contains("1mm"))
        assertEquals("f/4.0 · 1/100s · ISO 200", emulatorOptics.value)
        assertEquals(listOf("f/4.0 · 1/100s", "ISO 200"), emulatorOptics.displayLines)
        for (line in emulatorOptics.displayLines) {
            assertFalse("光学排版行首不得出现悬孤中点: $line", line.trim().startsWith("·"))
            assertFalse("光学排版行尾不得出现悬孤中点: $line", line.trim().endsWith("·"))
        }

        // 3. 完整四项光学参数（35mm · f/4.0 · 1/100s · ISO 200）：自动分为两行对称组合，绝无行尾悬孤中点
        val fourPartLines = EditorialMagazineLayoutContract.formatColophonOpticsLines(
            listOf("35mm", "f/4.0", "1/100s", "ISO 200"),
        )
        assertEquals(listOf("35mm · f/4.0", "1/100s · ISO 200"), fourPartLines)
        for (line in fourPartLines) {
            assertFalse("行尾不得出现悬孤中点: $line", line.trim().endsWith("·"))
        }
    }

    @Test
    fun runningHeadCenterMaxWidthPreventsCollisionAcrossViewports() {
        val standardWidth = EditorialMagazineLayoutContract.computeRunningHeadCenterMaxWidthDp(
            viewportWidthDp = 411f,
            rightActionCount = 3,
            horizontalPaddingDp = 8f,
        )
        assertTrue("标准屏宽下居中期号应具备充足可读宽度: $standardWidth", standardWidth >= 90f)
        assertTrue("标准屏宽下居中期号宽度不得侵入右侧三图标热区", standardWidth <= 411f - 16f - 48f * 3f * 2f)

        val compactWidth = EditorialMagazineLayoutContract.computeRunningHeadCenterMaxWidthDp(
            viewportWidthDp = 320f,
            rightActionCount = 3,
            horizontalPaddingDp = 4f,
        )
        assertTrue("紧凑屏宽下居中期号应回退至安全下限 >= 64dp: $compactWidth", compactWidth >= 64f)

        val editModeWidth = EditorialMagazineLayoutContract.computeRunningHeadCenterMaxWidthDp(
            viewportWidthDp = 411f,
            rightActionCount = 1,
            horizontalPaddingDp = 8f,
        )
        assertTrue("编辑态单图标下中央可用宽度应大于浏览态三图标", editModeWidth > standardWidth)
    }
}
