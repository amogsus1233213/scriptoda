package com.chesstrainer.app.util

import java.util.Random

class PresentationTimer private constructor(private val rng: Random) {

    companion object {
        fun create(seed: Long? = null) = PresentationTimer(if (seed != null) Random(seed) else Random())
    }

    fun computeWait(difficulty: Int, obvious: Boolean): Long = 0L

    fun rateDifficulty(optionCount: Int, spread: Int, lateStage: Boolean): Int = 0
}
