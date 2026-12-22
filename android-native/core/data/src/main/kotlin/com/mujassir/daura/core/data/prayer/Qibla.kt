package com.mujassir.daura.core.data.prayer

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** The way to the Kaaba. */
object Qibla {
    const val LATITUDE = 21.422487
    const val LONGITUDE = 39.826206

    /** Degrees clockwise from true north, 0 to 360. */
    fun bearing(latitude: Double, longitude: Double): Double {
        val from = Math.toRadians(latitude)
        val to = Math.toRadians(LATITUDE)
        val across = Math.toRadians(LONGITUDE - longitude)
        val x = sin(across) * cos(to)
        val y = cos(from) * sin(to) - sin(from) * cos(to) * cos(across)
        return (Math.toDegrees(atan2(x, y)) + 360) % 360
    }

    fun distanceKm(latitude: Double, longitude: Double): Double {
        val from = Math.toRadians(latitude)
        val to = Math.toRadians(LATITUDE)
        val up = sin((to - from) / 2)
        val across = sin(Math.toRadians(LONGITUDE - longitude) / 2)
        return 2 * 6371.0088 * asin(min(1.0, sqrt(up * up + cos(from) * cos(to) * across * across)))
    }

    /** How far to turn from [heading] to [bearing]: -180 to 180, above 0 is to the right. */
    fun turn(bearing: Double, heading: Double): Double = (((bearing - heading + 540) % 360 + 360) % 360) - 180

    /** One of eight directions, such as "W". */
    fun compassPoint(bearing: Double): String = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[(bearing / 45).roundToInt().mod(8)]
}
