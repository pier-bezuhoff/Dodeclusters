package ui.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.ui.unit.IntSize
import domain.model.ConformalObjectModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

class MotionManager(
    val motions: MutableSharedFlow<Motion> = MutableSharedFlow(),
    private val objectModel: ConformalObjectModel,
    private val emissionScope: CoroutineScope,
    private val recordHistory: () -> Unit,
) {
    fun new(motion: Motion) {
        emissionScope.launch {
            motions.emit(motion)
        }
    }

    context(outerCoroutineScope: CoroutineScope)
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
                    block = { motion.updateObjectModel(objectModel, value) }
                )
                motion.updateObjectModelFinal(objectModel)
                recordHistory()
            }
            is Motion.PointOnALineToInfinity -> motionCoroutineScope.launch {
                val animatable = Animatable(0f)
                animatable.animateTo(
                    targetValue = Motion.PointOnALineToInfinity.TARGET_VALUE_MULTIPLIER * canvasSize.maxDimension,
                    animationSpec = Motion.PointOnALineToInfinity.ANIMATION_SPEC,
                    block = { motion.updateObjectModel(objectModel, value) }
                )
                motion.updateObjectModelFinal(objectModel)
                recordHistory()
            }
        }
    }
}