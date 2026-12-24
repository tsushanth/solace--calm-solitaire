package com.factory.solacecalmsolitaire.engine

/**
 * SplitMix64 (Steele, Lea & Flood; reference constants by Vigna). Kept in-app so a seed
 * produces the same sequence on every build, unlike kotlin.random whose algorithm may change.
 */
internal class SplitMix64(seed: Long) {
    private var state: ULong = seed.toULong()

    fun nextULong(): ULong {
        state += 0x9E3779B97F4A7C15uL
        var z = state
        z = (z xor (z shr 30)) * 0xBF58476D1CE4E5B9uL
        z = (z xor (z shr 27)) * 0x94D049BB133111EBuL
        return z xor (z shr 31)
    }
}

/** Fisher-Yates shuffle with a fixed index mapping, so it never depends on library changes. */
internal fun <T> List<T>.stableShuffled(next: () -> ULong): List<T> {
    val result = toMutableList()
    for (i in result.lastIndex downTo 1) {
        val j = (next() % (i + 1).toULong()).toInt()
        val tmp = result[i]
        result[i] = result[j]
        result[j] = tmp
    }
    return result
}
