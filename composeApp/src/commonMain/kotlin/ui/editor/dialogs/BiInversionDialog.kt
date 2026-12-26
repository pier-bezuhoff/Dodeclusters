package ui.editor.dialogs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import core.geometry.conformal.CirclePencilType
import core.geometry.GCircle
import core.geometry.conformal.GeneralizedCircle
import dodeclusters.composeapp.generated.resources.Res
import dodeclusters.composeapp.generated.resources.angle_in_degrees_placeholder
import dodeclusters.composeapp.generated.resources.bi_inversion_angle_prompt
import dodeclusters.composeapp.generated.resources.bi_inversion_speed_prompt
import dodeclusters.composeapp.generated.resources.bi_inversion_title
import dodeclusters.composeapp.generated.resources.degrees_suffix
import dodeclusters.composeapp.generated.resources.n_steps_placeholder
import dodeclusters.composeapp.generated.resources.n_steps_prompt
import domain.collectLatestWithLifecycle
import domain.degrees
import domain.expressions.BiInversionParameters
import domain.radians
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import ui.CancelOkRow
import ui.DialogTitle
import ui.FloatTextField
import ui.IntTextField
import ui.PreTextFieldLabel
import ui.getValue
import ui.setValue
import kotlin.math.roundToInt

@Immutable
@Serializable
data class DefaultBiInversionParameters(
    val speed: Double = 1.0,
    val nSteps: Int = 5,
    val reverseSecondEngine: Boolean = false,
    val minSpeed: Float = 0f,
    val maxSpeed: Float = 10f,
    val minAngle: Float = 0f,
    val maxAngle: Float = 360f,
    val minNSteps: Int = 1,
    val maxNSteps: Int = 50,
) {
    @Transient
    val speedRange = minSpeed .. maxSpeed
    @Transient
    val stepsRange = minNSteps.toFloat() .. maxNSteps.toFloat()
    @Transient
    val angleRange = minAngle .. maxAngle
    @Transient
    val params = BiInversionParameters(
        speed = speed,
        nSteps = nSteps,
        reverseSecondEngine = reverseSecondEngine
    )

    constructor(parameters: BiInversionParameters) : this(
        speed = parameters.speed,
        nSteps = parameters.nSteps,
        reverseSecondEngine = parameters.reverseSecondEngine
    )
}

@Composable
fun BiInversionDialog(
    engine1: GCircle,
    engine2: GCircle,
    onConfirm: (BiInversionParameters) -> Unit,
    onCancel: () -> Unit,
    defaults: DefaultBiInversionParameters = DefaultBiInversionParameters(),
    dialogActions: SharedFlow<DialogAction>? = null,
) {
    val engine1GC = GeneralizedCircle.fromGCircle(engine1)
    val engine2GC0 = GeneralizedCircle.fromGCircle(engine2)
    val reverseSecondEngine = engine1GC.scalarProduct(engine2GC0) < 0
    val engine2GC = if (reverseSecondEngine) -engine2GC0 else engine2GC0
    val pencil = engine1GC.calculatePencilType(engine2GC)
    val inversiveAngle = 2.0*engine1GC.inversiveAngle(engine2GC) // angle or log-dilation
    val showAngleSlider = pencil == CirclePencilType.ELLIPTIC
    val nStepsState = rememberSliderState(
        value = defaults.nSteps.toFloat(),
        steps = defaults.maxNSteps - defaults.minNSteps - 1, // only counts intermediates
        trackRange = defaults.stepsRange,
    )
    var nSteps by nStepsState
    val speedState = rememberSliderState(
        value = defaults.speed.toFloat(),
        trackRange = defaults.speedRange,
    )
    var speed by speedState
    // NOTE: dAngleState.value must be recalced on each speed change
    val dAngleState = rememberSliderState(
        value = (speed * inversiveAngle).degrees,
        trackRange = defaults.angleRange,
    )
    val dAngle by dAngleState

    fun buildParameters(): BiInversionParameters =
        BiInversionParameters(speed.toDouble(), nSteps.toInt(), reverseSecondEngine)

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = true)
    ) {
        Surface(
            modifier = Modifier.padding(horizontal = 16.dp),
            shape = MaterialTheme.shapes.extraLarge,
        ) {
            Column(
                Modifier
                    .padding(horizontal = 8.dp)
                    .verticalScroll(rememberScrollState())
                ,
                horizontalAlignment = Alignment.Start
            ) {
                DialogTitle(Res.string.bi_inversion_title)
                Row {
                    PreTextFieldLabel(Res.string.bi_inversion_speed_prompt)
                    FloatTextField(
                        value = speed,
                        onValueChange = {
                            speed = it
                            dAngleState.value = (speed * inversiveAngle).degrees
                        },
                        nFractionalDigits = 4,
                    )
                }
                Slider(speedState,
                    onValueChange = {
                        speed = it
                        dAngleState.value = (speed * inversiveAngle).degrees
                    },
                    modifier = Modifier,
                )
                if (showAngleSlider) {
                    Row {
                        PreTextFieldLabel(Res.string.bi_inversion_angle_prompt)
                        FloatTextField(
                            value = dAngle,
                            onValueChange = {
                                speed = (it.radians / inversiveAngle).toFloat()
                                dAngleState.value = (speed * inversiveAngle).degrees
                            },
                            placeholderStringResource = Res.string.angle_in_degrees_placeholder,
                            suffixStringResource = Res.string.degrees_suffix,
                            nFractionalDigits = 2,
                        )
                    }
                    Slider(dAngleState,
                        onValueChange = {
                            dAngleState.value = it
                            speed = (it.radians / inversiveAngle).toFloat()
                        },
                    )
                }
                Row {
                    PreTextFieldLabel(Res.string.n_steps_prompt)
                    IntTextField(
                        value = nSteps.roundToInt(),
                        onValueChange = { nSteps = it.toFloat() },
                        placeholderStringResource = Res.string.n_steps_placeholder,
                    )
                }
                Slider(nStepsState,
                    onValueChange = { nStepsState.value = it },
                )
                CancelOkRow(
                    onCancel = onCancel,
                    onOk = { onConfirm(buildParameters()) },
                )
            }
        }
    }
    dialogActions.collectLatestWithLifecycle { dialogAction ->
        when (dialogAction) {
            DialogAction.DISMISS -> onCancel()
            DialogAction.CONFIRM -> onConfirm(buildParameters())
        }
    }
}
