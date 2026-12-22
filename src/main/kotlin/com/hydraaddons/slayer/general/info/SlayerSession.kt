package com.hydraaddons.slayer.general.info

import com.hydraaddons.slayer.SlayerFamily
import com.hydraaddons.slayer.SlayerNames
import com.hydraaddons.slayer.SlayerRole
import com.hydraaddons.slayer.general.SlayerSpawn

data class SlayerStats(
	val family: SlayerFamily,
	val kills: Int,
	val lastKill: Long?,
	val averageKill: Long?,
	val averageSpawn: Long?,
	val hourly: Double?,
)

class SlayerSession {
	private data class Fight(val family: SlayerFamily, val spawned: Long)
	private var quest: Long? = null
	private var fight: Fight? = null
	private var previous: Long? = null
	private var killTime = 0L
	private var spawnTime = 0L
	private var elapsed = 0L
	private var fights = 0
	private var spawns = 0
	private var cycles = 0
	var stats: SlayerStats? = null
		private set
	var encounterRevision = 0L
		private set

	fun pause() {
		setEncounter(null, null)
		previous = null
	}

	private fun setEncounter(quest: Long?, fight: Fight?) {
		if (this.quest != quest || this.fight !== fight) encounterRevision++
		this.quest = quest
		this.fight = fight
	}

	fun active(now: Long): Boolean {
		val current = fight
		if (current != null) return now - current.spawned in 0..FIGHT_LIMIT
		return recent(quest, now) || recent(previous, now)
	}

	private fun recent(time: Long?, now: Long) = time != null && now - time in 0..IDLE_LIMIT

	fun message(raw: String, now: Long): SlayerFamily? {
		val line = SlayerNames.stripFormatting(raw)
		when {
			line == "SLAYER QUEST STARTED!" -> {
				if (!recent(previous, now)) previous = null
				setEncounter(now, null)
			}
			line == "SLAYER QUEST FAILED!" || line == "SLAYER QUEST CANCELLED!" -> pause()
			line == "SLAYER QUEST COMPLETE!" || line == "NICE! SLAYER BOSS SLAIN!" ||
				healing.matches(line) -> return finish(now)
			line.startsWith("SLAYER BOSS!") -> {
				val name = SlayerSpawn.bossMessage.matchEntire(line)?.groupValues?.get(1) ?: return null
				val boss = SlayerNames.classify(name)?.takeIf { it.role == SlayerRole.BOSS } ?: return null
				val family = boss.family ?: return null
				if (fight?.family == family && active(now)) return null
				if (fight != null || !active(now)) pause()
				setEncounter(quest, Fight(family, now))
			}
		}
		return null
	}

	private fun finish(now: Long): SlayerFamily? {
		val current = fight ?: return null
		val started = quest
		setEncounter(null, null)
		val duration = now - current.spawned
		if (duration !in 0..FIGHT_LIMIT) return null
		killTime += duration
		fights++
		if (started != null && current.spawned >= started) {
			spawnTime += current.spawned - started
			spawns++
		}
		commit(current.family, now, duration, started)
		return current.family
	}

	fun foreign(family: SlayerFamily, now: Long) {
		if (!active(now)) pause()
		commit(family, now, null, quest)
	}

	private fun commit(family: SlayerFamily, now: Long, duration: Long?, started: Long?) {
		val from = previous ?: started
		if (from != null && now > from) {
			elapsed += now - from
			cycles++
		}
		previous = now
		stats = SlayerStats(
			family, (stats?.kills ?: 0) + 1, duration,
			if (fights > 0) killTime / fights else null,
			if (spawns > 0) spawnTime / spawns else null,
			if (elapsed > 0) cycles * 3_600_000.0 / elapsed else null,
		)
	}

	private companion object {
		val healing = Regex("""Your Slayer Kill gave you [\d,]+ HP healing for \d+ seconds?!""")
		const val IDLE_LIMIT = 60_000L
		const val FIGHT_LIMIT = 240_000L
	}
}
