package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule

object AutoCloseChestModule {
	const val ID = "auto_close_chest"

	fun build() = GenericModule(
		id = ID,
		name = "Auto Close Chest",
		description = "Automatically close secret chests opened in Catacombs.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = emptyList(),
	)
}

object AutoCloseChestLogic {
	fun shouldAutoClose(rawTitle: String, inDungeon: Boolean, inBoss: Boolean): Boolean {
		if (!inDungeon || inBoss) return false
		val title = DungeonRunState.stripFormatting(rawTitle)
		return title == "Chest" || title == "Large Chest"
	}
}
