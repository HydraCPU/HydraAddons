package com.hydraaddons.slayer.tarantula

import com.hydraaddons.slayer.SlayerNames
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.abs

data class CocoonLabel(
	val position: Vec3,
	val text: String,
	val hasHead: Boolean = false,
)

data class CocoonPart(
	val position: Vec3,
	val height: Double,
)

object CocoonDetector {
	const val SCAN_RADIUS = 32.0
	private const val PAIR_RADIUS_SQUARED = 2.5 * 2.5
	private const val PART_HORIZONTAL_SQUARED = 0.35 * 0.35
	private const val PART_ABOVE_TOLERANCE = -0.15
	private const val PART_BELOW_RANGE = 0.95
	private const val OWN_BOSS_RADIUS_SQUARED = 24.0 * 24.0
	private const val PART_HALF_WIDTH = 0.34
	private const val PART_HEAD_HEIGHT = 0.57
	private const val PART_TOP_OFFSET = 0.17
	private const val FALLBACK_HALF_WIDTH = 0.34
	private const val FALLBACK_BOTTOM = -0.05
	private const val FALLBACK_TOP = 1.25
	private val TIMER_PATTERN = Regex("""\d+s\s+\d+/\d+""")

	fun detect(labels: List<CocoonLabel>, parts: List<CocoonPart> = emptyList()): List<AABB> {
		val shootMe = mutableListOf<Vec3>()
		val candidateTimers = mutableListOf<CocoonLabel>()
		for (label in labels) {
			val clean = SlayerNames.stripFormatting(label.text).trim()
			when {
				clean.equals("SHOOT ME!", ignoreCase = true) -> shootMe.add(label.position)
				TIMER_PATTERN.matches(clean) -> candidateTimers.add(label)
			}
		}
		if (candidateTimers.isEmpty()) return emptyList()
		val validTimers = candidateTimers.mapNotNull { timer ->
			val nearShoot = shootMe.any { it.distanceToSqr(timer.position) <= PAIR_RADIUS_SQUARED }
			if (nearShoot || timer.hasHead) timer.position else null
		}
		if (validTimers.isEmpty()) return emptyList()
		val assignedParts = Array(validTimers.size) { mutableListOf<CocoonPart>() }
		for (part in parts) {
			val owner = findOwningTimer(part, validTimers)
			if (owner >= 0) assignedParts[owner].add(part)
		}
		return validTimers.indices.map { index ->
			buildBox(validTimers[index], assignedParts[index])
		}
	}

	private fun findOwningTimer(part: CocoonPart, timers: List<Vec3>): Int {
		var bestIndex = -1
		var bestVertical = Double.POSITIVE_INFINITY
		var bestHorizontal = Double.POSITIVE_INFINITY
		for (i in timers.indices) {
			val timer = timers[i]
			val dx = part.position.x - timer.x
			val dz = part.position.z - timer.z
			val horizontal = dx * dx + dz * dz
			if (horizontal > PART_HORIZONTAL_SQUARED) continue
			val below = timer.y - part.position.y
			if (below < PART_ABOVE_TOLERANCE || below > PART_BELOW_RANGE) continue
			val vertical = abs(below)
			if (vertical < bestVertical - 1e-6 || (abs(vertical - bestVertical) <= 1e-6 && horizontal < bestHorizontal)) {
				bestVertical = vertical
				bestHorizontal = horizontal
				bestIndex = i
			}
		}
		return bestIndex
	}

	private fun buildBox(timer: Vec3, ownedParts: List<CocoonPart>): AABB {
		if (ownedParts.isEmpty()) {
			return AABB(
				timer.x - FALLBACK_HALF_WIDTH,
				timer.y + FALLBACK_BOTTOM,
				timer.z - FALLBACK_HALF_WIDTH,
				timer.x + FALLBACK_HALF_WIDTH,
				timer.y + FALLBACK_TOP,
				timer.z + FALLBACK_HALF_WIDTH,
			)
		}
		var minX = Double.POSITIVE_INFINITY
		var minY = Double.POSITIVE_INFINITY
		var minZ = Double.POSITIVE_INFINITY
		var maxX = Double.NEGATIVE_INFINITY
		var maxY = Double.NEGATIVE_INFINITY
		var maxZ = Double.NEGATIVE_INFINITY
		for (part in ownedParts) {
			val top = part.position.y + part.height + PART_TOP_OFFSET
			minX = minOf(minX, part.position.x - PART_HALF_WIDTH)
			maxX = maxOf(maxX, part.position.x + PART_HALF_WIDTH)
			minZ = minOf(minZ, part.position.z - PART_HALF_WIDTH)
			maxZ = maxOf(maxZ, part.position.z + PART_HALF_WIDTH)
			minY = minOf(minY, top - PART_HEAD_HEIGHT)
			maxY = maxOf(maxY, top)
		}
		return AABB(minX, minY, minZ, maxX, maxY, maxZ)
	}

	fun filterBoxes(
		boxes: List<AABB>,
		ownOnly: Boolean,
		hasEncounter: Boolean,
		ownBoss: Vec3?,
		foreignBosses: List<Vec3>,
	): List<AABB> {
		if (ownOnly && !hasEncounter) return emptyList()
		if (!ownOnly || ownBoss == null) return boxes
		return boxes.filter { box ->
			val center = box.center
			val ownDist = center.distanceToSqr(ownBoss)
			ownDist <= OWN_BOSS_RADIUS_SQUARED && foreignBosses.none { center.distanceToSqr(it) < ownDist }
		}
	}

	fun filter(
		labels: List<CocoonLabel>,
		ownOnly: Boolean,
		hasEncounter: Boolean,
		ownBoss: Vec3?,
		foreignBosses: List<Vec3>,
	): List<AABB> {
		if (ownOnly && !hasEncounter) return emptyList()
		return filterBoxes(detect(labels), ownOnly, hasEncounter, ownBoss, foreignBosses)
	}
}
