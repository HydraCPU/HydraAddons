package com.hydraaddons.gui

class MenuFocus {
	var open = false
		private set
	var paused = false
		private set
	private var focused = true
	private var openRequested = false

	val acceptsInput get() = open && focused

	fun requestOpen() {
		if (!open) openRequested = true
	}

	fun consumeOpenRequest(): Boolean {
		val requested = openRequested
		openRequested = false
		return requested
	}

	fun setOpen(value: Boolean) {
		openRequested = false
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
