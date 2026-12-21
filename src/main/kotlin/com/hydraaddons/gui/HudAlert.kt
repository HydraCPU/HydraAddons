package com.hydraaddons.gui

interface HudAlert {
	val text: String
	fun opacity(now: Long): Float
}

fun interface HudAlertSource {
	fun current(now: Long): HudAlert?
}
