package com.hydraaddons.slayer.general

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.Module
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerSection

object SlayerEspModule {
	const val ID = "slayer_esp"
	const val BOSS_ESP = "boss_esp"
	const val MINIBOSS_ESP = "miniboss_esp"

	fun build(): Module = GenericModule(
		id = ID,
		name = "Slayer ESP",
		description = "Highlight Slayer bosses and minibosses.",
		category = Category.SLAYERS,
		section = SlayerSection.GENERAL.name,
		defaultEnabled = false,
		settings = listOf(
			SettingSpec.Toggle(BOSS_ESP, "Boss ESP", true),
			SettingSpec.Toggle(MINIBOSS_ESP, "Miniboss ESP", true),
		),
	)
}
