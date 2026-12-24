package com.dauvalter.mapflare.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sqrt

/**
 * The territory of both areas. Areas that overlap or touch become one, the others stay apart, so the
 * result may have several areas, or holes where neither of them reaches.
 */
public fun Area.union(other: Area): List<Area> = listOf(this, other).union()

/** The territory of all areas, see [Area.union]. */
public fun Iterable<Area>.union(): List<Area> = combine(toList()) { inside -> inside.any { it } }

/** The territory that both areas share. Empty when they do not overlap. */
public fun Area.intersect(other: Area): List<Area> = combine(listOf(this, other)) { it[0] && it[1] }

/** This area without the territory of [other]. Cutting through it may leave several areas. */
public operator fun Area.minus(other: Area): List<Area> = combine(listOf(this, other)) { it[0] && !it[1] }

/*
 * The areas are flattened onto a Web Mercator map, in units of about 4 cm at the equator, where every point
 * is rounded to a grid so that equal points are equal numbers. Every edge is cut where it meets another.
 * A piece of an edge belongs to the result when the result is on one of its sides and not on the other,
 * and the pieces join to rings with the result on their left.
 */

private const val WORLD = 1e9
private const val GRID = 1e-3

/** How far beside an edge its sides are tested, far less than any zone on a map but more than the grid. */
private const val SIDE = 0.05

/** Rings smaller than this, in square units, are splinters of rounding. */
private const val SPLINTER = 1.0

private data class Pt(val x: Double, val y: Double)

private class Edge(val a: Pt, val b: Pt) {
    val cuts = mutableListOf<Pt>()
    val minX = min(a.x, b.x)
    val maxX = max(a.x, b.x)
    val minY = min(a.y, b.y)
    val maxY = max(a.y, b.y)
}

/** An area on the flat map, as rings that need no rule for which is a hole: every border is crossed alike. */
private class Shape(val rings: List<List<Pt>>) {
    val minX = rings.minOf { ring -> ring.minOf { it.x } }
    val maxX = rings.maxOf { ring -> ring.maxOf { it.x } }
    val minY = rings.minOf { ring -> ring.minOf { it.y } }
    val maxY = rings.maxOf { ring -> ring.maxOf { it.y } }

    operator fun contains(p: Pt): Boolean {
        if (p.x < minX || p.x > maxX || p.y < minY || p.y > maxY) return false
        var inside = false
        for (ring in rings) {
            var j = ring.size - 1
            for (i in ring.indices) {
                val a = ring[i]
                val b = ring[j]
                if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) {
                    inside = !inside
                }
                j = i
            }
        }
        return inside
    }
}

private fun snap(value: Double) = round(value / GRID) * GRID

private fun snap(x: Double, y: Double) = Pt(snap(x), snap(y))

private fun combine(areas: List<Area>, rule: (BooleanArray) -> Boolean): List<Area> {
    val usable = areas.filter { it.outline.size >= 3 }
    if (usable.isEmpty()) return emptyList()
    var reference: Double? = null
    val shapes = usable.map { area ->
        val outline = area.outline.flatten(null)
        // Everything on the side of the world where the first area is, so that areas meet across the antimeridian.
        val shift = reference?.let { WORLD * round((it - outline.first().x) / WORLD) } ?: 0.0
        if (reference == null) reference = outline.first().x
        val rings = listOf(outline) + area.holes.filter { it.size >= 3 }.map { it.flatten(outline.first().x) }
        val snapped = rings.map { ring -> ring.map { snap(it.x + shift, it.y) }.withoutRepeats() }
        Shape(snapped.filter { it.size >= 3 })
    }.filter { it.rings.isNotEmpty() }
    if (shapes.isEmpty()) return emptyList()

    val edges = shapes.flatMap { shape ->
        shape.rings.flatMap { ring -> ring.indices.map { Edge(ring[it], ring[(it + 1) % ring.size]) } }
    }
    for (i in edges.indices) {
        for (j in i + 1 until edges.size) cut(edges[i], edges[j])
    }

    val outgoing = LinkedHashMap<Pt, MutableList<Pt>>()
    val seen = HashSet<Pair<Pt, Pt>>()
    val inside = BooleanArray(shapes.size)
    for (edge in edges) {
        val dx = edge.b.x - edge.a.x
        val dy = edge.b.y - edge.a.y
        val stops =
            (edge.cuts + edge.a + edge.b).distinct().sortedBy { (it.x - edge.a.x) * dx + (it.y - edge.a.y) * dy }
        for (k in 0 until stops.size - 1) {
            val a = stops[k]
            val b = stops[k + 1]
            // Pieces that two borders share count once.
            if (!seen.add(if (a.x < b.x || (a.x == b.x && a.y < b.y)) a to b else b to a)) continue
            val px = b.x - a.x
            val py = b.y - a.y
            val length = sqrt(px * px + py * py)
            if (length == 0.0) continue
            val middle = Pt((a.x + b.x) / 2, (a.y + b.y) / 2)
            val left = Pt(middle.x - py / length * SIDE, middle.y + px / length * SIDE)
            val right = Pt(middle.x + py / length * SIDE, middle.y - px / length * SIDE)
            for (s in shapes.indices) inside[s] = left in shapes[s]
            val isLeft = rule(inside)
            for (s in shapes.indices) inside[s] = right in shapes[s]
            val isRight = rule(inside)
            when {
                isLeft == isRight -> Unit
                isLeft -> outgoing.getOrPut(a) { mutableListOf() } += b
                else -> outgoing.getOrPut(b) { mutableListOf() } += a
            }
        }
    }
    return assemble(outgoing)
}

/** Cuts both edges where they meet, also where they lie on each other. */
private fun cut(e: Edge, f: Edge) {
    if (e.maxX < f.minX || f.maxX < e.minX || e.maxY < f.minY || f.maxY < e.minY) return
    val ex = e.b.x - e.a.x
    val ey = e.b.y - e.a.y
    val fx = f.b.x - f.a.x
    val fy = f.b.y - f.a.y
    val denominator = ex * fy - ey * fx
    val gx = f.a.x - e.a.x
    val gy = f.a.y - e.a.y
    val eLength = sqrt(ex * ex + ey * ey)
    val fLength = sqrt(fx * fx + fy * fy)
    if (abs(denominator) <= 1e-12 * eLength * fLength) {
        // Parallel: they meet only when they lie on one line.
        if (abs(gx * ey - gy * ex) > GRID * eLength) return
        for (p in listOf(f.a, f.b)) if (p.liesOn(e)) e.cuts += p
        for (p in listOf(e.a, e.b)) if (p.liesOn(f)) f.cuts += p
        return
    }
    val t = (gx * fy - gy * fx) / denominator
    val u = (gx * ey - gy * ex) / denominator
    val slackE = GRID / eLength
    val slackF = GRID / fLength
    if (t < -slackE || t > 1 + slackE || u < -slackF || u > 1 + slackF) return
    val p = snap(e.a.x + ex * t, e.a.y + ey * t)
    e.cuts += p
    f.cuts += p
}

private fun Pt.liesOn(edge: Edge): Boolean {
    val dx = edge.b.x - edge.a.x
    val dy = edge.b.y - edge.a.y
    val along = ((x - edge.a.x) * dx + (y - edge.a.y) * dy) / (dx * dx + dy * dy)
    return along > 0 && along < 1
}

/** Joins the pieces to rings, turning as far left as possible, so that areas that only touch stay apart. */
private fun assemble(outgoing: Map<Pt, MutableList<Pt>>): List<Area> {
    val rings = mutableListOf<List<Pt>>()
    for (start in outgoing.keys.toList()) {
        while (outgoing[start]?.isNotEmpty() == true) {
            val ring = mutableListOf(start)
            var previous = start
            var current = outgoing.getValue(start).removeAt(0)
            while (current != start) {
                ring += current
                val choices = outgoing[current]
                if (choices.isNullOrEmpty()) break
                val heading = atan2(current.y - previous.y, current.x - previous.x)
                val next = choices.maxBy { turn(heading, atan2(it.y - current.y, it.x - current.x)) }
                choices.remove(next)
                previous = current
                current = next
            }
            if (current == start) rings += ring.withoutStraightCorners()
        }
    }
    val outlines = rings.filter { it.size >= 3 && it.signedArea() > SPLINTER }
    val holes = rings.filter { it.size >= 3 && it.signedArea() < -SPLINTER }
    val holesOf = outlines.associateWith { mutableListOf<List<Pt>>() }
    for (hole in holes) {
        // A point of the result just beside the hole, which lies in the outline it belongs to.
        val a = hole[0]
        val b = hole[1]
        val length = sqrt((b.x - a.x) * (b.x - a.x) + (b.y - a.y) * (b.y - a.y))
        val beside = Pt((a.x + b.x) / 2 - (b.y - a.y) / length * SIDE, (a.y + b.y) / 2 + (b.x - a.x) / length * SIDE)
        val outline = outlines.filter { beside in Shape(listOf(it)) }.minByOrNull { it.signedArea() } ?: continue
        holesOf.getValue(outline) += hole
    }
    return outlines.map { outline -> Area(outline.toLatLngs(), holesOf.getValue(outline).map { it.toLatLngs() }) }
}

/** How far left the new heading turns from the old one, from -π for back to π. */
private fun turn(old: Double, new: Double): Double {
    var angle = new - old
    while (angle <= -kotlin.math.PI) angle += 2 * kotlin.math.PI
    while (angle > kotlin.math.PI) angle -= 2 * kotlin.math.PI
    // Going straight back comes last.
    return if (angle == kotlin.math.PI) -kotlin.math.PI else angle
}

/** Positive for a ring with its inside on the left, the way the rings of the result go. */
private fun List<Pt>.signedArea(): Double {
    var sum = 0.0
    for (i in indices) {
        val a = this[i]
        val b = this[(i + 1) % size]
        sum += a.x * b.y - b.x * a.y
    }
    return sum / 2
}

private fun List<Pt>.withoutRepeats(): List<Pt> = filterIndexed { i, p -> p != this[(i + 1) % size] }

/** Leaves out the points where the border goes straight on, which cutting adds. */
private fun List<Pt>.withoutStraightCorners(): List<Pt> {
    var ring = withoutRepeats()
    var changed = true
    while (changed && ring.size > 3) {
        changed = false
        val kept = ring.filterIndexed { i, p ->
            val a = ring[(i - 1 + ring.size) % ring.size]
            val b = ring[(i + 1) % ring.size]
            val cross = (p.x - a.x) * (b.y - a.y) - (p.y - a.y) * (b.x - a.x)
            val length = sqrt((b.x - a.x) * (b.x - a.x) + (b.y - a.y) * (b.y - a.y))
            val between = (p.x - a.x) * (b.x - a.x) + (p.y - a.y) * (b.y - a.y) in 0.0..length * length
            !(abs(cross) <= GRID * length && between)
        }
        if (kept.size < ring.size && kept.size >= 3) {
            ring = kept
            changed = true
        }
    }
    return ring
}

/** The ring on the flat map, each corner the short way from the one before, starting near [nearX]. */
private fun List<LatLng>.flatten(nearX: Double?): List<Pt> {
    val ring = ArrayList<Pt>(size)
    for (corner in this) {
        val p = corner.toWorld(WORLD)
        val reference = ring.lastOrNull()?.x ?: nearX
        val x = reference?.let { p.x - WORLD * round((p.x - it) / WORLD) } ?: p.x
        ring += Pt(x, p.y)
    }
    return ring
}

private fun List<Pt>.toLatLngs(): List<LatLng> =
    map { ScreenPoint(it.x - WORLD * floor(it.x / WORLD), it.y).toLatLng(WORLD) }
