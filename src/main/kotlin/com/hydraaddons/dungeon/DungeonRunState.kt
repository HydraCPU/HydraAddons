package com.hydraaddons.dungeon

import kotlin.math.roundToInt

class DungeonRunState {
	private enum class PuzzleTabStatus {
		INCOMPLETE,
		COMPLETED,
		FAILED,
	}

	companion object {
		private val formatting = Regex("§.")
		private val clearedRegex = Regex("""Cleared:\s*(\d+)%""")
		private val timeRegex = Regex("""^(?:Time(?: Elapsed)?|Elapsed):\s*(?:(\d+)h\s*)?(?:(\d+)m\s*)?(?:(\d+)s)?$""")
		private val secretsCountRegex = Regex("""Secrets Found:\s*(\d+)(?![\d.%])""")
		private val secretsPctRegex = Regex("""Secrets Found:\s*([\d.]+)%""")
		private val cryptsRegex = Regex("""Crypts:\s*(\d+)""")
		private val deathsRegex = Regex("""^(?:Team\s+)?Deaths:\s*\(?(\d+)\)?$""")
		private val completedRoomsRegex = Regex("""Completed Rooms:\s*(\d+)""")
		private val puzzleCountRegex = Regex("""Puzzles:\s*\((\d+)\)""")
		private val puzzleLineRegex = Regex("""^(\w+(?: \w+)*|\?\?\?):\s*\[([✖✔✦])](?:\s*\((\w+)\))?$""")
		private val teamMemberRegex = Regex("""(?:\[\d+]\s*)?(?:\[[^\]]+]\s*)?([A-Za-z0-9_]{2,16})\s+(?:[^(\s]+\s+)*\((Archer|Berserk|Mage|Tank|Healer|DEAD)\b""", RegexOption.IGNORE_CASE)
		private val actionBarSecretsRegex = Regex("""(\d+)/(\d+)\s+Secrets""")
		private val deathChatRegex = Regex("""^☠ (?:You were|(\w{1,16})) .+?(?: and became a ghost)?\.$""")
		private val partyMessageRegex = Regex("""^Party > (?:\[[^]]+] )*(\w+): (.+)$""")
		private val expectingBloodRegex = Regex("""^\[BOSS] The Watcher: You have proven yourself\. You may pass\.""")
		private val mimicCharmRegex = Regex("""charm you charmed a mimic and captured (?:\d+ shards from it|its shard)\.""")
		private val mimicMessages = setOf(
			"mimic dead",
			"mimic killed",
			"mimic slain",
			"\$skytils-dungeon-score-mimic$",
			"child destroyed",
			"mimic obliterated",
			"mimic exorcised",
			"mimic destroyed",
			"mimic annhilated",
			"breefing killed",
			"breefing dead",
		)
		private val princeMessages = setOf(
			"prince dead",
			"prince killed",
			"prince slain",
			"\$skytils-dungeon-score-prince$",
		)
		private val batMessages = setOf(
			"bat dead",
			"bat killed",
			"bat slain",
			"\$skytils-dungeon-score-bat$",
		)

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

	private var expectingBloodUpdate = false
	private var chatDeaths = 0
	private val batKillers = mutableSetOf<String>()
	private val puzzleStatuses = linkedMapOf<String, PuzzleTabStatus>()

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
		expectingBloodUpdate = false
		chatDeaths = 0
		batKillers.clear()
		puzzleStatuses.clear()
	}

	fun resetRunOnly(started: Boolean = false) {
		stats = DungeonStats(floor = stats.floor, hasStarted = started)
		deadPlayers.clear()
		lastActionBarSecretsFound = -1
		lastActionBarSecretsTotal = -1
		witherKeys = 0
		hasBloodKey = false
		expectingBloodUpdate = false
		chatDeaths = 0
		batKillers.clear()
		puzzleStatuses.clear()
	}

	fun updateScoreboard(rawLines: List<String>) {
		var detectedFloor: DungeonFloor? = null
		var cleared = stats.clearedPercent
		var elapsed = stats.timeSeconds
		var bloodDone = stats.bloodDone
		var hasStarted = stats.hasStarted
		var hasDungeonHint = false
		var nonDungeonLocation = false
		for (raw in rawLines) {
			val line = stripFormatting(raw)
			if (line.isEmpty()) continue
			DungeonFloor.parse(line)?.let {
				detectedFloor = it
				hasDungeonHint = true
			}
			clearedRegex.find(line)?.groupValues?.get(1)?.toIntOrNull()?.let { nextCleared ->
				if (nextCleared != cleared && expectingBloodUpdate) {
					bloodDone = true
				}
				cleared = nextCleared
				hasDungeonHint = true
			}
			parseElapsedSeconds(line)?.let { parsed ->
				elapsed = parsed
				if (parsed > 0) hasStarted = true
				hasDungeonHint = true
			}
			if (line.contains("Dragon", ignoreCase = true) || line.contains("Wither King", ignoreCase = true)) {
				hasDungeonHint = true
			}
			if ((line.contains('⏣') || line.contains('ф')) &&
				!line.contains("Catacombs", ignoreCase = true) &&
				!line.contains("Wither", ignoreCase = true)
			) {
				nonDungeonLocation = true
			}
		}
		val resolvedFloor = detectedFloor ?: if (inDungeon && (hasDungeonHint || !nonDungeonLocation)) {
			stats.floor
		} else {
			inDungeon = false
			return
		}
		inDungeon = true
		stats = stats.copy(
			floor = resolvedFloor,
			hasStarted = hasStarted,
			clearedPercent = cleared.coerceIn(0, 100),
			timeSeconds = elapsed.coerceAtLeast(0),
			bloodDone = bloodDone,
		)
	}

	fun updateTabList(rawLines: List<String>) {
		var secretsFound = stats.secretsFound
		var secretsPercent = stats.secretsPercent
		var crypts = stats.crypts
		var deaths = maxOf(stats.deaths, chatDeaths)
		var completedRooms = stats.completedRooms
		var totalPuzzles = stats.totalPuzzles
		var elapsed = stats.timeSeconds
		var hasStarted = stats.hasStarted
		val newDead = mutableSetOf<String>()
		val newOrder = mutableListOf<String>()

		for (raw in rawLines) {
			val line = stripFormatting(raw)
			if (line.isEmpty()) continue
			secretsCountRegex.find(line)?.let { secretsFound = it.groupValues[1].toIntOrNull() ?: secretsFound }
			secretsPctRegex.find(line)?.let { secretsPercent = it.groupValues[1].toDoubleOrNull() ?: secretsPercent }
			cryptsRegex.find(line)?.let { crypts = it.groupValues[1].toIntOrNull() ?: crypts }
			deathsRegex.find(line)?.groupValues?.get(1)?.toIntOrNull()?.let { parsed ->
				deaths = maxOf(deaths, parsed, chatDeaths)
			}
			completedRoomsRegex.find(line)?.let { completedRooms = it.groupValues[1].toIntOrNull() ?: completedRooms }
			puzzleCountRegex.find(line)?.let { totalPuzzles = it.groupValues[1].toIntOrNull() ?: totalPuzzles }
			parseElapsedSeconds(line)?.let { parsed ->
				elapsed = parsed
				if (parsed > 0) hasStarted = true
			}

			puzzleLineRegex.matchEntire(line)?.let { m ->
				val name = m.groupValues[1]
				val symbol = m.groupValues[2]
				if (name != "???") {
					val parsed = when (symbol) {
						"✔" -> PuzzleTabStatus.COMPLETED
						"✖" -> PuzzleTabStatus.FAILED
						else -> PuzzleTabStatus.INCOMPLETE
					}
					val existing = puzzleStatuses[name]
					if (existing != PuzzleTabStatus.COMPLETED || parsed == PuzzleTabStatus.FAILED) {
						puzzleStatuses[name] = parsed
					}
				}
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

		val estimatedTotal = if (secretsFound > 0 && secretsPercent > 0.0) {
			(secretsFound * 100.0 / secretsPercent).roundToInt().coerceAtLeast(secretsFound)
		} else {
			stats.secretsTotalEstimate
		}

		if (newOrder.isNotEmpty()) {
			deadPlayers.clear()
			deadPlayers.addAll(newDead)
			teamOrder.clear()
			teamOrder.addAll(newOrder)
		}

		val completedPuzzles = puzzleStatuses.values.count { it == PuzzleTabStatus.COMPLETED }
		val failedPuzzles = puzzleStatuses.values.count { it == PuzzleTabStatus.FAILED }
		stats = stats.copy(
			hasStarted = hasStarted,
			timeSeconds = elapsed.coerceAtLeast(0),
			secretsFound = secretsFound,
			secretsPercent = secretsPercent,
			secretsTotalEstimate = estimatedTotal,
			crypts = crypts,
			deaths = deaths,
			completedRooms = completedRooms,
			totalPuzzles = totalPuzzles,
			completedPuzzles = completedPuzzles,
			failedPuzzles = failedPuzzles,
			trackedPuzzles = puzzleStatuses.size,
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

	fun onChat(rawText: String, selfName: String = "") {
		val text = stripFormatting(rawText)
		if (text.isEmpty()) return
		if (text.startsWith("[NPC] Mort: Here, I found this map")) {
			resetRunOnly(started = true)
			return
		}
		if (expectingBloodRegex.containsMatchIn(text)) {
			expectingBloodUpdate = true
		}
		if (deathChatRegex.matches(text) && !text.contains("reconnected", ignoreCase = true)) {
			chatDeaths++
			val nextDeaths = maxOf(stats.deaths, chatDeaths)
			if (nextDeaths != stats.deaths) {
				stats = stats.copy(deaths = nextDeaths)
			}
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

		if (lower == "a prince falls. +1 bonus score" || lower.startsWith("a prince falls.")) {
			stats = stats.copy(princeKilled = true)
		}
		if (lower == "a bat has been slain. +1 bonus score") {
			addBatKill(selfName.ifEmpty { "__self__" })
		}
		if (!stats.inBoss && stats.floor.hasMimic && mimicCharmRegex.matches(lower)) {
			stats = stats.copy(mimicKilled = true)
		}

		partyMessageRegex.matchEntire(text)?.let { match ->
			val sender = match.groupValues[1]
			val body = match.groupValues[2].lowercase().trim()
			val trimmed = body.trimEnd('!', '.')
			if (body == "blaze done!" || body == "blaze done" || body == "blaze puzzle solved!") {
				puzzleStatuses["Blaze"] = PuzzleTabStatus.COMPLETED
				stats = stats.copy(
					completedPuzzles = puzzleStatuses.values.count { it == PuzzleTabStatus.COMPLETED },
					failedPuzzles = puzzleStatuses.values.count { it == PuzzleTabStatus.FAILED },
					trackedPuzzles = puzzleStatuses.size,
				)
			}
			if (trimmed in mimicMessages && stats.floor.hasMimic) {
				stats = stats.copy(mimicKilled = true)
			}
			if (trimmed in princeMessages) {
				stats = stats.copy(princeKilled = true)
			}
			if (trimmed in batMessages) {
				addBatKill(sender)
			}
		}

		if (isBossEntryMessage(stats.floor.number, text)) {
			stats = stats.copy(inBoss = true, bloodDone = true, hasStarted = true)
		}
	}

	fun markMimicKilled() {
		if (!stats.mimicKilled) stats = stats.copy(mimicKilled = true)
	}

	fun updatePlayerPosition(x: Double, y: Double, z: Double) {
		if (!inDungeon || stats.inBoss) return
		if (stats.floor.inBossBounds(x, y, z)) {
			stats = stats.copy(inBoss = true, bloodDone = true, hasStarted = true)
		}
	}

	private fun addBatKill(name: String) {
		if (batKillers.size >= 5) return
		if (batKillers.add(name.lowercase())) {
			stats = stats.copy(batCount = batKillers.size)
		}
	}

	private fun parseElapsedSeconds(line: String): Int? {
		val match = timeRegex.matchEntire(line) ?: return null
		val hStr = match.groupValues[1]
		val mStr = match.groupValues[2]
		val sStr = match.groupValues[3]
		if (hStr.isEmpty() && mStr.isEmpty() && sStr.isEmpty()) return null
		val h = hStr.toIntOrNull() ?: 0
		val m = mStr.toIntOrNull() ?: 0
		val s = sStr.toIntOrNull() ?: 0
		return h * 3600 + m * 60 + s
	}
}
