package ui.editor

import androidx.compose.animation.core.EaseInExpo
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isFinite
import androidx.compose.ui.unit.IntSize
import core.geometry.Point
import domain.Ix
import kotlin.math.max

/** Continuous change of object(s) */
@Immutable
sealed interface Motion {

    @Immutable
    sealed interface PointMotion : Motion {
        val index: Ix
        fun computeCurrentPoint(value: Float): Point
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

        override fun computeCurrentPoint(value: Float): Point =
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

            fun computeTargetValue(canvasSize: IntSize): Float {
                val maxSize = max(canvasSize.width, canvasSize.height)
                return maxSize * TARGET_VALUE_MULTIPLIER
            }
        }
    }

    @Immutable
    data class PointOnALineToInfinity(
        override val index: Ix,
    ) : PointMotion {

        override fun computeCurrentPoint(value: Float): Point {
            TODO()
        }

    }
}