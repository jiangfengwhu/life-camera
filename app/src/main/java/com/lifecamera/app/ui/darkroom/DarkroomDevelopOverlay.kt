package com.lifecamera.app.ui.darkroom

import com.lifecamera.app.shaders.DarkroomDevelopShader

/**
 * 拍立得日光显影自动挂墙契约（零多余点击，支持 JVM 单元测试校验）：
 * - 旧版全屏暗房浮层 UI 已彻底由首页 3D 画框内 1350ms AGSL 星光显影波取代；
 * - 本文件仅保留轻量化自动挂墙契约常量与纯函数，零冗余 UI 代码。
 */
internal object DarkroomAutoMountContract {
    const val DEVELOP_WAVE_DURATION_MS: Int = DarkroomDevelopShader.SILVER_HALIDE_DEVELOP_DURATION_MS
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
}
