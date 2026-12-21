package com.hydraaddons.slayer.general

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.Module
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerRole
import com.hydraaddons.slayer.SlayerSection

object SlayerEspModule {
	const val ID = "slayer_esp"
	const val BOSS_ESP = "boss_esp"
	const val MINIBOSS_ESP = "miniboss_esp"
	const val FILLED = "filled"
	const val OPACITY = "opacity"
	const val OUTLINE = "outline"
	const val BOSS_COLOR = "boss_color"
	const val MINIBOSS_COLOR = "miniboss_color"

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
			SettingSpec.Toggle(FILLED, "Filled", true),
			SettingSpec.Slider(OPACITY, "Opacity", 0.0, 100.0, 1.0, 18.0, "%"),
			SettingSpec.Toggle(OUTLINE, "Outline", true),
			SettingSpec.Color(BOSS_COLOR, "Boss Color", 0xFFFFFF),
			SettingSpec.Color(MINIBOSS_COLOR, "Miniboss Color", 0xFFFFFF),
		),
	)

	fun appearance(state: ModuleState, role: SlayerRole): EspAppearance? {
		val colorId = when (role) {
			SlayerRole.BOSS -> BOSS_COLOR
			SlayerRole.MINIBOSS -> MINIBOSS_COLOR
			else -> return null
		}
		return SlayerEspStyle.appearance(
			state.bool(FILLED),
			state.number(OPACITY),
			state.bool(OUTLINE),
			state.int(colorId),
		)
	}
}
