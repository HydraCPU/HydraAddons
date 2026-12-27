package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec

object AutoGfsModule {
	const val ID = "auto_gfs"
	const val REFILL_PEARL = "refill_pearl"
	const val REFILL_TNT = "refill_tnt"
	const val REFILL_JERRY = "refill_jerry"
	const val REFILL_LEAPS = "refill_leaps"
	const val REFILL_TWILIGHT_MAGE = "refill_twilight_mage"
	const val REFILL_TWILIGHT_PY = "refill_twilight_py"
	const val REFILL_TWILIGHT_CORE = "refill_twilight_core"
	const val REFILL_TWILIGHT_P5 = "refill_twilight_p5"
	const val TIMER_SECONDS = "timer_seconds"

	fun build() = GenericModule(
		id = ID,
		name = "Auto GFS",
		description = "Automatically refills Pearls, Superboom TNT, Jerry, Spirit Leaps, and Twilight Arrow Poison from sacks.",
		category = Category.DUNGEONS,
		section = DungeonSection.GENERAL.name,
		defaultEnabled = false,
		settings = listOf(
			SettingSpec.Toggle(REFILL_PEARL, "Refill Ender Pearls", true),
			SettingSpec.Toggle(REFILL_TNT, "Refill Superboom TNT", true),
			SettingSpec.Toggle(REFILL_JERRY, "Refill Inflatable Jerry", false),
			SettingSpec.Toggle(REFILL_LEAPS, "Refill Spirit Leaps", true),
			SettingSpec.Toggle(REFILL_TWILIGHT_MAGE, "Refill Twilight (Mage)", false),
			SettingSpec.Toggle(REFILL_TWILIGHT_PY, "M7 Twilight on PY (Archer)", false),
			SettingSpec.Toggle(REFILL_TWILIGHT_CORE, "M7 Twilight on Core (Archer)", false),
			SettingSpec.Toggle(REFILL_TWILIGHT_P5, "M7 Twilight on P5 (Archer)", false),
			SettingSpec.Slider(TIMER_SECONDS, "Check Interval", 1.0, 15.0, 1.0, 5.0, "s"),
		),
	)
}

class AutoGfsTracker {
	private val emptySacks = mutableSetOf<String>()
	private var cursor = 0

	fun reset() {
		emptySacks.clear()
		cursor = 0
	}

	fun isEmptySack(itemKey: String): Boolean = itemKey in emptySacks

	fun onChat(rawMessage: String) {
		val clean = DungeonRunState.stripFormatting(rawMessage)
		val match = EMPTY_SACK_REGEX.find(clean) ?: return
		val name = match.groupValues[1].trim().lowercase()
		val key = when {
			name.contains("ender pearl") -> "ender_pearl"
			name.contains("superboom") -> "superboom_tnt"
			name.contains("inflatable jerry") -> "inflatable_jerry"
			name.contains("spirit leap") -> "spirit_leap"
			name.contains("twilight arrow poison") -> "twilight_arrow_poison"
			else -> return
		}
		emptySacks.add(key)
	}

	fun nextRefillCommand(
		pearls: Int,
		tnt: Int,
		jerry: Int,
		leaps: Int,
		twilight: Int,
		refillPearl: Boolean,
		refillTnt: Boolean,
		refillJerry: Boolean,
		refillLeaps: Boolean,
		refillTwilightMage: Boolean,
	): String? {
		val candidates = listOf(
			Candidate("ender_pearl", refillPearl, pearls, 16),
			Candidate("superboom_tnt", refillTnt, tnt, 64),
			Candidate("inflatable_jerry", refillJerry, jerry, 64),
			Candidate("spirit_leap", refillLeaps, leaps, 16),
			Candidate("twilight_arrow_poison", refillTwilightMage, twilight, 64),
		)
		val size = candidates.size
		for (offset in 0 until size) {
			val idx = (cursor + offset) % size
			val item = candidates[idx]
			if (!item.enabled || item.key in emptySacks) continue
			if (item.current <= 0 || item.current >= item.target) continue
			val missing = item.target - item.current
			cursor = (idx + 1) % size
			return "gfs ${item.key} $missing"
		}
		return null
	}

	private data class Candidate(val key: String, val enabled: Boolean, val current: Int, val target: Int)

	companion object {
		private val EMPTY_SACK_REGEX = Regex("""You have no (.+?) in your Sacks!""")
	}
}

object AutoGfsLogic {
	private const val PY_CUE = "[BOSS] Storm: I'd be happy to show you what that's like!"
	private const val CORE_CUE = "The Core entrance is opening!"
	private const val P5_CUE = "[BOSS] Wither King: You... again?"

	fun shouldRefillM7Twilight(
		dungeonClass: DungeonClass,
		rawMessage: String,
		py: Boolean,
		core: Boolean,
		p5: Boolean,
		pyDone: Boolean,
	): Boolean {
		if (dungeonClass != DungeonClass.ARCHER) return false
		val clean = DungeonRunState.stripFormatting(rawMessage).trim()
		return when {
			py && !pyDone && clean == PY_CUE -> true
			core && clean == CORE_CUE -> true
			p5 && clean == P5_CUE -> true
			else -> false
		}
	}

	fun isPyCue(rawMessage: String): Boolean =
		DungeonRunState.stripFormatting(rawMessage).trim() == PY_CUE
}
