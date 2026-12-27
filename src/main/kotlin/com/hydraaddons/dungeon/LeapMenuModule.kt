package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec

data class LeapTeammate(
	val name: String,
	val dungeonClass: DungeonClass,
	val dead: Boolean,
	val slotIndex: Int,
	val inCore: Boolean = false,
	val lastDoorOpener: Boolean = false,
)

object LeapMenuModule {
	const val ID = "leap_menu"
	const val CUSTOM_MENU = "custom_menu"
	const val RENDER_MODE = "render_mode"
	const val SORTING = "sorting"
	const val LEFT_CLICK_ONLY = "left_click_only"
	const val SCALE = "scale"
	const val TINT_DEAD = "tint_dead"
	const val HIGHLIGHT_CORE = "highlight_core"
	const val LAST_DOOR_OPENER = "last_door_opener"
	const val LEAP_KEYBINDS = "leap_keybinds"
	const val ANNOUNCE_LEAP = "announce_leap"
	const val HIDE_AFTER_LEAP = "hide_after_leap"
	const val HIDE_TIME = "hide_time"

	const val MODE_GRID = 0
	const val MODE_WHEEL = 1

	const val SORT_CLASS = 0
	const val SORT_NAME = 1
	const val SORT_ODIN = 2
	const val SORT_NONE = 3

	fun build() = GenericModule(
		id = ID,
		name = "Leap Menu",
		description = "Custom Spirit Leap menu, keybinds 1-4, leap announcements, and hide players.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(CUSTOM_MENU, "Custom Leap Menu", true),
			SettingSpec.Dropdown(RENDER_MODE, "Layout", listOf("Grid 2x2", "Wheel"), MODE_GRID),
			SettingSpec.Dropdown(SORTING, "Sort Order", listOf("A-Z Class", "A-Z Name", "Odin Order", "No Sorting"), SORT_CLASS),
			SettingSpec.Toggle(LEFT_CLICK_ONLY, "Left Click Only", false),
			SettingSpec.Slider(SCALE, "Menu Scale", 40.0, 120.0, 5.0, 80.0, "%"),
			SettingSpec.Toggle(TINT_DEAD, "Tint Dead Players", true),
			SettingSpec.Toggle(HIGHLIGHT_CORE, "Highlight Players in Core", true),
			SettingSpec.Toggle(LAST_DOOR_OPENER, "Highlight Last Door Opener", true),
			SettingSpec.Toggle(LEAP_KEYBINDS, "Number Keybinds (1-4)", true),
			SettingSpec.Toggle(ANNOUNCE_LEAP, "Announce Leap", true),
			SettingSpec.Toggle(HIDE_AFTER_LEAP, "Hide Players After Leap", false),
			SettingSpec.Slider(HIDE_TIME, "Hide Duration", 0.5, 5.0, 0.1, 3.5, "s"),
		),
	)
}

object LeapMenuLogic {
	private val TELEPORT_REGEX = Regex("""^You have teleported to (\w{1,16})!$""")
	private val PLAYER_HEAD_REGEX = Regex("""(?:\[.+?]\s+)?(\w{1,16})""")
	private val DOOR_OPEN_REGEX = Regex("""^(?:\[.+?]\s+)?(\w{1,16}) opened a WITHER door!$""")

	private val ODIN_ORDER = mapOf(
		DungeonClass.ARCHER to listOf(DungeonClass.MAGE, DungeonClass.BERSERK, DungeonClass.HEALER, DungeonClass.TANK),
		DungeonClass.BERSERK to listOf(DungeonClass.ARCHER, DungeonClass.MAGE, DungeonClass.HEALER, DungeonClass.TANK),
		DungeonClass.MAGE to listOf(DungeonClass.ARCHER, DungeonClass.BERSERK, DungeonClass.HEALER, DungeonClass.TANK),
		DungeonClass.HEALER to listOf(DungeonClass.ARCHER, DungeonClass.MAGE, DungeonClass.BERSERK, DungeonClass.TANK),
		DungeonClass.TANK to listOf(DungeonClass.ARCHER, DungeonClass.MAGE, DungeonClass.BERSERK, DungeonClass.HEALER),
	)

	fun isLeapTitle(rawTitle: String?): Boolean {
		if (rawTitle.isNullOrBlank()) return false
		val clean = DungeonRunState.stripFormatting(rawTitle)
		return clean.equals("Spirit Leap", ignoreCase = true) || clean.equals("Teleport to Player", ignoreCase = true)
	}

	fun parseHeadPlayerName(rawName: String): String? =
		PLAYER_HEAD_REGEX.find(DungeonRunState.stripFormatting(rawName))?.groupValues?.get(1)

	fun parseTeleportedPlayer(rawMessage: String): String? =
		TELEPORT_REGEX.matchEntire(DungeonRunState.stripFormatting(rawMessage))?.groupValues?.get(1)

	fun parseDoorOpener(rawMessage: String): String? =
		DOOR_OPEN_REGEX.matchEntire(DungeonRunState.stripFormatting(rawMessage))?.groupValues?.get(1)

	fun isInF7Core(x: Double, y: Double, z: Double): Boolean =
		x in 45.0..65.0 && y in 110.0..126.0 && z in 50.0..85.0

	fun sortTeammates(
		teammates: List<LeapTeammate>,
		mode: Int,
		selfClass: DungeonClass,
	): List<LeapTeammate> = when (mode) {
		LeapMenuModule.SORT_CLASS -> teammates.sortedWith(compareBy({ it.dungeonClass.name }, { it.name.lowercase() }))
		LeapMenuModule.SORT_NAME -> teammates.sortedBy { it.name.lowercase() }
		LeapMenuModule.SORT_ODIN -> {
			val order = ODIN_ORDER[selfClass] ?: return teammates
			teammates.sortedWith(compareBy({ order.indexOf(it.dungeonClass).let { idx -> if (idx < 0) 99 else idx } }, { it.name.lowercase() }))
		}
		else -> teammates
	}
}
