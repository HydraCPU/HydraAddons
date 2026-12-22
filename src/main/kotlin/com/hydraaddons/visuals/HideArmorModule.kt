package com.hydraaddons.visuals

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec

object HideArmorModule {
	const val ID = "hide_armor"
	const val TARGET = "target"
	const val SELF = 0
	const val ALL = 1

	fun build() = GenericModule(
		id = ID,
		name = "Hide Armor",
		description = "Hide armor on players.",
		category = Category.VISUALS,
		defaultEnabled = false,
		supportsHoldBind = true,
		settings = listOf(
			SettingSpec.Dropdown(TARGET, "Target", listOf("Self", "All"), SELF),
		),
	)
}
