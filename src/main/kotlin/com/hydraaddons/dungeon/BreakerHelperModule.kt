package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec

object BreakerHelperModule {
	const val ID = "breaker_helper"
	const val PREVENT_SECRET_MINE = "prevent_secret_mine"
	const val PREVENT_NO_CHARGES = "prevent_no_charges"
	const val CUSTOM_SOUND = "custom_sound"

	fun build() = GenericModule(
		id = ID,
		name = "Breaker Helper",
		description = "Protect secrets and track charges while using Dungeonbreaker.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(PREVENT_SECRET_MINE, "Prevent Secret Mine", true),
			SettingSpec.Toggle(PREVENT_NO_CHARGES, "Prevent Without Charges", true),
			SettingSpec.Toggle(CUSTOM_SOUND, "Custom Break Sound", false),
		),
	)
}

class BreakerChargeTracker(
	private val maxCharges: Int = MAX_CHARGES,
	private val regenIntervalMs: Long = REGEN_INTERVAL_MS,
	private val regenAmount: Int = REGEN_AMOUNT,
) {
	private var currentCharges = maxCharges
	private var lastRegenAt = -1L

	fun reset() {
		currentCharges = maxCharges
		lastRegenAt = -1L
	}

	fun syncFromLore(reportedCharges: Int, nowMs: Long) {
		val clamped = reportedCharges.coerceIn(0, maxCharges)
		currentCharges = clamped
		lastRegenAt = if (clamped >= maxCharges) -1L else nowMs
	}

	fun charges(nowMs: Long): Int {
		regenerate(nowMs)
		return currentCharges
	}

	fun consume(nowMs: Long): Boolean {
		regenerate(nowMs)
		if (currentCharges <= 0) return false
		if (currentCharges == maxCharges) lastRegenAt = nowMs
		currentCharges--
		return true
	}

	private fun regenerate(nowMs: Long) {
		if (currentCharges >= maxCharges) {
			currentCharges = maxCharges
			lastRegenAt = -1L
			return
		}
		if (lastRegenAt < 0L) {
			lastRegenAt = nowMs
			return
		}
		val elapsed = nowMs - lastRegenAt
		if (elapsed < regenIntervalMs) return
		val steps = (elapsed / regenIntervalMs).toInt()
		currentCharges = (currentCharges + steps * regenAmount).coerceAtMost(maxCharges)
		lastRegenAt = if (currentCharges >= maxCharges) nowMs else lastRegenAt + steps * regenIntervalMs
	}

	companion object {
		const val MAX_CHARGES = 20
		const val REGEN_INTERVAL_MS = 333L
		const val REGEN_AMOUNT = 2
	}
}

object BreakerHelperLogic {
	const val DUNGEONBREAKER_ID = "DUNGEONBREAKER"
	const val REDSTONE_KEY_UUID = "edb0155f-379c-495a-9879-9b6748b4810e"
	private val CHARGES_REGEX = Regex("""Charges:\s*(\d+)\s*/\s*\d+""", RegexOption.IGNORE_CASE)

	private val ALWAYS_PROTECTED = setOf(
		"barrier",
		"bedrock",
		"command_block",
		"repeating_command_block",
		"chain_command_block",
		"tnt",
		"chest",
		"trapped_chest",
		"end_portal_frame",
		"end_portal",
		"sticky_piston",
		"piston_head",
		"piston",
		"moving_piston",
		"skeleton_skull",
		"skeleton_wall_skull",
		"wither_skeleton_skull",
		"wither_skeleton_wall_skull",
		"dispenser",
		"hopper",
		"dropper",
	)

	private val CLEAR_ONLY_PROTECTED = setOf(
		"lever",
		"stone_button",
	)

	private val NON_CONSUMING_BLOCKS = setOf(
		"obsidian",
		"air",
		"cave_air",
		"void_air",
	)

	fun parseItemCharges(lore: List<String>): Int? {
		for (line in lore) {
			val clean = DungeonRunState.stripFormatting(line)
			val match = CHARGES_REGEX.find(clean) ?: continue
			return match.groupValues[1].toIntOrNull()
		}
		return null
	}

	fun isSecretProtectedBlock(blockPath: String, inBoss: Boolean, skullProfileId: String?): Boolean {
		if (inBoss) return false
		val key = blockPath.lowercase()
		if (key in ALWAYS_PROTECTED) return true
		if (key in CLEAR_ONLY_PROTECTED) return true
		if (key == "player_head" || key == "player_wall_head") {
			return !REDSTONE_KEY_UUID.equals(skullProfileId, ignoreCase = true)
		}
		return false
	}

	fun consumesCharge(blockPath: String, inBoss: Boolean, skullProfileId: String?): Boolean {
		if (inBoss) return false
		val key = blockPath.lowercase()
		if (key in NON_CONSUMING_BLOCKS) return false
		return !isSecretProtectedBlock(key, false, skullProfileId)
	}
}
