package com.hydraaddons.slayer

import java.util.UUID

data class SlayerEspTarget(val uuid: UUID, val role: SlayerRole)

data class SlayerSnapshot(
	val targets: Map<Int, SlayerEspTarget> = emptyMap(),
	val hidden: Set<UUID> = emptySet(),
	val tracerTargets: Map<Int, SlayerEspTarget> = emptyMap(),
)
