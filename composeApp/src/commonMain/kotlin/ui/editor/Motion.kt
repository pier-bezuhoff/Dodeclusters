package ui.editor

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import core.geometry.Point
import domain.Ix
import kotlin.math.cos
import kotlin.math.sin

/** Continuous change of object(s) */
@Immutable
sealed interface Motion {

    data class FreePointToInfinity(
        val index: Ix,
        val start: Point,
        val angle: Double = 0.0,
    ) : Motion {
        private val dx = cos(angle)
        private val dy = sin(angle)

        fun getCurrentPoint(value: Float): Point {
            return Point(
                start.x + value*dx,
                start.y + value*dy,
            )
        }

        companion object {
            const val TARGET_VALUE = 10_000f
            val ANIMATION_SPEC = tween<Float>(
                durationMillis = 1_000,
                easing = FastOutLinearInEasing,
                // alt: EaseInQuad, EaseInCubic, EaseInExpo
            )
        }
    }
    // TODO: line-bound point-to-inf
}