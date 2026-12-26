package ui.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntSize
import core.geometry.Point
import domain.Ix
import domain.model.ConformalObjectModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlin.math.max

@Stable
class MotionManager(
    private val objectModel: ConformalObjectModel,
    private val emissionScope: CoroutineScope,
    private val recordHistory: () -> Unit,
) {
    val motionFlow: SharedFlow<Motion>
        field = MutableSharedFlow()
    /** set of objects in motion, most of actions shouldn't apply to
     * them, ESPECIALLY deletion */
    var moving: Set<Ix> by mutableStateOf(emptySet())
    // NOTE: these drift after global scaling, maybe just default to screen center?
    var preInfinityPoint: Point? = null

    fun new(motion: Motion) {
        when (motion) {
            is Motion.Point ->
                moving += motion.pointIndex
        }
        when (motion) {
            is Motion.PointToInfinity -> {
                preInfinityPoint = motion.start
            }
            is Motion.PointFromInfinity -> {
                preInfinityPoint = null
            }
        }
        emissionScope.launch {
            motionFlow.emit(motion)
        }
    }

    private fun updateMotionValue(
        motion: Motion,
        value: Float,
    ) {
        when (motion) {
            is Motion.FreePoint.ToInfinity, is Motion.FreePoint.FromInfinity -> {
                val newPoint = motion.computeCurrentPoint(value)
                objectModel.setDisplayObjectWithConsequences(motion.pointIndex, newPoint)
                objectModel.invalidatePositions()
            }
            is Motion.PointOnALine.ToInfinity, is Motion.PointOnALine.FromInfinity -> {
                val newExpr = motion.computeCurrentPointExpr(value)
                objectModel.changeExpr(motion.pointIndex, newExpr)
                objectModel.invalidatePositions()
            }
        }
    }

    private fun completeMotion(motion: Motion) {
        when (motion) {
            is Motion.FreePoint.ToInfinity -> {
                objectModel.setDisplayObjectWithConsequences(motion.pointIndex, motion.end)
            }
            is Motion.FreePoint.FromInfinity -> {
                objectModel.setDisplayObjectWithConsequences(motion.pointIndex, motion.end)
            }
            is Motion.PointOnALine.ToInfinity -> {
                objectModel.changeExpr(motion.pointIndex, motion.targetExpr)
            }
            is Motion.PointOnALine.FromInfinity -> {
                objectModel.changeExpr(motion.pointIndex, motion.targetExpr)
            }
        }
        @Suppress("USELESS_IS_CHECK")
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
            is Motion.FreePoint.ToInfinity -> motionCoroutineScope.launch {
                val animatable = Animatable(0f)
                animatable.animateTo(
                    targetValue = Motion.FreePoint.ToInfinity.TARGET_VALUE_MULTIPLIER * canvasSize.maxDimension,
                    animationSpec = Motion.FreePoint.ToInfinity.ANIMATION_SPEC,
                    block = { updateMotionValue(motion, value) }
                )
                completeMotion(motion)
            }
            is Motion.FreePoint.FromInfinity -> motionCoroutineScope.launch {
                val animatable = Animatable(
                    Motion.FreePoint.FromInfinity.TARGET_VALUE_MULTIPLIER * canvasSize.maxDimension
                )
                animatable.animateTo(
                    targetValue = 0f,
                    animationSpec = Motion.FreePoint.FromInfinity.ANIMATION_SPEC,
                    block = { updateMotionValue(motion, value) }
                )
                completeMotion(motion)
            }
            is Motion.PointOnALine.ToInfinity -> motionCoroutineScope.launch {
                val animatable = Animatable(0f)
                animatable.animateTo(
                    targetValue = Motion.PointOnALine.ToInfinity.TARGET_VALUE_MULTIPLIER * canvasSize.maxDimension,
                    animationSpec = Motion.PointOnALine.ToInfinity.ANIMATION_SPEC,
                    block = { updateMotionValue(motion, value) }
                )
                completeMotion(motion)
            }
            is Motion.PointOnALine.FromInfinity -> motionCoroutineScope.launch {
                val animatable = Animatable(
                    Motion.PointOnALine.FromInfinity.TARGET_VALUE_MULTIPLIER * canvasSize.maxDimension
                )
                animatable.animateTo(
                    targetValue = 0f,
                    animationSpec = Motion.PointOnALine.FromInfinity.ANIMATION_SPEC,
                    block = { updateMotionValue(motion, value) }
                )
                completeMotion(motion)
            }
        }
    }
}

internal val IntSize.maxDimension: Int get() =
    max(width, height)
