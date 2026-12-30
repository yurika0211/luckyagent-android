package com.luckyagent.android.data.openui

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.Collator
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.tan

@Serializable
data class OpenUiDelta(
    @SerialName("tree_id") val treeId: String = "",
    val state: String = "streaming",
    val nodes: List<OpenUiNode> = emptyList(),
    val patch: Boolean = false,
)

@Serializable
data class OpenUiNode(
    val id: String = "",
    val type: String = "",
    val policy: String = "inspect",
    val props: JsonObject = JsonObject(emptyMap()),
    val children: List<String> = emptyList(),
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class OpenUiAction(
    @SerialName("tree_id") val treeId: String,
    @SerialName("widget_id") val widgetId: String,
    val values: Map<String, String> = emptyMap(),
    @SerialName("action_id") val actionId: String = "",
    @SerialName("chart_id") val chartId: String = "",
    @SerialName("schema_version") val schemaVersion: Int = 0,
    @SerialName("data_version") val dataVersion: Long = 0,
    val operation: String = "",
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("payload") val payload: JsonElement? = null,
)

/** Server-declared chart lifecycle. An omitted mode is a legacy chart. */
data class OpenUiChartContract(
    val chartId: String,
    val schemaVersion: Int,
    val dataVersion: Long,
    val mode: String,
    val dataSource: String,
    val editable: Boolean,
    val fields: List<OpenUiChartField>,
    val note: String,
)

data class OpenUiChartField(
    val id: String,
    val label: String,
    val role: String,
    val type: String,
    val value: String,
    val agentFilled: Boolean,
    val options: List<String>,
)

/**
 * Draft held on the phone until Apply. Cancel throws it away.
 * A data chart never stores a point drag as an editable parameter.
 */
data class OpenUiChartDraft(
    val chartId: String,
    val schemaVersion: Int,
    val dataVersion: Long,
    val mode: String,
    val fields: Map<String, String> = emptyMap(),
    val point: Pair<Int, Float>? = null,
) {
    fun applyValues(): Map<String, String> = buildMap {
        fields.forEach { (key, value) -> if (value.isNotBlank()) put(key, value) }
        val dragged = point
        if (mode == "teaching" && dragged != null) {
            put("point_index", dragged.first.coerceAtLeast(0).toString())
            put("point_value", dragged.second.toString())
        }
    }
}

private val catalog = setOf(
    "Table", "Chart", "List", "Actions", "Image", "Svg", "Citation", "Map", "Markdown",
    "Html", "WebWidget",
)

fun OpenUiDelta.keepCatalog(): OpenUiDelta {
    val kept = nodes.filter { it.id.isNotBlank() && it.type in catalog }
    return copy(nodes = kept)
}

private val dataPatchKeys = setOf("data_patch", "dataPatch", "data")

private const val OPEN_UI_NODE_KEY_SEP = "\u0000"

fun openUiNodeKey(treeId: String, nodeId: String): String = "${treeId.trim()}$OPEN_UI_NODE_KEY_SEP${nodeId.trim()}"

fun openUiNodeKeyMatchesTree(key: String, treeId: String): Boolean {
    val tid = treeId.trim()
    if (tid.isEmpty()) return false
    return key == tid || key.startsWith("$tid$OPEN_UI_NODE_KEY_SEP")
}

/**
 * Merges an incoming `patch = true` delta into this tree by node `id`,
 * shallow-merging `props` while preserving untouched `html`/`markup` and
 * clearing stale `data_patch` aliases when a new patch arrives.
 */
fun OpenUiDelta.mergePatch(incoming: OpenUiDelta): OpenUiDelta {
    if (!incoming.patch) return incoming
    if (treeId.isNotBlank() && incoming.treeId.isNotBlank() && treeId != incoming.treeId) {
        return this
    }
    val incomingById = incoming.nodes.associateBy { it.id }
    val seen = HashSet<String>(incoming.nodes.size)
    val mergedNodes = buildList {
        for (existing in nodes) {
            val patchNode = incomingById[existing.id]
            if (patchNode == null) {
                add(existing)
            } else {
                seen += existing.id
                val hasNewDataPatch = dataPatchKeys.any { k ->
                    patchNode.props[k]?.let { it !is JsonNull } == true
                }
                val mergedProps = buildJsonObject {
                    existing.props.forEach { (k, v) ->
                        if (hasNewDataPatch && k in dataPatchKeys) return@forEach
                        put(k, v)
                    }
                    patchNode.props.forEach { (k, v) ->
                        if (v is JsonNull) return@forEach
                        put(k, v)
                    }
                }
                add(
                    existing.copy(
                        type = patchNode.type.ifBlank { existing.type },
                        policy = patchNode.policy.ifBlank { existing.policy },
                        props = mergedProps,
                        children = patchNode.children.ifEmpty { existing.children },
                    ),
                )
            }
        }
        for (extra in incoming.nodes) {
            if (extra.id !in seen) add(extra.copy(policy = extra.policy.ifBlank { "inspect" }))
        }
    }
    return OpenUiDelta(
        treeId = incoming.treeId.ifBlank { treeId },
        state = incoming.state.ifBlank { state },
        nodes = mergedNodes,
        patch = false,
    ).keepCatalog()
}

fun JsonElement?.asOpenUiDelta(): OpenUiDelta? {
    val obj = this as? JsonObject ?: return null
    val treeId = obj.string("tree_id") ?: return null
    val isPatch = obj.bool("patch") == true
    val nodes = obj["nodes"]?.jsonArray?.mapNotNull { el ->
        val n = el as? JsonObject ?: return@mapNotNull null
        OpenUiNode(
            id = n.string("id").orEmpty(),
            type = n.string("type").orEmpty(),
            policy = n.string("policy") ?: if (isPatch) "" else "inspect",
            props = n["props"] as? JsonObject ?: JsonObject(emptyMap()),
            children = n["children"]?.jsonArray?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
        )
    } ?: emptyList()
    return OpenUiDelta(
        treeId = treeId,
        state = obj.string("state") ?: "streaming",
        nodes = nodes,
        patch = isPatch,
    ).keepCatalog()
}

/** Only a closed tree is restored from history; a half-streamed one stays Markdown. */
private val closedStates = setOf("complete", "waiting_input")

/**
 * Rebuild a catalog-validated tree from a stored `present_ui` tool call.
 *
 * History reaches the client as plain messages, so the tree has to come back
 * out of the call arguments; otherwise the transcript keeps only a JSON dump.
 */
fun openUiTreeFromToolArguments(arguments: String?): OpenUiDelta? {
    val raw = arguments?.trim().orEmpty()
    if (raw.isEmpty()) return null
    val element = runCatching { Json.parseToJsonElement(raw) }.getOrNull() ?: return null
    val treeElement = (element as? JsonObject)?.get("tree") ?: element
    val tree = treeElement.asOpenUiDelta() ?: return null
    if (tree.nodes.isEmpty()) return null
    return tree.takeIf { it.state in closedStates }
}

fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

fun JsonObject.stringList(key: String): List<String> {
    val el = this[key] ?: return emptyList()
    return runCatching { el.jsonArray.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } }.getOrElse {
        listOfNotNull((el as? JsonPrimitive)?.contentOrNull)
    }
}

const val OpenUiListCollapsedItems = 12
const val OpenUiListExpandedItems = 40
const val OpenUiTableCollapsedRows = 8
const val OpenUiTableExpandedRows = 40
const val OpenUiActionCollapsedItems = 4
const val OpenUiActionExpandedItems = 40

/** Shown items plus how many were left out. */
fun <T> openUiActionItems(items: List<T>, max: Int = OpenUiActionCollapsedItems): Pair<List<T>, Int> {
    val limit = max.coerceAtLeast(0)
    return items.take(limit) to (items.size - limit).coerceAtLeast(0)
}

/** Latin letters count as 1. CJK and fullwidth count as 2. */
fun openUiDisplayUnits(text: String): Int {
    var units = 0
    var index = 0
    while (index < text.length) {
        val code = text.codePointAt(index)
        units += if (openUiGlyphIsWide(code)) 2 else 1
        index += Character.charCount(code)
    }
    return units
}

fun openUiColumnWidthDp(grid: List<List<String>>, column: Int, cap: Int = 280): Int {
    val units = grid.maxOfOrNull { openUiDisplayUnits(it.getOrNull(column).orEmpty()) } ?: 0
    return (units * 8 + 16).coerceIn(64, cap)
}

private fun openUiGlyphIsWide(code: Int): Boolean = when (code) {
    in 0x1100..0x115F,
    in 0x2329..0x232A,
    in 0x2E80..0xA4CF,
    in 0xAC00..0xD7A3,
    in 0xF900..0xFAFF,
    in 0xFE10..0xFE19,
    in 0xFE30..0xFE6F,
    in 0xFF00..0xFF60,
    in 0xFFE0..0xFFE6,
    in 0x1F200..0x1F251,
    in 0x1F300..0x1FAFF,
    in 0x20000..0x3FFFD,
    -> true
    else -> false
}

/** Actions chips send. Go stamps `mutate`; a missing policy still defaults to inspect and must send. */
fun OpenUiNode.canSendAction(): Boolean = type == "Actions"

private val sandboxBlockedPolicies = setOf("readonly", "read_only", "static", "none", "disabled")

fun OpenUiNode.isHtmlSandbox(): Boolean = type == "Html" || type == "WebWidget"

fun OpenUiNode.htmlSource(): String =
    props.string("html")
        ?: props.string("markup")
        ?: props.string("source")
        ?: props.string("content")
        ?: ""

fun OpenUiNode.htmlBaseUrl(): String = props.string("base_url") ?: props.string("baseUrl") ?: ""

private fun JsonObject.firstNonNull(vararg keys: String): JsonElement? =
    keys.firstNotNullOfOrNull { key -> this[key]?.takeUnless { it is JsonNull } }

fun OpenUiNode.htmlDataPatch(): JsonElement? =
    props.firstNonNull("data_patch", "dataPatch", "data")

fun OpenUiNode.htmlInitialState(): JsonElement? =
    props.firstNonNull("initial_state", "initialState", "state")

fun OpenUiNode.htmlAllowExternalImages(): Boolean =
    props.bool("allow_external_images") ?: props.bool("allowExternalImages") ?: false

fun OpenUiNode.htmlAllowActions(): Boolean =
    props.bool("allow_actions") ?: props.bool("allowActions") ?: true

fun OpenUiNode.canSendSandboxAction(): Boolean =
    isHtmlSandbox() &&
        policy.trim().lowercase() !in sandboxBlockedPolicies &&
        htmlAllowActions()

fun OpenUiNode.actionsVariant(): String =
    (props.string("variant") ?: props.string("style")).orEmpty().trim().lowercase()

fun OpenUiNode.actionsSingleUse(): Boolean =
    props.bool("single_use") ?: props.bool("singleUse") ?: (actionsVariant() == "quick_reply")

data class OpenUiActionItem(
    val id: String,
    val label: String,
    val hint: String = "",
    val selected: Boolean = false,
)

fun OpenUiNode.actionItems(maxItems: Int = Int.MAX_VALUE): List<OpenUiActionItem> {
    if (type != "Actions") return emptyList()
    val items = props["items"] as? JsonArray ?: return emptyList()
    val limit = maxItems.coerceAtLeast(0)
    val baseId = id.ifBlank { "action" }
    return items.asSequence().take(limit).mapIndexedNotNull { index, el ->
        when (el) {
            is JsonObject -> {
                val explicitId = el.string("id")?.trim().orEmpty()
                val explicitLabel = (el.string("label") ?: el.string("text") ?: el.string("title"))?.trim().orEmpty()
                if (explicitId.isEmpty() && explicitLabel.isEmpty()) return@mapIndexedNotNull null
                val resolvedId = explicitId.ifEmpty { "$baseId:$index" }
                val resolvedLabel = explicitLabel.ifEmpty { resolvedId }
                val hint = (el.string("description") ?: el.string("detail")).orEmpty()
                OpenUiActionItem(
                    id = resolvedId,
                    label = resolvedLabel,
                    hint = hint,
                    selected = el.bool("selected") == true,
                )
            }
            is JsonPrimitive -> {
                val text = el.takeIf { it.isString }?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return@mapIndexedNotNull null
                OpenUiActionItem(
                    id = "$baseId:$index",
                    label = text,
                )
            }
            else -> null
        }
    }.toList()
}

fun OpenUiNode.actionsPreselectedId(): String? {
    props.string("selected_id")?.let { return it }
    props.string("selectedId")?.let { return it }
    props.string("selected")?.let { return it }
    return actionItems().firstOrNull { it.selected }?.id
}

fun openUiActionsInteractive(
    treeState: String,
    isHistoricalTurn: Boolean,
    selectedId: String?,
    singleUse: Boolean,
    inFlight: Boolean,
): Boolean {
    if (treeState.equals("streaming", ignoreCase = true)) return false
    if (isHistoricalTurn) return false
    if (inFlight) return false
    if (singleUse && !selectedId.isNullOrBlank()) return false
    return true
}

private val webWidgetActionMetaKeys = setOf(
    "widget_id", "widgetId", "id", "values", "action_id", "actionId",
    "chart_id", "chartId", "schema_version", "schemaVersion",
    "data_version", "dataVersion", "operation", "label",
)

/**
 * Parses a structured action JSON payload emitted by a WebWidget/Html sandbox.
 * Returns null if oversized, malformed, not a JSON object, or missing widget id.
 */
fun parseWebWidgetAction(
    rawJson: String,
    treeId: String,
    defaultWidgetId: String,
    maxChars: Int = 16_384,
): OpenUiAction? {
    if (rawJson.isBlank() || rawJson.length > maxChars) return null
    val obj = runCatching { Json.parseToJsonElement(rawJson) }.getOrNull() as? JsonObject ?: return null
    val resolvedWidgetId = (obj.string("widget_id") ?: obj.string("widgetId") ?: obj.string("id") ?: defaultWidgetId).trim()
    if (resolvedWidgetId.isBlank()) return null
    val rawValues = (obj["values"] as? JsonObject)?.entries?.mapNotNull { (k, v) ->
        if (v is JsonNull) return@mapNotNull null
        val text = (v as? JsonPrimitive)?.contentOrNull ?: v.toString()
        k to text
    }?.toMap().orEmpty()
    val label = obj.string("label")
    val values = if (label != null && "label" !in rawValues) rawValues + ("label" to label) else rawValues
    val explicitPayload = (obj["payload"] ?: obj["data"])?.takeUnless { it is JsonNull }
    val hasExtraFields = obj.keys.any { it !in webWidgetActionMetaKeys }
    val payload = explicitPayload ?: if (obj["values"] == null && hasExtraFields) obj else null
    return OpenUiAction(
        treeId = treeId,
        widgetId = resolvedWidgetId,
        values = values,
        actionId = (obj.string("action_id") ?: obj.string("actionId")).orEmpty(),
        chartId = (obj.string("chart_id") ?: obj.string("chartId")).orEmpty(),
        schemaVersion = obj.long("schema_version")?.toInt() ?: obj.long("schemaVersion")?.toInt() ?: 0,
        dataVersion = obj.long("data_version") ?: obj.long("dataVersion") ?: 0L,
        operation = obj.string("operation").orEmpty().trim(),
        payload = payload,
    )
}

fun OpenUiNode.listItems(maxItems: Int = OpenUiListCollapsedItems): Pair<List<String>, Int> {
    val items = props["items"]?.jsonArray?.mapNotNull { el ->
        val obj = el as? JsonObject
        if (obj != null) obj.string("label") ?: obj.string("text")
        else (el as? JsonPrimitive)?.contentOrNull
    } ?: props.stringList("items")
    return items.take(maxItems) to (items.size - maxItems).coerceAtLeast(0)
}

/** Header plus at most [maxRows] body rows; extra is how many body rows were clipped. */
fun OpenUiNode.tableGrid(maxRows: Int = OpenUiTableCollapsedRows): Pair<List<List<String>>, Int> {
    val columns = props.stringList("columns")
    val rows = props["rows"]?.jsonArray.orEmpty().map { row ->
        runCatching { row.jsonArray.map { it.jsonPrimitive.content } }.getOrElse {
            listOf(row.toString())
        }
    }
    val grid = buildList {
        if (columns.isNotEmpty()) add(columns)
        addAll(rows.take(maxRows))
    }
    return grid to (rows.size - maxRows).coerceAtLeast(0)
}

enum class OpenUiTableSortMode { None, Asc, Desc }

/** Next header tap. none → asc → desc → none. */
fun openUiTableSortCycle(mode: OpenUiTableSortMode): OpenUiTableSortMode = when (mode) {
    OpenUiTableSortMode.None -> OpenUiTableSortMode.Asc
    OpenUiTableSortMode.Asc -> OpenUiTableSortMode.Desc
    OpenUiTableSortMode.Desc -> OpenUiTableSortMode.None
}

/**
 * Sorts the body of an already-clipped grid. [headerRow] keeps row 0 in place.
 * Numeric columns (half or more of the body parse as float) sort as float.
 * Everything else sorts as a string. [mode] none returns [grid] unchanged.
 */
fun openUiTableSort(
    grid: List<List<String>>,
    headerRow: Boolean,
    column: Int,
    mode: OpenUiTableSortMode,
): List<List<String>> {
    if (mode == OpenUiTableSortMode.None || grid.isEmpty() || column < 0) return grid
    val header = if (headerRow) grid.first() else null
    val body = if (headerRow) grid.drop(1) else grid
    if (body.isEmpty()) return grid
    val numeric = body.count { it.getOrNull(column)?.trim()?.toFloatOrNull() != null } >= (body.size / 2).coerceAtLeast(1)
    val sorted = body.sortedWith { left, right ->
        val a = left.getOrNull(column).orEmpty()
        val b = right.getOrNull(column).orEmpty()
        val cmp = if (numeric) {
            val fa = a.trim().toFloatOrNull()
            val fb = b.trim().toFloatOrNull()
            when {
                fa == null && fb == null -> a.compareTo(b)
                fa == null -> 1
                fb == null -> -1
                else -> fa.compareTo(fb)
            }
        } else {
            Collator.getInstance(Locale.CHINA).compare(a, b)
        }
        if (mode == OpenUiTableSortMode.Desc) -cmp else cmp
    }
    return if (header != null) listOf(header) + sorted else sorted
}

/** Detail text for one list item. A copy of the label is not a detail. */
fun openUiListDetail(item: JsonElement?, label: String): String? {
    val obj = item as? JsonObject ?: return null
    return obj.string("detail") ?: obj.string("description") ?: obj.string("text")?.takeIf { it != label }
}

data class OpenUiMapPoint(
    val name: String,
    val lat: Double?,
    val lng: Double?,
)

data class OpenUiMapTile(
    val x: Int,
    val y: Int,
    val z: Int,
    val url: String,
)

/** Web Mercator tile x. lon -180 is 0. lon 0 at z=1 is 1. */
fun openUiLonToTileX(lon: Double, z: Int): Double {
    val n = 1 shl z.coerceIn(0, 22)
    return ((lon + 180.0) / 360.0) * n
}

/** Web Mercator tile y. lat 0 at z=1 is 1. y is clamped to the zoom's tile range. */
fun openUiLatToTileY(lat: Double, z: Int): Double {
    val n = 1 shl z.coerceIn(0, 22)
    val clamped = lat.coerceIn(-85.05112878, 85.05112878)
    val rad = clamped * PI / 180.0
    val raw = (1.0 - ln(tan(rad) + 1.0 / kotlin.math.cos(rad)) / PI) / 2.0 * n
    return raw.coerceIn(0.0, (n - 1).toDouble())
}

private const val openUiMapTileHost = "https://tile.openstreetmap.org"

/**
 * OSM tiles covering the located points. One point uses z=12 and a 3×3 around
 * it. A spread of points drops z until the box is about 3–4 tiles wide, then
 * adds [pad] and caps the grid at 4×4.
 */
fun openUiMapTiles(points: List<OpenUiMapPoint>, z: Int = 0, pad: Int = 1): List<OpenUiMapTile> {
    val located = points.filter { it.lat != null && it.lng != null }
    if (located.isEmpty()) return emptyList()
    val zoom = if (z > 0) z.coerceIn(2, 16) else openUiMapZoom(located)
    val n = 1 shl zoom
    val xs = located.map { openUiLonToTileX(it.lng!!, zoom) }
    val ys = located.map { openUiLatToTileY(it.lat!!, zoom) }
    var minX = xs.min().toInt() - pad
    var maxX = xs.max().toInt() + pad
    var minY = ys.min().toInt() - pad
    var maxY = ys.max().toInt() + pad
    if (maxX - minX > 3) {
        val mid = ((minX + maxX) / 2)
        minX = mid - 1
        maxX = mid + 2
    }
    if (maxY - minY > 3) {
        val mid = ((minY + maxY) / 2)
        minY = mid - 1
        maxY = mid + 2
    }
    minX = minX.coerceIn(0, n - 1)
    maxX = maxX.coerceIn(0, n - 1)
    minY = minY.coerceIn(0, n - 1)
    maxY = maxY.coerceIn(0, n - 1)
    return buildList {
        for (ty in minY..maxY) {
            for (tx in minX..maxX) {
                add(OpenUiMapTile(tx, ty, zoom, "$openUiMapTileHost/$zoom/$tx/$ty.png"))
            }
        }
    }
}

/** z between 2 and 16. A single point stays at 12. */
internal fun openUiMapZoom(points: List<OpenUiMapPoint>): Int {
    val located = points.filter { it.lat != null && it.lng != null }
    if (located.size <= 1) return 12
    val lats = located.map { it.lat!! }
    val lngs = located.map { it.lng!! }
    val dLat = lats.max() - lats.min()
    val dLng = lngs.max() - lngs.min()
    val span = maxOf(dLat, dLng).coerceAtLeast(0.000001)
    var zoom = 16
    while (zoom > 2) {
        val world = 360.0 / (1 shl zoom)
        if (span / world <= 3.5) return zoom
        zoom -= 1
    }
    return 2
}

fun OpenUiNode.mapPoints(): List<OpenUiMapPoint> {
    val raw = props["points"] ?: return emptyList()
    val array = runCatching { raw.jsonArray }.getOrNull() ?: return emptyList()
    return array.mapNotNull { el ->
        val obj = el as? JsonObject
        if (obj != null) {
            val lat = obj.double("lat") ?: obj.double("latitude")
            val lng = obj.double("lng") ?: obj.double("lon") ?: obj.double("longitude")
            val name = obj.string("name") ?: obj.string("label") ?: obj.string("title")
                ?: listOfNotNull(lat, lng).joinToString(", ").ifBlank { null }
            OpenUiMapPoint(name = name.orEmpty(), lat = lat, lng = lng)
        } else {
            val text = (el as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            OpenUiMapPoint(name = text, lat = null, lng = null)
        }
    }
}

data class OpenUiChartSeries(
    val name: String,
    val values: List<Float>,
    val xs: List<Float> = emptyList(),
    /** Whitelisted draw kind, or null so the series follows the node chip. */
    val kind: String? = null,
    /** `"right"` uses the second axis. Anything else stays on the left. */
    val yAxis: String? = null,
)

data class OpenUiChartPoint(val x: Float, val y: Float)

/** Optional title/caption already present on a node. Missing keys stay blank. */
fun OpenUiNode.heading(): String? = props.string("title") ?: props.string("heading") ?: props.string("name")

fun OpenUiNode.caption(): String? = props.string("caption") ?: props.string("description") ?: props.string("subtitle")

private val openUiChartKinds = setOf("bar", "line", "area", "pie", "scatter")

/**
 * Whitelist chart kinds. Unknown kinds draw as bars. A pie with more than six
 * slices, or a non-positive sum, also falls back to bars.
 */
fun openUiChartKind(kind: String, sliceCount: Int, sum: Float): String {
    val normalized = kind.trim().lowercase()
    val resolved = if (normalized in openUiChartKinds) normalized else "bar"
    if (resolved == "pie" && (sliceCount > 6 || sum <= 0f || sum.isNaN())) return "bar"
    return resolved
}

/**
 * Series kind on the wire. Only the chart whitelist is kept. Unknown and
 * Chinese labels are null so the series follows the node kind.
 */
fun openUiSeriesKind(kind: String?): String? {
    val normalized = kind?.trim()?.lowercase().orEmpty()
    return normalized.takeIf { it in openUiChartKinds }
}

/** Right axis only when the wire says `"right"`. Missing and anything else stay left. */
fun openUiSeriesYAxis(yAxis: String?): String = if (yAxis?.trim()?.equals("right", ignoreCase = true) == true) "right" else "left"

/**
 * Draw kinds for the visible series. `mix` uses each series kind, and a null
 * series kind uses [resolvedKind]. A pie chip, or any visible pie series,
 * isolates to one pie of the first visible series.
 */
fun openUiMixKinds(chosenKind: String, resolvedKind: String, seriesKinds: List<String?>): List<String> {
    val fallback = openUiSeriesKind(resolvedKind) ?: "bar"
    val chip = chosenKind.trim().lowercase()
    if (chip == "pie") return listOf("pie")
    val usingMix = chip == "mix"
    val kinds = seriesKinds.map { raw ->
        val own = openUiSeriesKind(raw)
        if (usingMix) own ?: fallback else openUiSeriesKind(chip) ?: fallback
    }
    if (usingMix && kinds.any { it == "pie" }) return listOf("pie")
    return kinds
}

/** Last [window] points already present. A non-positive window keeps the full series. */
fun openUiChartWindow(values: List<Float>, labels: List<String>, window: Int): Pair<List<Float>, List<String>> {
    if (window <= 0 || values.size <= window) {
        val aligned = List(values.size) { i -> labels.getOrElse(i) { "" } }
        return values to aligned
    }
    val start = values.size - window
    return values.drop(start) to List(window) { i -> labels.getOrElse(start + i) { "" } }
}

/**
 * Hit-test a chart in plot coordinates. Chart taps stay local.
 *
 * [tapX] and [tapY] are fractions of the plot, each in `0..1`.
 * x grows to the right. y grows downward, so `0` is the top.
 *
 * Bars: group `i` is the slice `[i / groups, (i + 1) / groups)`.
 * The series in that group share the centered 72% of the slice, left to right.
 * A tap inside the group but outside a bar snaps to the nearest series.
 *
 * Line and area: x picks the nearest point. y picks the series whose value
 * is closest on the same top-down scale.
 *
 * Scatter: each series is a row of y values. When [xs] has a finite value at
 * that index, x is normalized across the finite xs of every series into 0..1.
 * Otherwise x is index / (n - 1). The nearest point by euclidean distance wins.
 *
 * Pie always returns series 0. The slice is the clockwise sector from 12
 * o'clock under the tap, measured from the plot center `(0.5, 0.5)`.
 *
 * Returns series index to point index, or null when there is nothing to hit.
 */
fun openUiChartHit(
    kind: String,
    seriesCount: Int,
    groups: Int,
    tapX: Float,
    tapY: Float,
    values: List<List<Float>>,
    xs: List<List<Float>> = emptyList(),
    yAxes: List<String> = emptyList(),
): Pair<Int, Int>? {
    if (seriesCount <= 0 || groups <= 0 || values.isEmpty()) return null
    if (kind == "pie") {
        val slices = values.first()
        if (slices.isEmpty()) return null
        val dx = tapX - 0.5f
        val dy = tapY - 0.5f
        if (dx * dx + dy * dy > 0.25f) return null
        var angle = kotlin.math.atan2(dy, dx) * 180f / Math.PI.toFloat() + 90f
        if (angle < 0f) angle += 360f
        val weights = slices.map { if (it.isNaN() || it < 0f) 0f else it }
        val total = weights.sum().coerceAtLeast(0.0001f)
        var cursor = 0f
        var hit = 0
        weights.forEachIndexed { i, v ->
            if (angle >= cursor) hit = i
            cursor += 360f * (v / total)
        }
        return 0 to hit.coerceIn(0, slices.lastIndex)
    }
    val x = tapX.coerceIn(0f, 0.999999f)
    val y = tapY.coerceIn(0f, 1f)
    val rightIndexes = yAxes.mapIndexedNotNull { idx, axis ->
        if (axis.equals("right", ignoreCase = true)) idx else null
    }.toSet()
    val leftFinite = if (rightIndexes.isEmpty()) {
        values.flatten().filter { !it.isNaN() }
    } else {
        values.filterIndexed { idx, _ -> idx !in rightIndexes }.flatten().filter { !it.isNaN() }
            .ifEmpty { values.flatten().filter { !it.isNaN() } }
    }
    val rightFinite = values.filterIndexed { idx, _ -> idx in rightIndexes }.flatten().filter { !it.isNaN() }
    val leftMax = (leftFinite.maxOrNull() ?: 0f).coerceAtLeast(0f)
    val leftMin = (leftFinite.minOrNull() ?: 0f).coerceAtMost(0f)
    val leftSpan = (leftMax - leftMin).let { if (it == 0f) 1f else it }
    val rightMax = (rightFinite.maxOrNull() ?: 0f).coerceAtLeast(0f)
    val rightMin = (rightFinite.minOrNull() ?: 0f).coerceAtMost(0f)
    val rightSpan = (rightMax - rightMin).let { if (it == 0f) 1f else it }
    fun scaleOf(s: Int): Pair<Float, Float> =
        if (s in rightIndexes && rightFinite.isNotEmpty()) rightMin to rightSpan else leftMin to leftSpan
    if (kind == "scatter") {
        if (leftFinite.isEmpty() && rightFinite.isEmpty()) return null
        val finiteX = buildList {
            for (s in 0 until seriesCount) {
                val row = values.getOrNull(s) ?: continue
                row.forEachIndexed { i, raw ->
                    if (raw.isNaN()) return@forEachIndexed
                    val explicit = xs.getOrNull(s)?.getOrNull(i)
                    add(if (explicit != null && !explicit.isNaN()) explicit else i.toFloat())
                }
            }
        }
        val minX = finiteX.minOrNull() ?: 0f
        val maxX = finiteX.maxOrNull() ?: minX
        val spanX = (maxX - minX).let { if (it == 0f) 1f else it }
        var bestSeries = 0
        var bestIndex = 0
        var bestDist = Float.POSITIVE_INFINITY
        for (s in 0 until seriesCount) {
            val row = values.getOrNull(s) ?: continue
            val (sMin, sSpan) = scaleOf(s)
            row.forEachIndexed { i, raw ->
                if (raw.isNaN()) return@forEachIndexed
                val explicit = xs.getOrNull(s)?.getOrNull(i)
                val rawX = if (explicit != null && !explicit.isNaN()) explicit else i.toFloat()
                val px = (rawX - minX) / spanX
                val py = 1f - (raw - sMin) / sSpan
                val dist = (x - px) * (x - px) + (y - py) * (y - py)
                if (dist < bestDist) {
                    bestDist = dist
                    bestSeries = s
                    bestIndex = i
                }
            }
        }
        return bestSeries to bestIndex
    }
    val index = if (kind == "bar") {
        (x * groups).toInt().coerceIn(0, groups - 1)
    } else {
        val denom = (groups - 1).coerceAtLeast(1)
        (x * denom).roundToInt().coerceIn(0, groups - 1)
    }
    if (kind == "bar") {
        val slot = 1f / groups
        val innerStart = index * slot + slot * 0.14f
        val inner = slot * 0.72f
        val barW = ((inner - 0f) / seriesCount)
        val local = x - innerStart
        val seriesIndex = when {
            local <= 0f -> 0
            local >= inner -> seriesCount - 1
            else -> (local / barW).toInt().coerceIn(0, seriesCount - 1)
        }
        return seriesIndex to index
    }
    if (leftFinite.isEmpty() && rightFinite.isEmpty()) return null
    var best = 0
    var bestDist = Float.POSITIVE_INFINITY
    for (s in 0 until seriesCount) {
        val raw = values.getOrNull(s)?.getOrNull(index) ?: continue
        if (raw.isNaN()) continue
        val (sMin, sSpan) = scaleOf(s)
        val valueY = 1f - (raw - sMin) / sSpan
        val dist = kotlin.math.abs(y - valueY)
        if (dist < bestDist) {
            bestDist = dist
            best = s
        }
    }
    return best to index
}

/**
 * Mixed cartesian hit. A tap inside a bar slot prefers a bar series in that
 * group. Otherwise the nearest line, area, or scatter point wins.
 */
fun openUiChartMixHit(
    kinds: List<String>,
    groups: Int,
    tapX: Float,
    tapY: Float,
    values: List<List<Float>>,
    xs: List<List<Float>> = emptyList(),
    yAxes: List<String> = emptyList(),
): Pair<Int, Int>? {
    if (kinds.isEmpty() || groups <= 0 || values.isEmpty()) return null
    if (kinds.any { it == "pie" } || kinds.all { it == "pie" }) {
        return openUiChartHit("pie", 1, groups, tapX, tapY, values.take(1), xs, yAxes.take(1))
    }
    val x = tapX.coerceIn(0f, 0.999999f)
    val y = tapY.coerceIn(0f, 1f)
    val slot = 1f / groups
    val index = (x / slot).toInt().coerceIn(0, groups - 1)
    val innerStart = index * slot + slot * 0.14f
    val inner = slot * 0.72f
    val barIndexes = kinds.mapIndexedNotNull { i, kind -> if (kind == "bar") i else null }
    if (barIndexes.isNotEmpty() && x >= innerStart && x <= innerStart + inner) {
        val barW = inner / barIndexes.size
        val local = (x - innerStart).coerceIn(0f, inner - 0.000001f)
        val pick = (local / barW).toInt().coerceIn(0, barIndexes.lastIndex)
        return barIndexes[pick] to index
    }
    val pointIndexes = kinds.mapIndexedNotNull { i, kind ->
        if (kind == "line" || kind == "area" || kind == "scatter") i else null
    }
    if (pointIndexes.isEmpty()) {
        return openUiChartHit("bar", kinds.size, groups, tapX, tapY, values, xs, yAxes)
    }
    val rightIndexes = yAxes.mapIndexedNotNull { idx, axis ->
        if (axis.equals("right", ignoreCase = true)) idx else null
    }.toSet()
    val leftFinite = if (rightIndexes.isEmpty()) {
        values.flatten().filter { !it.isNaN() }
    } else {
        values.filterIndexed { idx, _ -> idx !in rightIndexes }.flatten().filter { !it.isNaN() }
            .ifEmpty { values.flatten().filter { !it.isNaN() } }
    }
    val rightFinite = values.filterIndexed { idx, _ -> idx in rightIndexes }.flatten().filter { !it.isNaN() }
    if (leftFinite.isEmpty() && rightFinite.isEmpty()) return null
    val leftMax = (leftFinite.maxOrNull() ?: 0f).coerceAtLeast(0f)
    val leftMin = (leftFinite.minOrNull() ?: 0f).coerceAtMost(0f)
    val leftSpan = (leftMax - leftMin).let { if (it == 0f) 1f else it }
    val rightMax = (rightFinite.maxOrNull() ?: 0f).coerceAtLeast(0f)
    val rightMin = (rightFinite.minOrNull() ?: 0f).coerceAtMost(0f)
    val rightSpan = (rightMax - rightMin).let { if (it == 0f) 1f else it }
    fun scaleOf(s: Int): Pair<Float, Float> =
        if (s in rightIndexes && rightFinite.isNotEmpty()) rightMin to rightSpan else leftMin to leftSpan

    val scatterIndexes = pointIndexes.filter { kinds[it] == "scatter" }
    val lineIndexes = pointIndexes.filter { kinds[it] == "line" || kinds[it] == "area" }
    val scatterFiniteX = scatterIndexes.flatMap { s ->
        val row = values.getOrNull(s) ?: return@flatMap emptyList()
        row.mapIndexedNotNull { i, raw ->
            if (raw.isNaN()) null else xs.getOrNull(s)?.getOrNull(i)?.takeUnless { it.isNaN() } ?: i.toFloat()
        }
    }
    val scatterMinX = scatterFiniteX.minOrNull() ?: 0f
    val scatterSpanX = ((scatterFiniteX.maxOrNull() ?: scatterMinX) - scatterMinX).let { if (it == 0f) 1f else it }
    val denom = (groups - 1).coerceAtLeast(1)
    val nearestGroupIndex = (x * denom).roundToInt().coerceIn(0, groups - 1)

    var bestSeries = -1
    var bestIndex = -1
    var bestDist = Float.POSITIVE_INFINITY
    scatterIndexes.forEach { s ->
        val row = values.getOrNull(s) ?: return@forEach
        val (sMin, sSpan) = scaleOf(s)
        row.forEachIndexed { i, raw ->
            if (raw.isNaN()) return@forEachIndexed
            val rawX = xs.getOrNull(s)?.getOrNull(i)?.takeUnless { it.isNaN() } ?: i.toFloat()
            val px = (rawX - scatterMinX) / scatterSpanX
            val py = 1f - (raw - sMin) / sSpan
            val dist = (x - px) * (x - px) + (y - py) * (y - py)
            if (dist < bestDist) {
                bestDist = dist
                bestSeries = s
                bestIndex = i
            }
        }
    }
    lineIndexes.forEach { s ->
        val raw = values.getOrNull(s)?.getOrNull(nearestGroupIndex) ?: return@forEach
        if (raw.isNaN()) return@forEach
        val (sMin, sSpan) = scaleOf(s)
        val px = nearestGroupIndex.toFloat() / denom
        val py = 1f - (raw - sMin) / sSpan
        val dist = if (scatterIndexes.isEmpty()) {
            kotlin.math.abs(y - py)
        } else {
            (x - px) * (x - px) + (y - py) * (y - py)
        }
        if (dist < bestDist) {
            bestDist = dist
            bestSeries = s
            bestIndex = nearestGroupIndex
        }
    }
    return if (bestSeries >= 0 && bestIndex >= 0) bestSeries to bestIndex else null
}

/**
 * Inclusive brush indexes become a window start and count. Indexes are clamped
 * to `0 until n`. An empty series returns `0 to 0`.
 */
fun openUiChartBrush(startIndex: Int, endIndex: Int, n: Int): Pair<Int, Int> {
    if (n <= 0) return 0 to 0
    val a = startIndex.coerceIn(0, n - 1)
    val b = endIndex.coerceIn(0, n - 1)
    val start = minOf(a, b)
    val end = maxOf(a, b)
    return start to (end - start + 1)
}

/**
 * Scatter coordinates. Explicit [xs] wins. Otherwise x is the point index.
 * Length follows [values].
 */
fun openUiChartPoints(values: List<Float>, xs: List<Float> = emptyList()): List<OpenUiChartPoint> {
    return values.mapIndexed { i, y ->
        OpenUiChartPoint(x = xs.getOrNull(i) ?: i.toFloat(), y = y)
    }
}

/**
 * Chart apply payload. Window is an integer string. Kind is the local chip id.
 * [start] is the brushed index, sent only when the user released a brush.
 */
fun openUiChartApplyValues(window: Int, kind: String, start: Int? = null): Map<String, String> = buildMap {
    put("window", window.coerceAtLeast(0).toString())
    put("kind", kind.trim().lowercase())
    if (start != null) put("start", start.coerceAtLeast(0).toString())
}

private val openUiChartModes = setOf("data", "teaching")
private val openUiChartRoles = setOf("x", "y", "group", "aggregate")

/**
 * Reads the lifecycle the server declared. Android does not invent edit rights.
 * A missing mode stays legacy and editable so older charts keep their Apply.
 * `data` is read-only even when the payload says editable. `teaching` is editable.
 * A declared mode without a positive version, or a data chart without a source, is rejected.
 */
fun OpenUiNode.chartContract(): OpenUiChartContract? {
    if (!type.equals("Chart", ignoreCase = true)) return null
    val mode = props.string("mode")?.trim()?.lowercase().orEmpty()
    if (mode.isNotEmpty() && mode !in openUiChartModes) return null
    val schema = props.long("schema_version") ?: 1L
    val dataVersion = props.long("data_version") ?: 1L
    if (mode.isNotEmpty() && (schema < 1L || dataVersion < 1L)) return null
    val source = props.string("data_source").orEmpty()
    if (mode == "data" && source.isBlank()) return null
    val explicit = props.bool("editable")
    val editable = when (mode) {
        "data" -> false
        else -> explicit != false
    }
    if (mode == "teaching" && !editable) return null
    return OpenUiChartContract(
        chartId = props.string("chart_id")?.trim().orEmpty().ifBlank { id },
        schemaVersion = schema.toInt(),
        dataVersion = dataVersion,
        mode = mode,
        dataSource = source,
        editable = editable,
        fields = chartFields(),
        note = props.string("binding_note") ?: props.string("note").orEmpty(),
    )
}

/** Form fields the server listed. Roles outside the first form are dropped. */
fun OpenUiNode.chartFields(): List<OpenUiChartField> {
    val raw = props["fields"] ?: return emptyList()
    val array = runCatching { raw.jsonArray }.getOrNull() ?: return emptyList()
    return array.mapNotNull { el ->
        val obj = el as? JsonObject ?: return@mapNotNull null
        val role = obj.string("role")?.trim()?.lowercase().orEmpty()
        if (role !in openUiChartRoles) return@mapNotNull null
        val id = obj.string("id")?.trim().orEmpty().ifBlank { role }
        OpenUiChartField(
            id = id,
            label = obj.string("label")?.trim().orEmpty().ifBlank { chartRoleLabel(role) },
            role = role,
            type = obj.string("type")?.trim()?.lowercase().orEmpty(),
            value = obj.string("value").orEmpty(),
            agentFilled = obj.bool("agent_filled") == true,
            options = obj.stringList("options"),
        )
    }
}

fun chartRoleLabel(role: String): String = when (role) {
    "x" -> "横轴"
    "y" -> "纵轴"
    "group" -> "分组"
    "aggregate" -> "统计方式"
    else -> role
}

/** Options of [type], or every option when the field did not declare a type. */
fun OpenUiChartField.optionsFor(type: String?): List<String> {
    if (type.isNullOrBlank() || this.type.isBlank() || this.type == type.trim().lowercase()) return options
    return emptyList()
}

/** Local draft. Data charts drop point drags. Teaching charts keep them. */
fun OpenUiChartContract.draft(base: Map<String, String> = emptyMap()): OpenUiChartDraft {
    val seeded = fields.associate { it.id to it.value } + base
    return OpenUiChartDraft(
        chartId = chartId,
        schemaVersion = schemaVersion,
        dataVersion = dataVersion,
        mode = mode,
        fields = seeded,
    )
}

fun OpenUiChartDraft.withField(fieldId: String, value: String): OpenUiChartDraft =
    copy(fields = fields + (fieldId to value))

fun OpenUiChartDraft.withPoint(index: Int, value: Float): OpenUiChartDraft =
    if (mode == "teaching") copy(point = index.coerceAtLeast(0) to value) else this

/**
 * What the chart screen shows while a version is in flight or has failed.
 * [chart] stays the last accepted picture. [draft] keeps the values the user
 * typed, including values the server rejected. [phase] is loading or error.
 */
data class OpenUiChartScreen(
    val chart: OpenUiChartContract,
    val draft: OpenUiChartDraft?,
    val phase: String,
    val message: String = "",
) {
    val canEdit: Boolean get() = chart.editable && phase != "loading"
}

/**
 * Apply was sent. The picture does not change. The form stays so a failure
 * can put the same values back.
 */
fun OpenUiChartScreen.loading(): OpenUiChartScreen = copy(phase = "loading", message = "")

/**
 * Validation or calculation failed. The last chart stays. The rejected draft
 * stays open and the error text is readable.
 */
fun OpenUiChartScreen.failed(message: String): OpenUiChartScreen =
    copy(phase = "error", message = message.ifBlank { "计算失败" })

/** A new accepted version replaces the picture and closes the form. */
fun OpenUiChartScreen.accepted(next: OpenUiChartContract): OpenUiChartScreen =
    OpenUiChartScreen(chart = next, draft = null, phase = "complete")

/**
 * What the chart composable does with one server frame while an Apply is out.
 * A newer data_version closes the form. An error frame reopens it through
 * [OpenUiChartScreen.failed] and keeps the rejected draft. Anything else,
 * including a stream that is still running, stays on loading.
 */
/**
 * A server error reopens the chart form only when it belongs to the Apply
 * that is in flight. A missing id still counts while that Apply is the
 * foreground turn. Any other id is left alone.
 */
fun chartApplyErrorFor(requestId: String?, chartActionId: String?, message: String): String? {
    val text = message.trim()
    val action = chartActionId?.trim().orEmpty()
    if (text.isEmpty() || action.isEmpty()) return null
    val request = requestId?.trim().orEmpty()
    if (request.isNotEmpty() && request != action) return null
    return text
}

fun OpenUiChartScreen.onServerFrame(tree: OpenUiDelta?, serverError: String?): OpenUiChartScreen {
    val message = serverError?.trim().orEmpty()
    if (message.isNotEmpty()) return failed(message)
    val node = tree?.nodes?.firstOrNull { node ->
        node.type.equals("Chart", ignoreCase = true) && node.chartContract()?.chartId == chart.chartId
    }
    val next = node?.chartContract()
    if (next != null && next.dataVersion > chart.dataVersion) return accepted(next)
    return this
}

/** Wire action for Apply. Null when this draft is not a versioned chart. */
fun OpenUiChartDraft.toAction(treeId: String, widgetId: String, actionId: String): OpenUiAction? {
    if (chartId.isBlank() || schemaVersion < 1 || dataVersion < 1) return null
    val operation = if (mode == "data") "observe" else "apply"
    return OpenUiAction(
        treeId = treeId,
        widgetId = widgetId,
        values = applyValues(),
        actionId = actionId,
        chartId = chartId,
        schemaVersion = schemaVersion,
        dataVersion = dataVersion,
        operation = operation,
    )
}

private fun JsonObject.long(key: String): Long? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()

private fun JsonObject.bool(key: String): Boolean? =
    when ((this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()) {
        "true" -> true
        "false" -> false
        else -> null
    }

/** Local inspect line. Chart taps never become ui_action. */
fun openUiChartReadout(label: String, seriesName: String, value: Float, unit: String): String {
    val number = if (value.isNaN()) "—" else if (value == value.toLong().toFloat()) value.toLong().toString() else "%.1f".format(value)
    val amount = listOf(seriesName.trim(), number, unit.trim()).filter { it.isNotBlank() }.joinToString(" ")
    return listOf(label.trim(), amount).filter { it.isNotBlank() }.joinToString(" · ")
}

data class OpenUiChartRange(
    val id: String,
    val min: Float,
    val max: Float,
    val step: Float,
    val value: Float,
)

/** First range control, if the node already carries one. Missing controls stay null. */
fun OpenUiNode.chartRange(): OpenUiChartRange? {
    val raw = props["controls"] ?: props["control"] ?: return null
    val array = runCatching { raw.jsonArray }.getOrNull()
    val obj = when {
        array != null -> array.firstNotNullOfOrNull { el ->
            val item = el as? JsonObject ?: return@firstNotNullOfOrNull null
            val type = item.string("type") ?: "range"
            if (type.equals("range", ignoreCase = true) || type.equals("slider", ignoreCase = true)) item else null
        }
        else -> raw as? JsonObject
    } ?: return null
    val type = obj.string("type")
    if (type != null && !type.equals("range", ignoreCase = true) && !type.equals("slider", ignoreCase = true)) return null
    val min = obj.float("min") ?: 1f
    val max = obj.float("max") ?: return null
    if (max < min) return null
    val step = (obj.float("step") ?: 1f).takeIf { it > 0f } ?: 1f
    val value = (obj.float("value") ?: max).coerceIn(min, max)
    return OpenUiChartRange(id = obj.string("id").orEmpty(), min = min, max = max, step = step, value = value)
}

private fun JsonObject.float(key: String): Float? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.toFloatOrNull()

fun OpenUiNode.chartSeries(): List<OpenUiChartSeries> {
    val raw = props["series"] ?: return emptyList()
    val array = runCatching { raw.jsonArray }.getOrNull() ?: return emptyList()
    return array.mapIndexedNotNull { i, el ->
        val obj = el as? JsonObject
        if (obj != null) {
            val name = obj.string("name") ?: obj.string("label") ?: "系列 ${i + 1}"
            val points = obj["points"]?.let { runCatching { it.jsonArray }.getOrNull() }
            val fromPoints = points?.mapNotNull { el ->
                val point = el as? JsonObject ?: return@mapNotNull null
                val x = point.float("x") ?: return@mapNotNull null
                val y = point.float("y") ?: point.float("value") ?: return@mapNotNull null
                x to y
            }.orEmpty()
            val values = if (fromPoints.isNotEmpty()) {
                fromPoints.map { it.second }
            } else {
                (obj["values"] ?: obj["data"] ?: obj["y"])?.let { nums ->
                    runCatching { nums.jsonArray.mapNotNull { it.jsonPrimitive.content.toFloatOrNull() } }.getOrNull()
                }.orEmpty()
            }
            val xs = if (fromPoints.isNotEmpty()) {
                fromPoints.map { it.first }
            } else {
                obj["x"]?.let { nums ->
                    runCatching { nums.jsonArray.mapNotNull { it.jsonPrimitive.content.toFloatOrNull() } }.getOrNull()
                }.orEmpty()
            }
            OpenUiChartSeries(
                name = name,
                values = values,
                xs = xs,
                kind = openUiSeriesKind(obj.string("kind")),
                yAxis = openUiSeriesYAxis(obj.string("yAxis") ?: obj.string("y_axis")),
            )
        } else {
            val n = (el as? JsonPrimitive)?.contentOrNull?.toFloatOrNull()
            if (n != null) OpenUiChartSeries("系列 1", listOf(n)) else null
        }
    }
}

private fun JsonObject.double(key: String): Double? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
