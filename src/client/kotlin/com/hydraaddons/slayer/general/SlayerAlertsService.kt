package com.hydraaddons.slayer.general

import com.hydraaddons.gui.HudAlertSource
import com.hydraaddons.ModuleRegistry

object SlayerAlertsService : HudAlertSource {
	private val state = requireNotNull(ModuleRegistry.state(SlayerAlertsModule.ID))
	private val alerts = SlayerAlerts()

	fun receive(message: String, now: Long) {
		if (!state.enabled) return
		alerts.receive(message, now, state.bool(SlayerAlertsModule.BOSS), state.bool(SlayerAlertsModule.MINIBOSS))
	}

	override fun current(now: Long): SlayerAlert? {
		val alert = alerts.current(now) ?: return null
		if (state.enabled && state.bool(alert.spawn.setting)) return alert
		clear()
		return null
	}

	fun clear() = alerts.clear()
}
