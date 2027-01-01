package com.lifecamera.app.ui.detail

import android.content.Context

/**
 * 3:4 双面明信片晒图皮肤轻量持久化偏好（SharedPreferences）：
 * - 保存与读取用户上次偏爱的 [ShareCardStyle]（`WARM_COTTON` / `DARKROOM_VINYL`），默认 [ShareCardStyle.WARM_COTTON]；
 * - 读写均包裹 `runCatching` 并使用异步 `apply()`，确保零主线程磁盘阻塞且兼容测试环境。
 */
object ShareCardStylePreference {
    internal const val PREFS_NAME: String = "xiangsu_share_card_prefs"
    internal const val KEY_PREFERRED_STYLE: String = "preferred_share_card_style"
    val DEFAULT_STYLE: ShareCardStyle = ShareCardStyle.WARM_COTTON

    fun resolveStyle(rawName: String?): ShareCardStyle {
        val normalized = rawName?.trim().orEmpty()
        if (normalized.isEmpty()) return DEFAULT_STYLE
        return ShareCardStyle.entries.firstOrNull { it.name == normalized } ?: DEFAULT_STYLE
    }

    fun readPreferredStyle(context: Context): ShareCardStyle {
        return runCatching {
            val raw = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_PREFERRED_STYLE, null)
            resolveStyle(raw)
        }.getOrDefault(DEFAULT_STYLE)
    }

    fun savePreferredStyle(context: Context, style: ShareCardStyle) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PREFERRED_STYLE, style.name)
                .apply()
        }
    }

    internal fun clearForTests(context: Context) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply()
        }
    }
}
