package com.hydraaddons.gui

data class HudPanel(val visible: Boolean, val json: String)

interface HudPanelSource {
	val panel: HudPanel
}
