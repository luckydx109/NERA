package com.adshield.app.ui.liquid

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Positions of the nine background liquid shapes at [time] seconds.
 * They travel in pairs: the partner circles in and out so the two keep merging and splitting.
 * [out] holds (x, y, radius, colourIndex) per shape, with x/y measured in screen widths.
 */
internal fun fillBackgroundDrops(time: Float, heightRatio: Float, out: FloatArray) {
    for (i in 0 until BACKGROUND_DROP_COUNT) {
        val pair = i / 2
        var x = 0.50f + 0.44f * sin(time * (0.070f + 0.011f * pair) + pair * 2.35f + 0.6f)
        val lane = 0.10f + pair * 0.2731f
        var y = heightRatio * (lane - floor(lane)) +
            0.13f * sin(time * (0.095f + 0.008f * pair) + pair * 1.7f)
        if (i % 2 == 1) {
            val angle = time * (0.33f + 0.05f * pair) + pair * 2.0f
            val reach = 0.125f + 0.080f * sin(time * 0.47f + pair * 1.3f)
            x += cos(angle) * reach
            y += sin(angle) * reach
        }
        val size = i * 0.618f + 0.35f
        out[i * 4] = x
        out[i * 4 + 1] = y
        out[i * 4 + 2] = 0.072f + 0.088f * (size - floor(size))
        out[i * 4 + 3] = (pair % 3).toFloat()
    }
}

internal const val BACKGROUND_DROP_COUNT = 9
