package com.lifecamera.app

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.os.Bundle
import android.util.Log
import app.rive.runtime.kotlin.core.Rive
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.lifecamera.app.data.ImageCacheBudget
import com.lifecamera.app.data.ImageCacheBudgetContract
import com.lifecamera.app.data.PaperJournalStorage
import com.lifecamera.app.data.PhotoAmbientColorExtractor
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.ui.museum.MicroCementWallTextureCache
import com.lifecamera.app.ui.perf.AppColdStartAndMemoryPressureContract
import com.lifecamera.app.ui.perf.CoilMemoryTrimStrategy
import com.lifecamera.app.ui.perf.JournalLruTrimAction
import com.lifecamera.app.ui.perf.MemoryTrimActionPlan
import java.util.concurrent.atomic.AtomicInteger

/**
 * 「无印相机」全局自定义 `Application` 入口：
 * 1. 启动时零同步磁盘 I/O，轻量化初始化 Rive 原生状态机运行时（失败时无缝回退至 AGSL/Canvas 物理渲染）；
 * 2. 实现 Coil [ImageLoaderFactory]，依据 [ImageCacheBudgetContract] 动态配置分层内存缓存与独立磁盘缓存（`coil_image_cache`），
 *    关闭冗余 HTTP 缓存头校验与默认淡入淡出，启用本地文件硬件位图解码并隔离像素采样路径；
 * 3. 监听系统 [onTrimMemory] / [onLowMemory] 回调，接入 [AppColdStartAndMemoryPressureContract.computeMemoryTrimActionPlan]，
 *    按前后台状态分级联动 Coil 内存缓存、氛围色缓存、手账 32 项 LRU（严守脏草稿不丢弃）与预烘焙微水泥展墙缓存，实现低内存全域自愈。
 */
class LifeCameraApplication : Application(), ImageLoaderFactory {

    @Volatile
    private var managedImageLoader: ImageLoader? = null

    private val startedActivityCount = AtomicInteger(0)

    private val foregroundTracker = object : ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) {
            isAppForeground = startedActivityCount.incrementAndGet() > 0
        }
        override fun onActivityResumed(activity: Activity) {
            isAppForeground = true
        }
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) {
            val remaining = startedActivityCount.decrementAndGet().coerceAtLeast(0)
            if (remaining == 0) {
                startedActivityCount.set(0)
            }
            isAppForeground = remaining > 0
        }
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(foregroundTracker)
        activeCacheBudget = resolveDeviceCacheBudget()
        isRiveInitialized = runCatching {
            Rive.init(applicationContext)
            true
        }.onFailure { error ->
            Log.w(TAG, "Rive 运行时初始化失败，已自动回退至 AGSL/Canvas 物理渲染", error)
        }.getOrDefault(false)
    }

    override fun newImageLoader(): ImageLoader {
        val budget = resolveDeviceCacheBudget().also { activeCacheBudget = it }
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(budget.memoryCachePercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve(ImageCacheBudgetContract.DISK_CACHE_DIR_NAME))
                    .maxSizeBytes(budget.diskCacheMaxBytes)
                    .build()
            }
            .respectCacheHeaders(false)
            .allowHardware(true)
            .crossfade(false)
            .build()
            .also { managedImageLoader = it }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        val plan = AppColdStartAndMemoryPressureContract.computeMemoryTrimActionPlan(
            trimLevel = level,
            isAppForeground = isAppForeground,
            hasDirtyJournalDraft = PaperJournalStorage.hasDirtyDrafts(),
        )
        executeMemoryTrimPlan(rawLevel = level, plan = plan)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        val plan = AppColdStartAndMemoryPressureContract.computeMemoryTrimActionPlan(
            trimLevel = AppColdStartAndMemoryPressureContract.TRIM_MEMORY_COMPLETE,
            isAppForeground = isAppForeground,
            hasDirtyJournalDraft = PaperJournalStorage.hasDirtyDrafts(),
        )
        executeMemoryTrimPlan(
            rawLevel = AppColdStartAndMemoryPressureContract.TRIM_MEMORY_COMPLETE,
            plan = plan,
        )
    }

    private fun executeMemoryTrimPlan(rawLevel: Int, plan: MemoryTrimActionPlan) {
        if (!plan.hasAnyAction) return

        when (plan.coilTrimStrategy) {
            CoilMemoryTrimStrategy.KEEP -> Unit
            CoilMemoryTrimStrategy.TRIM_PREFETCH_AND_HALF -> {
                managedImageLoader?.memoryCache?.trimMemory(rawLevel)
            }
            CoilMemoryTrimStrategy.CLEAR_ALL -> {
                managedImageLoader?.memoryCache?.clear()
            }
        }

        if (plan.shouldClearAmbientColorCache) {
            PhotoAmbientColorExtractor.clearCache()
        }
        if (plan.shouldClearPhotoDimensionCache) {
            PhotoStorage.clearPhotoDimensionCache()
        }

        when (plan.journalCacheAction) {
            JournalLruTrimAction.KEEP -> Unit
            JournalLruTrimAction.SHRINK_TO_WATERMARK -> {
                PaperJournalStorage.trimMemoryCache(
                    targetMaxEntries = plan.journalCacheTargetCapacity,
                    preserveDirtyDrafts = plan.preserveDirtyJournalDrafts,
                )
            }
            JournalLruTrimAction.CLEAR_CLEAN_ENTRIES -> {
                PaperJournalStorage.clearMemoryCache()
            }
        }

        if (plan.shouldClearMicroCementWallCache) {
            MicroCementWallTextureCache.clear()
        }
    }

    private fun resolveDeviceCacheBudget(): ImageCacheBudget {
        val activityManager = getSystemService(ActivityManager::class.java)
        val memoryClassMb = activityManager?.memoryClass ?: ImageCacheBudgetContract.LOW_RAM_THRESHOLD_MB
        val isLowRam = activityManager?.isLowRamDevice ?: false
        return ImageCacheBudgetContract.computeCacheBudget(
            memoryClassMb = memoryClassMb,
            isLowRamDevice = isLowRam,
        )
    }

    companion object {
        private const val TAG = "LifeCameraApplication"

        /** Rive 原生状态机运行时是否初始化成功。 */
        @Volatile
        var isRiveInitialized: Boolean = false
            internal set

        /** 当前应用是否处于前台活跃状态（由轻量 ActivityLifecycleCallbacks 无 I/O 维护）。 */
        @Volatile
        var isAppForeground: Boolean = false
            internal set

        /** 当前设备激活的分层图像缓存与解码预算。 */
        @Volatile
        var activeCacheBudget: ImageCacheBudget = ImageCacheBudgetContract.computeCacheBudget(
            memoryClassMb = 256,
            isLowRamDevice = false,
        )
            internal set
    }
}
