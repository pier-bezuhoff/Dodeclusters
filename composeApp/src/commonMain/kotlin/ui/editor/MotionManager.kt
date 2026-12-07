package ui.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntSize
import core.geometry.Line
import core.geometry.Point
import domain.Ix
import domain.model.ConformalObjectModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlin.math.max

@Stable
class MotionManager(
    val motionFlow: MutableSharedFlow<Motion> = MutableSharedFlow(),
    private val objectModel: ConformalObjectModel,
    private val emissionScope: CoroutineScope,
    private val recordHistory: () -> Unit,
) {
    var moving: Set<Ix> by mutableStateOf(emptySet())
    // NOTE: these drift after global scaling, maybe just default to screen center?
//    val preInfinityPoints: MutableMap<Ix, Point> = mutableMapOf()

    fun new(motion: Motion) {
        when (motion) {
            is Motion.Point ->
                moving += motion.pointIndex
        }
//        if (motion is Motion.PointToInfinity) {
//            preInfinityPoints[motion.pointIndex] = motion.start
//        }
        emissionScope.launch {
            motionFlow.emit(motion)
        }
    }

    private fun updateMotionValue(
        motion: Motion,
        value: Float,
    ) {
        when (motion) {
            is Motion.FreePointToInfinity -> {
                val newPoint = motion.computeCurrentPoint(value)
                objectModel.setDisplayObjectWithConsequences(motion.pointIndex, newPoint)
                objectModel.invalidatePositions()
            }
            is Motion.PointOnALineToInfinity -> {
                val newExpr = motion.computeCurrentPointExpr(value)
                objectModel.changeExpr(motion.pointIndex, newExpr)
                objectModel.invalidatePositions()
            }
        }
    }

    private fun completeMotion(motion: Motion) {
        when (motion) {
            is Motion.FreePointToInfinity -> {
                objectModel.setDisplayObjectWithConsequences(
                    motion.pointIndex,
                    Point.CONFORMAL_INFINITY
                )
            }
            is Motion.PointOnALineToInfinity -> {
                objectModel.changeExpr(
                    motion.pointIndex,
                    motion.expr.copy(parameters =
                        motion.expr.parameters.copy(order = Line.ORDER_OF_CONFORMAL_INFINITY)
                    )
                )
            }
        }
        when (motion) {
            is Motion.Point ->
                moving -= motion.pointIndex
        }
        objectModel.invalidate()
        recordHistory()
    }

//    context(outerCoroutineScope: CoroutineScope)
    suspend fun animate(
        motionCoroutineScope: CoroutineScope,
        canvasSize: IntSize,
        motion: Motion,
    ) {
        when (motion) {
            is Motion.FreePointToInfinity -> motionCoroutineScope.launch {
                val animatable = Animatable(0f)
                animatable.animateTo(
                    targetValue = Motion.FreePointToInfinity.TARGET_VALUE_MULTIPLIER * canvasSize.maxDimension,
                    animationSpec = Motion.FreePointToInfinity.ANIMATION_SPEC,
                    block = { updateMotionValue(motion, value) }
                )
                completeMotion(motion)
            }
            is Motion.PointOnALineToInfinity -> motionCoroutineScope.launch {
                val animatable = Animatable(0f)
                animatable.animateTo(
                    targetValue = Motion.PointOnALineToInfinity.TARGET_VALUE_MULTIPLIER * canvasSize.maxDimension,
                    animationSpec = Motion.PointOnALineToInfinity.ANIMATION_SPEC,
                    block = { updateMotionValue(motion, value) }
                )
                completeMotion(motion)
            }
        }
    }
}

internal val IntSize.maxDimension: Int get() =
    max(width, height)
