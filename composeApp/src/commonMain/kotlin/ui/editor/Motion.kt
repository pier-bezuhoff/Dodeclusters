package ui.editor

import androidx.compose.animation.core.EaseInExpo
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isFinite
import androidx.compose.ui.unit.IntSize
import core.geometry.Line
import core.geometry.Point
import domain.Ix
import domain.expressions.Expr
import domain.model.ConformalObjectModel
import kotlin.math.max

/** Continuous change of object(s) */
@Immutable
sealed interface Motion {

    @Immutable
    sealed interface PointMotion : Motion {
        val index: Ix

        fun updateObjectModel(objectModel: ConformalObjectModel, value: Float)
        fun updateObjectModelFinal(objectModel: ConformalObjectModel)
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

        override fun updateObjectModel(objectModel: ConformalObjectModel, value: Float) {
            val newPoint = computeCurrentPoint(value)
            objectModel.setDisplayObjectWithConsequences(index, newPoint)
            objectModel.invalidatePositions()
        }

        override fun updateObjectModelFinal(objectModel: ConformalObjectModel) {
            objectModel.setDisplayObjectWithConsequences(
                index,
                Point.CONFORMAL_INFINITY
            )
            objectModel.invalidate()
        }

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
        override val index: Ix,
        val expr: Expr.Incidence,
        val positiveDirection: Boolean = true,
    ) : PointMotion {
        private val order0: Double = expr.parameters.order
        private val dOrder: Double =
            if (positiveDirection) +1.0 else -1.0

        fun computeCurrentPointOrder(value: Float): Double =
            order0 + value * dOrder

        fun computeCurrentPointExpression(value: Float): Expr.Incidence =
            expr.copy(parameters =
                expr.parameters.copy(
                    order = computeCurrentPointOrder(value)
                )
            )

        override fun updateObjectModel(objectModel: ConformalObjectModel, value: Float) {
            objectModel.changeExpr(
                index,
                computeCurrentPointExpression(value)
            )
            objectModel.invalidatePositions()
        }

        override fun updateObjectModelFinal(objectModel: ConformalObjectModel) {
            objectModel.changeExpr(
                index,
                expr.copy(parameters =
                    expr.parameters.copy(order = Line.ORDER_OF_CONFORMAL_INFINITY)
                )
            )
            objectModel.invalidate()
        }

        companion object {
            const val TARGET_VALUE_MULTIPLIER = 50f
            val ANIMATION_SPEC = tween<Float>(
                durationMillis = 2_000,
                easing = EaseInExpo
            )
        }
    }
}

val IntSize.maxDimension: Int get() =
    max(width, height)
