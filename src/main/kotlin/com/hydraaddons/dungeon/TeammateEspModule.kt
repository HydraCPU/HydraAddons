package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec

object TeammateEspModule {
	const val ID = "teammate_esp"
	const val HIGHLIGHT = "highlight"
	const val DRAW_NAME = "draw_name"

	fun build() = GenericModule(
		id = ID,
		name = "Teammate ESP",
		description = "Highlight Catacombs teammates by class color and show names through walls.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(HIGHLIGHT, "Highlight Teammates", true),
			SettingSpec.Toggle(DRAW_NAME, "Show Teammate Name", true),
		),
	)
}

object TeammateEspLogic {
	fun classRgb(dungeonClass: DungeonClass): Int = when (dungeonClass) {
		DungeonClass.ARCHER -> 0xFF5555
		DungeonClass.BERSERK -> 0xFFAA00
		DungeonClass.MAGE -> 0x55FFFF
		DungeonClass.TANK -> 0x55AA55
		DungeonClass.HEALER -> 0xFF55FF
		DungeonClass.UNKNOWN -> 0xFFFFFF
	}

	fun label(name: String, dungeonClass: DungeonClass): String {
		val tag = when (dungeonClass) {
			DungeonClass.ARCHER -> "A"
			DungeonClass.BERSERK -> "B"
			DungeonClass.MAGE -> "M"
			DungeonClass.TANK -> "T"
			DungeonClass.HEALER -> "H"
			DungeonClass.UNKNOWN -> "?"
		}
		return "[$tag] $name"
	}
}
