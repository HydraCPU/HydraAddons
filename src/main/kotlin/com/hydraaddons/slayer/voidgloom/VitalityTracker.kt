package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.slayer.SlayerNames

class VitalityTracker {
	private val barRegex = Regex("""(\d+(?:,\d{3})*)/(\d+(?:,\d{3})*)\uE028""")
	var current: Int? = null
		private set
	private var updatedAtMs = Long.MIN_VALUE

	fun update(rawActionBar: String, nowMs: Long): Boolean {
		val clean = SlayerNames.stripFormatting(rawActionBar)
		val match = barRegex.find(clean) ?: return false
		val value = match.groupValues[1].replace(",", "").toIntOrNull() ?: return false
		if (value < 0) return false
		current = value
		updatedAtMs = nowMs
		return true
	}

	fun hasEnough(nowMs: Long, minRequired: Int = DEFAULT_MIN_VITALITY): Boolean {
		val value = current ?: return true
		if (nowMs - updatedAtMs !in 0L..STALE_MS) return true
		return value >= minRequired
	}

	fun clear() {
		current = null
		updatedAtMs = Long.MIN_VALUE
	}

	companion object {
		const val DEFAULT_MIN_VITALITY = 25
		const val GLOOMLOCK_VITALITY = 45
		const val STALE_MS = 3000L

		fun requiredCost(itemId: String?): Int =
			if (itemId.equals("GLOOMLOCK_GRIMOIRE", ignoreCase = true)) GLOOMLOCK_VITALITY else DEFAULT_MIN_VITALITY
	}
}
