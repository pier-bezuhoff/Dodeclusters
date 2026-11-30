package domain

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isFinite
import core.kmath_complex.Complex
import kotlin.jvm.JvmName
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

val Offset.normalized: Offset get() =
    if (isFinite) {
        val length = getDistance()
        if (length > 0)
            this / length
        else Offset.Zero
    } else {
        this
    }

/**
 * Rotates the given offset around the origin by the given angle in degrees.
 *
 * A positive angle indicates a counterclockwise rotation in the right-handed 2D Cartesian
 * coordinate system.
 *
 * See: [Rotation matrix](https://en.wikipedia.org/wiki/Rotation_matrix)
 */
@Suppress("NOTHING_TO_INLINE")
inline fun Offset.rotatedBy(angle: Float): Offset {
    val angleInRadians = angle * PI / 180
    val cosine = cos(angleInRadians)
    val sine = sin(angleInRadians)
    return Offset(
        (x * cosine - y * sine).toFloat(),
        (x * sine + y * cosine).toFloat()
    )
}

/**
 * Rotates the given offset around [pivot] by the given [angle] in degrees.
 *
 * A positive angle indicates a counterclockwise rotation in the right-handed 2D Cartesian
 * coordinate system.
 */
@Suppress("NOTHING_TO_INLINE")
inline fun Offset.rotatedByAround(angle: Float, pivot: Offset): Offset =
    (this - pivot).rotatedBy(angle) + pivot

/** CW angle in `[-PI; PI]` */
fun Offset.angleRad(other: Offset): Float =
    atan2(
        x*other.y - y*other.x,
        x*other.x + y*other.y
    )

/** CW angle in `[-180; 180]` */
fun Offset.angleDeg(other: Offset): Float =
    atan2(
        x*other.y - y*other.x,
        x*other.x + y*other.y
    ).degrees

/** B.angleDeg(A, C) measures angle ABC with A being the pivot */
fun Offset.angleDeg(position1: Offset, position2: Offset): Float =
    (position1 - this).angleDeg(position2 - this)

fun Offset.angleCos(other: Offset): Double {
    return (x.toDouble()*other.x + y*other.y)/getDistance()/other.getDistance()
}

fun Offset.angleSin(other: Offset): Double {
    return (x.toDouble()*other.y - y*other.x)/getDistance()/other.getDistance()
}

fun Offset.toComplex(): Complex =
    Complex(x, y)

@JvmName("averageOfOffsets")
fun Iterable<Offset>.average(): Offset {
    var n = 0
    var sumX = 0f
    var sumY = 0f
    for ((x, y) in this) {
        n += 1
        sumX += x
        sumY += y
    }
    return if (n == 0)
        Offset.Zero
    else
        Offset(sumX/n, sumY/n)
}