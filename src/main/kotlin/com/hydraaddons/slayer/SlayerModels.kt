package com.hydraaddons.slayer

import com.hydraaddons.slayer.voidgloom.VoidgloomPhase

enum class EntityKind {
	MOB,
	PLAYER,
	ARMOR_STAND,
	OTHER,
}

enum class SlayerRole {
	OTHER, BOSS, MINIBOSS, MECHANIC,
}

enum class SlayerFamily(val displayName: String) {
	REVENANT("Revenant"),
	SVEN("Sven"),
	TARANTULA("Tarantula"),
	VOIDGLOOM("Voidgloom"),
	INFERNO("Inferno"),
	BLOODFIEND("Bloodfiend"),
}

data class SlayerTarget(
	val role: SlayerRole,
	val bossName: String?,
	val owner: String?,
	val standCount: Int,
	val wolfMinion: Boolean = false,
	val nameOffset: Int = 0,
	val ownerStandId: Int? = null,
	val ownershipAmbiguous: Boolean = false,
	val family: SlayerFamily? = null,
	val voidgloomPhase: VoidgloomPhase? = null,
	val voidgloomPhasesConflict: Boolean = false,
	val voidgloomLabel: String? = null,
	val voidgloomStatus: String? = null,
	val voidgloomTier: Int? = null,
)

data class SlayerOwnerLabel(
	val id: Int,
	val owner: String,
	val distanceSquared: Double,
	val otherNameDistanceSquared: Double = Double.POSITIVE_INFINITY,
)

data class SlayerFocusSettings(
	val hideMobs: Boolean,
	val hidePlayers: Boolean,
	val hideArmorStands: Boolean,
	val keepPartyVisible: Boolean,
	val keepMinibossesVisible: Boolean,
)
