package com.example.dunbargraph.domain.engine

import java.time.Duration
import java.time.Instant

/**
 * Pure Kotlin port of dunbar_engine.py with no Android dependencies.
 * Outer ring (beyond 150) is represented as null.
 * Verdicts: STABLE | DECAY | PROMOTE.
 */
object DunbarEngine {

    val RINGS: List<Int> = listOf(5, 15, 50, 150)

    val BASE_DAYS: Map<Int, Long> = mapOf(
        5 to 14L,
        15 to 30L,
        50 to 90L,
        150 to 180L
    )

    val PULSE_DAYS: Map<Int, Long> = mapOf(
        5 to 7L,
        15 to 30L,
        50 to 90L,
        150 to 365L
    )

    val MIN_CLOSE: Map<Int, Int> = mapOf(
        5 to 9,
        15 to 7,
        50 to 5,
        150 to 3
    )

    val CAPACITY: Map<Int, Int> = mapOf(
        5 to 5,
        15 to 10,
        50 to 35,
        150 to 100
    )

    val MULT: Map<String, Double> = mapOf(
        "ROMANTIC_PARTNER" to 1.0,
        "KINSHIP_FAMILY" to 3.0,
        "CHOSEN_FRIEND" to 1.0,
        "PROFESSIONAL_FUNCTIONAL" to 0.5
    )

    const val NON_BIO_KIN_MULT: Double = 1.0
    const val DRIFT_RATIO: Double = 1.0
    const val DECAY_RATIO: Double = 2.0
    const val STREAK_REQUIRED: Int = 2

    fun idx(ring: Int?): Int {
        return if (ring == null) RINGS.size else RINGS.indexOf(ring)
    }

    fun ringAt(i: Int): Int? {
        return if (i >= RINGS.size) null else RINGS[i]
    }

    fun multiplier(node: DunbarNode): Double {
        val rel = node.relationship
        if (!MULT.containsKey(rel.type)) {
            throw IllegalArgumentException("unknown relationship type: ${rel.type}")
        }
        if (rel.type == "KINSHIP_FAMILY" && !rel.isBiologicalKin) {
            return NON_BIO_KIN_MULT
        }
        return MULT[rel.type] ?: 1.0
    }

    fun evaluateDrift(node: DunbarNode, now: Instant): DriftResult {
        val ring = node.classification.currentRing
            ?: return DriftResult(
                driftState = "STABLE",
                elapsedDays = 0.0,
                effectiveThresholdDays = null
            )

        val thr = (BASE_DAYS[ring] ?: 0L).toDouble() * multiplier(node)
        val anchor = node.metrics.lastTouchpointAt ?: node.classification.classifiedAt
        val seconds = Duration.between(anchor, now).seconds + (Duration.between(anchor, now).nano / 1_000_000_000.0)
        val elapsed = maxOf(seconds / 86400.0, 0.0)

        val state = when {
            elapsed >= DECAY_RATIO * thr -> "DECAY"
            elapsed >= DRIFT_RATIO * thr -> "DRIFT_ALERT"
            else -> "STABLE"
        }

        val roundedElapsed = Math.round(elapsed * 100.0) / 100.0
        return DriftResult(
            driftState = state,
            elapsedDays = roundedElapsed,
            effectiveThresholdDays = thr
        )
    }

    fun evaluatePulse(node: DunbarNode): PulseEvaluation? {
        val p = node.metrics.latestPulse ?: return null
        if (p.processed) return null

        if (p.closeness !in 1..10 || p.intervalDays <= 0) {
            throw IllegalArgumentException("invalid pulse: closeness must be 1-10 and interval_days > 0")
        }

        val m = multiplier(node)
        val byCloseness = RINGS.firstOrNull { r -> p.closeness >= (MIN_CLOSE[r] ?: Int.MAX_VALUE) }
        val byInterval = RINGS.firstOrNull { r -> p.intervalDays.toDouble() <= (PULSE_DAYS[r] ?: 0L).toDouble() * m }
        val pulseRing = ringAt(maxOf(idx(byCloseness), idx(byInterval))) // outer of the two

        val cur = idx(node.classification.currentRing)
        var up = node.metrics.promoteStreak
        var down = node.metrics.demoteStreak
        val direction: String

        if (idx(pulseRing) < cur) {
            direction = "PROMOTE"
            up += 1
            down = 0
        } else if (idx(pulseRing) > cur) {
            direction = "DEMOTE"
            up = 0
            down += 1
        } else {
            direction = "HOLD"
            up = 0
            down = 0
        }

        return PulseEvaluation(
            pulseRing = pulseRing,
            ringByCloseness = byCloseness,
            ringByInterval = byInterval,
            direction = direction,
            promoteStreak = up,
            demoteStreak = down
        )
    }

    fun evaluateNode(
        node: DunbarNode,
        now: Instant? = null,
        ringOccupancy: Map<Int, Int>? = null
    ): EvaluationResult {
        val nowDt = now ?: Instant.now()
        val current = node.classification.currentRing
        val cur = idx(current)

        val drift = evaluateDrift(node, nowDt)
        val pulse = evaluatePulse(node)

        var up = pulse?.promoteStreak ?: node.metrics.promoteStreak
        var down = pulse?.demoteStreak ?: node.metrics.demoteStreak

        var verdict = "STABLE"
        var reason = "NO_CHANGE"
        var target = cur
        var blocked = false

        if (drift.driftState == "DECAY") {
            verdict = "DECAY"
            reason = "DRIFT_DECAY"
            target = minOf(cur + 1, RINGS.size)
        } else if (down >= STREAK_REQUIRED) {
            verdict = "DECAY"
            reason = "PULSE_DEMOTE"
            target = minOf(cur + 1, RINGS.size)
        } else if (up >= STREAK_REQUIRED && drift.driftState == "STABLE" && cur > 0) {
            val dest = RINGS[cur - 1]
            if (ringOccupancy != null && (ringOccupancy[dest] ?: 0) >= (CAPACITY[dest] ?: 0)) {
                blocked = true
                reason = "PROMOTE_BLOCKED_CAPACITY"
            } else {
                verdict = "PROMOTE"
                reason = "PULSE_PROMOTE"
                target = cur - 1
            }
        }

        if (current == null && verdict == "DECAY") { // already outer
            verdict = "STABLE"
            reason = "ALREADY_OUTER"
            target = cur
        }

        val changed = verdict != "STABLE" && target != cur
        if (changed) {
            up = 0
            down = 0
        }

        return EvaluationResult(
            nodeId = node.nodeId,
            verdict = verdict,
            reason = reason,
            fromRing = current,
            toRing = if (changed) ringAt(target) else current,
            driftAlert = drift.driftState != "STABLE",
            drift = drift,
            pulse = pulse,
            capacityBlocked = blocked,
            updatedStreaks = Streaks(promoteStreak = up, demoteStreak = down),
            multiplier = multiplier(node)
        )
    }
}

data class DunbarRelationship(
    val type: String,
    val isBiologicalKin: Boolean = false,
    val tags: List<String> = emptyList()
)

data class DunbarClassification(
    val baselineRing: Int?,
    val currentRing: Int?,
    val classifiedAt: Instant
)

data class DunbarPulse(
    val answeredAt: Instant,
    val closeness: Int,
    val intervalDays: Int,
    val processed: Boolean = false
)

data class DunbarMetrics(
    val lastTouchpointAt: Instant?,
    val promoteStreak: Int = 0,
    val demoteStreak: Int = 0,
    val latestPulse: DunbarPulse? = null
)

data class DunbarNode(
    val nodeId: String,
    val relationship: DunbarRelationship,
    val classification: DunbarClassification,
    val metrics: DunbarMetrics
)

data class DriftResult(
    val driftState: String,
    val elapsedDays: Double,
    val effectiveThresholdDays: Double?
)

data class PulseEvaluation(
    val pulseRing: Int?,
    val ringByCloseness: Int?,
    val ringByInterval: Int?,
    val direction: String,
    val promoteStreak: Int,
    val demoteStreak: Int
)

data class Streaks(
    val promoteStreak: Int,
    val demoteStreak: Int
)

data class EvaluationResult(
    val nodeId: String,
    val verdict: String,
    val reason: String,
    val fromRing: Int?,
    val toRing: Int?,
    val driftAlert: Boolean,
    val drift: DriftResult,
    val pulse: PulseEvaluation?,
    val capacityBlocked: Boolean,
    val updatedStreaks: Streaks,
    val multiplier: Double
)
