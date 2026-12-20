package com.hydraaddons.visuals

object HideArmorPolicy {
	fun shouldHide(enabled: Boolean, target: Int, avatarId: Int, localPlayerId: Int?): Boolean {
		if (!enabled) return false
		return when (target) {
			HideArmorModule.ALL -> true
			HideArmorModule.SELF -> localPlayerId != null && avatarId == localPlayerId
			else -> false
		}
	}
}
