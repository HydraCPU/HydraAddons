package com.hydraaddons.gui

class MenuFocus {
	var open = false
		private set
	var paused = false
		private set
	private var focused = true

	val acceptsInput get() = open && focused

	fun setOpen(value: Boolean) {
		open = value
		focused = true
		paused = false
	}

	fun update(active: Boolean): Boolean {
		if (!open || focused == active) return false
		focused = active
		if (active) paused = false
		return true
	}

	fun requestAutoPause(): Boolean {
		paused = open && !focused
		return paused
	}
}
