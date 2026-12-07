package com.aminox.randomvideoclips

import kotlin.random.Random

/** Same ranges and clamping rules as the Termux script (clip_script.sh). */
object ClipPlan {
    const val CLIP_SECONDS = 60L
    const val COUNT = 5

    val ranges: List<Pair<Double, Double>> = listOf(
        0.0 to 0.20,
        0.30 to 0.45,
        0.45 to 0.60,
        0.60 to 0.80,
        0.80 to 0.95
    )

    /** Start second of every clip. */
    fun starts(durationSec: Double): List<Long> {
        val maxStart = Math.round(durationSec - CLIP_SECONDS)
        val out = ArrayList<Long>()
        for (r in ranges) {
            var min = Math.round(durationSec * r.first)
            var max = Math.round(durationSec * r.second)
            if (max > maxStart) max = maxStart
            if (min > max) min = max
            out.add(min + Random.nextLong(0L, max - min + 1L))
        }
        return out
    }
}
