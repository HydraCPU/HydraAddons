package com.hydraaddons.slayer.voidgloom

import kotlin.math.abs

data class GuardianBeam(
	val guardianRootId: Int,
	val targetRootId: Int?,
	val x: Double,
	val y: Double,
	val z: Double,
)

object VoidgloomLaser {
	private const val HORIZONTAL_RADIUS_SQUARED = 36.0
	private const val VERTICAL_MARGIN = 6.0

	fun isActive(
		bossRootId: Int,
		bossX: Double,
		bossY: Double,
		bossZ: Double,
		beams: List<GuardianBeam>,
	): Boolean = beams.any { beam ->
		if (beam.guardianRootId == bossRootId || beam.targetRootId == bossRootId) return@any true
		val dx = beam.x - bossX
		val dz = beam.z - bossZ
		dx * dx + dz * dz <= HORIZONTAL_RADIUS_SQUARED && abs(beam.y - bossY) <= VERTICAL_MARGIN
	}
}
