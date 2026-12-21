package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerSection
import com.hydraaddons.slayer.general.EspAppearance
import com.hydraaddons.slayer.general.SlayerEspStyle

object BeaconEspModule {
	const val ID = "beacon_esp"

	fun build() = GenericModule(
		id = ID,
		name = "Beacon ESP",
		description = "Highlight your Voidgloom's beacon after it lands.",
		category = Category.SLAYERS,
		section = SlayerSection.ENDERMAN.name,
		defaultEnabled = false,
		settings = listOf(
			SettingSpec.Toggle("filled", "Filled", true),
			SettingSpec.Slider("opacity", "Opacity", 0.0, 100.0, 1.0, 18.0, "%"),
			SettingSpec.Toggle("outline", "Outline", true),
			SettingSpec.Color("color", "Color", 0xFFFFFF),
		),
	)

	fun appearance(state: ModuleState): EspAppearance? = SlayerEspStyle.appearance(
		state.bool("filled"),
		state.number("opacity"),
		state.bool("outline"),
		state.int("color"),
	)
}
