package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.slayer.SlayerNames
import kotlin.math.abs

class SoulcryTimer {
	private var attempt: Long? = null
	private var otherUse = false
	private var readyAt = Long.MIN_VALUE

	fun ready(now: Long) = now >= readyAt

	fun clear() {
		attempt = null
		readyAt = Long.MIN_VALUE
		otherUse = false
	}

	fun used(now: Long) {
		if (!ready(now)) return
		attempt = now
		otherUse = false
		readyAt = now + DURATION_MS
	}

	fun otherItemUsed() {
		otherUse = true
	}

	fun awaiting(now: Long) = attempt?.let { now - it in 0L..1000L } == true

	private fun accept(now: Long, remaining: Long): Boolean {
		attempt = null
		readyAt = now + remaining
		return true
	}

	fun cooldown(message: String, now: Long): Boolean {
		if (otherUse || !awaiting(now)) return false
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
		val cooldownMessage = Regex("""This ability is on cooldown for ([1-4])s\.""")
	}
}
