package com.hydraaddons.dungeon.f7

import com.hydraaddons.dungeon.DungeonClass
import com.hydraaddons.dungeon.DungeonRunState
import com.hydraaddons.dungeon.DungeonSection
import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.SettingSpec
import java.util.Locale

object F7TickTimersModule {
	const val ID = "f7_tick_timers"
	const val POSITION = "position"
	const val SCALE = "scale"
	const val PREFIX = "prefix"
	const val SUFFIX = "suffix"
	const val FORMAT = "format"
	const val MAXOR = "maxor"
	const val GOLDOR = "goldor"
	const val PAD = "pad"
	const val PY = "py"

	fun build() = GenericModule(
		id = ID,
		name = "Tick Timers",
		description = "Server-tick timers for Maxor start, Storm pad/PY, and Goldor death ticks.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Position(POSITION, "Edit HUD Position", HudPosition(5000, 4200)),
			SettingSpec.Slider(SCALE, "Scale", 0.5, 3.0, 0.1, 1.4, "x"),
			SettingSpec.Toggle(PREFIX, "Prefix", true),
			SettingSpec.Toggle(SUFFIX, "Suffix", true),
			SettingSpec.Dropdown(FORMAT, "Format", listOf("Seconds", "Ticks"), 0),
			SettingSpec.Toggle(MAXOR, "Maxor Start", true),
			SettingSpec.Toggle(GOLDOR, "Goldor Death Ticks", true),
			SettingSpec.Toggle(PAD, "Storm Pad Timer", true),
			SettingSpec.Toggle(PY, "Storm PY Timer", true),
		),
	)
}

class F7TickTimersTracker {
	var startTicks: Int = -1
		private set
	var goldorTicks: Int = -1
		private set
	var padTicks: Int = -1
		private set
	var pyTicks: Int = -1
		private set
	private var stormActive = false
	private var pyTriggered = false

	fun reset() {
		startTicks = -1
		goldorTicks = -1
		padTicks = -1
		pyTicks = -1
		stormActive = false
		pyTriggered = false
	}

	fun onChat(rawMessage: String, maxor: Boolean, pad: Boolean, py: Boolean, goldor: Boolean) {
		val clean = DungeonRunState.stripFormatting(rawMessage).trim()
		when (clean) {
			"[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE!" -> if (maxor) startTicks = 83
			"[BOSS] Storm: ENERGY HEED MY CALL!", "[BOSS] Storm: THUNDER LET ME BE YOUR CATALYST!" -> {
				if (py && !pyTriggered) {
					pyTriggered = true
					pyTicks = 62
				}
			}
			"[BOSS] Storm: I should have known that I stood no chance." -> {
				if (pyTriggered) {
					pyTriggered = false
					pyTicks = -1
				}
				if (stormActive) {
					stormActive = false
					padTicks = -1
				}
			}
			"[BOSS] Goldor: Who dares trespass into my domain?" -> if (goldor) goldorTicks = 60
			"The Core entrance is opening!" -> goldorTicks = -1
			"[BOSS] Storm: Pathetic Maxor, just like expected." -> {
				if (pad) {
					padTicks = 20
					stormActive = true
				}
			}
		}
	}

	fun onServerTick(pyEnabled: Boolean) {
		if (startTicks != -1) startTicks--
		if (stormActive && padTicks != -1) {
			padTicks--
			if (padTicks <= 0) padTicks = 20
		}
		if (pyEnabled && pyTicks >= 0) pyTicks--
		if (goldorTicks >= 0) {
			goldorTicks--
			if (goldorTicks == 0) goldorTicks = 60
		}
	}

	fun formatActive(showPrefix: Boolean, showSuffix: Boolean, inTicks: Boolean): String? = when {
		startTicks >= 0 -> formatTimer(startTicks, 83, "§aStart:", showPrefix, showSuffix, inTicks)
		goldorTicks >= 0 -> formatTimer(goldorTicks, 60, "§7Goldor:", showPrefix, showSuffix, inTicks)
		pyTicks >= 0 -> formatTimer(pyTicks, 75, "§5PY:", showPrefix, showSuffix, inTicks)
		padTicks >= 0 -> formatTimer(padTicks, 20, "§bPad:", showPrefix, showSuffix, inTicks)
		else -> null
	}

	private fun formatTimer(time: Int, max: Int, prefixText: String, showPrefix: Boolean, showSuffix: Boolean, inTicks: Boolean): String {
		val color = F7PhaseLogic.colorCodeByPercent(time, max)
		val value = if (inTicks) time.toString() else String.format(Locale.US, "%.2f", time / 20.0)
		val prefix = if (showPrefix) "$prefixText " else ""
		val suffix = if (showSuffix) if (inTicks) "t" else "s" else ""
		return "$prefix$color$value$suffix"
	}
}

object F7TitlesModule {
	const val ID = "f7_titles"
	const val CRYSTAL_TITLES = "crystal_titles"
	const val WITHER_TITLES = "wither_titles"
	const val LIGHTNING_TIMER = "lightning_timer"
	const val TERMINAL_TITLES = "terminal_titles"
	const val TERMINAL_DURATION = "terminal_duration"
	const val TERMINAL_PHASE_DONE = "terminal_phase_done"
	const val TERMINAL_GATE_TITLES = "terminal_gate_titles"

	fun build() = GenericModule(
		id = ID,
		name = "F7 Titles",
		description = "Custom Crystal, Wither, Storm Lightning, and P3 Terminal titles for F7/M7.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(CRYSTAL_TITLES, "Crystal Titles", true),
			SettingSpec.Toggle(WITHER_TITLES, "Wither Titles", true),
			SettingSpec.Toggle(LIGHTNING_TIMER, "Lightning Timer", true),
			SettingSpec.Toggle(TERMINAL_TITLES, "Terminal Titles", true),
			SettingSpec.Slider(TERMINAL_DURATION, "Terminal Duration", 0.5, 6.0, 0.5, 2.5, "s"),
			SettingSpec.Toggle(TERMINAL_PHASE_DONE, "Phase Done Title", true),
			SettingSpec.Toggle(TERMINAL_GATE_TITLES, "Gate Titles", true),
		),
	)
}

object F7TitlesLogic {
	private val CRYSTAL_REGEX = Regex("""^(\d)/(\d) Energy Crystals are now active!$""")
	private val ENRAGED_REGEX = Regex("""^⚠ (\w+) is enraged! ⚠$""")
	private val TERMINAL_REGEX = Regex("""(.+) (?:activated|completed) a (terminal|device|lever)! \((\d)/(\d)\)""")

	fun isChargingLaserSubtitle(cleanSubtitle: String): Boolean =
		cleanSubtitle.trim() == "The Energy Laser is charging up!"

	fun formatCrystalSubtitle(cleanSubtitle: String): String? {
		val match = CRYSTAL_REGEX.matchEntire(cleanSubtitle.trim()) ?: return null
		val min = match.groupValues[1].toIntOrNull() ?: return null
		val max = match.groupValues[2].toIntOrNull() ?: return null
		val minColor = if (min == max) "§b" else "§c"
		return "§3Crystal§r($minColor$min§r/§r§b$max§r)"
	}

	fun formatEnragedSubtitle(cleanSubtitle: String): String? {
		val match = ENRAGED_REGEX.matchEntire(cleanSubtitle.trim()) ?: return null
		val boss = match.groupValues[1]
		val color = when (boss) {
			"Storm" -> "§b"
			"Maxor" -> "§5"
			else -> ""
		}
		return "$color${cleanSubtitle.trim()}"
	}

	fun extractTerminalPlayerName(cleanSubtitle: String): String? =
		TERMINAL_REGEX.find(cleanSubtitle.trim())?.groupValues?.get(1)

	fun formatTerminalSubtitle(
		subtitle: String,
		playerClass: DungeonClass,
		phaseDone: Boolean,
		gateTitles: Boolean,
	): String? {
		val clean = DungeonRunState.stripFormatting(subtitle).trim()
		if (gateTitles) {
			when (clean) {
				"The gate has been destroyed!" -> return "§cGate Destroyed!"
				"The gate will open in 5 seconds!" -> return "§c§lGATE!"
			}
		}
		val match = TERMINAL_REGEX.find(clean) ?: return null
		val name = match.groupValues[1]
		val type = match.groupValues[2]
		val min = match.groupValues[3].toIntOrNull() ?: return null
		val max = match.groupValues[4].toIntOrNull() ?: return null
		if (phaseDone && min == max) return "§a§lPhase Done!"
		val formattedType = when (type) {
			"terminal" -> "§5Terminal"
			"device" -> "§bDevice"
			"lever" -> "§cLever"
			else -> ""
		}
		val classCode = F7PhaseLogic.classColorCode(playerClass)
		val progressColor = F7PhaseLogic.colorCodeByPercent(min, max)
		return "$classCode$name§r $formattedType §f($progressColor$min§8/§a$max§f)"
	}

	fun matchWitherChatTitle(cleanMessage: String): String? = when (cleanMessage.trim()) {
		"[BOSS] Maxor: YOU TRICKED ME!", "[BOSS] Maxor: THAT BEAM! IT HURTS! IT HURTS!!" -> "§dMaxor Stunned!"
		"[BOSS] Storm: Oof", "[BOSS] Storm: Ouch, that hurt!" -> "§bStorm Crushed!"
		"[BOSS] Storm: I should have known that I stood no chance." -> "§bStorm Dead!"
		else -> null
	}
}

class F7TitlesTracker {
	var lightningEndTick: Long = 0L
		private set
	var maxorDead = false
	var goldorDead = false
	var necronDead = false
	var goldorStart = false
	var necronStart = false

	fun reset() {
		lightningEndTick = 0L
		maxorDead = false
		goldorDead = false
		necronDead = false
		goldorStart = false
		necronStart = false
	}

	fun onTitlePacket(cleanTitle: String, currentServerTick: Long, lightningEnabled: Boolean): Boolean {
		if (!lightningEnabled) return false
		val number = cleanTitle.trim().toIntOrNull() ?: return false
		if (lightningEndTick == 0L && (number == 4 || number == 6)) {
			lightningEndTick = currentServerTick + (number * 1.35 * 20.0).toLong()
		}
		return true
	}

	fun onServerTick(currentServerTick: Long): Boolean {
		if (lightningEndTick <= 0L || currentServerTick < lightningEndTick) return false
		lightningEndTick = 0L
		return true
	}
}

object WitherEspModule {
	const val ID = "wither_esp"
	const val MAXOR_COLOR = "maxor_color"
	const val STORM_COLOR = "storm_color"
	const val GOLDOR_COLOR = "goldor_color"
	const val NECRON_COLOR = "necron_color"

	fun build() = GenericModule(
		id = ID,
		name = "Wither ESP",
		description = "Highlights Maxor, Storm, Goldor, and Necron in F7/M7.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Color(MAXOR_COLOR, "Maxor Color", 0x5804A4),
			SettingSpec.Color(STORM_COLOR, "Storm Color", 0x00D0FF),
			SettingSpec.Color(GOLDOR_COLOR, "Goldor Color", 0xFFFFFF),
			SettingSpec.Color(NECRON_COLOR, "Necron Color", 0xFF0000),
		),
	)
}

object MaxorsCrystalsModule {
	const val ID = "maxors_crystals"
	const val SPAWN_TIMER = "spawn_timer"
	const val PLACE_TIMER = "place_timer"
	const val PLACE_ALERT = "place_alert"

	fun build() = GenericModule(
		id = ID,
		name = "Maxor's Crystals",
		description = "Crystal spawn timer, placement timer, and hotbar alert in F7 P1.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Toggle(SPAWN_TIMER, "Spawn Timer", true),
			SettingSpec.Toggle(PLACE_TIMER, "Place Timer", true),
			SettingSpec.Toggle(PLACE_ALERT, "Place Alert", true),
		),
	)
}

data class CrystalPlaceResult(val seconds: Double, val isPb: Boolean, val previousPb: Double?)

class MaxorsCrystalsTracker {
	private val pickupRegex = Regex("""^(\w+) picked up an Energy Crystal!""")
	private val spawnRegex = Regex("""^\[BOSS] Maxor: THAT BEAM! IT HURTS! IT HURTS!!$|^\[BOSS] Maxor: YOU TRICKED ME!$""")

	private var pickupTimeMs: Long? = null
	private var bestPlaceSec: Double? = null
	var spawnTimerTicks: Int = -1
		private set

	fun resetRun() {
		pickupTimeMs = null
		spawnTimerTicks = -1
	}

	fun onChat(rawMessage: String, selfName: String, nowMs: Long, spawnTimerEnabled: Boolean, placeTimerEnabled: Boolean) {
		val clean = DungeonRunState.stripFormatting(rawMessage).trim()
		if (placeTimerEnabled) {
			val match = pickupRegex.find(clean)
			if (match != null && match.groupValues[1].equals(selfName, ignoreCase = true)) {
				pickupTimeMs = nowMs
			}
		}
		if (spawnTimerEnabled && spawnRegex.matches(clean)) {
			spawnTimerTicks = 34
		}
	}

	fun onCrystalPlaced(nowMs: Long): CrystalPlaceResult? {
		val start = pickupTimeMs ?: return null
		pickupTimeMs = null
		val seconds = ((nowMs - start).coerceAtLeast(0L)) / 1000.0
		val old = bestPlaceSec
		val isPb = old == null || seconds < old
		if (isPb) bestPlaceSec = seconds
		return CrystalPlaceResult(seconds, isPb, old)
	}

	fun onServerTick() {
		if (spawnTimerTicks < 0) return
		spawnTimerTicks--
	}

	fun hasPickupPending(): Boolean = pickupTimeMs != null
}

object IHateDioriteModule {
	const val ID = "i_hate_diorite"

	fun build() = GenericModule(
		id = ID,
		name = "I Hate Diorite",
		description = "Replaces the P2 diorite pillars with colored stained glass client-side.",
		category = Category.DUNGEONS,
		section = DungeonSection.F7.name,
		defaultEnabled = false,
		settings = emptyList(),
	)
}
