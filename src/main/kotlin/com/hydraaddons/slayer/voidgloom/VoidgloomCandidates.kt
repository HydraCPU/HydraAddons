package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.slayer.SlayerRole
import com.hydraaddons.slayer.SlayerTarget
import java.util.UUID

class VoidgloomCandidates(
	private val player: String,
	private val tracked: UUID?,
	private val includeOthers: Boolean = false,
) {
	private var owned: VoidgloomObservation? = null
	private var multiple = false
	private var foreign: VoidgloomObservation? = null
	private var foreignDistance = Double.POSITIVE_INFINITY
	private var lostLabel = false

	val selected: VoidgloomObservation?
		get() = when {
			multiple -> null
			owned != null -> owned
			includeOthers -> foreign
			else -> null
		}
	val selectedOwned: Boolean get() = !multiple && owned != null
	val missingOwner: UUID? get() = tracked.takeIf { lostLabel && owned == null && (!includeOthers || foreign == null) }

	fun add(uuid: UUID, target: SlayerTarget, distanceSquared: Double = 0.0) {
		val observation = if (includeOthers) VoidgloomObservation.any(uuid, target, player)
			else VoidgloomObservation.owned(uuid, target, player)
		if (observation != null) {
			if (observation.owned) {
				if (owned != null && owned?.uuid != uuid) multiple = true
				owned = observation
			} else if (includeOthers) {
				val current = foreign
				val keepTracked = uuid == tracked
				val better = current == null || keepTracked ||
					(current.uuid != tracked && distanceSquared < foreignDistance)
				if (better) {
					foreign = observation
					foreignDistance = distanceSquared
				}
			}
			return
		}
		if (uuid != tracked || target.owner != null || target.ownershipAmbiguous || target.voidgloomPhasesConflict) return
		if (target.role == SlayerRole.OTHER || target.bossName == VoidgloomNametag.BOSS_NAME) lostLabel = true
	}
}
