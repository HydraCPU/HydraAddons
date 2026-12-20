package com.hydraaddons.slayer

data class SlayerSnapshot(val settings: SlayerFocusSettings, val party: Set<String>) {
	companion object {
		fun create(
			settings: SlayerFocusSettings,
			sidebar: List<String>,
			bossBars: List<String>,
			onlineNames: () -> List<String>,
		): SlayerSnapshot? {
			if (!SlayerBossDetector.isBossAlive(sidebar, bossBars)) return null
			val party = if (settings.hidePlayers && settings.keepPartyVisible) {
				SlayerNames.extractPartyMembers(sidebar, onlineNames())
			} else emptySet()
			return SlayerSnapshot(settings, party)
		}
	}
}
