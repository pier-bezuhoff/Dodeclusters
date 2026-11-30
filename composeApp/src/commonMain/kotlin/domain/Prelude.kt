@file:Suppress("NOTHING_TO_INLINE")

package domain

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

// we unironically need Prelude for kotlin...

/** 2*[PI], 360°, 1 whole turn */
const val TAU: Double = 2*PI

const val PI_DIVIDED_BY_180: Double = PI/180.0
const val I80_DIVIDED_BY_PI: Double = 180.0/PI

/** Index of an array */
typealias Ix = Int

/** [fractionalDigits] = digits after the decimal point */
fun Number.round(fractionalDigits: Int): Double {
    val x = this.toDouble()
    val factor = 10.0.pow(fractionalDigits)
    val rounded = (x * factor).roundToInt()/factor
    return rounded
}

/** {integer digits}.{[fractionalDigits]} */
fun Number.formatDecimals(
    fractionalDigits: Int,
    showTrailingZeroes: Boolean = true
): String {
    val x = this.toDouble() // 12.3456
    val isNegative = x < 0.0
    val factor = 10.0.pow(fractionalDigits).roundToInt() // 100 (fractionalDigits = 2)
    val x00 = (abs(x) * factor).roundToInt() // 1234.56 -> 1235
    val integerPart: Int = x00.div(factor) // 12
    val fractionalPart: Int = x00 - integerPart*factor // 35
    val nFractionalPartDigits = fractionalPart.toString().length
    val interimZeroes = "0".repeat(
        max(0, fractionalDigits - nFractionalPartDigits)
    )
    val sign = if (isNegative) "-" else ""
    return if (showTrailingZeroes && fractionalDigits > 0)
        "$sign$integerPart.$interimZeroes$fractionalPart" // 12.35
    else if (fractionalPart != 0)
        "$sign$integerPart.$interimZeroes$fractionalPart".trimEnd('0')
    else "$sign$integerPart"
} // -0.6666666, 3   f=1000   x*f = -666.6666  x00=-667   ip=-1   fp=333  -> -1.333

/** [x] >= 0 => +1, otherwise => -1 */
fun signNonZero(x: Double): Int =
    if (x >= 0)
        +1
    else -1

fun Double.divideWithRemainder(divisor: Double): Double =
    floor(this/divisor)

/** radian-to-degree conversion */
inline val Double.degrees: Float get() =
    (this*I80_DIVIDED_BY_PI).toFloat()

/** radian-to-degree conversion */
inline val Float.degrees: Float get() =
    (this*I80_DIVIDED_BY_PI).toFloat()

/** degree-to-radian conversion */
inline val Float.radians: Double get() =
    this*PI_DIVIDED_BY_180

inline fun Double.pow2(): Double =
    this*this

inline fun Float.pow2(): Float =
    this*this

inline fun squareSum(dx: Float, dy: Float): Float =
    dx*dx + dy*dy

inline fun squareSum(dx: Double, dy: Double): Double =
    dx*dx + dy*dy

inline fun squareDiff(dx: Float, dy: Float): Float =
    dx*dx - dy*dy

inline fun squareDiff(dx: Double, dy: Double): Double =
    dx*dx - dy*dy

/** `this` => [result] */
inline infix fun Boolean.entails(result: Boolean): Boolean =
    !this or result

// sum types doko
inline fun <reified A, reified B> tryCatch2(
    crossinline tryBlock: () -> Unit,
    crossinline catchBlock: (Exception) -> Unit,
    crossinline finallyBlock: () -> Unit = {}
) where A : Exception, B : Exception {
    try {
        tryBlock()
    } catch (e: Exception) {
        when (e) {
            is A -> catchBlock(e)
            is B -> catchBlock(e)
            else -> throw e
        }
    } finally {
        finallyBlock()
    }
}

/** `(A \ B) U (B \ A)`, symmetric difference */
infix fun <T> Set<T>.xor(other: Set<T>): Set<T> =
    (this - other).union(other - this)

/** To be used in `when` pattern matching in cases that should NEVER be reached */
@Throws(IllegalStateException::class)
inline fun never(info: Any? = ""): Nothing =
    throw IllegalStateException(if (info == "") "Never" else "Never ($info)")

/**
 * Allows you to feel when [something] changes.
 *
 * Does nothing, use it to manually introduce dependence on [something]'s state
 * into the caller's scope.
 */
fun hug(something: Any?) {}
