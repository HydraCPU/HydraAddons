package com.hydraaddons.dungeon.f7

import com.hydraaddons.dungeon.DungeonRunState
import com.hydraaddons.dungeon.DungeonSection
import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.SettingSpec
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

object GateHighlightModule {
	const val ID = "gate_highlight"
	const val MODE = "mode"
	const val FILL_COLOR = "fill_color"
	const val OUTLINE_COLOR = "outline_color"
	const val PHASE = "phase"

	fun build() = GenericModule(
		id = ID,
		name = "Gate Highlight",
		description = "Highlights the P3 section gate while it has not been destroyed.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Dropdown(MODE, "Mode", listOf("Outline", "Fill", "Filled Outline"), 2),
			SettingSpec.Color(FILL_COLOR, "Fill Color", 0x0082FF),
			SettingSpec.Color(OUTLINE_COLOR, "Outline Color", 0x0082FF),
			SettingSpec.Toggle(PHASE, "Through Walls", true),
		),
	)
}

object TerminalEspModule {
	const val ID = "terminal_esp"
	const val MODE = "mode"
	const val PHASE = "phase"
	const val FILL_COLOR = "fill_color"
	const val OUTLINE_COLOR = "outline_color"
	const val FLASH_ON_CLICK = "flash_on_click"
	const val FLASH_COLOR = "flash_color"

	fun build() = GenericModule(
		id = ID,
		name = "Terminal ESP",
		description = "Highlights inactive F7/M7 terminal hitboxes in the current P3 section.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Dropdown(MODE, "Mode", listOf("Outline", "Fill", "Filled Outline"), 2),
			SettingSpec.Toggle(PHASE, "Through Walls", false),
			SettingSpec.Color(FILL_COLOR, "Fill Color", 0x0082FF),
			SettingSpec.Color(OUTLINE_COLOR, "Outline Color", 0x0082FF),
			SettingSpec.Toggle(FLASH_ON_CLICK, "Flash On Click", true),
			SettingSpec.Color(FLASH_COLOR, "Flash Color", 0xFF3333),
		),
	)
}

object MelodyAlertModule {
	const val ID = "melody_alert"
	const val SEND_PARTY = "send_party"
	const val PROGRESS_MODE = "progress_mode"
	const val DISPLAY_TEAMMATES = "display_teammates"
	const val POSITION = "position"
	const val DURATION = "duration"
	const val PLAY_SOUND = "play_sound"

	fun build() = GenericModule(
		id = ID,
		name = "Melody Alert",
		description = "Announces your Melody terminal progress to party and displays teammates' progress.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(SEND_PARTY, "Send Party Progress", true),
			SettingSpec.Dropdown(PROGRESS_MODE, "Progress Format", listOf("1/3", "33%"), 0),
			SettingSpec.Toggle(DISPLAY_TEAMMATES, "Teammate HUD Display", true),
			SettingSpec.Position(POSITION, "Edit HUD Position", HudPosition(5000, 3400)),
			SettingSpec.Slider(DURATION, "Alert Duration", 0.5, 5.0, 0.1, 2.5, "s"),
			SettingSpec.Toggle(PLAY_SOUND, "Play Sound", true),
		),
	)
}

data class ParsedMelodyMessage(val playerName: String, val progress: Int)

object MelodyLogic {
	private val PARTY_SENDER_REGEX = Regex("""Party > (?:\[[^]]+]\s)?(\w+):""")
	val PROGRESS_SLOTS = intArrayOf(25, 34)

	fun formatProgress(stageIndex: Int, percentMode: Boolean): String =
		if (percentMode) "${(stageIndex + 1) * 33}%" else "${stageIndex + 1}/3"

	fun parsePartyMelody(rawMessage: String, selfName: String): ParsedMelodyMessage? {
		val clean = DungeonRunState.stripFormatting(rawMessage).trim()
		if (!clean.startsWith("Party > ")) return null
		val name = PARTY_SENDER_REGEX.find(clean)?.groupValues?.get(1) ?: return null
		if (name.equals(selfName, ignoreCase = true)) return null
		if (clean.endsWith(")")) return null
		for (i in 3 downTo 0) {
			val tokens = listOf("$i/4", "${i * 25}%", "$i/3", "${ceil(i * 33.33).roundToInt()}%", "${i * 33}%")
			if (tokens.any { clean.contains(it) }) {
				return ParsedMelodyMessage(name, i)
			}
		}
		return null
	}
}

object LeapCounterModule {
	const val ID = "leap_counter"
	const val POSITION = "position"
	const val ALERT_COMPLETE = "alert_complete"
	const val PLAY_SOUND = "play_sound"

	fun build() = GenericModule(
		id = ID,
		name = "Leap Counter",
		description = "Shows how many teammates have leaped to you at F7/M7 EE/Core/Relic spots.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Position(POSITION, "Edit HUD Position", HudPosition(5000, 5600)),
			SettingSpec.Toggle(ALERT_COMPLETE, "Alert Everyone Leaped", true),
			SettingSpec.Toggle(PLAY_SOUND, "Complete Sound", true),
		),
	)
}

enum class LeapRegion(
	val box: F7Box,
	val defaultMaxCount: Int,
	val check: (x: Double, y: Double, z: Double, phase: Int?) -> Boolean,
) {
	SS_BOX(F7Box.of(106.0, 119.0, 92.0, 109.0, 121.0, 96.0), 3, { x, y, z, p -> F7PhaseLogic.p3Section(p, x, y, z) == 1 }),
	EE2_BOX(F7Box.of(57.0, 108.0, 130.0, 59.0, 110.0, 132.0), 4, { x, y, z, p -> F7PhaseLogic.p3Section(p, x, y, z) == 2 }),
	HEE2_BOX(F7Box.of(57.0, 132.0, 138.0, 62.0, 133.0, 140.0), 4, { x, y, z, p -> F7PhaseLogic.p3Section(p, x, y, z) == 2 }),
	EE3_BOX(F7Box.of(1.0, 108.0, 101.0, 3.0, 110.0, 107.0), 3, { x, y, z, p -> F7PhaseLogic.p3Section(p, x, y, z) == 3 }),
	CORE_BOX(F7Box.of(51.0, 114.0, 49.0, 58.0, 117.0, 54.0), 4, { x, y, z, p -> F7PhaseLogic.p3Section(p, x, y, z) == 4 }),
	INCORE_BOX(F7Box.of(51.0, 114.0, 55.0, 58.0, 117.0, 60.0), 4, { x, y, z, _ ->
		F7Box.of(42.0, 106.0, 54.0, 68.0, 155.0, 119.0).contains(x, y, z)
	}),
	RELIC_BOX(F7Box.of(16.5, 3.0, 38.5, 102.5, 10.0, 134.5), 4, { _, y, _, _ ->
		F7PhaseLogic.phaseFor(7, true, y) == 5
	});
}

class LeapCounterTracker {
	private val leapedByRegion = LeapRegion.entries.associateWith { mutableSetOf<Int>() }
	private val completedAtMs = mutableMapOf<LeapRegion, Long>()
	private var currentRegion: LeapRegion? = null

	fun reset() {
		leapedByRegion.values.forEach { it.clear() }
		completedAtMs.clear()
		currentRegion = null
	}

	fun activeRegion(): LeapRegion? = currentRegion

	fun currentCount(): Int = currentRegion?.let { leapedByRegion[it]?.size ?: 0 } ?: 0

	fun maxCount(teammatesNoSelf: Int): Int {
		val region = currentRegion ?: return 0
		return min(teammatesNoSelf, region.defaultMaxCount)
	}

	fun updatePlayerPosition(x: Double, y: Double, z: Double, phase: Int?, nowMs: Long = 0L): LeapRegion? {
		currentRegion = LeapRegion.entries.firstOrNull { region ->
			val doneAt = completedAtMs[region]
			val hidden = doneAt != null && (nowMs == 0L || nowMs - doneAt >= 1000L)
			!hidden && region.box.contains(x, y, z)
		}
		return currentRegion
	}

	fun recordTeammateMove(entityId: Int, x: Double, y: Double, z: Double, phase: Int?, teammatesCount: Int, nowMs: Long = 0L): Boolean {
		val region = currentRegion ?: return false
		if (region in completedAtMs) return false
		val set = leapedByRegion[region] ?: return false
		if (entityId in set) return false
		if (!region.check(x, y, z, phase)) return false
		set.add(entityId)
		val max = min(teammatesCount, region.defaultMaxCount)
		if (max > 0 && set.size >= max) {
			completedAtMs[region] = nowMs
			return true
		}
		return false
	}

	fun formatHud(teammatesNoSelf: Int): String? {
		val max = maxCount(teammatesNoSelf)
		if (max <= 0) return null
		val count = currentCount()
		val color = if (max - count <= 1) "§9" else "§4"
		return "$color$count§9/$max Players Leaped"
	}
}
