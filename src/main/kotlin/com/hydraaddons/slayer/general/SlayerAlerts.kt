package com.hydraaddons.slayer.general

import com.hydraaddons.gui.HudAlert
import com.hydraaddons.slayer.SlayerNames
import com.hydraaddons.slayer.SlayerRole

enum class SlayerSpawn(val text: String, val setting: String) {
	BOSS("BOSS SPAWNED", SlayerAlertsModule.BOSS),
	MINIBOSS("MINIBOSS SPAWNED", SlayerAlertsModule.MINIBOSS);

	companion object {
		val bossMessage = Regex("""SLAYER BOSS! (?:The )?(.+) spawned!(?: \(\d+\))?""", RegexOption.IGNORE_CASE)
		private val minibossMessage = Regex("""(?:SLAYER )?MINIBOSS! (.+) spawned!(?: \(\d+\))?""", RegexOption.IGNORE_CASE)

		fun parse(line: String): SlayerSpawn? {
			val boss = bossMessage.matchEntire(line)?.groupValues?.get(1)
			if (boss != null) return BOSS.takeIf { SlayerNames.boss(boss) != null }
			val mini = minibossMessage.matchEntire(line)?.groupValues?.get(1) ?: return null
			return MINIBOSS.takeIf { SlayerNames.role(mini) == SlayerRole.MINIBOSS }
		}
	}
}

data class SlayerAlert(val spawn: SlayerSpawn, val expiresAt: Long) : HudAlert {
	override val text get() = spawn.text
	override fun opacity(now: Long): Float = ((expiresAt - now) / 250f).coerceIn(0f, 1f)
}

class SlayerAlerts {
	@Volatile private var alert: SlayerAlert? = null

	fun current(now: Long) = alert?.takeIf { now < it.expiresAt }

	fun clear() {
		alert = null
	}

	fun receive(message: String, now: Long, boss: Boolean, miniboss: Boolean) {
		if (!message.contains("spawned!", ignoreCase = true)) return
		for (raw in message.lineSequence()) {
			val spawn = SlayerSpawn.parse(SlayerNames.stripFormatting(raw)) ?: continue
			when (spawn) {
				SlayerSpawn.BOSS -> if (!boss) continue
				SlayerSpawn.MINIBOSS -> if (!miniboss || current(now)?.spawn == SlayerSpawn.BOSS) continue
			}
			alert = SlayerAlert(spawn, now + 1500L)
		}
	}
}
