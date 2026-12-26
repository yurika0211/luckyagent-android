package com.luckyagent.android.data.openui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenUiCatalogTest {
    @Test
    fun keepCatalogDropsUnknownTypes() {
        val delta = OpenUiDelta(
            treeId = "t1",
            nodes = listOf(
                OpenUiNode(id = "a", type = "Table", props = JsonObject(mapOf("columns" to JsonPrimitive("n")))),
                OpenUiNode(id = "b", type = "Carousel"),
            ),
        ).keepCatalog()
        assertEquals(1, delta.nodes.size)
        assertEquals("Table", delta.nodes[0].type)
    }

    @Test
    fun restoresClosedTreeFromStoredToolArguments() {
        val args = """
            {"tree":{"state":"complete","tree_id":"t1","nodes":[{"id":"a","type":"List","props":{"items":["x"]}}]}}
        """.trimIndent()

        val tree = openUiTreeFromToolArguments(args)

        assertEquals("t1", tree?.treeId)
        assertEquals("List", tree?.nodes?.single()?.type)
    }

    @Test
    fun ignoresHalfStreamedTreeInHistory() {
        val args = """{"tree":{"state":"streaming","nodes":[{"id":"a","type":"Table"}]}}"""
        assertEquals(null, openUiTreeFromToolArguments(args))
    }

    @Test
    fun ignoresMalformedToolArguments() {
        assertEquals(null, openUiTreeFromToolArguments("not json"))
        assertEquals(null, openUiTreeFromToolArguments(null))
        assertEquals(null, openUiTreeFromToolArguments("""{"tree":{"state":"complete","nodes":[]}}"""))
    }

    @Test
    fun cjkColumnIsWiderThanALatinLengthEstimate() {
        val cell = "咖啡因"
        val units = openUiDisplayUnits(cell)
        val width = openUiColumnWidthDp(listOf(listOf(cell)), 0)

        assertTrue(units > cell.length)
        assertEquals(units * 8 + 16, width)
        assertTrue(width > cell.length * 8 + 16)
    }

    @Test
    fun tableGridReportsRemainingAndShowsAllWhenExpanded() {
        val rows = (1..10).joinToString(",") { """["饮品$it","$it"]""" }
        val json = Json { ignoreUnknownKeys = true }
        val props = json.parseToJsonElement(
            """{"columns":["饮品","咖啡因"],"rows":[$rows]}""",
        ).jsonObject
        val node = OpenUiNode(id = "t", type = "Table", props = props)
        val (clipped, extra) = node.tableGrid()
        assertEquals(2, extra)
        assertEquals(9, clipped.size)
        val (full, none) = node.tableGrid(OpenUiTableExpandedRows)
        assertEquals(0, none)
        assertEquals(11, full.size)
        assertEquals(listOf("饮品10", "10"), full.last())
    }

    @Test
    fun listItemsReportsRemainingAndShowsAllWhenExpanded() {
        val json = Json { ignoreUnknownKeys = true }
        val labels = (1..14).joinToString(",") { """{"label":"项$it"}""" }
        val props = json.parseToJsonElement("""{"items":[$labels]}""").jsonObject
        val node = OpenUiNode(id = "l", type = "List", props = props)
        val (clipped, extra) = node.listItems()
        assertEquals(2, extra)
        assertEquals(12, clipped.size)
        val (full, none) = node.listItems(OpenUiListExpandedItems)
        assertEquals(0, none)
        assertEquals(14, full.size)
    }

    @Test
    fun actionsWithoutPolicyFieldAreSendable() {
        val json = Json { ignoreUnknownKeys = true }
        val node = json.decodeFromString<OpenUiNode>(
            """{"id":"a","type":"Actions","props":{"items":[{"id":"x","label":"绿茶"}]}}""",
        )
        assertEquals("inspect", node.policy)
        assertTrue(node.canSendAction())
        assertTrue(node.copy(policy = "mutate").canSendAction())
        assertTrue(node.copy(policy = "action").canSendAction())
        assertFalse(node.copy(type = "List").canSendAction())
    }

    @Test
    fun actionItemsReportRemainingAndShowAllWhenExpanded() {
        val labels = (1..6).map { "选项$it" }
        val (clipped, extra) = openUiActionItems(labels)
        assertEquals(4, clipped.size)
        assertEquals(2, extra)
        val (full, none) = openUiActionItems(labels, OpenUiActionExpandedItems)
        assertEquals(0, none)
        assertEquals(labels, full)
    }

    @Test
    fun tableGridJoinsHeaderAndClipsBody() {
        val json = Json { ignoreUnknownKeys = true }
        val props = json.parseToJsonElement(
            """{"columns":["饮品","咖啡因"],"rows":[["红茶","47-95 mg"],["咖啡","80-200 mg"]]}""",
        ).jsonObject
        val (grid, extra) = OpenUiNode(id = "t", type = "Table", props = props).tableGrid()
        assertEquals(listOf("饮品", "咖啡因"), grid[0])
        assertEquals(listOf("红茶", "47-95 mg"), grid[1])
        assertEquals(0, extra)
        assertEquals(3, grid.size)
    }

    @Test
    fun mapTilesUseWebMercator() {
        // lon -180 is the left edge of tile 0. lon 0 at z=1 is the boundary of tile 1.
        // lat 0 at z=1 is tile y 1. lon just under 180 is the last tile.
        assertEquals(0.0, openUiLonToTileX(-180.0, 1), 0.0001)
        assertEquals(1.0, openUiLonToTileX(0.0, 1), 0.0001)
        assertEquals(1.0, openUiLatToTileY(0.0, 1), 0.0001)
        val last = openUiLonToTileX(179.9, 2)
        assertTrue(last > 3.0 && last < 4.0)
        val one = openUiMapTiles(listOf(OpenUiMapPoint("这里", 39.9, 116.4)))
        assertTrue(one.isNotEmpty())
        assertTrue(one.all { it.z == 12 && it.url.startsWith("https://tile.openstreetmap.org/12/") })
        val far = openUiMapTiles(
            listOf(
                OpenUiMapPoint("西", 37.7, -122.4),
                OpenUiMapPoint("东", 35.6, 139.7),
            ),
        )
        assertTrue(far.isNotEmpty())
        assertTrue(far.map { it.z }.distinct().single() < 12)
        assertTrue(far.map { it.x }.distinct().size > 1 || far.map { it.y }.distinct().size > 1)
        assertTrue(far.size <= 16)
        assertTrue(openUiMapTiles(listOf(OpenUiMapPoint("无名", null, null))).isEmpty())
    }

    @Test
    fun mapPointsReadNameAndCoordinates() {
        val json = Json { ignoreUnknownKeys = true }
        val props = json.parseToJsonElement(
            """{"points":[{"name":"望京","lat":39.99,"lng":116.48},{"label":"只写了名字"}]}""",
        ).jsonObject
        val points = OpenUiNode(id = "m", type = "Map", props = props).mapPoints()
        assertEquals("望京", points[0].name)
        assertEquals(39.99, points[0].lat)
        assertEquals(116.48, points[0].lng)
        assertEquals("只写了名字", points[1].name)
        assertEquals(null, points[1].lat)
    }

    @Test
    fun listItemsReadsLabelsAndClips() {
        val json = Json { ignoreUnknownKeys = true }
        val props = json.parseToJsonElement(
            """{"items":[{"label":"红茶"},{"text":"咖啡"},"水"]}""",
        ).jsonObject
        val (items, extra) = OpenUiNode(id = "l", type = "List", props = props).listItems(maxItems = 2)
        assertEquals(listOf("红茶", "咖啡"), items)
        assertEquals(1, extra)
    }

    @Test
    fun headingAndCaptionPreferTitleThenName() {
        val json = Json { ignoreUnknownKeys = true }
        val titled = OpenUiNode(
            id = "n",
            type = "Chart",
            props = json.parseToJsonElement("""{"title":"咖啡因","caption":"每杯"}""").jsonObject,
        )
        assertEquals("咖啡因", titled.heading())
        assertEquals("每杯", titled.caption())
        val named = OpenUiNode(id = "n", type = "Map", props = json.parseToJsonElement("""{"name":"望京"}""").jsonObject)
        assertEquals("望京", named.heading())
        assertNull(named.caption())
    }

    @Test
    fun chartSeriesReadsNamedValues() {
        val json = Json { ignoreUnknownKeys = true }
        val props = json.parseToJsonElement(
            """{"kind":"bar","series":[{"name":"咖啡因","values":[47,95]}]}""",
        ).jsonObject
        val series = OpenUiNode(id = "c", type = "Chart", props = props).chartSeries()
        assertEquals("咖啡因", series.single().name)
        assertEquals(listOf(47f, 95f), series.single().values)
    }

    @Test
    fun chartKindFallsBackToBar() {
        assertEquals("bar", openUiChartKind("", 3, 10f))
        assertEquals("bar", openUiChartKind("柱", 3, 10f))
        assertEquals("bar", openUiChartKind("折线", 3, 10f))
        assertEquals("bar", openUiChartKind("foo", 3, 10f))
        assertEquals("line", openUiChartKind("line", 3, 10f))
        assertEquals("area", openUiChartKind("AREA", 3, 10f))
        assertEquals("scatter", openUiChartKind("SCATTER", 3, 10f))
        assertEquals("bar", openUiChartKind("散点", 3, 10f))
        assertEquals("pie", openUiChartKind("pie", 6, 10f))
        assertEquals("bar", openUiChartKind("pie", 7, 10f))
        assertEquals("bar", openUiChartKind("pie", 3, 0f))
        assertEquals("bar", openUiChartKind("pie", 3, -1f))
    }

    @Test
    fun chartWindowKeepsTheLastPoints() {
        val values = (1..10).map { it.toFloat() }
        val labels = (1..10).map { "第$it" }
        val (windowed, names) = openUiChartWindow(values, labels, 3)
        assertEquals(listOf(8f, 9f, 10f), windowed)
        assertEquals(listOf("第8", "第9", "第10"), names)
        val (all, allNames) = openUiChartWindow(values, labels, 0)
        assertEquals(values, all)
        assertEquals(labels, allNames)
    }

    @Test
    fun chartHitPicksTheSeriesUnderTheTap() {
        val bars = listOf(listOf(1f, 2f), listOf(3f, 4f))
        assertEquals(1 to 1, openUiChartHit("bar", 2, 2, 0.8f, 0.5f, bars))
        val lines = listOf(listOf(10f), listOf(0f))
        assertEquals(0 to 0, openUiChartHit("line", 2, 1, 0.2f, 0.05f, lines))
        assertEquals(1 to 0, openUiChartHit("area", 2, 1, 0.2f, 0.95f, lines))
        val pie = openUiChartHit("pie", 1, 3, 0.5f, 0.1f, listOf(listOf(1f, 1f, 1f)))
        assertEquals(0, pie?.first)
        val scatter = listOf(listOf(0f, 10f), listOf(10f, 0f))
        assertEquals(1 to 0, openUiChartHit("scatter", 2, 2, 0.02f, 0.05f, scatter))
        assertEquals(0 to 1, openUiChartHit("scatter", 2, 2, 0.98f, 0.05f, scatter))
        val reversed = listOf(listOf(0f, 10f))
        val reversedX = listOf(listOf(100f, 0f))
        assertEquals(0 to 1, openUiChartHit("scatter", 1, 2, 0.02f, 0.05f, reversed, reversedX))
        assertEquals(0 to 0, openUiChartHit("scatter", 1, 2, 0.98f, 0.95f, reversed, reversedX))
    }

    @Test
    fun chartApplyValuesAreWindowAndKindStrings() {
        assertEquals(mapOf("window" to "4", "kind" to "scatter"), openUiChartApplyValues(4, "scatter"))
        assertEquals(mapOf("window" to "0", "kind" to "bar"), openUiChartApplyValues(-2, " BAR "))
        assertEquals(
            mapOf("window" to "3", "kind" to "mix", "start" to "2"),
            openUiChartApplyValues(3, "mix", start = 2),
        )
        assertFalse(openUiChartApplyValues(4, "bar").containsKey("start"))
    }

    @Test
    fun seriesKindStaysOnTheWhitelist() {
        val json = Json { ignoreUnknownKeys = true }
        val props = json.parseToJsonElement(
            """{"series":[
                {"name":"柱","kind":"bar","values":[1,2]},
                {"name":"右","kind":"LINE","yAxis":"right","values":[3]},
                {"name":"丢","kind":"折线","yAxis":"left","values":[4]}
            ]}""",
        ).jsonObject
        val series = OpenUiNode(id = "c", type = "Chart", props = props).chartSeries()
        assertEquals("bar", series[0].kind)
        assertEquals("left", series[0].yAxis)
        assertEquals("line", series[1].kind)
        assertEquals("right", series[1].yAxis)
        assertNull(series[2].kind)
        assertEquals("left", series[2].yAxis)
        assertNull(openUiSeriesKind("饼"))
        assertNull(openUiSeriesKind(null))
    }

    @Test
    fun mixUsesSeriesKindAndIsolatesPie() {
        assertEquals(listOf("bar", "bar"), openUiMixKinds("mix", "bar", listOf("bar", null)))
        assertEquals(listOf("bar", "line"), openUiMixKinds("mix", "line", listOf("bar", null)))
        assertEquals(listOf("line", "line"), openUiMixKinds("line", "bar", listOf("bar", "scatter")))
        assertEquals(listOf("pie"), openUiMixKinds("mix", "line", listOf("bar", "pie")))
        assertEquals(listOf("pie"), openUiMixKinds("pie", "bar", listOf("line", "bar")))
        assertEquals("bar", openUiChartKind(openUiMixKinds("mix", "pie", listOf("pie")).single(), sliceCount = 7, sum = 10f))
        assertEquals("bar", openUiChartKind(openUiMixKinds("pie", "bar", listOf("line")).single(), sliceCount = 3, sum = 0f))
    }

    @Test
    fun mixHitPrefersTheBarSlot() {
        val values = listOf(listOf(1f, 4f), listOf(9f, 0f))
        val kinds = listOf("bar", "line")
        assertEquals(0 to 0, openUiChartMixHit(kinds, 2, 0.2f, 0.9f, values))
        assertEquals(1 to 1, openUiChartMixHit(kinds, 2, 0.95f, 0.95f, values))
    }

    @Test
    fun brushBecomesStartAndCount() {
        assertEquals(1 to 3, openUiChartBrush(3, 1, 8))
        assertEquals(0 to 1, openUiChartBrush(-4, 0, 5))
        assertEquals(4 to 1, openUiChartBrush(9, 9, 5))
        assertEquals(0 to 0, openUiChartBrush(1, 2, 0))
    }

    @Test
    fun tableSortCyclesNumericAndCjk() {
        val grid = listOf(
            listOf("名", "数"),
            listOf("丙", "10"),
            listOf("甲", "2"),
            listOf("乙", "2.5"),
        )
        val numeric = openUiTableSort(grid, headerRow = true, column = 1, mode = OpenUiTableSortMode.Asc)
        assertEquals(listOf("名", "数"), numeric.first())
        assertEquals(listOf("甲", "乙", "丙"), numeric.drop(1).map { it[0] })
        val desc = openUiTableSort(grid, headerRow = true, column = 0, mode = OpenUiTableSortMode.Desc)
        assertEquals(listOf("乙", "甲", "丙"), desc.drop(1).map { it[0] })
        val asc = openUiTableSort(grid, headerRow = true, column = 0, mode = OpenUiTableSortMode.Asc)
        assertEquals(listOf("丙", "甲", "乙"), asc.drop(1).map { it[0] })
        assertEquals(grid, openUiTableSort(grid, headerRow = true, column = 0, mode = OpenUiTableSortMode.None))
        assertEquals(OpenUiTableSortMode.Asc, openUiTableSortCycle(OpenUiTableSortMode.None))
        assertEquals(OpenUiTableSortMode.Desc, openUiTableSortCycle(OpenUiTableSortMode.Asc))
        assertEquals(OpenUiTableSortMode.None, openUiTableSortCycle(OpenUiTableSortMode.Desc))
        val item = buildJsonObject {
            put("label", "甲")
            put("detail", "展开")
        }
        assertEquals("展开", openUiListDetail(item, "甲"))
        assertNull(openUiListDetail(buildJsonObject { put("label", "甲") }, "甲"))
    }

    @Test
    fun chartPointsReadExplicitPairsOrIndexes() {
        val json = Json { ignoreUnknownKeys = true }
        val props = json.parseToJsonElement(
            """{"series":[{"name":"点","points":[{"x":1,"y":2},{"x":3,"value":4}]},{"name":"序","values":[8,9]}]}""",
        ).jsonObject
        val series = OpenUiNode(id = "c", type = "Chart", props = props).chartSeries()
        assertEquals(listOf(OpenUiChartPoint(1f, 2f), OpenUiChartPoint(3f, 4f)), openUiChartPoints(series[0].values, series[0].xs))
        assertEquals(listOf(OpenUiChartPoint(0f, 8f), OpenUiChartPoint(1f, 9f)), openUiChartPoints(series[1].values))
    }

    @Test
    fun chartReadoutJoinsLabelSeriesValueAndUnit() {
        assertEquals("周二 · 咖啡因 95 mg", openUiChartReadout("周二", "咖啡因", 95f, "mg"))
        assertEquals("咖啡因 12.5", openUiChartReadout("", "咖啡因", 12.5f, ""))
    }

    @Test
    fun chartRangeReadsOptionalControl() {
        val json = Json { ignoreUnknownKeys = true }
        val props = json.parseToJsonElement(
            """{"controls":[{"id":"n","type":"range","min":1,"max":10,"step":1,"value":4}]}""",
        ).jsonObject
        val range = OpenUiNode(id = "c", type = "Chart", props = props).chartRange()
        assertEquals("n", range?.id)
        assertEquals(4f, range?.value)
        assertNull(OpenUiNode(id = "c", type = "Chart").chartRange())
    }

    @Test
    fun chartContractKeepsDataReadOnlyAndTeachingEditable() {
        val json = Json { ignoreUnknownKeys = true }
        val data = json.parseToJsonElement(
            """{"chart_id":"c1","schema_version":2,"data_version":4,"mode":"data","data_source":"metrics","editable":true,"binding_note":"横轴是日期","fields":[{"role":"x","type":"date","value":"day","agent_filled":true,"options":["day","hour"]},{"role":"filter","value":"no"}]}""",
        ).jsonObject
        val contract = OpenUiNode(id = "node", type = "Chart", props = data).chartContract()
        assertEquals("c1", contract?.chartId)
        assertEquals("data", contract?.mode)
        assertFalse(contract?.editable == true)
        assertEquals(1, contract?.fields?.size)
        assertEquals("横轴", contract?.fields?.single()?.label)
        assertEquals(listOf("day", "hour"), contract?.fields?.single()?.optionsFor("date"))
        assertEquals(emptyList<String>(), contract?.fields?.single()?.optionsFor("number"))

        val draft = contract!!.draft().withField("x", "hour").withPoint(1, 9f)
        assertEquals("hour", draft.fields["x"])
        assertNull(draft.point)
        val action = draft.toAction("tree", "node", "act-1")
        assertEquals("observe", action?.operation)
        assertEquals(4L, action?.dataVersion)
        assertEquals("act-1", action?.actionId)
        assertFalse(action?.values?.containsKey("point_index") == true)
    }

    @Test
    fun teachingDraftKeepsPointUntilApplyAndRejectsBadContracts() {
        val json = Json { ignoreUnknownKeys = true }
        val teaching = json.parseToJsonElement(
            """{"mode":"teaching","schema_version":1,"data_version":1}""",
        ).jsonObject
        val contract = OpenUiNode(id = "lesson", type = "Chart", props = teaching).chartContract()
        assertEquals("teaching", contract?.mode)
        assertTrue(contract?.editable == true)
        val draft = contract!!.draft().withPoint(2, 3.5f)
        assertEquals("2", draft.applyValues()["point_index"])
        assertEquals("apply", draft.toAction("t", "lesson", "a")?.operation)

        val badMode = json.parseToJsonElement("""{"mode":"other"}""").jsonObject
        assertNull(OpenUiNode(id = "c", type = "Chart", props = badMode).chartContract())
        val noSource = json.parseToJsonElement("""{"mode":"data","schema_version":1,"data_version":1}""").jsonObject
        assertNull(OpenUiNode(id = "c", type = "Chart", props = noSource).chartContract())
        assertEquals("legacy", OpenUiNode(id = "old", type = "Chart").chartContract()?.chartId?.let { "legacy" })
    }

    @Test
    fun chartFailureKeepsTheLastPictureAndTheRejectedDraft() {
        val json = Json { ignoreUnknownKeys = true }
        val accepted = json.parseToJsonElement(
            """{"chart_id":"trend","schema_version":1,"data_version":4,"mode":"teaching","fields":[{"role":"x","type":"date","value":"day","options":["day","hour"]}]}""",
        ).jsonObject
        val contract = OpenUiNode(id = "chart", type = "Chart", props = accepted).chartContract()!!
        val rejected = contract.draft().withField("x", "not-a-field")
        val screen = OpenUiChartScreen(chart = contract, draft = rejected, phase = "complete")
            .loading()
            .failed("字段不匹配")
        assertEquals(4L, screen.chart.dataVersion)
        assertEquals("day", screen.chart.fields.single().value)
        assertEquals("not-a-field", screen.draft?.fields?.get("x"))
        assertEquals("error", screen.phase)
        assertEquals("字段不匹配", screen.message)
        assertTrue(screen.canEdit)
        val next = json.parseToJsonElement(
            """{"chart_id":"trend","schema_version":1,"data_version":5,"mode":"teaching","fields":[{"role":"x","type":"date","value":"hour","options":["day","hour"]}]}""",
        ).jsonObject
        val published = screen.accepted(OpenUiNode(id = "chart", type = "Chart", props = next).chartContract()!!)
        assertEquals(5L, published.chart.dataVersion)
        assertEquals("hour", published.chart.fields.single().value)
        assertNull(published.draft)
        assertEquals("complete", published.phase)
        assertFalse(published.loading().canEdit)
    }

    @Test
    fun serverFailureReopensTheFormOnTheLastChart() {
        val json = Json { ignoreUnknownKeys = true }
        val accepted = json.parseToJsonElement(
            """{"chart_id":"trend","schema_version":1,"data_version":4,"mode":"teaching","fields":[{"role":"x","type":"date","value":"day","options":["day","hour"]}]}""",
        ).jsonObject
        val contract = OpenUiNode(id = "chart", type = "Chart", props = accepted).chartContract()!!
        val typed = contract.draft().withField("x", "not-a-field")
        val sameTree = OpenUiDelta(treeId = "t", state = "complete", nodes = listOf(OpenUiNode(id = "chart", type = "Chart", props = accepted)))
        val waiting = OpenUiChartScreen(chart = contract, draft = typed, phase = "complete").loading()
        val failed = waiting.onServerFrame(sameTree, "字段组合不匹配")
        assertEquals("error", failed.phase)
        assertEquals("字段组合不匹配", failed.message)
        assertEquals(4L, failed.chart.dataVersion)
        assertEquals("day", failed.chart.fields.single().value)
        assertEquals("not-a-field", failed.draft?.fields?.get("x"))
        assertTrue(failed.canEdit)
        assertNotNull(failed.draft?.toAction("t", "chart", "again"))
        val unrelated = waiting.onServerFrame(sameTree, null)
        assertEquals("loading", unrelated.phase)
        assertNull(chartApplyErrorFor("other-turn", "act-1", "字段组合不匹配"))
        assertEquals("字段组合不匹配", chartApplyErrorFor("act-1", "act-1", "字段组合不匹配"))
        assertEquals("字段组合不匹配", chartApplyErrorFor(null, "act-1", " 字段组合不匹配 "))
    }

    @Test
    fun parseDeltaFromWireJson() {
        val json = Json { ignoreUnknownKeys = true }
        val el = json.parseToJsonElement(
            """{"tree_id":"t1","state":"complete","nodes":[{"id":"a","type":"List","props":{"items":["x"]}}]}""",
        )
        val delta = el.asOpenUiDelta()
        assertEquals("t1", delta?.treeId)
        assertEquals("List", delta?.nodes?.single()?.type)
        assertTrue(delta?.nodes?.single()?.props?.containsKey("items") == true)
    }

    @Test
    fun pieHitRejectsCornersOutsideCircleAndSupportsRightAxisAndMixScatter() {
        val pieSlices = listOf(listOf(1f, 1f, 2f))
        assertNull(openUiChartHit("pie", 1, 3, 0.05f, 0.05f, pieSlices))
        assertEquals(0 to 0, openUiChartHit("pie", 1, 3, 0.55f, 0.25f, pieSlices))
        assertEquals(0 to 2, openUiChartHit("pie", 1, 3, 0.25f, 0.50f, pieSlices))

        val dualValues = listOf(listOf(1000f, 0f), listOf(0f, 10f))
        val yAxes = listOf("left", "right")
        assertEquals(1 to 1, openUiChartHit("line", 2, 2, 0.85f, 0.08f, dualValues, yAxes = yAxes))

        val mixKinds = listOf("scatter", "line")
        val mixValues = listOf(listOf(2f, 9f), listOf(8f, 1f))
        val mixXs = listOf(listOf(10f, 90f), emptyList())
        assertEquals(0 to 1, openUiChartMixHit(mixKinds, 2, 0.88f, 0.12f, mixValues, mixXs))
    }

    @Test
    fun htmlAndWebWidgetCatalogAndSandboxHelpersWork() {
        val json = Json { ignoreUnknownKeys = true }
        val delta = json.parseToJsonElement(
            """
            {
              "tree_id": "t_html",
              "state": "waiting_input",
              "nodes": [
                {
                  "id": "h1",
                  "type": "Html",
                  "policy": "inspect",
                  "props": {
                    "html": "<p>teaching</p>",
                    "base_url": "https://example.test/reports/a.html",
                    "allow_external_images": true
                  }
                },
                {
                  "id": "w1",
                  "type": "WebWidget",
                  "policy": "mutate",
                  "props": {
                    "markup": "<div id='w'></div>",
                    "data_patch": { "step": 1 },
                    "initial_state": { "draft": "x" }
                  }
                },
                {
                  "id": "ro",
                  "type": "Html",
                  "policy": "readonly",
                  "props": { "html": "<p>ro</p>" }
                }
              ]
            }
            """.trimIndent(),
        ).asOpenUiDelta()!!
        assertEquals(3, delta.nodes.size)
        val h1 = delta.nodes[0]
        assertTrue(h1.isHtmlSandbox())
        assertEquals("<p>teaching</p>", h1.htmlSource())
        assertEquals("https://example.test/reports/a.html", h1.htmlBaseUrl())
        assertTrue(h1.htmlAllowExternalImages())
        assertTrue(h1.canSendSandboxAction())
        assertFalse(h1.canSendAction())

        val w1 = delta.nodes[1]
        assertTrue(w1.isHtmlSandbox())
        assertEquals("<div id='w'></div>", w1.htmlSource())
        assertEquals("1", w1.htmlDataPatch()?.jsonObject?.get("step")?.toString())
        assertEquals("\"x\"", w1.htmlInitialState()?.jsonObject?.get("draft")?.toString())
        assertTrue(w1.canSendSandboxAction())
        assertFalse(w1.canSendAction())

        val ro = delta.nodes[2]
        assertFalse(ro.canSendSandboxAction())
    }

    @Test
    fun mergePatchShallowMergesPropsAndPreservesUntouchedHtml() {
        val base = """
            {
              "tree_id": "t_patch",
              "state": "waiting_input",
              "nodes": [
                {
                  "id": "w1",
                  "type": "WebWidget",
                  "policy": "mutate",
                  "props": {
                    "title": "实验",
                    "html": "<div id='root'>keep me</div>",
                    "data_patch": { "step": 1 }
                  }
                },
                {
                  "id": "a1",
                  "type": "Actions",
                  "props": {
                    "variant": "quick_reply",
                    "items": [{ "id": "ok", "label": "继续" }]
                  }
                }
              ]
            }
        """.trimIndent().let { Json.parseToJsonElement(it).asOpenUiDelta()!! }

        val patch = """
            {
              "tree_id": "t_patch",
              "state": "complete",
              "patch": true,
              "nodes": [
                {
                  "id": "w1",
                  "type": "WebWidget",
                  "props": {
                    "html": null,
                    "data_patch": { "step": 2 }
                  }
                },
                {
                  "id": "a1",
                  "type": "Actions",
                  "props": {
                    "selected_id": "ok"
                  }
                }
              ]
            }
        """.trimIndent().let { Json.parseToJsonElement(it).asOpenUiDelta()!! }

        val merged = base.mergePatch(patch)
        assertFalse(merged.patch)
        assertEquals("complete", merged.state)
        val mergedWidget = merged.nodes[0]
        assertEquals("<div id='root'>keep me</div>", mergedWidget.htmlSource())
        assertEquals("实验", mergedWidget.heading())
        assertEquals("mutate", mergedWidget.policy)
        assertEquals("2", mergedWidget.htmlDataPatch()?.jsonObject?.get("step")?.toString())
        val mergedActions = merged.nodes[1]
        assertEquals("ok", mergedActions.actionsPreselectedId())
        assertEquals("quick_reply", mergedActions.actionsVariant())
        assertTrue(mergedActions.actionsSingleUse())
    }

    @Test
    fun mergePatchPreservesReadonlyPolicyAndRejectsMalformedPatchFieldSafely() {
        val readonlyBase = """
            {
              "tree_id": "t_ro",
              "state": "complete",
              "nodes": [
                {
                  "id": "h1",
                  "type": "Html",
                  "policy": "readonly",
                  "props": { "html": "<p>locked</p>", "data_patch": { "v": 1 } }
                }
              ]
            }
        """.trimIndent().let { Json.parseToJsonElement(it).asOpenUiDelta()!! }

        val patchWithoutPolicy = """
            {
              "tree_id": "t_ro",
              "state": "complete",
              "patch": true,
              "nodes": [
                {
                  "id": "h1",
                  "type": "Html",
                  "props": { "data_patch": { "v": 2 } }
                }
              ]
            }
        """.trimIndent().let { Json.parseToJsonElement(it).asOpenUiDelta()!! }

        val merged = readonlyBase.mergePatch(patchWithoutPolicy)
        assertEquals("readonly", merged.nodes.single().policy)
        assertFalse(merged.nodes.single().canSendSandboxAction())
        assertEquals("<p>locked</p>", merged.nodes.single().htmlSource())
        assertEquals("2", merged.nodes.single().htmlDataPatch()?.jsonObject?.get("v")?.toString())

        listOf("""{"bad":1}""", """[1,2]""", "123", "null").forEach { rawPatch ->
            val delta = Json.parseToJsonElement(
                """{"tree_id":"t_mal","state":"complete","patch":$rawPatch,"nodes":[{"id":"h1","type":"Html","props":{"html":"<p>ok</p>"}}]}""",
            ).asOpenUiDelta()
            assertNotNull(delta)
            assertFalse(delta!!.patch)
        }
    }

    @Test
    fun parseWebWidgetActionValidatesLimitsAndExtractsStructuredPayload() {
        val parsed = parseWebWidgetAction(
            rawJson = """{"widget_id":"quiz","values":{"answer":"B"},"payload":{"attempt":2,"tags":["http"]},"operation":"submit","action_id":"act-9"}""",
            treeId = "t_quiz",
            defaultWidgetId = "fallback",
        )
        assertNotNull(parsed)
        assertEquals("t_quiz", parsed?.treeId)
        assertEquals("quiz", parsed?.widgetId)
        assertEquals(mapOf("answer" to "B"), parsed?.values)
        assertEquals("submit", parsed?.operation)
        assertEquals("act-9", parsed?.actionId)
        assertEquals("2", parsed?.payload?.jsonObject?.get("attempt")?.toString())

        val implicitPayload = parseWebWidgetAction(
            rawJson = """{"choice":"A","confidence":0.9}""",
            treeId = "t_quiz",
            defaultWidgetId = "quiz",
        )
        assertEquals("quiz", implicitPayload?.widgetId)
        assertEquals("\"A\"", implicitPayload?.payload?.jsonObject?.get("choice")?.toString())

        assertNull(parseWebWidgetAction("not json", "t_quiz", "quiz"))
        assertNull(parseWebWidgetAction("[1,2,3]", "t_quiz", "quiz"))
        assertNull(parseWebWidgetAction("{}", "t_quiz", ""))
        assertNull(parseWebWidgetAction("{\"a\":\"" + "x".repeat(20_000) + "\"}", "t_quiz", "quiz", maxChars = 16_384))
    }

    @Test
    fun actionsConvergenceAndInteractiveRules() {
        assertFalse(openUiActionsInteractive("streaming", isHistoricalTurn = false, selectedId = null, singleUse = false, inFlight = false))
        assertFalse(openUiActionsInteractive("complete", isHistoricalTurn = true, selectedId = null, singleUse = false, inFlight = false))
        assertFalse(openUiActionsInteractive("complete", isHistoricalTurn = false, selectedId = null, singleUse = false, inFlight = true))
        assertFalse(openUiActionsInteractive("complete", isHistoricalTurn = false, selectedId = "ok", singleUse = true, inFlight = false))
        assertTrue(openUiActionsInteractive("complete", isHistoricalTurn = false, selectedId = "ok", singleUse = false, inFlight = false))
        assertTrue(openUiActionsInteractive("waiting_input", isHistoricalTurn = false, selectedId = null, singleUse = true, inFlight = false))
    }

    @Test
    fun allSixCanonicalOpenUiFixturesParseAndMergeCleanly() {
        val fixtures = listOf(
            "01_teaching.json",
            "02_entertainment.json",
            "03_game.json",
            "04_novel.json",
            "05_dynamic_logic.json",
            "06_external_image_annotation.json",
        )
        fixtures.forEach { name ->
            val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream("openui_fixtures/$name")) {
                "Missing fixture $name"
            }
            val raw = stream.bufferedReader().use { it.readText() }
            val json = Json { ignoreUnknownKeys = true }
            val root = json.parseToJsonElement(raw).jsonObject
            if (name == "04_novel.json" || name == "05_dynamic_logic.json") {
                val frames = (root["frames"] as kotlinx.serialization.json.JsonArray).mapNotNull { it.asOpenUiDelta() }
                assertTrue("Expected multi-frame sequence in $name", frames.size >= 2)
                val converged = frames.drop(1).fold(frames.first()) { acc, next -> acc.mergePatch(next) }
                assertEquals("complete", converged.state)
                assertTrue(converged.nodes[0].htmlSource().isNotBlank())
                assertNotNull(converged.nodes[1].actionsPreselectedId())
                assertEquals("mutate", converged.nodes[0].policy)
            } else {
                val delta = root.asOpenUiDelta()
                assertNotNull("Fixture $name failed to parse", delta)
                assertTrue("Fixture $name had no catalog nodes", delta!!.nodes.isNotEmpty())
                if (name == "06_external_image_annotation.json") {
                    assertTrue(delta.nodes.first().htmlAllowExternalImages())
                }
            }
        }
    }

    @Test
    fun nodeKeyDataPatchShadowingAndActionItemsHandleNullsAndFallbacks() {
        assertNotEquals(openUiNodeKey("t1", "n1"), openUiNodeKey("t1", "n2"))
        assertNotEquals(openUiNodeKey("a:b", "c"), openUiNodeKey("a", "b:c"))

        val shadowedNode = OpenUiNode(
            id = "w1",
            type = "WebWidget",
            props = Json.parseToJsonElement(
                """{"data_patch":null,"dataPatch":null,"data":{"step":9},"initial_state":null,"initialState":{"draft":"hi"}}""",
            ).jsonObject,
        )
        assertEquals("9", shadowedNode.htmlDataPatch()?.jsonObject?.get("step")?.toString())
        assertEquals("\"hi\"", shadowedNode.htmlInitialState()?.jsonObject?.get("draft")?.toString())

        val base = OpenUiDelta(
            treeId = "t_alias",
            state = "waiting_input",
            nodes = listOf(
                OpenUiNode(
                    id = "w1",
                    type = "WebWidget",
                    props = Json.parseToJsonElement("""{"html":"<p>hi</p>","data_patch":{"step":1}}""").jsonObject,
                ),
            ),
        )
        val patchWithCamel = OpenUiDelta(
            treeId = "t_alias",
            state = "complete",
            patch = true,
            nodes = listOf(
                OpenUiNode(
                    id = "w1",
                    type = "WebWidget",
                    props = Json.parseToJsonElement("""{"data_patch":null,"dataPatch":{"step":2}}""").jsonObject,
                ),
            ),
        )
        val merged = base.mergePatch(patchWithCamel)
        assertEquals("2", merged.nodes.single().htmlDataPatch()?.jsonObject?.get("step")?.toString())
        assertFalse(merged.nodes.single().props.containsKey("data_patch"))

        val actionsNode = OpenUiNode(
            id = "act",
            type = "Actions",
            props = Json.parseToJsonElement(
                """{"items":[{"id":null,"label":"第一项","description":{"bad":1}},{"label":"第二项","selected":true},{"id":""},42,null]}""",
            ).jsonObject,
        )
        val parsedActions = actionsNode.actionItems()
        assertEquals(
            listOf(
                OpenUiActionItem(id = "act:0", label = "第一项", hint = "", selected = false),
                OpenUiActionItem(id = "act:1", label = "第二项", hint = "", selected = true),
            ),
            parsedActions,
        )
        assertEquals("act:1", actionsNode.actionsPreselectedId())
    }

    @Test
    fun htmlSourceInitialStateAndAllowActionsSupportAllAliases() {
        val fromSource = OpenUiNode(
            id = "h1",
            type = "Html",
            props = Json.parseToJsonElement("""{"source":"<p>src</p>","state":{"tab":2},"allowActions":false}""").jsonObject,
        )
        assertEquals("<p>src</p>", fromSource.htmlSource())
        assertEquals("2", fromSource.htmlInitialState()?.jsonObject?.get("tab")?.toString())
        assertFalse(fromSource.htmlAllowActions())
        assertFalse(fromSource.canSendSandboxAction())
        assertFalse(fromSource.htmlAllowExternalImages())

        val fromContent = OpenUiNode(
            id = "h2",
            type = "WebWidget",
            props = Json.parseToJsonElement("""{"content":"<div>cnt</div>","allow_external_images":"false"}""").jsonObject,
        )
        assertEquals("<div>cnt</div>", fromContent.htmlSource())
        assertTrue(fromContent.htmlAllowActions())
        assertTrue(fromContent.canSendSandboxAction())
        assertFalse(fromContent.htmlAllowExternalImages())

        val parsedCamelAction = parseWebWidgetAction(
            rawJson = """{"widgetId":"w_camel","actionId":"act-camel","operation":"switchModel","values":{"kind":"chat"},"payload":{"model":"gpt-5","provider":"openai"}}""",
            treeId = "t_camel",
            defaultWidgetId = "fallback",
        )
        assertNotNull(parsedCamelAction)
        assertEquals("w_camel", parsedCamelAction?.widgetId)
        assertEquals("act-camel", parsedCamelAction?.actionId)
        assertEquals("switchModel", parsedCamelAction?.operation)
        assertEquals(mapOf("kind" to "chat"), parsedCamelAction?.values)
        assertEquals("\"gpt-5\"", parsedCamelAction?.payload?.jsonObject?.get("model")?.toString())
    }
}
