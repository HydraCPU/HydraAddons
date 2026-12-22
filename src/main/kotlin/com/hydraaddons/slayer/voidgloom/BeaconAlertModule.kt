package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerSection

object BeaconAlertModule {
	const val ID = "beacon_alert"
	const val OTHER_BOSSES = "other_bosses"

	fun build() = GenericModule(
		id = ID,
		name = "Beacon Alert",
		description = "Show a HUD alert when a Voidgloom's beacon lands.",
		category = Category.SLAYERS,
		section = SlayerSection.ENDERMAN.name,
		defaultEnabled = false,
		settings = listOf(
			SettingSpec.Toggle(OTHER_BOSSES, "Other bosses", true),
		),
	)
}
