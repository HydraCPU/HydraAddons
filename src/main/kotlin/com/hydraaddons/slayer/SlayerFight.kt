package com.hydraaddons.slayer

class SlayerFight {
	private val spawn = Regex("""SLAYER BOSS! (?:The )?(.+) spawned!""", RegexOption.IGNORE_CASE)
	private val end = Regex("""SLAYER QUEST (?:COMPLETE|FAILED|CANCELLED|STARTED)!""", RegexOption.IGNORE_CASE)
	private var boss: String? = null
	private var deadline = Long.MIN_VALUE

	fun clear() {
		boss = null
		deadline = Long.MIN_VALUE
	}

	fun receive(message: String, now: Long) {
		if (!message.contains("slayer", ignoreCase = true)) return
		for (raw in message.lineSequence()) {
			val line = SlayerNames.stripFormatting(raw)
			val title = spawn.matchEntire(line)?.groupValues?.get(1)
			if (title != null) {
				boss = SlayerNames.boss(title) ?: continue
				deadline = now + 240_000L
			} else if (end.matches(line) || line.startsWith("Your Slayer Kill gave you ")) {
				clear()
			}
		}
	}

	fun announced(now: Long): String? = boss?.takeIf { now < deadline }

	fun active(now: Long, nearby: List<SlayerTarget>, player: String): Boolean {
		val title = announced(now) ?: return false
		return nearby.any {
			it.role == SlayerRole.BOSS && it.bossName == title &&
				(it.owner == null || it.owner.equals(player, ignoreCase = true))
		}
	}
}
