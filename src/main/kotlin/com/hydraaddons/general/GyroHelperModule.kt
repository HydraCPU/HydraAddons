package com.hydraaddons.general

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object GyroHelperModule {
	const val ID = "gyro_helper"
	const val DRAW_BOX = "draw_box"
	const val DRAW_RING = "draw_ring"
	const val RING_WIDTH = "ring_width"
	const val BOX_COLOR = "box_color"
	const val RING_COLOR = "ring_color"
	const val THROUGH_WALLS = "through_walls"

	const val DEFAULT_COLOR = 0xC48AFF

	fun build() = GenericModule(
		id = ID,
		name = "Gyro Helper",
		description = "Shows Gyrokinetic Wand target block and 10-block Gravity Storm pull radius.",
		category = Category.GENERAL,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(DRAW_BOX, "Draw Center Box", true),
			SettingSpec.Toggle(DRAW_RING, "Draw Sucking Range", true),
			SettingSpec.Slider(RING_WIDTH, "Ring Width", 1.0, 6.0, 0.5, 2.5),
			SettingSpec.Color(BOX_COLOR, "Box Color", DEFAULT_COLOR),
			SettingSpec.Color(RING_COLOR, "Ring Color", DEFAULT_COLOR),
			SettingSpec.Toggle(THROUGH_WALLS, "Through Walls", false),
		),
	)
}

object GyroHelperLogic {
	const val GYRO_ITEM_ID = "GYROKINETIC_WAND"
	const val RANGE = 25.0
	const val RADIUS = 10.0
	const val RING_Y_OFFSET = 2.05
	const val SEGMENTS = 64

	private val cachedOffsets: List<Pair<Double, Double>> = List(SEGMENTS) { i ->
		val angle = 2.0 * PI * i / SEGMENTS
		(RADIUS * cos(angle)) to (RADIUS * sin(angle))
	}

	fun isGyroItem(skyblockId: String?): Boolean = skyblockId == GYRO_ITEM_ID

	fun isValidSupportAbove(aboveEmpty: Boolean, aboveCarpet: Boolean): Boolean =
		aboveEmpty || aboveCarpet

	fun ringOffsets(): List<Pair<Double, Double>> = cachedOffsets
}
