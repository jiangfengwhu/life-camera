package com.lifecamera.app.ui.camera

import android.content.SharedPreferences
import androidx.camera.core.ImageCapture
import com.lifecamera.app.data.CameraFlashMode
import com.lifecamera.app.data.CameraPreferenceContract
import com.lifecamera.app.data.CameraSessionInitialState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round112FlashAndLensRecoveryContractTest {

    @Test
    fun sessionTriStateFlashCyclesPersistsAndMaintainsLegacyBooleanCompatibility() {
        val prefs = InMemorySharedPreferences()
        val session = CameraHardwareSession(
            initialHasPermission = true,
            flashPreferences = prefs,
        )

        // 初始默认态为 OFF
        assertEquals(CameraFlashMode.OFF, session.flashMode)
        assertFalse(session.flashEnabled)
        assertEquals(ImageCapture.FLASH_MODE_OFF, session.currentCameraXFlashMode())

        // 三态循环：OFF -> AUTO -> ON -> OFF
        assertEquals(CameraFlashMode.AUTO, session.cycleFlashMode())
        assertEquals(CameraFlashMode.AUTO, session.flashMode)
        assertTrue(session.flashEnabled)
        assertEquals(ImageCapture.FLASH_MODE_AUTO, session.currentCameraXFlashMode())
        assertEquals(CameraFlashMode.AUTO, CameraPreferenceContract.readFlashMode(prefs))

        // toggleFlash() 向下兼容并走三态循环：AUTO -> ON
        session.toggleFlash()
        assertEquals(CameraFlashMode.ON, session.flashMode)
        assertTrue(session.flashEnabled)
        assertEquals(ImageCapture.FLASH_MODE_ON, session.currentCameraXFlashMode())
        assertEquals(CameraFlashMode.ON, CameraPreferenceContract.readFlashMode(prefs))

        // 模拟应用重启：新会话从同一 SharedPreferences 自动恢复上次记忆的 ON 模式
        val restoredSession = CameraHardwareSession(
            initialHasPermission = true,
            flashPreferences = prefs,
        )
        assertEquals(CameraFlashMode.ON, restoredSession.flashMode)
        assertTrue(restoredSession.flashEnabled)
        assertEquals(ImageCapture.FLASH_MODE_ON, restoredSession.currentCameraXFlashMode())

        // applyInitialPreferenceState 携带默认 OFF 时不得覆盖 SharedPreferences 已记忆的 ON
        restoredSession.applyInitialPreferenceState(CameraSessionInitialState())
        assertEquals(CameraFlashMode.ON, restoredSession.flashMode)

        // 再次循环回到 OFF
        assertEquals(CameraFlashMode.OFF, restoredSession.cycleFlashMode())
        assertFalse(restoredSession.flashEnabled)
        assertEquals(ImageCapture.FLASH_MODE_OFF, restoredSession.currentCameraXFlashMode())

        // 向下兼容旧版布尔开关 setFlash(true / false)
        restoredSession.setFlash(true)
        assertEquals(CameraFlashMode.ON, restoredSession.flashMode)
        assertTrue(restoredSession.flashEnabled)
        restoredSession.setFlash(false)
        assertEquals(CameraFlashMode.OFF, restoredSession.flashMode)
        assertFalse(restoredSession.flashEnabled)
    }

    @Test
    fun cameraXFlashModeMappingCoversAllTriStates() {
        assertEquals(
            ImageCapture.FLASH_MODE_OFF,
            CameraFlashStrategyContract.toCameraXFlashMode(CameraFlashMode.OFF),
        )
        assertEquals(
            ImageCapture.FLASH_MODE_AUTO,
            CameraFlashStrategyContract.toCameraXFlashMode(CameraFlashMode.AUTO),
        )
        assertEquals(
            ImageCapture.FLASH_MODE_ON,
            CameraFlashStrategyContract.toCameraXFlashMode(CameraFlashMode.ON),
        )
    }

    @Test
    fun shouldTriggerFrontScreenFlashPureContractAndSessionEvaluation() {
        // 1. 后置镜头无论闪光灯模式与暗光与否，永不触发屏幕补光
        for (mode in CameraFlashMode.entries) {
            assertFalse(
                CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
                    useFrontCamera = false,
                    flashMode = mode,
                    isLowLight = false,
                ),
            )
            assertFalse(
                CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
                    useFrontCamera = false,
                    flashMode = mode,
                    isLowLight = true,
                ),
            )
            assertFalse(
                CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
                    useFrontCamera = false,
                    flashMode = mode,
                    ambientLux = 2f,
                ),
            )
        }

        // 2. 前置镜头：OFF 永不触发；ON 必定触发；AUTO 仅暗光触发
        assertFalse(
            CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
                useFrontCamera = true,
                flashMode = CameraFlashMode.OFF,
                isLowLight = true,
            ),
        )
        assertTrue(
            CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
                useFrontCamera = true,
                flashMode = CameraFlashMode.ON,
                isLowLight = false,
            ),
        )
        assertTrue(
            CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
                useFrontCamera = true,
                flashMode = CameraFlashMode.ON,
                isLowLight = true,
            ),
        )
        assertFalse(
            CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
                useFrontCamera = true,
                flashMode = CameraFlashMode.AUTO,
                isLowLight = false,
            ),
        )
        assertTrue(
            CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
                useFrontCamera = true,
                flashMode = CameraFlashMode.AUTO,
                isLowLight = true,
            ),
        )

        // 3. 照度 lux 边界与异常值安全判定
        assertTrue(
            CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
                useFrontCamera = true,
                flashMode = CameraFlashMode.AUTO,
                ambientLux = 0f,
            ),
        )
        assertTrue(
            CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
                useFrontCamera = true,
                flashMode = CameraFlashMode.AUTO,
                ambientLux = CameraFlashStrategyContract.DEFAULT_LOW_LIGHT_LUX_THRESHOLD,
            ),
        )
        assertFalse(
            CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
                useFrontCamera = true,
                flashMode = CameraFlashMode.AUTO,
                ambientLux = CameraFlashStrategyContract.DEFAULT_LOW_LIGHT_LUX_THRESHOLD + 0.5f,
            ),
        )
        assertFalse(
            CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
                useFrontCamera = true,
                flashMode = CameraFlashMode.AUTO,
                ambientLux = null,
            ),
        )
        assertFalse(
            CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
                useFrontCamera = true,
                flashMode = CameraFlashMode.AUTO,
                ambientLux = Float.NaN,
            ),
        )
        assertFalse(
            CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
                useFrontCamera = true,
                flashMode = CameraFlashMode.AUTO,
                ambientLux = Float.POSITIVE_INFINITY,
            ),
        )
        assertFalse(
            CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
                useFrontCamera = true,
                flashMode = CameraFlashMode.AUTO,
                ambientLux = -5f,
            ),
        )

        // 4. CameraHardwareSession 实例方法联动校验
        val session = CameraHardwareSession(initialHasPermission = true)
        session.setFlashMode(CameraFlashMode.AUTO)
        assertFalse(session.shouldTriggerFrontScreenFlash(isLowLight = true)) // 当前为后摄
        session.toggleLens() // 切至前摄
        assertFalse(session.shouldTriggerFrontScreenFlash(isLowLight = false))
        assertTrue(session.shouldTriggerFrontScreenFlash(isLowLight = true))
        assertTrue(session.shouldTriggerFrontScreenFlash(ambientLux = 10f))
        assertFalse(session.shouldTriggerFrontScreenFlash(ambientLux = 120f))
        session.setFlashMode(CameraFlashMode.ON)
        assertTrue(session.shouldTriggerFrontScreenFlash(isLowLight = false))
    }

    @Test
    fun lensRecoveryStateMachineFallsBackFromBackToFrontOnBindException() {
        val attempts = mutableListOf<Boolean>()
        val outcome = CameraLensRecoveryContract.executeBindWithFallback(
            requestedFront = false,
            hasBackCamera = true,
            hasFrontCamera = true,
            previousRetryCount = 0,
        ) { targetFront ->
            attempts += targetFront
            if (!targetFront) {
                throw IllegalStateException("back_camera_in_use")
            }
            "FRONT_CAMERA_BOUND"
        }

        assertEquals(listOf(false, true), attempts)
        assertEquals("FRONT_CAMERA_BOUND", outcome.boundValue)
        assertTrue(outcome.activeFrontCamera)
        assertEquals(CameraRecoveryStatus.FALLBACK_ACTIVE, outcome.recoveryState.status)
        assertFalse(outcome.recoveryState.requestedFrontCamera)
        assertTrue(outcome.recoveryState.activeFrontCamera)
        assertTrue(outcome.recoveryState.didFallbackLens)
        assertTrue(outcome.recoveryState.canRetry)
        assertEquals(
            CameraLensRecoveryContract.FALLBACK_TO_FRONT_MESSAGE,
            outcome.recoveryState.userMessage,
        )
        assertEquals("back_camera_in_use", outcome.recoveryState.failureReason)
    }

    @Test
    fun lensRecoveryStateMachineFallsBackFromFrontToBackAndHandlesUnavailableRetryFlow() {
        // 1. 前摄绑定异常 → 自动回退后摄
        val frontFailOutcome = CameraLensRecoveryContract.executeBindWithFallback(
            requestedFront = true,
            hasBackCamera = true,
            hasFrontCamera = true,
        ) { targetFront ->
            if (targetFront) throw RuntimeException("front_hal_timeout")
            "BACK_CAMERA_BOUND"
        }
        assertEquals("BACK_CAMERA_BOUND", frontFailOutcome.boundValue)
        assertFalse(frontFailOutcome.activeFrontCamera)
        assertEquals(CameraRecoveryStatus.FALLBACK_ACTIVE, frontFailOutcome.recoveryState.status)
        assertEquals(
            CameraLensRecoveryContract.FALLBACK_TO_BACK_MESSAGE,
            frontFailOutcome.recoveryState.userMessage,
        )
        assertTrue(frontFailOutcome.recoveryState.canRetry)

        // 2. 请求后摄但设备仅上报前摄 → 自动直切前摄并记录回退提示
        val missingBackOutcome = CameraLensRecoveryContract.executeBindWithFallback(
            requestedFront = false,
            hasBackCamera = false,
            hasFrontCamera = true,
        ) { targetFront ->
            assertTrue("后摄不存在时应直接尝试前摄", targetFront)
            "FRONT_ONLY_BOUND"
        }
        assertEquals("FRONT_ONLY_BOUND", missingBackOutcome.boundValue)
        assertEquals(CameraRecoveryStatus.FALLBACK_ACTIVE, missingBackOutcome.recoveryState.status)
        assertEquals("requested_lens_unavailable", missingBackOutcome.recoveryState.failureReason)

        // 3. 双侧镜头均抛异常 → 进入 UNAVAILABLE，暴露中文轻提示与可重试标记
        val bothFailOutcome = CameraLensRecoveryContract.executeBindWithFallback<String>(
            requestedFront = false,
            hasBackCamera = true,
            hasFrontCamera = true,
            previousRetryCount = 1,
        ) { targetFront ->
            throw IllegalStateException(if (targetFront) "front_err" else "back_err")
        }
        assertNull(bothFailOutcome.boundValue)
        assertEquals(CameraRecoveryStatus.UNAVAILABLE, bothFailOutcome.recoveryState.status)
        assertFalse(bothFailOutcome.recoveryState.didFallbackLens)
        assertTrue(bothFailOutcome.recoveryState.canRetry)
        assertEquals(1, bothFailOutcome.recoveryState.retryCount)
        assertEquals(CameraLensRecoveryContract.UNAVAILABLE_MESSAGE, bothFailOutcome.recoveryState.userMessage)
        assertNotNull(bothFailOutcome.recoveryState.failureReason)
        assertTrue(bothFailOutcome.recoveryState.failureReason!!.contains("back_err"))
        assertTrue(bothFailOutcome.recoveryState.failureReason!!.contains("front_err"))

        // 4. 触发重试进入 RETRYING（retryCount 递增且暂禁重入），重连成功后复位 HEALTHY
        val retryingState = CameraLensRecoveryContract.markRetrying(bothFailOutcome.recoveryState)
        assertEquals(CameraRecoveryStatus.RETRYING, retryingState.status)
        assertEquals(2, retryingState.retryCount)
        assertFalse(retryingState.canRetry)
        assertEquals(CameraLensRecoveryContract.RETRYING_MESSAGE, retryingState.userMessage)

        val recoveredOutcome = CameraLensRecoveryContract.executeBindWithFallback(
            requestedFront = false,
            hasBackCamera = true,
            hasFrontCamera = true,
            previousRetryCount = retryingState.retryCount,
        ) { "BACK_RECOVERED" }
        assertEquals("BACK_RECOVERED", recoveredOutcome.boundValue)
        assertEquals(CameraRecoveryStatus.HEALTHY, recoveredOutcome.recoveryState.status)
        assertEquals(0, recoveredOutcome.recoveryState.retryCount)
        assertNull(recoveredOutcome.recoveryState.userMessage)
        assertFalse(recoveredOutcome.recoveryState.canRetry)
    }

    @Test
    fun sessionRetryCameraBindGuardsWithoutPermissionOrBindingContext() {
        val noPermSession = CameraHardwareSession(initialHasPermission = false)
        assertFalse(noPermSession.retryCameraBind())

        val noBindSession = CameraHardwareSession(initialHasPermission = true)
        assertFalse(noBindSession.retryCameraBind())
        assertEquals(CameraRecoveryStatus.HEALTHY, noBindSession.recoveryState.status)
    }

    @Test
    fun staticSourceAuditConfirmsWiringAndZeroForbiddenAnimations() {
        val sessionSrc = resolveSourceFile("app/src/main/java/com/lifecamera/app/ui/camera/CameraHardwareSession.kt").readText()
        val contractSrc = resolveSourceFile("app/src/main/java/com/lifecamera/app/data/CameraPreferenceContract.kt").readText()

        assertTrue(contractSrc.contains("enum class CameraFlashMode"))
        assertTrue(contractSrc.contains("fun readFlashMode("))
        assertTrue(contractSrc.contains("fun writeFlashMode("))
        assertTrue(sessionSrc.contains("ImageCapture.FLASH_MODE_AUTO"))
        assertTrue(sessionSrc.contains("fun shouldTriggerFrontScreenFlash("))
        assertTrue(sessionSrc.contains("data class CameraRecoveryState("))
        assertTrue(sessionSrc.contains("fun retryCameraBind(): Boolean"))

        for ((name, src) in listOf(
            "CameraHardwareSession.kt" to sessionSrc,
            "CameraPreferenceContract.kt" to contractSrc,
        )) {
            assertFalse("$name 严禁 fadeIn(", src.contains("fadeIn("))
            assertFalse("$name 严禁 fadeOut(", src.contains("fadeOut("))
            assertFalse("$name 严禁 Crossfade(", src.contains("Crossfade("))
        }
    }

    private fun resolveSourceFile(relativePathFromRoot: String): File {
        val direct = File(relativePathFromRoot)
        if (direct.exists()) return direct
        val fromAppModule = File(relativePathFromRoot.removePrefix("app/"))
        if (fromAppModule.exists()) return fromAppModule
        val fromParent = File("..", relativePathFromRoot)
        if (fromParent.exists()) return fromParent
        error("无法定位源码文件: $relativePathFromRoot")
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val map = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(map)
        override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private var clearAll = false
            override fun putString(key: String?, value: String?): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = this
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun remove(key: String?): SharedPreferences.Editor {
                if (key != null) pending[key] = null
                return this
            }
            override fun clear(): SharedPreferences.Editor {
                clearAll = true
                return this
            }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) map.clear()
                for ((k, v) in pending) {
                    if (v == null) map.remove(k) else map[k] = v
                }
            }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }
}
