package com.hydraaddons.gui

object MouseBinding {
	private const val FIRST_MOUSE_KEY = 1001

	fun key(button: Int): Int = if (button in 2..7) FIRST_MOUSE_KEY + button else 0

	fun button(key: Int): Int? = (key - FIRST_MOUSE_KEY).takeIf { it in 2..7 }
}
