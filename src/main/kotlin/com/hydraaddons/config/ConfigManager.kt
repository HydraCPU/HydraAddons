package com.hydraaddons.config

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.hydraaddons.module.ModuleRegistry
import org.slf4j.LoggerFactory
import java.io.File

object ConfigManager {
	private val LOGGER = LoggerFactory.getLogger("hydraaddons")
	private val GSON = GsonBuilder().setPrettyPrinting().create()

	fun load(file: File) {
		if (!file.isFile) return
		try {
			val root = JsonParser.parseString(file.readText()).asJsonObject
			val modules = root.getAsJsonObject("modules") ?: return
			for (state in ModuleRegistry.allStates()) {
				val moduleJson = modules.getAsJsonObject(state.module.id) ?: continue
				val enabled = moduleJson.get("enabled")?.asBoolean ?: state.module.defaultEnabled
				val stored = mutableMapOf<String, Any>()
				val settings = moduleJson.getAsJsonObject("settings")
				if (settings != null) {
					for ((key, value) in settings.entrySet()) {
						val primitive = value.asJsonPrimitive
						when {
							primitive.isBoolean -> stored[key] = primitive.asBoolean
							primitive.isNumber -> stored[key] = primitive.asNumber
							primitive.isString -> stored[key] = primitive.asString
						}
					}
				}
				state.load(enabled, stored)
			}
			ModuleRegistry.markChanged()
		} catch (error: Exception) {
			LOGGER.warn("Failed to read config: {}", error.message)
		}
	}

	fun save(file: File) {
		try {
			val root = JsonObject()
			val modules = JsonObject()
			for (state in ModuleRegistry.allStates()) {
				val moduleJson = JsonObject()
				moduleJson.addProperty("enabled", state.enabled)
				val settings = JsonObject()
				for (spec in state.module.settings) {
					val value = state.snapshot()[spec.id]
					when (value) {
						is Boolean -> settings.addProperty(spec.id, value)
						is Number -> settings.addProperty(spec.id, value)
						is String -> settings.addProperty(spec.id, value)
					}
				}
				moduleJson.add("settings", settings)
				modules.add(state.module.id, moduleJson)
			}
			root.add("modules", modules)
			file.parentFile?.mkdirs()
			file.writeText(GSON.toJson(root))
		} catch (error: Exception) {
			LOGGER.warn("Failed to save config: {}", error.message)
		}
	}
}
