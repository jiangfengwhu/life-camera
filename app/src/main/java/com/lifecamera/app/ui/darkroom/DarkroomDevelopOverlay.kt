package com.lifecamera.app.ui.darkroom

import com.lifecamera.app.shaders.DarkroomDevelopShader
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader

/**
 * 拍立得日光显影自动挂墙契约（零多余点击，支持 JVM 单元测试校验）：
 * - 旧版全屏暗房浮层 UI 已彻底由首页 3D 画框内 2200ms 两幕式 35mm 琥珀胶片显影着色器取代；
 * - 本文件保留轻量化自动挂墙契约常量与纯函数，并与 [PhotoDissolveRebuildShader] 边界零残留契约保持对齐。
 */
internal object DarkroomAutoMountContract {
    const val DEVELOP_WAVE_DURATION_MS: Int = DarkroomDevelopShader.SILVER_HALIDE_DEVELOP_DURATION_MS
    const val IN_FRAME_DISSOLVE_DURATION_MS: Int = PhotoDissolveRebuildShader.TOTAL_DURATION_MS
    const val POST_DEVELOP_SHOWCASE_DELAY_MS: Long = 550L
    const val EXIT_ANIM_DURATION_MS: Int = 260
    const val AUTO_MOUNT_ENABLED: Boolean = true
    const val SHOW_MANUAL_CONFIRM_BUTTON: Boolean = false
    const val SHOW_RETAKE_BUTTON: Boolean = false

    fun headerTitle(isReadyToMount: Boolean): String =
        if (isReadyToMount) "冲印好啦 ✨" else "正在显影…"

    fun shouldTriggerAutoMount(developProgress: Float, elapsedAfterDevelopMs: Long): Boolean =
        AUTO_MOUNT_ENABLED &&
            DarkroomDevelopShader.clampProgress(developProgress) >= 0.999f &&
            elapsedAfterDevelopMs >= POST_DEVELOP_SHOWCASE_DELAY_MS

    /** 校验画框直出两幕式 35mm 胶片显影是否已无缝零残留落定至清晰成片。 */
    fun isInFrameDevelopSettled(developProgress: Float): Boolean =
        PhotoDissolveRebuildShader.isCompleteAndZeroed(developProgress)
}
