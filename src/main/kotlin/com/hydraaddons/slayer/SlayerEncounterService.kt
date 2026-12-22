package com.hydraaddons.slayer

import com.hydraaddons.slayer.general.SlayerFight
import com.hydraaddons.slayer.general.SlayerMechanics
import com.hydraaddons.slayer.tarantula.TARANTULA_BOSSES
import com.hydraaddons.slayer.voidgloom.VoidgloomNametag
import com.hydraaddons.util.monotonicMillis

object SlayerEncounterService {
	private val fight = SlayerFight()

	fun receive(message: String, now: Long) = fight.receive(message, now)

	fun clear() = fight.clear()

	fun announced(now: Long): String? = fight.announced(now)

	fun voidgloom(now: Long = monotonicMillis()): Long? = fight.encounterId(now, VoidgloomNametag.BOSS_NAME)

	fun tarantula(now: Long = monotonicMillis()): Long? = fight.encounterId(now, TARANTULA_BOSSES)

	fun mechanics(): SlayerMechanics? =
		fight.announced(monotonicMillis())?.let { SlayerMechanics(it, fight.wolves) }

	fun hasMatchingBoss(nearby: List<SlayerTarget>, player: String): Boolean =
		fight.active(monotonicMillis(), nearby, player)
}
