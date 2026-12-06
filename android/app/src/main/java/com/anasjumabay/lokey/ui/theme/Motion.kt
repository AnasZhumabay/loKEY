package com.anasjumabay.lokey.ui.theme

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.math.PI

/** iOS spring(response, damping) -> Compose spring(dampingRatio, stiffness = (2π/response)²). */
object LkMotion {
    private fun stiffness(response: Float) = ((2 * PI / response) * (2 * PI / response)).toFloat()

    /** spring(response 0.42, damping 0.78) */
    fun <T> spring(): SpringSpec<T> = SpringSpec(dampingRatio = 0.78f, stiffness = stiffness(0.42f))
    /** spring(response 0.30, damping 0.82) */
    fun <T> snappy(): SpringSpec<T> = SpringSpec(dampingRatio = 0.82f, stiffness = stiffness(0.30f))
    /** easeOut 0.45 s */
    fun <T> soft(): FiniteAnimationSpec<T> = tween(450, easing = EaseOut)
    /** Нажатие: spring(0.25, 0.65) */
    fun <T> press(): SpringSpec<T> = SpringSpec(dampingRatio = 0.65f, stiffness = stiffness(0.25f))
    fun <T> bouncy(response: Float = 0.32f, damping: Float = 0.68f): SpringSpec<T> =
        SpringSpec(dampingRatio = damping, stiffness = stiffness(response))
    val EaseOut: Easing = androidx.compose.animation.core.CubicBezierEasing(0f, 0f, 0.58f, 1f)
}

/** true -> декоративные анимации отключены. */
val LocalReduceMotion = staticCompositionLocalOf { false }
