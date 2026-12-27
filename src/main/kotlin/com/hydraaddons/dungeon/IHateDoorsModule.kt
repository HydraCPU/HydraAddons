package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import kotlin.math.abs

object IHateDoorsModule {
	const val ID = "i_hate_doors"
	const val GLASS_COLOR = "glass_color"

	val GLASS_OPTIONS = listOf(
		"Clear Glass",
		"White",
		"Orange",
		"Magenta",
		"Light Blue",
		"Yellow",
		"Lime",
		"Pink",
		"Gray",
		"Light Gray",
		"Cyan",
		"Purple",
		"Blue",
		"Brown",
		"Green",
		"Red",
		"Black",
	)

	fun build() = GenericModule(
		id = ID,
		name = "I Hate Doors",
		description = "Visually replace closed Entrance, Wither, and Blood doors with glass.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Dropdown(GLASS_COLOR, "Glass Color", GLASS_OPTIONS, 1),
		),
	)
}

object IHateDoorsLogic {
	const val MIN_DOOR_Y = 69
	const val MAX_DOOR_Y = 72
	const val MIN_INITIAL_DOOR_BLOCKS = 18

	fun doorCenterForBlock(x: Int, y: Int, z: Int, cols: Int = 6, rows: Int = 6): Pair<Int, Int>? {
		if (y !in MIN_DOOR_Y..MAX_DOOR_Y) return null

		val hCol = Math.floorDiv(x - (DungeonWorldScanner.START_X + 16) + 1, DungeonWorldScanner.ROOM_STEP)
		val hRow = Math.floorDiv(z - DungeonWorldScanner.START_Z + 1, DungeonWorldScanner.ROOM_STEP)
		if (hCol in 0 until (cols - 1) && hRow in 0 until rows) {
			val cx = DungeonWorldScanner.START_X + hCol * DungeonWorldScanner.ROOM_STEP + 16
			val cz = DungeonWorldScanner.START_Z + hRow * DungeonWorldScanner.ROOM_STEP
			if (abs(x - cx) <= 1 && abs(z - cz) <= 1) return cx to cz
		}

		val vCol = Math.floorDiv(x - DungeonWorldScanner.START_X + 1, DungeonWorldScanner.ROOM_STEP)
		val vRow = Math.floorDiv(z - (DungeonWorldScanner.START_Z + 16) + 1, DungeonWorldScanner.ROOM_STEP)
		if (vCol in 0 until cols && vRow in 0 until (rows - 1)) {
			val cx = DungeonWorldScanner.START_X + vCol * DungeonWorldScanner.ROOM_STEP
			val cz = DungeonWorldScanner.START_Z + vRow * DungeonWorldScanner.ROOM_STEP + 16
			if (abs(x - cx) <= 1 && abs(z - cz) <= 1) return cx to cz
		}

		return null
	}

	fun shouldReplaceBlock(
		isDoorBlock: Boolean,
		isGlassBlock: Boolean,
		trackedDoor: Boolean,
		colorChanged: Boolean,
	): Boolean = isDoorBlock || (trackedDoor && colorChanged && isGlassBlock)
}
