package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.SlayerSection
import com.hydraaddons.slayer.general.SlayerEspStyle
import net.minecraft.gizmos.GizmoStyle
import kotlin.math.roundToInt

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

	fun style(state: ModuleState): GizmoStyle? {
		val rgb = state.int("color")
		val alpha = (state.number("opacity") * 255 / 100).roundToInt()
		val fill = state.bool("filled") && alpha > 0
		val outline = state.bool("outline")
		val strokeColor = (SlayerEspStyle.STROKE_COLOR and 0xFF000000.toInt()) or rgb
		val fillColor = (alpha shl 24) or rgb
		return when {
			outline && fill -> GizmoStyle.strokeAndFill(strokeColor, SlayerEspStyle.STROKE_WIDTH, fillColor)
			outline -> GizmoStyle.stroke(strokeColor, SlayerEspStyle.STROKE_WIDTH)
			fill -> GizmoStyle.fill(fillColor)
			else -> null
		}
	}
}
