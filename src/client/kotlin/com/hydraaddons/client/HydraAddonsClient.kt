package com.hydraaddons.client

import com.hydraaddons.combat.AutoClickerService
import com.hydraaddons.dungeon.ArchitectDraftService
import com.hydraaddons.dungeon.AutoGfsService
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
import com.hydraaddons.dungeon.MageBeamService
import com.hydraaddons.dungeon.MaskTimersService
import com.hydraaddons.dungeon.PartyHelperService
import com.hydraaddons.dungeon.RagnarockService
import com.hydraaddons.dungeon.RoomAlertsService
import com.hydraaddons.dungeon.RunSplitsService
import com.hydraaddons.dungeon.ScoreAlertsService
import com.hydraaddons.dungeon.SecretsService
import com.hydraaddons.dungeon.StarMobEspService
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
		AutoClickerService.stop()
		SlayerAutoSwapService.cancelPending()
		BeaconAssistService.cancelPending()
		BloodCampService.cancelAuto()
	}

	override fun onFocusLost() {
		AutoClickerService.stop()
		SlayerAutoSwapService.cancelPending()
		BeaconAssistService.cancelPending()
		BloodCampService.cancelAuto()
	}

	override fun onInitializeClient() {
		val configFile = FabricLoader.getInstance().configDir.resolve("hydraaddons.json").toFile()
		val alerts = HudAlertSource { now ->
			combineAlerts(
				combineAlerts(BeaconAlertService.current(now), SlayerAlertsService.current(now)),
				ScoreAlertsService.current(now),
			)
		}
		var lastInfo: HudPanel? = null
		var lastStage: HudPanel? = null
		var lastDungeon: HudPanel? = null
		var lastMasks: HudPanel? = null
		var lastChestProfit: HudPanel? = null
		var lastBloodCamp: HudPanel? = null
		var lastSecrets: HudPanel? = null
		var lastRunSplits: HudPanel? = null
		var cachedPanels = HudPanel(false, """{"panels":[]}""")
		val panels = object : HudPanelSource {
			override val panel: HudPanel
				get() {
					val info = SlayerInfoService.panel
					val stage = StageInfoService.panel
					val dungeon = DungeonMapService.panel
					val masks = MaskTimersService.panel
					val chestProfit = ChestProfitService.panel
					val bloodCamp = BloodCampService.panel
					val secrets = SecretsService.panel
					val runSplits = RunSplitsService.panel
					if (info !== lastInfo || stage !== lastStage || dungeon !== lastDungeon || masks !== lastMasks ||
						chestProfit !== lastChestProfit || bloodCamp !== lastBloodCamp || secrets !== lastSecrets ||
						runSplits !== lastRunSplits) {
						lastInfo = info
						lastStage = stage
						lastDungeon = dungeon
						lastMasks = masks
						lastChestProfit = chestProfit
						lastBloodCamp = bloodCamp
						lastSecrets = secrets
						lastRunSplits = runSplits
						cachedPanels = HudPanel(
							info.visible || stage.visible || dungeon.visible || masks.visible ||
								chestProfit.visible || bloodCamp.visible || secrets.visible || runSplits.visible,
							"""{"panels":[${info.json},${stage.json},${dungeon.json},${masks.json},${chestProfit.json},${bloodCamp.json},${secrets.json},${runSplits.json}]}""",
						)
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
		PuzzleSolversService.reset()
		StarMobEspService.reset()
		DoorKeysService.reset()
		RoomAlertsService.reset()
		ScoreAlertsService.reset()
		IHateDoorsService.reset()
		BreakerHelperService.reset()
		ChestProfitService.reset()
		DungeonAbilitiesService.reset()
		MaskTimersService.reset()
		BloodCampService.reset()
		SecretsService.reset()
		LeapMenuService.reset()
		ArchitectDraftService.reset()
		AutoGfsService.reset()
		RunSplitsService.reset()
		AutoRequeueService.reset()
		RagnarockService.reset()
		MageBeamService.reset()
	}
}
