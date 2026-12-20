package com.hydraaddons.slayer

object SlayerNames {
	private val COLOR_CODE = Regex("§.")

	private val SLAYER_BOSS_NAMES = listOf(
		"revenant horror",
		"tarantula broodfather",
		"sven packmaster",
		"voidgloom seraph",
		"inferno demonlord",
		"bloodfiend",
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
		"voidling radical",
		"voidcrazed maniac",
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

	private val wolfNames = listOf("warrior wolf", "ranger wolf", "howling wolf", "explosive wolf")

	fun wolfMinion(text: String): String? = matches(text, wolfNames)

	fun isWolfMinion(text: String): Boolean = wolfMinion(text) != null

	private val mechanics = wolfNames + listOf(
		"alpha chief", "alpha pup",
		"sven pup", "sven's pup", "yang glyph", "nukekubi", "quazii", "typhoeus",
		"inferno apex", "blood ichor", "twinclaws", "clotgoyle",
		"hitshield", "hits shield", "seraph's eye", "hellion",
	)

	private fun matches(text: String, names: List<String>): String? {
		val clean = stripFormatting(text).lowercase()
		return names.firstOrNull { name ->
			val start = clean.indexOf(name)
			val end = start + name.length
			start >= 0 && clean.getOrNull(start - 1)?.isLetterOrDigit() != true &&
				clean.getOrNull(end)?.isLetterOrDigit() != true
		}
	}

	fun boss(text: String): String? = matches(text, SLAYER_BOSS_NAMES)

	fun role(name: String): SlayerRole = when {
		name.isBlank() -> SlayerRole.OTHER
		boss(name) != null -> SlayerRole.BOSS
		matches(name, mechanics) != null -> SlayerRole.MECHANIC
		matches(name, MINIBOSS_NAMES) != null -> SlayerRole.MINIBOSS
		else -> SlayerRole.OTHER
	}
}
