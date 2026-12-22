package com.hydraaddons.slayer.general

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.Module
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerSection

object SlayerFocusModule {
	const val ID = "slayer_focus"
	const val HIDE_MOBS = "hide_mobs"
	const val HIDE_PLAYERS = "hide_players"
	const val HIDE_ARMOR_STANDS = "hide_armor_stands"
	const val KEEP_PARTY_VISIBLE = "keep_party_visible"
	const val KEEP_MINIBOSSES_VISIBLE = "keep_minibosses_visible"

	fun build(): Module = GenericModule(
		id = ID,
		name = "Slayer Focus",
		description = "Hide nearby entities while your Slayer boss is alive.",
		category = Category.SLAYERS,
		section = SlayerSection.GENERAL.name,
		defaultEnabled = false,
		supportsHoldBind = true,
		settings = listOf(
			SettingSpec.Toggle(HIDE_MOBS, "Hide Mobs", true),
			SettingSpec.Toggle(HIDE_PLAYERS, "Hide Players", true),
			SettingSpec.Toggle(HIDE_ARMOR_STANDS, "Hide Armor Stands", true),
			SettingSpec.Toggle(KEEP_PARTY_VISIBLE, "Keep Party Visible", true),
			SettingSpec.Toggle(KEEP_MINIBOSSES_VISIBLE, "Keep Minibosses Visible", true),
		),
	)
}
