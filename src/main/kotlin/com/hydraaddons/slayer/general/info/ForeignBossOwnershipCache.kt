package com.hydraaddons.slayer.general.info

import com.hydraaddons.slayer.SlayerFamily
import java.util.IdentityHashMap

class ForeignBossOwnershipCache<Victim : Any> {
	private companion object { const val VICTIM_LIMIT = 64 }

	private val resolved = IdentityHashMap<Victim, SlayerFamily?>(VICTIM_LIMIT)
	private var scopedLevel: Any? = null
	private var scopedPlayer: Any? = null
	private var scopedRules = 0L
	private var scopedEncounter = 0L

	fun resolve(
		victim: Victim,
		level: Any,
		player: Any,
		rulesRevision: Long,
		encounterRevision: Long,
		lookup: () -> SlayerFamily?,
	): SlayerFamily? {
		if (scopedLevel !== level || scopedPlayer !== player || scopedRules != rulesRevision || scopedEncounter != encounterRevision) {
			clear()
			scopedLevel = level
			scopedPlayer = player
			scopedRules = rulesRevision
			scopedEncounter = encounterRevision
		}
		if (resolved.containsKey(victim)) return resolved[victim]
		return lookup().also { if (resolved.size < VICTIM_LIMIT) resolved[victim] = it }
	}

	fun forget(victim: Victim) {
		resolved.remove(victim)
	}

	fun clear() {
		if (resolved.isNotEmpty()) resolved.clear()
		scopedLevel = null
		scopedPlayer = null
	}
}
