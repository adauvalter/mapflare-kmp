package com.dauvalter.mapflare.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot

/** What to draw for some items at some zoom. [id] is unique among the results of one query. */
public sealed interface ClusterNode<T> {
    public val id: String
    public val position: LatLng
}

/** An item that stands alone. */
public class ClusterItem<T> internal constructor(
    override val id: String,
    override val position: LatLng,
    public val item: T,
) : ClusterNode<T>

/**
 * Items too close together to draw one by one.
 *
 * @property id Stays the same while the cluster grows or shrinks around the same first item, so its
 * marker moves instead of being replaced.
 * @property position The average of the items' positions.
 * @property expansionZoom The lowest zoom at which the cluster falls apart.
 */
public class Cluster<T> internal constructor(
    override val id: String,
    override val position: LatLng,
    public val size: Int,
    public val expansionZoom: Double,
    private val collect: () -> List<T>,
) : ClusterNode<T> {
    /** Collected on first use. */
    public val items: List<T> by lazy(LazyThreadSafetyMode.NONE) { collect() }
}

/**
 * The part of the world to show clusters for. It changes in steps, so equal values mean that
 * nothing has to be drawn again.
 */
@ConsistentCopyVisibility
public data class ClusterViewport internal constructor(
    internal val level: Int,
    private val left: Int,
    private val top: Int,
    private val right: Int,
    private val bottom: Int,
) {
    private val tiles = 1 shl level

    /** [x] and [y] are fractions of the world. */
    internal fun contains(x: Double, y: Double): Boolean {
        val tileY = floor(y * tiles).toInt()
        if (tileY !in top..bottom) return false
        val tileX = floor(x * tiles).toInt()
        // The view may reach across the antimeridian on either side.
        return tileX in left..right || tileX + tiles in left..right || tileX - tiles in left..right
    }

    public companion object {
        private const val MAX_LEVEL = 24

        /** [width] and [height] of the map view are in dp. */
        public fun of(camera: CameraPosition, width: Double, height: Double): ClusterViewport {
            // SDKs may stop at 13.9999 when asked for 14.
            val level = floor(camera.zoom + ZOOM_TOLERANCE).toInt().coerceIn(0, MAX_LEVEL)
            val center = camera.target.toWorld((1 shl level).toDouble())
            // The diagonal, because the map may be rotated. Tilted maps see farther.
            val viewAngle = (camera.tilt + HALF_FIELD_OF_VIEW).coerceAtMost(80.0) * PI / 180
            val reach = hypot(width, height) / 2 / TILE_SIZE / cos(viewAngle)
            return ClusterViewport(
                level = level,
                left = floor(center.x - reach).toInt(),
                top = floor(center.y - reach).toInt(),
                right = floor(center.x + reach).toInt(),
                bottom = floor(center.y + reach).toInt(),
            )
        }

        private const val TILE_SIZE = 256.0
        private const val ZOOM_TOLERANCE = 0.01
        private const val HALF_FIELD_OF_VIEW = 18.0
    }
}

/**
 * Groups items that lie closer than [radius] dp on the screen, for every whole zoom up to [maxZoom].
 * Beyond that every item stands alone. Clusters only ever merge when zooming out.
 *
 * Building takes time for many items and may run on any thread. Afterwards the index never changes.
 * Items on both sides of the antimeridian do not merge.
 *
 * @param id Must be unique. The result depends on the ids, not on the order of the items.
 */
public class ClusterIndex<T>(
    items: Collection<T>,
    id: (T) -> String,
    position: (T) -> LatLng,
    private val radius: Double = DEFAULT_RADIUS,
    private val maxZoom: Int = DEFAULT_MAX_ZOOM,
    private val minClusterSize: Int = 2,
) {
    init {
        require(radius > 0) { "radius must be positive, was $radius" }
        require(maxZoom in 0..22) { "maxZoom must be in 0..22, was $maxZoom" }
        require(minClusterSize >= 2) { "minClusterSize must be at least 2, was $minClusterSize" }
    }

    private class Node<T>(
        val x: Double,
        val y: Double,
        val size: Int,
        val result: ClusterNode<T>,
        val firstId: String,
        val children: List<Node<T>>,
    )

    /** Nodes by zoom. The last level, after [maxZoom], holds the items themselves. */
    private val levels: List<List<Node<T>>>

    init {
        val leaves = items.map { item ->
            val place = position(item)
            val world = place.toWorld(1.0)
            val itemId = id(item)
            Node(world.x, world.y, 1, ClusterItem(itemId, place, item), itemId, emptyList())
        }.sortedBy { it.firstId }
        val fromTheBottom = mutableListOf(leaves)
        for (zoom in maxZoom downTo 0) fromTheBottom += merge(fromTheBottom.last(), zoom)
        levels = fromTheBottom.asReversed()
    }

    public fun query(viewport: ClusterViewport): List<ClusterNode<T>> {
        val nodes = levels[viewport.level.coerceAtMost(maxZoom + 1)]
        return nodes.mapNotNull { node -> node.result.takeIf { viewport.contains(node.x, node.y) } }
    }

    private fun merge(nodes: List<Node<T>>, zoom: Int): List<Node<T>> {
        // In fractions of the world.
        val reach = radius / (256.0 * (1 shl zoom))
        val grid = Grid(nodes, reach)
        val used = BooleanArray(nodes.size)
        val merged = ArrayList<Node<T>>(nodes.size)
        for (i in nodes.indices) {
            if (used[i]) continue
            used[i] = true
            val node = nodes[i]
            val neighbours = grid.near(i).filter { !used[it] }
            if (neighbours.isEmpty() || node.size + neighbours.sumOf { nodes[it].size } < minClusterSize) {
                merged += node
                continue
            }
            for (neighbour in neighbours) used[neighbour] = true
            merged += join(node, neighbours.map { nodes[it] }, zoom)
        }
        return merged
    }

    private fun join(first: Node<T>, others: List<Node<T>>, zoom: Int): Node<T> {
        val children = listOf(first) + others
        val size = children.sumOf { it.size }
        val x = children.sumOf { it.x * it.size } / size
        val y = children.sumOf { it.y * it.size } / size
        val cluster = Cluster(
            id = "cluster:${first.firstId}",
            position = ScreenPoint(x, y).toLatLng(1.0),
            size = size,
            expansionZoom = zoom + 1.0,
            collect = { buildList(size) { children.forEach { addItems(it) } } },
        )
        return Node(x, y, size, cluster, first.firstId, children)
    }

    private fun MutableList<T>.addItems(node: Node<T>) {
        val result = node.result
        if (result is ClusterItem) add(result.item) else node.children.forEach { addItems(it) }
    }

    /** Nodes by square cells as wide as [reach], so that neighbours are at most one cell away. */
    private inner class Grid(private val nodes: List<Node<T>>, private val reach: Double) {
        private val cells = HashMap<Long, MutableList<Int>>()

        init {
            nodes.forEachIndexed { i, node ->
                cells.getOrPut(key(column(node.x), column(node.y))) { ArrayList(2) } += i
            }
        }

        fun near(index: Int): List<Int> {
            val node = nodes[index]
            val found = ArrayList<Int>()
            for (column in column(node.x) - 1..column(node.x) + 1) {
                for (row in column(node.y) - 1..column(node.y) + 1) {
                    for (other in cells[key(column, row)] ?: continue) {
                        if (hypot(nodes[other].x - node.x, nodes[other].y - node.y) <= reach) found += other
                    }
                }
            }
            return found
        }

        private fun column(value: Double): Int = floor(value / reach).toInt()

        private fun key(column: Int, row: Int): Long = (column.toLong() shl 32) or (row.toLong() and 0xFFFFFFFFL)
    }

    public companion object {
        public const val DEFAULT_RADIUS: Double = 60.0
        public const val DEFAULT_MAX_ZOOM: Int = 17
    }
}
