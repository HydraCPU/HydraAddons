package com.hydraaddons.slayer.general

import com.hydraaddons.slayer.EntityKind
import com.hydraaddons.slayer.SlayerFocusSettings
import com.hydraaddons.slayer.SlayerRole

object SlayerVisibilityPolicy {
	private const val RADIUS = 32.0
	const val RADIUS_SQUARED = RADIUS * RADIUS

	fun shouldHide(
		kind: EntityKind,
		role: SlayerRole,
		distanceSquared: Double,
		party: Boolean,
		settings: SlayerFocusSettings,
	): Boolean {
		if (distanceSquared > RADIUS_SQUARED) return false
		if (role == SlayerRole.BOSS || role == SlayerRole.MECHANIC) return false
		if (role == SlayerRole.MINIBOSS && settings.keepMinibossesVisible) return false
		return when (kind) {
			EntityKind.MOB -> settings.hideMobs
			EntityKind.PLAYER -> settings.hidePlayers && !(party && settings.keepPartyVisible)
			EntityKind.ARMOR_STAND -> settings.hideArmorStands
			EntityKind.OTHER -> false
		}
	}
}
