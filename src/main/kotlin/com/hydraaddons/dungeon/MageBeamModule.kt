package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import kotlin.math.sqrt

object MageBeamModule {
	const val ID = "mage_beam"
	const val COLOR = "color"
	const val RAINBOW = "rainbow"
	const val WIDTH = "width"
	const val DURATION = "duration"
	const val THROUGH_WALLS = "through_walls"
	const val HIDE_SHEEP = "hide_sheep"

	fun build() = GenericModule(
		id = ID,
		name = "Mage Beam",
		description = "Replaces noisy Mage beam firework particles with a clean 3D beam and hides Mage sheep.",
		category = Category.DUNGEONS,
		section = DungeonSection.GENERAL.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Color(COLOR, "Beam Color", 0xFFFFFF),
			SettingSpec.Toggle(RAINBOW, "Rainbow Beam", false),
			SettingSpec.Slider(WIDTH, "Beam Width", 1.0, 6.0, 0.5, 2.5),
			SettingSpec.Slider(DURATION, "Fade Duration", 0.2, 2.0, 0.1, 0.7, "s"),
			SettingSpec.Toggle(THROUGH_WALLS, "Through Walls", false),
			SettingSpec.Toggle(HIDE_SHEEP, "Hide Mage Sheep", true),
		),
	)
}

object MageBeamLogic {
	fun isCollinearNext(
		ax: Double,
		ay: Double,
		az: Double,
		bx: Double,
		by: Double,
		bz: Double,
		cx: Double,
		cy: Double,
		cz: Double,
		minStep: Double = 0.08,
		maxStep: Double = 1.6,
		minDot: Double = 0.96,
	): Boolean {
		val dx1 = bx - ax
		val dy1 = by - ay
		val dz1 = bz - az
		val len1 = sqrt(dx1 * dx1 + dy1 * dy1 + dz1 * dz1)
		if (len1 < minStep || len1 > maxStep) return false

		val dx2 = cx - bx
		val dy2 = cy - by
		val dz2 = cz - bz
		val len2 = sqrt(dx2 * dx2 + dy2 * dy2 + dz2 * dz2)
		if (len2 < minStep || len2 > maxStep) return false

		val dot = (dx1 * dx2 + dy1 * dy2 + dz1 * dz2) / (len1 * len2)
		return dot >= minDot
	}
}
