package com.hydraaddons.slayer.general

import com.hydraaddons.slayer.SlayerRole

data class SlayerEspSettings(
	val bosses: Boolean,
	val minibosses: Boolean,
)

object SlayerEspPolicy {
	fun shouldHighlight(role: SlayerRole, settings: SlayerEspSettings): Boolean = when (role) {
		SlayerRole.BOSS -> settings.bosses
		SlayerRole.MINIBOSS -> settings.minibosses
		else -> false
	}

	fun interpolationShift(oldValue: Double, currentValue: Double, partialTick: Float): Double {
		val clamped = partialTick.coerceIn(0f, 1f)
		return (oldValue - currentValue) * (1.0 - clamped)
	}
}

object SlayerEspStyle {
	val STROKE_COLOR: Int = 0xE6FFFFFF.toInt()
	const val FILL_COLOR = 0x2EFFFFFF
	const val STROKE_WIDTH = 1.5f
}
