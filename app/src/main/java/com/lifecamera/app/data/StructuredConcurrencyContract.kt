package com.lifecamera.app.data

import kotlinx.coroutines.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * 资源生命周期三态契约：
 * - [ACTIVE]：前台活跃态，允许正常驱动音频、传感器与相机硬件；
 * - [PAUSED]：退后台/暂停态，已释放瞬态活跃硬件资源（如播放中的 AudioTrack、传感器监听），可安全恢复；
 * - [DISPOSED]：终态已销毁，全部底层资源已幂等释放，严禁再次恢复或重复释放。
 */
enum class ResourceLifecyclePhase {
    ACTIVE,
    PAUSED,
    DISPOSED,
}

/**
 * 纯 Kotlin 线程安全幂等资源释放守卫（基于 [AtomicBoolean]）：
 * - 无论 `releaseOnce` 被串行调用 1 次还是多线程并发调用 100 次，底层释放回调精确仅执行一次；
 * - 彻底杜绝 `SoundPool`、`AudioTrack`、`SensorManager`、`ProcessCameraProvider` 重复释放引发的原生崩溃。
 */
class IdempotentResourceGuard {
    private val released = AtomicBoolean(false)

    val isReleased: Boolean
        get() = released.get()

    /**
     * 仅在首次调用时执行 [onRelease] 并返回 `true`；后续或并发重复调用直接幂等短路返回 `false`。
     */
    inline fun releaseOnce(onRelease: () -> Unit): Boolean {
        if (!tryAcquireRelease()) return false
        onRelease()
        return true
    }

    /**
     * 原子抢占唯一一次释放权（供内联或自定义清理路径使用）。
     */
    fun tryAcquireRelease(): Boolean = released.compareAndSet(false, true)
}

/**
 * 线程安全资源生命周期状态机控制器（支持 `ACTIVE <-> PAUSED -> DISPOSED` 确定性转移与防重入）：
 * - `onPause(releaseTransient)`：仅从 `ACTIVE` 转移至 `PAUSED` 时触发一次瞬态资源清理；
 * - `onResume(onRestore)`：仅从 `PAUSED` 恢复至 `ACTIVE` 时触发，`DISPOSED` 终态永不复活；
 * - `onDispose(releaseAll)`：通过内置 [IdempotentResourceGuard] 保证全局全量释放精确只执行一次。
 */
class ResourceLifecycleController(
    initialPhase: ResourceLifecyclePhase = ResourceLifecyclePhase.ACTIVE,
) {
    private val phaseRef = AtomicReference(initialPhase)
    private val disposeGuard = IdempotentResourceGuard().apply {
        if (initialPhase == ResourceLifecyclePhase.DISPOSED) {
            tryAcquireRelease()
        }
    }

    val phase: ResourceLifecyclePhase
        get() = phaseRef.get()

    val isActive: Boolean
        get() = phaseRef.get() == ResourceLifecyclePhase.ACTIVE

    val isPaused: Boolean
        get() = phaseRef.get() == ResourceLifecyclePhase.PAUSED

    val isDisposed: Boolean
        get() = disposeGuard.isReleased || phaseRef.get() == ResourceLifecyclePhase.DISPOSED

    /**
     * 切入暂停态并释放瞬态资源（仅 `ACTIVE -> PAUSED` 生效，重复调用幂等跳过）。
     */
    inline fun onPause(releaseTransient: () -> Unit = {}): Boolean {
        if (!tryTransitionToPaused()) return false
        releaseTransient()
        return true
    }

    /**
     * 从暂停态恢复至活跃态（`DISPOSED` 终态严格不可逆，返回 `false`）。
     */
    inline fun onResume(onRestore: () -> Unit = {}): Boolean {
        if (!tryTransitionToActive()) return false
        onRestore()
        return true
    }

    /**
     * 进入不可逆销毁终态并幂等释放全部底层资源（并发多次调用仅首次执行 [releaseAll]）。
     */
    inline fun onDispose(releaseAll: () -> Unit = {}): Boolean {
        if (!tryTransitionToDisposed()) return false
        releaseAll()
        return true
    }

    fun tryTransitionToPaused(): Boolean =
        phaseRef.compareAndSet(ResourceLifecyclePhase.ACTIVE, ResourceLifecyclePhase.PAUSED)

    fun tryTransitionToActive(): Boolean =
        phaseRef.compareAndSet(ResourceLifecyclePhase.PAUSED, ResourceLifecyclePhase.ACTIVE)

    fun tryTransitionToDisposed(): Boolean {
        val acquired = disposeGuard.tryAcquireRelease()
        if (!acquired) return false
        phaseRef.set(ResourceLifecyclePhase.DISPOSED)
        return true
    }
}

/**
 * 第 29 轮全应用结构化并发与协程取消卫生契约（纯 Kotlin，支持 JVM 单元测试）：
 * - 统一识别协程取消异常（含 `kotlinx.coroutines.CancellationException` 与 `TimeoutCancellationException`）；
 * - 提供取消安全的 `runSuspendCatching` / `runCancellableCatching`，彻底杜绝 `runCatching` 吞掉取消信号。
 */
object StructuredConcurrencyContract {
    /**
     * 判断给定异常是否为协程取消信号（严禁在挂起链路中被吞掉）。
     */
    fun isCancellationThrowable(throwable: Throwable): Boolean =
        throwable is CancellationException

    /**
     * 若 [throwable] 为协程取消信号则立即重新抛出，保持结构化并发取消链完整。
     */
    fun rethrowIfCancellation(throwable: Throwable) {
        if (isCancellationThrowable(throwable)) {
            throw throwable
        }
    }

    /**
     * 校验给定的生命周期状态迁移是否符合 `ACTIVE <-> PAUSED -> DISPOSED` 确定性契约。
     */
    fun canTransition(
        from: ResourceLifecyclePhase,
        to: ResourceLifecyclePhase,
    ): Boolean = when (from) {
        ResourceLifecyclePhase.ACTIVE -> to == ResourceLifecyclePhase.PAUSED || to == ResourceLifecyclePhase.DISPOSED
        ResourceLifecyclePhase.PAUSED -> to == ResourceLifecyclePhase.ACTIVE || to == ResourceLifecyclePhase.DISPOSED
        ResourceLifecyclePhase.DISPOSED -> false
    }
}

/**
 * 取消安全的挂起异常捕获：
 * - 普通业务/IO 异常安全包装为 [Result.failure]；
 * - 遇到 [CancellationException]（含超时取消）时严格重新抛出，绝不破坏结构化并发取消链。
 */
suspend inline fun <T> runSuspendCatching(block: () -> T): Result<T> {
    return try {
        Result.success(block())
    } catch (t: Throwable) {
        if (StructuredConcurrencyContract.isCancellationThrowable(t)) {
            throw t
        }
        Result.failure(t)
    }
}

/**
 * [runSuspendCatching] 的语义化别名，用于在挂起与协程链路中显式表达「可取消安全捕获」。
 */
suspend inline fun <T> runCancellableCatching(block: () -> T): Result<T> =
    runSuspendCatching(block)
