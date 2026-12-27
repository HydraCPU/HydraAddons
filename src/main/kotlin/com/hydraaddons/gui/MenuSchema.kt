package com.hydraaddons.gui

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.hydraaddons.dungeon.DungeonSection
import com.hydraaddons.module.Category
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import com.hydraaddons.slayer.general.SlayerVisibility

internal object MenuSchema {
	fun encode(
		states: Map<String, ModuleState>,
		bindConflicts: Map<Int, String> = emptyMap(),
		activeConfig: String = "",
		configs: List<String> = emptyList(),
		configNotice: String = "",
		configNoticeError: Boolean = false,
		configNoticeSeq: Int = 0,
	): String {
		val root = JsonObject()
		root.add("categories", categories(states))
		root.add("modules", JsonArray().apply {
			for (state in states.values) add(moduleJson(state, bindConflicts))
		})
		root.addProperty("activeConfig", activeConfig)
		root.add("configs", JsonArray().apply {
			for (name in configs) add(name)
		})
		if (configNoticeSeq > 0 && configNotice.isNotEmpty()) {
			root.addProperty("configNotice", configNotice)
			root.addProperty("configNoticeError", configNoticeError)
			root.addProperty("configNoticeSeq", configNoticeSeq)
		}
		return root.toString()
	}

	private fun categories(states: Map<String, ModuleState>): JsonArray {
		val categories = JsonArray()
		for (category in Category.entries) {
			val item = JsonObject()
			item.addProperty("id", category.name)
			item.addProperty("name", category.displayName)
			item.addProperty("icon", category.iconName)
			if (category == Category.SLAYERS) {
				val sections = JsonArray()
				for (section in states[SlayerVisibility.ID]?.let(SlayerVisibility::visibleSections).orEmpty()) {
					val tab = JsonObject()
					tab.addProperty("id", section.name)
					tab.addProperty("name", section.displayName)
					sections.add(tab)
				}
				item.add("sections", sections)
			} else if (category == Category.DUNGEONS) {
				val sections = JsonArray()
				for (section in DungeonSection.entries) {
					val tab = JsonObject()
					tab.addProperty("id", section.name)
					tab.addProperty("name", section.displayName)
					sections.add(tab)
				}
				item.add("sections", sections)
			}
			categories.add(item)
		}
		return categories
	}

	private fun moduleJson(state: ModuleState, bindConflicts: Map<Int, String>): JsonObject {
		val module = state.module
		val item = JsonObject()
		item.addProperty("id", module.id)
		item.addProperty("name", module.name)
		item.addProperty("description", module.description)
		item.addProperty("category", module.category.name)
		module.section?.let { item.addProperty("section", it) }
		item.addProperty("settingsOnly", module.settingsOnly)
		val menuKey = GuiModule.OPEN.takeIf { module.id == GuiModule.ID }
		menuKey?.let { item.addProperty("menuKey", it) }
		item.addProperty("enabled", state.configuredEnabled)
		val bindKey = menuKey?.let(state::int) ?: state.bindKey
		item.addProperty("bindKey", bindKey)
		if (bindKey > 0) bindConflicts[bindKey]?.let { item.addProperty("bindConflict", it) }
		item.addProperty("holdBind", state.holdBind)
		item.addProperty("supportsHoldBind", module.supportsHoldBind)
		val settingsJson = JsonArray()
		for (spec in module.settings) {
			if (spec.id != menuKey) settingsJson.add(settingJson(state, spec))
		}
		item.add("settings", settingsJson)
		return item
	}

	private fun settingJson(state: ModuleState, spec: SettingSpec): JsonObject {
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
			is SettingSpec.Range -> {
				val range = state.range(spec.id)
				s.addProperty("value", range.first)
				s.addProperty("upper", range.last)
				s.addProperty("quadratic", spec.quadratic)
				s.addProperty("min", spec.bounds.first)
				s.addProperty("max", spec.bounds.last)
				s.addProperty("step", spec.step)
				s.addProperty("unit", spec.unit)
			}
			is SettingSpec.Dropdown -> {
				s.addProperty("value", state.int(spec.id))
				val options = JsonArray()
				spec.options.forEach { options.add(it) }
				s.add("options", options)
			}
			is SettingSpec.Position -> Unit
			is SettingSpec.Color, is SettingSpec.Keybind -> s.addProperty("value", state.int(spec.id))
		}
		return s
	}
}
