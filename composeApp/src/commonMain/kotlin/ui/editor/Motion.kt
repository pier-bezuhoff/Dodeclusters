package ui.editor

import androidx.compose.animation.core.EaseInExpo
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isFinite
import androidx.compose.ui.unit.IntSize
import core.geometry.Point
import domain.Ix
import domain.expressions.Expr
import kotlin.math.max

/** Continuous change of object(s) */
@Immutable
sealed interface Motion {

    @Immutable
    sealed interface PointMotion : Motion {
        val index: Ix
    }

    @Immutable
    data class FreePointToInfinity(
        override val index: Ix,
        val start: Point,
        val direction: Offset = Offset(1f, 0f),
    ) : PointMotion {
        private val startX: Double = start.x
        private val startY: Double = start.y
        private val dx = direction.x
        private val dy = direction.y

        init {
            require(direction.isFinite && direction.getDistanceSquared() != 0f) {
                "Invalid direction $direction"
            }
        }

        fun computeCurrentPoint(value: Float): Point =
            Point(
                startX + value*dx,
                startY + value*dy,
            )

        companion object {
            // for non-exp easing choose ~3f
            val TARGET_VALUE_MULTIPLIER = 50f
            val ANIMATION_SPEC = tween<Float>(
                durationMillis = 2_000,
                easing = EaseInExpo
            )
        }
    }

    @Immutable
    data class PointOnALineToInfinity(
        override val index: Ix,
        val expr: Expr.Incidence,
        val positiveDirection: Boolean = true,
    ) : PointMotion {

        fun computeCurrentPointOrder(value: Float): Double {
            return if (positiveDirection)
                value.toDouble()
            else -value.toDouble()
        }

        companion object {
            val TARGET_VALUE_MULTIPLIER = 50f
            val ANIMATION_SPEC = tween<Float>(
                durationMillis = 2_000,
                easing = EaseInExpo
            )
        }
    }
}

val IntSize.maxDimension: Int get() =
    max(width, height)
