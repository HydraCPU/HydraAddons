package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerSection

object BeaconAssistModule {
	const val ID = "beacon_assist"
	const val AIM_ASSIST = "aim_assist"
	const val AIM_SPEED = "aim_speed"
	const val AUTO_CAST = "auto_cast"
	const val CAST_DELAY = "cast_delay"
	const val OTHER_BOSSES = "other_bosses"

	fun build() = GenericModule(
		id = ID,
		name = "Beacon Assist",
		description = "Assist aiming and casting AOTV onto a Voidgloom's beacon while sneaking.",
		category = Category.SLAYERS,
		section = SlayerSection.ENDERMAN.name,
		defaultEnabled = false,
		settings = listOf(
			SettingSpec.Toggle(AIM_ASSIST, "Aim Assist", true),
			SettingSpec.Slider(AIM_SPEED, "Aim Speed", 1.0, 100.0, 1.0, 35.0, "%"),
			SettingSpec.Toggle(AUTO_CAST, "Auto Cast", false),
			SettingSpec.Range(CAST_DELAY, "Cast Delay", 0..10, 1..3, unit = "ticks"),
			SettingSpec.Toggle(OTHER_BOSSES, "Other bosses", true),
		),
	)
}
