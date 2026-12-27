package com.hydraaddons.dungeon

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

object DungeonScoreCalculator {
	fun calculate(stats: DungeonStats, paulEzpz: Boolean = false): DungeonScoreResult {
		val roomRatio = (stats.clearedPercent / 100.0).coerceIn(0.0, 1.0)
		val deathPenalty = if (stats.deaths <= 0) 0 else stats.deaths * 2 - if (stats.spiritPet) 1 else 0
		val incompletePuzzles = (stats.totalPuzzles - stats.completedPuzzles - stats.failedPuzzles).coerceAtLeast(0)
		val puzzlePenalty = incompletePuzzles * 10 + stats.failedPuzzles * 14
		val skill = (20 + floor(80.0 * roomRatio).toInt() - deathPenalty - puzzlePenalty).coerceIn(20, 100)

		val neededFraction = stats.floor.secretPercentNeeded.coerceIn(0.01, 1.0)
		val secretRatio = when {
			stats.secretsPercent > 0.0 -> (stats.secretsPercent / (neededFraction * 100.0)).coerceIn(0.0, 1.0)
			stats.secretsTotalEstimate > 0 -> (stats.secretsFound.toDouble() / (stats.secretsTotalEstimate * neededFraction)).coerceIn(0.0, 1.0)
			else -> 0.0
		}
		val exploreRooms = floor(60.0 * roomRatio).toInt()
		val exploreSecrets = floor(40.0 * secretRatio).toInt()
		val explore = (exploreRooms + exploreSecrets).coerceIn(0, 100)

		val speed = calculateSpeed(stats.floor, stats.timeSeconds)

		val bonus = stats.crypts.coerceIn(0, 5) +
			(if (stats.mimicKilled) 2 else 0) +
			(if (stats.princeKilled) 1 else 0) +
			(if (paulEzpz) 10 else 0)

		val total = skill + explore + speed + bonus
		val grade = when {
			total >= 300 -> "S+"
			total >= 270 -> "S"
			total >= 230 -> "A"
			total >= 160 -> "B"
			total >= 100 -> "C"
			else -> "D"
		}

		val secretsNeeded = if (stats.secretsTotalEstimate > 0) {
			ceil(stats.secretsTotalEstimate * neededFraction).toInt()
		} else 0
		val secretsMissing = max(0, secretsNeeded - stats.secretsFound)

		return DungeonScoreResult(
			skill = skill,
			explore = explore,
			speed = speed,
			bonus = bonus,
			total = total,
			grade = grade,
			secretsNeeded = secretsNeeded,
			secretsMissing = secretsMissing,
		)
	}

	private fun calculateSpeed(floor: DungeonFloor, elapsedSeconds: Int): Int {
		val over = elapsedSeconds - floor.speedLimitSeconds
		if (over <= 0) return 100
		val penalty = when {
			over <= 40 -> over / 2
			over <= 160 -> 20 + (over - 40) / 3
			else -> 60 + (over - 160) / 5
		}
		return (100 - penalty).coerceIn(0, 100)
	}
}
