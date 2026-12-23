package com.hydraaddons.slayer

import com.hydraaddons.slayer.general.SlayerVisibilityPolicy

object SlayerBossScope {
	const val OWN_RADIUS = SlayerVisibilityPolicy.RADIUS
	const val OWN_RADIUS_SQUARED = SlayerVisibilityPolicy.RADIUS_SQUARED
	const val OTHER_RADIUS = 10.0
	const val OTHER_RADIUS_SQUARED = OTHER_RADIUS * OTHER_RADIUS

	fun allows(isOwned: Boolean, distanceSquared: Double, isActive: Boolean): Boolean =
		if (isOwned) distanceSquared <= OWN_RADIUS_SQUARED
		else distanceSquared <= OTHER_RADIUS_SQUARED && isActive
}
