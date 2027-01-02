package com.hydraaddons.client

import com.hydraaddons.combat.AutoClickerService
import com.hydraaddons.dungeon.ArchitectDraftService
import com.hydraaddons.dungeon.AutoGfsService
import com.hydraaddons.dungeon.AutoGyroService
import com.hydraaddons.dungeon.AutoRequeueService
import com.hydraaddons.dungeon.BloodCampService
import com.hydraaddons.dungeon.BreakerHelperService
import com.hydraaddons.dungeon.ChestProfitService
import com.hydraaddons.dungeon.DoorEspService
import com.hydraaddons.dungeon.DoorKeysService
import com.hydraaddons.dungeon.DungeonAbilitiesService
import com.hydraaddons.dungeon.DungeonMapService
import com.hydraaddons.dungeon.DungeonMapTabLayer
import com.hydraaddons.dungeon.DungeonWaypointsService
import com.hydraaddons.dungeon.IHateDoorsService
import com.hydraaddons.dungeon.LeapMenuService
import com.hydraaddons.dungeon.LividSolverService
import com.hydraaddons.dungeon.MageBeamService
import com.hydraaddons.dungeon.MaskTimersService
import com.hydraaddons.dungeon.PartyHelperService
import com.hydraaddons.dungeon.RagnarockService
import com.hydraaddons.dungeon.RoomAlertsService
import com.hydraaddons.dungeon.RunSplitsService
import com.hydraaddons.dungeon.ScoreAlertsService
import com.hydraaddons.dungeon.SecretsService
import com.hydraaddons.dungeon.TerracottaTimerService
import com.hydraaddons.dungeon.StarMobEspService
import com.hydraaddons.dungeon.f7.ArrowAlignService
import com.hydraaddons.dungeon.f7.F7HubService
import com.hydraaddons.dungeon.f7.LightsDeviceService
import com.hydraaddons.dungeon.puzzles.PuzzleSolversService
import com.hydraaddons.gui.GuiController
import com.hydraaddons.gui.HudAlertSource
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.gui.HudPanelSource
import com.hydraaddons.gui.combineAlerts
import com.hydraaddons.gui.MenuLifecycle
import com.hydraaddons.slayer.SlayerChatPipeline
import com.hydraaddons.slayer.SlayerTracker
import com.hydraaddons.slayer.general.SlayerAlertsService
import com.hydraaddons.slayer.general.SlayerFocusService
import com.hydraaddons.slayer.general.info.ForeignBossEvents
import com.hydraaddons.slayer.general.info.SlayerInfoService
import com.hydraaddons.slayer.voidgloom.BeaconAlertService
import com.hydraaddons.slayer.voidgloom.BeaconAssistService
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapService
import com.hydraaddons.slayer.voidgloom.StageInfoService
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import org.slf4j.LoggerFactory

object HydraAddonsClient : ClientModInitializer, MenuLifecycle {
	override fun onMenuOpened() {
		VanillaClickController.clear()
		AutoClickerService.stop()
		SlayerAutoSwapService.cancelPending()
		BeaconAssistService.cancelPending()
		BloodCampService.cancelAuto()
		AutoGyroService.cancelPending()
		ArrowAlignService.cancelTrigger()
		LightsDeviceService.cancelTrigger()
	}

	override fun onFocusLost() {
		VanillaClickController.clear()
		AutoClickerService.stop()
		SlayerAutoSwapService.cancelPending()
		BeaconAssistService.cancelPending()
		BloodCampService.cancelAuto()
		AutoGyroService.cancelPending()
		ArrowAlignService.cancelTrigger()
		LightsDeviceService.cancelTrigger()
	}

	override fun onInitializeClient() {
		val configFile = FabricLoader.getInstance().configDir.resolve("hydraaddons.json").toFile()
		val alerts = HudAlertSource { now ->
			combineAlerts(
				combineAlerts(BeaconAlertService.current(now), SlayerAlertsService.current(now)),
				ScoreAlertsService.current(now),
			)
		}
		val panelSources = listOf(
			SlayerInfoService,
			StageInfoService,
			DungeonMapService,
			MaskTimersService,
			ChestProfitService,
			BloodCampService,
			SecretsService,
			RunSplitsService,
		) + F7HubService.panelSources()
		val lastPanels = arrayOfNulls<HudPanel>(panelSources.size)
		var cachedPanels = HudPanel(false, """{"panels":[]}""")
		val panels = object : HudPanelSource {
			override val panel: HudPanel
				get() {
					var changed = false
					var anyVisible = false
					for (i in panelSources.indices) {
						val cur = panelSources[i].panel
						if (cur !== lastPanels[i]) {
							lastPanels[i] = cur
							changed = true
						}
						if (cur.visible) anyVisible = true
					}
					if (changed) {
						val joined = lastPanels.joinToString(",") { it!!.json }
						cachedPanels = HudPanel(anyVisible, """{"panels":[$joined]}""")
					}
					return cachedPanels
				}
		}
		GuiController.configure(configFile, this, alerts, panels)
		HydraCommands.register(GuiController::requestOpen)
		ClientTickEvents.START_CLIENT_TICK.register { ForeignBossEvents.beginTick() }
		ClientTickEvents.END_CLIENT_TICK.register { mc ->
			SlayerInfoService.tick()
			DungeonMapService.tick(mc)
			DoorEspService.tick(mc)
			DungeonWaypointsService.tick(mc)
			PuzzleSolversService.tick(mc)
			StarMobEspService.tick(mc)
			DoorKeysService.tick(mc)
			RoomAlertsService.tick(mc)
			ScoreAlertsService.tick(mc)
			IHateDoorsService.tick(mc)
			ChestProfitService.tick(mc)
			DungeonAbilitiesService.tick(mc)
			MaskTimersService.tick(mc)
			BloodCampService.tick(mc)
			SecretsService.tick(mc)
			ArchitectDraftService.tick(mc)
			AutoGfsService.tick(mc)
			RunSplitsService.tick(mc)
			PartyHelperService.tick(mc)
			AutoRequeueService.tick(mc)
			TerracottaTimerService.tick()
			AutoGyroService.tick(mc)
			LividSolverService.tick(mc)
			F7HubService.tick(mc)
		}
		ClientReceiveMessageEvents.GAME.register(SlayerChatPipeline::gameMessage)
		ClientLifecycleEvents.CLIENT_STOPPING.register { DungeonMapTabLayer.clear() }
		ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register { _, _ ->
			AutoClickerService.stop()
			SlayerTracker.clear()
			SlayerInfoService.pause()
			DungeonMapService.clear()
			resetDungeonServices()
		}
		ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
			AutoClickerService.stop()
			SlayerTracker.clear()
			SlayerFocusService.clearParty()
			SlayerInfoService.disconnect()
			DungeonMapService.clear()
			PartyHelperService.resetConnection()
			resetDungeonServices()
		}
		LoggerFactory.getLogger("hydraaddons").info("HydraAddons client initialized")
	}

	private fun resetDungeonServices() {
		DoorEspService.reset()
		DungeonWaypointsService.reset()
		PuzzleSolversService.resetWorld()
		StarMobEspService.reset()
		DoorKeysService.reset()
		RoomAlertsService.reset()
		ScoreAlertsService.reset()
		IHateDoorsService.reset()
		BreakerHelperService.reset()
		ChestProfitService.reset()
		DungeonAbilitiesService.reset()
		MaskTimersService.resetWorld()
		BloodCampService.resetWorld()
		SecretsService.reset()
		LeapMenuService.reset()
		ArchitectDraftService.reset()
		AutoGfsService.reset()
		RunSplitsService.resetWorld()
		AutoRequeueService.reset()
		RagnarockService.reset()
		MageBeamService.reset()
		TerracottaTimerService.resetWorld()
		AutoGyroService.reset()
		VanillaClickController.clear()
		LividSolverService.resetWorld()
		F7HubService.resetWorld()
	}
}
