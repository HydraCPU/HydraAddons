package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.slayer.SlayerRole
import com.hydraaddons.slayer.SlayerTarget
import java.util.UUID

class VoidgloomCandidates(private val player: String, private val tracked: UUID?) {
	private var owned: VoidgloomObservation? = null
	private var multiple = false
	private var lostLabel = false

	val selected: VoidgloomObservation? get() = owned.takeUnless { multiple }
	val missingOwner: UUID? get() = tracked.takeIf { lostLabel && owned == null }

	fun add(uuid: UUID, target: SlayerTarget) {
		val observation = VoidgloomObservation.owned(uuid, target, player)
		if (observation != null) {
			if (owned != null && owned?.uuid != uuid) multiple = true
			owned = observation
			return
		}
		if (uuid != tracked || target.owner != null || target.ownershipAmbiguous || target.voidgloomPhasesConflict) return
		if (target.role == SlayerRole.OTHER || target.bossName == VoidgloomNametag.BOSS_NAME) lostLabel = true
	}
}
