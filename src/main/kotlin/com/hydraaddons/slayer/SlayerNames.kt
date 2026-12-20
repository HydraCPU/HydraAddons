package com.hydraaddons.slayer

object SlayerNames {
	private val COLOR_CODE = Regex("§.")
	private val NAME_SEPARATOR = Regex("[^A-Za-z0-9_]+")

	private val SLAYER_BOSS_NAMES = listOf(
		"revenant horror",
		"tarantula broodfather",
		"sven packmaster",
		"voidgloom seraph",
		"inferno demonlord",
		"riftstalker bloodfiend",
		"atoned horror",
		"conjoined brood",
		"packmaster soul",
	)

	private val MINIBOSS_NAMES = listOf(
		"revenant sycophant",
		"revenant champion",
		"deformed revenant",
		"atoned revenant",
		"tarantula vermin",
		"tarantula beast",
		"mutant tarantula",
		"pack enforcer",
		"sven follower",
		"sven alpha",
		"voidling fanatic",
		"voidling extremist",
		"voidling radical",
		"voidcrazed maniac",
		"flare",
		"scorcher",
		"mutant voidling",
		"atoned champion",
		"primordial jockey",
		"primordial viscount",
		"follower soul",
		"primal soul",
		"flare demon",
		"kindleheart demon",
		"burningsoul demon",
		"voidling devotee",
	)

	fun stripFormatting(text: String): String = COLOR_CODE.replace(text, "").trim()

	fun isSlayerBossName(text: String): Boolean {
		val clean = stripFormatting(text).lowercase()
		return SLAYER_BOSS_NAMES.any { clean.contains(it) }
	}

	fun isMiniboss(customName: String?): Boolean {
		if (customName.isNullOrBlank()) return false
		val clean = stripFormatting(customName).lowercase()
		return MINIBOSS_NAMES.any { clean == it || clean.contains(it) }
	}

	fun extractPartyMembers(sidebarLines: List<String>, knownPlayerNames: Collection<String>): Set<String> {
		val result = linkedSetOf<String>()
		var inPartyBlock = false
		for (rawLine in sidebarLines) {
			val line = stripFormatting(rawLine)
			val lower = line.lowercase()
			if (lower.startsWith("party")) {
				collectNames(line, knownPlayerNames, result)
				inPartyBlock = true
				continue
			}
			if (!inPartyBlock) continue
			val before = result.size
			collectNames(line, knownPlayerNames, result)
			if (result.size == before) inPartyBlock = false
		}
		return result
	}

	private fun collectNames(line: String, known: Collection<String>, out: MutableSet<String>) {
		val tokens = line.split(NAME_SEPARATOR).filter { it.isNotEmpty() }
		for (token in tokens) {
			val match = known.firstOrNull { it.equals(token, ignoreCase = true) }
			if (match != null) out.add(match)
		}
	}
}
