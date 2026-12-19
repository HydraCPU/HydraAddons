package com.hydraaddons.client

import com.hydraaddons.gui.GuiController
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.loader.api.FabricLoader
import org.slf4j.LoggerFactory

object HydraAddonsClient : ClientModInitializer {
	override fun onInitializeClient() {
		val configFile = FabricLoader.getInstance().configDir.resolve("hydraaddons.json").toFile()
		GuiController.configure(configFile)
		LoggerFactory.getLogger("hydraaddons").info("HydraAddons client initialized")
	}
}
