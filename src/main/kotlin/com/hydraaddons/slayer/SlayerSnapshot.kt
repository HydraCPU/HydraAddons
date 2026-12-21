package com.hydraaddons.slayer

import java.util.UUID

data class SlayerSnapshot(
	val targets: Map<Int, UUID> = emptyMap(),
	val hidden: Set<UUID> = emptySet(),
	val tracerTargets: Map<Int, UUID> = emptyMap(),
	val targetRoles: Map<Int, SlayerRole> = emptyMap(),
)
