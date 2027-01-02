package com.hydraaddons.dungeon

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import java.util.Locale
import kotlin.math.max

object RunSplitsModule {
	const val ID = "run_splits"
	const val POSITION = "position"
	const val SCALE = "scale"
	const val SHOW_WITHER_DOORS = "show_wither_doors"
	const val SHOW_300 = "show_300"
	const val SHOW_TOTAL = "show_total"
	const val SHOW_LAG_LOST = "show_lag_lost"
	const val PRINT_SPLITS = "print_splits"

	fun build() = GenericModule(
		id = ID,
		name = "Run Splits",
		description = "Live Catacombs clear and boss phase split timer HUD with tick lag tracking.",
		category = Category.DUNGEONS,
		section = DungeonSection.GENERAL.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Position(POSITION, "Edit Splits Position", HudPosition(98, 1944)),
			SettingSpec.Slider(SCALE, "Scale", 0.5, 2.5, 0.05, 1.0, "x"),
			SettingSpec.Toggle(SHOW_WITHER_DOORS, "Show Wither Doors", true),
			SettingSpec.Toggle(SHOW_300, "Show 300 Score", true),
			SettingSpec.Toggle(SHOW_TOTAL, "Show Total Time", true),
			SettingSpec.Toggle(SHOW_LAG_LOST, "Show Lag Lost", true),
			SettingSpec.Toggle(PRINT_SPLITS, "Print Splits on End", false),
		),
	)
}

class RunSplitsTracker {
	private data class Milestone(val name: String, val color: String, val startMs: Long, val startTick: Long, var endMs: Long = -1L, var endTick: Long = -1L)

	private var runStartMs = -1L
	private var runStartTick = -1L
	private var bloodOpenMs = -1L
	private var bloodOpenTick = -1L
	private var watcherClearMs = -1L
	private var watcherClearTick = -1L
	private var portalMs = -1L
	private var portalTick = -1L
	private var score300Ms = -1L
	private var score300Tick = -1L
	private var bossEntryMs = -1L
	private var bossEntryTick = -1L
	private var runEndMs = -1L
	private var runEndTick = -1L
	private val bossPhases = mutableListOf<Milestone>()

	fun reset() {
		runStartMs = -1L
		runStartTick = -1L
		bloodOpenMs = -1L
		bloodOpenTick = -1L
		watcherClearMs = -1L
		watcherClearTick = -1L
		portalMs = -1L
		portalTick = -1L
		score300Ms = -1L
		score300Tick = -1L
		bossEntryMs = -1L
		bossEntryTick = -1L
		runEndMs = -1L
		runEndTick = -1L
		bossPhases.clear()
	}

	val isStarted: Boolean get() = runStartMs >= 0L
	val isEnded: Boolean get() = runEndMs >= 0L

	fun onRunStart(nowMs: Long, serverTick: Long) {
		reset()
		runStartMs = nowMs
		runStartTick = serverTick
	}

	fun onBloodOpen(nowMs: Long, serverTick: Long) {
		if (runStartMs < 0L || bloodOpenMs >= 0L) return
		bloodOpenMs = nowMs
		bloodOpenTick = serverTick
	}

	fun onWatcherClear(nowMs: Long, serverTick: Long) {
		if (runStartMs < 0L || watcherClearMs >= 0L) return
		if (bloodOpenMs < 0L) {
			bloodOpenMs = nowMs
			bloodOpenTick = serverTick
		}
		watcherClearMs = nowMs
		watcherClearTick = serverTick
	}

	fun onPortal(nowMs: Long, serverTick: Long) {
		if (runStartMs < 0L || portalMs >= 0L) return
		portalMs = nowMs
		portalTick = serverTick
	}

	fun onScore300(nowMs: Long, serverTick: Long) {
		if (runStartMs < 0L || score300Ms >= 0L) return
		score300Ms = nowMs
		score300Tick = serverTick
	}

	fun onChat(floor: DungeonFloor, rawMessage: String, nowMs: Long, serverTick: Long) {
		val clean = DungeonRunState.stripFormatting(rawMessage).trim()
		if (clean.contains("Mort: Here, I found this map")) {
			onRunStart(nowMs, serverTick)
			return
		}
		if (clean.startsWith("The BLOOD DOOR has been opened!")) {
			onBloodOpen(nowMs, serverTick)
			return
		}
		if (clean == "[BOSS] The Watcher: You have proven yourself. You may pass.") {
			onWatcherClear(nowMs, serverTick)
			return
		}
		if (AutoRequeueLogic.isRunEndMessage(clean)) {
			finishRun(nowMs, serverTick)
			return
		}
		val phase = matchBossPhase(floor.number, floor.isMaster, clean) ?: return
		if (runStartMs < 0L) onRunStart(nowMs, serverTick)
		if (bossEntryMs < 0L) {
			if (portalMs < 0L) {
				portalMs = nowMs
				portalTick = serverTick
			}
			bossEntryMs = nowMs
			bossEntryTick = serverTick
		}
		if (bossPhases.isNotEmpty() && bossPhases.last().endMs < 0L) {
			bossPhases.last().endMs = nowMs
			bossPhases.last().endTick = serverTick
		}
		if (bossPhases.none { it.name == phase.first }) {
			bossPhases.add(Milestone(phase.first, phase.second, nowMs, serverTick))
		}
	}

	fun finishRun(nowMs: Long, serverTick: Long) {
		if (runStartMs < 0L || runEndMs >= 0L) return
		runEndMs = nowMs
		runEndTick = serverTick
		if (bossPhases.isNotEmpty() && bossPhases.last().endMs < 0L) {
			bossPhases.last().endMs = nowMs
			bossPhases.last().endTick = serverTick
		}
	}

	fun buildLines(
		floor: DungeonFloor,
		nowMs: Long,
		serverTick: Long,
		witherDoors: Int,
		showWitherDoors: Boolean,
		show300: Boolean,
		showTotal: Boolean,
		showLagLost: Boolean,
	): List<String> {
		if (runStartMs < 0L) return emptyList()
		val endMs = if (runEndMs >= 0L) runEndMs else nowMs
		val endTick = if (runEndTick >= 0L) runEndTick else serverTick
		val out = mutableListOf<String>()

		if (showWitherDoors) {
			out.add("§8Wither Doors: §7$witherDoors")
		}
		out.add("§cBlood Open: §f${formatDuration(runStartMs, if (bloodOpenMs >= 0L) bloodOpenMs else endMs)}")
		if (bloodOpenMs >= 0L) {
			val wEnd = if (watcherClearMs >= 0L) watcherClearMs else endMs
			out.add("§4Watcher Clear: §f${formatDuration(bloodOpenMs, wEnd)}")
		}
		if (watcherClearMs >= 0L) {
			val pEnd = if (portalMs >= 0L) portalMs else endMs
			out.add("§dPortal: §f${formatDuration(watcherClearMs, pEnd)}")
		}
		if (show300 && score300Ms >= 0L) {
			out.add("§a300 Score: §f${formatDuration(runStartMs, score300Ms)}")
		}
		if (bossEntryMs >= 0L) {
			out.add("§6Boss Entry: §f${formatDuration(runStartMs, bossEntryMs)}")
		}
		for (phase in bossPhases) {
			val pEnd = if (phase.endMs >= 0L) phase.endMs else endMs
			out.add("${phase.color}${phase.name}: §f${formatDuration(phase.startMs, pEnd)}")
		}
		if (showTotal) {
			out.add("§bTotal: §f${formatDuration(runStartMs, endMs)}")
		}
		if (showLagLost) {
			val realSec = max(0L, endMs - runStartMs) / 1000.0
			val tickSec = max(0L, endTick - runStartTick) / 20.0
			val lost = max(0.0, realSec - tickSec)
			out.add("§7Lag Lost: §c${String.format(Locale.ROOT, "%.2fs", lost)}")
		}
		return out
	}

	private fun matchBossPhase(floorNumber: Int, isMaster: Boolean, clean: String): Pair<String, String>? = when (floorNumber) {
		1 -> when {
			clean.startsWith("[BOSS] Bonzo: Gratz for making it this far") -> "Bonzo" to "§9"
			else -> null
		}
		2 -> when {
			clean.startsWith("[BOSS] Scarf: This is where the journey ends for you") -> "Scarf" to "§b"
			else -> null
		}
		3 -> when {
			clean.startsWith("[BOSS] The Professor: I was burdened with terrible news") -> "Guardians" to "§3"
			clean.startsWith("[BOSS] The Professor: Oh? You found my Guardians' one weakness?") -> "Professor" to "§b"
			else -> null
		}
		4 -> when {
			clean.startsWith("[BOSS] Thorn: Welcome Adventurers!") -> "Thorn" to "§a"
			else -> null
		}
		5 -> when {
			clean.startsWith("[BOSS] Livid: Welcome, you've arrived right on time.") -> "Livid" to "§d"
			else -> null
		}
		6 -> when {
			clean.startsWith("[BOSS] Sadan: So you made it all the way here...") -> "Terracottas" to "§6"
			clean.startsWith("[BOSS] Sadan: ENOUGH!") -> "Giants" to "§e"
			clean.startsWith("[BOSS] Sadan: You did it. I understand now") -> "Sadan" to "§c"
			else -> null
		}
		7 -> when {
			clean.startsWith("[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE!") -> "Maxor" to "§5"
			clean.startsWith("[BOSS] Storm: Pathetic Maxor, just like expected.") -> "Storm" to "§b"
			clean.startsWith("[BOSS] Goldor: Who dares trespass into my domain?") -> "Terminals" to "§6"
			clean.startsWith("The Core entrance is opening!") -> "Goldor" to "§e"
			clean.startsWith("[BOSS] Necron: You went further than any human before, congratulations.") ||
				clean.startsWith("[BOSS] Necron: Finally, I heard so much about you.") -> "Necron" to "§c"
			isMaster && clean.startsWith("[BOSS] Wither King: You... again?") -> "Dragons" to "§4"
			else -> null
		}
		else -> null
	}

	companion object {
		fun formatDuration(startMs: Long, endMs: Long): String {
			val totalMs = max(0L, endMs - startMs)
			val totalSec = totalMs / 1000.0
			if (totalSec < 60.0) {
				return String.format(Locale.ROOT, "%.2fs", totalSec)
			}
			val mins = (totalMs / 60_000L).toInt()
			val secs = (totalMs % 60_000L) / 1000.0
			return String.format(Locale.ROOT, "%dm %05.2fs", mins, secs)
		}
	}
}

object RunSplitsPanel {
	fun buildEditorStub(state: ModuleState): HudPanel {
		val position = state.value(RunSplitsModule.POSITION) as HudPosition
		val lines = JsonArray().apply {
			add("Wither Doors: 4")
			add("Blood Open: 42.10s")
			add("Watcher Clear: 21.50s")
			add("Total: 1m 03.60s")
		}
		val json = JsonObject().apply {
			addProperty("id", RunSplitsModule.ID)
			addProperty("style", "compact")
			addProperty("visible", false)
			addProperty("background", false)
			addProperty("x", position.x)
			addProperty("y", position.y)
			add("lines", lines)
		}
		return HudPanel(false, json.toString())
	}
}
