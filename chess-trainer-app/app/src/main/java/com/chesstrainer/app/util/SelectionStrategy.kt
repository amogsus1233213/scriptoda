package com.chesstrainer.app.util

import java.util.Random

data class PickResult(val index: Int, val promoted: Boolean, val gap: Int)

class SelectionStrategy private constructor(private val rng: Random) {

    companion object {
        fun create(seed: Long? = null) = SelectionStrategy(if (seed != null) Random(seed) else Random())
    }

    fun <T> pick(items: List<T>, scoreOf: (T) -> Int, margin: Int = 40, pct: Int = 25): PickResult {
        if (items.size <= 1) return PickResult(0, false, 0)
        val top = scoreOf(items[0])
        val close = items.indices.filter { scoreOf(items[it]) >= top - margin }
        if (close.size <= 1 || rng.nextInt(100) >= pct) return PickResult(0, false, 0)
        val picked = close[rng.nextInt(close.size)]
        return PickResult(picked, picked != 0, top - scoreOf(items[picked]))
    }
}
