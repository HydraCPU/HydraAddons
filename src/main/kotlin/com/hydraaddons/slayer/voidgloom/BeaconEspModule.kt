package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerSection
import com.hydraaddons.slayer.general.SlayerEspStyle
import kotlin.math.roundToInt

data class BeaconEspAppearance(
	val strokeColor: Int,
	val strokeWidth: Float,
	val fillColor: Int,
) {
	val hasStroke: Boolean get() = strokeColor ushr 24 != 0
	val hasFill: Boolean get() = fillColor ushr 24 != 0
}

object BeaconEspModule {
	const val ID = "beacon_esp"

	fun build() = GenericModule(
		id = ID,
		name = "Beacon ESP",
		description = "Highlight your Voidgloom's beacon after it lands.",
		category = Category.SLAYERS,
		section = SlayerSection.ENDERMAN.name,
		defaultEnabled = false,
		settings = listOf(
			SettingSpec.Toggle("filled", "Filled", true),
			SettingSpec.Slider("opacity", "Opacity", 0.0, 100.0, 1.0, 18.0, "%"),
			SettingSpec.Toggle("outline", "Outline", true),
			SettingSpec.Color("color", "Color", 0xFFFFFF),
		),
	)

	fun appearance(state: ModuleState): BeaconEspAppearance? {
		val rgb = state.int("color") and 0xFFFFFF
		val alpha = (state.number("opacity") * 255 / 100).roundToInt().coerceIn(0, 255)
		val fill = state.bool("filled") && alpha > 0
		val outline = state.bool("outline")
		if (!outline && !fill) return null
		val strokeColor = if (outline) (SlayerEspStyle.STROKE_COLOR and 0xFF000000.toInt()) or rgb else 0
		val fillColor = if (fill) (alpha shl 24) or rgb else 0
		return BeaconEspAppearance(strokeColor, SlayerEspStyle.STROKE_WIDTH, fillColor)
	}
}
