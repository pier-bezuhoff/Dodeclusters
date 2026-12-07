package ui.editor

import androidx.compose.animation.core.EaseInExpo
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isFinite
import core.geometry.Point
import domain.Ix
import domain.expressions.Expr

/** Continuous change of object(s) */
@Immutable
sealed interface Motion {

    @Immutable
    sealed interface Point : Motion {
        val pointIndex: Ix
    }

    @Immutable
    sealed interface PointToInfinity : Motion.Point {
        val start: core.geometry.Point
    }

    @Immutable
    data class FreePointToInfinity(
        override val pointIndex: Ix,
        override val start: core.geometry.Point,
        val direction: Offset = Offset(1f, 0f),
    ) : PointToInfinity {
        private val startX: Double = start.x
        private val startY: Double = start.y
        private val dx = direction.x
        private val dy = direction.y

        init {
            require(direction.isFinite && direction.getDistanceSquared() != 0f) {
                "Invalid direction $direction"
            }
        }

        fun computeCurrentPoint(value: Float): core.geometry.Point =
            Point(
                startX + value*dx,
                startY + value*dy,
            )

        companion object {
            // for non-exp easing choose ~3f
            const val TARGET_VALUE_MULTIPLIER = 50f
            val ANIMATION_SPEC = tween<Float>(
                durationMillis = 2_000,
                easing = EaseInExpo
            )
        }
    }

    @Immutable
    data class PointOnALineToInfinity(
        override val pointIndex: Ix,
        override val start: core.geometry.Point,
        val expr: Expr.Incidence,
        val positiveDirection: Boolean = true,
    ) : PointToInfinity {
        private val order0: Double = expr.parameters.order
        private val dOrder: Double =
            if (positiveDirection) +1.0 else -1.0

        fun computeCurrentPointOrder(value: Float): Double =
            order0 + value * dOrder

        fun computeCurrentPointExpr(value: Float): Expr.Incidence =
            expr.copy(parameters =
                expr.parameters.copy(
                    order = computeCurrentPointOrder(value)
                )
            )

        companion object {
            const val TARGET_VALUE_MULTIPLIER = 0.01f
            val ANIMATION_SPEC = tween<Float>(
                durationMillis = 2_000,
                easing = EaseInExpo
            )
        }
    }

    // TODO: move from infinity
}
