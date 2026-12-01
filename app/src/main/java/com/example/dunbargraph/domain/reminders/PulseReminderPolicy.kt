package com.example.dunbargraph.domain.reminders

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Pure Kotlin policy for relationship pulse check-in reminders.
 * Zero Android dependencies.
 *
 * Rules:
 * - Interval by current ring: 5 -> 90 d, 15 -> 90 d, 50 -> 180 d. Ring 150 & Outer never due.
 * - lastMeasured = latest pulse_checks timestamp; if none, node's classified-at date.
 * - Due when daysSince(lastMeasured) >= interval.
 * - Dueness strictly independent of drift state, silence days, or closeness.
 * - shouldNotify: dueCount > 0, at least 7 days since last notification, and outside quiet hours 21:00-08:00.
 */
object PulseReminderPolicy {

    val INTERVAL_DAYS: Map<Int, Long> = mapOf(
        5 to 90L,
        15 to 90L,
        50 to 180L
    )

    const val MIN_DAYS_BETWEEN_NOTIFICATIONS: Long = 7L
    val QUIET_HOURS_START: LocalTime = LocalTime.of(21, 0)
    val QUIET_HOURS_END: LocalTime = LocalTime.of(8, 0)

    fun reminderIntervalDays(ring: Int?): Long? {
        if (ring == null) return null
        return INTERVAL_DAYS[ring]
    }

    fun isDue(
        currentRing: Int?,
        lastMeasured: LocalDate,
        now: LocalDate
    ): Boolean {
        val interval = reminderIntervalDays(currentRing) ?: return false
        val elapsedDays = java.time.temporal.ChronoUnit.DAYS.between(lastMeasured, now)
        return elapsedDays >= interval
    }

    fun isDue(
        currentRing: Int?,
        lastPulseEpochMs: Long?,
        classifiedAtEpochMs: Long,
        nowEpochMs: Long
    ): Boolean {
        val interval = reminderIntervalDays(currentRing) ?: return false
        val lastMeasuredEpochMs = lastPulseEpochMs ?: classifiedAtEpochMs
        val elapsedDays = (nowEpochMs - lastMeasuredEpochMs) / 86_400_000L
        return elapsedDays >= interval
    }

    fun isQuietHours(localTime: LocalTime): Boolean {
        return localTime >= QUIET_HOURS_START || localTime < QUIET_HOURS_END
    }

    fun shouldNotify(
        now: LocalDate,
        lastNotifiedEpochDay: Long,
        dueCount: Int,
        localTime: LocalTime
    ): Boolean {
        if (dueCount <= 0) return false
        if (isQuietHours(localTime)) return false
        if (lastNotifiedEpochDay > 0 && (now.toEpochDay() - lastNotifiedEpochDay) < MIN_DAYS_BETWEEN_NOTIFICATIONS) {
            return false
        }
        return true
    }

    fun shouldNotify(
        nowEpochMs: Long,
        lastNotifiedEpochDay: Long,
        dueCount: Int,
        localTime: LocalTime,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        val nowDate = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
        return shouldNotify(nowDate, lastNotifiedEpochDay, dueCount, localTime)
    }

    fun buildNotificationText(dueCount: Int): String {
        return if (dueCount == 1) {
            "1 relationship is due for a quick check-in"
        } else {
            "$dueCount relationships are due for a quick check-in"
        }
    }

    fun listRunHours(startHour: Int): List<Int> {
        val normStart = ((startHour % 24) + 24) % 24
        return (0..3).map { k -> (normStart + 6 * k) % 24 }
    }

    fun computeRunHours(startHour: Int): List<Int> = listRunHours(startHour)
}
