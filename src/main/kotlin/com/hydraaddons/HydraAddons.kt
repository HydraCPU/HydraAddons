package com.hydraaddons

import com.hydraaddons.config.ConfigManager
import com.hydraaddons.module.ModuleRegistry
import net.fabricmc.api.ModInitializer
import net.fabricmc.loader.api.FabricLoader
import org.slf4j.LoggerFactory

object HydraAddons : ModInitializer {
	const val MOD_ID = "hydraaddons"

	private val LOGGER = LoggerFactory.getLogger(MOD_ID)

	override fun onInitialize() {
		val configFile = FabricLoader.getInstance().configDir.resolve("hydraaddons.json").toFile()
		ConfigManager.load(configFile)
		ConfigManager.save(configFile)
		ModuleRegistry.markChanged()
		LOGGER.info("HydraAddons initialized")
	}
}
