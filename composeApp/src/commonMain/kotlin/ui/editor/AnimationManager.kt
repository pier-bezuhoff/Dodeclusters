package ui.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

@Stable
class AnimationManager(
    private val emissionScope: CoroutineScope,
) {
    val animationFlow: SharedFlow<ObjectAnimation>
        field = MutableSharedFlow()

    // MAYBE: use context(viewModel: ViewModel) to access viewModelScope instead
    fun new(animation: ObjectAnimation) {
        emissionScope.launch {
            animationFlow.emit(animation)
        }
    }

    context(outerCoroutineScope: CoroutineScope)
    suspend fun animate(
        animations: SnapshotStateMap<ObjectAnimation.ColoredContour, Animatable<Float, AnimationVector1D>>,
        animation: ObjectAnimation,
    ) {
        when (animation) {
            // parallel multiplexer structure
            is ObjectAnimation.ColoredContour -> outerCoroutineScope.launch {
//                println("ani $animation started")
                animations[animation]?.stop()
                val animatable = Animatable(0f)
                animations[animation] = animatable
                animatable.animateTo(
                    targetValue = animation.maxAlpha,
                    tween(animation.alpha01Duration, easing = LinearEasing)
                )
                animatable.animateTo(
                    targetValue = 0f,
                    tween(animation.alpha10Duration, easing = FastOutLinearInEasing),
                )
                animations.remove(animation)
//                println("ani $animation finished")
            }
        }
    }
}