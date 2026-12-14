package ui.editor

import androidx.compose.runtime.Immutable
import domain.ColorAsCss
import domain.Ix
import kotlinx.serialization.Serializable

@Immutable
@Serializable
sealed interface Measurer {
    @Immutable
    @Serializable
    sealed interface Angle : Measurer {
        @Serializable
        enum class LineStyle {
            SINGLE, DOUBLE, TRIPLE,
            SINGLE_WAVY, DOUBLE_WAVY
        }
        @Immutable
        @Serializable
        data class Style(
            val color: ColorAsCss,
            val label: String = "",
            val showLabel: Boolean = false,
            val showValue: Boolean = true,
        )
        val style: Style

        // add context action: cycle thru 4 adj angles
        // possibly imaginary
        @Immutable
        @Serializable
        data class By2Circles(
            val circle1: Ix,
            val circle2: Ix,
            // flags for 4 sectants
            val reverseCircle1: Boolean,
            val reverseCircle2: Boolean,
            override val style: Style,
        ) : Angle
    }
}