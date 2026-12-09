package com.pieceofsheit.watchremote.wear

object Sensitivity {
    const val SLOW = 0
    const val NORMAL = 1
    const val FAST = 2

    fun clamp(level: Int): Int = level.coerceIn(SLOW, FAST)

    fun scale(level: Int): Float = when (clamp(level)) {
        SLOW -> 0.55f
        FAST -> 1.9f
        else -> 1.0f
    }

    /**
     * Absolute pointer range. Slow means a wider angular range (more wrist
     * travel, finer control); fast means a narrower range.
     */
    fun rangeScale(level: Int): Float = when (clamp(level)) {
        SLOW -> 1.3f
        FAST -> 0.75f
        else -> 1.0f
    }
}
