package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerSection

object SlayerAutoSwapModule {
	const val ID = "slayer_auto_swap"
	const val DELAY_MS = "delay_ms"
	const val PREDICT_SWAP = "predict_swap"
	const val PREDICT_LEAD_MS = "predict_lead_ms"
	const val OTHER_BOSSES = "other_bosses"
	const val AUTO_ATOMSPLIT = "auto_atomsplit"
	const val ATOMSPLIT_MINIBOSSES = "atomsplit_minibosses"
	const val TO_KATANA = "to_katana_ms"
	const val USE_TICKS = "use_ticks_range"
	const val BACK = "return_ms"
	const val AUTO_HEAL = "auto_heal"
	const val HEAL_LASER_ONLY = "heal_laser_only"
	const val HEAL_SLOT = "heal_slot"
	const val HEAL_HP = "heal_hp"
	const val MULTI_CAST = "heal_multi_cast"
	const val HEAL_UNTIL_HP = "heal_until_hp"
	const val TO_HEAL = "to_heal_ms"
	const val HEAL_USE_TICKS = "heal_use_ticks"
	const val HEAL_BACK = "heal_back_ms"
	const val HEAL_COOLDOWN = "heal_cooldown_s"
	const val ACTION_RADIUS = 10.0
	const val ACTION_RADIUS_SQUARED = ACTION_RADIUS * ACTION_RADIUS
	val delayBounds = 0..500

	fun build() = GenericModule(
		id = ID,
		name = "Auto Swap",
		description = "Select hotbar slots on hits or health.",
		category = Category.SLAYERS,
		section = SlayerSection.ENDERMAN.name,
		defaultEnabled = false,
		settings = listOf(
			SettingSpec.Range(DELAY_MS, "Delay", delayBounds, 0..150, unit = "ms"),
			SettingSpec.Toggle(PREDICT_SWAP, "Predict Swap", true),
			SettingSpec.Range(PREDICT_LEAD_MS, "Predict Lead", delayBounds, 100..220, unit = "ms"),
			SettingSpec.Toggle(OTHER_BOSSES, "Other bosses", false),
			SettingSpec.Toggle(AUTO_ATOMSPLIT, "Auto Atomsplit", true),
			SettingSpec.Toggle(ATOMSPLIT_MINIBOSSES, "Minibosses", true),
			SettingSpec.Range(TO_KATANA, "Swap to Katana", delayBounds, 50..150, unit = "ms"),
			SettingSpec.Range(USE_TICKS, "Use delay (ticks)", 0..2, 0..2),
			SettingSpec.Range(BACK, "Swap back", delayBounds, 50..152, unit = "ms"),
			SettingSpec.Toggle(AUTO_HEAL, "Auto Heal", true),
			SettingSpec.Toggle(HEAL_LASER_ONLY, "Laser Phase Only", true),
			SettingSpec.Slider(HEAL_SLOT, "Heal Slot", 1.0, 9.0, 1.0, 6.0),
			SettingSpec.Slider(HEAL_HP, "Heal HP", 1.0, 99.0, 1.0, 60.0, "%"),
			SettingSpec.Toggle(MULTI_CAST, "Multi Cast", true),
			SettingSpec.Slider(HEAL_UNTIL_HP, "Heal Until HP", 1.0, 99.0, 1.0, 80.0, "%"),
			SettingSpec.Range(TO_HEAL, "Swap to Heal", delayBounds, 50..100, unit = "ms"),
			SettingSpec.Range(HEAL_USE_TICKS, "Heal use delay (ticks)", 0..2, 0..2),
			SettingSpec.Range(HEAL_BACK, "Heal swap back", delayBounds, 50..100, unit = "ms"),
			SettingSpec.Slider(HEAL_COOLDOWN, "Heal Cooldown", 0.5, 15.0, 0.5, 2.0, "s"),
		),
	)
}
