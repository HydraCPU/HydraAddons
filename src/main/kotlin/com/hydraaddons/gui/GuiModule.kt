package com.hydraaddons.gui

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec

object GuiModule {
	const val ID = "gui"
	const val OPEN = "open"
	private const val RIGHT_SHIFT = 344

	fun build() = GenericModule(
		id = ID,
		name = "GUI",
		description = "Middle-click to bind the menu. Use /ha to open it anytime.",
		category = Category.VISUALS,
		defaultEnabled = false,
		settingsOnly = true,
		settings = listOf(SettingSpec.Keybind(OPEN, "Open menu", RIGHT_SHIFT)),
	)

	fun matches(state: ModuleState, key: Int) = key > 0 && key == state.int(OPEN)
}
