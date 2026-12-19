package com.hydraaddons

import net.fabricmc.api.ModInitializer
import org.slf4j.LoggerFactory

object HydraAddons : ModInitializer {
	const val MOD_ID = "hydraaddons"

	private val LOGGER = LoggerFactory.getLogger(MOD_ID)

	override fun onInitialize() {
		LOGGER.info("HydraAddons initialized")
	}
}
