package com.luckyagent.android.ui.graph

import com.luckyagent.android.data.api.AutonomyDashboardResponse
import com.luckyagent.android.data.api.AutonomyTaskSummary
import com.luckyagent.android.data.api.AutonomyWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlackboardLaneRoutingTest {
    private fun segmentIntersectsBox(
        a: GraphPoint,
        b: GraphPoint,
        node: BackgroundBoardNode,
    ): Boolean {
        val left = node.position.x + 0.5f
        val right = node.position.x + node.width - 0.5f
        val top = node.position.y + 0.5f
        val bottom = node.position.y + node.height - 0.5f
        val minX = minOf(a.x, b.x)
        val maxX = maxOf(a.x, b.x)
        val minY = minOf(a.y, b.y)
        val maxY = maxOf(a.y, b.y)
        return maxX > left && minX < right && maxY > top && minY < bottom
    }

    @Test
    fun parallelWorkerTaskEdgesUseDistinctLanesAndStaggeredDepartures() {
        val dashboard = AutonomyDashboardResponse(
            started = true,
            workers = listOf(
                AutonomyWorker(id = "w1", state = "busy"),
                AutonomyWorker(id = "w2", state = "busy"),
            ),
        )
        val tasks = listOf(
            AutonomyTaskSummary(id = "t1", state = "in_progress", assignedTo = "w1"),
            AutonomyTaskSummary(id = "t2", state = "in_progress", assignedTo = "w1"),
            AutonomyTaskSummary(id = "t3", state = "ready", assignedTo = "w2"),
            AutonomyTaskSummary(id = "t4", state = "done", assignedTo = "w2"),
        )
        val graph = buildBackgroundBoardGraph(dashboard, tasks)
        val routes = assignEdgeLanes(graph)

        val centralTaskRoutes = routes.filter { it.isTaskEdge && it.edge.from.startsWith("worker:") }
        assertEquals(4, centralTaskRoutes.size)
        assertEquals(4, centralTaskRoutes.map { it.laneX }.distinct().size)
        assertTrue(centralTaskRoutes.all { it.laneX in 266f..286f })
        assertTrue(centralTaskRoutes.map { it.departureY }.distinct().size > 1)
    }

    @Test
    fun multiRowWorkersAvoidRow0CardCollisionsAndHeavyWorkerFanOutNeverWraps() {
        val dashboard = AutonomyDashboardResponse(
            started = true,
            workers = listOf(
                AutonomyWorker(id = "w0", state = "busy"),
                AutonomyWorker(id = "w1", state = "busy"),
                AutonomyWorker(id = "w2", state = "idle"),
                AutonomyWorker(id = "w3", state = "idle"),
            ),
        )
        val tasks = (1..7).map { i ->
            AutonomyTaskSummary(id = "t$i", state = "in_progress", assignedTo = "w0")
        }
        val graph = buildBackgroundBoardGraph(dashboard, tasks)
        val routes = assignEdgeLanes(graph)

        val w0 = graph.nodes.first { it.id == "worker:w0" }
        val w1 = graph.nodes.first { it.id == "worker:w1" }
        val w2 = graph.nodes.first { it.id == "worker:w2" }

        // Row 1 worker fan-in routes (Blackboard -> w2 / w3) must not cross row 0 worker boxes.
        val row1WorkerRoutes = routes.filter { it.edge.to == "worker:w2" || it.edge.to == "worker:w3" }
        assertEquals(2, row1WorkerRoutes.size)
        row1WorkerRoutes.forEach { route ->
            val pts = orthogonalRoundedPoints(route)
            assertEquals(6, pts.size)
            for (i in 0 until pts.lastIndex) {
                assertFalse(segmentIntersectsBox(pts[i], pts[i + 1], w0))
                assertFalse(segmentIntersectsBox(pts[i], pts[i + 1], w1))
            }
        }

        // >= 6 tasks sharing w0 must get strictly distinct laneX & departureY bounded inside w0..w2 gap.
        val w0TaskRoutes = routes.filter { it.edge.from == "worker:w0" && it.isTaskEdge }
        assertEquals(7, w0TaskRoutes.size)
        assertEquals(7, w0TaskRoutes.map { it.laneX }.distinct().size)
        assertEquals(7, w0TaskRoutes.map { it.departureY }.distinct().size)
        val gapTop = w0.position.y + w0.height
        val gapBottom = w2.position.y
        assertTrue(w0TaskRoutes.all { it.departureY > gapTop && it.departureY < gapBottom })
    }

    @Test
    fun unassignedTasksRouteThroughOuterCorridorsWithoutCentralCollision() {
        val dashboard = AutonomyDashboardResponse(
            started = true,
            workers = listOf(
                AutonomyWorker(id = "w1", state = "idle"),
                AutonomyWorker(id = "w2", state = "idle"),
            ),
        )
        val tasks = listOf(
            AutonomyTaskSummary(id = "u1", state = "ready"),
            AutonomyTaskSummary(id = "u2", state = "ready"),
            AutonomyTaskSummary(id = "u3", state = "ready"),
        )
        val graph = buildBackgroundBoardGraph(dashboard, tasks)
        val routes = assignEdgeLanes(graph).filter { it.isTaskEdge }

        assertEquals(3, routes.size)
        assertTrue(routes.any { it.laneX in -24f..-4f })
        assertTrue(routes.any { it.laneX in 556f..576f })
        routes.forEach { route ->
            val pts = orthogonalRoundedPoints(route)
            assertEquals(5, pts.size)
            assertEquals(route.start, pts.first())
            assertEquals(route.end, pts.last())
        }
    }

    @Test
    fun boardCardLodTransitionsCleanlyAcrossZoomThresholds() {
        assertEquals(BoardCardLod.DotOnly, boardCardLod(60f, 32f))
        assertEquals(BoardCardLod.DotOnly, boardCardLod(100f, 30f))
        assertEquals(BoardCardLod.CompactTitle, boardCardLod(110f, 56f))
        assertEquals(BoardCardLod.CompactTitle, boardCardLod(160f, 60f))
        assertEquals(BoardCardLod.Full, boardCardLod(180f, 96f))
    }
}

