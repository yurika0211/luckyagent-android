package com.luckyagent.android.ui.graph

enum class BoardCardLod {
    DotOnly,
    CompactTitle,
    Full,
}

fun boardCardLod(widthPx: Float, heightPx: Float, density: Float = 1f): BoardCardLod {
    val safeDensity = density.coerceAtLeast(0.5f)
    val w = widthPx / safeDensity
    val h = heightPx / safeDensity
    return when {
        !w.isFinite() || !h.isFinite() || w < 72f || h < 38f -> BoardCardLod.DotOnly
        w < 130f || h < 68f -> BoardCardLod.CompactTitle
        else -> BoardCardLod.Full
    }
}

data class BoardRoutedEdge(
    val edge: BackgroundBoardEdge,
    val start: GraphPoint,
    val departureY: Float,
    val laneX: Float,
    val end: GraphPoint,
    val entryFromLeft: Boolean,
    val isTaskEdge: Boolean,
    val isRunning: Boolean,
    val waypoints: List<GraphPoint> = emptyList(),
)

private enum class BoardCorridor {
    Central,
    LeftOuter,
    RightOuter,
    DirectWorkerFan,
}

private data class PendingBoardEdge(
    val edge: BackgroundBoardEdge,
    val from: BackgroundBoardNode,
    val to: BackgroundBoardNode,
    val corridor: BoardCorridor,
    val entryFromLeft: Boolean,
    val isTaskEdge: Boolean,
    val isRunning: Boolean,
    val needsCorridorForWorker: Boolean,
)

private fun isRunningBoardStatus(status: String): Boolean = when (status.lowercase()) {
    "running", "in_progress", "busy", "active" -> true
    else -> false
}

/**
 * Assigns distinct orthogonal lanes across central `[266f..286f]` and outer `[-24f..-4f]` / `[556f..576f]`
 * corridors with bounded, non-wrapping `departureY` so parallel Task edges and multi-row
 * Blackboard->Worker edges never collide with cards or stack on a single spine.
 */
fun assignEdgeLanes(graph: BackgroundBoardGraph): List<BoardRoutedEdge> {
    if (graph.edges.isEmpty() || graph.nodes.isEmpty()) return emptyList()
    val nodeMap = graph.nodes.associateBy { it.id }
    val pending = graph.edges.mapNotNull { edge ->
        val from = nodeMap[edge.from] ?: return@mapNotNull null
        val to = nodeMap[edge.to] ?: return@mapNotNull null
        val isTaskEdge = to.kind == BackgroundNodeKind.Task
        val isRunning = !edge.historical && isRunningBoardStatus(to.status)
        if (!isTaskEdge) {
            val isMultiRowWorker = to.kind == BackgroundNodeKind.Worker && to.position.y > 230f
            val corridor = if (isMultiRowWorker) BoardCorridor.Central else BoardCorridor.DirectWorkerFan
            return@mapNotNull PendingBoardEdge(
                edge = edge,
                from = from,
                to = to,
                corridor = corridor,
                entryFromLeft = false,
                isTaskEdge = false,
                isRunning = isRunning,
                needsCorridorForWorker = isMultiRowWorker,
            )
        }
        val toCenterX = to.position.x + to.width / 2f
        val fromCenterX = from.position.x + from.width / 2f
        val centralBlockedByCard = to.position.x < 276f && (to.position.x + to.width) > 276f
        val unassigned = from.kind == BackgroundNodeKind.Blackboard
        val corridor = when {
            unassigned || centralBlockedByCard -> {
                if (from.kind == BackgroundNodeKind.Worker) {
                    if (fromCenterX <= 276f) BoardCorridor.LeftOuter else BoardCorridor.RightOuter
                } else {
                    if (toCenterX <= 276f) BoardCorridor.LeftOuter else BoardCorridor.RightOuter
                }
            }
            else -> BoardCorridor.Central
        }
        val entryFromLeft = when (corridor) {
            BoardCorridor.LeftOuter -> true
            BoardCorridor.RightOuter -> false
            BoardCorridor.Central -> toCenterX >= 276f
            BoardCorridor.DirectWorkerFan -> false
        }
        PendingBoardEdge(
            edge = edge,
            from = from,
            to = to,
            corridor = corridor,
            entryFromLeft = entryFromLeft,
            isTaskEdge = true,
            isRunning = isRunning,
            needsCorridorForWorker = false,
        )
    }

    // Track per-source ordering so departureY within [start.y + 4 .. start.y + 20] never wraps or collides.
    val bySource = pending.groupBy { it.edge.from }.mapValues { (_, list) ->
        list.sortedWith(compareBy<PendingBoardEdge> { it.edge.to })
    }
    val grouped = pending.groupBy { it.corridor }
    val laneAssigned = HashMap<BackgroundBoardEdge, BoardRoutedEdge>(pending.size)

    grouped.forEach { (corridor, items) ->
        val sorted = items.sortedWith(compareBy<PendingBoardEdge> { it.edge.from }.thenBy { it.edge.to })
        val count = sorted.size
        val range = when (corridor) {
            BoardCorridor.Central -> 266f to 286f
            BoardCorridor.LeftOuter -> -24f to -4f
            BoardCorridor.RightOuter -> 556f to 576f
            BoardCorridor.DirectWorkerFan -> 0f to 0f
        }
        sorted.forEachIndexed { index, item ->
            val start = GraphPoint(
                item.from.position.x + item.from.width / 2f,
                item.from.position.y + item.from.height,
            )
            val sourceSiblings = bySource[item.edge.from].orEmpty()
            val sourceIndex = sourceSiblings.indexOf(item).coerceAtLeast(0)
            val sourceCount = sourceSiblings.size.coerceAtLeast(1)

            if (!item.isTaskEdge && !item.needsCorridorForWorker) {
                val end = GraphPoint(
                    item.to.position.x + item.to.width / 2f,
                    item.to.position.y,
                )
                val span = (end.y - start.y).coerceAtLeast(16f)
                val departureY = start.y + span * 0.35f +
                    ((index - (count - 1) / 2f) * minOf(5f, span * 0.25f / count.coerceAtLeast(1)))
                val clampedDeparture = departureY.coerceIn(start.y + 6f, (end.y - 6f).coerceAtLeast(start.y + 6f))
                val waypoints = listOf(
                    start,
                    GraphPoint(start.x, clampedDeparture),
                    GraphPoint(end.x, clampedDeparture),
                    end,
                )
                laneAssigned[item.edge] = BoardRoutedEdge(
                    edge = item.edge,
                    start = start,
                    departureY = clampedDeparture,
                    laneX = end.x,
                    end = end,
                    entryFromLeft = false,
                    isTaskEdge = false,
                    isRunning = item.isRunning,
                    waypoints = waypoints,
                )
            } else if (!item.isTaskEdge && item.needsCorridorForWorker) {
                val (minX, maxX) = range
                val laneX = if (count == 1) {
                    (minX + maxX) / 2f
                } else {
                    minX + (maxX - minX) * index / (count - 1).toFloat()
                }
                val end = GraphPoint(
                    item.to.position.x + item.to.width / 2f,
                    item.to.position.y,
                )
                // Departure sits inside the blackboard -> row 0 gap (start.y = 164..228).
                val departureY = start.y + 8f + (sourceIndex + 1) * (36f / (sourceCount + 1))
                // Approach sits inside the 24f horizontal gap right above the target worker row.
                val approachOffset = if (end.x < 276f) 14f else 8f
                val approachY = (end.y - approachOffset).coerceAtLeast(departureY + 4f)
                val waypoints = listOf(
                    start,
                    GraphPoint(start.x, departureY),
                    GraphPoint(laneX, departureY),
                    GraphPoint(laneX, approachY),
                    GraphPoint(end.x, approachY),
                    end,
                )
                laneAssigned[item.edge] = BoardRoutedEdge(
                    edge = item.edge,
                    start = start,
                    departureY = departureY,
                    laneX = laneX,
                    end = end,
                    entryFromLeft = false,
                    isTaskEdge = false,
                    isRunning = item.isRunning,
                    waypoints = waypoints,
                )
            } else {
                val (minX, maxX) = range
                val laneX = if (count == 1) {
                    (minX + maxX) / 2f
                } else {
                    minX + (maxX - minX) * index / (count - 1).toFloat()
                }
                val endX = if (item.entryFromLeft) item.to.position.x else item.to.position.x + item.to.width
                val entryOffset = if (count <= 1) {
                    0f
                } else {
                    val step = minOf(4f, 36f / count)
                    (index - (count - 1) / 2f) * step
                }
                val end = GraphPoint(endX, item.to.position.y + item.to.height / 2f + entryOffset)
                // Strictly bounded inside [start.y + 4 .. start.y + 20] so edges never wrap or enter next worker row (24f gap).
                val departureY = (start.y + 4f + (sourceIndex + 1) * (16f / (sourceCount + 1)))
                    .coerceAtMost((end.y - 6f).coerceAtLeast(start.y + 4f))
                val waypoints = listOf(
                    start,
                    GraphPoint(start.x, departureY),
                    GraphPoint(laneX, departureY),
                    GraphPoint(laneX, end.y),
                    end,
                )
                laneAssigned[item.edge] = BoardRoutedEdge(
                    edge = item.edge,
                    start = start,
                    departureY = departureY,
                    laneX = laneX,
                    end = end,
                    entryFromLeft = item.entryFromLeft,
                    isTaskEdge = true,
                    isRunning = item.isRunning,
                    waypoints = waypoints,
                )
            }
        }
    }

    return graph.edges.mapNotNull { laneAssigned[it] }
}

/** Returns world-space orthogonal waypoints for rounded corner rendering. */
fun orthogonalRoundedPoints(route: BoardRoutedEdge): List<GraphPoint> {
    if (route.waypoints.isNotEmpty()) return route.waypoints
    return if (route.isTaskEdge) {
        listOf(
            route.start,
            GraphPoint(route.start.x, route.departureY),
            GraphPoint(route.laneX, route.departureY),
            GraphPoint(route.laneX, route.end.y),
            route.end,
        )
    } else {
        listOf(
            route.start,
            GraphPoint(route.start.x, route.departureY),
            GraphPoint(route.end.x, route.departureY),
            route.end,
        )
    }
}
