package ui.editor

import androidx.compose.runtime.Immutable
import domain.model.NonEqualityCondition
import domain.model.Signature
import kotlinx.serialization.Serializable
import ui.tools.Tool
import kotlin.jvm.Transient

@Immutable
@Serializable
sealed interface Mode {
    val tool: Tool

    /** Select regions to create new [LogicalRegion]s */
    @Immutable
    @Serializable
    data object RegionFill : Mode {
        @Transient
        override val tool = Tool.RegionFill
    }
}

@Immutable
@Serializable
enum class SelectionMode(
    @Transient
    override val tool: Tool
) : Mode {
    /** Select & drag singular objects */
    Drag(Tool.Drag),
    /** Select multiple objects */
    Multiselect(Tool.Multiselect),
}

@Immutable
@Serializable
enum class ViewMode(
    @Transient
    override val tool: Tool
) : Mode {
    StereographicRotation(Tool.StereographicRotation),
}

@Immutable
@Serializable
enum class ToolMode(
    @Transient
    override val tool: Tool.MultiArg
) : Mode {
    ANGLE(Tool.ConstructAngle),
    // transformation
    CIRCLE_INVERSION(Tool.CircleInversion),
    CIRCLE_OR_POINT_INTERPOLATION(Tool.CircleOrPointInterpolation),
    ROTATION(Tool.Rotation),
    BI_INVERSION(Tool.BiInversion),
    LOXODROMIC_MOTION(Tool.LoxodromicMotion),
    CIRCLE_EXTRAPOLATION(Tool.CircleExtrapolation),
    // construction
    CIRCLE_BY_CENTER_AND_RADIUS(Tool.ConstructCircleByCenterAndRadius),
    CIRCLE_BY_3_POINTS(Tool.ConstructCircleBy3Points),
    LINE_BY_2_POINTS(Tool.ConstructLineBy2Points),
    POINT(Tool.AddPoint),
    CIRCLE_BY_PENCIL_AND_POINT(Tool.ConstructCircleByPencilAndPoint),
    POLARITY_BY_CIRCLE_AND_LINE_OR_POINT(Tool.ConstructPolarityByCircleAndLineOrPoint),
    ARC_PATH(Tool.ConstructArcPath),
    ;

    val signature: Signature = tool.signature
    val nonEqualityConditions: List<NonEqualityCondition> = tool.nonEqualityConditions

    companion object {
        fun correspondingTo(tool: Tool.MultiArg): ToolMode =
            when (tool) {
                Tool.ConstructAngle -> ANGLE
                // transformation
                Tool.CircleInversion -> CIRCLE_INVERSION
                Tool.CircleOrPointInterpolation -> CIRCLE_OR_POINT_INTERPOLATION
                Tool.Rotation -> ROTATION
                Tool.BiInversion -> BI_INVERSION
                Tool.LoxodromicMotion -> LOXODROMIC_MOTION
                Tool.CircleExtrapolation -> CIRCLE_EXTRAPOLATION
                // construction
                Tool.ConstructCircleByCenterAndRadius -> CIRCLE_BY_CENTER_AND_RADIUS
                Tool.ConstructCircleBy3Points -> CIRCLE_BY_3_POINTS
                Tool.ConstructLineBy2Points -> LINE_BY_2_POINTS
                Tool.AddPoint -> POINT
                Tool.ConstructCircleByPencilAndPoint -> CIRCLE_BY_PENCIL_AND_POINT
                Tool.ConstructPolarityByCircleAndLineOrPoint -> POLARITY_BY_CIRCLE_AND_LINE_OR_POINT
                Tool.ConstructArcPath -> ARC_PATH
            }
    }
}

