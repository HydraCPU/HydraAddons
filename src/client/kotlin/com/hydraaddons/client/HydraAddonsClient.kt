package com.hydraaddons.client

import com.hydraaddons.combat.AutoClickerService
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
	}

	override fun onFocusLost() {
		AutoClickerService.stop()
		SlayerAutoSwapService.cancelPending()
		BeaconAssistService.cancelPending()
	}

	override fun onInitializeClient() {
		val configFile = FabricLoader.getInstance().configDir.resolve("hydraaddons.json").toFile()
		val alerts = HudAlertSource { now ->
			combineAlerts(BeaconAlertService.current(now), SlayerAlertsService.current(now))
		}
		var lastInfo: HudPanel? = null
		var lastStage: HudPanel? = null
		var cachedPanels = HudPanel(false, """{"panels":[]}""")
		val panels = object : HudPanelSource {
			override val panel: HudPanel
				get() {
					val info = SlayerInfoService.panel
					val stage = StageInfoService.panel
					if (info !== lastInfo || stage !== lastStage) {
						lastInfo = info
						lastStage = stage
						cachedPanels = HudPanel(info.visible || stage.visible, """{"panels":[${info.json},${stage.json}]}""")
					}
					return cachedPanels
				}
		}
		GuiController.configure(configFile, this, alerts, panels)
		HydraCommands.register(GuiController::requestOpen)
		ClientTickEvents.START_CLIENT_TICK.register { ForeignBossEvents.beginTick() }
		ClientTickEvents.END_CLIENT_TICK.register { SlayerInfoService.tick() }
		ClientReceiveMessageEvents.GAME.register(SlayerChatPipeline::gameMessage)
		ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register { _, _ ->
			AutoClickerService.stop()
			SlayerTracker.clear()
			SlayerInfoService.pause()
		}
		ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
			AutoClickerService.stop()
			SlayerTracker.clear()
			SlayerFocusService.clearParty()
			SlayerInfoService.disconnect()
		}
		LoggerFactory.getLogger("hydraaddons").info("HydraAddons client initialized")
	}
}
