package com.hydraaddons.slayer

object SlayerEntityResolver {
	private val ownerLabel = Regex("""^.*?Spawned by:\s*(?:\[[^]]+]\s*)*([A-Za-z0-9_]{1,16})\b""", RegexOption.IGNORE_CASE)
	private val statusLabel = Regex("""^[\d.,/ :kKmMbBsS❤♥☠⚔✯✧%]+$""")
	private val ordinary = SlayerTarget(SlayerRole.OTHER, null, null, 0)

	fun vampireName(name: String): String? =
		name.takeIf { it.startsWith("Bloodfiend ") || it.startsWith("Riftstalker Bloodfiend") }

	fun inColumn(dx: Double, dy: Double, dz: Double, height: Double): Boolean =
		dx * dx + dz * dz <= 2.25 && dy in -1.0..(height + 3.0)

	fun resolve(id: Int, name: String?, standNameAt: (Int) -> String?): SlayerTarget {
		var title = name.orEmpty()
		var role = SlayerNames.role(title)
		var owner: String? = null
		var count = 0
		for (offset in 1..16) {
			val raw = standNameAt(id + offset) ?: break
			val label = SlayerNames.stripFormatting(raw)
			if (label.isNotEmpty()) {
				val player = ownerLabel.find(label)?.groupValues?.get(1)
				val next = SlayerNames.role(label)
				when {
					player != null && owner == null -> owner = player
					next != SlayerRole.OTHER && role == SlayerRole.OTHER -> {
						title = label
						role = next
					}
					next == SlayerRole.BOSS && role == next && SlayerNames.boss(title) == SlayerNames.boss(label) -> title = label
					next == SlayerRole.MINIBOSS && next == role -> title = label
					!statusLabel.matches(label) -> break
				}
			}
			count = offset
		}
		if (role == SlayerRole.OTHER) return ordinary
		return SlayerTarget(role, SlayerNames.boss(title), owner, count)
	}
}
