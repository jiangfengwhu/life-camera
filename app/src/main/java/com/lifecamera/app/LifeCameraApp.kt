package com.lifecamera.app

import android.app.Application
import android.util.Log
import app.rive.runtime.kotlin.core.Rive

/**
 * Custom Application entry point for 人生相机.
 * Initializes the native Rive Android runtime once at process startup.
 */
class LifeCameraApp : Application() {

    override fun onCreate() {
        super.onCreate()
        isRiveInitialized = runCatching {
            Rive.init(applicationContext)
            true
        }.onFailure { error ->
            Log.w(TAG, "Rive runtime initialization fell back to AGSL/Canvas rendering", error)
        }.getOrDefault(false)
    }

    companion object {
        private const val TAG = "LifeCameraApp"

        @Volatile
        var isRiveInitialized: Boolean = false
            internal set
    }
}
