package com.hydraaddons.slayer.general.info

import com.hydraaddons.slayer.SlayerFamily
import com.hydraaddons.slayer.SlayerRole
import com.hydraaddons.slayer.SlayerTarget
import java.util.UUID

class ForeignBossHits {
	private data class Hit(val family: SlayerFamily, val time: Long)
	private val hits = mutableMapOf<UUID, Hit>()

	fun record(id: UUID, family: SlayerFamily?, now: Long) {
		if (family == null) {
			hits.remove(id)
			return
		}
		hits.values.removeIf { now - it.time > MAX_AGE }
		hits[id] = Hit(family, now)
	}

	fun consume(id: UUID, now: Long): SlayerFamily? {
		val hit = hits.remove(id) ?: return null
		return hit.family.takeIf { now - hit.time in 0..MAX_AGE }
	}

	fun clear() = hits.clear()

	companion object {
		private const val MAX_AGE = 500L

		fun fromPlayer(playerId: Int, causeId: Int, directId: Int, projectileOwnerId: Int?): Boolean {
			if (causeId >= 0) return causeId == playerId
			return directId == playerId || projectileOwnerId == playerId
		}

		fun familyOf(target: SlayerTarget, player: String): SlayerFamily? {
			if (target.role != SlayerRole.BOSS || target.ownershipAmbiguous) return null
			val owner = target.owner ?: return null
			return target.family?.takeUnless { owner.equals(player, ignoreCase = true) }
		}
	}
}
