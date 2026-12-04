package com.micbooster

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min

/**
 * Усиление голоса: перенесено из плагина exteraGram (mic_booster).
 *
 *  - gain  — общее усиление сигнала
 *  - bass  — сколько низкочастотной составляющей (one-pole low-pass ~130 Гц) добавить
 *  - limiter — мягкий лимитер: сглаживает выше порога, чтобы не было жёсткого клиппинга
 */
class Boost(sampleRate: Int) {

    private val alpha: Float = min(0.5, 2.0 * PI * 130.0 / sampleRate).toFloat()
    private var lp = 0f

    var gain: Float = GAIN_VALUES[DEFAULT_GAIN_INDEX]
    var bass: Float = BASS_VALUES[DEFAULT_BASS_INDEX]
    var limiter: Boolean = true

    fun reset() {
        lp = 0f
    }

    /** Обрабатывает первые [len] отсчётов буфера на месте. */
    fun process(buf: ShortArray, len: Int) {
        for (i in 0 until len) {
            val s = buf[i].toFloat()
            lp += alpha * (s - lp)
            var y = s * gain + lp * (bass * gain)
            if (limiter) y = softLimit(y)
            buf[i] = y.coerceIn(-32768f, 32767f).toInt().toShort()
        }
    }

    private fun softLimit(y: Float): Float {
        val a = abs(y)
        if (a <= KNEE) return y
        val d = a - KNEE
        val out = KNEE + d / (1f + d * RANGE_INV)
        return if (y < 0f) -out else out
    }

    companion object {
        private const val KNEE = 16384f
        private const val RANGE = 16000f
        private const val RANGE_INV = 1f / RANGE

        val GAIN_VALUES = floatArrayOf(1f, 2f, 3f, 4f, 6f, 8f, 10f, 13f, 16f, 20f, 25f, 30f)
        val BASS_VALUES = floatArrayOf(0f, 0.5f, 1.0f, 1.6f, 2.4f)

        const val DEFAULT_GAIN_INDEX = 5   // x8
        const val DEFAULT_BASS_INDEX = 2   // 1.0
    }
}
