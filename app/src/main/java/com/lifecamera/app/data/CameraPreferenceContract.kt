package com.lifecamera.app.data

import com.lifecamera.app.ui.camera.CameraAspectRatioContract
import kotlinx.serialization.Serializable
import java.util.Locale

/**
 * 相机拨盘静默记忆偏好不可变快照（纯 Kotlin 可单测模型）：
 * - 对标 Leica Q3 / Fuji X100VI / Halide Mark II / (Not Boring) Camera 的「旋钮停在哪儿，下次开机就在哪儿」物理心智；
 * - 零设置页侵入，完全由日常拨动机械拨盘、切换形态胶囊与画框材质时静默记录；
 * - 仅保存跨会话稳定偏好，不保存瞬时曝光补偿 EV 与手动对焦距离。
 */
@Serializable
data class CameraPreferenceSnapshot(
    val preferredCameraModeName: String = CameraPreferenceContract.DEFAULT_CAMERA_MODE_NAME,
    val proFilmStockId: String = CameraPreferenceContract.DEFAULT_PRO_FILM_STOCK_ID,
    val proCompositionGridEnabled: Boolean = CameraPreferenceContract.DEFAULT_PRO_COMPOSITION_GRID_ENABLED,
    val dualCameraLayoutName: String = CameraPreferenceContract.DEFAULT_DUAL_CAMERA_LAYOUT_NAME,
    val dualPipCornerName: String = CameraPreferenceContract.DEFAULT_DUAL_PIP_CORNER_NAME,
    val preferredFrameMaterialName: String = CameraPreferenceContract.DEFAULT_FRAME_MATERIAL_NAME,
    val picoAspectRatioId: String = CameraPreferenceContract.DEFAULT_PICO_ASPECT_RATIO_ID,
    val proAspectRatioId: String = CameraPreferenceContract.DEFAULT_PRO_ASPECT_RATIO_ID,
)

/**
 * 相机冷启动与新会话安全恢复初始状态：
 * - 恢复用户上次选定的胶片预设、构图参考线开关、双摄形态/停靠角、默认画框材质与 Pico/Pro 画幅比例；
 * - 强制将瞬时曝光补偿 EV 归零（`0.0 EV`）并将手动对焦回归自动对焦（`AF`），防止上次临时调参导致下次随手拍过曝或失焦。
 */
data class CameraSessionInitialState(
    val preferredCameraModeName: String = CameraPreferenceContract.DEFAULT_CAMERA_MODE_NAME,
    val proFilmStockId: String = CameraPreferenceContract.DEFAULT_PRO_FILM_STOCK_ID,
    val proCompositionGridEnabled: Boolean = CameraPreferenceContract.DEFAULT_PRO_COMPOSITION_GRID_ENABLED,
    val dualCameraLayoutName: String = CameraPreferenceContract.DEFAULT_DUAL_CAMERA_LAYOUT_NAME,
    val dualPipCornerName: String = CameraPreferenceContract.DEFAULT_DUAL_PIP_CORNER_NAME,
    val preferredFrameMaterialName: String = CameraPreferenceContract.DEFAULT_FRAME_MATERIAL_NAME,
    val picoAspectRatioId: String = CameraPreferenceContract.DEFAULT_PICO_ASPECT_RATIO_ID,
    val proAspectRatioId: String = CameraPreferenceContract.DEFAULT_PRO_ASPECT_RATIO_ID,
    val initialExposureEv: Float = CameraPreferenceContract.DEFAULT_INITIAL_EXPOSURE_EV,
    val initialExposureIndex: Int = CameraPreferenceContract.DEFAULT_INITIAL_EXPOSURE_INDEX,
    val initialManualFocusEnabled: Boolean = CameraPreferenceContract.DEFAULT_INITIAL_MANUAL_FOCUS_ENABLED,
    val initialManualFocusNormalized: Float = CameraPreferenceContract.DEFAULT_INITIAL_MANUAL_FOCUS_NORMALIZED,
)

/**
 * 相机拨盘偏好静默记忆持久化契约（纯 Kotlin，零 Android 运行时依赖，支持全维度 JVM 单元测试）：
 * - 清洗空白、大小写、损坏或历史过时枚举值，永不抛异常；
 * - 通过实质变更判重过滤无意义重复点击，避免冗余磁盘写入；
 * - 明确区分「持久偏好」与「每次开机安全复位的瞬时拍摄参数（EV / MF）」。
 */
object CameraPreferenceContract {

    const val CAMERA_MODE_PICO: String = "PICO"
    const val CAMERA_MODE_PRO: String = "PRO"

    const val DEFAULT_CAMERA_MODE_NAME: String = CAMERA_MODE_PICO
    const val DEFAULT_PRO_FILM_STOCK_ID: String = "CLASSIC"
    const val DEFAULT_PRO_COMPOSITION_GRID_ENABLED: Boolean = false
    const val DEFAULT_DUAL_CAMERA_LAYOUT_NAME: String = "SQUIRCLE"
    const val DEFAULT_DUAL_PIP_CORNER_NAME: String = "TOP_END"
    const val DEFAULT_FRAME_MATERIAL_NAME: String = MemoryRecord.FRAME_STYLE_WALNUT
    const val DEFAULT_PICO_ASPECT_RATIO_ID: String = "1:1"
    const val DEFAULT_PRO_ASPECT_RATIO_ID: String = "3:4"

    /** 冷启动/新会话安全复位常量：曝光归 0.0 EV、对焦回归 AF。 */
    const val DEFAULT_INITIAL_EXPOSURE_EV: Float = 0.0f
    const val DEFAULT_INITIAL_EXPOSURE_INDEX: Int = 0
    const val DEFAULT_INITIAL_MANUAL_FOCUS_ENABLED: Boolean = false
    const val DEFAULT_INITIAL_MANUAL_FOCUS_NORMALIZED: Float = 0.5f

    /** 拨盘连续操作防抖落盘窗口（毫秒）。 */
    const val PERSIST_DEBOUNCE_MS: Long = 180L

    val VALID_CAMERA_MODE_NAMES: Set<String> = setOf(
        CAMERA_MODE_PICO,
        CAMERA_MODE_PRO,
    )

    /** 对齐 `FilmStyle` / `FilmColorScienceContract` 生产胶片预设 ID。 */
    val DEFAULT_VALID_FILM_IDS: Set<String> = setOf(
        "CLASSIC",
        "WES",
        "FUJI",
        "B&W",
    )

    /** 对齐 `DualLayoutShape` 双摄 5 形态枚举名。 */
    val DEFAULT_VALID_LAYOUT_NAMES: Set<String> = setOf(
        "CIRCLE",
        "SQUIRCLE",
        "CAPSULE",
        "SPLIT_VERTICAL",
        "SPLIT_HORIZONTAL",
    )

    /** 对齐 `PipAnchor` / `PipCorner` 四角停靠枚举名。 */
    val DEFAULT_VALID_CORNER_NAMES: Set<String> = setOf(
        "TOP_START",
        "TOP_END",
        "BOTTOM_START",
        "BOTTOM_END",
    )

    /** 对齐 `MuseumFrameStyle` / `MemoryRecord` 三大实体画框材质枚举名。 */
    val DEFAULT_VALID_FRAME_NAMES: Set<String> = setOf(
        MemoryRecord.FRAME_STYLE_WALNUT,
        MemoryRecord.FRAME_STYLE_MATTE_EBONY,
        MemoryRecord.FRAME_STYLE_BRUSHED_BRONZE,
    )

    /**
     * 清洗并规范化相机偏好快照：
     * - 自动去除首尾空白、忽略大小写匹配合法集合中的规范名称；
     * - 对空串、控制字符、损坏值或历史过时枚举安全回退至出厂默认值，永不抛异常。
     */
    fun sanitizeCameraPreferences(
        raw: CameraPreferenceSnapshot,
        validFilmIds: Set<String> = DEFAULT_VALID_FILM_IDS,
        validLayoutNames: Set<String> = DEFAULT_VALID_LAYOUT_NAMES,
        validCornerNames: Set<String> = DEFAULT_VALID_CORNER_NAMES,
        validFrameNames: Set<String> = DEFAULT_VALID_FRAME_NAMES,
    ): CameraPreferenceSnapshot {
        val safeMode = sanitizeEnumToken(
            rawValue = raw.preferredCameraModeName,
            validValues = VALID_CAMERA_MODE_NAMES,
            fallback = DEFAULT_CAMERA_MODE_NAME,
        )
        val safeFilmId = sanitizeEnumToken(
            rawValue = raw.proFilmStockId,
            validValues = validFilmIds,
            fallback = DEFAULT_PRO_FILM_STOCK_ID,
        )
        val safeLayout = sanitizeEnumToken(
            rawValue = raw.dualCameraLayoutName,
            validValues = validLayoutNames,
            fallback = DEFAULT_DUAL_CAMERA_LAYOUT_NAME,
        )
        val safeCorner = sanitizeEnumToken(
            rawValue = raw.dualPipCornerName,
            validValues = validCornerNames,
            fallback = DEFAULT_DUAL_PIP_CORNER_NAME,
        )
        val safeFrame = sanitizeEnumToken(
            rawValue = raw.preferredFrameMaterialName,
            validValues = validFrameNames,
            fallback = DEFAULT_FRAME_MATERIAL_NAME,
        )
        val safePicoAspectRatio = CameraAspectRatioContract.fromIdOrDefault(
            raw = raw.picoAspectRatioId,
            default = CameraAspectRatioContract.DEFAULT_PICO_RATIO,
        ).id
        val safeProAspectRatio = CameraAspectRatioContract.fromIdOrDefault(
            raw = raw.proAspectRatioId,
            default = CameraAspectRatioContract.DEFAULT_PRO_RATIO,
        ).id
        return CameraPreferenceSnapshot(
            preferredCameraModeName = safeMode,
            proFilmStockId = safeFilmId,
            proCompositionGridEnabled = raw.proCompositionGridEnabled,
            dualCameraLayoutName = safeLayout,
            dualPipCornerName = safeCorner,
            preferredFrameMaterialName = safeFrame,
            picoAspectRatioId = safePicoAspectRatio,
            proAspectRatioId = safeProAspectRatio,
        )
    }

    /**
     * 判断两次偏好快照之间是否存在实质变更：
     * - 仅在规范化后的任一偏好字段真正变化时返回 `true`；
     * - 避免重复打开相机、重复点击同一胶囊或仅大小写/空白差异触发冗余落盘。
     */
    fun hasMeaningfulPreferenceChange(
        previous: CameraPreferenceSnapshot,
        next: CameraPreferenceSnapshot,
        validFilmIds: Set<String> = DEFAULT_VALID_FILM_IDS,
        validLayoutNames: Set<String> = DEFAULT_VALID_LAYOUT_NAMES,
        validCornerNames: Set<String> = DEFAULT_VALID_CORNER_NAMES,
        validFrameNames: Set<String> = DEFAULT_VALID_FRAME_NAMES,
    ): Boolean {
        val normalizedPrevious = sanitizeCameraPreferences(
            raw = previous,
            validFilmIds = validFilmIds,
            validLayoutNames = validLayoutNames,
            validCornerNames = validCornerNames,
            validFrameNames = validFrameNames,
        )
        val normalizedNext = sanitizeCameraPreferences(
            raw = next,
            validFilmIds = validFilmIds,
            validLayoutNames = validLayoutNames,
            validCornerNames = validCornerNames,
            validFrameNames = validFrameNames,
        )
        return normalizedPrevious != normalizedNext
    }

    /**
     * 生成冷启动与下次进入相机时的安全初始状态：
     * - 保留并清洗用户上次选定的相机形态、Pro 胶片、构图线开关、双摄形态/停靠角与默认画框材质；
     * - 瞬时曝光补偿 `EV` 始终安全归 `0.0 EV`，手动对焦 `MF` 始终安全回归自动对焦 `AF`。
     */
    fun resolveNextSessionInitialState(
        saved: CameraPreferenceSnapshot,
        validFilmIds: Set<String> = DEFAULT_VALID_FILM_IDS,
        validLayoutNames: Set<String> = DEFAULT_VALID_LAYOUT_NAMES,
        validCornerNames: Set<String> = DEFAULT_VALID_CORNER_NAMES,
        validFrameNames: Set<String> = DEFAULT_VALID_FRAME_NAMES,
    ): CameraSessionInitialState {
        val clean = sanitizeCameraPreferences(
            raw = saved,
            validFilmIds = validFilmIds,
            validLayoutNames = validLayoutNames,
            validCornerNames = validCornerNames,
            validFrameNames = validFrameNames,
        )
        return CameraSessionInitialState(
            preferredCameraModeName = clean.preferredCameraModeName,
            proFilmStockId = clean.proFilmStockId,
            proCompositionGridEnabled = clean.proCompositionGridEnabled,
            dualCameraLayoutName = clean.dualCameraLayoutName,
            dualPipCornerName = clean.dualPipCornerName,
            preferredFrameMaterialName = clean.preferredFrameMaterialName,
            picoAspectRatioId = clean.picoAspectRatioId,
            proAspectRatioId = clean.proAspectRatioId,
            initialExposureEv = DEFAULT_INITIAL_EXPOSURE_EV,
            initialExposureIndex = DEFAULT_INITIAL_EXPOSURE_INDEX,
            initialManualFocusEnabled = DEFAULT_INITIAL_MANUAL_FOCUS_ENABLED,
            initialManualFocusNormalized = DEFAULT_INITIAL_MANUAL_FOCUS_NORMALIZED,
        )
    }

    private fun sanitizeEnumToken(
        rawValue: String,
        validValues: Set<String>,
        fallback: String,
    ): String {
        val trimmed = rawValue.trim()
        if (trimmed.isEmpty()) return fallback
        if (trimmed.any { ch -> ch.code < 0x20 || ch.code == 0x7F }) return fallback
        val upper = trimmed.uppercase(Locale.US)
        for (candidate in validValues) {
            val cleanCandidate = candidate.trim()
            if (cleanCandidate.isNotEmpty() && cleanCandidate.uppercase(Locale.US) == upper) {
                return cleanCandidate
            }
        }
        return fallback
    }
}
