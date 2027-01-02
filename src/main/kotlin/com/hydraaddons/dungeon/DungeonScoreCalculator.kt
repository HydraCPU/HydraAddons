package com.hydraaddons.dungeon

import com.google.gson.JsonParser
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

object PaulElectionParser {
	fun hasPaulEzpz(jsonText: String): Boolean {
		return try {
			val root = JsonParser.parseString(jsonText).asJsonObject
			if (root["success"]?.asBoolean != true) return false
			val mayor = root.getAsJsonObject("mayor") ?: return false
			val mayorHasEzpz = mayor.getAsJsonArray("perks")?.any { entry ->
				entry.isJsonObject && entry.asJsonObject["name"]?.asString == "EZPZ"
			} == true
			if (mayorHasEzpz) return true
			val minister = mayor.get("minister")?.takeIf { it.isJsonObject }?.asJsonObject ?: return false
			minister.get("perk")?.takeIf { it.isJsonObject }?.asJsonObject?.get("name")?.asString == "EZPZ"
		} catch (_: RuntimeException) {
			false
		}
	}
}

object DungeonScoreCalculator {
	private val speedSteps = listOf(
		20.0 to 2.0,
		20.0 to 3.5,
		10.0 to 4.0,
		10.0 to 5.0,
	)

	fun totalRooms(completedRooms: Int, clearedPercent: Int): Int {
		if (completedRooms <= 0 || clearedPercent <= 0) return 0
		return floor((completedRooms / (clearedPercent * 0.01)) + 0.4).toInt()
	}

	fun calculate(stats: DungeonStats, paulEzpz: Boolean = false): DungeonScoreResult {
		val neededFraction = stats.floor.secretPercentNeeded.coerceIn(0.01, 1.0)
		val totalSecrets = resolveTotalSecrets(stats)
		val secretsNeeded = if (totalSecrets > 0) ceil(totalSecrets * neededFraction).toInt() else 0

		if (!stats.hasStarted) {
			return DungeonScoreResult(
				skill = 0,
				explore = 0,
				speed = 0,
				bonus = 0,
				total = 0,
				grade = "D",
				secretsNeeded = secretsNeeded,
				secretsMissing = (secretsNeeded - stats.secretsFound).coerceAtLeast(0),
			)
		}

		val completed = stats.completedRooms + (if (stats.bloodDone) 0 else 1) + (if (stats.inBoss) 0 else 1)
		val total = totalRooms(stats.completedRooms, stats.clearedPercent)
		val ratio = if (total > 0) (completed.toDouble() / total).coerceIn(0.0, 1.0) else 0.0

		val secrets = floor(stats.secretsPercent / neededFraction * 0.4).toInt().coerceIn(0, 40)
		val rooms = floor(ratio * 60.0).toInt()
		val explore = (rooms + secrets).coerceIn(0, 100)

		val puzzleTotal = maxOf(stats.totalPuzzles, stats.trackedPuzzles)
		val puzzlePenalty = (puzzleTotal - stats.completedPuzzles).coerceAtLeast(0) * 10
		val deathPenalty = (stats.deaths * 2 - 1).coerceAtLeast(0)
		val skill = (20 + floor(ratio * 80.0).toInt() - puzzlePenalty - deathPenalty).coerceIn(20, 100)

		val speed = calculateSpeed(stats.floor, stats.timeSeconds)

		val bonus = stats.crypts.coerceIn(0, 5) +
			(if (stats.mimicKilled && stats.floor.hasMimic) 2 else 0) +
			(if (stats.princeKilled) 1 else 0) +
			stats.batCount.coerceIn(0, 5) +
			(if (paulEzpz) 10 else 0)

		val totalScore = skill + explore + speed + bonus
		val grade = when {
			totalScore >= 300 -> "S+"
			totalScore >= 270 -> "S"
			totalScore >= 230 -> "A"
			totalScore >= 160 -> "B"
			totalScore >= 100 -> "C"
			else -> "D"
		}

		val secretsMissing = secretsUntil300(
			totalScore = totalScore,
			secretScore = secrets,
			totalSecrets = totalSecrets,
			secretsFound = stats.secretsFound,
			neededFraction = neededFraction,
		)

		return DungeonScoreResult(
			skill = skill,
			explore = explore,
			speed = speed,
			bonus = bonus,
			total = totalScore,
			grade = grade,
			secretsNeeded = secretsNeeded,
			secretsMissing = secretsMissing,
		)
	}

	fun calculateSpeed(floor: DungeonFloor, elapsedSeconds: Int): Int {
		val limit = floor.speedLimitSeconds
		if (elapsedSeconds <= limit) return 100
		var percentage = (elapsedSeconds - limit) * 100.0 / limit
		var deduction = 0.0
		for ((cap, divisor) in speedSteps) {
			val part = percentage.coerceIn(0.0, cap)
			deduction += part / divisor
			percentage -= part
		}
		deduction += percentage / 6.0
		return (100 - deduction).toInt().coerceAtLeast(0)
	}

	private fun resolveTotalSecrets(stats: DungeonStats): Int {
		if (stats.secretsFound > 0 && stats.secretsPercent > 0.0) {
			return (stats.secretsFound * 100.0 / stats.secretsPercent).roundToInt()
				.coerceAtLeast(stats.secretsFound)
		}
		return stats.secretsTotalEstimate.coerceAtLeast(stats.secretsFound)
	}

	private fun secretsUntil300(
		totalScore: Int,
		secretScore: Int,
		totalSecrets: Int,
		secretsFound: Int,
		neededFraction: Double,
	): Int {
		if (totalScore >= 300) return 0
		if (totalSecrets <= 0) return 0
		val requiredSecrets = ceil(totalSecrets * neededFraction).toInt()
		if (totalScore - secretScore + 40 < 300) {
			return (requiredSecrets - secretsFound).coerceAtLeast(0)
		}
		val requiredPoints = 300 - (totalScore - secretScore)
		return (ceil(requiredPoints / 40.0 * requiredSecrets).toInt() - secretsFound).coerceAtLeast(0)
	}
}
