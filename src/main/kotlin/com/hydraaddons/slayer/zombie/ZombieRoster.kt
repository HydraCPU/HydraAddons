package com.hydraaddons.slayer.zombie

import com.hydraaddons.slayer.SlayerFamily
import com.hydraaddons.slayer.SlayerRoster

internal val zombieRoster = SlayerRoster(
	family = SlayerFamily.REVENANT,
	bosses = listOf("revenant horror", "atoned horror"),
	minibosses = listOf(
		"revenant sycophant",
		"revenant champion",
		"deformed revenant",
		"atoned revenant",
		"atoned champion",
	),
)
