package com.hydraaddons.gui

import com.hydraaddons.module.ModuleRegistry

internal object MenuEvents {
	fun apply(events: String, close: () -> Unit): Boolean {
		var changed = false
		for (line in events.split('\n')) {
			if (line.isEmpty()) continue
			val parts = line.split('|')
			when (parts[0]) {
				"bind" -> if (parts.size == 4) {
					val key = parts[3].toIntOrNull() ?: continue
					if (ModuleRegistry.bind(parts[1], key, parts[2] == "1")) changed = true
				}
				"toggle" -> if (parts.size >= 4) {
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
				"value" -> if (parts.size >= 4) {
					val raw: Any = when {
						parts[3] == "true" -> true
						parts[3] == "false" -> false
						else -> parts[3].toIntOrNull() ?: parts[3].toDoubleOrNull() ?: parts[3]
					}
					if (ModuleRegistry.setValue(parts[1], parts[2], raw)) changed = true
				}
				"close" -> close()
			}
		}
		return changed
	}
}
