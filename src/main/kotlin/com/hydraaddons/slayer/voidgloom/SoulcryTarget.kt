package com.hydraaddons.slayer.voidgloom

import java.util.UUID

class SoulcryTarget {
	private var confirmed: UUID? = null
	private var confirmedAt = 0L

	fun clear() {
		confirmed = null
	}

	fun accepts(boss: UUID?, observation: VoidgloomObservation?, missingOwner: UUID?, now: Long): Boolean {
		if (boss != null && observation?.uuid == boss) {
			confirmed = boss
			confirmedAt = now
			return true
		}
		if (boss != null && confirmed == boss && missingOwner == boss && now - confirmedAt in 0L..500L) return true
		clear()
		return false
	}
}
