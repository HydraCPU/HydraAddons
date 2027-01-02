package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.slayer.SlayerNames
import kotlin.math.abs

class SoulcryTimer(private val retryUnconfirmed: Boolean = false) {
	private var attempt: Long? = null
	private var otherUse = false
	private var confirmed = false
	private var unconfirmedRetries = 0
	private var readyAt = Long.MIN_VALUE
	private var serverTicks = 0L
	private var serverClockSynced = false
	private var readyAtTick = Long.MIN_VALUE

	fun onServerTicks(ticks: Int) {
		if (ticks <= 0) return
		serverClockSynced = true
		serverTicks += ticks
	}

	private fun isNormalReady(now: Long): Boolean {
		if (now < readyAt) return false
		if (!serverClockSynced || readyAtTick == Long.MIN_VALUE) return true
		return serverTicks >= readyAtTick || now - readyAt >= MAX_TPS_EXTENSION_MS
	}

	private fun isUnconfirmedRetryReady(now: Long): Boolean {
		if (!retryUnconfirmed || confirmed || unconfirmedRetries >= MAX_UNCONFIRMED_RETRIES) return false
		val started = attempt ?: return false
		return !isNormalReady(now) && now - started >= UNCONFIRMED_RETRY_MS
	}

	fun ready(now: Long): Boolean = isNormalReady(now) || isUnconfirmedRetryReady(now)

	fun isRetrying(now: Long): Boolean = isUnconfirmedRetryReady(now)

	fun clear() {
		attempt = null
		readyAt = Long.MIN_VALUE
		readyAtTick = Long.MIN_VALUE
		serverTicks = 0L
		serverClockSynced = false
		confirmed = false
		unconfirmedRetries = 0
		otherUse = false
	}

	fun used(now: Long) {
		if (!ready(now)) return
		val retry = isUnconfirmedRetryReady(now)
		unconfirmedRetries = if (retry) unconfirmedRetries + 1 else 0
		attempt = now
		otherUse = false
		confirmed = false
		readyAt = now + DURATION_MS
		readyAtTick = if (serverClockSynced) serverTicks + DURATION_TICKS else Long.MIN_VALUE
	}

	fun manualUsed(now: Long) {
		val wasNormalReady = isNormalReady(now)
		attempt = now
		otherUse = false
		if (wasNormalReady) {
			confirmed = false
			unconfirmedRetries = 0
			readyAt = now + DURATION_MS
			readyAtTick = if (serverClockSynced) serverTicks + DURATION_TICKS else Long.MIN_VALUE
		}
	}

	fun backoff(now: Long, delayMs: Long = RETRY_BACKOFF_MS) {
		val until = now + delayMs.coerceAtLeast(0L)
		if (until > readyAt) readyAt = until
	}

	fun otherItemUsed() {
		otherUse = true
	}

	fun awaiting(now: Long) = attempt?.let { now - it in 0L..1000L } == true

	private fun accept(now: Long, remaining: Long): Boolean {
		attempt = null
		confirmed = true
		unconfirmedRetries = 0
		readyAt = now + remaining
		val ticks = (remaining + 49L) / 50L
		readyAtTick = if (serverClockSynced) serverTicks + ticks else Long.MIN_VALUE
		return true
	}

	fun cooldown(message: String, now: Long): Boolean {
		if (otherUse || !awaiting(now)) return false
		if (confirmed && !isNormalReady(now)) return false
		val result = cooldownMessage.matchEntire(SlayerNames.stripFormatting(message)) ?: return false
		return accept(now, result.groupValues[1].toLong() * 1000L)
	}

	fun confirm(message: String, now: Long): Boolean {
		if (!awaiting(now) || !message.contains("Soulcry", ignoreCase = true)) return false
		if (!SlayerNames.stripFormatting(message).contains("(Soulcry)", ignoreCase = true)) return false
		return accept(now, DURATION_MS)
	}

	fun sound(id: String, pitch: Float, volume: Float, distanceSquared: Double, now: Long): Boolean {
		if (!awaiting(now) || (id != "minecraft:entity.ghast.ambient" && id != "minecraft:entity.ghast.scream") ||
			distanceSquared !in 0.0..9.0) return false
		if (abs(pitch - 0.4920635f) > 0.0001f || abs(volume - 0.15f) > 0.0001f) return false
		return accept(now, DURATION_MS)
	}

	private companion object {
		const val DURATION_MS = 4000L
		const val DURATION_TICKS = 80L
		const val MAX_TPS_EXTENSION_MS = 4000L
		const val UNCONFIRMED_RETRY_MS = 1050L
		const val MAX_UNCONFIRMED_RETRIES = 2
		const val RETRY_BACKOFF_MS = 200L
		val cooldownMessage = Regex("""This ability is on cooldown for ([1-4])s\.""")
	}
}
