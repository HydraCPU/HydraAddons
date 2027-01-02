package com.hydraaddons.dungeon.f7

import com.hydraaddons.dungeon.DungeonClass
import com.hydraaddons.dungeon.DungeonRunState
import com.hydraaddons.dungeon.DungeonSection
import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.SettingSpec
import java.util.Locale
import kotlin.math.hypot

object M7RelicsModule {
	const val ID = "m7_relics"
	const val RELIC_BOX = "relic_box"
	const val SPAWN_TIMER = "spawn_timer"
	const val POSITION = "position"
	const val PLACE_TIMER = "place_timer"

	fun build() = GenericModule(
		id = ID,
		name = "M7 Relics",
		description = "M7 P5 relic cauldron box + tracer, spawn countdown timer, and team placement timer.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(RELIC_BOX, "Box & Tracer Cauldron", true),
			SettingSpec.Toggle(SPAWN_TIMER, "Relic Spawn Timer", true),
			SettingSpec.Position(POSITION, "Edit HUD Position", HudPosition(5000, 4700)),
			SettingSpec.Toggle(PLACE_TIMER, "Place Timer in Chat", true),
		),
	)
}

data class RelicPlaceEntry(
	val relic: M7RelicKind,
	val player: String,
	val pickupTimeMs: Long,
	var placeTimeSeconds: Double = 0.0,
	var isPlaced: Boolean = false,
	var isPb: Boolean = false,
)

class M7RelicsTracker {
	private val pickupRegex = Regex("""^(\w{3,16}) picked the Corrupted (\w{3,6}) Relic!$""")
	private val entries = mutableListOf<RelicPlaceEntry>()
	private val bestTimes = mutableMapOf<M7RelicKind, Double>()
	private var p5StartTick = 0L
	private var spawnEndTick = 0L

	fun resetRun() {
		entries.clear()
		p5StartTick = 0L
		spawnEndTick = 0L
	}

	fun onNecronDeath(serverTick: Long, isMasterMode: Boolean) {
		if (!isMasterMode) return
		p5StartTick = serverTick
		spawnEndTick = serverTick + 61L
	}

	fun ensureP5Started(serverTick: Long, isMasterMode: Boolean) {
		if (!isMasterMode || p5StartTick > 0L) return
		p5StartTick = serverTick
	}

	fun remainingSpawnTicks(serverTick: Long): Long = (spawnEndTick - serverTick).coerceAtLeast(0L)

	fun onChat(rawMessage: String, nowMs: Long): Boolean {
		val clean = DungeonRunState.stripFormatting(rawMessage).trim()
		val match = pickupRegex.matchEntire(clean) ?: return false
		val player = match.groupValues[1]
		val relicType = match.groupValues[2]
		val relic = M7RelicKind.fromName("Corrupted $relicType Relic") ?: return false
		if (entries.none { it.relic == relic }) {
			entries.add(RelicPlaceEntry(relic, player, nowMs))
		}
		return true
	}

	fun isAtCauldron(relic: M7RelicKind, x: Double, z: Double): Boolean =
		hypot(x - relic.checkX, z - relic.checkZ) < 1.5

	fun checkPlaced(relicStandPositions: List<Pair<Double, Double>>, serverTick: Long, selfName: String): List<RelicPlaceEntry>? {
		if (entries.isEmpty()) return null
		val pending = entries.filter { !it.isPlaced }
		if (pending.isEmpty()) return null
		for ((sx, sz) in relicStandPositions) {
			for (entry in pending) {
				if (entry.isPlaced || !isAtCauldron(entry.relic, sx, sz)) continue
				val sec = ((serverTick - p5StartTick).coerceAtLeast(0L) / 20.0)
				entry.placeTimeSeconds = kotlin.math.round(sec * 100.0) / 100.0
				entry.isPlaced = true
				if (entry.player.equals(selfName, ignoreCase = true)) {
					val old = bestTimes[entry.relic]
					if (old == null || entry.placeTimeSeconds < old) {
						bestTimes[entry.relic] = entry.placeTimeSeconds
						entry.isPb = true
					}
				}
			}
		}
		if (entries.size == 5 && entries.all { it.isPlaced }) {
			val completed = entries.sortedBy { it.placeTimeSeconds }
			entries.clear()
			return completed
		}
		return null
	}
}

enum class WitherDragonState {
	SPAWNING,
	ALIVE,
	DEAD,
}

enum class WitherDragonKind(
	val spawnX: Double,
	val spawnY: Double,
	val spawnZ: Double,
	val stackX: Double,
	val stackZ: Double,
	val box: F7Box,
	val colorCode: Char,
	val colorRgb: Int,
	val displayName: String,
	val xRange: ClosedRange<Double>,
	val zRange: ClosedRange<Double>,
	val skipKillTicks: Long,
	val chinX: Int,
	val chinZ: Int,
) {
	RED(27.0, 14.0, 59.0, 28.0, 58.0, F7Box.of(14.5, 13.0, 45.5, 39.5, 28.0, 70.5), 'c', 0xFF5555, "Power Dragon", 24.0..30.0, 56.0..62.0, 50L, 32, 59),
	ORANGE(85.0, 14.0, 56.0, 85.0, 56.0, F7Box.of(72.0, 8.0, 47.0, 102.0, 28.0, 77.0), '6', 0xFFAA00, "Flame Dragon", 82.0..88.0, 53.0..59.0, 62L, 80, 56),
	GREEN(27.0, 14.0, 94.0, 27.0, 90.0, F7Box.of(7.0, 8.0, 80.0, 37.0, 28.0, 110.0), 'a', 0x55FF55, "Apex Dragon", 23.0..29.0, 91.0..97.0, 52L, 32, 94),
	BLUE(84.0, 14.0, 94.0, 84.0, 97.0, F7Box.of(71.5, 16.0, 82.5, 96.5, 26.0, 107.5), 'b', 0x55FFFF, "Ice Dragon", 82.0..88.0, 91.0..97.0, 47L, 79, 94),
	PURPLE(56.0, 14.0, 125.0, 56.0, 125.0, F7Box.of(45.5, 13.0, 113.5, 68.5, 23.0, 136.5), '5', 0xAA00AA, "Soul Dragon", 53.0..59.0, 122.0..128.0, 38L, 56, 128);

	val label: String get() = name.lowercase().replaceFirstChar { it.uppercase() }
}

data class WitherDragonRuntime(
	val kind: WitherDragonKind,
	var state: WitherDragonState = WitherDragonState.DEAD,
	var timeToSpawn: Int = 100,
	var timesSpawned: Int = 0,
	var entityId: Int? = null,
	var spawnedTick: Long = 0L,
	var sprayedTicks: Long? = null,
	var arrowsHit: Int = 0,
	var health: Float = 1_000_000_000f,
	var offScoreboardTicks: Int = 0,
	var unloaded: Boolean = false,
)

data class DragonDeathReport(
	val kind: WitherDragonKind,
	val aliveSeconds: Double,
	val arrowsHit: Int,
	val wasPriority: Boolean,
	val sprayedTicks: Long?,
)

object WitherDragonsModule {
	const val ID = "wither_dragons"
	const val DRAGON_TIMER = "dragon_timer"
	const val TIMER_STYLE = "timer_style"
	const val TIMER_SYMBOL = "timer_symbol"
	const val POSITION = "position"
	const val ARROW_STACK = "arrow_stack"
	const val INDICATOR_COLOR = "indicator_color"
	const val INDICATOR_SIZE = "indicator_size"
	const val DRAGON_BOXES = "dragon_boxes"
	const val DRAGON_HEALTH = "dragon_health"
	const val HIGHLIGHT_DRAGONS = "highlight_dragons"
	const val DRAGON_TRACER = "dragon_tracer"
	const val SEND_TIME = "send_time"
	const val SEND_SPRAY = "send_spray"
	const val SEND_ARROWS = "send_arrows"
	const val DRAG_PRIO = "drag_prio"
	const val SOLO_PRIO = "solo_prio"
	const val FIRST_ONLY = "first_only"

	fun build() = GenericModule(
		id = ID,
		name = "Wither Dragons",
		description = "M7 P5 Wither Dragon timers, skip boxes, priority, health, tracer, arrow stack ring, and alerts.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(DRAGON_TIMER, "Dragon Timer", true),
			SettingSpec.Dropdown(TIMER_STYLE, "Timer Style", listOf("Milliseconds", "Seconds", "Ticks"), 0),
			SettingSpec.Toggle(TIMER_SYMBOL, "Timer Symbol", true),
			SettingSpec.Position(POSITION, "Edit HUD Position", HudPosition(5000, 4000)),
			SettingSpec.Toggle(ARROW_STACK, "Arrow Stack Indicator", true),
			SettingSpec.Color(INDICATOR_COLOR, "Indicator Color", 0x00FFFF),
			SettingSpec.Slider(INDICATOR_SIZE, "Indicator Size", 0.5, 4.0, 0.1, 2.0, "x"),
			SettingSpec.Toggle(DRAGON_BOXES, "Dragon Skip Boxes", true),
			SettingSpec.Toggle(DRAGON_HEALTH, "Dragon Health", true),
			SettingSpec.Toggle(HIGHLIGHT_DRAGONS, "Highlight Dragons", true),
			SettingSpec.Toggle(DRAGON_TRACER, "Dragon Tracer", true),
			SettingSpec.Toggle(SEND_TIME, "Send Time Alive", true),
			SettingSpec.Toggle(SEND_SPRAY, "Send Ice Sprayed", true),
			SettingSpec.Toggle(SEND_ARROWS, "Send Arrows Hit", true),
			SettingSpec.Toggle(DRAG_PRIO, "Dragon Priority", true),
			SettingSpec.Dropdown(SOLO_PRIO, "Solo Priority", listOf("Healer", "Tank"), 0),
			SettingSpec.Toggle(FIRST_ONLY, "First Dragon Only", true),
		),
	)
}

class WitherDragonsTracker {
	private val healthRegex = Regex("""\d+(?:\.\d+)?[bBmMkK]""")
	private val states = WitherDragonKind.entries.associateWith { WitherDragonRuntime(it) }
	var priorityDragon: WitherDragonKind? = null
		private set
	var dragonSpawnCount: Int = 0
		private set
	private var serverTick = 0L

	fun info(kind: WitherDragonKind): WitherDragonRuntime = states.getValue(kind)
	fun all(): Collection<WitherDragonRuntime> = states.values

	fun reset() {
		priorityDragon = null
		dragonSpawnCount = 0
		serverTick = 0L
		for (rt in states.values) {
			rt.state = WitherDragonState.DEAD
			rt.timeToSpawn = 100
			rt.timesSpawned = 0
			rt.entityId = null
			rt.spawnedTick = 0L
			rt.sprayedTicks = null
			rt.arrowsHit = 0
			rt.health = 1_000_000_000f
			rt.offScoreboardTicks = 0
			rt.unloaded = false
		}
	}

	fun onFlameSpawnParticle(
		x: Double,
		y: Double,
		z: Double,
		xDist: Float,
		yDist: Float,
		zDist: Float,
		count: Int,
		maxSpeed: Float,
		overrideLimiter: Boolean,
		dragPrio: Boolean,
		soloPriorityTank: Boolean,
		firstDragonOnly: Boolean,
		playerClass: DungeonClass,
	) {
		if (x % 1.0 != 0.0 || z % 1.0 != 0.0) return
		if (count != 20 || y != 19.0) return
		if (maxSpeed != 0f || !overrideLimiter) return
		if (xDist != 2f || yDist != 3f || zDist != 2f) return

		var best: WitherDragonRuntime? = null
		var worse: WitherDragonRuntime? = null
		for (rt in states.values) {
			if (rt.state == WitherDragonState.DEAD) {
				if (x !in rt.kind.xRange || z !in rt.kind.zRange) continue
				rt.state = WitherDragonState.SPAWNING
				rt.timeToSpawn = 100
			} else if (rt.state != WitherDragonState.SPAWNING) {
				continue
			}
			if (best == null || rt.timeToSpawn < best.timeToSpawn) best = rt
			if (worse == null || rt.timeToSpawn > worse.timeToSpawn || (worse === best && rt !== best)) worse = rt
		}
		if (dragPrio) {
			if (firstDragonOnly && dragonSpawnCount >= 2) {
				if (best != null) priorityDragon = best.kind
				return
			}
			val soloClass = if (soloPriorityTank) DungeonClass.TANK else DungeonClass.HEALER
			if (playerClass == soloClass && worse != null) priorityDragon = worse.kind
			else if (best != null) priorityDragon = best.kind
		} else if (best != null) {
			priorityDragon = best.kind
		}
	}

	fun onDragonEntityAdded(entityId: Int, x: Double, z: Double) {
		val spawning = states.values.firstOrNull { it.state == WitherDragonState.SPAWNING && it.kind.box.containsXz(x, z) }
		if (spawning != null) {
			markAlive(spawning, entityId)
			return
		}
		val reloaded = states.values.firstOrNull { it.state == WitherDragonState.ALIVE && it.entityId == entityId }
		if (reloaded != null) {
			reloaded.unloaded = false
			reloaded.offScoreboardTicks = 0
		}
	}

	private fun markAlive(rt: WitherDragonRuntime, entityId: Int) {
		rt.state = WitherDragonState.ALIVE
		dragonSpawnCount++
		rt.timeToSpawn = 100
		rt.timesSpawned++
		rt.entityId = entityId
		rt.spawnedTick = serverTick
		rt.sprayedTicks = null
		rt.arrowsHit = 0
		rt.health = 1_000_000_000f
		rt.offScoreboardTicks = 0
		rt.unloaded = false
	}

	fun onDragonHealthUpdate(entityId: Int, health: Float): DragonDeathReport? {
		val rt = states.values.firstOrNull { it.entityId == entityId } ?: return null
		rt.health = health
		rt.unloaded = false
		rt.offScoreboardTicks = 0
		if (health <= 0f && rt.state != WitherDragonState.DEAD) {
			return markDead(rt, silent = false)
		}
		return null
	}

	fun onDragonUnloaded(entityId: Int) {
		val rt = states.values.firstOrNull { it.entityId == entityId } ?: return
		if (rt.state != WitherDragonState.ALIVE) return
		rt.unloaded = true
		rt.offScoreboardTicks = 0
	}

	fun onChinSlabBroken(x: Int, z: Int) {
		val rt = states.values.firstOrNull { it.kind.chinX == x && it.kind.chinZ == z } ?: return
		markDead(rt, silent = true)
	}

	fun onIceSprayNear(kind: WitherDragonKind) {
		val rt = states[kind] ?: return
		if (rt.state != WitherDragonState.ALIVE || rt.sprayedTicks != null) return
		rt.sprayedTicks = (serverTick - rt.spawnedTick).coerceAtLeast(0L)
	}

	fun onArrowHitSound() {
		val prio = priorityDragon ?: return
		val rt = states[prio] ?: return
		if (rt.state != WitherDragonState.ALIVE) return
		if (serverTick - rt.spawnedTick <= rt.kind.skipKillTicks) {
			rt.arrowsHit++
		}
	}

	fun onServerTick(aliveOnScoreboard: (WitherDragonKind) -> Boolean): List<DragonDeathReport> {
		serverTick++
		val reports = mutableListOf<DragonDeathReport>()
		for (rt in states.values) {
			if (rt.state == WitherDragonState.SPAWNING) {
				rt.timeToSpawn--
				if (rt.timeToSpawn <= -20) markDead(rt, silent = true)
			}
			if (rt.state == WitherDragonState.ALIVE && rt.unloaded) {
				if (aliveOnScoreboard(rt.kind)) {
					rt.offScoreboardTicks = 0
				} else if (rt.offScoreboardTicks < 40) {
					rt.offScoreboardTicks++
				} else {
					markDead(rt, silent = false)?.let(reports::add)
				}
			}
		}
		return reports
	}

	fun isAliveInScoreboardLines(kind: WitherDragonKind, lines: List<String>): Boolean = lines.any { raw ->
		val clean = DungeonRunState.stripFormatting(raw)
		clean.contains(kind.displayName, ignoreCase = true) && healthRegex.find(clean)?.value != "0"
	}

	private fun markDead(rt: WitherDragonRuntime, silent: Boolean): DragonDeathReport? {
		if (rt.state == WitherDragonState.DEAD) return null
		val wasPrio = priorityDragon == rt.kind
		val aliveSec = ((serverTick - rt.spawnedTick).coerceAtLeast(0L)) / 20.0
		val report = if (!silent) {
			DragonDeathReport(rt.kind, aliveSec, rt.arrowsHit, wasPrio, rt.sprayedTicks)
		} else null
		rt.state = WitherDragonState.DEAD
		rt.timeToSpawn = 100
		rt.entityId = null
		rt.unloaded = false
		if (wasPrio) priorityDragon = null
		return report
	}

	fun formatTimer(spawnTicks: Int, style: Int, showSymbol: Boolean): String = when (style) {
		0 -> "${spawnTicks * 50}${if (showSymbol) "ms" else ""}"
		1 -> "${String.format(Locale.US, "%.1f", spawnTicks / 20.0)}${if (showSymbol) "s" else ""}"
		else -> "$spawnTicks${if (showSymbol) "t" else ""}"
	}

	fun formatHealthText(health: Float): String = when {
		health >= 1_000_000_000f -> {
			val b = health / 1_000_000_000f
			if (b > 1f) "${String.format(Locale.US, "%.1f", b)}b" else "${b.toInt()}b"
		}
		health >= 1_000_000f -> "${(health / 1_000_000f).toInt()}m"
		health >= 1_000f -> "${(health / 1_000f).toInt()}k"
		else -> "${health.toInt().coerceAtLeast(0)}"
	}

	fun healthColorRgb(health: Float): Int = when {
		health >= 750_000_000f -> 0x55FF55
		health >= 500_000_000f -> 0xFFFF55
		health >= 250_000_000f -> 0xFFAA00
		else -> 0xFF5555
	}

	fun calculateArrowLead(
		eyeX: Double,
		eyeY: Double,
		eyeZ: Double,
		targetX: Double,
		targetY: Double,
		targetZ: Double,
	): Triple<Double, Double, Double>? {
		val dx = targetX - eyeX
		val dy = targetY - eyeY
		val dz = targetZ - eyeZ
		val distSq = dx * dx + dy * dy + dz * dz
		var arrowDist = 0.0
		var speed = 3.0
		var yVel = 0.0
		var drop = 0.0
		repeat(160) {
			arrowDist += speed
			speed *= 0.99
			drop += yVel
			yVel -= 0.05
			yVel *= 0.99
			if (arrowDist * arrowDist >= distSq) {
				return Triple(targetX, targetY - drop, targetZ)
			}
		}
		return null
	}
}
