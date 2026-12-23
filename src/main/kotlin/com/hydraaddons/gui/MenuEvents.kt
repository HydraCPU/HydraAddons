package com.hydraaddons.gui

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.module.HudPosition

interface ConfigEventHandler {
	fun beforeAction(pendingSettingsChanged: Boolean) {}
	fun select(name: String): Boolean
	fun create(name: String, copyCurrent: Boolean): Boolean
	fun rename(oldName: String, newName: String): Boolean
	fun delete(name: String): Boolean
	fun export(name: String): Boolean = false
	fun importFromClipboard(): Boolean = false
}

object MenuEvents {
	fun apply(events: String, close: () -> Unit): Boolean = apply(events, close, null)

	fun apply(events: String, close: () -> Unit, configs: ConfigEventHandler?): Boolean {
		var changed = false
		for (parts in MenuEventCodec.decode(events)) {
			when (parts[0]) {
				"bind" -> if (parts.size == 4) {
					val key = parts[3].toIntOrNull() ?: continue
					if (ModuleRegistry.bind(parts[1], key, parts[2] == "1")) changed = true
				}
				"toggle" -> if (parts.size == 4) {
					if (ModuleRegistry.setEnabled(parts[1], parts[3] == "1")) changed = true
				}
				"position" -> if (parts.size == 5) {
					val x = parts[3].toIntOrNull() ?: continue
					val y = parts[4].toIntOrNull() ?: continue
					if (ModuleRegistry.setValue(parts[1], parts[2], HudPosition(x, y))) changed = true
				}
				"range" -> if (parts.size == 5) {
					val low = parts[3].toIntOrNull() ?: continue
					val high = parts[4].toIntOrNull() ?: continue
					if (ModuleRegistry.setValue(parts[1], parts[2], low..high)) changed = true
				}
				"value" -> if (parts.size == 4) {
					val raw: Any = when {
						parts[3] == "true" -> true
						parts[3] == "false" -> false
						else -> {
							val asInt = parts[3].toIntOrNull()
							if (asInt != null) asInt
							else {
								val asDouble = parts[3].toDoubleOrNull()
								if (asDouble != null && !asDouble.isFinite()) continue
								asDouble ?: parts[3]
							}
						}
					}
					if (ModuleRegistry.setValue(parts[1], parts[2], raw)) changed = true
				}
				"config_select" -> if (parts.size == 4 && configs != null) {
					configs.beforeAction(changed)
					changed = false
					configs.select(parts[3])
				}
				"config_create" -> if (parts.size == 4 && configs != null) {
					configs.beforeAction(changed)
					changed = false
					configs.create(parts[3], parts[1] != "default")
				}
				"config_rename" -> if (parts.size == 4 && configs != null) {
					configs.beforeAction(changed)
					changed = false
					configs.rename(parts[1], parts[3])
				}
				"config_delete" -> if (parts.size == 4 && configs != null) {
					configs.beforeAction(changed)
					changed = false
					configs.delete(parts[3])
				}
				"config_export" -> if (parts.size == 4 && configs != null) {
					configs.beforeAction(changed)
					changed = false
					configs.export(parts[3])
				}
				"config_import" -> if (parts.size == 4 && configs != null) {
					configs.beforeAction(changed)
					changed = false
					configs.importFromClipboard()
				}
				"close" -> if (parts.size == 4) close()
			}
		}
		return changed
	}
}
