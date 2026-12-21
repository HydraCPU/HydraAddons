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

	private val timerOrder = compareBy<Candidate>({ it.position.x }, { it.position.y }, { it.position.z })

	fun couldBeLabel(text: String): Boolean = '/' in text || '!' in text

	fun detect(labels: Iterable<CocoonLabel>, parts: Iterable<CocoonPart> = emptyList()): List<AABB> {
		val shootMe = mutableListOf<Vec3>()
		val timers = mutableListOf<CocoonLabel>()
		for (label in labels) {
			if (!couldBeLabel(label.text)) continue
			val clean = SlayerNames.stripFormatting(label.text)
			when {
				clean.equals("SHOOT ME!", ignoreCase = true) -> shootMe.add(label.position)
				TIMER_PATTERN.matches(clean) -> timers.add(label)
			}
		}
		if (timers.isEmpty()) return emptyList()
		val candidates = timers.mapNotNull { timer ->
			val marked = shootMe.any { it.distanceToSqr(timer.position) <= PAIR_RADIUS_SQUARED }
			if (marked || timer.hasHead) Candidate(timer.position, marked) else null
		}.distinctBy { it.position }.sortedWith(timerOrder)
		if (candidates.isEmpty()) return emptyList()
		for (part in parts) {
			findOwningTimer(part, candidates)?.parts?.add(part)
		}
		return candidates.mapNotNull { timer ->
			if (timer.marked || timer.hasStack()) buildBox(timer.position, timer.parts) else null
		}
	}

	private class Candidate(val position: Vec3, val marked: Boolean) {
		val parts = mutableListOf<CocoonPart>()

		fun hasStack(): Boolean {
			if (parts.size < 2) return false
			return parts.maxOf { it.position.y } - parts.minOf { it.position.y } >= 0.1
		}
	}

	private fun findOwningTimer(part: CocoonPart, timers: List<Candidate>): Candidate? {
		var best: Candidate? = null
		var bestVertical = Double.POSITIVE_INFINITY
		var bestHorizontal = Double.POSITIVE_INFINITY
		for (timer in timers) {
			val dx = part.position.x - timer.position.x
			val dz = part.position.z - timer.position.z
			val horizontal = dx * dx + dz * dz
			if (horizontal > PART_HORIZONTAL_SQUARED) continue
			val below = timer.position.y - part.position.y
			if (timer.marked && below < PART_ABOVE_TOLERANCE) continue
			val vertical = abs(below)
			if (vertical > PART_BELOW_RANGE) continue
			if (vertical < bestVertical - 1e-6 || (abs(vertical - bestVertical) <= 1e-6 && horizontal < bestHorizontal)) {
				bestVertical = vertical
				bestHorizontal = horizontal
				best = timer
			}
		}
		return best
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
		if (!ownOnly) return boxes
		if (!hasEncounter || ownBoss == null) return emptyList()
		return boxes.filter { box ->
			val center = box.center
			val ownDist = center.distanceToSqr(ownBoss)
			ownDist <= OWN_BOSS_RADIUS_SQUARED && foreignBosses.none { center.distanceToSqr(it) <= ownDist + 1e-6 }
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
