package com.hydraaddons.client

import com.hydraaddons.gui.GuiController
import com.hydraaddons.slayer.SlayerAlertsService
import com.hydraaddons.slayer.SlayerAutoSwapService
import com.hydraaddons.slayer.SlayerFocusService
import com.hydraaddons.slayer.SlayerTracker
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import org.slf4j.LoggerFactory

object HydraAddonsClient : ClientModInitializer {
	override fun onInitializeClient() {
		val configFile = FabricLoader.getInstance().configDir.resolve("hydraaddons.json").toFile()
		GuiController.configure(configFile)
		ClientReceiveMessageEvents.GAME.register { message, overlay ->
			if (overlay) {
				SlayerAutoSwapService.actionBar(message.string)
			} else {
				val text = message.string
				SlayerFocusService.receive(text)
				SlayerAlertsService.receive(text)
				SlayerAutoSwapService.systemMessage(text)
			}
		}
		ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register { _, _ -> SlayerTracker.clear() }
		ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
			SlayerTracker.clear()
			SlayerFocusService.clearParty()
		}
		LoggerFactory.getLogger("hydraaddons").info("HydraAddons client initialized")
	}
}
