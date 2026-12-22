package com.hydraaddons.module

data class HudPosition(val x: Int, val y: Int) {
	fun bounded() = HudPosition(x.coerceIn(0, 10000), y.coerceIn(0, 10000))
}
