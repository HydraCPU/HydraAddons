package com.hydraaddons.dungeon

import kotlin.math.roundToInt

class DungeonRunState {
	companion object {
		private val formatting = Regex("§.")
		private val clearedRegex = Regex("""Cleared:\s*(\d+)%""")
		private val timeMinSecRegex = Regex("""Time Elapsed:\s*(?:(\d+)h\s*)?(?:(\d+)m\s*)?(\d+)s""")
		private val secretsCountRegex = Regex("""Secrets Found:\s*(\d+)(?![\d.%])""")
		private val secretsPctRegex = Regex("""Secrets Found:\s*([\d.]+)%""")
		private val cryptsRegex = Regex("""Crypts:\s*(\d+)""")
		private val deathsRegex = Regex("""Deaths:\s*\((\d+)\)""")
		private val completedRoomsRegex = Regex("""Completed Rooms:\s*(\d+)""")
		private val puzzleCountRegex = Regex("""Puzzles:\s*\((\d+)\)""")
		private val teamMemberRegex = Regex("""(?:\[\d+]\s*)?(?:\[[^\]]+]\s*)?([A-Za-z0-9_]{2,16})\s+(?:[^(\s]+\s+)*\((Archer|Berserk|Mage|Tank|Healer|DEAD)\b""", RegexOption.IGNORE_CASE)
		private val actionBarSecretsRegex = Regex("""(\d+)/(\d+)\s+Secrets""")

		fun stripFormatting(text: String): String = formatting.replace(text, "").trim()

		fun isBossEntryMessage(floorNumber: Int, cleanText: String): Boolean = when (floorNumber) {
			1 -> cleanText.startsWith("[BOSS] Bonzo: Gratz for making it this far")
			2 -> cleanText.startsWith("[BOSS] Scarf: This is where the journey ends for you")
			3 -> cleanText.startsWith("[BOSS] The Professor: I was burdened with terrible news")
			4 -> cleanText.startsWith("[BOSS] Thorn: Welcome Adventurers!")
			5 -> cleanText.startsWith("[BOSS] Livid: Welcome, you've arrived right on time.")
			6 -> cleanText.startsWith("[BOSS] Sadan: So you made it all the way here...")
			7 -> cleanText.startsWith("[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE!")
			else -> false
		}
	}

	var inDungeon: Boolean = false
		private set
	var stats: DungeonStats = DungeonStats()
		private set
	val playerClasses: MutableMap<String, DungeonClass> = mutableMapOf()
	val deadPlayers: MutableSet<String> = mutableSetOf()
	val teamOrder: MutableList<String> = mutableListOf()
	var lastActionBarSecretsFound: Int = -1
		private set
	var lastActionBarSecretsTotal: Int = -1
		private set
	var witherKeys: Int = 0
		private set
	var hasBloodKey: Boolean = false
		private set

	fun reset() {
		inDungeon = false
		stats = DungeonStats()
		playerClasses.clear()
		deadPlayers.clear()
		teamOrder.clear()
		lastActionBarSecretsFound = -1
		lastActionBarSecretsTotal = -1
		witherKeys = 0
		hasBloodKey = false
	}

	fun resetRunOnly() {
		stats = DungeonStats(floor = stats.floor)
		deadPlayers.clear()
		lastActionBarSecretsFound = -1
		lastActionBarSecretsTotal = -1
		witherKeys = 0
		hasBloodKey = false
	}

	fun updateScoreboard(rawLines: List<String>) {
		var detectedFloor: DungeonFloor? = null
		var cleared = stats.clearedPercent
		var elapsed = stats.timeSeconds
		for (raw in rawLines) {
			val line = stripFormatting(raw)
			if (line.isEmpty()) continue
			DungeonFloor.parse(line)?.let { detectedFloor = it }
			clearedRegex.find(line)?.let { cleared = it.groupValues[1].toIntOrNull() ?: cleared }
			timeMinSecRegex.find(line)?.let { m ->
				val h = m.groupValues[1].toIntOrNull() ?: 0
				val min = m.groupValues[2].toIntOrNull() ?: 0
				val sec = m.groupValues[3].toIntOrNull() ?: 0
				elapsed = h * 3600 + min * 60 + sec
			}
		}
		if (detectedFloor == null) {
			inDungeon = false
			return
		}
		inDungeon = true
		stats = stats.copy(
			floor = detectedFloor,
			clearedPercent = cleared.coerceIn(0, 100),
			timeSeconds = elapsed.coerceAtLeast(0),
		)
	}

	fun updateTabList(rawLines: List<String>) {
		var secretsFound = stats.secretsFound
		var secretsPercent = stats.secretsPercent
		var crypts = stats.crypts
		var deaths = stats.deaths
		var completedRooms = stats.completedRooms
		var totalPuzzles = stats.totalPuzzles
		var completedPuzzles = 0
		var failedPuzzles = 0
		var sawPuzzleLine = false
		val newDead = mutableSetOf<String>()
		val newOrder = mutableListOf<String>()

		for (raw in rawLines) {
			val line = stripFormatting(raw)
			if (line.isEmpty()) continue
			secretsCountRegex.find(line)?.let { secretsFound = it.groupValues[1].toIntOrNull() ?: secretsFound }
			secretsPctRegex.find(line)?.let { secretsPercent = it.groupValues[1].toDoubleOrNull() ?: secretsPercent }
			cryptsRegex.find(line)?.let { crypts = it.groupValues[1].toIntOrNull() ?: crypts }
			deathsRegex.find(line)?.let { deaths = it.groupValues[1].toIntOrNull() ?: deaths }
			completedRoomsRegex.find(line)?.let { completedRooms = it.groupValues[1].toIntOrNull() ?: completedRooms }
			puzzleCountRegex.find(line)?.let { totalPuzzles = it.groupValues[1].toIntOrNull() ?: totalPuzzles }

			if (line.contains("[✔]")) {
				completedPuzzles++
				sawPuzzleLine = true
			} else if (line.contains("[✖]")) {
				failedPuzzles++
				sawPuzzleLine = true
			} else if (line.contains("[✦]")) {
				sawPuzzleLine = true
			}

			teamMemberRegex.find(line)?.let { m ->
				val player = m.groupValues[1]
				val role = m.groupValues[2]
				if (player !in newOrder) newOrder.add(player)
				if (role.equals("DEAD", ignoreCase = true)) {
					newDead.add(player)
				} else {
					playerClasses[player] = DungeonClass.parse(role)
				}
			}
		}

		val estimatedTotal = if (secretsFound > 0 && secretsPercent > 0.1) {
			(secretsFound * 100.0 / secretsPercent).roundToInt()
		} else {
			stats.secretsTotalEstimate
		}

		if (newOrder.isNotEmpty()) {
			deadPlayers.clear()
			deadPlayers.addAll(newDead)
			teamOrder.clear()
			teamOrder.addAll(newOrder)
		}
		stats = stats.copy(
			secretsFound = secretsFound,
			secretsPercent = secretsPercent,
			secretsTotalEstimate = estimatedTotal,
			crypts = crypts,
			deaths = deaths,
			completedRooms = completedRooms,
			totalPuzzles = totalPuzzles,
			completedPuzzles = if (sawPuzzleLine) completedPuzzles else stats.completedPuzzles,
			failedPuzzles = if (sawPuzzleLine) failedPuzzles else stats.failedPuzzles,
		)
	}

	fun onActionBar(rawText: String) {
		val text = stripFormatting(rawText)
		val match = actionBarSecretsRegex.find(text) ?: return
		val found = match.groupValues[1].toIntOrNull() ?: return
		val total = match.groupValues[2].toIntOrNull() ?: return
		lastActionBarSecretsFound = found
		lastActionBarSecretsTotal = total
	}

	fun onChat(rawText: String) {
		val text = stripFormatting(rawText)
		if (text.isEmpty()) return
		if (text.startsWith("[NPC] Mort: Here, I found this map")) {
			resetRunOnly()
			return
		}
		val lower = text.lowercase()
		if (lower.contains("has obtained wither key!") || lower.endsWith(" has obtained a wither key!") ||
			lower.contains("a wither key was picked up!")) {
			witherKeys++
		} else if (lower.contains("opened a wither door!")) {
			witherKeys = (witherKeys - 1).coerceAtLeast(0)
		} else if (lower.contains("has obtained blood key!") || lower.endsWith(" has obtained a blood key!") ||
			lower.contains("a blood key was picked up!")) {
			hasBloodKey = true
		} else if (lower.contains("the blood door has been opened!")) {
			hasBloodKey = false
		}
		if (text.contains("A Prince falls.", ignoreCase = true)) {
			stats = stats.copy(princeKilled = true)
		}
		if (text.contains("Mimic Killed", ignoreCase = true) ||
			text.contains("Mimic Dead", ignoreCase = true) ||
			text.contains("SKYTILS-DUNGEON-SCORE-MIMIC", ignoreCase = true)) {
			stats = stats.copy(mimicKilled = true)
		}
		if (text.startsWith("[BOSS] The Watcher:") && (text.contains("You have proven yourself") || text.contains("That will be enough"))) {
			stats = stats.copy(bloodDone = true)
		}
		if (isBossEntryMessage(stats.floor.number, text)) {
			stats = stats.copy(inBoss = true, bloodDone = true)
		}
	}

	fun markMimicKilled() {
		if (!stats.mimicKilled) stats = stats.copy(mimicKilled = true)
	}

	fun updatePlayerPosition(x: Double, y: Double, z: Double) {
		if (!inDungeon || stats.inBoss) return
		if (stats.floor.inBossBounds(x, y, z)) {
			stats = stats.copy(inBoss = true, bloodDone = true)
		}
	}
}
