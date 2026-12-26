package ui.colorpicker.harmony

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import ui.colorpicker.HsvColor

@Composable
internal fun BrightnessBar(
    modifier: Modifier = Modifier,
    onValueChange: (Float) -> Unit,
    currentColor: HsvColor
) {
    Slider(
        modifier = modifier,
        value = currentColor.value,
        onValueChange = {
            onValueChange(it)
        },
        colors = SliderDefaults.colors(
            activeTrackColor = MaterialTheme.colorScheme.primary,
            thumbColor = MaterialTheme.colorScheme.primary
        )
    )
//    val brightnessState = rememberSliderState(
//        value = currentColor.value,
//    )
//    Slider(brightnessState,
//        modifier = modifier,
//        onValueChange = {
//            brightnessState.value = it
//            onValueChange(it)
//        },
//        colors = SliderDefaults.colors(
//            activeTrackColor = MaterialTheme.colorScheme.primary,
//            thumbColor = MaterialTheme.colorScheme.primary
//        )
//    )
//    LaunchedEffect(currentColor.value) {
//        if (!brightnessState.isDragging && brightnessState.value != currentColor.value)
//        brightnessState.value = currentColor.value
//    }
}
