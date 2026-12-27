package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.general.EspAppearance
import kotlin.math.roundToInt
import kotlin.math.sqrt

object DoorEspModule {
	const val ID = "door_esp"
	const val BLOOD_RUSH = "blood_rush"
	const val NEXT_ONLY = "next_only"
	const val NORMAL_DOORS = "normal_doors"
	const val RENDER_MODE = "render_mode"
	const val OPACITY = "opacity"
	const val LOCKED_COLOR = "locked_color"
	const val BLOOD_COLOR = "blood_color"
	const val READY_COLOR = "ready_color"
	const val NORMAL_COLOR = "normal_color"

	const val MODE_OUTLINE = 0
	const val MODE_FILL = 1
	const val MODE_FILLED_OUTLINE = 2

	const val DEFAULT_LOCKED_COLOR = 0xFF3333
	const val DEFAULT_BLOOD_COLOR = 0xCC1122
	const val DEFAULT_READY_COLOR = 0x33FF55
	const val DEFAULT_NORMAL_COLOR = 0xFFFFFF

	private const val STROKE_WIDTH = 2.0f
	private const val NORMAL_OPACITY_SCALE = 0.60

	fun build() = GenericModule(
		id = ID,
		name = "Door ESP",
		description = "Highlight Wither, Blood, and normal dungeon doors.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(BLOOD_RUSH, "Wither & Blood Doors", true),
			SettingSpec.Toggle(NEXT_ONLY, "Next Door Only", true),
			SettingSpec.Toggle(NORMAL_DOORS, "Normal Doors", true),
			SettingSpec.Dropdown(RENDER_MODE, "Render Mode", listOf("Outline", "Fill", "Filled Outline"), MODE_FILLED_OUTLINE),
			SettingSpec.Slider(OPACITY, "Fill Opacity", 0.0, 100.0, 1.0, 30.0, "%"),
			SettingSpec.Color(LOCKED_COLOR, "Locked Wither Color", DEFAULT_LOCKED_COLOR),
			SettingSpec.Color(BLOOD_COLOR, "Locked Blood Color", DEFAULT_BLOOD_COLOR),
			SettingSpec.Color(READY_COLOR, "Key Ready Color", DEFAULT_READY_COLOR),
			SettingSpec.Color(NORMAL_COLOR, "Normal Door Color", DEFAULT_NORMAL_COLOR),
		),
	)

	fun appearance(state: ModuleState, rgb: Int, normalDoor: Boolean = false): EspAppearance? {
		val mode = state.int(RENDER_MODE)
		val filled = mode == MODE_FILL || mode == MODE_FILLED_OUTLINE
		val outline = mode == MODE_OUTLINE || mode == MODE_FILLED_OUTLINE
		val target = (state.number(OPACITY).coerceIn(0.0, 100.0) / 100.0) * if (normalDoor) NORMAL_OPACITY_SCALE else 1.0
		val perFace = if (filled && target > 0.0) 1.0 - sqrt(1.0 - target) else 0.0
		val alpha = (perFace * 255.0).roundToInt().coerceIn(0, 255)
		val hasFill = filled && alpha > 0
		if (!outline && !hasFill) return null
		val cleanRgb = rgb and 0xFFFFFF
		val strokeColor = if (outline) (0xFF shl 24) or cleanRgb else 0
		val fillColor = if (hasFill) (alpha shl 24) or cleanRgb else 0
		return EspAppearance(strokeColor, STROKE_WIDTH, fillColor)
	}
}
