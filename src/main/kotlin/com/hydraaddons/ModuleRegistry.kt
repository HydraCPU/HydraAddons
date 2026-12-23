package com.hydraaddons

import com.hydraaddons.combat.AutoClickerModule
import com.hydraaddons.combat.AutoSprintModule
import com.hydraaddons.gui.GuiModule
import com.hydraaddons.gui.MenuSchema
import com.hydraaddons.module.Module
import com.hydraaddons.module.ModuleState
import com.hydraaddons.slayer.general.SlayerAlertsModule
import com.hydraaddons.slayer.general.SlayerEspModule
import com.hydraaddons.slayer.general.SlayerFocusModule
import com.hydraaddons.slayer.general.SlayerTracersModule
import com.hydraaddons.slayer.general.SlayerVisibility
import com.hydraaddons.slayer.general.info.SlayerInfoModule
import com.hydraaddons.slayer.tarantula.CocoonEspModule
import com.hydraaddons.slayer.voidgloom.BeaconAlertModule
import com.hydraaddons.slayer.voidgloom.BeaconAssistModule
import com.hydraaddons.slayer.voidgloom.BeaconEspModule
import com.hydraaddons.slayer.voidgloom.BeaconTracerModule
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapModule
import com.hydraaddons.slayer.voidgloom.StageInfoModule
import com.hydraaddons.visuals.HideArmorModule
import java.util.concurrent.atomic.AtomicLong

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
		BeaconTracerModule.build(),
		BeaconAlertModule.build(),
		BeaconAssistModule.build(),
		StageInfoModule.build(),
		CocoonEspModule.build(),
	)
	private val states: Map<String, ModuleState> = modules.associate { it.id to ModuleState(it) }

	private val versionCounter = AtomicLong(0L)
	val version: Long get() = versionCounter.get()

	fun state(moduleId: String): ModuleState? = states[moduleId]

	fun allStates(): Collection<ModuleState> = states.values

	fun markChanged() {
		versionCounter.incrementAndGet()
	}

	fun setEnabled(moduleId: String, enabled: Boolean): Boolean {
		val state = states[moduleId] ?: return false
		if (state.module.settingsOnly || state.configuredEnabled == enabled) return false
		state.setEnabled(enabled)
		markChanged()
		return true
	}

	fun bind(moduleId: String, key: Int, hold: Boolean): Boolean {
		val state = states[moduleId] ?: return false
		if ((hold && !state.module.supportsHoldBind) || !state.bind(key, hold)) return false
		markChanged()
		return true
	}

	fun setValue(moduleId: String, settingId: String, raw: Any): Boolean {
		val state = states[moduleId] ?: return false
		val changed = state.setValue(settingId, raw)
		if (changed) markChanged()
		return changed
	}

	fun toSchemaJson(): String = toSchemaJson(emptyMap())

	fun toSchemaJson(
		bindConflicts: Map<Int, String>,
		activeConfig: String = "",
		configs: List<String> = emptyList(),
		configNotice: String = "",
		configNoticeError: Boolean = false,
		configNoticeSeq: Int = 0,
	): String = MenuSchema.encode(states, bindConflicts, activeConfig, configs, configNotice, configNoticeError, configNoticeSeq)
}
