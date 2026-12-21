package com.hydraaddons.gui

data class HudPosition(val x: Int, val y: Int) {
	fun bounded() = HudPosition(x.coerceIn(0, 10000), y.coerceIn(0, 10000))
}

data class HudPanel(val visible: Boolean, val json: String)

interface HudPanelSource {
	val panel: HudPanel
}
