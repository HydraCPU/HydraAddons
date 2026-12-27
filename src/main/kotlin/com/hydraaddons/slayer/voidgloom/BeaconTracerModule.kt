package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerSection

object BeaconTracerModule {
	const val ID = "beacon_tracer"
	const val COLOR = "color"
	const val OTHER_BOSSES = "other_bosses"
	private const val LINE_ALPHA = 0xD9000000.toInt()
	const val LINE_WIDTH = 1.5f

	fun build() = GenericModule(
		id = ID,
		name = "Beacon Tracer",
		description = "Draw a tracer line to a Voidgloom's landed beacon.",
		category = Category.SLAYERS,
		section = SlayerSection.ENDERMAN.name,
		defaultEnabled = false,
		settings = listOf(
			SettingSpec.Color(COLOR, "Color", 0xFF0000),
			SettingSpec.Toggle(OTHER_BOSSES, "Other bosses", false),
		),
	)

	fun lineColor(state: ModuleState): Int = LINE_ALPHA or (state.int(COLOR) and 0xFFFFFF)
}
