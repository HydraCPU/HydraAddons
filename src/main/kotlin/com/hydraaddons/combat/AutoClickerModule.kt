package com.hydraaddons.combat

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec

object AutoClickerModule {
	const val ID = "auto_clicker"
	const val MODE = "mode"
	const val HOLD = 0
	const val TOGGLE = 1
	const val KEY = "key"
	const val CPS = "cps"
	const val HOLD_MS = "hold_ms"
	const val GAUSSIAN = "gaussian"
	const val TERMINATOR = "terminator_only"

	fun build() = GenericModule(
		id = ID,
		name = "AutoClicker",
		description = "Repeat attacks on hold or with a toggle key.",
		category = Category.COMBAT,
		defaultEnabled = false,
		settings = listOf(
			SettingSpec.Dropdown(MODE, "Mode", listOf("Hold", "Toggle"), HOLD),
			SettingSpec.Keybind(KEY, "Toggle key", 74),
			SettingSpec.Range(CPS, "CPS", 1..20, 10..14),
			SettingSpec.Range(HOLD_MS, "Hold delay", 0..2000, 100..150, step = 10, quadratic = true, unit = "ms"),
			SettingSpec.Toggle(GAUSSIAN, "Gaussian timing", true),
			SettingSpec.Toggle(TERMINATOR, "Terminator only", false),
		),
	)

	fun canRepeat(clearAim: Boolean, usingItem: Boolean, mining: Boolean, itemId: String, terminatorOnly: Boolean) =
		clearAim && !usingItem && !mining && allowsItem(itemId, terminatorOnly)

	fun allowsItem(id: String, terminatorOnly: Boolean): Boolean =
		!id.equals("DUNGEONBREAKER", ignoreCase = true) &&
			(!terminatorOnly || id.equals("TERMINATOR", ignoreCase = true) || id.equals("STARRED_TERMINATOR", ignoreCase = true))
}
