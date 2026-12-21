package com.hydraaddons.slayer.wolf

import com.hydraaddons.slayer.SlayerFamily
import com.hydraaddons.slayer.SlayerRoster

internal val wolfRoster = SlayerRoster(
	family = SlayerFamily.SVEN,
	bosses = listOf("sven packmaster", "packmaster soul"),
	minibosses = listOf(
		"pack enforcer",
		"sven follower",
		"sven alpha",
		"follower soul",
		"primal soul",
	),
)
