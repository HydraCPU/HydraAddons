package com.hydraaddons.slayer.general

import com.hydraaddons.slayer.SlayerRole
import kotlin.math.roundToInt

data class SlayerEspSettings(
	val bosses: Boolean,
	val minibosses: Boolean,
)

data class EspAppearance(
	val strokeColor: Int,
	val strokeWidth: Float,
	val fillColor: Int,
) {
	val hasStroke: Boolean get() = strokeColor ushr 24 != 0
	val hasFill: Boolean get() = fillColor ushr 24 != 0
}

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

	fun appearance(filled: Boolean, opacity: Double, outline: Boolean, color: Int): EspAppearance? {
		val rgb = color and 0xFFFFFF
		val alpha = (opacity * 255 / 100).roundToInt().coerceIn(0, 255)
		val fill = filled && alpha > 0
		if (!outline && !fill) return null
		val strokeColor = if (outline) (STROKE_COLOR and 0xFF000000.toInt()) or rgb else 0
		val fillColor = if (fill) (alpha shl 24) or rgb else 0
		return EspAppearance(strokeColor, STROKE_WIDTH, fillColor)
	}
}
