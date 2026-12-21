package com.hydraaddons.config

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.hydraaddons.gui.HudPosition
import com.hydraaddons.module.ModuleRegistry
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec

internal object ConfigJson {
	private val gson = GsonBuilder().setPrettyPrinting().create()

	fun decode(text: String): Map<ModuleState, ModuleState> {
		val modules = requireNotNull(JsonParser.parseString(text).asJsonObject.getAsJsonObject("modules"))
		val updates = mutableMapOf<ModuleState, ModuleState>()
		for (state in ModuleRegistry.allStates()) {
			val module = modules.getAsJsonObject(state.module.id) ?: continue
			val enabled = module.get("enabled")?.let { boolean(it) } ?: state.module.defaultEnabled
			val settings = module.getAsJsonObject("settings")
			val saved = ModuleState(state.module)
			saved.setEnabled(enabled)
			saved.bind(module.get("bindKey")?.asInt ?: 0, module.get("holdBind")?.let(::boolean) ?: false)
			for (spec in state.module.settings) {
				val raw = settings?.get(spec.id) ?: continue
				saved.setValue(spec.id, decodeValue(spec, raw))
			}
			updates[state] = saved
		}
		return updates
	}

	private fun boolean(value: JsonElement): Boolean {
		require(value.asJsonPrimitive.isBoolean)
		return value.asBoolean
	}

	private fun decodeValue(spec: SettingSpec, raw: JsonElement): Any = when (spec) {
		is SettingSpec.Position -> HudPosition(raw.asJsonObject["x"].asInt, raw.asJsonObject["y"].asInt)
		is SettingSpec.Color -> {
			require(raw.asJsonPrimitive.isNumber && raw.asString.toLongOrNull() != null)
			raw.asNumber
		}
		is SettingSpec.Toggle -> boolean(raw)
		is SettingSpec.Range -> {
			val pair = raw.asJsonArray
			require(pair.size() == 2 && pair.all { it.asJsonPrimitive.isNumber })
			pair[0].asString.toInt()..pair[1].asString.toInt()
		}
		else -> {
			require(raw.asJsonPrimitive.isNumber && raw.asDouble.isFinite())
			raw.asNumber
		}
	}

	fun encode(): String {
		val modules = JsonObject()
		for (state in ModuleRegistry.allStates()) {
			val module = JsonObject()
			if (!state.module.settingsOnly) {
				module.addProperty("enabled", state.configuredEnabled)
				module.addProperty("bindKey", state.bindKey)
				module.addProperty("holdBind", state.holdBind)
			}
			val settings = JsonObject()
			for ((id, value) in state.snapshot()) {
				val stored = if (value is IntRange) listOf(value.first, value.last) else value
				settings.add(id, gson.toJsonTree(stored))
			}
			module.add("settings", settings)
			modules.add(state.module.id, module)
		}
		return gson.toJson(JsonObject().apply { add("modules", modules) })
	}
}
