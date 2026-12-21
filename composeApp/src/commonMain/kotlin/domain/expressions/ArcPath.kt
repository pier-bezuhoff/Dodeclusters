package domain.expressions

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import core.geometry.Circle
import core.geometry.CircleOrLine
import core.geometry.ConcreteArcPath
import core.geometry.Point
import domain.Ix
import domain.filterIndices
import domain.updated
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Blueprint for a dynamic path made of indices of specified [vertices] + [arcs]' midpoints */
@Immutable
@Serializable
@SerialName("ArcPath")
sealed interface ArcPath : Expr.Conformal.OneToOne {
    @Immutable
    @Serializable
    sealed interface Arc {
        /**
         * @property[sagittaRatio] see computeCircleBy2PointsAndSagittaRatio
         */
        @Serializable
        @SerialName("ArcBy2Points")
        data class By2Points(
            val sagittaRatio: Double,
        ) : Arc
        @Serializable
        @SerialName("ArcBy3Points")
        data class By3Points(
            val middlePointIndex: Ix,
        ) : Arc

        companion object {
            val LineSegment = By2Points(0.0)
        }
    }

    val vertices: List<Ix>
    val arcs: List<Arc>

    @Stable
    val midpoints: List<Ix?> get() =
        arcs.map { (it as? Arc.By3Points)?.middlePointIndex }
    @Stable
    val dependencies: Set<Ix> get() =
        vertices.toSet() + arcs.filterIsInstance<Arc.By3Points>().map { it.middlePointIndex }

    /** Looping arc-path */
    @Immutable
    @Serializable
    @SerialName("ClosedArcPath")
    data class Closed(
        override val vertices: List<Ix>,
        override val arcs: List<Arc>,
    ) : ArcPath {

        init {
            // Vertices - Edges + Faces = 2
            require(vertices.size - arcs.size + 2 == 2) {
                "${vertices.size} vertices, ${arcs.size} edges, 2 faces: impossible graph"
            }
            // 1 vertex, 1 looping edge is technically ok, but eh :/
        }
    }

    /** Non-looping arc-path */
    @Immutable
    @Serializable
    @SerialName("OpenArcPath")
    data class Open(
        override val vertices: List<Ix>,
        override val arcs: List<Arc>,
    ) : ArcPath {

        init {
            // Vertices - Edges + Faces = 2
            require(vertices.size - arcs.size + 1 == 2) {
                "${vertices.size} vertices, ${arcs.size} edges, 1 face: impossible graph"
            }
            // 1 vertex, no edges is ok
        }
    }
}

fun ArcPath.Arc.toCircleOrLine(
    start: Point,
    end: Point,
    objects: List<*>,
): CircleOrLine? = when(this) {
    // works for infinite points
    is ArcPath.Arc.By2Points -> {
        computeCircleBy2PointsAndSagittaRatio(
            SagittaRatioParameters(sagittaRatio),
            start, end
        )
    }
    is ArcPath.Arc.By3Points -> {
        val middle = objects[middlePointIndex] as? Point
        if (middle == null)
            null
        else
            computeCircleBy3Points(start, middle, end) as? CircleOrLine
    }
}

fun ArcPath.moveArcMidpoint(allObjects: List<*>, arcIndex: Int, midpoint: Point): ArcPath {
    require(arcs[arcIndex] is ArcPath.Arc.By2Points)
    val arcStartIx = vertices[arcIndex]
    val arcEndIx = vertices[(arcIndex + 1).mod(vertices.size)]
    val start = allObjects[arcStartIx] as? Point ?: return this
    val end = allObjects[arcEndIx] as? Point ?: return this
    val newCircle = computeCircleBy3Points(start, midpoint, end) as? Circle
    val newSagittaRatio =
        if (newCircle == null) 0.0
        else computeSagittaRatio(newCircle, start, end)
    return when (this) {
        is ArcPath.Closed ->
            copy(arcs = arcs.updated(arcIndex,
                ArcPath.Arc.By2Points(newSagittaRatio)
            ))
        is ArcPath.Open ->
            copy(arcs = arcs.updated(arcIndex,
                ArcPath.Arc.By2Points(newSagittaRatio)
            ))
    }
}

// for now we ignore inf-p vertices
private fun Any?.asFinitePoint(): Point? =
    if (this is Point && this.isFinite)
        this
    else
        null

fun ArcPath.toConcreteArcPath(objects: List<*>): ConcreteArcPath? {
    val realVertices = mutableListOf<Point>()
    val realArcs = mutableListOf<ConcreteArcPath.Arc>()
    // NOTE: null-null collapsed arcs are still present in concrete arc-paths
    when (this) {
        is ArcPath.Closed -> {
            var arcStart: Point? = null
            for (i in vertices.indices) {
                val vertex = objects[vertices[i]].asFinitePoint()
                val nextVertex = objects[vertices[(i + 1).mod(vertices.size)]].asFinitePoint()
                when (vertex) {
                    null -> {
                        if (arcStart != null && nextVertex != null) {
                            realArcs.add(ConcreteArcPath.Arc(null, null))
                        }
                    }
                    else -> {
                        realVertices.add(vertex)
                        when (nextVertex) {
                            null -> {
                                arcStart = vertex
                            }
                            else -> {
                                val arc = arcs[i]
                                val circleOrLine = arc.toCircleOrLine(vertex, nextVertex, objects)
                                val circle = circleOrLine as? Circle
                                realArcs.add(ConcreteArcPath.Arc(
                                    arcIndex = i,
                                    circleOrLine = circleOrLine,
                                    startAngle = circle?.calculateStartAngle(vertex) ?: 0.0,
                                    sweepAngle = circle?.calculateSweepAngle(vertex, nextVertex) ?: 0.0,
                                    freeMidpoint =
                                        if (arc is ArcPath.Arc.By2Points && circleOrLine is CircleOrLine)
                                            circleOrLine.pointInBetween(vertex, nextVertex)
                                        else null,
                                ))
                            }
                        }
                    }
                }
            }
            if (realArcs.size < realVertices.size)
                realArcs.add(ConcreteArcPath.Arc(null, null))
            if (realVertices.isEmpty())
                return null
            return ConcreteArcPath(
                vertices = realVertices,
                arcs = realArcs,
                isClosed = true,
            )
        }
        is ArcPath.Open -> {
            var arcStart: Point? = null
            for (i in vertices.indices) {
                val vertex = objects[vertices[i]].asFinitePoint()
                val nextVertex =
                    if (i == vertices.lastIndex)
                        null
                    else
                        objects[vertices[i + 1]].asFinitePoint()
                when (vertex) {
                    null -> {
                        if (arcStart != null && nextVertex != null) {
                            realArcs.add(ConcreteArcPath.Arc(null, null))
                        }
                    }
                    else -> {
                        realVertices.add(vertex)
                        when (nextVertex) {
                            null -> {
                                arcStart = vertex
                            }
                            else -> {
                                val arc = arcs[i]
                                val circleOrLine = arc.toCircleOrLine(vertex, nextVertex, objects)
                                val circle = circleOrLine as? Circle
                                realArcs.add(ConcreteArcPath.Arc(
                                    arcIndex = i,
                                    circleOrLine = circleOrLine,
                                    startAngle = circle?.calculateStartAngle(vertex) ?: 0.0,
                                    sweepAngle = circle?.calculateSweepAngle(vertex, nextVertex) ?: 0.0,
                                    freeMidpoint =
                                        if (arc is ArcPath.Arc.By2Points && circleOrLine is CircleOrLine)
                                            circleOrLine.pointInBetween(vertex, nextVertex)
                                        else null,
                                ))
                            }
                        }
                    }
                }
            }
            if (realVertices.isEmpty())
                return null
            return ConcreteArcPath(
                vertices = realVertices,
                arcs = realArcs,
                isClosed = false,
            )
        }
    }
}

fun ArcPath.copy(
    vertices: List<Ix> = this.vertices,
    arcs: List<ArcPath.Arc> = this.arcs,
): ArcPath = when (this) {
    is ArcPath.Closed -> copy(vertices = vertices, arcs = arcs)
    is ArcPath.Open -> copy(vertices = vertices, arcs = arcs)
}

inline fun ArcPath.reIndex(
    crossinline reIndexer: (Ix) -> Ix,
): ArcPath = when (this) {
    is ArcPath.Closed -> copy(
        vertices = vertices.map(reIndexer),
        arcs = arcs.map { arc ->
            when (arc) {
                is ArcPath.Arc.By2Points -> arc
                is ArcPath.Arc.By3Points -> arc.copy(
                    middlePointIndex = reIndexer(arc.middlePointIndex)
                )
            }
        }
    )
    is ArcPath.Open -> copy(
        vertices = vertices.map(reIndexer),
        arcs = arcs.map { arc ->
            when (arc) {
                is ArcPath.Arc.By2Points -> arc
                is ArcPath.Arc.By3Points -> arc.copy(
                    middlePointIndex = reIndexer(arc.middlePointIndex)
                )
            }
        }
    )
}

fun ArcPath.withoutPointsAt(indices: Set<Ix>): ArcPath? {
    if (indices.containsAll(vertices))
        return null
    return when (this) {
        is ArcPath.Closed -> {
            val deletedArcIndices = vertices.filterIndices { it in indices }.toSet()
            val newArcs: List<ArcPath.Arc> = arcs.mapIndexedNotNull { arcIndex, arc ->
                when {
                    // start is deleted -> delete arc
                    arcIndex in deletedArcIndices -> null
                    // end is deleted -> straighten
                    (arcIndex + 1).mod(vertices.size) in deletedArcIndices ->
                        ArcPath.Arc.LineSegment
                    else -> arc
                }
            }
            copy(
                vertices = vertices - indices,
                arcs = newArcs,
            )
        }
        is ArcPath.Open -> {
            val deletedArcIndices = vertices.filterIndices { it in indices }.toSet()
            val remainingArcIndices = vertices.filterIndices { it !in indices }
            val newArcs: List<ArcPath.Arc> = arcs.mapIndexedNotNull { arcIndex, arc ->
                when {
                    // start is deleted -> delete arc
                    arcIndex in deletedArcIndices -> null
                    // end is deleted -> if new start exists straighten else delete
                    (arcIndex + 1) in deletedArcIndices ->
                        if (remainingArcIndices.any { it > arcIndex + 1 })
                            ArcPath.Arc.LineSegment
                        else null
                    else -> arc
                }
            }
            copy(
                vertices = vertices - indices,
                arcs = newArcs,
            )
        }
    }
}