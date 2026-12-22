package com.hydraaddons.slayer.general

import com.hydraaddons.slayer.SlayerNames
import com.hydraaddons.slayer.SlayerRole
import com.hydraaddons.slayer.SlayerTarget
import com.hydraaddons.slayer.wolf.SlayerWolves

class SlayerFight {
	private val end = Regex("""SLAYER QUEST (?:COMPLETE|FAILED|CANCELLED|STARTED)!""", RegexOption.IGNORE_CASE)
	var wolves: SlayerWolves? = null
		private set
	private var boss: String? = null
	private var deadline = Long.MIN_VALUE
	private var encounter = 0L

	fun clear() {
		wolves = null
		boss = null
		deadline = Long.MIN_VALUE
	}

	fun receive(message: String, now: Long) {
		if (!message.contains("slayer", ignoreCase = true)) return
		for (raw in message.lineSequence()) {
			val line = SlayerNames.stripFormatting(raw)
			val title = SlayerSpawn.bossMessage.matchEntire(line)?.groupValues?.get(1)
			if (title != null) {
				boss = SlayerNames.boss(title) ?: continue
				encounter++
				wolves = if (boss == "packmaster soul") SlayerWolves() else null
				deadline = now + 240_000L
			} else if (end.matches(line) || line == "NICE! SLAYER BOSS SLAIN!" || line.startsWith("Your Slayer Kill gave you ")) {
				clear()
			}
		}
	}

	fun announced(now: Long): String? {
		if (boss != null && now >= deadline) clear()
		return boss
	}

	fun encounterId(now: Long, name: String): Long? = encounter.takeIf { announced(now) == name }

	fun encounterId(now: Long, names: Collection<String>): Long? = encounter.takeIf { announced(now) in names }

	fun active(now: Long, nearby: List<SlayerTarget>, player: String): Boolean {
		val title = announced(now) ?: return false
		return nearby.any {
			it.role == SlayerRole.BOSS && it.bossName == title && !it.ownershipAmbiguous &&
				(it.owner == null || it.owner.equals(player, ignoreCase = true))
		}
	}
}
