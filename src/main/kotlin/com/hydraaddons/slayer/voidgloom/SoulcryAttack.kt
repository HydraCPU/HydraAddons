package com.hydraaddons.slayer.voidgloom

class SoulcryAttack {
	private var lastClick: Int? = null

	fun active(
		tick: Int,
		autoClick: Boolean,
		held: Boolean,
		clicked: Boolean,
		usingBow: Boolean = false,
		useHeld: Boolean = false,
		useClicked: Boolean = false,
	): Boolean {
		if (clicked || (usingBow && useClicked)) lastClick = tick
		return autoClick || held || (usingBow && useHeld) || lastClick?.let { tick - it in 0..3 } == true
	}

	fun clear() {
		lastClick = null
	}
}
