package com.lifecamera.app

import android.app.ActivityManager
import android.app.Application
import android.util.Log
import app.rive.runtime.kotlin.core.Rive
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.lifecamera.app.data.CacheTrimAction
import com.lifecamera.app.data.ImageCacheBudget
import com.lifecamera.app.data.ImageCacheBudgetContract
import com.lifecamera.app.data.PaperJournalStorage
import com.lifecamera.app.data.PhotoAmbientColorExtractor
import com.lifecamera.app.ui.museum.MicroCementWallTextureCache

/**
 * 「无印相机」全局自定义 `Application` 入口：
 * 1. 启动时轻量化初始化 Rive 原生状态机运行时（失败时无缝回退至 AGSL/Canvas 物理渲染）；
 * 2. 实现 Coil [ImageLoaderFactory]，依据 [ImageCacheBudgetContract] 动态配置分层内存缓存与独立磁盘缓存（`coil_image_cache`），
 *    关闭冗余 HTTP 缓存头校验与默认淡入淡出，启用本地文件硬件位图解码并隔离像素采样路径；
 * 3. 监听系统 [onTrimMemory] / [onLowMemory] 回调，分层修剪 Coil 内存缓存与氛围色提取缓存，低内存压力下零 OOM 自愈。
 */
class LifeCameraApplication : Application(), ImageLoaderFactory {

    @Volatile
    private var managedImageLoader: ImageLoader? = null

    override fun onCreate() {
        super.onCreate()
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
        when (ImageCacheBudgetContract.resolveTrimMemoryAction(level)) {
            CacheTrimAction.NONE -> Unit
            CacheTrimAction.TRIM_HALF -> {
                managedImageLoader?.memoryCache?.trimMemory(level)
                if (level >= ImageCacheBudgetContract.TRIM_MEMORY_BACKGROUND) {
                    PhotoAmbientColorExtractor.clearCache()
                    PaperJournalStorage.clearMemoryCache()
                }
            }
            CacheTrimAction.CLEAR_MEMORY_CACHE -> {
                managedImageLoader?.memoryCache?.clear()
                PhotoAmbientColorExtractor.clearCache()
                MicroCementWallTextureCache.clear()
                PaperJournalStorage.clearMemoryCache()
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        managedImageLoader?.memoryCache?.clear()
        PhotoAmbientColorExtractor.clearCache()
        MicroCementWallTextureCache.clear()
        PaperJournalStorage.clearMemoryCache()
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

        /** 当前设备激活的分层图像缓存与解码预算。 */
        @Volatile
        var activeCacheBudget: ImageCacheBudget = ImageCacheBudgetContract.computeCacheBudget(
            memoryClassMb = 256,
            isLowRamDevice = false,
        )
            internal set
    }
}
