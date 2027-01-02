package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec

data class TerracottaPos(val x: Int, val y: Int, val z: Int)

data class TerracottaPotRecord(
	val pos: TerracottaPos,
	val spawnTick: Long,
	val expireTick: Long,
)

data class ActiveTerracottaTimer(
	val pos: TerracottaPos,
	val remainingTicks: Long,
	val seconds: Double,
	val colorRgb: Int,
)

object TerracottaTimerModule {
	const val ID = "terracotta_timer"
	const val SCALE = "scale"

	fun build() = GenericModule(
		id = ID,
		name = "Terracotta Timer",
		description = "Shows 3D respawn timers on F6/M6 Terracotta flower pots.",
		category = Category.DUNGEONS,
		section = DungeonSection.F6.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Slider(SCALE, "Text Scale", 0.5, 2.0, 0.05, 1.2, "x"),
		),
	)
}

class TerracottaTimerTracker {
	private data class SpawnEntry(val spawnTick: Long, val expireTick: Long)

	private val spawns = linkedMapOf<TerracottaPos, SpawnEntry>()
	private var serverTick = 0L
	private var clearAtTick = -1L

	fun currentServerTick(): Long = serverTick

	fun reset() {
		spawns.clear()
		serverTick = 0L
		clearAtTick = -1L
	}

	fun onServerTick() {
		serverTick++
		if (clearAtTick >= 0L && serverTick >= clearAtTick) {
			spawns.clear()
			clearAtTick = -1L
			return
		}
		val it = spawns.entries.iterator()
		while (it.hasNext()) {
			if (it.next().value.expireTick <= serverTick) it.remove()
		}
	}

	fun onBlockChange(pos: TerracottaPos, isFlowerPot: Boolean, isMasterMode: Boolean) {
		if (!isFlowerPot || pos in spawns) return
		val duration = if (isMasterMode) 240L else 300L
		spawns[pos] = SpawnEntry(serverTick, serverTick + duration)
	}

	fun earliestExpireTickSince(minSpawnTick: Long): Long? {
		var earliest = Long.MAX_VALUE
		for (entry in spawns.values) {
			if (entry.spawnTick >= minSpawnTick && entry.expireTick > serverTick && entry.expireTick < earliest) {
				earliest = entry.expireTick
			}
		}
		return if (earliest == Long.MAX_VALUE) null else earliest
	}

	fun potsSince(minSpawnTick: Long): List<TerracottaPotRecord> {
		if (spawns.isEmpty()) return emptyList()
		val out = ArrayList<TerracottaPotRecord>(spawns.size)
		for ((pos, entry) in spawns) {
			if (entry.spawnTick >= minSpawnTick && entry.expireTick > serverTick) {
				out.add(TerracottaPotRecord(pos, entry.spawnTick, entry.expireTick))
			}
		}
		return out
	}

	fun onChat(rawMessage: String) {
		val clean = DungeonRunState.stripFormatting(rawMessage).trim()
		if (clean == "[BOSS] Sadan: ENOUGH!") {
			clearAtTick = serverTick + 10L
		}
	}

	fun activeTimers(): List<ActiveTerracottaTimer> {
		if (spawns.isEmpty()) return emptyList()
		val out = ArrayList<ActiveTerracottaTimer>(spawns.size)
		for ((pos, entry) in spawns) {
			val remaining = entry.expireTick - serverTick
			if (remaining <= 0L) continue
			val seconds = remaining / 20.0
			val rgb = when {
				seconds <= 2.0 -> 0xFF5555
				seconds <= 5.0 -> 0xFFFF55
				else -> 0x55FF55
			}
			out.add(ActiveTerracottaTimer(pos, remaining, seconds, rgb))
		}
		return out
	}
}
