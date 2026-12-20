package com.hydraaddons.combat

object AutoSprintPolicy {
	inline fun requested(manual: Boolean, enabled: Boolean, allowed: () -> Boolean): Boolean =
		manual || (enabled && allowed())
}
