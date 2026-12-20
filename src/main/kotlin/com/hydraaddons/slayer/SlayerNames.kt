package com.hydraaddons.slayer

internal data class SlayerNameMatch(
	val name: String,
	val role: SlayerRole,
	val family: SlayerFamily? = null,
	val wolfMinion: Boolean = false,
)

object SlayerNames {
	private val COLOR_CODE = Regex("§.")

	private val bosses = mapOf(
		"revenant horror" to SlayerFamily.REVENANT,
		"tarantula broodfather" to SlayerFamily.TARANTULA,
		"sven packmaster" to SlayerFamily.SVEN,
		"voidgloom seraph" to SlayerFamily.VOIDGLOOM,
		"inferno demonlord" to SlayerFamily.INFERNO,
		"bloodfiend" to SlayerFamily.BLOODFIEND,
		"atoned horror" to SlayerFamily.REVENANT,
		"conjoined brood" to SlayerFamily.TARANTULA,
		"packmaster soul" to SlayerFamily.SVEN,
	).map { (name, family) -> SlayerNameMatch(name, SlayerRole.BOSS, family) }

	private val minibosses = mapOf(
		"revenant sycophant" to SlayerFamily.REVENANT,
		"revenant champion" to SlayerFamily.REVENANT,
		"deformed revenant" to SlayerFamily.REVENANT,
		"atoned revenant" to SlayerFamily.REVENANT,
		"tarantula vermin" to SlayerFamily.TARANTULA,
		"tarantula beast" to SlayerFamily.TARANTULA,
		"mutant tarantula" to SlayerFamily.TARANTULA,
		"pack enforcer" to SlayerFamily.SVEN,
		"sven follower" to SlayerFamily.SVEN,
		"sven alpha" to SlayerFamily.SVEN,
		"voidling radical" to SlayerFamily.VOIDGLOOM,
		"voidcrazed maniac" to SlayerFamily.VOIDGLOOM,
		"atoned champion" to SlayerFamily.REVENANT,
		"primordial jockey" to SlayerFamily.TARANTULA,
		"primordial viscount" to SlayerFamily.TARANTULA,
		"follower soul" to SlayerFamily.SVEN,
		"primal soul" to SlayerFamily.SVEN,
		"flare demon" to SlayerFamily.INFERNO,
		"kindleheart demon" to SlayerFamily.INFERNO,
		"burningsoul demon" to SlayerFamily.INFERNO,
		"voidling devotee" to SlayerFamily.VOIDGLOOM,
	).map { (name, family) -> SlayerNameMatch(name, SlayerRole.MINIBOSS, family) }

	private val wolfMinions = listOf("warrior wolf", "ranger wolf", "howling wolf", "explosive wolf")
		.map { SlayerNameMatch(it, SlayerRole.MECHANIC, wolfMinion = true) }

	private val mechanics = wolfMinions + listOf(
		"alpha chief", "alpha pup",
		"sven pup", "sven's pup", "yang glyph", "nukekubi", "quazii", "typhoeus",
		"inferno apex", "blood ichor", "twinclaws", "clotgoyle",
		"hitshield", "hits shield", "seraph's eye", "hellion",
	).map { SlayerNameMatch(it, SlayerRole.MECHANIC) }

	fun stripFormatting(text: String): String = COLOR_CODE.replace(text, "").trim()

	private fun match(clean: String, candidates: List<SlayerNameMatch>): SlayerNameMatch? = candidates.firstOrNull {
		val start = clean.indexOf(it.name)
		val end = start + it.name.length
		start >= 0 && clean.getOrNull(start - 1)?.isLetterOrDigit() != true &&
			clean.getOrNull(end)?.isLetterOrDigit() != true
	}

	internal fun classify(text: String): SlayerNameMatch? = classifyClean(stripFormatting(text))

	internal fun classifyClean(text: String): SlayerNameMatch? {
		if (text.isEmpty()) return null
		val clean = text.lowercase()
		return match(clean, bosses) ?: match(clean, mechanics) ?: match(clean, minibosses)
	}

	fun boss(text: String): String? = match(stripFormatting(text).lowercase(), bosses)?.name

	fun wolfMinion(text: String): String? = match(stripFormatting(text).lowercase(), wolfMinions)?.name

	fun isWolfMinion(text: String): Boolean = wolfMinion(text) != null

	internal fun hasMinibosses(family: SlayerFamily): Boolean = minibosses.any { it.family == family }

	fun role(name: String): SlayerRole = classify(name)?.role ?: SlayerRole.OTHER
}
