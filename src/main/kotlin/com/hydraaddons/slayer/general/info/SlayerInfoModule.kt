package com.hydraaddons.slayer.general.info

import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerSection

object SlayerInfoModule {
	const val ID = "slayer_info"
	const val SEND_TO_PARTY = "count"
	const val SHOW_COUNT = "progress"

	fun build() = GenericModule(
		id = ID,
		name = "Slayer Info",
		description = "Track session kills, spawn times and bosses per hour.",
		category = Category.SLAYERS,
		section = SlayerSection.GENERAL.name,
		defaultEnabled = false,
		settings = listOf(
			SettingSpec.Position("position", "Edit HUD Position", HudPosition(9869, 1783)),
			SettingSpec.Toggle(SHOW_COUNT, "Boss Count", true),
			SettingSpec.Toggle(SEND_TO_PARTY, "Send Count to Party", false),
			SettingSpec.Toggle("own", "Own Bosses Only", true),
			SettingSpec.Toggle("kills", "Session Kills", true),
			SettingSpec.Toggle("last", "Last Kill Time", true),
			SettingSpec.Toggle("hourly", "Bosses per Hour", true),
			SettingSpec.Toggle("avg_kill", "Average Kill Time", true),
			SettingSpec.Toggle("avg_spawn", "Average Spawn Time", true),
			SettingSpec.Toggle("background", "Background", true),
			SettingSpec.Toggle("hide_idle", "Hide When Idle", true),
		),
	)
}
