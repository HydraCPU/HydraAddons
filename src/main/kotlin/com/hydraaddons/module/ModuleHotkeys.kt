package com.hydraaddons.module

class ModuleHotkeys(
	private val states: Collection<ModuleState>,
	private val onToggle: () -> Unit,
) {
	private val pressed = mutableSetOf<Int>()

	fun isPressed(key: Int) = key in pressed

	fun press(key: Int): Boolean {
		if (key <= 0 || states.none { it.bindKey == key }) return false
		if (!pressed.add(key)) return true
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

	fun release(key: Int): Boolean {
		if (!pressed.remove(key)) return false
		for (state in states) {
			if (state.bindKey == key) state.held = false
		}
		return true
	}

	fun reset() {
		if (pressed.isEmpty()) return
		pressed.clear()
		for (state in states) state.held = false
	}
}
