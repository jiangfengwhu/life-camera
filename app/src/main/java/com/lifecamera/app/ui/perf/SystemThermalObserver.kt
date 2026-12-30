package com.lifecamera.app.ui.perf

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.lifecamera.app.data.IdempotentResourceGuard
import com.lifecamera.app.data.ResourceLifecycleController
import com.lifecamera.app.data.ResourceLifecyclePhase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 生命周期安全的 Android 13+（`minSdk = 33`）系统热状态与省电模式观察器：
 * - 初始化即读取 `PowerManager.currentThermalStatus`、`PowerManager.isPowerSaveMode` 与当前电量百分比；
 * - 通过 `PowerManager.addThermalStatusListener` 与受保护系统广播（省电模式切换 / 低电量状态变化）静默实时感知；
 * - 严格遵循 `StructuredConcurrencyContract` 的 [ResourceLifecycleController] 与 [IdempotentResourceGuard] 规范：
 *   - `start()`（绑定 `ON_START`）幂等注册并立即刷新预算；
 *   - `stop()`（绑定 `ON_STOP`）幂等反注册，退后台零回调零泄漏；
 *   - `dispose()`（绑定 `ON_DESTROY` / `onDispose`）永久幂等清理，杜绝重复反注册异常。
 */
class SystemThermalObserver(context: Context) {

    private val appContext: Context = context.applicationContext
    private val powerManager: PowerManager? = runCatching {
        appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }.getOrNull()
    private val batteryManager: BatteryManager? = runCatching {
        appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    }.getOrNull()

    private val lifecycleController = ResourceLifecycleController(ResourceLifecyclePhase.PAUSED)
    private val disposeGuard = IdempotentResourceGuard()
    private val thermalListenerRegistered = AtomicBoolean(false)
    private val powerReceiverRegistered = AtomicBoolean(false)

    private val _renderBudget = MutableStateFlow(readCurrentBudget())

    /** 当前全应用背景动效与陀螺仪自适应渲染预算流（初始即反映设备真实热状态与省电状态）。 */
    val renderBudget: StateFlow<CraftRenderBudget> = _renderBudget.asStateFlow()

    val isObserving: Boolean
        get() = lifecycleController.isActive

    val isDisposed: Boolean
        get() = disposeGuard.isReleased || lifecycleController.isDisposed

    private val thermalStatusListener = PowerManager.OnThermalStatusChangedListener { status ->
        publishBudget(thermalStatusOverride = status)
    }

    private val powerStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            publishBudget()
        }
    }

    /**
     * 幂等启动系统热状态与省电模式监听（供宿主 `ON_START` 调用）。
     * 已处于活跃态或已销毁时安全空操作。
     */
    fun start() {
        if (isDisposed) return
        val transitioned = lifecycleController.onResume {
            registerListenersIdempotently()
            publishBudget()
        }
        if (!transitioned && lifecycleController.isActive) {
            publishBudget()
        }
    }

    /**
     * 幂等暂停系统监听并释放回调引用（供宿主 `ON_STOP` 调用），退后台零电量与引用泄漏。
     */
    fun stop() {
        lifecycleController.onPause {
            unregisterListenersIdempotently()
        }
    }

    /**
     * 不可逆幂等销毁观察器（供宿主 `ON_DESTROY` / `onDispose` 调用），多线程或重复调用均精确仅清理一次。
     */
    fun dispose() {
        disposeGuard.releaseOnce {
            lifecycleController.onDispose {
                unregisterListenersIdempotently()
            }
            unregisterListenersIdempotently()
        }
    }

    /**
     * 主动同步一次系统热状态、省电模式与电量读数。
     */
    fun refreshNow() {
        if (isDisposed) return
        publishBudget()
    }

    private fun registerListenersIdempotently() {
        val pm = powerManager
        if (pm != null && thermalListenerRegistered.compareAndSet(false, true)) {
            val ok = runCatching {
                pm.addThermalStatusListener(appContext.mainExecutor, thermalStatusListener)
                true
            }.getOrDefault(false)
            if (!ok) {
                thermalListenerRegistered.set(false)
            }
        }
        if (powerReceiverRegistered.compareAndSet(false, true)) {
            val filter = IntentFilter().apply {
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                addAction(Intent.ACTION_BATTERY_LOW)
                addAction(Intent.ACTION_BATTERY_OKAY)
            }
            val ok = runCatching {
                ContextCompat.registerReceiver(
                    appContext,
                    powerStateReceiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                true
            }.getOrDefault(false)
            if (!ok) {
                powerReceiverRegistered.set(false)
            }
        }
    }

    private fun unregisterListenersIdempotently() {
        if (thermalListenerRegistered.compareAndSet(true, false)) {
            runCatching {
                powerManager?.removeThermalStatusListener(thermalStatusListener)
            }
        }
        if (powerReceiverRegistered.compareAndSet(true, false)) {
            runCatching {
                appContext.unregisterReceiver(powerStateReceiver)
            }
        }
    }

    private fun publishBudget(thermalStatusOverride: Int? = null) {
        val next = readCurrentBudget(thermalStatusOverride)
        if (_renderBudget.value != next) {
            _renderBudget.value = next
        }
    }

    private fun readCurrentBudget(thermalStatusOverride: Int? = null): CraftRenderBudget {
        val thermalStatus = thermalStatusOverride ?: runCatching {
            powerManager?.currentThermalStatus ?: ThermalAndBatteryCraftContract.THERMAL_STATUS_NONE
        }.getOrDefault(ThermalAndBatteryCraftContract.THERMAL_STATUS_NONE)

        val isPowerSaveMode = runCatching {
            powerManager?.isPowerSaveMode ?: false
        }.getOrDefault(false)

        val rawBatteryPercent = runCatching {
            batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        }.getOrNull()
        val safeBatteryPercent = rawBatteryPercent?.takeIf { it in 0..100 }

        val tier = ThermalAndBatteryCraftContract.resolveRenderTier(
            thermalStatus = thermalStatus,
            isPowerSaveMode = isPowerSaveMode,
            batteryPercent = safeBatteryPercent,
        )
        return ThermalAndBatteryCraftContract.budgetFor(tier)
    }
}
