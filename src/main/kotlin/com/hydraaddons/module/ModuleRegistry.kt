package com.hydraaddons.module

import com.hydraaddons.combat.AutoClickerModule
import com.hydraaddons.combat.AutoSprintModule
import com.hydraaddons.gui.GuiModule
import com.hydraaddons.slayer.general.SlayerAlertsModule
import com.hydraaddons.slayer.general.SlayerEspModule
import com.hydraaddons.slayer.general.SlayerFocusModule
import com.hydraaddons.slayer.general.SlayerTracersModule
import com.hydraaddons.slayer.general.SlayerVisibility
import com.hydraaddons.slayer.general.info.SlayerInfoModule
import com.hydraaddons.slayer.tarantula.CocoonEspModule
import com.hydraaddons.slayer.voidgloom.BeaconEspModule
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapModule
import com.hydraaddons.visuals.HideArmorModule

object ModuleRegistry {
	val modules: List<Module> = listOf(
		AutoClickerModule.build(),
		AutoSprintModule.build(),
		HideArmorModule.build(),
		GuiModule.build(),
		SlayerFocusModule.build(),
		SlayerEspModule.build(),
		SlayerAlertsModule.build(),
		SlayerTracersModule.build(),
		SlayerInfoModule.build(),
		SlayerVisibility.build(),
		SlayerAutoSwapModule.build(),
		BeaconEspModule.build(),
		CocoonEspModule.build(),
	)
	private val states: Map<String, ModuleState> = modules.associate { it.id to ModuleState(it) }

	@Volatile
	var version: Long = 0L
		private set

	fun state(moduleId: String): ModuleState? = states[moduleId]

	fun allStates(): Collection<ModuleState> = states.values

	fun markChanged() {
		version++
	}

	fun setEnabled(moduleId: String, enabled: Boolean): Boolean {
		val state = states[moduleId] ?: return false
		if (state.module.settingsOnly || state.configuredEnabled == enabled) return false
		state.setEnabled(enabled)
		markChanged()
		return true
	}

	fun bind(moduleId: String, key: Int, hold: Boolean): Boolean {
		if (states[moduleId]?.bind(key, hold) != true) return false
		markChanged()
		return true
	}

	fun setValue(moduleId: String, settingId: String, raw: Any): Boolean {
		val state = states[moduleId] ?: return false
		val changed = state.setValue(settingId, raw)
		if (changed) markChanged()
		return changed
	}

	fun toSchemaJson(): String = MenuSchema.encode(states)
}
