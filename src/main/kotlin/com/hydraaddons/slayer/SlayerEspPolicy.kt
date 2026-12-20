package com.hydraaddons.slayer

data class SlayerEspSettings(
	val bosses: Boolean,
	val minibosses: Boolean,
)

object SlayerEspPolicy {
	const val NAMETAG_SEARCH_LIMIT = 16

	inline fun shouldHighlight(
		kind: EntityKind,
		customName: String?,
		settings: SlayerEspSettings,
		linkedName: () -> String? = { null },
	): Boolean {
		if (kind != EntityKind.MOB) return false
		return matchesName(customName, settings) || matchesName(linkedName(), settings)
	}

	inline fun linkedNametagName(mobId: Int, standNameAt: (Int) -> String?): String? {
		for (offset in 1..NAMETAG_SEARCH_LIMIT) {
			val name = standNameAt(mobId + offset) ?: return null
			if (name.isNotBlank()) return name
		}
		return null
	}

	fun matchesName(name: String?, settings: SlayerEspSettings): Boolean {
		if (name.isNullOrBlank()) return false
		if (settings.bosses && SlayerNames.isSlayerBossName(name)) return true
		return settings.minibosses && SlayerNames.isMiniboss(name)
	}

	fun interpolationShift(oldValue: Double, currentValue: Double, partialTick: Float): Double {
		val clamped = partialTick.coerceIn(0f, 1f)
		return (oldValue - currentValue) * (1.0 - clamped)
	}
}

object SlayerEspStyle {
	val STROKE_COLOR: Int = 0xE6FFFFFF.toInt()
	const val FILL_COLOR = 0x2EFFFFFF
	const val STROKE_WIDTH = 1.5f
}
