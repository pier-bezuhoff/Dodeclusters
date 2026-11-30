package ui.editor

import MIN_CIRCLE_TO_CUBIC_APPROXIMATION_RADIUS
import MIN_CIRCLE_TO_LINE_APPROXIMATION_RADIUS
import Platform
import androidx.annotation.FloatRange
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StampedPathEffectStyle
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import core.geometry.Circle
import core.geometry.CircleOrLine
import core.geometry.CircleOrLineOrPoint
import core.geometry.CircleOrPoint
import core.geometry.ConcreteArcPath
import core.geometry.EPSILON
import core.geometry.GCircle
import core.geometry.ImaginaryCircle
import core.geometry.Line
import core.geometry.Point
import core.geometry.RectangleCollider
import core.geometry.fromCorners
import dodeclusters.composeapp.generated.resources.Res
import dodeclusters.composeapp.generated.resources.rotate_counterclockwise
import dodeclusters.composeapp.generated.resources.zoom_in
import domain.Ix
import domain.PathCache
import domain.angleDeg
import domain.collectLatestWithLifecycle
import domain.expressions.Parameters
import domain.expressions.computeCircleBy3Points
import domain.expressions.computeCircleByPencilAndPoint
import domain.expressions.computeConcentricCircle
import domain.expressions.computeLineBy2Points
import domain.hug
import domain.model.AlignmentLine
import domain.model.Arg
import domain.model.ChessboardPattern
import domain.model.ConformalObjectModel
import domain.model.LogicalRegion
import domain.model.PartialArcPath
import domain.model.PartialArgList
import domain.model.Selection
import domain.model.Styling
import domain.rotatedBy
import domain.rotatedByAround
import domain.settings.Settings
import getPlatform
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import ui.circle2cubicPath
import ui.editor.dialogs.DefaultBiInversionParameters
import ui.editor.dialogs.DefaultInterpolationParameters
import ui.editor.dialogs.DefaultLoxodromicMotionParameters
import ui.editor.dialogs.DefaultRotationParameters
import ui.halfPlanePath
import ui.reactiveCanvas
import ui.region2pathWithCache
import ui.theme.CustomStyles
import ui.theme.customColors
import ui.toPath
import ui.tools.Tool
import kotlin.math.max
import kotlin.math.min

// NOTE: changes to this canvas should be reflected on ScreenshotableCanvas for proper screenshots
//  and for domain.io.Svg
@Suppress("ParamsComparedByRef")
@Composable
fun BoxScope.EditorCanvas(
    viewModel: EditorViewModel,
    objectModel: ConformalObjectModel = viewModel.objectModel,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val customStyles = remember(density) { CustomStyles.fromDensity(density) }
    val strokeWidth = customStyles.strokeWidth
    val pathStroke = customStyles.pathStroke
    val thiccPathStroke = customStyles.thiccPathStroke
    val dottedStroke = customStyles.dottedStroke
    val thiccDottedStroke = customStyles.thiccDottedStroke
    val handleRadius = customStyles.handleRadius
    val pointRadius = customStyles.pointRadius
    val arcMiddlePointRadius = customStyles.arcMiddlePointRadius
    val iconDim = customStyles.iconDim
    val labelTextStyle = customStyles.labelTextStyle
    val scaleIcon = painterResource(Res.drawable.zoom_in)
    val rotateIcon = painterResource(Res.drawable.rotate_counterclockwise)
    val customColors = MaterialTheme.customColors
    val scaleIconColor = customColors.scaleIconColor
    val scaleIndicatorColor = customColors.scaleIndicatorColor
    val rotateIconColor = customColors.rotateIconColor
    val rotationIndicatorColor = customColors.rotationIndicatorColor
    val rotationHandleBackgroundColor = customColors.rotationHandleBackgroundColor
    val rotationHandleColor = customColors.rotationHandleColor
    val defaultCircleColor = customColors.defaultCircleColor
    val defaultFreeCircleColor = customColors.defaultFreeCircleColor
    val defaultPointColor = customColors.defaultPointColor
    val defaultSelectionColor = customColors.defaultSelectionColor
    val imaginaryCircleColor = customColors.imaginaryCircleColor
    val selectionMarkingsColor = customColors.selectionMarkingsColor
    val stereographicGridColor = customColors.stereographicGridColor
    val defaultArcPathColor = customColors.defaultArcPathColor
    val arcMiddlePointColor = customColors.arcMiddlePointColor
    val creationColor = customColors.creationColor
    val copyingColor = customColors.copyingColor
    val deletionColor = customColors.deletionColor
    val highlightColor = customColors.highlightColor
    val defaultFreePointColor = customColors.defaultFreePointColor
    val selectedArgColor = customColors.selectedArgColor
    val thiccSelectedAlpha = customColors.thiccSelectedAlpha
    val textMeasurer = rememberTextMeasurer()
    // isolates changes not related to labels
    val labels: Map<Ix, String> = remember(objectModel.invalidations) {
        objectModel.styling.entries.mapNotNull { (ix, style) ->
            style.label?.let { ix to it.content }
        }.toMap()
    }
    val labelLayouts = remember(labels, labelTextStyle) {
        val results = mutableMapOf<Ix, TextLayoutResult>()
        for ((ix, label) in labels) {
            results[ix] = textMeasurer.measure(label, labelTextStyle)
        }
        viewModel.setLabelLayouts(results)
        results
    }
    val canvasState = viewModel.canvasState
    val uiState = viewModel.uiState
    val hudState = viewModel.hudState
    val mode = viewModel.mode
    val selection = viewModel.selection
    val concretePositions = remember(canvasState.canvasSize, density) {
        ConcreteOnScreenPositions(canvasState.canvasSize.toSize(), density)
    }
    val animations: MutableMap<ObjectAnimation.ColoredContour, Animatable<Float, AnimationVector1D>> =
        remember { mutableStateMapOf() }
    val gCircleSelectionIsActive: Boolean = remember(mode, selection) {
        mode is SelectionMode && selection.gCircles.isNotEmpty()
    }
    val hiddenObjectIndices: Set<Ix> = remember(canvasState.showPhantomObjects, objectModel.invalidations) {
        if (canvasState.showPhantomObjects)
            emptySet()
        else
            objectModel.phantoms
    }
    val visibleNonSelectedObjectIndices: List<Ix> = remember(gCircleSelectionIsActive, hiddenObjectIndices, selection, objectModel.invalidations) {
        if (gCircleSelectionIsActive)
            (objectModel.gCircleIndices - hiddenObjectIndices - selection.gCircles.toSet()).toList()
        else
            (objectModel.gCircleIndices - hiddenObjectIndices).toList()
    }
    val nonSelectedArcPathIndices: List<Ix> = remember(selection, objectModel.invalidations) {
        (objectModel.arcPathIndices - selection.arcPaths.toSet()).toList()
    }
    val motionCoroutineScope = rememberCoroutineScope()
    Canvas(
        modifier
            .reactiveCanvas(
                onTap = viewModel::onTap,
                onUp = viewModel::onUp,
                onDown = viewModel::onDown,
                onPanZoomRotate = viewModel::onPanZoomRotate,
                onVerticalScroll = viewModel::onVerticalScroll,
//                onLongPress = viewModel::onLongPress,
//                onLongDragStart = viewModel::onLongDragStart,
//                onLongDrag = viewModel::onLongDrag,
//                onLongDragCancel = viewModel::onLongDragCancel,
//                onLongDragEnd = viewModel::onLongDragEnd,
            )
            .onSizeChanged { size ->
                viewModel.onCanvasSizeChange(size)
            }
            .fillMaxSize()
            .graphicsLayer(
                compositingStrategy = CompositingStrategy.Offscreen, // crucial for proper alpha blending
//                renderEffect = BlurEffect(20f, 20f) // funi
            )
    ) {
        val translation = viewModel.translation
//        measureAndPrintPerformancePercentiles("draw") { // | MEASURE START |
        translate(translation.x, translation.y) {
            hug(objectModel.positionInvalidations)
            val allObjects = objectModel.displayObjects
            val styling = objectModel.styling
            val regions = viewModel.regions
            val restrictRegionsToSelection = viewModel.restrictRegionsToSelection
            val submode = viewModel.submode
            val pathCache = objectModel.pathCache
            val visibleRect = size.toRect().translate(-translation)
            drawRegions(allObjects = allObjects, regions = regions, hiddenObjectIndices = hiddenObjectIndices, pathCache = pathCache, chessboardPattern = canvasState.chessboardPattern, chessboardColor = canvasState.chessboardColor, visibleRect = visibleRect, regionsOpacity = canvasState.regionsOpacity, regionsBlendMode = canvasState.regionsBlendMode, pathStroke = pathStroke)
            drawAnimation(animations = animations, pathCache = pathCache, creationColor = creationColor, copyingColor = copyingColor, deletionColor = deletionColor, highlightColor = highlightColor, visibleRect = visibleRect, strokeWidth = strokeWidth)
            // draw effects
            // Q: the layering is debatable
            //  should the selected be layered at the top?
            //  even it's inside? what about rise/lower layer controls?
            // now i think layering order should be shared between
            // objects & arc-paths, newer higher
            if (canvasState.showCircles) {
                drawArcPaths(allObjects = allObjects, indices = nonSelectedArcPathIndices, styling = styling, pathCache = pathCache, defaultArcPathColor = defaultArcPathColor, arcPathFillOpacity = canvasState.regionsOpacity, arcPathStroke = pathStroke)
                drawGCircles(allObjects = allObjects, indices = visibleNonSelectedObjectIndices, styling = styling, isObjectFree = { objectModel.expressions[it] == null }, pathCache = pathCache, visibleRect = visibleRect, defaultCircleColor = defaultCircleColor, defaultFreeCircleColor = defaultFreeCircleColor, circleStroke = pathStroke, defaultPointColor = defaultPointColor, defaultFreePointColor = defaultFreePointColor, pointRadius = pointRadius, imaginaryCircleColor = imaginaryCircleColor, imaginaryCircleStroke = dottedStroke)
                drawSelectedArcPaths(allObjects = allObjects, indices = selection.arcPaths, styling = styling, pathCache = pathCache, arcPathFillOpacity = canvasState.regionsOpacity, arcPathStroke = pathStroke, defaultSelectedArcPathColor = defaultSelectionColor, thiccSelectedPathAlpha = thiccSelectedAlpha, thiccSelectedPathStroke = thiccPathStroke, arcMiddlePointColor = arcMiddlePointColor, arcMiddlePointRadius = arcMiddlePointRadius)
                drawSelectedGCircles(allObjects = allObjects, styling = styling, indices = selection.gCircles, mode = mode, pathCache = pathCache, selectionIsActive = gCircleSelectionIsActive, restrictRegionsToSelection = restrictRegionsToSelection, showDirectionArrows = canvasState.showDirectionArrows, visibleRect = visibleRect, defaultSelectedCircleColor = defaultSelectionColor, circleStroke = pathStroke, thiccSelectionCircleAlpha = thiccSelectedAlpha, circleThiccStroke = thiccPathStroke, freePointColor = defaultFreePointColor, pointRadius = pointRadius, imaginaryCircleColor = imaginaryCircleColor, imaginaryCircleStroke = dottedStroke, imaginaryCircleThiccStroke = thiccDottedStroke)
            } else { // for layering selection above unselected
                drawArcPaths(allObjects = allObjects, indices = nonSelectedArcPathIndices, styling = styling, pathCache = pathCache, defaultArcPathColor = defaultArcPathColor, arcPathFillOpacity = canvasState.regionsOpacity, arcPathStroke = pathStroke)
                drawSelectedArcPaths(allObjects = allObjects, indices = selection.arcPaths, styling = styling, pathCache = pathCache, arcPathFillOpacity = canvasState.regionsOpacity, arcPathStroke = pathStroke, defaultSelectedArcPathColor = defaultSelectionColor, thiccSelectedPathAlpha = thiccSelectedAlpha, thiccSelectedPathStroke = thiccPathStroke, arcMiddlePointColor = arcMiddlePointColor, arcMiddlePointRadius = arcMiddlePointRadius)
            }
            drawPartialConstructs(allObjects = allObjects, mode = mode, partialArgList = viewModel.partialArgList, partialArcPath = viewModel.partialArcPath, getArg = viewModel::getArg, visibleRect = visibleRect, handleRadius = handleRadius, circleStroke = pathStroke, imaginaryCircleStroke = dottedStroke, arcPathStroke = pathStroke, alignmentLineColor = selectionMarkingsColor, selectedArgColor = selectedArgColor, creationPrototypeColor = creationColor.copy(alpha = 0.7f))
            drawGrids(visibleRect = visibleRect, submode = submode as? Submode.RotateStereographicSphere, stereographicGridColor = stereographicGridColor, stereographicGridStroke = pathStroke, southPointRadius = handleRadius)
            drawLabels(objects = allObjects, styling = styling, objectLabelLayouts = labelLayouts, visibleRect = visibleRect, freeCircleColor = defaultFreeCircleColor, freePointColor = defaultFreePointColor, imaginaryCircleColor = imaginaryCircleColor)
            drawHandles(objects = allObjects, selection = viewModel.selectedIndices, submodeRotate = submode as? Submode.Rotate, submodeRectangularSelect = submode as? Submode.RectangularSelect, handleConfig = viewModel.handleConfig, getSelectionRect = viewModel::calculateSelectionRect, showCircles = canvasState.showCircles, selectionMarkingsColor = selectionMarkingsColor, scaleIconColor = scaleIconColor, scaleIndicatorColor = scaleIndicatorColor, rotateIconColor = rotateIconColor, rotationIndicatorColor = rotationIndicatorColor, handleRadius = handleRadius, iconDim = iconDim, scaleIcon = scaleIcon, rotateIcon = rotateIcon, dottedStroke = dottedStroke)
            drawDebugObjects(viewModel._debugObjects, visibleRect, pathStroke, pointRadius, rotateIconColor)
        }
        if (viewModel.showGenericSelectionContextActions) {
            drawRotationHandleArrows(concretePositions.positions, viewModel.rotationHandleAngle, rotationHandleColor, rotationHandleBackgroundColor)
        }
//        } // | MEASURE END | // not that long (2~4ms)
    }
    if (uiState.showUI) {
        HUD(
            hudState = hudState,
            selection = selection,
            concretePositions = concretePositions,
            regionManipulationStrategy = viewModel.regionManipulationStrategy,
            interpolateCircles = viewModel.interpolateCircles,
            interpolatedCirclesAreCoDirected = viewModel.circlesAreCoDirected,
            defaultInterpolationParameters = viewModel.defaultInterpolationParameters,
            defaultRotationParameters = viewModel.defaultRotationParameters,
            defaultBiInversionParameters = viewModel.defaultBiInversionParameters,
            defaultLoxodromicMotionParameters = viewModel.defaultLoxodromicMotionParameters,
            scaleSliderPercentageProvider = { viewModel.scaleSliderPercentage },
            rotationHandleAngleProvider = { viewModel.rotationHandleAngle },
            labelProvider = {
                selection.gCircles
                    .firstNotNullOfOrNull { objectModel.styling[it]?.label?.content }
            },
            selectionContainsOnlyImaginaryCircles = {
                selection.gCircles.all { objectModel.displayObjects[it] is ImaginaryCircle }
            },
            toolAction = viewModel::toolAction,
            onScale = viewModel::scaleViaSlider,
            onScaleFinished = viewModel::finishScalingViaSlider,
            onRotate = viewModel::rotateViaHandle,
            onRotateStarted = viewModel::startHandleRotation,
            onRotateFinished = viewModel::finishHandleRotation,
            setLabel = viewModel::setLabel,
            setLineThickness = viewModel::setLineThickness,
            setRegionsManipulationStrategy = viewModel::setRegionsManipulationStrategy,
            adjustExprParameters = viewModel::adjustExprParameters,
            confirmAdjustedParameters = viewModel::confirmAdjustedParameters,
            updateSpiralBidirectionality = viewModel::updateLoxodromicBidirectionality,
            dismissInputSubmode = viewModel::dismissInputSubmode,
            openDetailsDialog = viewModel::openDetailsDialog,
        )
    }
    viewModel.animations.collectLatestWithLifecycle(animations) { event ->
        when (event) {
            is ObjectAnimation.ColoredContour -> launch { // parallel multiplexer structure
                animations[event]?.stop()
                val animatable = Animatable(0f)
                animations[event] = animatable
                animatable.animateTo(
                    targetValue = event.maxAlpha,
                    tween(event.alpha01Duration, easing = LinearEasing)
                )
                animatable.animateTo(
                    targetValue = 0f,
                    tween(event.alpha10Duration, easing = FastOutLinearInEasing),
                )
                animations.remove(event)
            }
        }
    }
    val canvasSize = canvasState.canvasSize
    viewModel.motions.collectLatestWithLifecycle(canvasSize) { event ->
        when (event) {
            is Motion.FreePointToInfinity -> motionCoroutineScope.launch {
                val animatable = Animatable(0f)
                animatable.animateTo(
                    targetValue = Motion.FreePointToInfinity.TARGET_VALUE_MULTIPLIER * canvasSize.maxDimension,
                    animationSpec = Motion.FreePointToInfinity.ANIMATION_SPEC,
                    block = {
                        val newPoint = event.computeCurrentPoint(value)
                        objectModel.setDisplayObjectWithConsequences(event.index, newPoint)
                        objectModel.invalidatePositions()
                    }
                )
                objectModel.setDisplayObjectWithConsequences(event.index, Point.CONFORMAL_INFINITY)
                objectModel.invalidatePositions()
                viewModel.recordHistory()
            }
            is Motion.PointOnALineToInfinity -> motionCoroutineScope.launch {
                val animatable = Animatable(0f)
                animatable.animateTo(
                    targetValue = Motion.PointOnALineToInfinity.TARGET_VALUE_MULTIPLIER * canvasSize.maxDimension,
                    animationSpec = Motion.PointOnALineToInfinity.ANIMATION_SPEC,
                    block = {
                        val newOrder = event.computeCurrentPointOrder(value)
                        objectModel.changeExpr(
                            event.index,
                            event.expr.copy(parameters =
                                event.expr.parameters.copy(order = newOrder)
                            )
                        )
                        objectModel.invalidate()
                    }
                )
                objectModel.changeExpr(
                    event.index,
                    event.expr.copy(parameters =
                        event.expr.parameters.copy(order = Line.ORDER_OF_CONFORMAL_INFINITY)
                    )
                )
                objectModel.invalidate()
                viewModel.recordHistory()
            }
        }
    }
}

@Composable
private fun BoxScope.HUD(
    hudState: HudState,
    selection: Selection,
    concretePositions: ConcreteOnScreenPositions,
    regionManipulationStrategy: RegionManipulationStrategy,
    interpolateCircles: Boolean,
    interpolatedCirclesAreCoDirected: Boolean,
    defaultInterpolationParameters: DefaultInterpolationParameters,
    defaultRotationParameters: DefaultRotationParameters,
    defaultBiInversionParameters: DefaultBiInversionParameters,
    defaultLoxodromicMotionParameters: DefaultLoxodromicMotionParameters,
    scaleSliderPercentageProvider: () -> Float,
    rotationHandleAngleProvider: () -> Float,
    labelProvider: () -> String?,
    selectionContainsOnlyImaginaryCircles: () -> Boolean = { false },
    toolAction: (Tool) -> Unit = {},
    onScale: (newScaleSliderPercentage: Float) -> Unit = {},
    onScaleFinished: () -> Unit = {},
    onRotate: (newRotationAngle: Float) -> Unit = {},
    onRotateStarted: (center: Offset) -> Unit = {},
    onRotateFinished: () -> Unit = {},
    setLabel: (String) -> Unit = {},
    setLineThickness: (Float) -> Unit = {},
    setRegionsManipulationStrategy: (RegionManipulationStrategy) -> Unit = {},
    adjustExprParameters: (Parameters) -> Unit = {},
    confirmAdjustedParameters: () -> Unit = {},
    updateSpiralBidirectionality: (forwardAndBackward: Boolean) -> Unit = {},
    dismissInputSubmode: () -> Unit = {},
    openDetailsDialog: () -> Unit = {},
) {
    val density = LocalDensity.current
    val pathStroke = remember(density) {
        val customStyles = CustomStyles.fromDensity(density)
        customStyles.pathStroke
    }
    val customColors = MaterialTheme.customColors
    when (hudState.contextActions) {
        ContextActions.GENERIC_SELECTION -> {
            val borderColor = remember(selection, hudState.mostCommonBorderColorOfSelection) {
                hudState.mostCommonBorderColorOfSelection
                    ?: if (selectionContainsOnlyImaginaryCircles())
                        customColors.imaginaryCircleColor
                    else
                        customColors.defaultFreeCircleColor
            }
            SelectionContextActions(
                concretePositions = concretePositions,
                scaleSliderPercentageProvider = scaleSliderPercentageProvider,
                rotationHandleAngleProvider = rotationHandleAngleProvider,
                borderColor = borderColor,
                showAdjustExprButton = hudState.showAdjustExprButton,
                showOrientationToggle = hudState.showOrientationToggle,
                showLabelButton = hudState.showLabelButton,
                noPhantomsSelected = hudState.noPhantomsSelected,
                isLocked = hudState.selectionIsLocked,
                labelInputIsActive = hudState.labelInputIsActive,
                labelProvider = labelProvider,
                toolAction = toolAction,
                onScale = onScale,
                onScaleFinished = onScaleFinished,
                onRotate = onRotate,
                onRotateStarted = onRotateStarted,
                onRotateFinished = onRotateFinished,
                setLabel = setLabel,
                dismissLabelInput = dismissInputSubmode,
            )
        }
        ContextActions.POINT -> {
            PointContextActions(
                // only points are selected
                pointColor = hudState.mostCommonBorderColorOfSelection
                    ?: customColors.defaultFreePointColor,
                showAdjustExprButton = hudState.showAdjustExprButton,
                noPhantomsSelected = hudState.noPhantomsSelected,
                isLocked = hudState.selectionIsLocked,
                showMovePointToInfinity = hudState.showMovePointToInfinity,
                showLabelButton = hudState.showLabelButton,
                labelInputIsActive = hudState.labelInputIsActive,
                labelProvider = labelProvider,
                toolAction = toolAction,
                setLabel = setLabel,
                dismissLabelInput = dismissInputSubmode,
            )
        }
        ContextActions.ARC_PATH -> {
            ArcPathContextActions(
                someAreClosed = hudState.someArcPathsAreClosed,
                showAdjustExprButton = hudState.showAdjustExprButton,
                isLocked = hudState.selectionIsLocked,
                mostCommonBorderColor = hudState.mostCommonBorderColorOfSelection,
                mostCommonFillColor = hudState.mostCommonFillColorOfSelection,
                lineThickness = hudState.mostCommonLineThicknessOfSelection ?: pathStroke.width,
                lineThicknessInputIsActive = hudState.lineThicknessInputIsActive,
                toolAction = toolAction,
                setLineThickness = setLineThickness,
                dismissLineThicknessInput = dismissInputSubmode,
            )
        }
        ContextActions.PARTIAL_ARC_PATH -> {
            PartialArcPathContextActions(
                canvasSize = concretePositions.size,
                toolAction = toolAction,
            )
        }
        ContextActions.REGION_FILL -> {
            RegionManipulationStrategySelector(
                currentStrategy = regionManipulationStrategy,
                setStrategy = setRegionsManipulationStrategy,
            )
        }
        // TODO: confirm selection in rectangular-select
        ContextActions.INTERPOLATION ->
            InterpolationInterface(
                concretePositions = concretePositions,
                interpolateCircles = interpolateCircles,
                circlesAreCoDirected = interpolatedCirclesAreCoDirected,
                defaults = defaultInterpolationParameters,
                updateParameters = adjustExprParameters,
                openDetailsDialog = openDetailsDialog,
                confirmParameters = confirmAdjustedParameters,
            )
        ContextActions.ROTATION ->
            RotationInterface(
                concretePositions = concretePositions,
                defaults = defaultRotationParameters,
                updateParameters = adjustExprParameters,
                openDetailsDialog = openDetailsDialog,
                confirmParameters = confirmAdjustedParameters,
            )
        ContextActions.BI_INVERSION ->
            BiInversionInterface(
                concretePositions = concretePositions,
                defaults = defaultBiInversionParameters,
                updateParameters = adjustExprParameters,
                openDetailsDialog = openDetailsDialog,
                confirmParameters = confirmAdjustedParameters,
            )
        ContextActions.LOXODROMIC_MOTION ->
            LoxodromicMotionInterface(
                concretePositions = concretePositions,
                defaults = defaultLoxodromicMotionParameters,
                updateParameters = adjustExprParameters,
                updateBidirectionality = updateSpiralBidirectionality,
                openDetailsDialog = openDetailsDialog,
                confirmParameters = confirmAdjustedParameters,
            )
        ContextActions.NO -> {}
    }
    if (hudState.showInfinitePointInput) {
        InfinitePointInput(
            toolAction = toolAction,
        )
    }
}

// unstable
data class ScreenshotableCanvasParameters(
    val objectModel: ConformalObjectModel,
    val canvasState: CanvasState,
    val translation: Offset,
    val regions: List<LogicalRegion>,
    val mode: Mode,
    val selection: Selection,
    val restrictRegionsToSelection: Boolean,
    val isObjectFree: (Ix) -> Boolean,
)

/**
 * Used to make a screenshot of the current state of [EditorViewModel].
 * Recreates the content of [EditorCanvas] on screen, saving operations into a
 * graphics layer, and then queues async graphics-layer-to-bitmap conversion with
 * result to be emitted into [bitmapFlow].
 *
 * NOTE: It is blocking and rather slow. Also idk why but the async _always_ happens on
 *  the main thread...
 */
@Suppress("ParamsComparedByRef")
@Composable
fun ScreenshotableCanvas(
    screenshotableCanvasParameters: ScreenshotableCanvasParameters,
    bitmapFlow: MutableSharedFlow<ImageBitmap>,
    modifier: Modifier = Modifier,
) {
    val (objectModel, canvasState, translation, regions, mode, selection, restrictRegionsToSelection, isObjectFree) = screenshotableCanvasParameters
    val density = LocalDensity.current
    val customStyles = remember(density) { CustomStyles.fromDensity(density) }
    val pathStroke = customStyles.pathStroke
    val thiccPathStroke = customStyles.thiccPathStroke
    val dottedStroke = customStyles.dottedStroke
    val thiccDottedStroke = customStyles.thiccDottedStroke
    val pointRadius = customStyles.pointRadius
    val arcMiddlePointRadius = customStyles.arcMiddlePointRadius
    val customColors = MaterialTheme.customColors
    val defaultCircleColor = customColors.defaultCircleColor
    val defaultFreeCircleColor = customColors.defaultFreeCircleColor
    val defaultPointColor = customColors.defaultPointColor
    val defaultSelectionColor = customColors.defaultSelectionColor
    val imaginaryCircleColor = customColors.imaginaryCircleColor
    val defaultArcPathColor = customColors.defaultArcPathColor
    val arcMiddlePointColor = customColors.arcMiddlePointColor
    val defaultFreePointColor = customColors.defaultFreePointColor
    val thiccSelectedAlpha = customColors.thiccSelectedAlpha
    val textMeasurer = rememberTextMeasurer()
    val labelTextStyle = MaterialTheme.typography.headlineSmall
    val objectLabelLayouts = remember(objectModel.invalidations, textMeasurer, labelTextStyle) {
        val r = mutableMapOf<Ix, TextLayoutResult>()
        for ((ix, style) in objectModel.styling) {
            if (style.label != null)
                r[ix] = textMeasurer.measure(style.label.content, labelTextStyle)
        }
        r
    }
    val graphicsLayer = rememberGraphicsLayer()
    Box(modifier
        .fillMaxSize()
        .drawWithCache {
            onDrawWithContent {
                graphicsLayer.record {
                    this@onDrawWithContent.drawContent()
                }
                drawLayer(graphicsLayer)
            }
        }
    ) {
        Box(Modifier
            .fillMaxSize()
            .drawBehind {
                // have to jump thru 2 ~~hoops~~ boxes for proper bg render
                canvasState.backgroundColor?.let { backgroundColor ->
                    drawRect(backgroundColor, size = size)
                }
            }
        ) {
            Canvas(
                Modifier.fillMaxSize()
                    .graphicsLayer(
                        compositingStrategy = CompositingStrategy.Offscreen, // crucial for proper alpha blending
                    )
            ) {
                translate(translation.x, translation.y) {
                    val visibleRect = size.toRect().translate(-translation)
                    val hiddenObjectIndices = if (canvasState.showPhantomObjects) emptySet() else objectModel.phantoms
                    val allObjects = objectModel.displayObjects
                    val styling = objectModel.styling
                    val pathCache = objectModel.pathCache
                    drawRegions(allObjects = allObjects, regions = regions, hiddenObjectIndices = hiddenObjectIndices, pathCache = pathCache, chessboardPattern = canvasState.chessboardPattern, chessboardColor = canvasState.chessboardColor, visibleRect = visibleRect, regionsOpacity = canvasState.regionsOpacity, regionsBlendMode = canvasState.regionsBlendMode, pathStroke = pathStroke)
                    if (canvasState.showCircles) {
                        val selectionIsActive = mode is SelectionMode && selection.gCircles.isNotEmpty()
                        val visibleNonSelectedObjectIndices = if (selectionIsActive) objectModel.indices - hiddenObjectIndices - selection.gCircles.toSet() else objectModel.indices - hiddenObjectIndices
                        drawArcPaths(allObjects = allObjects, indices = (objectModel.arcPathIndices - selection.arcPaths.toSet()).toList(), styling = styling, pathCache = pathCache, defaultArcPathColor = defaultArcPathColor, arcPathFillOpacity = canvasState.regionsOpacity, arcPathStroke = pathStroke)
                        drawGCircles(indices = visibleNonSelectedObjectIndices, allObjects = objectModel.displayObjects, styling = styling, isObjectFree = isObjectFree, pathCache = pathCache, visibleRect = visibleRect, defaultCircleColor = defaultCircleColor, defaultFreeCircleColor = defaultFreeCircleColor, circleStroke = pathStroke, defaultPointColor = defaultPointColor, defaultFreePointColor = defaultFreePointColor, pointRadius = pointRadius, imaginaryCircleColor = imaginaryCircleColor, imaginaryCircleStroke = dottedStroke)
                        drawSelectedArcPaths(allObjects = allObjects, indices = selection.arcPaths, styling = styling, pathCache = pathCache, arcPathFillOpacity = canvasState.regionsOpacity, arcPathStroke = pathStroke, defaultSelectedArcPathColor = defaultSelectionColor, thiccSelectedPathAlpha = thiccSelectedAlpha, thiccSelectedPathStroke = thiccPathStroke, arcMiddlePointColor = arcMiddlePointColor, arcMiddlePointRadius = arcMiddlePointRadius)
                        drawSelectedGCircles(allObjects = allObjects, styling = styling, indices = selection.gCircles, mode = mode, pathCache = pathCache, selectionIsActive = selectionIsActive, restrictRegionsToSelection = restrictRegionsToSelection, showDirectionArrows = canvasState.showDirectionArrows, visibleRect = visibleRect, defaultSelectedCircleColor = defaultSelectionColor, circleStroke = pathStroke, thiccSelectionCircleAlpha = thiccSelectedAlpha, circleThiccStroke = thiccPathStroke, freePointColor = defaultFreePointColor, pointRadius = pointRadius, imaginaryCircleColor = imaginaryCircleColor, imaginaryCircleStroke = dottedStroke, imaginaryCircleThiccStroke = thiccDottedStroke)
                    } else { // for layering selection above unselected
                        drawArcPaths(allObjects = allObjects, indices = (objectModel.arcPathIndices - selection.arcPaths.toSet()).toList(), styling = styling, pathCache = pathCache, defaultArcPathColor = defaultArcPathColor, arcPathFillOpacity = canvasState.regionsOpacity, arcPathStroke = pathStroke)
                        drawSelectedArcPaths(allObjects = allObjects, indices = selection.arcPaths, styling = styling, pathCache = pathCache, arcPathFillOpacity = canvasState.regionsOpacity, arcPathStroke = pathStroke, defaultSelectedArcPathColor = defaultSelectionColor, thiccSelectedPathAlpha = thiccSelectedAlpha, thiccSelectedPathStroke = thiccPathStroke, arcMiddlePointColor = arcMiddlePointColor, arcMiddlePointRadius = arcMiddlePointRadius)
                    }
                    drawLabels(objects = allObjects, styling = styling, objectLabelLayouts = objectLabelLayouts, visibleRect = visibleRect, freeCircleColor = defaultFreeCircleColor, freePointColor = defaultFreePointColor, imaginaryCircleColor = imaginaryCircleColor)
                }
            }
        }
        LaunchedEffect(bitmapFlow) {
            val bitmap = graphicsLayer.toImageBitmap()
            bitmapFlow.emit(bitmap)
        }
    }
}

private fun DrawScope.drawCircleOrLineWithCache(
    circleOrLine: CircleOrLine,
    ix: Ix,
    pathCache: PathCache,
    visibleRect: Rect,
    color: Color,
    alpha: Float = 1f,
    style: DrawStyle = Fill,
    blendMode: BlendMode = DrawScope.DefaultBlendMode,
    drawHalfPlanesForLines: Boolean = false,
) {
    when (circleOrLine) {
        is Circle ->
            drawCircleWithCache(
                circle = circleOrLine,
                ix = ix,
                pathCache = pathCache,
                visibleRect = visibleRect,
                color = color,
                alpha = alpha,
                style = style,
                blendMode = blendMode,
                drawHalfPlanesForLines = drawHalfPlanesForLines
            )
        is Line ->
            drawLineWithCache(
                line = circleOrLine,
                ix = ix,
                pathCache = pathCache,
                visibleRect = visibleRect,
                color = color,
                alpha = alpha,
                style = style,
                blendMode = blendMode,
                drawHalfPlanesForLines = drawHalfPlanesForLines
            )
    }
}

private fun DrawScope.drawCircleOrLine(
    circleOrLine: CircleOrLine,
    visibleRect: Rect,
    color: Color,
    alpha: Float = 1f,
    style: DrawStyle = Fill,
    blendMode: BlendMode = DrawScope.DefaultBlendMode,
    drawHalfPlanesForLines: Boolean = false,
) {
    when (circleOrLine) {
        is Circle ->
            drawCircle(
                circle = circleOrLine,
                visibleRect = visibleRect,
                color = color,
                alpha = alpha,
                style = style,
                blendMode = blendMode,
                drawHalfPlanesForLines = drawHalfPlanesForLines
            )
        is Line ->
            drawLine(
                line = circleOrLine,
                visibleRect = visibleRect,
                color = color,
                alpha = alpha,
                style = style,
                blendMode = blendMode,
                drawHalfPlanesForLines = drawHalfPlanesForLines
            )
    }
}

private fun DrawScope.drawCircleWithCache(
    circle: Circle,
    ix: Ix,
    pathCache: PathCache,
    visibleRect: Rect,
    color: Color,
    alpha: Float = 1f,
    style: DrawStyle = Fill,
    blendMode: BlendMode = DrawScope.DefaultBlendMode,
    drawHalfPlanesForLines: Boolean = false,
) {
    val radius = circle.radius.toFloat()
    // NOTE: internally circles/conics are chopped into quad spline by skia/android,
    //  but this looks BAD for large circles, so we approx them with singular cubic arc
    //  or line for even larger radius
    if (radius < MIN_CIRCLE_TO_CUBIC_APPROXIMATION_RADIUS) {
        // fixes CW circles being displayed as CCW for chessboard, which brought blinking glitches
        if (style == Fill && !circle.isCCW) {
            drawRect(color = color, topLeft = visibleRect.topLeft, size = visibleRect.size, alpha = alpha, style = style, blendMode = blendMode)
        }
        drawCircle(color = color, radius = radius, center = circle.center, alpha = alpha, style = style, blendMode = blendMode)
    } else if (radius < MIN_CIRCLE_TO_LINE_APPROXIMATION_RADIUS) {
        val path = pathCache.getOrSet(ix) {
            circle2cubicPath(circle, visibleRect, closed = true, it)
        }
        drawPath(path, color, alpha, style, blendMode = blendMode)
    } else {
        val line = circle.approximateToLine(visibleRect.center)
        drawLineWithCache(line = line, ix = ix, pathCache = pathCache, visibleRect = visibleRect, color = color, alpha = alpha, style = style, blendMode = blendMode, drawHalfPlanesForLines = drawHalfPlanesForLines)
    }
}

private fun DrawScope.drawCircle(
    circle: Circle,
    visibleRect: Rect,
    color: Color,
    alpha: Float = 1f,
    style: DrawStyle = Fill,
    blendMode: BlendMode = DrawScope.DefaultBlendMode,
    drawHalfPlanesForLines: Boolean = false,
) {
    val radius = circle.radius.toFloat()
    // NOTE: internally circles/conics are chopped into quad spline by skia/android,
    //  but this looks BAD for large circles, so we approx them with singular cubic arc
    if (radius < MIN_CIRCLE_TO_CUBIC_APPROXIMATION_RADIUS) {
        if (style == Fill && !circle.isCCW) {
            drawRect(color = color, topLeft = visibleRect.topLeft, size = visibleRect.size, alpha = alpha, style = style, blendMode = blendMode)
        }
        drawCircle(color = color, radius = radius, center = circle.center, alpha = alpha, style = style, blendMode = blendMode)
    } else if (radius < MIN_CIRCLE_TO_LINE_APPROXIMATION_RADIUS) {
        val closed = style == Fill
        if (closed && !circle.isCCW) {
            drawRect(color = color, topLeft = visibleRect.topLeft, size = visibleRect.size, alpha = alpha, style = style, blendMode = blendMode)
        }
        val path = circle2cubicPath(circle, visibleRect, closed = closed)
        drawPath(path, color, alpha, style, blendMode = blendMode)
    } else {
        val line = circle.approximateToLine(visibleRect.center)
        drawLine(line = line, visibleRect = visibleRect, color = color, alpha = alpha, style = style, blendMode = blendMode, drawHalfPlanesForLines = drawHalfPlanesForLines)
    }
}

private fun DrawScope.drawLineWithCache(
    line: Line,
    ix: Ix,
    pathCache: PathCache,
    visibleRect: Rect,
    color: Color,
    alpha: Float = 1f,
    style: DrawStyle = Fill,
    blendMode: BlendMode = DrawScope.DefaultBlendMode,
    drawHalfPlanesForLines: Boolean = false,
) {
    when (style) {
        Fill -> if (drawHalfPlanesForLines) {
            val path = pathCache.getOrSet(ix) {
                halfPlanePath(line, visibleRect, it)
            }
            drawPath(path, color, alpha, style, blendMode = blendMode)
        }
        is Stroke ->
            drawVisibleLineSegment(line, visibleRect, color, alpha, style, blendMode)
    }
}

private fun DrawScope.drawLine(
    line: Line,
    visibleRect: Rect,
    color: Color,
    alpha: Float = 1f,
    style: DrawStyle = Fill,
    blendMode: BlendMode = DrawScope.DefaultBlendMode,
    drawHalfPlanesForLines: Boolean = false,
) {
    when (style) {
        Fill -> if (drawHalfPlanesForLines) {
            val path = halfPlanePath(line, visibleRect)
            drawPath(path, color, alpha, style, blendMode = blendMode)
        }
        is Stroke ->
            drawVisibleLineSegment(line, visibleRect, color, alpha, style, blendMode)
    }
}

private fun DrawScope.drawVisibleLineSegment(
    line: Line,
    visibleRect: Rect,
    color: Color,
    alpha: Float = 1f,
    style: Stroke,
    blendMode: BlendMode = DrawScope.DefaultBlendMode,
) {
    val (a, b, c) = line
    val centerX = visibleRect.left + visibleRect.width/2f
    val centerY = visibleRect.top + visibleRect.height/2f
    val t = b*centerX - a*centerY
    val pointClosestToScreenCenterX = (b*t - a*c).toFloat()
    val pointClosestToScreenCenterY = (-a*t - b*c).toFloat()
    val maxDim = visibleRect.maxDimension
    val shiftX =  line.directionX.toFloat() * maxDim
    val shiftY =  line.directionY.toFloat() * maxDim
    val farBackX: Float = pointClosestToScreenCenterX - shiftX
    val farBackY: Float = pointClosestToScreenCenterY - shiftY
    val farForwardX: Float = pointClosestToScreenCenterX + shiftX
    val farForwardY: Float = pointClosestToScreenCenterY + shiftY
    drawLine(
        color,
        Offset(farBackX, farBackY),
        Offset(farForwardX, farForwardY),
        alpha = alpha,
        strokeWidth = style.width,
        pathEffect = style.pathEffect,
        blendMode = blendMode,
    )
}

private const val ARROW_HEIGHT = 20f
private const val ARROW_WIDTH = 20f
private val ARROW_SHAPE = Path().apply { // >
    lineTo(-ARROW_WIDTH/4, -ARROW_HEIGHT/2)
    lineTo(ARROW_WIDTH*3/4, 0f)
    lineTo(-ARROW_WIDTH/4, ARROW_HEIGHT/2)
    close()
}
private const val ARROW_SPACING = 200f
private val ARROWED_PATH_EFFECT =
    PathEffect.stampedPathEffect(
        shape = ARROW_SHAPE,
        advance = ARROW_SPACING,
        phase = ARROW_SPACING/2,
        style = StampedPathEffectStyle.Rotate
    )
private const val HAIR_LENGTH = 100f
private const val HAIR_WIDTH = 1f
private val HAIR_PATH = Path().apply {
    lineTo(0f, -HAIR_LENGTH)
    lineTo(HAIR_WIDTH, -HAIR_LENGTH)
    lineTo(HAIR_WIDTH, 0f)
    close()
}
private const val HAIR_SPACING = HAIR_LENGTH/4
private val HAIR_PATH_EFFECT =
    PathEffect.stampedPathEffect(
        shape = HAIR_PATH,
        advance = HAIR_SPACING,
        phase = 0f,
        style = StampedPathEffectStyle.Rotate
    )

// MAYBE: instead of path effects, draw arrows directly
private fun DrawScope.drawArrows(
    circle: CircleOrLine,
    visibleRect: Rect,
    color: Color,
) {
    when (circle) {
        is Circle -> {
            val path = Path()
            path.addOval(
                Rect(circle.center, circle.radius.toFloat()),
                if (circle.isCCW) Path.Direction.CounterClockwise
                else Path.Direction.Clockwise
            )
            drawPath(path, color, style = Stroke(pathEffect = HAIR_PATH_EFFECT))
            drawPath(path, color, style = Stroke(pathEffect = ARROWED_PATH_EFFECT))
        }
        is Line -> {
            val pointClosestToScreenCenter = circle.project(visibleRect.center)
            val shift =  circle.directionVector * visibleRect.maxDimension
            val farBack = pointClosestToScreenCenter - shift
            val farForward = pointClosestToScreenCenter + shift
            val path = Path()
            path.moveTo(farBack.x, farBack.y)
            path.lineTo(farForward.x, farForward.y)
            drawPath(path, color, style = Stroke(pathEffect = HAIR_PATH_EFFECT))
            drawPath(path, color, style = Stroke(pathEffect = ARROWED_PATH_EFFECT))
        }
    }
}

// FUN FACT: stampedPathEffect on android is garbo
private fun DrawScope.drawArrowsPatchedForAndroid(
    circle: CircleOrLine,
    visibleRect: Rect,
    color: Color,
) {
    when (circle) {
        is Circle -> {
            val path = Path()
            path.addOval(
                Rect(circle.center, circle.radius.toFloat()),
                if (circle.isCCW) Path.Direction.CounterClockwise
                else Path.Direction.Clockwise
            )
            val hairPath = if (circle.isCCW) {
                path
            } else {
                // have to do it this way cuz Android randomly clips outward hair to the path rect
                Path().apply {
                    addOval(
                        Rect(circle.center, circle.radius.toFloat() + HAIR_LENGTH),
                        Path.Direction.CounterClockwise
                    )
                }
            }
            drawPath(hairPath, color, style = Stroke(pathEffect = HAIR_PATH_EFFECT))
            // MAYBE: shift arrows slightly & increase radius to increase bounding rect
            drawPath(path, color, style = Stroke(pathEffect = ARROWED_PATH_EFFECT))
        }
        is Line -> {
            val pointClosestToScreenCenter = circle.project(visibleRect.center)
            val shift = circle.directionVector * visibleRect.maxDimension
            val farBack = pointClosestToScreenCenter - shift
            val farForward = pointClosestToScreenCenter + shift
            // NOTE: Android  clips arrows & hair on near-horizontal and near-vertical lines
            //  so im trying to toe around it
            //  ┏━━━━┛
            val normalExtension = 3f * HAIR_LENGTH // why 3f and not 1f? don't ask me...
            val start = farBack - circle.normalVector * normalExtension
            val end = farForward + circle.normalVector * normalExtension
            val path = Path()
            path.moveTo(start.x, start.y)
            path.lineTo(farBack.x, farBack.y)
            path.lineTo(farForward.x, farForward.y)
            path.lineTo(end.x, end.y)
            drawPath(path, color, style = Stroke(pathEffect = HAIR_PATH_EFFECT))
            drawPath(path, color, style = Stroke(pathEffect = ARROWED_PATH_EFFECT))
        }
    }
}

private fun DrawScope.drawAnimation(
    animations: Map<ObjectAnimation.ColoredContour, Animatable<Float, AnimationVector1D>>,
    pathCache: PathCache,
    creationColor: Color,
    copyingColor: Color,
    deletionColor: Color,
    highlightColor: Color,
    visibleRect: Rect,
    strokeWidth: Float,
) {
    val borderStrokeWidth = 10*strokeWidth
    val stroke = Stroke(borderStrokeWidth)
    val pointRadius = 6*strokeWidth
    for ((animation, alphaAnimatable) in animations) {
        val alpha = alphaAnimatable.value
        for ((ix, o) in animation.objects) {
            val color = when (animation) {
                is ObjectAnimation.Entrance -> creationColor
                is ObjectAnimation.Exit -> deletionColor
                is ObjectAnimation.ReEntrance -> copyingColor
                is ObjectAnimation.Highlight -> highlightColor
            }
            // using pathCache to draw already deleted objects is uhh..
            when (o) {
                is CircleOrLine -> {
                    drawCircleOrLineWithCache(o, ix, pathCache, visibleRect, color, alpha, stroke)
                }
                is ImaginaryCircle -> {}
                is Point -> {
                    drawCircle(color, pointRadius, o.toOffset(), alpha)
                }
                is ConcreteArcPath -> {
                    val path = pathCache.getOrSet(ix) { o.toPath(it) }
                    drawPath(path, color, alpha, stroke)
                }
            }
        }
    }
}

private fun DrawScope.drawEffects(
    allObjects: List<*>,
    effects: List<Effect>,
    pathCache: PathCache,
) {
    for (effect in effects) {
        when (effect) {
            is Effect.Glow -> {
                val color = when (effect) {
                    is Effect.Glow.Parent -> Color.Blue
                    is Effect.Glow.Preimage -> Color.Green
                }
                when (val obj = allObjects[effect.index]) {
                    is Circle -> {
                        // radial grad?
                    }
                    is Line -> {
                        // linear grad?
                    }
                    is Point -> {
                        Brush.radialGradient()
                        // radial grad?
                    }
                    else -> {}
                }
            }
        }
    }
}

private inline fun DrawScope.drawGCircles(
    allObjects: List<*>,
    indices: List<Ix>,
    styling: Map<Ix, Styling>,
    pathCache: PathCache,
    crossinline isObjectFree: (Ix) -> Boolean,
    visibleRect: Rect,
    defaultCircleColor: Color,
    defaultFreeCircleColor: Color,
    circleStroke: Stroke,
    defaultPointColor: Color,
    defaultFreePointColor: Color,
    pointRadius: Float,
    imaginaryCircleColor: Color,
    imaginaryCircleStroke: Stroke,
) {
    val showImaginaryCircles = Settings.SHOW_IMAGINARY_CIRCLES
    for (ix in indices) {
        val style = styling[ix]
        val objectColor = style?.borderColor
        when (val o = allObjects[ix]) {
            is CircleOrLine -> {
                val stroke = style?.lineThickness?.let { circleStroke.copy(it) } ?: circleStroke
                val color = objectColor ?:
                    if (isObjectFree(ix)) defaultFreeCircleColor
                    else defaultCircleColor
                drawCircleOrLineWithCache(o, ix, pathCache, visibleRect, color,
                    style = stroke,
                )
            }
            is ImaginaryCircle -> {
                if (showImaginaryCircles) {
                    drawCircleOrLineWithCache(
                        o.toRealCircle(), ix, pathCache, visibleRect,
                        color = objectColor ?: imaginaryCircleColor,
                        style = imaginaryCircleStroke,
                    )
                }
            }
            is Point -> {
                val color = objectColor ?:
                    if (isObjectFree(ix)) defaultFreePointColor
                    else defaultPointColor
                drawCircle(color, pointRadius, o.toOffset())
            }
            else -> {}
        }
    }
}

private val patchForAndroid =
    getPlatform().kind == Platform.Kind.ANDROID
private fun DrawScope.drawSelectedGCircles(
    allObjects: List<*>,
    indices: List<Ix>,
    styling: Map<Ix, Styling>,
    mode: Mode,
    pathCache: PathCache,
    selectionIsActive: Boolean,
    restrictRegionsToSelection: Boolean,
    showDirectionArrows: Boolean,
    visibleRect: Rect,
    defaultSelectedCircleColor: Color,
    circleStroke: Stroke,
    thiccSelectionCircleAlpha: Float,
    circleThiccStroke: Stroke,
    freePointColor: Color,
    pointRadius: Float,
    imaginaryCircleColor: Color,
    imaginaryCircleStroke: Stroke,
    imaginaryCircleThiccStroke: Stroke,
) {
    val showPoints = selectionIsActive
    val showCircles = selectionIsActive || mode == Mode.RegionFill && restrictRegionsToSelection
    val showImaginaryCircles = Settings.SHOW_IMAGINARY_CIRCLES
    for (ix in indices) {
        val style = styling[ix]
        val objectColor = style?.borderColor
        when (val o = allObjects[ix]) {
            is CircleOrLine -> if (showCircles) {
                val stroke = style?.lineThickness?.let { circleStroke.copy(it) } ?: circleStroke
                val thiccStroke = style?.lineThickness?.let { circleThiccStroke.copy(it) } ?: circleThiccStroke
                val color = objectColor ?: defaultSelectedCircleColor
                drawCircleOrLineWithCache(
                    o, ix, pathCache, visibleRect, color,
                    alpha = thiccSelectionCircleAlpha,
                    style = thiccStroke,
                )
                drawCircleOrLineWithCache(
                    o, ix, pathCache, visibleRect, color,
                    style = stroke,
                )
                if (showDirectionArrows) {
                    if (patchForAndroid)
                        drawArrowsPatchedForAndroid(o, visibleRect, color)
                    else
                        drawArrows(o, visibleRect, color)
                }
            }
            is Point -> if (showPoints) {
                val color = objectColor ?: freePointColor // idk about diff select-color
                val center = o.toOffset()
                drawCircle(
                    color = color,
                    radius = 2f*pointRadius,
                    center = center,
                    alpha = thiccSelectionCircleAlpha,
                )
                drawCircle(
                    color = color,
                    radius = pointRadius,
                    center = center,
                )
            }
            is ImaginaryCircle -> if (showImaginaryCircles) {
                drawCircleOrLineWithCache(
                    Circle(o.x, o.y, o.radius), ix, pathCache, visibleRect,
                    color = objectColor ?: imaginaryCircleColor,
                    alpha = thiccSelectionCircleAlpha,
                    style = imaginaryCircleThiccStroke,
                )
                drawCircleOrLineWithCache(
                    Circle(o.x, o.y, o.radius), ix, pathCache, visibleRect,
                    color = objectColor ?: imaginaryCircleColor,
                    style = imaginaryCircleStroke,
                )
            }
            else -> {}
        }
    }
}

private fun DrawScope.drawArcPaths(
    allObjects: List<*>,
    indices: List<Ix>,
    styling: Map<Ix, Styling>,
    pathCache: PathCache,
    defaultArcPathColor: Color,
    @FloatRange(from = 0.0, to = 1.0)
    arcPathFillOpacity: Float,
    arcPathStroke: Stroke,
) {
    for (ix in indices) {
        val concreteArcPath = allObjects[ix] as? ConcreteArcPath ?: continue
        val path = pathCache.getOrSet(ix) { concreteArcPath.toPath(it) }
        val style = styling[ix]
        val fillColor = style?.fillColor
        if (concreteArcPath.isClosed && fillColor != null) {
            drawPath(
                path = path,
                color = fillColor,
                alpha = arcPathFillOpacity,
                style = Fill,
            )
        }
        val borderColor = style?.borderColor ?: defaultArcPathColor
        val stroke = style?.lineThickness?.let { arcPathStroke.copy(it) } ?: arcPathStroke
        drawPath(
            path = path,
            color = borderColor,
            style = stroke,
        )
    }
}

private const val DISPLAY_ARROWS_ALONG_SELECTED_ARC_PATH = !true

private fun DrawScope.drawSelectedArcPaths(
    allObjects: List<*>,
    indices: List<Ix>,
    styling: Map<Ix, Styling>,
    pathCache: PathCache,
    @FloatRange(from = 0.0, to = 1.0)
    arcPathFillOpacity: Float,
    arcPathStroke: Stroke,
    defaultSelectedArcPathColor: Color,
    thiccSelectedPathAlpha: Float,
    thiccSelectedPathStroke: Stroke,
    arcMiddlePointColor: Color,
    arcMiddlePointRadius: Float,
) {
    for (ix in indices) {
        val arcPath = allObjects[ix] as? ConcreteArcPath ?: continue
        val path = pathCache.getOrSet(ix) { arcPath.toPath(it) }
        val style = styling[ix]
        val fillColor = style?.fillColor
        if (arcPath.isClosed && fillColor != null) {
            drawPath(
                path = path,
                color = fillColor,
                alpha = arcPathFillOpacity,
                style = Fill,
            )
        }
        val stroke = style?.lineThickness?.let { arcPathStroke.copy(it) } ?: arcPathStroke
        val thiccStroke = style?.lineThickness?.let { thiccSelectedPathStroke.copy(it) } ?: thiccSelectedPathStroke
        val borderColor = style?.borderColor ?: defaultSelectedArcPathColor
        if (DISPLAY_ARROWS_ALONG_SELECTED_ARC_PATH) {
            drawPath(
                path = path,
                color = borderColor,
                style = Stroke(width = stroke.width, pathEffect = ARROWED_PATH_EFFECT),
            )
        }
        drawPath(
            path = path,
            color = borderColor,
            alpha = thiccSelectedPathAlpha,
            style = thiccStroke,
        )
        drawPath(
            path = path,
            color = borderColor,
            style = stroke,
        )
        // TODO: dont show when not showCircles; layer above else
        for (arc in arcPath.arcs) {
            arc.freeMidpoint?.let { middlePoint ->
                drawCircle(
                    color = arcMiddlePointColor,
                    radius = arcMiddlePointRadius,
                    center = middlePoint.toOffset(),
                )
            }
        }
    }
}

/**
 * @param[regionsOpacity] `[0; 1]` transparency of regions (filled or contoured),
 * except when used for [chessboardPattern], in that case it's defined by [chessboardColor]
 */
private fun DrawScope.drawRegions(
    regions: List<LogicalRegion>,
    allObjects: List<*>,
    hiddenObjectIndices: Set<Ix>,
    pathCache: PathCache,
    chessboardPattern: ChessboardPattern,
    chessboardColor: Color,
    visibleRect: Rect,
    @FloatRange(from = 0.0, to = 1.0)
    regionsOpacity: Float,
    regionsBlendMode: BlendMode,
    pathStroke: DrawStyle,
) {
    // NOTE: buggy on extreme zoom-in
    if (chessboardPattern != ChessboardPattern.NONE) {
        if (chessboardPattern == ChessboardPattern.STARTS_COLORED) {
            drawRect(chessboardColor, visibleRect.topLeft, visibleRect.size)
        }
        for (ix in allObjects.indices.minus(hiddenObjectIndices)) {
            // it used to work poorly but is good now for some reason
            when (val o = allObjects[ix]) {
                is CircleOrLine ->
                    drawCircleOrLineWithCache(o, ix,
                        pathCache, visibleRect, chessboardColor,
                        style = Fill,
                        blendMode = BlendMode.Xor,
                        drawHalfPlanesForLines = true,
                    )
                is ConcreteArcPath if (o.isClosed) -> {
                    val path = pathCache.getOrSet(ix) { o.toPath(it) }
                    drawPath(path,
                        color = chessboardColor,
                        style = Fill,
                        blendMode = BlendMode.Xor,
                    )
                }
                else -> {}
            }
        }
    }
    for (region in regions) {
        // idk, on Android cache slows things down (eps stereographic rotation)
        val path = region2pathWithCache(region,
            allObjects,
            pathCache, visibleRect
        )
        // the diff between cache/no-cache doesn't seem that big (didnt check ram usage tho)
//        val path = region2path(
//            objects.map { it as? CircleOrLine }, region, visibleRect
//        )
        // drawing stroke+fill to prevent seams
        drawPath(path,
            color = region.borderColor ?: region.fillColor,
            alpha = regionsOpacity,
            style = pathStroke,
            blendMode = regionsBlendMode,
        )
        drawPath(path,
            color = region.fillColor,
            alpha = regionsOpacity,
            style = Fill,
            blendMode = regionsBlendMode,
        )
    }
}

// draw stuff for tool modes
private inline fun DrawScope.drawPartialConstructs(
    allObjects: List<*>,
    mode: Mode,
    partialArgList: PartialArgList?,
    partialArcPath: PartialArcPath?,
    crossinline getArg: (Arg) -> GCircle?,
    visibleRect: Rect,
    handleRadius: Float,
    circleStroke: Stroke,
    imaginaryCircleStroke: Stroke,
    arcPathStroke: Stroke,
    creationPointRadius: Float = handleRadius * 3/4,
    alignmentLineColor: Color,
    selectedArgColor: Color,
    creationPrototypeColor: Color,
) {
    // generic display for selected tool args
    partialArgList?.args?.let { args ->
        for (arg in args) {
            when (arg) {
                is Arg.Index -> when (val o = getArg(arg)) {
                    is CircleOrLine -> {
                        drawCircleOrLine(o, visibleRect, selectedArgColor,
                            style = circleStroke
                        )
                    }
                    is ImaginaryCircle -> {
                        drawCircleOrLine(o.toRealCircle(), visibleRect, selectedArgColor,
                            style = imaginaryCircleStroke
                        )
                    }
                    is Point -> {
                        drawCircle(
                            color = selectedArgColor,
                            radius = creationPointRadius,
                            center = o.toOffset()
                        )
                    }
                    else -> {}
                }
                is Arg.PointXY -> {
                    drawCircle(
                        color = selectedArgColor,
                        radius = creationPointRadius,
                        center = arg.toOffset()
                    )
                }
                is Arg.InfinitePoint -> {}
                is Arg.Indices -> {
                    for (ix in arg.indices) {
                        when (val o = allObjects[ix]) {
                            is CircleOrLine ->
                                drawCircleOrLine(o, visibleRect, selectedArgColor,
                                    style = circleStroke
                                )
                            is ImaginaryCircle ->
                                drawCircleOrLine(o.toRealCircle(), visibleRect, selectedArgColor,
                                    style = imaginaryCircleStroke
                                )
                            is Point ->
                                drawCircle(
                                    color = selectedArgColor,
                                    radius = creationPointRadius,
                                    center = o.toOffset()
                                )
                            is ConcreteArcPath -> {
                                drawPath(
                                    path = o.toPath(),
                                    color = selectedArgColor,
                                    style = arcPathStroke,
                                )
                            }
                            else -> {}
                        }
                    }
                }
            }
        }
    }
    // custom previews for some tools
    partialArgList?.args?.let { args ->
        when (mode) {
            ToolMode.CIRCLE_BY_CENTER_AND_RADIUS -> {
                if (args.size == 2) {
                    val circleOrLine = computeConcentricCircle(
                        getArg(args[0]) as? CircleOrLineOrPoint ?: return@let,
                        getArg(args[1]) as? CircleOrPoint ?: return@let,
                    ) ?: return@let
                    drawCircleOrLine(circleOrLine, visibleRect, creationPrototypeColor,
                        style = circleStroke
                    )
                }
            }
            ToolMode.CIRCLE_BY_3_POINTS -> {
                val gCircles = args.map { getArg(it) ?: return@let }
                if (args.size == 2) {
                    val line = computeLineBy2Points(gCircles[0], gCircles[1])
                    if (line != null) {
                        drawCircleOrLine(line, visibleRect, creationPrototypeColor,
                            style = circleStroke
                        )
                    }
                } else if (args.size == 3) {
                    val circle = computeCircleBy3Points(gCircles[0], gCircles[1], gCircles[2]) as? CircleOrLine
                    if (circle != null) {
                        drawCircleOrLine(circle, visibleRect, creationPrototypeColor,
                            style = circleStroke
                        )
                    }
                }
            }
            ToolMode.CIRCLE_BY_PENCIL_AND_POINT -> {
                val gCircles = args.map { getArg(it) ?: return@let }
                if (args.size == 2) {
                    val line = computeCircleByPencilAndPoint(gCircles[0], gCircles[1], Point.CONFORMAL_INFINITY) as? Line
                    if (line != null) {
                        drawCircleOrLine(line, visibleRect, creationPrototypeColor, style = circleStroke)
                    }
                } else if (args.size == 3) {
                    val circle = computeCircleByPencilAndPoint(gCircles[0], gCircles[1], gCircles[2]) as? CircleOrLine
                    if (circle != null) {
                        drawCircleOrLine(circle, visibleRect, creationPrototypeColor,
                            style = circleStroke
                        )
                    }
                }
            }
            ToolMode.LINE_BY_2_POINTS -> {
                if (args.size == 2) {
                    val gCircles = args.map { getArg(it) ?: return@let }
                    val line = computeLineBy2Points(gCircles[0], gCircles[1])
                    if (line != null)
                        drawCircleOrLine(line, visibleRect, creationPrototypeColor,
                            style = circleStroke
                        )
                }
            }
            else -> {}
        }
    }
    if (mode == ToolMode.ARC_PATH && partialArcPath != null) {
        val path = partialArcPath.toPath()
        for (alignmentLine in partialArcPath.alignmentLines) {
            when (alignmentLine) {
                is AlignmentLine.Horizontal ->
                    drawLine(
                        color = alignmentLineColor,
                        start = Offset(alignmentLine.x.toFloat(), visibleRect.top - 10),
                        end = Offset(alignmentLine.x.toFloat(), visibleRect.bottom + 10),
                    )
                is AlignmentLine.Vertical ->
                    drawLine(
                        color = alignmentLineColor,
                        start = Offset(visibleRect.left - 10, alignmentLine.y.toFloat()),
                        end = Offset(visibleRect.right + 10, alignmentLine.y.toFloat()),
                    )
            }
        }
        for (arcIndex in partialArcPath.arcs.indices) { // for each arc: draw start & mid-point
            val point = partialArcPath.vertices[arcIndex].point.toOffset()
            drawCircle(
                color = creationPrototypeColor,
                radius = creationPointRadius,
                center = point
            )
            drawCircle(
                color = creationPrototypeColor.copy(alpha = 0.4f),
                radius = creationPointRadius,
                center = partialArcPath.arcs[arcIndex].middlePoint.toOffset()
            )
        }
        if (!partialArcPath.isClosed) {
            val last = partialArcPath.vertices.last().point.toOffset()
            drawCircle(
                color = creationPrototypeColor,
                radius = creationPointRadius,
                center = last
            )
        }
        drawPath(path, creationPrototypeColor, style = circleStroke)
    }
}

private inline fun DrawScope.drawHandles(
    objects: List<*>,
    selection: List<Ix>,
    // we dont pass submode directly since it can change often
    submodeRotate: Submode.Rotate?,
    submodeRectangularSelect: Submode.RectangularSelect?,
    handleConfig: HandleConfig,
    crossinline getSelectionRect: () -> Rect?,
    showCircles: Boolean,
    selectionMarkingsColor: Color, // for selection rect
    scaleIconColor: Color,
    scaleIndicatorColor: Color,
    rotateIconColor: Color,
    rotationIndicatorColor: Color,
    handleRadius: Float,
    iconDim: Float,
    scaleIcon: Painter,
    rotateIcon: Painter,
    dottedStroke: DrawStyle,
) {
    if (showCircles) {
        val iconSize = Size(iconDim, iconDim)
        when (handleConfig) {
            HandleConfig.SINGLE_CIRCLE -> {
                val selectedCircle = objects[selection.single()]
                if (selectedCircle is Circle) {
                    val right = selectedCircle.center + Offset(selectedCircle.radius.toFloat(), 0f)
                    drawLine( // radius marker
                        color = scaleIndicatorColor,
                        start = selectedCircle.center,
                        end = right,
                    )
                    drawCircle( // radius handle
                        color = scaleIndicatorColor,
                        radius = handleRadius,
                        center = right
                    )
                }
            }
            HandleConfig.SEVERAL_OBJECTS -> {
                val noHandles =
                    submodeRectangularSelect?.corner1 != null &&
                    submodeRectangularSelect?.corner2 != null
                if (!noHandles) {
                    getSelectionRect()?.let { selectionRect ->
                        drawRect( // selection rect
                            color = selectionMarkingsColor,
                            topLeft = selectionRect.topLeft,
                            size = selectionRect.size,
                            style = dottedStroke,
                        )
                        // scale handle
                        drawCircle(
                            color = scaleIconColor,
                            radius = handleRadius/4f,
                            center = selectionRect.topRight,
                        )
                        translate(selectionRect.right - iconDim/2, selectionRect.top - iconDim/2) {
                            with (scaleIcon) {
                                draw(iconSize, colorFilter = ColorFilter.tint(scaleIconColor))
                            }
                        }
                        // rotate handle icon
                        drawCircle( // scale handle
                            color = rotateIconColor,
                            radius = handleRadius/4f,
                            center = selectionRect.bottomRight,
                        )
                        translate(selectionRect.right - iconDim/2, selectionRect.bottom - iconDim/2) {
                            with (rotateIcon) {
                                draw(iconSize, colorFilter = ColorFilter.tint(rotateIconColor))
                            }
                        }
                    }
                }
            }
            HandleConfig.NO -> {}
        }
        if (submodeRectangularSelect != null) {
            val (corner1, corner2) = submodeRectangularSelect
            if (corner1 != null && corner2 != null) {
                val rect = Rect.fromCorners(corner1, corner2)
                drawRect(
                    color = selectionMarkingsColor,
                    topLeft = rect.topLeft,
                    size = rect.size,
                    style = dottedStroke,
                )
            }
        }
        if (submodeRotate != null) {
            val (center, angle) = submodeRotate
            val currentDirection = Offset(0f, -1f).rotatedBy(angle.toFloat())
            val maxDim = size.maxDimension
            val sameDirectionFarAway = center + currentDirection * maxDim
            drawLine(
                color = rotationIndicatorColor,
                start = center,
                end = sameDirectionFarAway,
                strokeWidth = 2f
            )
        }
    }
}

private fun DrawScope.drawGrids(
    visibleRect: Rect,
    submode: Submode.RotateStereographicSphere?,
    stereographicGridColor: Color,
    stereographicGridStroke: Stroke,
    southPointRadius: Float,
    gridLineAlpha: Float = 0.4f,
    equatorGridLineAlpha: Float = 0.7f,
    southPointAlpha: Float = 0.8f,
) {
    if (submode != null) {
        drawCircle(
            color = stereographicGridColor,
            alpha = southPointAlpha,
            radius = southPointRadius,
            center = submode.south.toOffset(),
        )
        for (i in submode.grid.indices) {
            val circleOrLine = submode.grid[i]
            val alpha =
                if (i == Submode.RotateStereographicSphere.EQUATOR_GRID_INDEX)
                    equatorGridLineAlpha
                else gridLineAlpha
            drawCircleOrLine(circleOrLine,
                visibleRect = visibleRect,
                color = stereographicGridColor,
                alpha = alpha,
                style = stereographicGridStroke,
            )
        }
    }
}

private fun DrawScope.drawLabels(
    objects: List<*>,
    styling: Map<Ix, Styling>,
    objectLabelLayouts: Map<Ix, TextLayoutResult>,
    visibleRect: Rect,
    freeCircleColor: Color,
    freePointColor: Color,
    imaginaryCircleColor: Color,
) {
    for ((ix, layoutResult) in objectLabelLayouts) {
//        val pointer = Offset.Zero
//        val charOffset = layoutResult.getOffsetForPosition(pointer)
//        val bb = layoutResult.getBoundingBox(charOffset)
//        bb.contains(pointer)
        val style = styling[ix] ?: continue
        val label = style.label ?: continue
        val o = objects[ix] as? GCircle ?: continue
        val visible = RectangleCollider.objectRectangleCollisionTest(o, visibleRect)
        if (!visible)
            continue
        val color = style.borderColor
        val (w, h) = layoutResult.size
        val halfWidth = w / 2f
        // MAYBE: coercion logic?
//        1f.coerceIn(visibleRect.left, max(visibleRect.left, visibleRect.right - w))
//        1f.coerceIn(visibleRect.top, max(visibleRect.top, visibleRect.bottom - h))
        when (o) {
            is Circle -> {
                val p = o.order2point(label.order)
                val x = (p.x.toFloat() - halfWidth + label.shiftX)
                val y = (p.y.toFloat() + label.shiftY)
                val topLeft = Offset(x, y)
                drawText(layoutResult, color ?: freeCircleColor, topLeft)
            }
            is Line -> {
                val p = o.order2point(label.order)
                val x = (p.x.toFloat() - halfWidth + label.shiftX)
                val y = (p.y.toFloat() + label.shiftY)
                val topLeft =
                    Offset(x, y)
//                    fitRectIntoRectAlong(
//                        innerRect = Rect(x, y, x + w, y + h),
//                        outerRect = visibleRect.deflatePercentage(15f),
//                        dx = o.directionX.toFloat(),
//                        dy = o.directionY.toFloat(),
//                    )
                drawText(layoutResult, color ?: freeCircleColor, topLeft)
            }
            is ImaginaryCircle -> {
                val c = o.toRealCircle()
                val p = c.order2point(label.order)
                val x = (p.x.toFloat() - halfWidth + label.shiftX)
                val y = (p.y.toFloat() + label.shiftY)
                val topLeft = Offset(x, y)
                drawText(layoutResult, color ?: imaginaryCircleColor, topLeft)
            }
            is Point -> {
                val x = o.x.toFloat() - halfWidth + label.shiftX
                val y = o.y.toFloat() + label.shiftY
                val topLeft = Offset(x, y)
                drawText(layoutResult, color ?: freePointColor, topLeft)
            }
        }
    }
}

private fun Rect.deflatePercentage(percentage: Float): Rect {
    val dw = -percentage*width
    val dh = -percentage*height
    return Rect(
        left - dw, top - dh,
        right + dw, bottom + dh,
    )
}

// ts dont work..
private fun fitRectIntoRectAlong(
    innerRect: Rect,
    outerRect: Rect,
    dx: Float,
    dy: Float,
): Offset {
    var minT = Float.NEGATIVE_INFINITY
    var maxT = Float.POSITIVE_INFINITY
    when {
        dx > EPSILON -> {
            minT = (outerRect.left - innerRect.left)/dx
            maxT = (outerRect.right - innerRect.right)/dx
        }
        dx < -EPSILON -> {
            maxT = (outerRect.left - innerRect.left)/dx
            minT = (outerRect.right - innerRect.right)/dx
        }
        else -> { /* vertical line */ }
    }
    when {
        dy > EPSILON -> {
            minT = max(minT, (outerRect.top - innerRect.top)/dy)
            maxT = min(maxT, (outerRect.bottom - innerRect.bottom)/dy)
        }
        dy < -EPSILON -> {
            maxT = min(maxT, (outerRect.top - innerRect.top)/dy)
            minT = max(minT, (outerRect.bottom - innerRect.bottom)/dy)
        }
        else -> { /* horizontal line */ }
    }
    val t = when {
        maxT < minT -> 0f
        0f < minT -> minT
        maxT < 0f -> maxT
        else -> 0f
    }
    return Offset(innerRect.left + t*dx, innerRect.top + t*dy)
}

private fun DrawScope.drawDebugObjects(
    debugObjects: List<*>,
    visibleRect: Rect,
    pathStroke: Stroke,
    pointRadius: Float,
    debugColor: Color,
) {
    for (o in debugObjects)
        when (o) {
            is CircleOrLine ->
                drawCircleOrLine(o, visibleRect, debugColor, style = pathStroke)
            is ImaginaryCircle ->
                drawCircleOrLine(o.toRealCircle(), visibleRect, debugColor, style = pathStroke)
            is Point ->
                drawCircle(debugColor, pointRadius, o.toOffset())
            else -> {}
        }
}

private const val MEDIUM_ARROW_TAIL_LENGTH = 5f
private const val MEDIUM_ARROW_HEAD_LENGTH = 30f
private const val MEDIUM_ARROW_HALF_HEIGHT = 10f
/** Filled right/east-oriented arrow */
private val MEDIUM_ARROW_PATH = Path().apply {
    // starts at (0,0)
    lineTo(-MEDIUM_ARROW_TAIL_LENGTH, -MEDIUM_ARROW_HALF_HEIGHT)
    lineTo(MEDIUM_ARROW_HEAD_LENGTH, 0f)
    lineTo(-MEDIUM_ARROW_TAIL_LENGTH, MEDIUM_ARROW_HALF_HEIGHT)
    close()
}

fun DrawScope.drawRotationHandleArrows(
    positions: OnScreenPositions,
    rotationAngle: Float,
    handleColor: Color,
    handleBackgroundColor: Color,
) {
    val (centerX, centerY) = positions.center
    val radius = positions.rotationHandleRadius
    val sweepAngle = 15f
    val preAngle = positions.rotationHandle0Angle - sweepAngle/2f
    val startAngle = preAngle + rotationAngle
    val rect = Rect(positions.center, radius)
    val stroke = Stroke(7.5f)
    val sweepFraction = sweepAngle/360f
    val brush = Brush.sweepGradient(
        0.00f*sweepFraction to handleColor,
        0.20f*sweepFraction to handleBackgroundColor,
        // sweepFraction/2
        0.80f*sweepFraction to handleBackgroundColor,
        1.00f*sweepFraction to handleColor,
        center = positions.center,
    )
    withTransform({
        rotate(startAngle + 90f, positions.center)
        translate(centerX, centerY - radius)
        rotate(180f, Offset.Zero)
    }) {
        drawPath(MEDIUM_ARROW_PATH, handleColor)
    }
    withTransform({
        rotate(startAngle + sweepAngle + 90f, positions.center)
        translate(centerX, centerY - radius)
    }) {
        drawPath(MEDIUM_ARROW_PATH, handleColor)
    }
    rotate(startAngle, positions.center) { // orient Eastward
        drawArc(
            brush,
//        handleColor,
            0f, sweepAngle,
            useCenter = false,
            rect.topLeft,
            rect.size,
            style = stroke,
        )
    }
}

// TODO: remove/decrease bottom margin when in landscape
@Immutable
data class OnScreenPositions(
    val width: Float,
    val height: Float,
) {
    val center = Offset(width/2f, height/2f)
    val east = Offset(width, center.y)

    val top = height * RELATIVE_VERTICAL_MARGIN
    val verticalSliderPadding = height * RELATIVE_VERTICAL_SLIDER_PADDING
    val verticalSliderSpan = height * RELATIVE_VERTICAL_SLIDER_HEIGHT
    val verticalSliderBottom = top + height * RELATIVE_VERTICAL_SLIDER_HEIGHT
    val underVerticalSlider = verticalSliderBottom + height * RELATIVE_VERTICAL_SLIDER_BOTTOM_INDENT
    val bottom = height * (1 - RELATIVE_VERTICAL_MARGIN)
    val halfHigherThanBottom = (underVerticalSlider + bottom)/2f

    val right = width * (1 - RELATIVE_RIGHT_MARGIN)
    val left = right - (bottom - underVerticalSlider)
    val mid = (right + left)/2

    val horizontalSliderStart = width - min(width, height) * RELATIVE_HORIZONTAL_SLIDER_SPAN
    val horizontalSliderSpan = right - horizontalSliderStart

    val rotationHandleRadius =
        0.24f*height + 0.3f*width
    val rotationHandle0Angle = 0.95f * center
        .angleDeg(
            east,
            Offset(width, height)
        )
    val rotationHandle0 = Offset(center.x + rotationHandleRadius, center.y)
        .rotatedByAround(rotationHandle0Angle, center)

    @Stable
    fun rotationHandleOffset(rotationAngle: Float): Offset {
        val offset = rotationHandle0
            .rotatedByAround(rotationAngle, center)
        return offset
    }

    companion object {
        const val RELATIVE_RIGHT_MARGIN = 0.05f // = % of W
        const val RELATIVE_VERTICAL_MARGIN = 0.15f // = % of H
        const val RELATIVE_VERTICAL_SLIDER_HEIGHT = 0.40f // = % of H
        const val RELATIVE_VERTICAL_SLIDER_PADDING = 0.02f // = % of H
        const val RELATIVE_VERTICAL_SLIDER_BOTTOM_INDENT = 0.10f // = % of H
        const val RELATIVE_HORIZONTAL_SLIDER_SPAN = 0.60f // = 60% of min-dimension
    }
}

@Immutable
data class ConcreteOnScreenPositions(
    val size: Size,
    val density: Density,
    val halfSize: Dp = 24.dp,
) {
    val positions: OnScreenPositions = OnScreenPositions(
        size.width, size.height
    )

    @Stable
    fun offsetModifier(x: Float, y: Float): Modifier =
        with (density) {
            Modifier.offset(
                x = x.toDp() - halfSize,
                y = y.toDp() - halfSize,
            )
        }

    val horizontalSliderWidth = with (density) {
        positions.horizontalSliderSpan.toDp()
    } - halfSize

    val verticalSliderHeight = with (density) {
        positions.verticalSliderSpan.toDp()
    }

    val topRightModifier = offsetModifier(positions.right, positions.top)
    val rightUnderVerticalSliderModifier = offsetModifier(positions.right, positions.underVerticalSlider)
    val midUnderVerticalSliderModifier = offsetModifier(positions.mid, positions.underVerticalSlider)
    val halfBottomRightModifier = offsetModifier(positions.right, positions.halfHigherThanBottom)
    val bottomRightModifier = offsetModifier(positions.right, positions.bottom)
    val horizontalSliderModifier =
        with (density) { Modifier.offset(
            x = positions.horizontalSliderStart.toDp(),
            y = positions.bottom.toDp() - halfSize,
        ) }
    val preHorizontalSliderModifier =
        with (density) { Modifier.offset(
            x = positions.horizontalSliderStart.toDp() - 4.dp - halfSize,
            y = positions.bottom.toDp() - halfSize,
        ) }
    val verticalSliderModifier =
        with (density) { Modifier.offset(
            x = positions.right.toDp() - halfSize,
            y = (positions.top + positions.verticalSliderPadding).toDp()
        ) }
    val topMidModifier = offsetModifier(positions.mid, positions.top)
    val verticalSlider2Modifier =
        with (density) { Modifier.offset(
            x = positions.mid.toDp() - halfSize,
            y = (positions.top + positions.verticalSliderPadding).toDp()
        ) }

    // FIX: it's shivering during rotation (!?)
    @Stable
    fun rotationHandleModifier(rotationAngle: Float): Modifier {
        val offset = positions.rotationHandleOffset(rotationAngle)
        val handleHalfSize = 18.dp
        return with (density) {
            Modifier.offset(
                offset.x.toDp() - handleHalfSize,
                offset.y.toDp() - handleHalfSize,
            )
        }
    }
}

private inline fun Stroke.copy(
    newWidth: Float, // = 0.0f,
//    miter: Float = DefaultMiter,
//    cap: StrokeCap = DefaultCap,
//    join: StrokeJoin = DefaultJoin,
//    pathEffect: PathEffect? = null,
): Stroke = Stroke(newWidth, miter, cap, join, pathEffect)