package com.hydraaddons.gui

interface HudAlert {
	val text: String
	fun opacity(now: Long): Float
}

fun interface HudAlertSource {
	fun current(now: Long): HudAlert?
}

fun combineAlerts(first: HudAlert?, second: HudAlert?): HudAlert? = when {
	first == null -> second
	second == null -> first
	else -> object : HudAlert {
		override val text = "${first.text}\n${second.text}"
		override fun opacity(now: Long) = maxOf(first.opacity(now), second.opacity(now))
	}
}
