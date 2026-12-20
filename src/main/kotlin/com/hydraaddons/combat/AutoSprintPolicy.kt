package com.hydraaddons.combat

enum class SprintAction {
	NONE,
	PRESS,
	RELEASE,
}

class AutoSprintPolicy {
	var owned = false
		private set

	fun update(enabled: Boolean, allowed: Boolean, keyDown: Boolean): SprintAction {
		if (enabled && allowed) {
			if (keyDown) return SprintAction.NONE
			owned = true
			return SprintAction.PRESS
		}
		if (!owned) return SprintAction.NONE
		owned = false
		return if (keyDown) SprintAction.RELEASE else SprintAction.NONE
	}

	fun cancel(): Boolean {
		val release = owned
		owned = false
		return release
	}
}
