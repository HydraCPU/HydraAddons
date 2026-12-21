package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerSection

object SlayerAutoSwapModule {
	const val ID = "slayer_auto_swap"
	const val DELAY_MS = "delay_ms"
	const val AUTO_ATOMSPLIT = "auto_atomsplit"
	const val TO_KATANA = "to_katana_ms"
	const val USE_TICKS = "use_ticks_range"
	const val BACK = "return_ms"
	val delayBounds = 0..500

	fun build() = GenericModule(
		id = ID,
		name = "Auto Swap",
		description = "Select hotbar slots on hits or health.",
		category = Category.SLAYERS,
		section = SlayerSection.ENDERMAN.name,
		defaultEnabled = false,
		settings = listOf(
			SettingSpec.Range(DELAY_MS, "Delay", delayBounds, 0..0, unit = "ms"),
			SettingSpec.Toggle(AUTO_ATOMSPLIT, "Auto Atomsplit", false),
			SettingSpec.Range(TO_KATANA, "Swap to Katana", delayBounds, 50..100, unit = "ms"),
			SettingSpec.Range(USE_TICKS, "Use delay (ticks)", 0..2, 0..2),
			SettingSpec.Range(BACK, "Swap back", delayBounds, 50..100, unit = "ms"),
		),
	)
}
