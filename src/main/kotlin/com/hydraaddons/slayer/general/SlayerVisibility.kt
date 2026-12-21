package com.hydraaddons.slayer.general

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerSection

object SlayerVisibility {
	const val ID = "slayer_visibility"

	fun build() = GenericModule(
		id = ID,
		name = "Visibility",
		description = "Choose which Slayer sections appear in the sidebar.",
		category = Category.SLAYERS,
		section = SlayerSection.GENERAL.name,
		settingsOnly = true,
		defaultEnabled = false,
		settings = SlayerSection.entries.filterNot { it == SlayerSection.GENERAL }.map {
			SettingSpec.Toggle(it.name.lowercase(), it.displayName, true)
		},
	)

	fun visibleSections(state: ModuleState) = SlayerSection.entries.filter {
		it == SlayerSection.GENERAL || state.bool(it.name.lowercase())
	}
}
