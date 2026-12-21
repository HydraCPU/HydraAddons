package com.hydraaddons.slayer.tarantula

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerSection
import com.hydraaddons.slayer.general.EspAppearance
import com.hydraaddons.slayer.general.SlayerEspStyle

object CocoonEspModule {
	const val ID = "cocoon_esp"
	const val TARGET = "target"
	const val FILLED = "filled"
	const val OPACITY = "opacity"
	const val OUTLINE = "outline"
	const val COLOR = "color"
	const val TARGET_OWN = 0
	const val TARGET_ALL = 1

	fun build() = GenericModule(
		id = ID,
		name = "Cocoon ESP",
		description = "Highlight Spider Slayer egg sacs during the boss phase.",
		category = Category.SLAYERS,
		section = SlayerSection.SPIDER.name,
		defaultEnabled = false,
		settings = listOf(
			SettingSpec.Dropdown(TARGET, "Target", listOf("Own", "All"), TARGET_OWN),
			SettingSpec.Toggle(FILLED, "Filled", true),
			SettingSpec.Slider(OPACITY, "Opacity", 0.0, 100.0, 1.0, 18.0, "%"),
			SettingSpec.Toggle(OUTLINE, "Outline", true),
			SettingSpec.Color(COLOR, "Color", 0xFFFFFF),
		),
	)

	fun appearance(state: ModuleState): EspAppearance? = SlayerEspStyle.appearance(
		state.bool(FILLED),
		state.number(OPACITY),
		state.bool(OUTLINE),
		state.int(COLOR),
	)
}
