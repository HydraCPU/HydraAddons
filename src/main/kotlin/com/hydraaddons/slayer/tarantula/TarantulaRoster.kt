package com.hydraaddons.slayer.tarantula

import com.hydraaddons.slayer.SlayerFamily
import com.hydraaddons.slayer.SlayerRoster

internal val tarantulaRoster = SlayerRoster(
	family = SlayerFamily.TARANTULA,
	bosses = listOf("tarantula broodfather", "conjoined brood"),
	minibosses = listOf(
		"tarantula vermin",
		"tarantula beast",
		"mutant tarantula",
		"primordial jockey",
		"primordial viscount",
	),
)

val TARANTULA_BOSSES: Set<String> = tarantulaRoster.bosses.toSet()
