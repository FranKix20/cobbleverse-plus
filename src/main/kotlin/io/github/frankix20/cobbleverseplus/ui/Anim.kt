package io.github.frankix20.cobbleverseplus.ui

import net.minecraft.Util
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Animaciones basadas en tiempo real (no en ticks), fluidas a cualquier FPS. */
object Anim {
    fun now(): Long = Util.getMillis()

    fun progress(startMs: Long, durationMs: Long): Float =
        if (durationMs <= 0L) 1f else ((now() - startMs).toFloat() / durationMs).coerceIn(0f, 1f)

    fun easeOutCubic(t: Float): Float {
        val u = 1f - t
        return 1f - u * u * u
    }

    fun easeOutBack(t: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val u = t - 1f
        return 1f + c3 * u * u * u + c1 * u * u
    }

    /** 0..1..0 con el periodo indicado. */
    fun pulse(periodMs: Long): Float {
        val phase = (now() % periodMs).toFloat() / periodMs
        return ((sin(phase * 2.0 * PI) + 1.0) / 2.0).toFloat()
    }

    /** Número que "sube" desde 0 hasta [value] durante [durationMs] (estilo tragamonedas). */
    fun countUp(value: Int, startMs: Long, durationMs: Long = 700L): Int =
        if (durationMs <= 0L) value else (value * easeOutCubic(progress(startMs, durationMs))).toInt()

    /** Factor de suavizado exponencial independiente del FPS. */
    fun smoothing(dtMs: Long, timeConstantMs: Float): Float =
        if (timeConstantMs <= 0f) 1f else (1f - exp(-dtMs / timeConstantMs))
}

object Colors {
    fun alpha(c: Int): Int = (c ushr 24) and 0xFF

    fun withAlpha(c: Int, mul: Float): Int {
        val a = (alpha(c) * mul.coerceIn(0f, 1f)).toInt()
        return (a shl 24) or (c and 0xFFFFFF)
    }

    fun mix(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        fun ch(shift: Int): Int {
            val x = (a ushr shift) and 0xFF
            val y = (b ushr shift) and 0xFF
            return (x + (y - x) * k).toInt() and 0xFF
        }
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    fun darken(c: Int, amount: Float): Int = mix(c, c and 0xFF000000.toInt(), amount)

    fun hp(fraction: Float): Int = when {
        fraction > 0.5f -> 0xFF4ADE80.toInt()
        fraction > 0.2f -> 0xFFFACC15.toInt()
        else -> 0xFFF87171.toInt()
    }
}
