package com.hydraaddons.slayer

enum class EntityKind {
	MOB,
	PLAYER,
	ARMOR_STAND,
	OTHER,
}

data class EntityInfo(
	val kind: EntityKind,
	val customName: String?,
	val isPartyMember: Boolean,
	val isMiniboss: Boolean,
)

data class SlayerFocusSettings(
	val hideMobs: Boolean,
	val hidePlayers: Boolean,
	val hideArmorStands: Boolean,
	val keepPartyVisible: Boolean,
	val keepMinibossesVisible: Boolean,
)
