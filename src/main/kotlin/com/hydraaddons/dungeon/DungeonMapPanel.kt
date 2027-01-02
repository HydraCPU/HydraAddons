package com.hydraaddons.dungeon

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.ModuleState
import java.util.Locale
import kotlin.math.roundToInt

object DungeonScreenPolicy {
	fun allows(hasScreen: Boolean, isInventory: Boolean, isChat: Boolean): Boolean =
		!hasScreen || isInventory || isChat
}

class DungeonRoomSecretsTracker {
	private val counts = mutableMapOf<Pair<Int, Int>, Pair<Int, Int>>()

	fun clear() {
		counts.clear()
	}

	fun record(cells: Map<Pair<Int, Int>, RoomCell>, currentCell: Int, gridCols: Int, found: Int, total: Int) {
		if (currentCell < 0 || gridCols <= 0 || total <= 0) return
		val pos = (currentCell % gridCols) to (currentCell / gridCols)
		val cell = cells[pos] ?: return
		if (cell.secretsTotal > 0 && total != cell.secretsTotal) return
		val anchor = canonicalAnchors(cells)[cell.groupId] ?: pos
		counts[anchor] = found.coerceIn(0, total) to total
	}

	fun apply(cells: Map<Pair<Int, Int>, RoomCell>): Map<Pair<Int, Int>, RoomCell> {
		val anchors = canonicalAnchors(cells)
		return cells.mapValues { (pos, cell) ->
			val anchor = if (cell.groupId > 0) anchors[cell.groupId] ?: pos else pos
			val cached = counts[anchor]?.takeIf { cell.secretsTotal <= 0 || it.second == cell.secretsTotal }
			when {
				cell.checkmark == Checkmark.GREEN && cell.secretsTotal > 0 -> cell.copy(secretsFound = cell.secretsTotal)
				cached != null -> cell.copy(secretsFound = cached.first, secretsTotal = if (cell.secretsTotal > 0) cell.secretsTotal else cached.second)
				cell.secretsTotal > 0 && cell.secretsFound < 0 -> cell.copy(secretsFound = 0)
				else -> cell
			}
		}
	}

	private fun canonicalAnchors(cells: Map<Pair<Int, Int>, RoomCell>): Map<Int, Pair<Int, Int>> {
		val out = mutableMapOf<Int, Pair<Int, Int>>()
		for ((pos, cell) in cells) {
			val gid = cell.groupId
			if (gid <= 0) continue
			val prev = out[gid]
			if (prev == null || pos.second < prev.second || (pos.second == prev.second && pos.first < prev.first)) {
				out[gid] = pos
			}
		}
		return out
	}
}

object DungeonMapPanel {
	fun sumUniqueSecrets(cells: Map<Pair<Int, Int>, RoomCell>): Int {
		val seenGroups = mutableSetOf<Int>()
		var total = 0
		for (cell in cells.values) {
			if (cell.secretsTotal <= 0) continue
			if (cell.groupId > 0) {
				if (seenGroups.add(cell.groupId)) total += cell.secretsTotal
			} else {
				total += cell.secretsTotal
			}
		}
		return total
	}

	fun build(
		state: ModuleState,
		liveSnapshot: DungeonSnapshot?,
		inDungeon: Boolean,
		screenAllowed: Boolean = true,
		autoPaul: Boolean = false,
	): HudPanel {
		val cheat = state.bool(DungeonMapModule.CHEAT)
		val preview = state.bool(DungeonMapModule.PREVIEW)
		val hideInBoss = state.bool(DungeonMapModule.HIDE_IN_BOSS)
		val rawSnapshot = when {
			inDungeon && liveSnapshot != null -> liveSnapshot
			else -> DungeonDemoLayout.build(cheat)
		}
		val scannedSecrets = sumUniqueSecrets(rawSnapshot.cells)
		val effectiveTotal = if (rawSnapshot.stats.secretsTotalEstimate > 0) rawSnapshot.stats.secretsTotalEstimate else scannedSecrets
		val snapshot = if (effectiveTotal != rawSnapshot.stats.secretsTotalEstimate) {
			rawSnapshot.copy(stats = rawSnapshot.stats.copy(secretsTotalEstimate = effectiveTotal))
		} else {
			rawSnapshot
		}
		val visible = state.enabled && screenAllowed && (preview || (inDungeon && liveSnapshot != null && !(hideInBoss && liveSnapshot.stats.inBoss)))
		val position = state.value(DungeonMapModule.POSITION) as HudPosition
		val score = DungeonScoreCalculator.calculate(
			snapshot.stats,
			paulEzpz = autoPaul || state.bool(DungeonMapModule.PAUL_EZPZ),
		)

		val json = JsonObject().apply {
			addProperty("id", DungeonMapModule.ID)
			addProperty("style", "dungeon_map")
			addProperty("visible", visible)
			addProperty("background", state.bool(DungeonMapModule.BACKGROUND))
			addProperty("x", position.x)
			addProperty("y", position.y)
			addProperty("design", state.int(DungeonMapModule.STYLE))
			addProperty("scale", state.number(DungeonMapModule.MAP_SCALE))
			addProperty("bgOpacity", state.number(DungeonMapModule.BG_OPACITY).roundToInt())
			addProperty("accentColor", state.int(DungeonMapModule.BORDER_COLOR))
			addProperty("cheat", cheat)
			addProperty("darkenUnopened", state.number(DungeonMapModule.DARKEN_UNOPENED).roundToInt())
			addProperty("showScore", state.bool(DungeonMapModule.SHOW_SCORE))
			addProperty("checkmarks", state.int(DungeonMapModule.CHECKMARKS))
			addProperty("roomNames", state.int(DungeonMapModule.ROOM_NAMES))
			addProperty("roomSecrets", state.bool(DungeonMapModule.ROOM_SECRETS))
			addProperty("playerNames", state.int(DungeonMapModule.PLAYER_NAMES))
			addProperty("currentRoom", state.bool(DungeonMapModule.CURRENT_ROOM))
			addProperty("witherGlow", state.bool(DungeonMapModule.WITHER_GLOW))
			addProperty("gridCols", snapshot.gridCols)
			addProperty("gridRows", snapshot.gridRows)
			addProperty("floor", snapshot.stats.floor.label)
			addProperty("clearedPercent", snapshot.stats.clearedPercent)
			addProperty("timeText", formatTime(snapshot.stats.timeSeconds))
			addProperty("score", score.total)
			addProperty("grade", score.grade)
			addProperty("secretsFound", snapshot.stats.secretsFound)
			addProperty("secretsMissing", score.secretsMissing)
			addProperty("secretsTotal", snapshot.stats.secretsTotalEstimate)
			addProperty("secretsNeeded", score.secretsNeeded)
			addProperty("unknownRooms", snapshot.stats.unknownRooms)
			addProperty("crypts", snapshot.stats.crypts)
			addProperty("deaths", snapshot.stats.deaths)
			addProperty("mimic", snapshot.stats.mimicKilled)
			addProperty("prince", snapshot.stats.princeKilled)
			addProperty("currentCell", snapshot.currentCell)

			add("cells", JsonArray().apply {
				for (cell in snapshot.cells.values.sortedWith(compareBy({ it.row }, { it.col }))) {
					add(JsonObject().apply {
						addProperty("c", cell.col)
						addProperty("r", cell.row)
						addProperty("t", cell.type.code)
						addProperty("k", cell.checkmark.code)
						addProperty("e", cell.explored)
						addProperty("g", cell.groupId)
						if (cell.name.isNotEmpty()) addProperty("n", cell.name)
						if (cell.secretsFound >= 0) addProperty("sf", cell.secretsFound)
						if (cell.secretsTotal >= 0) addProperty("st", cell.secretsTotal)
						if (cell.hasMimic) addProperty("m", true)
					})
				}
			})

			add("doors", JsonArray().apply {
				for (door in snapshot.doors) {
					add(JsonObject().apply {
						addProperty("c", door.col)
						addProperty("r", door.row)
						addProperty("h", door.horizontal)
						addProperty("t", door.type.code)
						addProperty("o", door.opened)
					})
				}
			})

			add("players", JsonArray().apply {
				for (p in snapshot.players.sortedBy { it.self }) {
					add(JsonObject().apply {
						addProperty("n", p.name)
						addProperty("cl", p.dungeonClass.code)
						addProperty("x", (p.x * 100f).roundToInt() / 100.0)
						addProperty("z", (p.z * 100f).roundToInt() / 100.0)
						addProperty("yaw", (p.yaw * 10f).roundToInt() / 10.0)
						addProperty("s", p.self)
						if (p.dead) addProperty("d", true)
						if (!p.self) addProperty("h", p.headHex.takeIf { it.length == 384 } ?: PlayerHeadPixels.fallback)
					})
				}
			})
		}

		return HudPanel(visible, json.toString())
	}

	private fun formatTime(seconds: Int): String {
		val safe = seconds.coerceAtLeast(0)
		val m = safe / 60
		val s = safe % 60
		return String.format(Locale.ROOT, "%02d:%02d", m, s)
	}
}
