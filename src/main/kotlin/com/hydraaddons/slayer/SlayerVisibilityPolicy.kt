package com.hydraaddons.slayer

object SlayerVisibilityPolicy {
	fun shouldHide(entity: EntityInfo, bossAlive: Boolean, settings: SlayerFocusSettings): Boolean {
		if (!bossAlive) return false
		return when (entity.kind) {
			EntityKind.MOB -> {
				if (settings.keepMinibossesVisible && entity.isMiniboss) return false
				settings.hideMobs
			}
			EntityKind.PLAYER -> {
				if (settings.keepPartyVisible && entity.isPartyMember) return false
				settings.hidePlayers
			}
			EntityKind.ARMOR_STAND -> settings.hideArmorStands
			EntityKind.OTHER -> false
		}
	}
}
