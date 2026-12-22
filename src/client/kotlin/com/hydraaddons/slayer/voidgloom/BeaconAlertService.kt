package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.gui.HudAlertSource
import com.hydraaddons.ModuleRegistry
import net.minecraft.core.BlockPos

object BeaconAlertService : HudAlertSource {
	private val state = requireNotNull(ModuleRegistry.state(BeaconAlertModule.ID))
	private val alerts = BeaconAlerts()

	fun isEnabled(): Boolean = state.enabled

	fun allowsOtherBosses(): Boolean = state.enabled && state.bool(BeaconAlertModule.OTHER_BOSSES)

	fun update(landed: BlockPos?, now: Long) {
		if (!state.enabled) {
			if (alerts.hasState()) alerts.clear()
			return
		}
		alerts.update(landed, now)
	}

	override fun current(now: Long): BeaconAlert? {
		if (!state.enabled) return null
		return alerts.current(now)
	}

	fun clear() = alerts.clear()
}
