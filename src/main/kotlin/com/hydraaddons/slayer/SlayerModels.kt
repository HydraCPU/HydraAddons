package com.hydraaddons.slayer

enum class EntityKind {
	MOB,
	PLAYER,
	ARMOR_STAND,
	OTHER,
}

enum class SlayerRole {
	OTHER, BOSS, MINIBOSS, MECHANIC,
}

data class SlayerTarget(
	val role: SlayerRole,
	val bossName: String?,
	val owner: String?,
	val standCount: Int,
)

data class SlayerFocusSettings(
	val hideMobs: Boolean,
	val hidePlayers: Boolean,
	val hideArmorStands: Boolean,
	val keepPartyVisible: Boolean,
	val keepMinibossesVisible: Boolean,
)
