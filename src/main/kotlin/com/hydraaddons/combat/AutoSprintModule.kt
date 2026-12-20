package com.hydraaddons.combat

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule

object AutoSprintModule {
	const val ID = "auto_sprint"

	fun build() = GenericModule(
		id = ID,
		name = "AutoSprint",
		description = "Hold sprint while you are in the world.",
		category = Category.COMBAT,
		defaultEnabled = false,
		settings = emptyList(),
	)
}
