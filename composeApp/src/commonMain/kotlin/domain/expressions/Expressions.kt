package domain.expressions

import domain.Ix
import domain.filterIndices
import domain.reindexingMap

/**
 * tier = 0: free object,
 *
 * tier = 1: depends only on free objects,
 *
 * ...
 *
 * tier = n+1: max dependency tier is n
 */
typealias Tier = Int
/** object with no dependencies */
internal const val FREE_TIER: Tier = 0
/** stub for yet-to-be-computed tier */
internal const val UNCALCULATED_TIER: Tier = -1
/** stub tier for forever-deleted object index */
internal const val ABANDONED_TIER: Tier = -2

// kotlin disallows type intersection E1 : E & F where E is generic
// hence this type mess
// see https://discuss.kotlinlang.org/t/current-intersection-type-options-in-kotlin/20903
/**
 * Class for managing expressions (~ AST controller)
 * @param[initialExpressions] pls include all possible [objects].indices as keys
 * @param[objects] reference to shared, *downscaled* mutable mirror-list of displayObjects
 * @param[EXPR] [Expr] subtype (eg [Expr.Conformal])
 * @param[EXPR_ONE_TO_ONE] [EXPR_ONE_TO_ONE] : [Expr.OneToOne], [EXPR_ONE_TO_ONE] : [EXPR] (eg [Expr.Conformal.OneToOne])
 * @param[EXPR_ONE_TO_MANY] [EXPR_ONE_TO_MANY] : [Expr.OneToMany], [EXPR_ONE_TO_MANY] : [EXPR] (eg [Expr.Conformal.OneToMany])
 * @param[R] core object type & expression result type (downscaled, eg [core.geometry.GCircle])
 */
@Suppress("UNCHECKED_CAST")
sealed class Expressions<EXPR : Expr, EXPR_ONE_TO_ONE : Expr.OneToOne, EXPR_ONE_TO_MANY : Expr.OneToMany, R : Any>(
    initialExpressions: Map<Ix, ExprOutput?>, // pls include all possible indices
    protected val objects: MutableList<R?>,
) {
    // for the [objects] nulls correspond to unrealized outputs of multi-functions
    // here nulls correspond to free objects
    // TODO: make it mutable list
    /**
     * object index -> its expression, `null` meaning "free" object
     *
     * `expressions.keys` == `objects.indices`
     */
    val expressions: MutableMap<Ix, ExprOutput?> = initialExpressions.toMutableMap()
    /**
     * parent index -> set of all its children with *direct* dependency, inversion of [Expr.args]
     *
     * NOTE: [parents2gluedIncidentPoints] has to be cleared each time we alter [children]
     */
    val children: MutableMap<Ix, Set<Ix>> = expressions
        .keys
        .associateWith { emptySet<Ix>() }
        .toMutableMap()
    /** Cache for looking up all glued/fully constrained incident point children by
     * a set of parents.
     * Cache should be cleared on [children] changes. */
    protected val parents2gluedIncidentPoints: MutableMap<Set<Ix>, Set<Ix>> = mutableMapOf()
    /** index -> tier */
    protected val ix2tier: MutableMap<Ix, Tier> = initialExpressions
        .keys
        .associateWith { UNCALCULATED_TIER } // stub
        .toMutableMap()
    /** tier -> indices */
    protected val tier2ixs: MutableList<Set<Ix>>

    val freeObjectsIndices: Set<Ix> get() = tier2ixs[FREE_TIER]

    init {
        require(objects.indices.toSet() == initialExpressions.keys) {
            "initialExpressions keys must coincide with objects.indices: ${initialExpressions.keys} == ${objects.indices.toSet()}, where objects = $objects, initialExpressions = $initialExpressions"
        }
        computeTiers() // computes ix2tier
        tier2ixs = ix2tier
            .entries
            .groupBy { (_, t) -> t }
            .mapValues { (_, v) -> v.map { it.key } }
            .entries
            .sortedBy { (t, _) -> t }
            .map { (_, ixs) -> ixs.toSet() }
            .toMutableList()
        expressions
            .entries
            .forEach { (ix, expression) ->
                expression?.expr?.let { expr ->
                    expr.args.forEach { parentIx ->
                        children[parentIx] = children.getOrElse(parentIx) { emptySet() } + ix
                    }
                }
            }
    }

    @Suppress("NOTHING_TO_INLINE")
    inline operator fun get(index: Ix): ExprOutput? =
        expressions[index]

    /**
     * Updates object classification index-lists, based on expression, or if it's null, type
     */
    abstract fun updateObjectTypeAt(index: Ix, obj: R? = null)

    abstract fun objectDeletedAt(index: Ix)

    protected abstract fun Expr.evaluate(
        objects: List<R?>
    ): List<R?>

    /**
     * @param[multiExpressionCache] cache used to store multi-output `List<R?>`
     * of [Expr.OneToMany]
     */
    protected fun ExprOutput.evaluateWithCache(
        multiExpressionCache: MutableMap<EXPR_ONE_TO_MANY, List<R?>>
    ): R? = when (this) {
        is ExprOutput.Just ->
            expr.evaluate(objects).firstOrNull()
        is ExprOutput.OneOf -> {
            val results = multiExpressionCache.getOrPut(expr as EXPR_ONE_TO_MANY) {
                expr.evaluate(objects)
            }
            results.getOrNull(outputIndex)
        }
    }

    protected fun calculateNextIndex(): Ix =
        expressions.keys.maxOfOrNull { it + 1 } ?: 0

    /** append an empty expression and return its index */
    fun addFree(): Ix {
        val ix = calculateNextIndex()
        expressions[ix] = null
        children[ix] = emptySet()
        ix2tier[ix] = FREE_TIER
        // no need to clear glued cache
        if (tier2ixs.isEmpty())
            tier2ixs.add(setOf(ix))
        else
            tier2ixs[FREE_TIER] = tier2ixs[FREE_TIER] + ix
        return ix
    }

    protected fun setChildren(index: Ix, expr: Expr) {
        expr.args.forEach { parentIx ->
            children[parentIx] = children.getOrElse(parentIx) { emptySet() } + index
        }
    }

    protected fun setTier(index: Ix, tier: Tier) {
        ix2tier[index] = tier
        if (tier < tier2ixs.size) {
            tier2ixs[tier] = tier2ixs[tier] + index
        } else { // no hopping over tiers, we good
            tier2ixs.add(setOf(index))
        }
    }

    /** don't forget to upscale the result afterwards! */
    fun addSoloExpr(expr: EXPR_ONE_TO_ONE): R? {
        val ix = calculateNextIndex()
        expressions[ix] = ExprOutput.Just(expr as Expr.OneToOne) as ExprOutput
        setChildren(ix, expr)
        val tier = computeTier(ix, expr as EXPR)
        setTier(ix, tier)
        parents2gluedIncidentPoints.clear()
        val result = (expr as EXPR).evaluate(objects)
        println("$ix -> $expr -> $result")
        updateObjectTypeAt(ix)
        return result.firstOrNull()
    }

    /** don't forget to upscale the result afterwards! */
    fun addMultiExpression(exprOutput: ExprOutput.OneOf): R? {
        val expr = exprOutput.expr
        val result = (expr as EXPR).evaluate(objects)[exprOutput.outputIndex]
        val ix = calculateNextIndex()
        val tier = computeTier(ix, expr)
        expressions[ix] = exprOutput as ExprOutput
        setChildren(ix, expr)
        setTier(ix, tier)
        parents2gluedIncidentPoints.clear()
        println("$ix -> $exprOutput -> $result")
        updateObjectTypeAt(ix)
        return result
    }

    /** don't forget to upscale the result afterwards!
     * @return trajectory of results
     */
    fun addMultiExpr(expr: EXPR_ONE_TO_MANY): List<R?> {
        val result0 = (expr as EXPR).evaluate(objects)
        val isPeriodic = isExprPeriodic(expr)
        val result = // small hack to avoid duplicating the original object
            if (isPeriodic && result0.isNotEmpty())
                result0.dropLast(1)
            else result0
        val ix0 = calculateNextIndex()
        val tier = computeTier(ix0, expr)
        val resultSize = result.size
        repeat(resultSize) { outputIndex ->
            val ix = ix0 + outputIndex
            expressions[ix] = ExprOutput.OneOf(expr, outputIndex)
            setChildren(ix, expr)
            setTier(ix, tier)
            updateObjectTypeAt(ix)
        }
        parents2gluedIncidentPoints.clear()
        println("$ix0:${ix0+result.size} -> $expr -> $result")
        return result
    }

    /** Used in [addMultiExpr] to avoid creating the last object in 360-rotation-like
     * operation which would duplicate the original target object */
    protected abstract fun isExprPeriodic(expr: EXPR_ONE_TO_MANY): Boolean

    fun findExpr(expr: EXPR?): List<Ix> {
        return expressions.entries
            .filter { (_, e) -> e?.expr == expr }
            .map { it.key }
    }

    /** The new node still inherits its previous children */
    fun changeToFree(index: Ix) {
        if (expressions[index] != null) {
            expressions[index]?.let { previousExpr ->
                previousExpr.expr.args.forEach { parentIx ->
                    children[parentIx] = (children[parentIx] ?: emptySet()) - index
                }
            }
            expressions[index] = null
            val previousTier = ix2tier[index] ?: UNCALCULATED_TIER
            if (previousTier != UNCALCULATED_TIER) {
                tier2ixs[previousTier] = tier2ixs[previousTier] - index
            }
            tier2ixs[FREE_TIER] = tier2ixs[FREE_TIER] + index
            ix2tier[index] = FREE_TIER
            recomputeChildrenTiers(index)
            parents2gluedIncidentPoints.clear()
            updateObjectTypeAt(index)
        }
    }

    /** The new node still inherits its previous children. Call using ObjectModel from
     * the outside */
    fun changeExpr(index: Ix, newExprOutput: ExprOutput): R? {
        expressions[index]?.let { previousExpr ->
            previousExpr.expr.args.forEach { parentIx ->
                children[parentIx] = (children[parentIx] ?: emptySet()) - index
            }
        }
        val previousTier = ix2tier[index]!!
        tier2ixs[previousTier] = tier2ixs[previousTier] - index
        ix2tier[index] = UNCALCULATED_TIER
        expressions[index] = newExprOutput
        setChildren(index, newExprOutput.expr)
        val tier = computeTier(index)
        setTier(index, tier)
        recomputeChildrenTiers(index)
        parents2gluedIncidentPoints.clear()
        val result = (newExprOutput.expr as EXPR).evaluate(objects)
//        println("change $ix -> $newExpr -> $result")
        updateObjectTypeAt(index)
        return result.firstOrNull()
    }

    private fun getChildrenOfArc(index: Ix, arcIndex: Int): List<Ix> =
        children[index]?.filter { childIx ->
            when (val expr = expressions[childIx]?.expr) {
                is Expr.ArcPathIncidence ->
                    expr.parameters.arcIndex == arcIndex
                is Expr.ArcPathArcMidpoint ->
                    expr.parameters.arcIndex == arcIndex
                else -> false
            }
        } ?: emptyList()

    /** @param[changedIndices] indices of arc-paths, changed as a result of deletion */
    data class DeletionResult(
        val allDeletedIndices: Set<Ix>,
        val changedIndices: Set<Ix> = emptySet(),
    )

    /** if [arcPath] is left with >2 vertices after deletions, we
     * delete things dependent on its now-deleted arcs and reindex those
     * dependent on the other arcs,
     * otherwise mark the arc-path for deletion */
    private fun deleteArcPathVertices(
        arcPathIndex: Ix,
        arcPath: ArcPath,
        deleted: Set<Ix>,
        newDeleted: MutableSet<Ix>,
        changed: MutableSet<Ix>,
    ) {
        /** indices of deleted vertices within ConcreteArcPath.vertices */
        val deletedVertices = arcPath.vertices.filterIndices { ix ->
            ix in deleted // deleted contains lvl
        }
        if (arcPath.vertices.size - deletedVertices.size >= 2) {
            val deletedArcs = deletedVertices.flatMap { i ->
                if (arcPath is ArcPath.Closed) {
                    listOf((i - 1).mod(arcPath.arcs.size), i)
                } else if (i == 0) {
                    if (arcPath.vertices.size == 1)
                        emptyList()
                    else
                        listOf(i)
                } else if (i == arcPath.vertices.lastIndex) {
                    listOf(i - 1)
                } else {
                    listOf(i - 1, i)
                }
            }.toSet() + arcPath.arcs.filterIndices { arc ->
                when (arc) {
                    is ArcPath.Arc.By2Points -> false
                    is ArcPath.Arc.By3Points -> arc.middlePointIndex in deleted
                }
            }
            val deletedArcChildren = deletedArcs.flatMap { arcIndex ->
                getChildrenOfArc(arcPathIndex, arcIndex)
            }
            val leftoverArcs = arcPath.arcs.indices - deletedArcs
            val reindexing = reindexingMap(
                arcPath.vertices.indices,
                deletedVertices.toSet()
            )
            for (arcIndex in leftoverArcs) {
                // note that we use vertex reindexing instead of arcs
                val newArcIndex = reindexing[arcIndex] ?: continue
                for (ix in getChildrenOfArc(arcPathIndex, arcIndex)) {
                    when (val e = expressions[ix]?.expr) {
                        is Expr.ArcPathIncidence ->
                            expressions[ix] = ExprOutput.Just(
                                e.copy(
                                    parameters = e.parameters.copy(
                                        arcIndex = newArcIndex
                                    )
                                )
                            )
                        is Expr.ArcPathArcMidpoint ->
                            expressions[ix] = ExprOutput.Just(
                                e.copy(
                                    parameters = e.parameters.copy(
                                        arcIndex = newArcIndex
                                    )
                                )
                            )
                        else -> {}
                    }
                }
            }
            changed.add(arcPathIndex)
            newDeleted.addAll(deletedArcChildren)
        } else {
            newDeleted.add(arcPathIndex)
        }
    }

    /** @return (all deleted indices, indices changed as the result of this deletion) */
    private fun expandDeletionToChildren(
        indicesToBeDeleted: List<Ix>
    ): DeletionResult {
        val deleted = indicesToBeDeleted.toMutableSet()
        val changed = mutableSetOf<Ix>()
        var lvl = indicesToBeDeleted.toSet()
        // transitive children-of lvl expansion
        while (lvl.isNotEmpty()) {
            val newLvl = mutableSetOf<Ix>()
            for (deletedIndex in lvl) {
                val childrenOfDeleted = children[deletedIndex]
                if (childrenOfDeleted != null) {
                    for (childIndex in childrenOfDeleted) {
                        when (val expr = expressions[childIndex]?.expr) {
                            // hardcoding ts is faux pas
                            is ArcPath -> {
                                // an arc-path is deleted only when it has less than 2 vertices left
                                deleteArcPathVertices(
                                    childIndex, expr,
                                    deleted, newLvl, changed
                                )
                            }
                            else -> {
                                newLvl.add(childIndex)
                            }
                        }
                    }
                }
            }
            lvl = newLvl
            deleted += lvl
        }
        return DeletionResult(deleted, changed)
    }

    /**
     * Delete [indices] nodes and all of their children from the [ConformalExpressions] by
     * setting [expressions]`[...] = null` and clearing [children], [ix2tier], [tier2ixs].
     *
     * [forceUpdate] changedIndices (these are altered arc-paths with >=2 vertices left)
     * @return (all the deleted nodes indices, all changed indices (arc-paths))
     * */
    fun deleteNodes(indices: List<Ix>): DeletionResult {
        val (deleted, changed) = expandDeletionToChildren(indices)
        for (deletedIndex in deleted) {
            expressions[deletedIndex] = null // we methodically :=null instead of deletion
            children.remove(deletedIndex)
            ix2tier[deletedIndex] = ABANDONED_TIER
            objectDeletedAt(deletedIndex)
        }
        for (changedIndex in changed) {
            when (val expr = expressions[changedIndex]?.expr) {
                is ArcPath -> {
                    expressions[changedIndex] = ExprOutput.Just(
                        expr.withoutPointsAt(deleted)!!
                    )
                }
                else -> {}
            }
        }
        for ((parentIx, childIxs) in children) {
            children[parentIx] = childIxs - deleted
        }
        tier2ixs.forEachIndexed { tier, tiered ->
            tier2ixs[tier] = tiered - deleted
        }
        parents2gluedIncidentPoints.clear()
        return DeletionResult(deleted, changed)
    }

    /**
     * Recursively re-evaluates expressions given that [changed]/parents have changed
     * and updates [objects] (except [excluded])
     *
     * NOTE: don't forget to sync `displayObjects` with [objects] at returned indices
     * @return all affected/child indices that were altered by [update] (excluding [changed]),
     * sorted by tier
     */
    fun update(
        changed: Set<Ix>,
        excluded: Set<Ix> = emptySet(),
        // deltas (translation, rotation, scaling) to apply to immediate carried objects
    ): List<Ix> {
        val changedTransitive = mutableSetOf<Ix>()
        var lvl = changed.toList() // MAYBE: make this a set
        while (lvl.isNotEmpty()) {
            lvl = lvl.flatMap { children[it] ?: emptySet() }
            changedTransitive += lvl
        }
        // we assume that changedIxs are up-to-date
        val toBeUpdated = (changedTransitive - changed - excluded)
            .sortedBy { ix2tier[it] }
        val cache: MutableMap<EXPR_ONE_TO_MANY, List<R?>> = mutableMapOf()
        for (ix in toBeUpdated) {
            // children always have non-null expressions
            objects[ix] = expressions[ix]?.evaluateWithCache(cache)
        }
        return toBeUpdated
    }

    /** Force update [indices] and their dependents
     * @return all updated/changed indices, including [indices] */
    fun forceUpdate(indices: Set<Ix>): List<Ix> {
        val toBeUpdated = indices.sortedBy { ix2tier[it] }
        val cache: MutableMap<EXPR_ONE_TO_MANY, List<R?>> = mutableMapOf()
        for (ix in toBeUpdated) {
            // children always have non-null expressions
            objects[ix] = expressions[ix]?.evaluateWithCache(cache)
        }
        val changedDependents = update(indices)
        return toBeUpdated + changedDependents
    }

    fun getAllChildren(parents: Set<Ix>): Set<Ix> {
        val allChildren = mutableSetOf<Ix>()
        var lvl = parents.toList()
        while (lvl.isNotEmpty()) {
            lvl = lvl.flatMap { children[it] ?: emptySet() }
            allChildren += lvl
        }
        return allChildren - parents
    }

    /**
     * Re-evaluates all expressions and write them to [objects]
     *
     * NOTE: don't forget to sync all `displayObjects` with [objects]
     */
    fun reEval() {
        val cache = mutableMapOf<EXPR_ONE_TO_MANY, List<R?>>()
        val deps = tier2ixs.drop(1) // no need to calc for tier 0
        for (ixs in deps) {
            for (ix in ixs) {
                expressions[ix]?.let { expression ->
                    objects[ix] = expression.evaluateWithCache(cache)
                }
            }
        }
    }

    fun sortedByTier(indices: List<Ix>): List<Ix> =
        indices.sortedBy { ix2tier[it] }

    /** Copies those expressions whose dependencies are also in [sourceIndices].
     * REQUIRES all used object to have been added already. Additionally requires
     * [sourceIndices] to be SORTED in a way that a parent comes before its
     * child (e.g. via [sortedByTier]) */
    fun copyExpressionsWithDependencies(sourceIndices: List<Ix>) {
        val sources = sourceIndices.toSet()
        val oldSize = expressions.size
        val source2new = sourceIndices.mapIndexed { i, sourceIndex ->
            sourceIndex to (oldSize + i)
        }.toMap()
        for (sourceIndex in sourceIndices) {
            val e = expressions[sourceIndex]
            // copy an expression if all its dependencies/parents are also copied
            if (e != null && e.expr.args.all { it in sources }) {
                val newExpr = e.expr.reIndex { oldIx -> source2new[oldIx]!! }
                when (e) {
                    is ExprOutput.Just ->
                        addSoloExpr(newExpr as EXPR_ONE_TO_ONE)
                    is ExprOutput.OneOf ->
                        addMultiExpression(ExprOutput.OneOf(newExpr as EXPR_ONE_TO_MANY, e.outputIndex))
                }
            } else {
                addFree()
            }
        }
    }

    /**
     * @param[accidentallyDeletedIndices] indices of dependent objects, whose parents were removed
     * @param[accidentallyChangedIndices] indices of dependent arc-paths, whose points were removed
     */
    data class ExprAdjustmentResult<R>(
        val occupiedIndices: List<Ix>,
        val reservedIndices: List<Ix>,
        val results: List<R?>,
        val accidentallyDeletedIndices: Set<Ix> = emptySet(),
        val accidentallyChangedIndices: Set<Ix> = emptySet(),
    )

    /**
     * Change [Parameters] of all outputs of a given [Expr.OneToMany] to the one in [newExpr].
     * Assumption: old expr and [newExpr] are of the same type.
     * @param[occupiedIndices] indices of all [ExprOutput.OneOf] of the given expression
     * @param[reservedIndices] all indices that were ever used to hold results of the expr. They
     * must start with [occupiedIndices], and then potentially contain `null`-ed indices.
     * @return updated ([occupiedIndices], [reservedIndices], updated objects at new
     * occupied indices (to be set))
     */
    fun adjustMultiExpr(
        newExpr: EXPR_ONE_TO_MANY,
        occupiedIndices: List<Ix>,
        reservedIndices: List<Ix>,
    ): ExprAdjustmentResult<R> {
        if (occupiedIndices.isEmpty()) // idk why it can happen but i had witnessed it
            return ExprAdjustmentResult(emptyList(), reservedIndices, emptyList())
        var newReservedIndices = reservedIndices
        val results0 = (newExpr as EXPR).evaluate(objects)
        val isPeriodic = isExprPeriodic(newExpr)
        val results = // small hack to avoid duplicating the original object
            if (isPeriodic && results0.isNotEmpty())
                results0.dropLast(1)
            else results0
        val newSize = results.size
        val sizeIncrease = newSize - occupiedIndices.size
        var accidentallyDeleted = emptySet<Ix>()
        var accidentallyChanged = emptySet<Ix>()
        val newOccupiedIndices: List<Ix>
        if (sizeIncrease > 0) {
            val sizeOverflow = newSize - reservedIndices.size
            if (sizeOverflow > 0) {
                newReservedIndices = newReservedIndices +
                    (expressions.size until (expressions.size + sizeOverflow))
            }
            val addedIndices = newReservedIndices.take(newSize).drop(occupiedIndices.size)
            for (parentIx in newExpr.args) {
                children[parentIx] = (children[parentIx] ?: emptySet()) + addedIndices
            }
            val tier = ix2tier[occupiedIndices.first()]!!
            tier2ixs[tier] = tier2ixs[tier] + addedIndices
            for (ix in addedIndices)
                ix2tier[ix] = tier
            newOccupiedIndices = occupiedIndices + addedIndices
        } else if (sizeIncrease == 0) {
            newOccupiedIndices = occupiedIndices
        } else {
            val excessIndices = occupiedIndices.drop(newSize)
            val accidents = deleteNodes(excessIndices)
            accidentallyDeleted = accidents.allDeletedIndices - excessIndices.toSet()
            accidentallyChanged = accidents.changedIndices
            newOccupiedIndices = occupiedIndices.take(newSize)
        }
        for (i in results.indices) {
            val ix = newOccupiedIndices[i]
            expressions[ix] = ExprOutput.OneOf(newExpr, outputIndex = i)
            updateObjectTypeAt(ix)
        }
        parents2gluedIncidentPoints.clear()
        return ExprAdjustmentResult(
            newOccupiedIndices, newReservedIndices, results,
            accidentallyDeletedIndices = accidentallyDeleted,
            accidentallyChangedIndices = accidentallyChanged,
        )
    }

    /**
     * tier 0 = free from deps, tier 1 = all deps are tier 0 at max...
     * tier k = all deps are tier (k-1) at max
     *
     * results in filling [ix2tier]
     **/
    private fun computeTiers() {
        for (ix in expressions.keys) {
            if (ix2tier[ix] == UNCALCULATED_TIER) {
                ix2tier[ix] = computeTier(ix)
            }
        }
    }

    /**
     * You must either supply [expr0] or set `expressions[ix]` BEFORE calling this
     */
    protected fun computeTier(ix: Ix, expr0: EXPR? = null): Tier {
        val expr: EXPR? = expr0 ?: expressions[ix]?.expr as? EXPR
        return if (expr == null) {
            FREE_TIER
        } else {
            val argTiers = mutableSetOf<Tier>()
            val args = expr.args
            for (subArg in args) {
                val t = ix2tier[subArg] ?: UNCALCULATED_TIER
                val tier: Tier
                if (t == UNCALCULATED_TIER) {
                    tier = computeTier(subArg)
                    ix2tier[subArg] = tier
                } else {
                    tier = t
                }
                argTiers.add(tier)
            }
            if (args.isEmpty())
                println("WARNING: $expr has empty args!?")
            1 + (argTiers.maxOrNull() ?: -1)
        }
    }

    fun getAllChildren(parentIx: Ix): Set<Ix> {
        val directChildren = children[parentIx] ?: emptySet()
        val stack: ArrayDeque<Ix> = ArrayDeque(directChildren)
        val visited = mutableSetOf<Ix>()
        while (stack.isNotEmpty()) {
            val ix = stack.removeLast()
            val unexplored = visited.add(ix)
            if (unexplored) {
                children[ix]?.let { nextChildren ->
                    nextChildren.filterTo(stack) { it !in visited }
                }
            }
        }
        return visited
    }

    /**
     * call AFTER changing parent expression & tier
     */
    private fun recomputeChildrenTiers(parentIx: Ix) {
        val childs = getAllChildren(parentIx)
        for (child in childs) {
            val tier = ix2tier[child] ?: UNCALCULATED_TIER
            if (tier != UNCALCULATED_TIER) {
                tier2ixs[tier] = tier2ixs[tier] - child
            }
            ix2tier[child] = UNCALCULATED_TIER
        }
        for (child in childs) {
            val tier = computeTier(child)
            ix2tier[child] = tier
            if (tier < tier2ixs.size)
                tier2ixs[tier] = tier2ixs[tier] + child
            else
                tier2ixs.add(setOf(child))
        }
    }

    private fun getIncidentChildren(carrierIndex: Ix): Set<Ix>? =
        children[carrierIndex]
            ?.filter { expressions[it]?.expr is Expr.Incidence }
            ?.toSet()

    // MAYBE: for performance, preemptively populate the cache somehow (after clearing)
    fun getGluedIncidentPoints(parents: Set<Ix>): Set<Ix> {
        val cached = parents2gluedIncidentPoints[parents]
        if (cached != null)
            return cached
        val tieredParents: Map<Tier, Set<Ix>> = parents
            .groupBy { ix2tier[it]!! }
            .mapValues { it.value.toSet() }
        val accumulatedParents = mutableSetOf<Ix>()
        var parentsOfThisTier: Set<Ix> = emptySet()
        var glued: Set<Ix> = emptySet()
        val gluedIncidentPoints = mutableSetOf<Ix>()
        for (tier in tier2ixs.indices) {
            parentsOfThisTier = (tieredParents[tier] ?: emptySet()) + glued
            if (parentsOfThisTier.isEmpty())
                continue
            accumulatedParents += parentsOfThisTier
            glued = parentsOfThisTier
                .flatMap { parent -> children[parent] ?: emptySet() }
//                .distinct()
                .filter { child ->
                    expressions[child]?.expr?.args?.all { arg -> arg in accumulatedParents } == true
                }.toSet()
            gluedIncidentPoints += glued.filter { child ->
                expressions[child]?.expr is Expr.Incidence && objects[child] != null
            }
        }
        parents2gluedIncidentPoints[parents] = gluedIncidentPoints
        return gluedIncidentPoints
    }

    /** For each incident point in [incidentPointIndices] project it onto its
     * carrier and set order appropriate to its present position. Should be used
     * after manually transforming the incident points. */
    abstract fun adjustIncidentPointExpressions(
        incidentPointIndices: Collection<Ix> = expressions.keys
    )

    @Suppress("NOTHING_TO_INLINE")
    inline fun getImmediateParents(childIx: Ix): List<Ix> =
        expressions[childIx]?.expr?.args.orEmpty()

    fun getAllParents(childs: List<Ix>): Set<Ix> {
        val directParents = mutableSetOf<Ix>()
        for (child in childs) {
            directParents += getImmediateParents(child)
        }
        val stack: ArrayDeque<Ix> = ArrayDeque(directParents)
        val visited = mutableSetOf<Ix>()
        while (stack.isNotEmpty()) {
            val ix = stack.removeLast()
            val unexplored = visited.add(ix)
            if (unexplored) {
                // removing filter slows it down, idk why
                getImmediateParents(ix).filterTo(stack) { it !in visited }
            }
        }
        return visited
    }

    fun findExistingIntersectionIndices(intersectorIndex1: Ix, intersectorIndex2: Ix): List<Ix> {
        // find points that are incident to both
        return expressions.keys.filter { pointIndex ->
            pointIndex != intersectorIndex1 && pointIndex != intersectorIndex2 &&
            testDependentIncidence(pointIndex, intersectorIndex1) &&
            testDependentIncidence(pointIndex, intersectorIndex2)
        }
    }

    abstract fun testDependentIncidence(pointIndex: Ix, carrierIndex: Ix): Boolean
}