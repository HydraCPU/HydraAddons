package com.hydraaddons

import com.hydraaddons.combat.AutoClickerModule
import com.hydraaddons.combat.AutoSprintModule
import com.hydraaddons.dungeon.ArchitectDraftModule
import com.hydraaddons.dungeon.AutoCloseChestModule
import com.hydraaddons.dungeon.AutoGfsModule
import com.hydraaddons.dungeon.AutoGyroModule
import com.hydraaddons.dungeon.AutoRequeueModule
import com.hydraaddons.dungeon.BloodCampModule
import com.hydraaddons.dungeon.BossbarHealthModule
import com.hydraaddons.dungeon.BreakerHelperModule
import com.hydraaddons.dungeon.ChestProfitModule
import com.hydraaddons.dungeon.DoorEspModule
import com.hydraaddons.dungeon.DoorKeysModule
import com.hydraaddons.dungeon.DungeonAbilitiesModule
import com.hydraaddons.dungeon.DungeonMapModule
import com.hydraaddons.dungeon.DungeonWaypointsModule
import com.hydraaddons.dungeon.IHateDoorsModule
import com.hydraaddons.dungeon.LeapMenuModule
import com.hydraaddons.dungeon.LividSolverModule
import com.hydraaddons.dungeon.MageBeamModule
import com.hydraaddons.dungeon.MaskTimersModule
import com.hydraaddons.dungeon.PartyHelperModule
import com.hydraaddons.dungeon.RagnarockModule
import com.hydraaddons.dungeon.RoomAlertsModule
import com.hydraaddons.dungeon.RunSplitsModule
import com.hydraaddons.dungeon.ScoreAlertsModule
import com.hydraaddons.dungeon.SecretsModule
import com.hydraaddons.dungeon.StarMobEspModule
import com.hydraaddons.dungeon.TeammateEspModule
import com.hydraaddons.dungeon.TerracottaTimerModule
import com.hydraaddons.dungeon.f7.ArrowAlignModule
import com.hydraaddons.dungeon.f7.F7TickTimersModule
import com.hydraaddons.dungeon.f7.F7TitlesModule
import com.hydraaddons.dungeon.f7.GateHighlightModule
import com.hydraaddons.dungeon.f7.I4HelperModule
import com.hydraaddons.dungeon.f7.IHateDioriteModule
import com.hydraaddons.dungeon.f7.LeapCounterModule
import com.hydraaddons.dungeon.f7.LightsDeviceModule
import com.hydraaddons.dungeon.f7.M7RelicsModule
import com.hydraaddons.dungeon.f7.MaxorsCrystalsModule
import com.hydraaddons.dungeon.f7.MelodyAlertModule
import com.hydraaddons.dungeon.f7.SimonSaysModule
import com.hydraaddons.dungeon.f7.TerminalEspModule
import com.hydraaddons.dungeon.f7.TerminalSolverModule
import com.hydraaddons.dungeon.f7.WitherDragonsModule
import com.hydraaddons.dungeon.f7.WitherEspModule
import com.hydraaddons.dungeon.puzzles.PuzzleSolversModule
import com.hydraaddons.general.GyroHelperModule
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
		DungeonMapModule.build(),
		DoorEspModule.build(),
		DungeonWaypointsModule.build(),
		PuzzleSolversModule.build(),
		StarMobEspModule.build(),
		AutoCloseChestModule.build(),
		DoorKeysModule.build(),
		RoomAlertsModule.build(),
		ScoreAlertsModule.build(),
		IHateDoorsModule.build(),
		BreakerHelperModule.build(),
		BloodCampModule.build(),
		SecretsModule.build(),
		LeapMenuModule.build(),
		TeammateEspModule.build(),
		ArchitectDraftModule.build(),
		ChestProfitModule.build(),
		DungeonAbilitiesModule.build(),
		MaskTimersModule.build(),
		AutoGfsModule.build(),
		RunSplitsModule.build(),
		PartyHelperModule.build(),
		GyroHelperModule.build(),
		AutoRequeueModule.build(),
		RagnarockModule.build(),
		BossbarHealthModule.build(),
		MageBeamModule.build(),
		TerracottaTimerModule.build(),
		AutoGyroModule.build(),
		LividSolverModule.build(),
		F7TickTimersModule.build(),
		F7TitlesModule.build(),
		WitherEspModule.build(),
		MaxorsCrystalsModule.build(),
		IHateDioriteModule.build(),
		GateHighlightModule.build(),
		TerminalEspModule.build(),
		TerminalSolverModule.build(),
		MelodyAlertModule.build(),
		LeapCounterModule.build(),
		SimonSaysModule.build(),
		LightsDeviceModule.build(),
		ArrowAlignModule.build(),
		I4HelperModule.build(),
		M7RelicsModule.build(),
		WitherDragonsModule.build(),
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
