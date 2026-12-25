package com.lechixy.lyri.util

import android.os.SystemClock
import javax.inject.Inject

/** Clock seam so timing logic can be tested without Android. */
interface TimeSource {
    fun elapsedRealtime(): Long
    fun currentTimeMillis(): Long
}

class SystemTimeSource @Inject constructor() : TimeSource {
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
    override fun currentTimeMillis(): Long = System.currentTimeMillis()
}
