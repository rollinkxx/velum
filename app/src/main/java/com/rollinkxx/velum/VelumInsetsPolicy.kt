package com.rollinkxx.velum

/** Perhitungan padding murni: padding desain + inset sistem, tanpa saling menimpa. */
internal object VelumInsetsPolicy {
    fun padded(initial: IntArray, left: Int, top: Int, right: Int, bottom: Int): IntArray {
        require(initial.size == 4) { "initial padding harus 4 nilai" }
        return intArrayOf(
            initial[0] + left,
            initial[1] + top,
            initial[2] + right,
            initial[3] + bottom
        )
    }
}
