package com.hydraaddons.slayer.tarantula

class CocoonScanSchedule {
	private var encounter: Long? = null
	private var idleTicks = 0

	fun clear() {
		encounter = null
		idleTicks = 0
	}

	fun due(current: Long?, active: Boolean): Boolean {
		if (!active && current == encounter && idleTicks > 0) {
			idleTicks--
			return false
		}
		encounter = current
		idleTicks = 2
		return true
	}
}
