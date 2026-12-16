package com.dauvalter.mapflare.sample.race

import androidx.compose.ui.graphics.Color
import com.dauvalter.mapflare.core.LatLng
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** An invented race. The people and their times are not real, the streets are. */
internal val race = Race(
    name = "Waterfront Run",
    place = "San Francisco",
    route = Route(decodePolyline(ROUTE)),
    racers = listOf(
        Racer(
            "Maya",
            Look(Color(0xFFC8FF4D), Skin.Tan, Hair.Bun, Color(0xFF3A2418)),
            "206 207 205 201 197 193 186 179 175 172",
        ),
        Racer(
            "Jonas",
            Look(Color(0xFFFF6B57), Skin.Light, Hair.Short, Color(0xFFE0B05C)),
            "186 187 190 196 202 208 212 211 206 200",
        ),
        Racer(
            "Aiko",
            Look(Color(0xFF4DD8FF), Skin.Light, Hair.Bob, Color(0xFF15151C)),
            "198 199 198 198 198 197 196 195 194 190",
        ),
        Racer(
            "Tariq",
            Look(Color(0xFFA98BFF), Skin.Brown, Hair.Curly, Color(0xFF1E1512)),
            "193 193 195 197 200 199 197 195 191 188",
        ),
        Racer(
            "Lena",
            Look(Color(0xFFFFC24D), Skin.Light, Hair.Long, Color(0xFFB5502B)),
            "202 202 201 201 202 201 201 200 199 196",
        ),
        Racer(
            "Mateo",
            Look(Color(0xFFFF7AC6), Skin.Tan, Hair.Cap, Color(0xFF2A1B14)),
            "190 193 199 206 209 209 210 210 208 204",
        ),
        Racer(
            "Zuri",
            Look(Color(0xFF5DF2B0), Skin.Dark, Hair.Bun, Color(0xFF120C0A)),
            "207 206 205 204 203 203 203 202 201 198",
        ),
        Racer(
            "Finn",
            Look(Color(0xFF6E9BFF), Skin.Light, Hair.Curly, Color(0xFF9A4A22)),
            "211 210 210 210 211 212 212 211 210 206",
        ),
    ),
)

/** Made with OpenStreetMap data, © OpenStreetMap contributors. */
private const val ROUTE =
    """qeueFdi`jVaJbI}[vX{BvAkAfAUZk@lA_I|LaAnBwCjHoA`F{BtHQjAIhB?z@BTXt@@PCz@c@~F?fA|Exu@N|@NZpA""" +
        """|AhAbCPt@LdB?b@Gf@Md@q@|@g@bB_@|@e@r@oAzA}@`@STI^GlFDb@H^PZhBdCl@l@jCfAPVDXS|BHdCClAOjC[jD""" +
        """s@tEBx@VjFGXQPo@TMPAXlC~a@FVLLT@rAIRDLTH|@fBrY@^SrAB`APnC@^EXuCrGUx@C^d@lHZhDfE~o@ApDNdHBr""" +
        """FGtBIjAm@nFW~@q@tAqBfDeAvAu@h@wB|@yAbA_BfBw@pAc@z@Y`AYbBIbBa@bEGvAGnEOjAm@vC]bAU\oAt@}@dA"""

internal class Race(val name: String, val place: String, val route: Route, val racers: List<Racer>) {
    val longestTime: Double = racers.maxOf { it.finishTime(route.length) }

    /** The racers at [time], the first one first. */
    fun standings(time: Double): List<Standing> {
        val places = racers.map { racer ->
            val finish = racer.finishTime(route.length)
            Standing(racer, racer.distanceAt(time).coerceAtMost(route.length), finish.takeIf { it <= time }, 0.0)
        }.sortedWith(compareByDescending<Standing> { it.distance }.thenBy { it.finishTime ?: 0.0 })
        val first = places.first()
        return places.map { place ->
            val gap = when {
                place.finishTime != null -> place.finishTime - first.racer.finishTime(route.length)
                else -> time - first.racer.timeAt(place.distance)
            }
            place.copy(gap = gap.coerceAtLeast(0.0))
        }
    }
}

/**
 * @property distance In metres from the start.
 * @property gap Seconds behind the leader at the same spot.
 */
internal data class Standing(val racer: Racer, val distance: Double, val finishTime: Double?, val gap: Double)

/** @param splits Seconds for every kilometre. */
internal class Racer(val name: String, val look: Look, splits: String) {
    private val splits = splits.split(' ').map { it.toDouble() }

    /** The moment of passing every kilometre. */
    private val passed = this.splits.runningFold(0.0, Double::plus)

    fun distanceAt(time: Double): Double {
        val km = passed.indexOfLast { it <= time }.coerceIn(0, splits.lastIndex)
        return (km + (time - passed[km]) / splits[km]) * 1000
    }

    fun timeAt(distance: Double): Double {
        val km = (distance / 1000).toInt().coerceIn(0, splits.lastIndex)
        return passed[km] + (distance / 1000 - km) * splits[km]
    }

    fun finishTime(length: Double): Double = timeAt(length)

    fun paceAt(distance: Double): Double = splits[(distance / 1000).toInt().coerceIn(0, splits.lastIndex)]
}

/** Measures along a line, in metres. Good enough for a city, not for the world. */
internal class Route(val points: List<LatLng>) {
    private val metersPerLongitude = METERS_PER_DEGREE * cos(points.first().latitude * PI / 180)
    private val passed = points.zipWithNext(::metersBetween).runningFold(0.0, Double::plus)

    val length: Double get() = passed.last()

    fun at(distance: Double): LatLng {
        val i = segmentAt(distance)
        val t = ((distance - passed[i]) / (passed[i + 1] - passed[i])).coerceIn(0.0, 1.0)
        val (from, to) = points[i] to points[i + 1]
        return LatLng(
            from.latitude + (to.latitude - from.latitude) * t,
            from.longitude + (to.longitude - from.longitude) * t,
        )
    }

    fun upTo(distance: Double): List<LatLng> = points.take(segmentAt(distance) + 1) + at(distance)

    /** The direction between two places on the line, in degrees clockwise from north. */
    fun bearing(from: Double, to: Double): Double {
        val a = at(from.coerceIn(0.0, length))
        val b = at(to.coerceIn(0.0, length))
        val east = (b.longitude - a.longitude) * metersPerLongitude
        val north = (b.latitude - a.latitude) * METERS_PER_DEGREE
        return atan2(east, north) * 180 / PI
    }

    fun move(from: LatLng, meters: Double, bearing: Double) = LatLng(
        from.latitude + meters * cos(bearing * PI / 180) / METERS_PER_DEGREE,
        from.longitude + meters * sin(bearing * PI / 180) / metersPerLongitude,
    )

    private fun segmentAt(distance: Double) = passed.indexOfLast { it <= distance }.coerceIn(0, points.size - 2)

    private fun metersBetween(a: LatLng, b: LatLng) = hypot(
        (b.longitude - a.longitude) * metersPerLongitude,
        (b.latitude - a.latitude) * METERS_PER_DEGREE,
    )

    private companion object {
        const val METERS_PER_DEGREE = 111_320.0
    }
}

private fun decodePolyline(encoded: String): List<LatLng> {
    var i = 0

    fun next(): Int {
        var result = 0
        var shift = 0
        do {
            val bits = encoded[i++].code - 63
            result = result or ((bits and 0x1F) shl shift)
            shift += 5
        } while (bits >= 0x20)
        return if (result and 1 != 0) (result shr 1).inv() else result shr 1
    }

    var latitude = 0
    var longitude = 0
    return buildList {
        while (i < encoded.length) {
            latitude += next()
            longitude += next()
            add(LatLng(latitude / 1e5, longitude / 1e5))
        }
    }
}
