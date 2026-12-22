package com.hydraaddons.module

class ModuleHotkeys(
	private val states: Collection<ModuleState>,
	private val onToggle: () -> Unit,
) {
	private val pressed = mutableSetOf<Int>()

	fun isPressed(key: Int) = key in pressed

	fun press(key: Int, vanillaReserved: Boolean = false): Boolean {
		if (repeat(key, vanillaReserved)) return true
		if (key <= 0 || vanillaReserved || states.none { it.bindKey == key }) return false
		pressed.add(key)
		for (state in states) {
			if (state.bindKey != key) continue
			if (state.holdBind) {
				state.held = true
			} else {
				state.setEnabled(!state.configuredEnabled)
				onToggle()
			}
		}
		return true
	}

	fun repeat(key: Int, vanillaReserved: Boolean): Boolean {
		if (!isPressed(key)) return false
		if (vanillaReserved) clearHeld(key)
		return true
	}

	fun cancelReservedHolds(isReserved: (Int) -> Boolean) {
		for (key in pressed) {
			if (isReserved(key)) clearHeld(key)
		}
	}

	fun release(key: Int): Boolean {
		if (!pressed.remove(key)) return false
		clearHeld(key)
		return true
	}

	private fun clearHeld(key: Int) {
		for (state in states) {
			if (state.bindKey == key) state.held = false
		}
	}

	fun reset() {
		if (pressed.isEmpty()) return
		pressed.clear()
		for (state in states) state.held = false
	}
}
