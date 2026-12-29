package com.lifecamera.app.ui.components

import android.content.Context
import androidx.annotation.RawRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.rive.runtime.kotlin.RiveAnimationView
import app.rive.runtime.kotlin.core.Alignment
import app.rive.runtime.kotlin.core.Fit
import com.lifecamera.app.LifeCameraApplication

/**
 * Declarative state-machine input payload for [RiveMechanicalView].
 *
 * - [booleans]: Boolean state-machine inputs keyed by input name.
 * - [numbers]: Numeric state-machine inputs keyed by input name.
 * - [triggers]: Monotonically increasing trigger counters keyed by trigger name.
 *   Incrementing a counter causes [RiveMechanicalView] to fire that Rive trigger once.
 */
@Immutable
data class RiveMechanicalState(
    val booleans: Map<String, Boolean> = emptyMap(),
    val numbers: Map<String, Float> = emptyMap(),
    val triggers: Map<String, Int> = emptyMap(),
)

/**
 * Computes which Rive trigger names should fire given previous and next trigger counters.
 * Pure helper exposed for unit testing.
 */
internal fun computeTriggersToFire(
    previous: Map<String, Int>,
    current: Map<String, Int>,
): List<String> {
    if (current.isEmpty()) return emptyList()
    val result = mutableListOf<String>()
    for ((name, count) in current) {
        val prev = previous[name] ?: 0
        if (count > prev) {
            result += name
        }
    }
    return result
}

/**
 * 清洗 Rive 状态机输入：过滤空白键名，并将 `NaN`/`Infinity` 数值安全归零，防止原生 JNI 异常或崩溃。
 */
internal fun sanitizeRiveMechanicalState(state: RiveMechanicalState): RiveMechanicalState {
    val cleanBooleans = state.booleans.filterKeys { it.isNotBlank() }
    val cleanNumbers = buildMap {
        for ((name, value) in state.numbers) {
            if (name.isNotBlank()) {
                put(name, if (value.isFinite()) value else 0f)
            }
        }
    }
    val cleanTriggers = state.triggers.filterKeys { it.isNotBlank() }
    return RiveMechanicalState(
        booleans = cleanBooleans,
        numbers = cleanNumbers,
        triggers = cleanTriggers,
    )
}

/**
 * Resolves an optional `res/raw/<rawName>.riv` resource ID at runtime without requiring
 * a compile-time `R.raw.*` reference when designers have not yet bundled the `.riv` asset.
 */
@Suppress("DiscouragedApi")
fun resolveRawRiveResId(context: Context, rawName: String): Int? {
    if (rawName.isBlank()) return null
    val id = runCatching {
        context.resources.getIdentifier(rawName, "raw", context.packageName)
    }.getOrDefault(0)
    return id.takeIf { it != 0 }
}

/**
 * Reusable Jetpack Compose wrapper around [RiveAnimationView] for mechanical micro-interactions
 * (shutter iris, brass stamp, relic box latch, astrolabe crown, etc.).
 *
 * When [rawResId] is null, the Rive native runtime is unavailable, or loading the `.riv` asset
 * fails, this component seamlessly falls back to [fallback] (AGSL / Canvas physical rendering)
 * with zero Rive view inflation overhead.
 *
 * Lifecycle-aware: automatically pauses/resumes with [LocalLifecycleOwner] and stops/cleans up
 * on disposal or view release.
 */
@Composable
fun RiveMechanicalView(
    @RawRes rawResId: Int? = null,
    stateMachineName: String? = null,
    artboardName: String? = null,
    animationName: String? = null,
    inputs: RiveMechanicalState = RiveMechanicalState(),
    fit: Fit = Fit.CONTAIN,
    alignment: Alignment = Alignment.CENTER,
    autoplay: Boolean = true,
    modifier: Modifier = Modifier,
    fallback: @Composable BoxScope.() -> Unit,
) {
    var loadFailed by remember(rawResId, stateMachineName, artboardName) {
        mutableStateOf(false)
    }

    val canRenderRive = rawResId != null && LifeCameraApplication.isRiveInitialized && !loadFailed

    if (!canRenderRive) {
        Box(modifier = modifier, content = fallback)
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var riveViewRef by remember { mutableStateOf<RiveAnimationView?>(null) }
    val firedTriggerCounts = remember(rawResId, stateMachineName) {
        mutableStateMapOf<String, Int>()
    }

    DisposableEffect(lifecycleOwner, riveViewRef, autoplay) {
        val observer = LifecycleEventObserver { _, event ->
            val view = riveViewRef ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (autoplay) {
                        runCatching { view.play() }
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    runCatching { view.pause() }
                }
                Lifecycle.Event.ON_DESTROY -> {
                    runCatching { view.stop() }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { riveViewRef?.stop() }
        }
    }

    val sanitizedInputs = remember(inputs) { sanitizeRiveMechanicalState(inputs) }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                val created = runCatching { RiveAnimationView(context) }.getOrNull()
                if (created == null) {
                    loadFailed = true
                    return@AndroidView android.view.View(context)
                }
                created.also { view ->
                    riveViewRef = view
                    runCatching {
                        view.setRiveResource(
                            resId = rawResId!!,
                            artboardName = artboardName,
                            animationName = animationName,
                            stateMachineName = stateMachineName,
                            autoplay = autoplay,
                            fit = fit,
                            alignment = alignment,
                        )
                    }.onFailure {
                        loadFailed = true
                    }
                }
            },
            update = { rawView ->
                val view = rawView as? RiveAnimationView ?: return@AndroidView
                riveViewRef = view
                if (loadFailed) return@AndroidView

                runCatching {
                    view.fit = fit
                    view.alignment = alignment

                    val smName = stateMachineName
                    if (!smName.isNullOrBlank()) {
                        sanitizedInputs.booleans.forEach { (name, value) ->
                            view.setBooleanState(smName, name, value)
                        }
                        sanitizedInputs.numbers.forEach { (name, value) ->
                            view.setNumberState(smName, name, value)
                        }
                        val triggersToFire = computeTriggersToFire(
                            previous = firedTriggerCounts,
                            current = sanitizedInputs.triggers,
                        )
                        triggersToFire.forEach { triggerName ->
                            view.fireState(smName, triggerName)
                            firedTriggerCounts[triggerName] = sanitizedInputs.triggers[triggerName] ?: 0
                        }
                    }
                }.onFailure {
                    loadFailed = true
                }
            },
            onRelease = { rawView ->
                val view = rawView as? RiveAnimationView ?: return@AndroidView
                runCatching { view.stop() }
                if (riveViewRef === view) {
                    riveViewRef = null
                }
            },
        )
    }
}
