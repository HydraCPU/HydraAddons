package com.hydraaddons.slayer.general

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerSection

object SlayerAlertsModule {
	const val ID = "slayer_alerts"
	const val BOSS = "boss"
	const val MINIBOSS = "miniboss"

	fun build() = GenericModule(
		id = ID,
		name = "Slayer Alerts",
		description = "Show an alert when a boss or miniboss spawns.",
		category = Category.SLAYERS,
		section = SlayerSection.GENERAL.name,
		defaultEnabled = false,
		settings = listOf(
			SettingSpec.Toggle(BOSS, "Boss", true),
			SettingSpec.Toggle(MINIBOSS, "Miniboss", true),
		),
	)
}
