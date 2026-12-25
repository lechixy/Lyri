package com.lechixy.lyri.util

import android.icu.text.RelativeDateTimeFormatter
import android.icu.text.RelativeDateTimeFormatter.RelativeDateTimeUnit
import java.time.Instant
import java.util.Locale
import kotlin.math.abs

object FormatUtils {
    /** Such as "3 days ago" in [locale]. */
    fun formatRelativeTime(start: Instant, locale: Locale, now: Instant = Instant.now()): String {
        val seconds = (now.toEpochMilli() - start.toEpochMilli()) / 1000.0
        val (divisor, unit) = when (abs(seconds)) {
            in 0.0..<3600.0 -> 60.0 to RelativeDateTimeUnit.MINUTE
            in 3600.0..<86400.0 -> 3600.0 to RelativeDateTimeUnit.HOUR
            in 86400.0..<604800.0 -> 86400.0 to RelativeDateTimeUnit.DAY
            in 604800.0..<2592000.0 -> 604800.0 to RelativeDateTimeUnit.WEEK
            in 2592000.0..<31536000.0 -> 2592000.0 to RelativeDateTimeUnit.MONTH
            else -> 31536000.0 to RelativeDateTimeUnit.YEAR
        }
        return RelativeDateTimeFormatter.getInstance(locale).formatNumeric(-(seconds / divisor).toLong().toDouble(), unit)
    }
}
