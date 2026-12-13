package ui.editor

import androidx.compose.runtime.Immutable
import domain.ColorAsCss
import domain.Ix
import kotlinx.serialization.Serializable

@Immutable
sealed interface MeasureObject {
    @Immutable
    @Serializable
    sealed interface Angle : MeasureObject {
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

        @Immutable
        @Serializable
        data class By3Points(
            val start: Ix,
            val pivot: Ix,
            val end: Ix,
            override val style: Style,
        ) : Angle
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