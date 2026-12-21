package com.hydraaddons.slayer.wolf

import com.hydraaddons.slayer.SlayerRole
import com.hydraaddons.slayer.SlayerTarget
import java.util.UUID

class SlayerWolves {
	private data class TrackedWolf(val owner: String?, val nameAnchor: UUID?)

	private val tracked = mutableMapOf<UUID, TrackedWolf>()

	fun contains(uuid: UUID): Boolean = uuid in tracked

	fun nameAnchor(uuid: UUID): UUID? = tracked[uuid]?.nameAnchor

	fun updateAndGetFocusRole(
		uuid: UUID,
		target: SlayerTarget,
		player: String,
		nameAnchor: UUID? = null,
	): SlayerRole {
		if (target.role == SlayerRole.BOSS) return SlayerRole.BOSS
		val previous = tracked[uuid]
		if (!target.wolfMinion && previous == null) return target.role
		val owner = if (target.ownershipAmbiguous) null else target.owner ?: previous?.owner
		tracked[uuid] = TrackedWolf(owner, nameAnchor ?: previous?.nameAnchor)
		return if (player.equals(owner, ignoreCase = true)) SlayerRole.MECHANIC else SlayerRole.OTHER
	}

	fun retain(alive: (UUID) -> Boolean) {
		tracked.keys.removeIf { !alive(it) }
	}
}
