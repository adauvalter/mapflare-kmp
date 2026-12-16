package com.dauvalter.mapflare.location

import kotlin.math.abs

/** Compasses tremble. Smaller turns than this are not worth a new location. */
private const val MIN_TURN = 2.0

/** [new] if it differs enough from [old], otherwise [old]. */
internal fun steadyHeading(old: Double?, new: Double): Double {
    if (old == null) return new.mod(360.0)
    val turn = (new - old + 180).mod(360.0) - 180
    return if (abs(turn) < MIN_TURN) old else new.mod(360.0)
}
