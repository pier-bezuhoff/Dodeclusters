package ui.editor

import androidx.compose.animation.core.EaseInExpo
import androidx.compose.animation.core.EaseOutExpo
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isFinite
import core.geometry.Line
import core.geometry.Point
import domain.Ix
import domain.expressions.Expr

// ppl said 2s was too fast
private const val INFINITY_MOTION_DURATION = 5_000 // in milliseconds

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
    sealed interface PointFromInfinity : Motion.Point

    @Immutable
    sealed interface FreePoint : Motion.Point {
        fun computeCurrentPoint(value: Float): core.geometry.Point

        @Immutable
        data class ToInfinity(
            override val pointIndex: Ix,
            override val start: core.geometry.Point,
            val direction: Offset = Offset(1f, 0f),
        ) : FreePoint, PointToInfinity {
            private val startX: Double = start.x
            private val startY: Double = start.y
            private val dx = direction.x
            private val dy = direction.y
            val end = core.geometry.Point.CONFORMAL_INFINITY

            init {
                require(direction.isFinite && direction.getDistanceSquared() != 0f) {
                    "Invalid direction $direction"
                }
            }

            override fun computeCurrentPoint(value: Float): core.geometry.Point =
                Point(
                    startX + value*dx,
                    startY + value*dy,
                )

            companion object {
                // for non-exp easing choose ~3f
                const val TARGET_VALUE_MULTIPLIER = 50f
                val ANIMATION_SPEC = tween<Float>(
                    durationMillis = INFINITY_MOTION_DURATION,
                    easing = EaseInExpo
                )
                // easings: https://developer.android.com/reference/kotlin/androidx/compose/animation/core/package-summary#Ease()
            }
        }

        @Immutable
        data class FromInfinity(
            override val pointIndex: Ix,
            val end: core.geometry.Point,
            val direction: Offset = Offset(1f, 0f),
        ) : FreePoint, PointFromInfinity {
            private val endX: Double = end.x
            private val endY: Double = end.y
            private val dx = direction.x
            private val dy = direction.y

            init {
                require(direction.isFinite && direction.getDistanceSquared() != 0f) {
                    "Invalid direction $direction"
                }
            }

            override fun computeCurrentPoint(value: Float): core.geometry.Point =
                Point(
                    endX + value*dx,
                    endY + value*dy,
                )

            companion object {
                const val TARGET_VALUE_MULTIPLIER = 50f
                // from 1 to 0
                val ANIMATION_SPEC = tween<Float>(
                    durationMillis = INFINITY_MOTION_DURATION,
                    easing = EaseOutExpo
                )
            }
        }
    }

    @Immutable
    sealed interface BoundedPoint : Motion.Point {
        // on line/circle/arc-path
//        data class Cyclic(
//            override val pointIndex: Ix,
//            val velocity: Float,
//        ) : BoundedPoint
    }

    @Immutable
    sealed interface PointOnALine : BoundedPoint {

        fun computeCurrentPointOrder(value: Float): Double

        fun computeCurrentPointExpr(value: Float): Expr.Incidence

        @Immutable
        data class ToInfinity(
            override val pointIndex: Ix,
            override val start: core.geometry.Point,
            val expr: Expr.Incidence,
            val positiveDirection: Boolean = true,
        ) : PointOnALine, PointToInfinity {
            private val order0: Double = expr.parameters.order
            private val dOrder: Double =
                if (positiveDirection) +1.0 else -1.0
            val targetExpr = expr.copy(parameters =
                expr.parameters.copy(order = Line.ORDER_OF_CONFORMAL_INFINITY)
            )

            override fun computeCurrentPointOrder(value: Float): Double =
                order0 + value * dOrder

            override fun computeCurrentPointExpr(value: Float): Expr.Incidence =
                expr.copy(parameters =
                    expr.parameters.copy(
                        order = computeCurrentPointOrder(value)
                    )
                )

            companion object {
                const val TARGET_VALUE_MULTIPLIER = 0.01f
                val ANIMATION_SPEC = tween<Float>(
                    durationMillis = INFINITY_MOTION_DURATION,
                    easing = EaseInExpo
                )
            }
        }

        @Immutable
        data class FromInfinity(
            override val pointIndex: Ix,
            val targetExpr: Expr.Incidence,
            val positiveDirection: Boolean = true,
        ) : PointOnALine, PointFromInfinity {
            private val order0: Double = targetExpr.parameters.order
            private val dOrder: Double =
                if (positiveDirection) +1.0 else -1.0

            override fun computeCurrentPointOrder(value: Float): Double =
                order0 + value * dOrder

            override fun computeCurrentPointExpr(value: Float): Expr.Incidence =
                targetExpr.copy(parameters =
                    targetExpr.parameters.copy(
                        order = computeCurrentPointOrder(value)
                    )
                )

            companion object {
                const val TARGET_VALUE_MULTIPLIER = 0.01f
                val ANIMATION_SPEC = tween<Float>(
                    durationMillis = INFINITY_MOTION_DURATION,
                    easing = EaseOutExpo
                )
            }
        }
    }
}
