package ui.editor

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.toSize
import core.geometry.CircleOrLineOrPoint
import core.geometry.ConcreteArcPath
import core.geometry.GCircle
import core.geometry.GCircleOrConcreteArcPath
import core.geometry.ImaginaryCircle
import core.geometry.Line
import core.geometry.Point
import domain.Ix
import domain.PointSnapResult
import domain.allAre
import domain.entails
import domain.expressions.ArcPath
import domain.expressions.ConformalExpressions
import domain.expressions.Expr
import domain.expressions.ExtrapolationParameters
import domain.expressions.computeCircleBy3Points
import domain.expressions.computeConcentricCircle
import domain.expressions.computeLineBy2Points
import domain.model.Arg
import domain.model.ConformalObjectModel
import domain.model.PartialArgList
import domain.model.Selection
import domain.never
import domain.settings.Settings
import ui.editor.EditorViewModel.Companion.downscale
import ui.editor.EditorViewModel.Companion.upscale
import ui.editor.dialogs.DefaultExtrapolationParameters
import ui.tools.Category
import ui.tools.Tool

@Stable
class ToolManager(
    private val objectModel: ConformalObjectModel,
    modeState: MutableState<Mode>,
    submodeState: MutableState<Submode?>,
    selectionState: MutableState<Selection>,
    partialArgListState: MutableState<PartialArgList?>,
) {
    private val mode: Mode by modeState
    private var submode: Submode? by submodeState
    private var selection: Selection by selectionState
    // NOTE: Arg.XYPoint & co use absolute positioning
    /** Partly filled [Tool] arg-list during [ToolMode] */
    private var partialArgList: PartialArgList? by partialArgListState

    private val objects: List<GCircleOrConcreteArcPath?> = objectModel.displayObjects
    private inline val expressions: ConformalExpressions get() =
        objectModel.expressions


    // MAYBE: axis-aligned cross centered at a point
    context(viewModel: EditorViewModel)
    fun insertCenteredCross() {
        val (midX, midY) = viewModel.canvasState.canvasSize.toSize()/2f
        val horizontalLine = Line.by2Points(
            viewModel.absolute(Offset(0f, midY)),
            viewModel.absolute(Offset(2*midX, midY)),
        )
        val verticalLine = Line.by2Points(
            viewModel.absolute(Offset(midX, 0f)),
            viewModel.absolute(Offset(midX, 2*midY)),
        )
        viewModel.updateCanvasState { it.copy(
            showCircles = true
        ) }
        expressions.addFree()
        expressions.addFree()
        viewModel.createNewGCircles(listOf(horizontalLine, verticalLine))
        viewModel.selectCategory(Category.Multiselect)
        val indices = listOf(objects.size - 2, objects.size - 1)
        selection = Selection(gCircles = indices)
        viewModel.recordHistory()
    }

    context(viewModel: EditorViewModel)
    fun downToolArg(absolutePosition: Offset) {
        val argList = partialArgList
        val nextType = argList?.nextArgType
        if (nextType != null) {
            val inInterpolationMode = mode == ToolMode.CIRCLE_OR_POINT_INTERPOLATION
            val inFastCenteredCircle =
                Settings.FAST_CENTERED_CIRCLE && mode == ToolMode.CIRCLE_BY_CENTER_AND_RADIUS
            /** flags whether we already selected/found an object and there's no
             * more need to proceed further */
            var found = false
            var pointSnap: PointSnapResult? = null
            // try selecting an existing (indexed) point
            if (nextType.acceptsPointIndex) {
                pointSnap = viewModel.snapped(absolutePosition, includePoints = mode != ToolMode.POINT)
                when (pointSnap) {
                    is PointSnapResult.Eq -> {
                        val newArg = Arg.PointIndex(pointSnap.pointIndex)
                        if (inFastCenteredCircle && argList.currentArg == null) {
                            partialArgList = argList
                                .addArg(newArg, confirmThisArg = true)
                                .addArg(Arg.PointXY(pointSnap.result), confirmThisArg = false)
                                .copy(lastSnap = pointSnap)
                            found = true
                        } else {
                            val sameArgsForInterpolation = inInterpolationMode entails
                                (argList.args.isEmpty() || argList.currentArg is Arg.Point)
                            if (argList.validateNewArg(newArg) && sameArgsForInterpolation) {
                                partialArgList = argList
                                    .addArg(newArg, confirmThisArg = false)
                                    .copy(lastSnap = pointSnap)
                            }
                            found = true
                        }
                    }
                    else -> {}
                }
            }
            // try selecting an existing (indexed) object
            if (!found && nextType.acceptsCLI &&
                (inInterpolationMode entails (argList.currentArg?.type !is Arg.Type.Point))
            ) {
                viewModel.getCirclesAround(absolutePosition).firstOrNull()?.let { ix ->
                    val newArg = Arg.IndexOf(ix, objects[ix] as GCircle)
                    // test non-equality conditions
                    if (argList.validateNewArg(newArg)) {
                        if (inFastCenteredCircle && argList.currentArg == null) {
                            pointSnap = viewModel.snapped(absolutePosition, excludedIndices = setOf(ix))
                            partialArgList = argList
                                .addArg(newArg, confirmThisArg = true)
                                .addArg(Arg.PointXY(pointSnap.result), confirmThisArg = false)
                                .copy(lastSnap = pointSnap)
                        } else {
                            val confirm = !inInterpolationMode
                            partialArgList = argList.addArg(newArg, confirmThisArg = confirm)
                        }
                    }
                    found = true
                }
            }
            // try selecting a new point
            if (!found && nextType.acceptsPointXY) {
                val snap = pointSnap
                    ?: viewModel.snapped(absolutePosition, includePoints = mode != ToolMode.POINT)
                if (inFastCenteredCircle && argList.currentArg == null) {
                    // we have to realize the first point here so we don't forget its
                    // snap after panning
                    val newArg = viewModel.realizePointSnap(snap).toArgPoint()
                    val newArg2 = Arg.PointXY(snap.result)
                    partialArgList = argList
                        .addArg(newArg, confirmThisArg = true)
                        .addArg(newArg2, confirmThisArg = false)
                        .copy(lastSnap = pointSnap)
                    found = true
                } else if (
                // first point-interpolation arg cannot be XY ig
                    inInterpolationMode entails (argList.currentArg is Arg.Point)
                ) {
                    val newArg = Arg.PointXY(snap.result)
                    if (argList.validateNewArg(newArg)) {
                        partialArgList = argList
                            .addArg(newArg, confirmThisArg = false)
                            .copy(lastSnap = snap)
                    }
                    found = true
                }
            }
            // try selecting an existing object (singular as a group)
            if (!found && nextType.acceptsIndices) {
                val selectedPointIndex = viewModel.getPointsAround(absolutePosition).firstOrNull()
                if (selectedPointIndex == null) {
                    val selectedCircleIndex = viewModel.getCirclesAround(absolutePosition).firstOrNull()
                    if (selectedCircleIndex == null) {
                        val selectedArcPathIndex = viewModel.getArcPathsAround(absolutePosition).firstOrNull()
                        // we don't select in-filled arc-paths here i think
                        if (selectedArcPathIndex != null) {
                            val newArg = Arg.Indices(listOf(selectedArcPathIndex))
                            if (argList.validateNewArg(newArg)) {
                                partialArgList = argList.addArg(newArg, confirmThisArg = true)
                            }
                            found = true
                        }
                    } else {
                        val newArg = Arg.Indices(listOf(selectedCircleIndex))
                        if (argList.validateNewArg(newArg)) {
                            partialArgList = argList.addArg(newArg, confirmThisArg = true)
                        }
                        found = true
                    }
                } else {
                    val newArg = Arg.Indices(listOf(selectedPointIndex))
                    if (argList.validateNewArg(newArg)) {
                        partialArgList = argList.addArg(newArg, confirmThisArg = true)
                    }
                    found = true
                }
            }
        }
    }

    /** @return whether a tool arg is actually updated */
    context(viewModel: EditorViewModel)
    fun tryUpdatingToolArg(absolutePosition: Offset): Boolean {
        val snap = viewModel.snapped(absolutePosition, includePoints = mode != ToolMode.POINT)
        val absolutePoint = snap.result
        val argList = partialArgList
        val currentArg = argList?.currentArg
        val currentArgType = argList?.currentArgType
        if (mode is ToolMode &&
            currentArgType?.possibleTypes?.any { it is Arg.Type.Point } == true &&
            ((mode == ToolMode.CIRCLE_OR_POINT_INTERPOLATION) entails (currentArg?.type is Arg.Type.Point))
        ) {
            val newArg = when (snap) {
                is PointSnapResult.Eq -> Arg.PointIndex(snap.pointIndex)
                else -> Arg.PointXY(absolutePoint)
            }
            if (argList.validateUpdatedArg(newArg)) {
                partialArgList = argList
                    .updateCurrentArg(newArg, confirmThisArg = false)
                    .copy(lastSnap = snap)
            }
            return true
        }
        return false
    }

    context(viewModel: EditorViewModel)
    fun upToolMode(absolutePosition: Offset?) {
        if (submode == null) {
            var argList = partialArgList ?: return
            // we only confirm args in 0nUp, they are created in 0nDown etc.
            val newArg = when (argList.currentArg) {
                is Arg.Point -> absolutePosition?.let {
                    val args = argList.args
                    val snap = viewModel.snapped(absolutePosition,
                        includePoints = mode != ToolMode.POINT,
                    )
                    // we cant realize it here since for fast circles the first point already has been
                    // realized in 0nDown and we don't know yet if we moved far enough from it to
                    // create the second point
                    if (mode == ToolMode.CIRCLE_BY_CENTER_AND_RADIUS &&
                        Settings.FAST_CENTERED_CIRCLE &&
                        args.size == 2
                    ) {
                        val centerPoint: CircleOrLineOrPoint =
                            when (val centerArg = args[0]) {
                                is Arg.Index -> objects[centerArg.index] as CircleOrLineOrPoint
                                is Arg.FixedPoint -> centerArg.toPoint()
                                else -> never(centerArg)
                            }
                        val secondPointIsTooClose = centerPoint.distanceFrom(snap.result) < 1e-3
                        if (secondPointIsTooClose) { // haxxz
                            argList = argList.copy(
                                args = args.take(1),
                                lastArgIsConfirmed = true,
                                lastSnap = null
                            )
                            null
                        } else {
                            viewModel.realizePointSnap(snap).toArgPoint()
                        }
                    } else {
                        viewModel.realizePointSnap(snap).toArgPoint()
                        // realized, but might be invalid (nonEqualityConditions)
                    }
                }
                else -> null
            }
            partialArgList = if (
                newArg == null ||
                argList.validateUpdatedArg(newArg) != true
            )
                argList.copy(lastArgIsConfirmed = true)
            else
                argList.updateCurrentArg(newArg, confirmThisArg = true)
            if (partialArgList?.isFull == true) {
                viewModel.completeToolMode()
            }
        }
    }

    context(viewModel: EditorViewModel)
    fun setActiveSelectionAsToolArg() {
        val argList = partialArgList
        val validState = viewModel.toolbarState.activeTool.let { tool ->
            tool is Tool.MultiArg &&
            Arg.Indices in tool.signature.argTypes.first().possibleTypes &&
            selection.isNotEmpty() &&
            argList != null
        }
        if (!validState) { // in case snackbar prompt outlives validity
            println("Illegal state in setActiveSelectionAsToolArg(): tool = ${viewModel.toolbarState.activeTool}, selection == $selection, argList = $argList")
            return
        }
        partialArgList = argList?.addArg(
            Arg.Indices(selection.indices),
            confirmThisArg = true
        )
        if (partialArgList?.isFull == true) {
            viewModel.completeToolMode()
        }
    }

    context(viewModel: EditorViewModel)
    fun addInfinitePointArg() {
        val argList = partialArgList ?: return
        require(
            !argList.isFull &&
            argList.nextArgType?.let { nextArgType ->
                Arg.InfinitePoint in nextArgType.possibleTypes
            } == true
        )
        val infinityIndex = objectModel.getInfinityIndex()
            ?: viewModel.createNewFreePoint(Point.CONFORMAL_INFINITY)
        val newArg =
            if (Arg.Indices in argList.nextArgType.possibleTypes)
                Arg.Indices(listOf(infinityIndex))
            else
                Arg.PointIndex(infinityIndex)
        if (argList.validateNewArg(newArg)) {
            partialArgList = argList.addArg(newArg, confirmThisArg = true)
            if (partialArgList?.isFull == true) {
                viewModel.completeToolMode()
            }
        }
    }

    context(viewModel: EditorViewModel)
    fun completeCircleByCenterAndRadius() {
        val argList = partialArgList ?: return
        val args = argList.args
        require(args.size == 2 && args.allAre<Arg.CLIP>())
        val newCircle: GCircle?
        if (!viewModel.settings.enableCreatingAdditionPointsForCircleByCenterAndRadius &&
            args.allAre<Arg.PointXY>()
        ) {
            val (centerArg, pointArg) = args
            newCircle = computeConcentricCircle(
                samePencilObject = centerArg.toPoint().downscale(),
                point = pointArg.toPoint().downscale(),
            )
            expressions.addFree()
        } else {
            val (realizedCenterIx, realizedRadiusPointIx) = args.map {
                when (it) {
                    is Arg.Index -> it.index
                    is Arg.PointXY -> viewModel.createNewFreePoint(it.toPoint())
                    else -> never(it)
                }
            }
            newCircle = expressions.addSoloExpr(
                Expr.CircleByCenterAndRadius(
                    center = realizedCenterIx,
                    radiusPoint = realizedRadiusPointIx,
                ),
            ) as? GCircle
        }
        viewModel.createNewGCircle(newCircle?.upscale())
        partialArgList = argList.copyEmpty()
        viewModel.recordHistory()
    }

    context(viewModel: EditorViewModel)
    fun completeCircleBy3Points() {
        val argList = partialArgList ?: return
        val args = argList.args
        require(args.size == 3 && args.allAre<Arg.CLIP>())
        // i think circle by 3 implies we want to move these points later
        val newGCircle: GCircle?
        if (!viewModel.settings.enableCreatingAdditionPointsForCircleBy3Points &&
            args.allAre<Arg.PointXY>()
        ) {
            val (p1, p2, p3) = args.map { it.toPoint().downscale() }
            newGCircle = computeCircleBy3Points(p1, p2, p3)
            expressions.addFree()
        } else {
            val realized = args.map {
                when (it) {
                    is Arg.Index -> it.index
                    is Arg.FixedPoint -> viewModel.createNewFreePoint(it.toPoint())
                }
            }
            newGCircle = expressions.addSoloExpr(
                Expr.CircleBy3Points(
                    object1 = realized[0],
                    object2 = realized[1],
                    object3 = realized[2],
                ),
            ) as? GCircle
        }
        viewModel.createNewGCircle(newGCircle?.upscale())
        if (newGCircle is ImaginaryCircle) {
            viewModel.showSnackbarMessage(SnackbarMessage.IMAGINARY_CIRCLE_NOTICE)
        }
        partialArgList = argList.copyEmpty()
        viewModel.recordHistory()
    }

    context(viewModel: EditorViewModel)
    fun completeCircleByPencilAndPoint() {
        val argList = partialArgList ?: return
        val args = argList.args
        require(args.size == 3 && args.allAre<Arg.CLIP>())
        val realized = args.map {
            when (it) {
                is Arg.Index -> it.index
                is Arg.FixedPoint -> viewModel.createNewFreePoint(it.toPoint())
            }
        }
        val newGCircle = expressions.addSoloExpr(
            Expr.CircleByPencilAndPoint(
                pencilObject1 = realized[0],
                pencilObject2 = realized[1],
                perpendicularObject = realized[2],
            ),
        ) as? GCircle
        viewModel.createNewGCircle(newGCircle?.upscale())
        if (newGCircle is ImaginaryCircle) {
            viewModel.showSnackbarMessage(SnackbarMessage.IMAGINARY_CIRCLE_NOTICE)
        }
        partialArgList = argList.copyEmpty()
        viewModel.recordHistory()
    }

    context(viewModel: EditorViewModel)
    fun completeLineBy2Points() {
        val argList = partialArgList ?: return
        val args = argList.args
        require(args.size == 2 && args.allAre<Arg.CLIP>())
        val newLine: Line?
        if (!viewModel.settings.enableCreatingAdditionPointsForLineBy2Points &&
            args.allAre<Arg.PointXY>()
        ) {
            val (p1, p2) = args.map { it.toPoint().downscale() }
            newLine = computeLineBy2Points(p1, p2)
            expressions.addFree()
        } else {
            val realized = args.map {
                when (it) {
                    is Arg.Index -> it.index
                    is Arg.FixedPoint -> viewModel.createNewFreePoint(it.toPoint())
                }
            }
            val infinityIndex = objectModel.getInfinityIndex()
                ?: viewModel.createNewFreePoint(Point.CONFORMAL_INFINITY)
            newLine = expressions.addSoloExpr(
                Expr.CircleBy3Points(
                    object1 = realized[0],
                    object2 = realized[1],
                    object3 = infinityIndex,
                ),
            ) as? Line
        }
        viewModel.createNewGCircle(newLine?.upscale())
        partialArgList = argList.copyEmpty()
        viewModel.recordHistory()
    }

    context(viewModel: EditorViewModel)
    fun completePolarityByCircleAndLineOrPoint() {
        val argList = partialArgList ?: return
        require(argList.args.size == 2)
        val circleArg = argList.args[0] as Arg.CircleIndex
        val lineOrPointArg = argList.args[1] as Arg.LP
        val newExpr = when (lineOrPointArg) {
            is Arg.LineIndex -> {
                Expr.PoleByCircleAndLine(
                    circle = circleArg.index,
                    line = lineOrPointArg.index,
                )
            }
            is Arg.Point -> {
                val realizedPointIndex = when (lineOrPointArg) {
                    is Arg.PointIndex -> lineOrPointArg.index
                    is Arg.FixedPoint -> viewModel.createNewFreePoint(lineOrPointArg.toPoint())
                }
                Expr.PolarLineByCircleAndPoint(
                    circle = circleArg.index,
                    point = realizedPointIndex,
                )
            }
        }
        val newGCircle = expressions.addSoloExpr(newExpr) as? GCircle
        viewModel.createNewGCircle(newGCircle?.upscale())
        partialArgList = argList.copyEmpty()
        viewModel.recordHistory()
    }

    context(viewModel: EditorViewModel)
    fun completeCircleInversion() {
        val argList = partialArgList ?: return
        require(argList.args.size == 2)
        val indicesArg = argList.args[0] as Arg.Indices
        val invertingCircleArg = argList.args[1] as Arg.CLI
        val sources = expressions.sortedByTier(indicesArg.indices)
        val gCircleSources = sources.filter { objects[it] is GCircle }
        val arcPathSources = sources.filter { objects[it] is ConcreteArcPath }
        val oldSize = objects.size
        for (sourceIndex in gCircleSources) {
            val newGCircle = expressions.addSoloExpr(
                Expr.CircleInversion(sourceIndex, invertingCircleArg.index),
            ) as? GCircle
            val newIndex = objectModel.addDownscaledObject(newGCircle)
            objectModel.copyStyle(sourceIndex, newIndex)
        }
        val gCircleDestinations = (oldSize until objects.size).toList()
        val arcPathDestinations = mutableListOf<Ix>()
        for (ix in arcPathSources) {
            val destinationIndex = copyArcPath(ix) { pointIndex ->
                Expr.CircleInversion(pointIndex, invertingCircleArg.index)
            }
            arcPathDestinations.add(destinationIndex)
        }
        val newIndices = oldSize until objects.size
        // NOTE: flipping in-out arc-path-bound regions is complicated,
        //  eg how to flip 8 (turning number = 0)
        //  so we dont flip those for now
        viewModel.copyRegions(
            oldIndices = gCircleSources + arcPathSources,
            newIndices = gCircleDestinations + arcPathDestinations,
            flipInAndOut = gCircleSources.toSet(),
        )
        selection = Selection(
            gCircles = newIndices.filter { objects[it] is GCircle },
            arcPaths = newIndices.filter { objects[it] is ConcreteArcPath },
        )
        partialArgList = argList.copyEmpty()
        val ix2o = newIndices.mapNotNull { ix ->
            objects[ix]?.let { ix to it }
        }.toMap()
        viewModel.animationManager.new(
            ObjectAnimation.Entrance(ix2o)
        )
        objectModel.invalidate()
        viewModel.recordHistory()
    }

    context(viewModel: EditorViewModel)
    private inline fun copyArcPath(
        sourceArcPathIndex: Ix,
        crossinline mkExpr: (pointIndex: Ix) -> Expr.Conformal.OneToOne,
    ): Ix {
        require(objectModel.getArcPath(sourceArcPathIndex) is ArcPath)
        val sourceArcPath = viewModel.arcPathWithRealizedMidpoints(sourceArcPathIndex)
        val copiedVertices = sourceArcPath.vertices.map { vertexIndex ->
            val expr = mkExpr(vertexIndex)
            val result = expressions.addSoloExpr(expr) as? Point
            val newIndex = objectModel.addDownscaledObject(result)
            objectModel.copyStyle(vertexIndex, newIndex)
            newIndex
        }
        val copiedArcs = sourceArcPath.arcs.map { arc ->
            when (arc) {
                is ArcPath.Arc.By3Points -> {
                    val sourceIndex = arc.middlePointIndex
                    val expr = mkExpr(sourceIndex)
                    val result = expressions.addSoloExpr(expr) as? Point
                    val newIndex = objectModel.addDownscaledObject(result)
                    objectModel.copyStyle(sourceIndex, newIndex)
                    ArcPath.Arc.By3Points(middlePointIndex = newIndex)
                }
                is ArcPath.Arc.By2Points ->
                    never("arc-path $sourceArcPath should have no 2-point arcs after realizeArcPathMidpoints")
            }
        }
        val concreteArcPath = expressions.addSoloExpr(
            when (sourceArcPath) {
                is ArcPath.Closed -> ArcPath.Closed(vertices = copiedVertices, arcs = copiedArcs)
                is ArcPath.Open -> ArcPath.Open(vertices = copiedVertices, arcs = copiedArcs)
            }
        )
        val copiedArcPathIndex = objectModel.addDownscaledObject(concreteArcPath)
        objectModel.copyStyle(sourceArcPathIndex, copiedArcPathIndex)
        return copiedArcPathIndex
    }

    context(viewModel: EditorViewModel)
    fun completeCircleExtrapolation(
        params: ExtrapolationParameters,
    ) {
        viewModel.closeDialog()
        val argList = partialArgList ?: return
        require(argList.args.size == 2)
        val startCircle = argList.args[0] as Arg.CLI
        val endCircle = argList.args[1] as Arg.CLI
        val newGCircles = expressions.addMultiExpr(
            Expr.CircleExtrapolation(params, startCircle.index, endCircle.index),
        ).map { (it as? GCircle)?.upscale() }
        viewModel.createNewGCircles(newGCircles)
        partialArgList = argList.copyEmpty()
        viewModel.defaultExtrapolationParameters = DefaultExtrapolationParameters(params)
        objectModel.invalidate()
        viewModel.recordHistory()
    }

    context(viewModel: EditorViewModel)
    fun completePoint() {
        val argList = partialArgList ?: return
        require(argList.args.size == 1)
        when (val arg0 = argList.args[0] as Arg.Point) {
            is Arg.PointXY -> {
                val newPoint = arg0.toPoint()
                val ix = viewModel.createNewFreePoint(newPoint)
                selection = Selection(gCircles = listOf(ix))
                viewModel.recordHistory()
            } // it could have already been done from realized PSR.Eq, which results in Arg.Point.Index
            is Arg.PointIndex -> {
                val ix = arg0.index
                objectModel.updateStyle(ix) {
                    it.copy(isPhantom = false)
                }
                selection = Selection(gCircles = listOf(ix))
                objectModel.invalidate()
            }
            Arg.InfinitePoint -> {}
        }
        partialArgList = argList.copyEmpty()
    }

    context(viewModel: EditorViewModel)
    fun completeAngle() {
        val argList = partialArgList ?: return
        require(argList.args.size == 2)
        val startCircle = argList.args[0] as Arg.CLI
        val endCircle = argList.args[1] as Arg.CLI
        objectModel.measurers += Measurer.Angle.By2Circles(
            circle1 = startCircle.index,
            circle2 = endCircle.index,
            reverseCircle1 = false,
            reverseCircle2 = false,
            style = Measurer.Angle.Style(
                color = viewModel.currentColor,
            ),
        )
        partialArgList = argList.copyEmpty()
        objectModel.invalidate()
        viewModel.recordHistory()
    }

}
