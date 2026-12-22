package com.hydraaddons.slayer.general

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.module.ModuleState
import com.hydraaddons.slayer.EntityKind
import com.hydraaddons.slayer.SlayerFocusSettings
import com.hydraaddons.slayer.SlayerRole
import com.hydraaddons.slayer.SlayerTarget
import com.hydraaddons.slayer.SlayerTracker
import com.hydraaddons.slayer.SlayerEncounterService
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.AbstractClientPlayer
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.decoration.ArmorStand
import org.slf4j.LoggerFactory
import java.util.UUID

object SlayerFocusService {
	private val state = requireNotNull(ModuleRegistry.state(SlayerFocusModule.ID))
	private val slots = EquipmentSlot.entries.toTypedArray()

	private val party = SlayerParty()
	private val logger = LoggerFactory.getLogger("hydraaddons")
	private var lastStatus = ""

	fun receive(message: String, now: Long) {
		party.receive(message)
		if (SlayerEncounterService.announced(now) != null && message.contains("SLAYER BOSS!")) lastStatus = ""
	}

	fun clear() {
		lastStatus = ""
	}

	fun clearParty() = party.clear()

	private fun report(status: String, candidates: Int, count: Int) {
		if (status == lastStatus) return
		lastStatus = status
		logger.info("Slayer Focus: {} candidates={} hidden={}", status, candidates, count)
	}

	fun beginTick(): SlayerMechanics? {
		if (!state.enabled) return null
		return SlayerEncounterService.mechanics()
	}

	fun shouldHideEntity(entity: Entity): Boolean =
		state.enabled && entity !is LocalPlayer && entity.uuid in SlayerTracker.snapshot.hidden

	fun hidden(
		level: ClientLevel,
		player: LocalPlayer,
		roles: Map<Int, SlayerRole>,
		nearby: List<SlayerTarget>,
		mechanics: SlayerMechanics,
	): Set<UUID> {
		if (!SlayerEncounterService.hasMatchingBoss(nearby, player.gameProfile.name())) {
			report("waiting for matching boss", nearby.size, 0)
			return emptySet()
		}
		val settings = settingsOf(state)
		val keepParty = settings.hidePlayers && settings.keepPartyVisible
		val hidden = mutableSetOf<UUID>()
		for (entity in level.entitiesForRendering()) {
			if (entity === player || entity.isPassengerOfSameVehicle(player)) continue
			val kind = classify(entity)
			if (kind == EntityKind.OTHER) continue
			val distance = player.distanceToSqr(entity)
			if (distance > SlayerVisibilityPolicy.RADIUS_SQUARED) continue
			val root = entity.rootVehicle.id
			if (mechanics.protects(root)) continue
			val member = keepParty && entity is AbstractClientPlayer && party.contains(entity.gameProfile.name())
			val role = roles[entity.id] ?: roles[root] ?: standaloneRole(entity, mechanics)
			if (SlayerVisibilityPolicy.shouldHide(kind, role, distance, member, settings)) hidden.add(entity.uuid)
		}
		report(if (hidden.isEmpty()) "no eligible entities" else "active", nearby.size, hidden.size)
		return hidden
	}

	private fun standaloneRole(entity: Entity, mechanics: SlayerMechanics): SlayerRole {
		if (entity !is ArmorStand) return SlayerRole.OTHER
		if (slots.any { !entity.getItemBySlot(it).isEmpty }) return SlayerRole.MECHANIC
		return mechanics.standaloneRole(entity.customName?.string.orEmpty())
	}

	private fun classify(entity: Entity): EntityKind = when {
		entity is ArmorStand -> EntityKind.ARMOR_STAND
		entity is AbstractClientPlayer -> EntityKind.PLAYER
		entity is Mob -> EntityKind.MOB
		else -> EntityKind.OTHER
	}

	private fun settingsOf(state: ModuleState): SlayerFocusSettings = SlayerFocusSettings(
		hideMobs = state.bool(SlayerFocusModule.HIDE_MOBS),
		hidePlayers = state.bool(SlayerFocusModule.HIDE_PLAYERS),
		hideArmorStands = state.bool(SlayerFocusModule.HIDE_ARMOR_STANDS),
		keepPartyVisible = state.bool(SlayerFocusModule.KEEP_PARTY_VISIBLE),
		keepMinibossesVisible = state.bool(SlayerFocusModule.KEEP_MINIBOSSES_VISIBLE),
	)
}
