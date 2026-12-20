package com.hydraaddons.combat

import java.util.Random
import kotlin.math.roundToLong

class ClickSchedule(private val random: Random = Random()) {
	var active = false
		private set
	private var deadline = 0L

	fun startHold(now: Long, delayMs: IntRange) {
		if (active) return
		val delay = random.nextInt(delayMs.first, delayMs.last + 1)
		deadline = now + delay * 1_000_000L
		active = true
	}

	fun toggle(now: Long) {
		active = !active
		deadline = now
	}

	fun stop() {
		active = false
	}

	fun due(now: Long) = active && now - deadline >= 0

	fun take(now: Long, cps: IntRange, gaussian: Boolean, manual: Boolean): Boolean {
		if (!due(now)) return false
		val base = if (now - deadline < 50_000_000L) deadline else now
		deadline = base + interval(cps, gaussian)
		return !manual
	}

	internal fun interval(cps: IntRange, gaussian: Boolean): Long {
		val rate = when {
			cps.first == cps.last -> cps.first.toDouble()
			gaussian -> {
				var sample: Double
				do {
					sample = 0.5 + random.nextGaussian() / 6.0
				} while (sample !in 0.0..1.0)
				cps.first + sample * (cps.last - cps.first)
			}
			else -> random.nextDouble(cps.first.toDouble(), cps.last.toDouble())
		}
		return (1_000_000_000.0 / rate).roundToLong()
	}
}
