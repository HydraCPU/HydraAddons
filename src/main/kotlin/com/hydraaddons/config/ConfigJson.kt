package com.hydraaddons.config

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.hydraaddons.module.HudPosition
import com.hydraaddons.ModuleRegistry
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec

internal class NewerConfigSchema(val version: String) : IllegalArgumentException("Unsupported configuration version $version")

internal object ConfigJson {
	private const val SCHEMA_VERSION = 1
	private val gson = GsonBuilder().setPrettyPrinting().create()

	fun decode(text: String, excludeModules: Set<String> = emptySet()): Map<ModuleState, ModuleState> =
		decode(JsonParser.parseString(text).asJsonObject, excludeModules)

	fun decode(original: ByteArray, excludeModules: Set<String> = emptySet()): Map<ModuleState, ModuleState> =
		decode(parse(original), excludeModules)

	fun readActiveConfig(original: ByteArray): String? = try {
		parse(original).get("activeConfig")?.takeIf {
			it.isJsonPrimitive && it.asJsonPrimitive.isString
		}?.asString
	} catch (_: Exception) {
		null
	}

	private fun parse(original: ByteArray): JsonObject =
		JsonParser.parseString(original.decodeToString(throwOnInvalidSequence = true)).asJsonObject

	private fun decode(root: JsonObject, excludeModules: Set<String> = emptySet()): Map<ModuleState, ModuleState> {
		newerVersion(root)?.let { throw NewerConfigSchema(it) }
		val modules = requireNotNull(root.getAsJsonObject("modules"))
		val updates = mutableMapOf<ModuleState, ModuleState>()
		for (state in ModuleRegistry.allStates()) {
			if (state.module.id in excludeModules) continue
			val module = modules.getAsJsonObject(state.module.id) ?: continue
			val enabled = module.get("enabled")?.takeUnless { it.isJsonNull }?.let(::boolean) ?: state.module.defaultEnabled
			val settings = module.get("settings")?.takeUnless { it.isJsonNull }?.asJsonObject
			val saved = ModuleState(state.module)
			saved.setEnabled(enabled)
			saved.bind(
				module.get("bindKey")?.takeUnless { it.isJsonNull }?.let(::exactInt) ?: 0,
				module.get("holdBind")?.takeUnless { it.isJsonNull }?.let(::boolean) ?: false,
			)
			for (spec in state.module.settings) {
				val raw = settings?.get(spec.id) ?: continue
				if (raw.isJsonNull) continue
				saved.setValue(spec.id, decodeValue(spec, raw))
			}
			updates[state] = saved
		}
		return updates
	}

	fun readForSave(original: ByteArray, excludeModules: Set<String> = emptySet()): JsonObject? = try {
		val root = parse(original)
		decode(root, excludeModules)
		root
	} catch (error: NewerConfigSchema) {
		throw error
	} catch (_: Exception) {
		null
	}

	private fun newerVersion(root: JsonObject): String? = root.get("schemaVersion")?.takeIf {
		it.isJsonPrimitive && it.asJsonPrimitive.isNumber && it.asDouble > SCHEMA_VERSION
	}?.asString

	private fun boolean(value: JsonElement): Boolean {
		require(value.asJsonPrimitive.isBoolean)
		return value.asBoolean
	}

	private fun exactInt(value: JsonElement): Int {
		require(value.isJsonPrimitive && value.asJsonPrimitive.isNumber)
		val number = value.asDouble
		require(number.isFinite() && Math.rint(number) == number && number in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble())
		return value.asLong.toInt()
	}

	private fun decodeValue(spec: SettingSpec, raw: JsonElement): Any = when (spec) {
		is SettingSpec.Position -> {
			val obj = raw.asJsonObject
			val x = requireNotNull(obj.get("x"))
			val y = requireNotNull(obj.get("y"))
			HudPosition(exactInt(x), exactInt(y))
		}
		is SettingSpec.Color -> exactInt(raw)
		is SettingSpec.Toggle -> boolean(raw)
		is SettingSpec.Range -> {
			val pair = raw.asJsonArray
			require(pair.size() == 2)
			exactInt(pair[0])..exactInt(pair[1])
		}
		is SettingSpec.Dropdown, is SettingSpec.Keybind -> exactInt(raw)
		else -> {
			require(raw.isJsonPrimitive && raw.asJsonPrimitive.isNumber && raw.asDouble.isFinite())
			raw.asNumber
		}
	}

	fun encode(
		existing: JsonObject? = null,
		excludeModules: Set<String> = emptySet(),
		activeConfig: String? = null,
	): String {
		val root = existing?.deepCopy() ?: JsonObject()
		val modules = root.get("modules") as? JsonObject ?: JsonObject()
		for (state in ModuleRegistry.allStates()) {
			if (state.module.id in excludeModules) continue
			val module = modules.get(state.module.id) as? JsonObject ?: JsonObject()
			if (!state.module.settingsOnly) {
				module.addProperty("enabled", state.configuredEnabled)
				module.addProperty("bindKey", state.bindKey)
				module.addProperty("holdBind", state.holdBind)
			}
			val settings = module.get("settings") as? JsonObject ?: JsonObject()
			for ((id, value) in state.snapshot()) {
				val stored = if (value is IntRange) listOf(value.first, value.last) else value
				val encoded = gson.toJsonTree(stored)
				val original = settings.get(id)
				if (original is JsonObject && encoded is JsonObject) {
					for ((key, field) in encoded.entrySet()) original.add(key, field)
				} else settings.add(id, encoded)
			}
			module.add("settings", settings)
			modules.add(state.module.id, module)
		}
		return gson.toJson(root.apply {
			addProperty("schemaVersion", SCHEMA_VERSION)
			if (activeConfig != null) addProperty("activeConfig", activeConfig)
			add("modules", modules)
		})
	}

	fun encodeDefaults(excludeModules: Set<String> = emptySet()): String {
		val root = JsonObject()
		val modules = JsonObject()
		for (state in ModuleRegistry.allStates()) {
			if (state.module.id in excludeModules) continue
			val fresh = ModuleState(state.module)
			val module = JsonObject()
			if (!fresh.module.settingsOnly) {
				module.addProperty("enabled", fresh.configuredEnabled)
				module.addProperty("bindKey", fresh.bindKey)
				module.addProperty("holdBind", fresh.holdBind)
			}
			val settings = JsonObject()
			for ((id, value) in fresh.snapshot()) {
				val stored = if (value is IntRange) listOf(value.first, value.last) else value
				settings.add(id, gson.toJsonTree(stored))
			}
			module.add("settings", settings)
			modules.add(fresh.module.id, module)
		}
		return gson.toJson(root.apply {
			addProperty("schemaVersion", SCHEMA_VERSION)
			add("modules", modules)
		})
	}
}
