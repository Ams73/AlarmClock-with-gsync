package com.anindra.alarmclockwithsync.util

import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Current time in the device's *current* zone. Deliberately not a captured java.time.Clock,
 * because the zone can change while the process is alive (TIMEZONE_CHANGED).
 */
@Singleton
open class TimeProvider @Inject constructor() {
    open fun now(): ZonedDateTime = ZonedDateTime.now()
    fun nowMillis(): Long = now().toInstant().toEpochMilli()
}
