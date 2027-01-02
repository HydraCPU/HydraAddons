package com.hydraaddons.slayer.voidgloom

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

data class HitShieldTelemetry(
	val incomingArrows: Int = 0,
	val avgArrowFlightMs: Double = 0.0,
	val soulcryActive: Boolean = false,
)

class HitShieldPredictor(private val random: Random = Random.Default) {
	private data class Sample(val timeMs: Long, val hits: Int)

	private val history = ArrayDeque<Sample>()
	private var lastHits = -1
	private var lastDropMs = -1L
	private var totalDropped = 0
	private var ewmaHitsPerMs = 0.0
	private var sampledLeadMs: Int? = null
	private var sampledLeadRange: IntRange? = null

	fun reset() {
		history.clear()
		lastHits = -1
		lastDropMs = -1L
		totalDropped = 0
		ewmaHitsPerMs = 0.0
		sampledLeadMs = null
		sampledLeadRange = null
	}

	fun observe(hitsRemaining: Int, nowMs: Long) {
		if (hitsRemaining <= 0) return
		if (lastHits > 0 && hitsRemaining > lastHits) {
			reset()
		}
		if (lastHits < 0) {
			lastHits = hitsRemaining
			history.addLast(Sample(nowMs, hitsRemaining))
			return
		}
		if (hitsRemaining < lastHits) {
			val delta = lastHits - hitsRemaining
			totalDropped += delta
			lastHits = hitsRemaining
			lastDropMs = nowMs
			history.addLast(Sample(nowMs, hitsRemaining))
			while (history.size > 2 && nowMs - history.first().timeMs > WINDOW_MS) {
				history.removeFirst()
			}
			while (history.size > MAX_SAMPLES) {
				history.removeFirst()
			}
			val oldest = history.first()
			val spanMs = (nowMs - oldest.timeMs).coerceAtLeast(100L).toDouble()
			val dropped = (oldest.hits - hitsRemaining).coerceAtLeast(0).toDouble()
			if (dropped > 0.0) {
				val windowRate = dropped / spanMs
				ewmaHitsPerMs = if (ewmaHitsPerMs <= 0.0) windowRate else (windowRate * 0.65 + ewmaHitsPerMs * 0.35)
			}
		}
	}

	fun estimateZeroHitEtaMs(hitsRemaining: Int, nowMs: Long, telemetry: HitShieldTelemetry): Double? {
		if (hitsRemaining <= 0) return 0.0
		val activeDrop = lastDropMs >= 0L && (nowMs - lastDropMs) in 0L..STALE_DROP_MS
		val perArrowHits = if (telemetry.soulcryActive) SOULCRY_HITS_PER_ARROW else BASE_HITS_PER_ARROW
		val committedArrowHits = telemetry.incomingArrows.coerceAtLeast(0) * perArrowHits
		val arrowsCanFinish = telemetry.incomingArrows > 0 && committedArrowHits >= hitsRemaining.toDouble()

		if (!activeDrop && !arrowsCanFinish) return null
		val hasVelocityEvidence = totalDropped >= MIN_DROPPED_HITS || (hitsRemaining <= 3 && totalDropped >= 1)

		var bestEta = Double.POSITIVE_INFINITY
		if (arrowsCanFinish) {
			bestEta = minOf(bestEta, telemetry.avgArrowFlightMs.coerceAtLeast(0.0))
		}
		if (activeDrop && hasVelocityEvidence && ewmaHitsPerMs > 1e-4) {
			val ferocityFollowThrough = if (telemetry.soulcryActive) {
				ewmaHitsPerMs * SOULCRY_FEROCITY_TAIL_MS * 0.45
			} else {
				ewmaHitsPerMs * BASE_FEROCITY_TAIL_MS * 0.35
			}
			val effectiveRemaining = (hitsRemaining.toDouble() - committedArrowHits * 0.65 - ferocityFollowThrough).coerceAtLeast(0.0)
			val velocityEta = effectiveRemaining / ewmaHitsPerMs
			bestEta = minOf(bestEta, velocityEta)
		}
		return if (bestEta.isFinite()) bestEta else null
	}

	fun shouldSwapEarly(
		hitsRemaining: Int,
		nowMs: Long,
		telemetry: HitShieldTelemetry,
		leadRange: IntRange,
		chooseLead: (IntRange) -> Int = { sampleGaussianMs(it, random) },
	): Boolean {
		if (leadRange.isEmpty()) return false
		val eta = estimateZeroHitEtaMs(hitsRemaining, nowMs, telemetry) ?: return false
		val targetLead = if (sampledLeadMs != null && sampledLeadRange == leadRange) {
			sampledLeadMs!!
		} else {
			chooseLead(leadRange).coerceIn(leadRange).also {
				sampledLeadMs = it
				sampledLeadRange = leadRange
			}
		}
		return eta <= targetLead.toDouble()
	}

	companion object {
		private const val WINDOW_MS = 750L
		private const val MAX_SAMPLES = 20
		private const val STALE_DROP_MS = 450L
		private const val MIN_DROPPED_HITS = 4
		private const val SOULCRY_HITS_PER_ARROW = 3.0
		private const val BASE_HITS_PER_ARROW = 1.35
		private const val SOULCRY_FEROCITY_TAIL_MS = 180.0
		private const val BASE_FEROCITY_TAIL_MS = 60.0

		fun sampleGaussianMs(range: IntRange, random: Random = Random.Default): Int {
			val lo = range.first
			val hi = range.last
			if (lo >= hi) return lo
			val span = (hi - lo).toDouble()
			val mean = lo + span * 0.5
			val sigma = (span * 0.24).coerceAtLeast(1.0)
			val u1 = random.nextDouble().coerceIn(1e-9, 1.0 - 1e-9)
			val u2 = random.nextDouble()
			val z = sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
			return (mean + z * sigma).roundToInt().coerceIn(lo, hi)
		}

		fun samplePredictJitterMs(random: Random = Random.Default): Int =
			sampleGaussianMs(10..45, random)
	}
}
