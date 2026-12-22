package com.hydraaddons.slayer.general.info

import com.hydraaddons.slayer.SlayerFamily

class BossCount {
	private var kills = 0
	private var goal: Int? = null
	private var countedFamily: SlayerFamily? = null
	val display get() = goal?.let { "$kills/$it" } ?: kills.toString()

	fun killed(family: SlayerFamily, sendToParty: Boolean): String? {
		if (kills == (goal ?: Int.MAX_VALUE)) return null
		countedFamily = if (kills == 0 || countedFamily == family) family else null
		kills++
		if (!sendToParty) return null
		val noun = if (kills == 1 && goal == null) "boss" else "bosses"
		val remaining = when (val target = goal) {
			null -> ""
			kills -> " (goal reached)"
			else -> " (${target - kills} left)"
		}
		val name = countedFamily?.displayName ?: "Slayer"
		return "pc killed $display $name $noun$remaining"
	}

	fun edit(input: String): Boolean {
		val args = input.trim().lowercase().split(Regex("\\s+"))
		if (args == listOf("clear")) return set(0, null)
		if (args == listOf("add", "count")) return set(kills + 1L, goal)
		val number = args.last().toIntOrNull() ?: return false
		if (number <= 0) return false
		if (args.size == 1) return set(0, number)
		if (args.size == 2) args.first().toIntOrNull()?.let { return set(it.toLong(), number) }
		val delta = when (args.first()) {
			"add" -> number.toLong()
			"subtract", "remove" -> -number.toLong()
			else -> return false
		}
		return when {
			args.size == 2 || args.size == 3 && args[1] == "count" -> set(kills + delta, goal)
			args.size == 3 && args[1] == "goal" -> {
				val updated = (goal ?: return false) + delta
				updated in 1..Int.MAX_VALUE.toLong() && set(kills.toLong(), updated.toInt())
			}
			else -> false
		}
	}

	private fun set(next: Long, target: Int?): Boolean {
		if (next !in 0L..(target ?: Int.MAX_VALUE).toLong()) return false
		if (kills.toLong() != next) countedFamily = null
		kills = next.toInt()
		goal = target
		return true
	}
}
