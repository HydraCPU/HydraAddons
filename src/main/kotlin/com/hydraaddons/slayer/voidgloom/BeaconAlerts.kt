package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.gui.HudAlert
import net.minecraft.core.BlockPos

data class BeaconAlert(val expiresAt: Long) : HudAlert {
	override val text get() = TEXT
	override fun opacity(now: Long): Float = ((expiresAt - now) / FADE_MS).coerceIn(0f, 1f)

	companion object {
		const val TEXT = "BEACON PLACED"
		const val DURATION_MS = 1500L
		const val FADE_MS = 250f
	}
}

class BeaconAlerts {
	@Volatile
	private var alert: BeaconAlert? = null
	private var lastLanded: BlockPos? = null

	fun current(now: Long): BeaconAlert? = alert?.takeIf { now < it.expiresAt }

	fun hasState(): Boolean = alert != null || lastLanded != null

	fun clear() {
		alert = null
		lastLanded = null
	}

	fun update(landed: BlockPos?, now: Long) {
		if (landed == null) {
			lastLanded = null
			return
		}
		if (landed == lastLanded) return
		lastLanded = landed.immutable()
		alert = BeaconAlert(now + BeaconAlert.DURATION_MS)
	}
}
