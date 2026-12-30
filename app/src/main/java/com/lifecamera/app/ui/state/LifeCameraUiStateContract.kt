package com.lifecamera.app.ui.state

/**
 * 根界面互斥叠层阶段（Unidirectional Data Flow 单向状态契约）。
 *
 * 任意时刻整个根界面严格处于以下 6 种互斥叠层之一，避免多弹窗叠加、暗房与相机互斥失效或僵尸状态残留：
 * - [GALLERY]：首页纯黑劳斯莱斯星空顶 3D 照片卡组画廊；
 * - [CAMERA_PICO]：顶部下拉半屏朱红 Pico 便携相机；
 * - [CAMERA_PRO]：全屏 CNC 黑曜石专业相机；
 * - [DARKROOM_DRAWER]：底部上滑暗房接触印相底片抽屉；
 * - [EXHIBIT_DETAIL]：展品详情检视与策展手记页；
 * - [DEVELOPING_CEREMONY]：首页画框内 2200ms 两幕式 35mm 胶片显影仪式。
 */
enum class RootOverlayStage {
    GALLERY,
    CAMERA_PICO,
    CAMERA_PRO,
    DARKROOM_DRAWER,
    EXHIBIT_DETAIL,
    DEVELOPING_CEREMONY,
}

/**
 * 根界面不可变状态快照（单一事实来源）。
 *
 * @property stage 当前互斥叠层阶段。
 * @property activeDeckIndex 首页 3D 照片卡组当前聚焦索引（恒 >= 0）。
 * @property selectedExhibitId 当前打开的展品 ID；仅在 [RootOverlayStage.EXHIBIT_DETAIL] 下非空。
 * @property developingPhotoId 当前正在执行两幕式显影仪式的照片 ID；仅在 [RootOverlayStage.DEVELOPING_CEREMONY] 下非空。
 * @property isDualCameraEnabled 当前相机硬件会话是否开启双摄同框（瞬态硬件态，进程重建后自动复位为 `false`）。
 * @property isProModePreferred 用户最近一次偏好的相机形态是否为 Pro 专业相机（安全持久态）。
 */
data class LifeCameraRootState(
    val stage: RootOverlayStage = RootOverlayStage.GALLERY,
    val activeDeckIndex: Int = 0,
    val selectedExhibitId: String? = null,
    val developingPhotoId: String? = null,
    val isDualCameraEnabled: Boolean = false,
    val isProModePreferred: Boolean = false,
) {
    val isCameraOpen: Boolean
        get() = stage == RootOverlayStage.CAMERA_PICO || stage == RootOverlayStage.CAMERA_PRO

    val isDarkroomOpen: Boolean
        get() = stage == RootOverlayStage.DARKROOM_DRAWER

    val isExhibitDetailOpen: Boolean
        get() = stage == RootOverlayStage.EXHIBIT_DETAIL && selectedExhibitId != null

    val isDeveloping: Boolean
        get() = stage == RootOverlayStage.DEVELOPING_CEREMONY && developingPhotoId != null
}

/**
 * 根界面单向数据流事件集合。
 */
sealed interface RootUiEvent {
    data object OpenPicoCamera : RootUiEvent
    data object OpenProCamera : RootUiEvent
    data object CloseCamera : RootUiEvent
    data object OpenDarkroom : RootUiEvent
    data object CloseDarkroom : RootUiEvent
    data class OpenExhibit(val id: String) : RootUiEvent
    data class SwitchExhibit(val id: String, val deckIndex: Int) : RootUiEvent
    data object CloseExhibit : RootUiEvent
    data class StartDeveloping(val id: String) : RootUiEvent
    data object FinishDeveloping : RootUiEvent
    data class SelectDeckIndex(val index: Int) : RootUiEvent
    data class SyncMemoriesCount(
        val count: Int,
        val existingIds: Set<String> = emptySet(),
    ) : RootUiEvent
}

/**
 * 纯 Kotlin 可单测根界面单向状态机归约器与进程重建安全快照契约。
 */
object LifeCameraUiStateContract {
    private const val SNAPSHOT_VERSION = "v1"
    private const val KEY_DECK_INDEX = "idx"
    private const val KEY_EXHIBIT_ID = "exhibit"
    private const val KEY_PRO_PREFERRED = "pro"

    /**
     * 纯函数状态归约器，严格守护互斥不变量与边界钳位：
     * 1. 打开 Pico / Pro 相机必然收起暗房抽屉、展品详情并终止显影瞬态；
     * 2. 显影仪式进行中拦截误触开启暗房抽屉或展品详情；相机开启时同样拦截暗房与展品详情；
     * 3. 删除当前展品或图库变空时自动钳位 [LifeCameraRootState.activeDeckIndex] 并优雅退回 [RootOverlayStage.GALLERY]。
     */
    fun reduce(
        state: LifeCameraRootState,
        event: RootUiEvent,
    ): LifeCameraRootState {
        val next = when (event) {
            RootUiEvent.OpenPicoCamera -> state.copy(
                stage = RootOverlayStage.CAMERA_PICO,
                selectedExhibitId = null,
                developingPhotoId = null,
                isProModePreferred = false,
            )

            RootUiEvent.OpenProCamera -> state.copy(
                stage = RootOverlayStage.CAMERA_PRO,
                selectedExhibitId = null,
                developingPhotoId = null,
                isProModePreferred = true,
            )

            RootUiEvent.CloseCamera -> if (state.isCameraOpen) {
                state.copy(
                    stage = RootOverlayStage.GALLERY,
                    selectedExhibitId = null,
                    developingPhotoId = null,
                )
            } else {
                state
            }

            RootUiEvent.OpenDarkroom -> when (state.stage) {
                RootOverlayStage.GALLERY,
                RootOverlayStage.DARKROOM_DRAWER,
                -> state.copy(
                    stage = RootOverlayStage.DARKROOM_DRAWER,
                    selectedExhibitId = null,
                    developingPhotoId = null,
                )

                // 相机开启、展品详情或显影仪式进行中严禁叠加打开暗房抽屉
                RootOverlayStage.CAMERA_PICO,
                RootOverlayStage.CAMERA_PRO,
                RootOverlayStage.EXHIBIT_DETAIL,
                RootOverlayStage.DEVELOPING_CEREMONY,
                -> state
            }

            RootUiEvent.CloseDarkroom -> if (state.stage == RootOverlayStage.DARKROOM_DRAWER) {
                state.copy(
                    stage = RootOverlayStage.GALLERY,
                    selectedExhibitId = null,
                    developingPhotoId = null,
                )
            } else {
                state
            }

            is RootUiEvent.OpenExhibit -> {
                val targetId = event.id.trim()
                if (targetId.isEmpty()) {
                    state
                } else {
                    when (state.stage) {
                        RootOverlayStage.GALLERY -> state.copy(
                            stage = RootOverlayStage.EXHIBIT_DETAIL,
                            selectedExhibitId = targetId,
                            developingPhotoId = null,
                        )

                        // 显影仪式、相机开启、暗房抽屉或已在详情页时拦截重入/叠加
                        RootOverlayStage.CAMERA_PICO,
                        RootOverlayStage.CAMERA_PRO,
                        RootOverlayStage.DARKROOM_DRAWER,
                        RootOverlayStage.EXHIBIT_DETAIL,
                        RootOverlayStage.DEVELOPING_CEREMONY,
                        -> state
                    }
                }
            }

            is RootUiEvent.SwitchExhibit -> {
                val targetId = event.id.trim()
                if (state.stage != RootOverlayStage.EXHIBIT_DETAIL || targetId.isEmpty()) {
                    state
                } else {
                    state.copy(
                        stage = RootOverlayStage.EXHIBIT_DETAIL,
                        activeDeckIndex = event.deckIndex.coerceAtLeast(0),
                        selectedExhibitId = targetId,
                        developingPhotoId = null,
                    )
                }
            }

            RootUiEvent.CloseExhibit -> if (
                state.stage == RootOverlayStage.EXHIBIT_DETAIL || state.selectedExhibitId != null
            ) {
                state.copy(
                    stage = if (state.stage == RootOverlayStage.EXHIBIT_DETAIL) {
                        RootOverlayStage.GALLERY
                    } else {
                        state.stage
                    },
                    selectedExhibitId = null,
                )
            } else {
                state
            }

            is RootUiEvent.StartDeveloping -> {
                val photoId = event.id.trim()
                if (photoId.isEmpty()) {
                    state
                } else {
                    state.copy(
                        stage = RootOverlayStage.DEVELOPING_CEREMONY,
                        activeDeckIndex = 0,
                        selectedExhibitId = null,
                        developingPhotoId = photoId,
                    )
                }
            }

            RootUiEvent.FinishDeveloping -> if (
                state.stage == RootOverlayStage.DEVELOPING_CEREMONY || state.developingPhotoId != null
            ) {
                state.copy(
                    stage = if (state.stage == RootOverlayStage.DEVELOPING_CEREMONY) {
                        RootOverlayStage.GALLERY
                    } else {
                        state.stage
                    },
                    developingPhotoId = null,
                )
            } else {
                state
            }

            is RootUiEvent.SelectDeckIndex -> state.copy(
                activeDeckIndex = event.index.coerceAtLeast(0),
            )

            is RootUiEvent.SyncMemoriesCount -> reduceSyncMemoriesCount(
                state = state,
                count = event.count,
                existingIds = event.existingIds,
            )
        }
        return normalizeInvariants(next)
    }

    private fun reduceSyncMemoriesCount(
        state: LifeCameraRootState,
        count: Int,
        existingIds: Set<String>,
    ): LifeCameraRootState {
        val safeCount = count.coerceAtLeast(0)
        val clampedIndex = if (safeCount == 0) {
            0
        } else {
            state.activeDeckIndex.coerceIn(0, safeCount - 1)
        }

        val hasExplicitIdSet = existingIds.isNotEmpty()
        val exhibitStillExists = state.selectedExhibitId != null &&
            safeCount > 0 &&
            (!hasExplicitIdSet || state.selectedExhibitId in existingIds)
        val developingStillExists = state.developingPhotoId != null &&
            safeCount > 0 &&
            (!hasExplicitIdSet || state.developingPhotoId in existingIds)

        val nextExhibitId = if (exhibitStillExists) state.selectedExhibitId else null
        val nextDevelopingId = if (developingStillExists) state.developingPhotoId else null

        val nextStage = when (state.stage) {
            RootOverlayStage.EXHIBIT_DETAIL -> if (nextExhibitId != null) {
                RootOverlayStage.EXHIBIT_DETAIL
            } else {
                RootOverlayStage.GALLERY
            }

            RootOverlayStage.DEVELOPING_CEREMONY -> if (nextDevelopingId != null) {
                RootOverlayStage.DEVELOPING_CEREMONY
            } else {
                RootOverlayStage.GALLERY
            }

            else -> state.stage
        }

        return state.copy(
            stage = nextStage,
            activeDeckIndex = clampedIndex,
            selectedExhibitId = nextExhibitId,
            developingPhotoId = nextDevelopingId,
        )
    }

    /**
     * 校验根状态快照是否满足全部互斥与边界不变量。
     */
    fun isInvariantSatisfied(state: LifeCameraRootState): Boolean {
        if (state.activeDeckIndex < 0) return false
        return when (state.stage) {
            RootOverlayStage.GALLERY,
            RootOverlayStage.CAMERA_PICO,
            RootOverlayStage.CAMERA_PRO,
            RootOverlayStage.DARKROOM_DRAWER,
            -> state.selectedExhibitId == null && state.developingPhotoId == null

            RootOverlayStage.EXHIBIT_DETAIL ->
                !state.selectedExhibitId.isNullOrBlank() && state.developingPhotoId == null

            RootOverlayStage.DEVELOPING_CEREMONY ->
                !state.developingPhotoId.isNullOrBlank() && state.selectedExhibitId == null
        }
    }

    /**
     * 编码进程重建 / 配置变更安全持久化快照。
     *
     * 仅保留用户安全持久态（卡组聚焦索引、当前展品 ID、Pro 形态偏好），
     * 瞬态显影动画、暗房抽屉与临时相机硬件态不参与持久化，避免进程重启后出现僵尸弹窗或硬件冲突。
     */
    fun serializeRestoreSnapshot(state: LifeCameraRootState): String {
        val safeIndex = state.activeDeckIndex.coerceAtLeast(0)
        val persistExhibit = if (state.stage == RootOverlayStage.EXHIBIT_DETAIL) {
            state.selectedExhibitId?.trim().orEmpty()
        } else {
            ""
        }
        val proFlag = if (state.isProModePreferred) "1" else "0"
        return buildString {
            append(SNAPSHOT_VERSION)
            append('|').append(KEY_DECK_INDEX).append('=').append(safeIndex)
            append('|').append(KEY_EXHIBIT_ID).append('=').append(encodeToken(persistExhibit))
            append('|').append(KEY_PRO_PREFERRED).append('=').append(proFlag)
        }
    }

    /**
     * 从持久化快照安全恢复根界面状态。
     *
     * - 空串或损坏格式优雅回落至默认 [LifeCameraRootState]；
     * - `selectedExhibitId` 仅在仍存在于 [availableRecordIds] 时恢复为 [RootOverlayStage.EXHIBIT_DETAIL]，否则回落至 [RootOverlayStage.GALLERY]；
     * - `activeDeckIndex` 按 [availableRecordIds] 规模安全钳位；
     * - 瞬态 `developingPhotoId` 与 `isDualCameraEnabled` 始终复位为空 / `false`。
     */
    fun restoreFromSnapshot(
        raw: String?,
        availableRecordIds: Set<String>,
    ): LifeCameraRootState {
        if (raw.isNullOrBlank()) return LifeCameraRootState()
        val parts = raw.split('|')
        if (parts.firstOrNull() != SNAPSHOT_VERSION) return LifeCameraRootState()

        val fields = HashMap<String, String>(4)
        for (i in 1 until parts.size) {
            val part = parts[i]
            val eqIndex = part.indexOf('=')
            if (eqIndex <= 0) continue
            val key = part.substring(0, eqIndex)
            val value = part.substring(eqIndex + 1)
            fields[key] = value
        }

        val parsedIndex = fields[KEY_DECK_INDEX]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val clampedIndex = if (availableRecordIds.isEmpty()) {
            0
        } else {
            parsedIndex.coerceIn(0, availableRecordIds.size - 1)
        }

        val decodedExhibit = decodeToken(fields[KEY_EXHIBIT_ID].orEmpty()).trim()
        val restoredExhibitId = if (decodedExhibit.isNotEmpty() && decodedExhibit in availableRecordIds) {
            decodedExhibit
        } else {
            null
        }
        val restoredStage = if (restoredExhibitId != null) {
            RootOverlayStage.EXHIBIT_DETAIL
        } else {
            RootOverlayStage.GALLERY
        }
        val restoredProPreferred = fields[KEY_PRO_PREFERRED] == "1"

        return LifeCameraRootState(
            stage = restoredStage,
            activeDeckIndex = clampedIndex,
            selectedExhibitId = restoredExhibitId,
            developingPhotoId = null,
            isDualCameraEnabled = false,
            isProModePreferred = restoredProPreferred,
        )
    }

    private fun normalizeInvariants(state: LifeCameraRootState): LifeCameraRootState {
        val safeIndex = state.activeDeckIndex.coerceAtLeast(0)
        return when (state.stage) {
            RootOverlayStage.GALLERY,
            RootOverlayStage.CAMERA_PICO,
            RootOverlayStage.CAMERA_PRO,
            RootOverlayStage.DARKROOM_DRAWER,
            -> state.copy(
                activeDeckIndex = safeIndex,
                selectedExhibitId = null,
                developingPhotoId = null,
            )

            RootOverlayStage.EXHIBIT_DETAIL -> {
                val id = state.selectedExhibitId?.trim().orEmpty()
                if (id.isEmpty()) {
                    state.copy(
                        stage = RootOverlayStage.GALLERY,
                        activeDeckIndex = safeIndex,
                        selectedExhibitId = null,
                        developingPhotoId = null,
                    )
                } else {
                    state.copy(
                        activeDeckIndex = safeIndex,
                        selectedExhibitId = id,
                        developingPhotoId = null,
                    )
                }
            }

            RootOverlayStage.DEVELOPING_CEREMONY -> {
                val id = state.developingPhotoId?.trim().orEmpty()
                if (id.isEmpty()) {
                    state.copy(
                        stage = RootOverlayStage.GALLERY,
                        activeDeckIndex = safeIndex,
                        selectedExhibitId = null,
                        developingPhotoId = null,
                    )
                } else {
                    state.copy(
                        activeDeckIndex = safeIndex,
                        selectedExhibitId = null,
                        developingPhotoId = id,
                    )
                }
            }
        }
    }

    private fun encodeToken(value: String): String {
        if (value.isEmpty()) return ""
        val sb = StringBuilder(value.length)
        for (ch in value) {
            when (ch) {
                '%' -> sb.append("%25")
                '|' -> sb.append("%7C")
                '=' -> sb.append("%3D")
                '\n' -> sb.append("%0A")
                '\r' -> sb.append("%0D")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun decodeToken(value: String): String {
        if (value.isEmpty()) return ""
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            if (value[i] == '%' && i + 2 < value.length) {
                val hex = value.substring(i + 1, i + 3)
                val code = hex.toIntOrNull(16)
                if (code != null) {
                    sb.append(code.toChar())
                    i += 3
                    continue
                }
            }
            sb.append(value[i])
            i++
        }
        return sb.toString()
    }
}
