package com.hydraaddons.slayer

object SlayerBossDetector {
	fun isBossAlive(sidebarLines: List<String>, bossBarTitles: List<String>): Boolean {
		if (bossBarTitles.any { SlayerNames.isSlayerBossName(it) }) return true

		val cleanLines = sidebarLines.map { SlayerNames.stripFormatting(it) }.filter { it.isNotEmpty() }
		val hasSlayerContext = cleanLines.any { it.lowercase().contains("slayer") }
		if (!hasSlayerContext) return false

		return cleanLines.any { line ->
			val lower = line.lowercase()
			val hasBoss = lower.contains("boss")
			val bossSlain = lower.contains("slain") || lower.contains("killed")
			val bossLine = lower.startsWith("boss:") || lower.contains("boss:") || lower.contains("boss timer")
			hasBoss && !bossSlain && bossLine
		}
	}
}
