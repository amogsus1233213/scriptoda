package com.chesstrainer.app.util

import java.util.Random

class PresentationTimer private constructor(private val rng: Random) {

    companion object {
        fun create(seed: Long? = null) = PresentationTimer(if (seed != null) Random(seed) else Random())
    }

    fun computeWait(difficulty: Int, obvious: Boolean): Long {
        val base = when {
            obvious -> 200L + rng.nextInt(600)
            difficulty > 70 -> 1500L + rng.nextInt(3500)
            difficulty > 40 -> 500L + rng.nextInt(2500)
            else -> 300L + rng.nextInt(1500)
        }
        val jitter = (base * 0.3 * (rng.nextDouble() * 2.0 - 1.0)).toLong()
        return (base + jitter).coerceIn(100L, 8000L)
    }

    fun rateDifficulty(optionCount: Int, spread: Int, lateStage: Boolean): Int {
        var score = 20
        score += (optionCount - 1).coerceAtLeast(0) * 15
        score -= (spread / 20).coerceAtMost(30)
        if (lateStage) score -= 10
        return score.coerceIn(0, 100)
    }
}
