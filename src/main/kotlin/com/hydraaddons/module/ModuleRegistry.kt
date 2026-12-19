package com.hydraaddons.module

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.hydraaddons.slayer.SlayerFocusModule

object ModuleRegistry {
	val modules: List<Module> = listOf(SlayerFocusModule.build())
	private val states: Map<String, ModuleState> = modules.associate { it.id to ModuleState(it) }

	@Volatile
	var version: Long = 0L
		private set

	fun state(moduleId: String): ModuleState? = states[moduleId]

	fun allStates(): Collection<ModuleState> = states.values

	fun markChanged() {
		version++
	}

	fun setEnabled(moduleId: String, enabled: Boolean): Boolean {
		val state = states[moduleId] ?: return false
		if (state.enabled == enabled) return false
		state.setEnabled(enabled)
		markChanged()
		return true
	}

	fun setValue(moduleId: String, settingId: String, raw: Any): Boolean {
		val state = states[moduleId] ?: return false
		val changed = state.setValue(settingId, raw)
		if (changed) markChanged()
		return changed
	}

	fun toSchemaJson(): String {
		val root = JsonObject()
		val categories = JsonArray()
		for (category in Category.entries) {
			val item = JsonObject()
			item.addProperty("id", category.name)
			item.addProperty("name", category.displayName)
			item.addProperty("icon", category.iconName)
			categories.add(item)
		}
		root.add("categories", categories)

		val modulesJson = JsonArray()
		for (module in modules) {
			val state = states.getValue(module.id)
			val item = JsonObject()
			item.addProperty("id", module.id)
			item.addProperty("name", module.name)
			item.addProperty("description", module.description)
			item.addProperty("category", module.category.name)
			item.addProperty("enabled", state.enabled)
			val settingsJson = JsonArray()
			for (spec in module.settings) {
				val s = JsonObject()
				s.addProperty("id", spec.id)
				s.addProperty("label", spec.label)
				s.addProperty("type", spec.type.name)
				when (spec) {
					is SettingSpec.Toggle -> s.addProperty("value", state.bool(spec.id))
					is SettingSpec.Slider -> {
						s.addProperty("value", state.number(spec.id))
						s.addProperty("min", spec.min)
						s.addProperty("max", spec.max)
						s.addProperty("step", spec.step)
						s.addProperty("unit", spec.unit)
					}
					is SettingSpec.Dropdown -> {
						s.addProperty("value", state.int(spec.id))
						val options = JsonArray()
						spec.options.forEach { options.add(it) }
						s.add("options", options)
					}
					is SettingSpec.Keybind -> s.addProperty("value", state.int(spec.id))
				}
				settingsJson.add(s)
			}
			item.add("settings", settingsJson)
			modulesJson.add(item)
		}
		root.add("modules", modulesJson)
		return root.toString()
	}
}
