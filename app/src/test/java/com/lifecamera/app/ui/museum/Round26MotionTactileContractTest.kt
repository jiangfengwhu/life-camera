package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第二十六轮（Batch 7 第 2 轮：零重组动效与触觉精修专项）契约与单元测试：
 * 1. 验证 PostcardCassetteTapeDeck 内部物理按键按压弹簧（pressOffsetYState、keyScaleState）
 *    与明信片背面「编辑 / 完成」胶囊按压弹簧（editPillPressScaleState）均改为保留 State 对象引用，
 *    并在 Modifier.graphicsLayer 阶段延迟读取 .value（60fps 零重组）；
 * 2. 验证背面「编辑 / 完成」胶囊补齐差异化释放触觉：进入编辑触发 HapticCue.CLICK，完成退出触发 HapticCue.CONFIRM，
 *    与按下上升沿 HapticCue.TICK 形成清晰的双态物理确认闭环；
 * 3. 验证 MuseumExhibitDetailScreen 顶层 Composable 绝不直接读取 WindowInsets.ime，
 *    软键盘上抬读取收敛至独立轻量作用域 BackEditImeLiftObserver（仅在 isShowingBackFace && isBackEditing 时读取，
 *    静态只读态严格 0.dp / 0f 位移与零额外计算，上限 96.dp），并延迟至 graphicsLayer 读取；
 * 4. 验证 DualFormCameraHost 顶部「相机 | 相册」双模切换胶囊标签项（PicoModeTabItem）具备 0.95f 按压弹簧
 *    （State<Float> 延迟至 graphicsLayer 读取零重组）与两段式机械触觉（按下上升沿 TICK → 释放切换 CLICK）；
 * 5. 验证严守零新增 Compose Canvas、零禁用转场红线及离线 PBR 总资产 < 2 MB。
 */
class Round26MotionTactileContractTest {

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun readSource(relativePath: String): String {
        val appRoot = resolveAppRoot()
        val file = File(appRoot, relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    @Test
    fun cassetteKeysAndEditPillDeferSpringReadsToGraphicsLayerWithDifferentiatedReleaseHaptics() {
        val deckSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")

        // 1. 背面「编辑 / 完成」胶囊：移除 by 委托，保留 State<Float> 并在 graphicsLayer 延迟读取 .value
        assertFalse(
            "编辑/完成胶囊不得再使用 by animateFloatAsState 委托触发重组",
            deckSrc.contains("val editPillPressScale by animateFloatAsState("),
        )
        assertTrue(
            "编辑/完成胶囊须保留 editPillPressScaleState 引用并在 graphicsLayer 阶段延迟读取 .value",
            deckSrc.contains("val editPillPressScaleState = animateFloatAsState(") &&
                deckSrc.contains("val pressScale = editPillPressScaleState.value") &&
                deckSrc.contains("scaleX = pressScale") &&
                deckSrc.contains("scaleY = pressScale"),
        )
        // 2. 背面「编辑 / 完成」胶囊：按下上升沿 TICK + 释放差异化触觉（进入编辑 CLICK / 完成退出 CONFIRM）
        assertTrue(
            "编辑/完成胶囊须在按下上升沿触发 TICK，并在释放时区分进入编辑(CLICK)与完成退出(CONFIRM)",
            deckSrc.contains("if (isEditPillPressed) tactile?.haptic(HapticCue.TICK)") &&
                deckSrc.contains("tactile?.haptic(if (isBackEditing) HapticCue.CONFIRM else HapticCue.CLICK)"),
        )

        // 3. 磁带三键（CassetteTactileButton）：移除 by 委托，保留 State<Dp>/State<Float> 并在 graphicsLayer 延迟读取
        assertFalse(
            "磁带按键不得再使用 by animateDpAsState 委托触发重组",
            deckSrc.contains("val pressOffsetY by animateDpAsState("),
        )
        assertFalse(
            "磁带按键不得再使用 by animateFloatAsState 委托触发重组",
            deckSrc.contains("val keyScale by animateFloatAsState("),
        )
        assertTrue(
            "磁带按键须保留 pressOffsetYState 与 keyScaleState 并在 graphicsLayer 延迟读取 .value",
            deckSrc.contains("val pressOffsetYState = animateDpAsState(") &&
                deckSrc.contains("val keyScaleState = animateFloatAsState(") &&
                deckSrc.contains("translationY = pressOffsetYState.value.toPx()") &&
                deckSrc.contains("val s = keyScaleState.value") &&
                deckSrc.contains("scaleX = s") &&
                deckSrc.contains("scaleY = s"),
        )
    }

    @Test
    fun backEditImeReadingIsIsolatedOutsideTopLevelDetailScreen() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        val observerStart = detailSrc.indexOf("private fun BackEditImeLiftObserver(")
        val detailStart = detailSrc.indexOf("fun MuseumExhibitDetailScreen(")
        assertTrue("应存在轻量隔离作用域 BackEditImeLiftObserver", observerStart > 0)
        assertTrue("应存在顶层 MuseumExhibitDetailScreen 定义", detailStart > observerStart)

        val observerBlock = detailSrc.substring(observerStart, detailStart)
        val detailBody = detailSrc.substring(detailStart)

        // 顶层 MuseumExhibitDetailScreen 主体严禁直接读取 WindowInsets.ime
        assertFalse(
            "顶层 MuseumExhibitDetailScreen 主体不得直接读取 WindowInsets.ime",
            detailBody.contains("WindowInsets.ime"),
        )

        // 隔离作用域内仅在 isShowingBackFace && isBackEditing 激活时读取 WindowInsets.ime，否则返回 0.dp
        assertTrue(
            "BackEditImeLiftObserver 须仅在 isShowingBackFace && isBackEditing 时读取 WindowInsets.ime，只读态直接 0.dp",
            observerBlock.contains("val imeBottomDp = if (isShowingBackFace && isBackEditing)") &&
                observerBlock.contains("WindowInsets.ime.getBottom(this).toDp()") &&
                observerBlock.contains("0.dp") &&
                observerBlock.contains(".coerceAtMost(96.dp)") &&
                observerBlock.contains("snapshotFlow { backEditImeLiftDpState.value }"),
        )

        // 顶层通过独立状态与隔离观察器衔接，并在 graphicsLayer 消费位移
        assertTrue(
            "MuseumExhibitDetailScreen 须挂载 BackEditImeLiftObserver 并在 graphicsLayer 消费 backEditImeLiftDpState.value.toPx()",
            detailBody.contains("BackEditImeLiftObserver(") &&
                detailBody.contains("translationY = -backEditImeLiftDpState.value.toPx()"),
        )
    }

    @Test
    fun topCameraAlbumModeTabsUseZeroRecompPressSpringAndTwoStageHaptics() {
        val hostSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt")

        val tabHelperStart = hostSrc.indexOf("private fun PicoModeTabItem(")
        val hostStart = hostSrc.indexOf("fun DualFormCameraHost(")
        assertTrue("应存在顶部双模胶囊独立标签项 PicoModeTabItem", tabHelperStart > 0)
        assertTrue("应存在 DualFormCameraHost 定义", hostStart > tabHelperStart)

        val tabHelperBlock = hostSrc.substring(tabHelperStart, hostStart)
        assertTrue(
            "PicoModeTabItem 须使用 0.95f 按压缩放弹簧，保留 State<Float> 并在 graphicsLayer 阶段延迟读取 .value",
            tabHelperBlock.contains("val pressScaleState = animateFloatAsState(") &&
                tabHelperBlock.contains("targetValue = if (isPressed && enabled) 0.95f else 1f") &&
                tabHelperBlock.contains("val s = pressScaleState.value") &&
                tabHelperBlock.contains("scaleX = s") &&
                tabHelperBlock.contains("scaleY = s"),
        )
        assertTrue(
            "PicoModeTabItem 须在按下上升沿触发 HapticCue.TICK",
            tabHelperBlock.contains("if (isPressed && !wasPressed && enabled)") &&
                tabHelperBlock.contains("tactile.haptic(HapticCue.TICK)"),
        )
        assertFalse(
            "PicoModeTabItem 严禁引入 Compose Canvas",
            tabHelperBlock.contains("Can" + "vas("),
        )

        // 相机与相册两个标签项均接入 PicoModeTabItem 且释放切换触发 HapticCue.CLICK
        val tabsCallStart = hostSrc.indexOf("label = \"相机\"")
        val tabsCallEnd = hostSrc.indexOf("PicoAspectRatioCapsuleButton(", tabsCallStart)
        assertTrue("应存在顶部「相机 | 相册」PicoModeTabItem 调用区", tabsCallStart > 0 && tabsCallEnd > tabsCallStart)
        val tabsCallBlock = hostSrc.substring(tabsCallStart, tabsCallEnd)
        assertTrue(
            "顶部「相机」与「相册」标签项释放切换均须触发 HapticCue.CLICK",
            tabsCallBlock.contains("label = \"相机\"") &&
                tabsCallBlock.contains("label = \"相册\"") &&
                tabsCallBlock.split("tactile.haptic(HapticCue.CLICK)").size >= 3,
        )
    }

    @Test
    fun round26ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val zeroCanvasTargets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        )
        val allModifiedTargets = zeroCanvasTargets + listOf(
            "src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt",
        )
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("

        zeroCanvasTargets.forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose Canvas", src.contains(forbiddenCanvas))
        }
        allModifiedTargets.forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁使用 fadeIn", src.contains(forbiddenFadeIn))
            assertFalse("$relPath 严禁使用 fadeOut", src.contains(forbiddenFadeOut))
            assertFalse("$relPath 严禁使用 Crossfade", src.contains(forbiddenCrossfade))
        }

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "PBR 总资产体积 (${totalPbrBytes / 1024} KB) 须严格小于 2 MB",
            totalPbrBytes in 1L until 2_000_000L,
        )
    }
}
