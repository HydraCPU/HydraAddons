package com.hydraaddons.slayer

import com.hydraaddons.slayer.blaze.blazeRoster
import com.hydraaddons.slayer.tarantula.tarantulaRoster
import com.hydraaddons.slayer.vampire.vampireRoster
import com.hydraaddons.slayer.voidgloom.voidgloomRoster
import com.hydraaddons.slayer.wolf.wolfRoster
import com.hydraaddons.slayer.zombie.zombieRoster

internal class SlayerRoster(
	val family: SlayerFamily,
	val bosses: List<String>,
	val minibosses: List<String> = emptyList(),
)

internal data class SlayerNameMatch(
	val name: String,
	val role: SlayerRole,
	val family: SlayerFamily? = null,
	val wolfMinion: Boolean = false,
)

object SlayerNames {
	private val COLOR_CODE = Regex("§.")

	private val rosters = listOf(
		zombieRoster, tarantulaRoster, wolfRoster, voidgloomRoster, blazeRoster, vampireRoster,
	)

	private val bosses = rosters.flatMap { roster ->
		roster.bosses.map { SlayerNameMatch(it, SlayerRole.BOSS, roster.family) }
	}

	private val minibosses = rosters.flatMap { roster ->
		roster.minibosses.map { SlayerNameMatch(it, SlayerRole.MINIBOSS, roster.family) }
	}

	private val wolfMinions = listOf("warrior wolf", "ranger wolf", "howling wolf", "explosive wolf")
		.map { SlayerNameMatch(it, SlayerRole.MECHANIC, wolfMinion = true) }

	private val mechanics = wolfMinions + listOf(
		"alpha chief", "alpha pup",
		"sven pup", "sven's pup", "yang glyph", "nukekubi", "quazii", "typhoeus",
		"inferno apex", "blood ichor", "twinclaws", "clotgoyle",
		"hitshield", "hits shield", "seraph's eye", "hellion",
	).map { SlayerNameMatch(it, SlayerRole.MECHANIC) }

	fun stripFormatting(text: String): String =
		if ('§' in text) COLOR_CODE.replace(text, "").trim() else text.trim()

	private fun match(clean: String, candidates: List<SlayerNameMatch>): SlayerNameMatch? = candidates.firstOrNull {
		var from = 0
		val limit = clean.length - it.name.length
		while (from <= limit) {
			val start = clean.indexOf(it.name, from)
			if (start < 0) return@firstOrNull false
			val end = start + it.name.length
			val beforeOk = start == 0 || !clean[start - 1].isLetterOrDigit()
			val afterOk = end == clean.length || !clean[end].isLetterOrDigit()
			if (beforeOk && afterOk) {
				return@firstOrNull true
			}
			from = start + 1
		}
		false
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

	internal fun isBossOrWolfMinionClean(clean: String): Boolean {
		if (clean.isEmpty()) return false
		val lower = clean.lowercase()
		return match(lower, bosses) != null || match(lower, wolfMinions) != null
	}

	internal fun hasMinibosses(family: SlayerFamily): Boolean = minibosses.any { it.family == family }

	fun role(name: String): SlayerRole = classify(name)?.role ?: SlayerRole.OTHER
}
