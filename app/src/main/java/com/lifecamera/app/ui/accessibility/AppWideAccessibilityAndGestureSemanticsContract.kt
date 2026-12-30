package com.lifecamera.app.ui.accessibility

import kotlin.math.roundToInt

/**
 * 全应用统一 TalkBack 无障碍语义快照（纯 Kotlin 不可变模型，支持 JVM 单元测试）。
 *
 * @property contentDescription 控件主朗读描述（自然克制的现代中文，严禁为空）
 * @property stateDescription 可选状态朗读描述（如开关态、多选序号、焦距/曝光数值）
 * @property clickActionLabel 可选双击/轻点无障碍动作提示文案
 */
data class AppAccessibilitySemanticSpec(
    val contentDescription: String,
    val stateDescription: String? = null,
    val clickActionLabel: String? = null,
)

/**
 * 首页 3D 画廊自定义无障碍快捷操作标识。
 */
enum class GalleryCustomActionId {
    /** 切换至上一张展品（等效右滑切卡）。 */
    PREVIOUS_EXHIBIT,

    /** 切换至下一张展品（等效左滑切卡）。 */
    NEXT_EXHIBIT,

    /** 打开相机拍摄（等效底部上滑唤起 Pico 相机）。 */
    OPEN_CAMERA,

    /** 打开暗房底片库（等效顶部下拉唤起暗房抽屉）。 */
    OPEN_DARKROOM,

    /** 进入当前展品全屏 iOS Paper 手账编辑（等效点击画框）。 */
    OPEN_JOURNAL,

    /** 一键回溯至最新展品（index 0）。 */
    RETURN_TO_LATEST,
}

/**
 * 首页 3D 画廊自定义无障碍操作规范项（映射至 Compose `CustomAccessibilityAction`）。
 */
data class GalleryCustomActionSpec(
    val id: GalleryCustomActionId,
    val label: String,
)

/**
 * 全应用四大核心场景中文 TalkBack 无障碍语义契约（纯 Kotlin，支持 JVM 单元测试）：
 * 1. **首页 3D 微水泥画廊**（视觉 100% 严守零可见 UI 文字红线）：
 *    - 当前聚焦展品描述（序号/总数、拍摄日期、画幅、手账与显影态，或空馆提示）；
 *    - 完整自定义无障碍快捷操作（左右切卡、打开相机、打开暗房、进入手账编辑、一键回溯最新）；
 * 2. **Pico 与 Pro 双形态相机**：
 *    - 快门、闪光灯、画幅切换、双摄切换、翻转镜头、胶片滤镜滚轮、手动对焦、曝光微调、展开专业相机、下拉关闭回画廊；
 * 3. **暗房底片库**：
 *    - 底片格（含手账墨点标记、多选态序号）、批量导入、取消导入、删除展品与关闭暗房。
 */
object AppAccessibilityLabelSpec {

    const val ACTION_PREVIOUS_EXHIBIT: String = "上一张展品"
    const val ACTION_NEXT_EXHIBIT: String = "下一张展品"
    const val ACTION_OPEN_CAMERA: String = "打开相机拍摄"
    const val ACTION_OPEN_DARKROOM: String = "打开暗房底片库"
    const val ACTION_OPEN_JOURNAL: String = "进入手账编辑"
    const val ACTION_RETURN_TO_LATEST: String = "回到最新展品"
    const val ACTION_CLOSE_DARKROOM: String = "关闭暗房底片库"
    const val ACTION_DELETE_EXHIBIT: String = "移除这张展品"

    // -------------------------------------------------------------------------
    // 一、首页 3D 微水泥画廊（视觉 100% 零文字，无障碍完整语义）
    // -------------------------------------------------------------------------

    /**
     * 构建首页 3D 画廊当前聚焦展品的中文 TalkBack 语义。
     * 当 [totalCount] `<= 0` 时自动回退为空馆提示语义。
     */
    fun galleryFocusedExhibitSemantics(
        index: Int,
        totalCount: Int,
        title: String = "",
        dateLabel: String = "",
        aspectLabel: String = "",
        hasJournalContent: Boolean = false,
        isDeveloping: Boolean = false,
    ): AppAccessibilitySemanticSpec {
        if (totalCount <= 0) {
            return galleryEmptyStageSemantics()
        }
        val safeTotal = totalCount.coerceAtLeast(1)
        val safeIndex = index.coerceIn(0, safeTotal - 1)
        val cleanTitle = title.trim()
        val cleanDate = dateLabel.trim()
        val cleanAspect = aspectLabel.trim()

        val parts = mutableListOf("第 ${safeIndex + 1} 张，共 $safeTotal 张展品")
        if (cleanTitle.isNotEmpty()) {
            parts.add(cleanTitle)
        }
        if (cleanDate.isNotEmpty()) {
            parts.add("拍摄于 $cleanDate")
        }
        if (cleanAspect.isNotEmpty()) {
            parts.add(cleanAspect)
        }
        if (hasJournalContent) {
            parts.add("含手账笔迹")
        }

        val stateParts = mutableListOf<String>()
        if (isDeveloping) {
            stateParts.add("正在显影")
        }
        stateParts.add("双击进入手账编辑")

        return AppAccessibilitySemanticSpec(
            contentDescription = parts.joinToString(separator = "，"),
            stateDescription = stateParts.joinToString(separator = "，"),
            clickActionLabel = ACTION_OPEN_JOURNAL,
        )
    }

    /** 构建首页空展墙（零作品态）的中文 TalkBack 语义（视觉 100% 零文字）。 */
    fun galleryEmptyStageSemantics(): AppAccessibilitySemanticSpec = AppAccessibilitySemanticSpec(
        contentDescription = "无印相机空展厅，暂无展品，轻点画框或上滑开启相机拍摄第一张照片",
        stateDescription = "空展墙",
        clickActionLabel = ACTION_OPEN_CAMERA,
    )

    /**
     * 生成首页 3D 画廊当前焦点所需的自定义无障碍快捷操作清单：
     * - 多张展品时按边界提供「上一张展品」「下一张展品」；
     * - 有展品时提供「进入手账编辑」；
     * - 始终提供「打开相机拍摄」与「打开暗房底片库」，确保无需依赖复杂滑屏手势即可 100% 触达全应用核心入口；
     * - 当可一键回溯时提供「回到最新展品」。
     */
    fun galleryCustomActions(
        currentIndex: Int,
        totalCount: Int,
        canQuickReturn: Boolean = false,
    ): List<GalleryCustomActionSpec> {
        val safeTotal = totalCount.coerceAtLeast(0)
        val actions = mutableListOf<GalleryCustomActionSpec>()
        if (safeTotal > 0) {
            val safeIndex = currentIndex.coerceIn(0, safeTotal - 1)
            if (safeIndex > 0) {
                actions.add(GalleryCustomActionSpec(GalleryCustomActionId.PREVIOUS_EXHIBIT, ACTION_PREVIOUS_EXHIBIT))
            }
            if (safeIndex < safeTotal - 1) {
                actions.add(GalleryCustomActionSpec(GalleryCustomActionId.NEXT_EXHIBIT, ACTION_NEXT_EXHIBIT))
            }
            if (canQuickReturn && safeIndex > 0) {
                actions.add(GalleryCustomActionSpec(GalleryCustomActionId.RETURN_TO_LATEST, ACTION_RETURN_TO_LATEST))
            }
            actions.add(GalleryCustomActionSpec(GalleryCustomActionId.OPEN_JOURNAL, ACTION_OPEN_JOURNAL))
        }
        actions.add(GalleryCustomActionSpec(GalleryCustomActionId.OPEN_CAMERA, ACTION_OPEN_CAMERA))
        actions.add(GalleryCustomActionSpec(GalleryCustomActionId.OPEN_DARKROOM, ACTION_OPEN_DARKROOM))
        return actions
    }

    /** 首页顶部纯几何暗房拉手无障碍语义。 */
    fun galleryTopDarkroomHandleSemantics(): AppAccessibilitySemanticSpec = AppAccessibilitySemanticSpec(
        contentDescription = "暗房底片库拉手，下拉或双击打开本地底片库",
        stateDescription = "可下拉展开",
        clickActionLabel = ACTION_OPEN_DARKROOM,
    )

    /** 首页底部纯几何相机拉手无障碍语义。 */
    fun galleryBottomCameraHandleSemantics(): AppAccessibilitySemanticSpec = AppAccessibilitySemanticSpec(
        contentDescription = "相机手势光轨，上滑或双击打开随身相机",
        stateDescription = "可上滑开启",
        clickActionLabel = ACTION_OPEN_CAMERA,
    )

    /** 首页左上角隐形无障碍锚点语义（视觉严格零字符）。 */
    fun galleryHeaderAnchorSemantics(
        subLabel: String,
        canQuickReturn: Boolean,
    ): AppAccessibilitySemanticSpec {
        val cleanSub = subLabel.trim()
        val base = if (cleanSub.isNotEmpty()) "无印相机，$cleanSub" else "无印相机展厅"
        return if (canQuickReturn) {
            AppAccessibilitySemanticSpec(
                contentDescription = "$base，双击$ACTION_RETURN_TO_LATEST",
                stateDescription = "可一键回到最新展品",
                clickActionLabel = ACTION_RETURN_TO_LATEST,
            )
        } else {
            AppAccessibilitySemanticSpec(
                contentDescription = base,
                stateDescription = null,
                clickActionLabel = null,
            )
        }
    }

    // -------------------------------------------------------------------------
    // 二、Pico 与 Pro 双形态相机核心控件语义
    // -------------------------------------------------------------------------

    /** 快门按钮语义（覆盖 Pico 随身形态与 Pro 专业形态）。 */
    fun cameraShutterSemantics(
        isProMode: Boolean,
        isCapturing: Boolean,
    ): AppAccessibilitySemanticSpec {
        val modeLabel = if (isProMode) "专业相机快门" else "随身相机快门"
        val state = when {
            isCapturing -> "正在拍摄"
            isProMode -> "专业模式就绪"
            else -> "随身模式就绪"
        }
        return AppAccessibilitySemanticSpec(
            contentDescription = "$modeLabel，$state",
            stateDescription = state,
            clickActionLabel = "拍照",
        )
    }

    /** 闪光灯开关语义（Pico 便携与 Pro 专业共用）。 */
    fun cameraFlashSemantics(
        enabled: Boolean,
        isProMode: Boolean,
    ): AppAccessibilitySemanticSpec {
        val control = if (isProMode) "专业相机闪光灯" else "随身相机闪光灯"
        val state = if (enabled) "当前已开启" else "当前已关闭"
        return AppAccessibilitySemanticSpec(
            contentDescription = "$control，$state",
            stateDescription = state,
            clickActionLabel = if (enabled) "关闭闪光灯" else "开启闪光灯",
        )
    }

    /** 画幅切换按钮语义（如 3:4、1:1、16:9 等）。 */
    fun cameraAspectRatioSemantics(
        aspectTalkBackLabel: String,
        isProMode: Boolean,
    ): AppAccessibilitySemanticSpec {
        val cleanAspect = aspectTalkBackLabel.trim().ifEmpty { "默认画幅" }
        val control = if (isProMode) "专业相机画幅切换" else "随身相机画幅切换"
        return AppAccessibilitySemanticSpec(
            contentDescription = "$control，$cleanAspect",
            stateDescription = cleanAspect,
            clickActionLabel = "切换画幅比例",
        )
    }

    /** 前后双摄同框切换开关语义。 */
    fun cameraDualModeSemantics(
        enabled: Boolean,
        isProMode: Boolean,
    ): AppAccessibilitySemanticSpec {
        val control = if (isProMode) "专业相机前后双摄同框" else "随身相机前后双摄同框"
        val state = if (enabled) "当前已开启" else "当前已关闭"
        return AppAccessibilitySemanticSpec(
            contentDescription = "$control，$state",
            stateDescription = state,
            clickActionLabel = if (enabled) "关闭前后双摄" else "开启前后双摄",
        )
    }

    /** 翻转前后镜头按钮语义。 */
    fun cameraFlipLensSemantics(
        useFrontCamera: Boolean,
    ): AppAccessibilitySemanticSpec {
        val state = if (useFrontCamera) "当前为前置镜头" else "当前为后置镜头"
        return AppAccessibilitySemanticSpec(
            contentDescription = "翻转镜头，$state",
            stateDescription = state,
            clickActionLabel = if (useFrontCamera) "切换至后置镜头" else "切换至前置镜头",
        )
    }

    /** 胶片滤镜滚轮语义。 */
    fun cameraFilmWheelSemantics(
        currentStyleName: String = "",
    ): AppAccessibilitySemanticSpec {
        val cleanStyle = currentStyleName.trim()
        val state = if (cleanStyle.isNotEmpty()) "当前胶片：$cleanStyle" else "左右滑动切换胶片色彩"
        return AppAccessibilitySemanticSpec(
            contentDescription = "胶片滤镜滚轮，$state",
            stateDescription = state,
            clickActionLabel = "切换下一款胶片滤镜",
        )
    }

    /** 手动对焦微调语义。 */
    fun cameraManualFocusSemantics(
        isManualMode: Boolean,
        distanceLabel: String,
    ): AppAccessibilitySemanticSpec {
        val cleanDistance = distanceLabel.trim().ifEmpty { if (isManualMode) "手动对焦中" else "自动对焦" }
        val mode = if (isManualMode) "手动对焦" else "自动对焦"
        return AppAccessibilitySemanticSpec(
            contentDescription = "对焦微调，$mode，$cleanDistance",
            stateDescription = cleanDistance,
            clickActionLabel = if (isManualMode) "收起手动对焦环" else "调整对焦距离",
        )
    }

    /** 曝光补偿微调语义。 */
    fun cameraExposureSemantics(
        evLabel: String,
        isLocked: Boolean = false,
    ): AppAccessibilitySemanticSpec {
        val cleanEv = evLabel.trim().ifEmpty { "0.0 档" }
        val lockPart = if (isLocked) "，曝光与对焦已锁定" else ""
        return AppAccessibilitySemanticSpec(
            contentDescription = "曝光微调，当前 $cleanEv$lockPart",
            stateDescription = if (isLocked) "$cleanEv，已锁定" else cleanEv,
            clickActionLabel = "调节曝光补偿",
        )
    }

    /** 相机下拉关闭回画廊把手语义（Pro 与 Pico 下拉均直接返回画廊）。 */
    fun cameraDismissToGallerySemantics(
        isProMode: Boolean,
    ): AppAccessibilitySemanticSpec {
        val control = if (isProMode) "关闭专业相机返回画廊" else "关闭随身相机返回画廊"
        return AppAccessibilitySemanticSpec(
            contentDescription = "$control，下拉或双击返回首页画廊",
            stateDescription = "返回画廊",
            clickActionLabel = "关闭相机返回画廊",
        )
    }

    /** Pico 随身相机上拉展开至 Pro 专业相机把手语义。 */
    fun cameraExpandToProSemantics(): AppAccessibilitySemanticSpec = AppAccessibilitySemanticSpec(
        contentDescription = "展开全屏专业相机，上拉或双击切换至专业形态",
        stateDescription = "当前为随身形态",
        clickActionLabel = "展开专业相机",
    )

    // -------------------------------------------------------------------------
    // 三、暗房底片库核心控件语义
    // -------------------------------------------------------------------------

    /**
     * 构建暗房底片格中文 TalkBack 语义：
     * - 含拍摄日期、所属相册分桶、是否已导入画廊；
     * - 含是否有手账墨点标记（[hasJournalInkDot]）；
     * - 多选态下明确播报已选第 N 张或未选中。
     */
    fun darkroomTileSemantics(
        dateLabel: String,
        bucketName: String = "",
        isImported: Boolean = false,
        hasJournalInkDot: Boolean = false,
        isMultiSelectMode: Boolean = false,
        selectionOrdinal: Int? = null,
    ): AppAccessibilitySemanticSpec {
        val cleanDate = dateLabel.trim().ifEmpty { "未知日期" }
        val cleanBucket = bucketName.trim()
        val safeOrdinal = selectionOrdinal?.takeIf { it > 0 }

        val parts = mutableListOf("暗房底片", cleanDate)
        if (cleanBucket.isNotEmpty()) {
            parts.add(cleanBucket)
        }
        if (isImported) {
            parts.add("已加入画廊")
        }
        if (hasJournalInkDot) {
            parts.add("含手账墨点标记")
        }
        if (!isMultiSelectMode) {
            if (!isImported) {
                parts.add("双击导入画廊")
            }
            parts.add("长按放大检片")
        }

        val stateDesc = when {
            isMultiSelectMode && safeOrdinal != null -> "已选第 $safeOrdinal 张"
            isMultiSelectMode -> "未选中"
            hasJournalInkDot -> "含手账墨点标记"
            isImported -> "已加入画廊"
            else -> "待导入"
        }

        val clickLabel = when {
            isMultiSelectMode && safeOrdinal != null -> "取消选中"
            isMultiSelectMode -> "选中加入批量导入"
            isImported -> "重新导入底片"
            else -> "导入画廊"
        }

        return AppAccessibilitySemanticSpec(
            contentDescription = parts.joinToString(separator = "，"),
            stateDescription = stateDesc,
            clickActionLabel = clickLabel,
        )
    }

    /** 暗房批量导入主按钮语义（区分待选、可导入与导入进行中）。 */
    fun darkroomBatchImportSemantics(
        selectedCount: Int,
        isBatchImporting: Boolean = false,
        completedCount: Int = 0,
        totalCount: Int = 0,
    ): AppAccessibilitySemanticSpec {
        val safeSelected = selectedCount.coerceAtLeast(0)
        val safeTotal = totalCount.coerceAtLeast(0)
        val safeCompleted = completedCount.coerceIn(0, safeTotal)
        if (isBatchImporting) {
            val progressText = if (safeTotal > 0) "正在导入第 $safeCompleted 张，共 $safeTotal 张" else "正在批量导入底片"
            return AppAccessibilitySemanticSpec(
                contentDescription = "批量导入进行中，$progressText",
                stateDescription = progressText,
                clickActionLabel = "取消批量导入",
            )
        }
        return if (safeSelected > 0) {
            AppAccessibilitySemanticSpec(
                contentDescription = "批量导入已选的 $safeSelected 张底片到画廊",
                stateDescription = "已选 $safeSelected 张",
                clickActionLabel = "开始批量导入",
            )
        } else {
            AppAccessibilitySemanticSpec(
                contentDescription = "批量导入底片，请先选择要导入的照片",
                stateDescription = "尚未选择底片",
                clickActionLabel = "请先选择底片",
            )
        }
    }

    /** 暗房/画廊移除展品（支持撤销）语义。 */
    fun darkroomDeleteExhibitSemantics(
        isUndoAvailable: Boolean = true,
    ): AppAccessibilitySemanticSpec = AppAccessibilitySemanticSpec(
        contentDescription = if (isUndoAvailable) {
            "从画廊移除展品，移除后可在底部胶囊撤销恢复"
        } else {
            "从画廊移除展品"
        },
        stateDescription = if (isUndoAvailable) "支持撤销恢复" else "立即移除",
        clickActionLabel = ACTION_DELETE_EXHIBIT,
    )

    /** 暗房抽屉关闭返回画廊语义。 */
    fun darkroomCloseSemantics(): AppAccessibilitySemanticSpec = AppAccessibilitySemanticSpec(
        contentDescription = "关闭暗房底片库，返回首页画廊",
        stateDescription = "暗房底片库已展开",
        clickActionLabel = ACTION_CLOSE_DARKROOM,
    )

    /** 暗房取消批量导入按钮语义。 */
    fun darkroomCancelBatchImportSemantics(): AppAccessibilitySemanticSpec = AppAccessibilitySemanticSpec(
        contentDescription = "取消批量导入，已导入的底片将保留在画廊中",
        stateDescription = "导入进行中",
        clickActionLabel = "取消批量导入",
    )
}

/**
 * 系统动效适配分级。
 */
enum class MotionAdaptationTier {
    /** 正常物理弹簧与连续微光动效（`animatorDurationScale >= 0.85f`）。 */
    FULL_PHYSICS,

    /** 轻度加速/缩放动效（`0.05f < animatorDurationScale < 0.85f`）。 */
    GENTLE_SCALED,

    /** 系统「移除动画 / 减弱动效」（`animatorDurationScale <= 0.05f`）：零眩晕、瞬时稳定落位。 */
    REDUCED_INSTANT,
}

/**
 * 系统减弱动效适配策略快照（纯 Kotlin 不可变模型，严格守卫零 `fadeIn`/`fadeOut`/`Crossfade` 红线）。
 *
 * @property tier 动效分级
 * @property effectiveDurationScale 清洗后的有效系统动画缩放倍率（恒有限且 `>= 0f`）
 * @property isReducedMotion 是否处于减弱动效/移除动画模式
 * @property enableGyroParallax 是否允许陀螺仪持续视差微倾（减弱动效时自动关闭）
 * @property enableAmbientBreathing 是否允许非必要微光/空态呼吸循环（减弱动效时自动关闭）
 * @property useInstantDeckSnap 3D 卡组滑卡是否收敛至即时稳定落位
 * @property useInstantCameraMorph Pico ↔ Pro 相机变形与收起是否收敛至即时稳定落位
 * @property useInstantPixelDevelop 像素针瀑布显影是否收敛至即时成片稳定态
 * @property useInstantDrawerSnap 暗房抽屉展开/收起是否收敛至即时稳定落位
 * @property allowFadeTransitions 恒定 `false`，全应用严禁 `fadeIn`/`fadeOut`/`Crossfade`
 */
data class ReducedMotionPolicy(
    val tier: MotionAdaptationTier,
    val effectiveDurationScale: Float,
    val isReducedMotion: Boolean,
    val enableGyroParallax: Boolean,
    val enableAmbientBreathing: Boolean,
    val useInstantDeckSnap: Boolean,
    val useInstantCameraMorph: Boolean,
    val useInstantPixelDevelop: Boolean,
    val useInstantDrawerSnap: Boolean,
    val allowFadeTransitions: Boolean = false,
)

/**
 * 系统减弱动效适配契约（纯 Kotlin，支持 JVM 单元测试）：
 * - 当系统 `Settings.Global.ANIMATOR_DURATION_SCALE <= 0f`（或 `<= 0.05f` 接近零）时：
 *   自动关闭陀螺仪持续视差微倾、关闭非必要微光呼吸、将 3D 卡组滑卡 / 相机变形 / 暗房抽屉 / 像素针显影
 *   全部收敛至即时稳定态（`snapTo`），绝不使用 `fadeIn`/`fadeOut`/`Crossfade`；
 * - 对 `NaN`、`+Infinity`、`-Infinity` 回退至 `1.0f` 正常物理态；对负数缩放倍率钳制为 `0f` 触发减弱动效保护。
 */
object ReducedMotionAdaptationSpec {

    /** 判定为减弱动效/移除动画的缩放倍率上限阈值（涵盖 `0f` 与浮点极小值）。 */
    const val REDUCED_MOTION_THRESHOLD: Float = 0.05f

    /** 判定为完整物理弹簧动效的缩放倍率下限阈值。 */
    const val FULL_PHYSICS_THRESHOLD: Float = 0.85f

    /** 默认标准系统动画缩放倍率。 */
    const val DEFAULT_DURATION_SCALE: Float = 1.0f

    /** 允许的最大合法动画缩放倍率上限（防御异常开发选项配置）。 */
    const val MAX_DURATION_SCALE: Float = 10.0f

    /** 全应用动效红线：即使在减弱动效降级模式下也严禁引入透明度渐变切换。 */
    const val ALLOW_FADE_TRANSITIONS: Boolean = false

    /**
     * 清洗系统 `ANIMATOR_DURATION_SCALE` 原始值：
     * - `NaN` / `+Infinity` / `-Infinity` -> 安全回退 [DEFAULT_DURATION_SCALE] (`1.0f`)；
     * - 负数（如 `-1f`）-> 钳制为 `0f`（进入减弱动效零晕动保护）；
     * - 过大值 -> 钳制至 [MAX_DURATION_SCALE]。
     */
    fun sanitizeDurationScale(rawScale: Float): Float {
        if (!rawScale.isFinite()) return DEFAULT_DURATION_SCALE
        if (rawScale <= 0f) return 0f
        return rawScale.coerceAtMost(MAX_DURATION_SCALE)
    }

    /**
     * 根据系统 `ANIMATOR_DURATION_SCALE` 解析全应用减弱动效策略。
     */
    fun resolveMotionPolicy(animatorDurationScale: Float): ReducedMotionPolicy {
        val safeScale = sanitizeDurationScale(animatorDurationScale)
        return when {
            safeScale <= REDUCED_MOTION_THRESHOLD -> ReducedMotionPolicy(
                tier = MotionAdaptationTier.REDUCED_INSTANT,
                effectiveDurationScale = 0f,
                isReducedMotion = true,
                enableGyroParallax = false,
                enableAmbientBreathing = false,
                useInstantDeckSnap = true,
                useInstantCameraMorph = true,
                useInstantPixelDevelop = true,
                useInstantDrawerSnap = true,
                allowFadeTransitions = ALLOW_FADE_TRANSITIONS,
            )
            safeScale < FULL_PHYSICS_THRESHOLD -> ReducedMotionPolicy(
                tier = MotionAdaptationTier.GENTLE_SCALED,
                effectiveDurationScale = safeScale,
                isReducedMotion = false,
                enableGyroParallax = true,
                enableAmbientBreathing = true,
                useInstantDeckSnap = false,
                useInstantCameraMorph = false,
                useInstantPixelDevelop = false,
                useInstantDrawerSnap = false,
                allowFadeTransitions = ALLOW_FADE_TRANSITIONS,
            )
            else -> ReducedMotionPolicy(
                tier = MotionAdaptationTier.FULL_PHYSICS,
                effectiveDurationScale = safeScale,
                isReducedMotion = false,
                enableGyroParallax = true,
                enableAmbientBreathing = true,
                useInstantDeckSnap = false,
                useInstantCameraMorph = false,
                useInstantPixelDevelop = false,
                useInstantDrawerSnap = false,
                allowFadeTransitions = ALLOW_FADE_TRANSITIONS,
            )
        }
    }

    /**
     * 根据策略换算显影动效实际时长（毫秒）：
     * - 减弱动效模式下直接返回 `0`，跳过像素针显影直接落位清晰成片；
     * - 其余模式下按系统缩放倍率平滑缩放。
     */
    fun resolveDevelopDurationMs(
        baseDurationMs: Int,
        policy: ReducedMotionPolicy,
    ): Int {
        val safeBase = baseDurationMs.coerceAtLeast(0)
        if (policy.useInstantPixelDevelop || safeBase == 0) return 0
        return (safeBase * policy.effectiveDurationScale).roundToInt().coerceAtLeast(1)
    }
}

/**
 * 顶层快捷契约函数，等价于 [ReducedMotionAdaptationSpec.resolveMotionPolicy]。
 */
fun resolveMotionPolicy(animatorDurationScale: Float): ReducedMotionPolicy =
    ReducedMotionAdaptationSpec.resolveMotionPolicy(animatorDurationScale)

/**
 * 全应用无障碍 TalkBack 语义、系统减弱动效适配与手势可达性统合契约外观入口。
 */
object AppWideAccessibilityAndGestureSemanticsContract {
    val labels: AppAccessibilityLabelSpec = AppAccessibilityLabelSpec
    val motion: ReducedMotionAdaptationSpec = ReducedMotionAdaptationSpec

    fun resolveMotionPolicy(animatorDurationScale: Float): ReducedMotionPolicy =
        ReducedMotionAdaptationSpec.resolveMotionPolicy(animatorDurationScale)
}
