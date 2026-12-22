package com.hydraaddons.slayer

import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.sqrt

data class SlayerLabelLocation(val id: Int, val position: Vec3, val bounds: AABB)

data class SlayerLabelStand(val location: SlayerLabelLocation, val owner: String?, val bossName: Boolean) {
	companion object {
		fun from(location: SlayerLabelLocation, text: String): SlayerLabelStand? {
			val clean = SlayerNames.stripFormatting(text)
			if (clean.isEmpty()) return null
			val owner = SlayerEntityResolver.ownerFromCleanLabel(clean)
			val bossName = SlayerNames.isBossOrWolfMinionClean(clean)
			return if (owner != null || bossName) SlayerLabelStand(location, owner, bossName) else null
		}
	}
}

class SlayerOwnerLookup(private val coverage: AABB?, private val query: (AABB) -> List<SlayerLabelStand>) {
	private val snapshot by lazy(LazyThreadSafetyMode.NONE) { coverage?.let(query).orEmpty() }
	private val radius = SlayerEntityResolver.NEARBY_OWNER_RADIUS

	private fun covers(area: AABB): Boolean = coverage?.let {
		it.minX <= area.minX && it.minY <= area.minY && it.minZ <= area.minZ &&
			it.maxX >= area.maxX && it.maxY >= area.maxY && it.maxZ >= area.maxZ
	} ?: false

	private fun labels(area: AABB): List<SlayerLabelStand> =
		if (covers(area)) snapshot.filter { it.location.bounds.intersects(area) } else query(area)

	fun nearbyOwnerLabels(anchor: SlayerLabelLocation, ownStands: IntRange): List<SlayerOwnerLabel> {
		val candidates = labels(anchor.bounds.inflate(radius)).mapNotNull { label ->
			val owner = label.owner ?: return@mapNotNull null
			val location = label.location
			if (location.id == anchor.id) return@mapNotNull null
			val distanceSquared = location.position.distanceToSqr(anchor.position)
			if (distanceSquared !in 0.0..SlayerEntityResolver.NEARBY_OWNER_RADIUS_SQUARED) return@mapNotNull null
			Candidate(location, owner, distanceSquared)
		}
		if (candidates.isEmpty()) return emptyList()
		val union = candidates.map { it.location.bounds.inflate(radius) }.reduce(::union)
		val names = labels(union).filter { it.bossName }
		return candidates.map { (stand, owner, distanceSquared) ->
			val competing = competingDistance(names, stand, anchor.id, ownStands, stand.bounds.inflate(radius))
			SlayerOwnerLabel(stand.id, owner, distanceSquared, competing)
		}
	}

	fun competingNameDistanceSquared(
		stand: SlayerLabelLocation,
		anchorId: Int,
		ownStands: IntRange,
		distanceSquared: Double,
	): Double {
		val area = stand.bounds.inflate(maxOf(radius, sqrt(distanceSquared)))
		return competingDistance(labels(area), stand, anchorId, ownStands, area)
	}

	private fun competingDistance(
		names: List<SlayerLabelStand>,
		stand: SlayerLabelLocation,
		anchorId: Int,
		ownStands: IntRange,
		area: AABB,
	): Double =
		names.asSequence()
			.filter {
				it.bossName && it.location.id != anchorId && it.location.id != stand.id &&
					it.location.id !in ownStands && it.location.bounds.intersects(area)
			}
			.minOfOrNull { it.location.position.distanceToSqr(stand.position) } ?: Double.POSITIVE_INFINITY

	private fun union(a: AABB, b: AABB): AABB = AABB(
		minOf(a.minX, b.minX), minOf(a.minY, b.minY), minOf(a.minZ, b.minZ),
		maxOf(a.maxX, b.maxX), maxOf(a.maxY, b.maxY), maxOf(a.maxZ, b.maxZ),
	)

	private data class Candidate(val location: SlayerLabelLocation, val owner: String, val distanceSquared: Double)
}
