package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerSection

object StageInfoModule {
	const val ID = "stage_info"
	const val POSITION = "position"
	const val SHOW_STATUS = "show_status"
	const val LASER_TIMER = "laser_timer"
	const val OTHER_BOSSES = "other_bosses"
	const val TIER_1 = "tier_1"
	const val TIER_2 = "tier_2"
	const val TIER_3 = "tier_3"
	const val TIER_4 = "tier_4"
	const val BACKGROUND = "background"

	fun build() = GenericModule(
		id = ID,
		name = "Stage Info",
		description = "Show Voidgloom HP/hits and laser phase countdown.",
		category = Category.SLAYERS,
		section = SlayerSection.ENDERMAN.name,
		defaultEnabled = false,
		settings = listOf(
			SettingSpec.Position(POSITION, "Edit HUD Position", HudPosition(5000, 3500)),
			SettingSpec.Toggle(SHOW_STATUS, "HP / Hits", true),
			SettingSpec.Toggle(LASER_TIMER, "Laser Timer", true),
			SettingSpec.Toggle(OTHER_BOSSES, "Other bosses", true),
			SettingSpec.Toggle(TIER_1, "Tier I", true),
			SettingSpec.Toggle(TIER_2, "Tier II", true),
			SettingSpec.Toggle(TIER_3, "Tier III", true),
			SettingSpec.Toggle(TIER_4, "Tier IV", true),
			SettingSpec.Toggle(BACKGROUND, "Background", false),
		),
	)

	fun allowsTier(state: ModuleState, tier: Int?): Boolean = when (tier) {
		1 -> state.bool(TIER_1)
		2 -> state.bool(TIER_2)
		3 -> state.bool(TIER_3)
		4 -> state.bool(TIER_4)
		else -> true
	}
}
