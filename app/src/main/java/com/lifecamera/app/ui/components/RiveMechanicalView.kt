package com.lifecamera.app.ui.components

import android.content.Context
import androidx.annotation.RawRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier

/**
 * 轻量化拟合模式枚举，保持与既往 [RiveMechanicalView] 对外调用签名 100% 兼容，
 * 无需引入原生 Rive 运行时依赖。
 */
enum class RiveMechanicalFit {
    CONTAIN,
    COVER,
    FILL,
    FIT_WIDTH,
    FIT_HEIGHT,
    NONE,
    SCALE_DOWN,
}

/**
 * 轻量化对齐模式枚举，保持与既往 [RiveMechanicalView] 对外调用签名 100% 兼容，
 * 无需引入原生 Rive 运行时依赖。
 */
enum class RiveMechanicalAlignment {
    TOP_LEFT,
    TOP_CENTER,
    TOP_RIGHT,
    CENTER_LEFT,
    CENTER,
    CENTER_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_CENTER,
    BOTTOM_RIGHT,
}

/**
 * Declarative state-machine input payload for [RiveMechanicalView].
 *
 * - [booleans]: Boolean state-machine inputs keyed by input name.
 * - [numbers]: Numeric state-machine inputs keyed by input name.
 * - [triggers]: Monotonically increasing trigger counters keyed by trigger name.
 */
@Immutable
data class RiveMechanicalState(
    val booleans: Map<String, Boolean> = emptyMap(),
    val numbers: Map<String, Float> = emptyMap(),
    val triggers: Map<String, Int> = emptyMap(),
)

/**
 * Computes which trigger names should fire given previous and next trigger counters.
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
 * 清洗状态机输入：过滤空白键名，并将 `NaN`/`Infinity` 数值安全归零。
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
 * Resolves an optional `res/raw/<rawName>` resource ID at runtime without requiring
 * a compile-time `R.raw.*` reference.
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
 * Lightweight Jetpack Compose container preserving the [RiveMechanicalView] API contract
 * for mechanical micro-interactions (shutter iris, brass stamp, relic box latch, etc.).
 *
 * Since the app bundles zero `.riv` state-machine assets, this component directly renders
 * [fallback] (AGSL / Canvas physical rendering) with zero native Rive runtime or AndroidView overhead.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun RiveMechanicalView(
    @RawRes rawResId: Int? = null,
    stateMachineName: String? = null,
    artboardName: String? = null,
    animationName: String? = null,
    inputs: RiveMechanicalState = RiveMechanicalState(),
    fit: RiveMechanicalFit = RiveMechanicalFit.CONTAIN,
    alignment: RiveMechanicalAlignment = RiveMechanicalAlignment.CENTER,
    autoplay: Boolean = true,
    modifier: Modifier = Modifier,
    fallback: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier, content = fallback)
}
