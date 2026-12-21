package com.hydraaddons.slayer

import com.hydraaddons.slayer.general.SlayerAlertsService
import com.hydraaddons.slayer.general.SlayerEspPolicy
import com.hydraaddons.slayer.general.SlayerEspService
import com.hydraaddons.slayer.general.SlayerFocusService
import com.hydraaddons.slayer.general.SlayerMechanics
import com.hydraaddons.slayer.general.SlayerTracersService
import com.hydraaddons.slayer.general.SlayerVisibilityPolicy
import com.hydraaddons.slayer.tarantula.CocoonEspService
import com.hydraaddons.slayer.voidgloom.BeaconEspService
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapService
import com.hydraaddons.slayer.voidgloom.VoidgloomCandidates
import com.hydraaddons.slayer.voidgloom.VoidgloomNametag
import com.hydraaddons.slayer.wolf.SlayerWolves
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.RemotePlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.animal.wolf.Wolf
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.monster.EnderMan
import net.minecraft.world.entity.monster.Guardian
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin
import java.util.UUID
import kotlin.math.sqrt

object SlayerTracker {
	private val empty = SlayerSnapshot()
	@Volatile var snapshot = empty
		private set

	fun clear() {
		snapshot = empty
		SlayerFocusService.clear()
		SlayerAlertsService.clear()
		SlayerAutoSwapService.clear()
		BeaconEspService.clear()
		CocoonEspService.clear()
	}

	fun tick(mc: Minecraft) {
		snapshot = empty
		val level = mc.level ?: return clear()
		val player = mc.player ?: return clear()
		if (!player.isAlive) return clear()
		BeaconEspService.tick(level, player)
		CocoonEspService.tick(level, player)
		val focus = SlayerFocusService.beginTick()
		val esp = SlayerEspService.settings()
		val tracers = SlayerTracersService.selection()
		val swapEncounter = SlayerAutoSwapService.encounter()
		if (focus == null && esp == null && tracers == null && swapEncounter == null) {
			SlayerAutoSwapService.tick(mc, null, null)
			return
		}
		val playerName = player.gameProfile.name()
		val wolves = focus?.wolves
		wolves?.retain { level.getEntity(it)?.isAlive == true }
		val targets = mutableMapOf<Int, UUID>()
		val targetRoles = mutableMapOf<Int, SlayerRole>()
		val tracerTargets = mutableMapOf<Int, UUID>()
		val roles = mutableMapOf<Int, SlayerRole>()
		val nearby = mutableListOf<SlayerTarget>()
		val candidates = swapEncounter?.let { VoidgloomCandidates(playerName, SlayerAutoSwapService.trackedBoss) }
		for (mob in level.entitiesForRendering()) {
			if (mob !is LivingEntity || (mob !is Mob && mob !is RemotePlayer)) continue
			if (!mob.isAlive) continue
			if (focus != null) trackMechanic(focus, mob)
			val swapEnderman = swapEncounter != null && mob is EnderMan
			val inSlayerRange = (focus != null || swapEnderman) && mob.distanceToSqr(player) <= SlayerVisibilityPolicy.RADIUS_SQUARED
			val inFocusRange = focus != null && inSlayerRange
			val inSwapRange = swapEnderman && inSlayerRange
			if (!inFocusRange && !inSwapRange && esp == null && tracers == null) continue
			val name = when (mob) {
				is RemotePlayer -> SlayerEntityResolver.vampireName(mob.gameProfile.name()) ?: continue
				else -> mob.customName?.string
			}
			val target = resolveTarget(level, mob, name)
			if (esp != null && SlayerEspPolicy.shouldHighlight(target.role, esp)) {
				targets[mob.id] = mob.uuid
				targetRoles[mob.id] = target.role
			}
			if (tracers?.includes(target) == true) tracerTargets[mob.id] = mob.uuid
			val wolfMemory = wolves?.takeIf { mob is Wolf }
			val needsOwner = inFocusRange || (inSwapRange && target.bossName == VoidgloomNametag.BOSS_NAME)
			val focusTarget = if (needsOwner) resolveOwnership(level, mob, target, wolfMemory) else target
			if (inSwapRange) candidates?.add(mob.uuid, focusTarget)
			if (!inFocusRange) continue
			val focusRole = updateFocusRole(level, mob, focusTarget, wolfMemory, playerName)
			if (focusRole == SlayerRole.OTHER && focusTarget.role == SlayerRole.OTHER) continue
			for (offset in 0..focusTarget.standCount) roles[mob.id + offset] = focusRole
			focusTarget.ownerStandId?.let { roles[it] = focusRole }
			if (focusTarget.role == SlayerRole.BOSS) nearby.add(focusTarget)
		}
		val hidden = if (focus != null) {
			SlayerFocusService.hidden(level, player, roles, nearby, focus)
		} else emptySet()
		snapshot = SlayerSnapshot(targets = targets, hidden = hidden, tracerTargets = tracerTargets, targetRoles = targetRoles)
		SlayerAutoSwapService.tick(mc, swapEncounter, candidates?.selected, candidates?.missingOwner)
	}

	private fun trackMechanic(focus: SlayerMechanics, mob: LivingEntity) {
		when (mob) {
			is Wolf -> focus.wolf(mob.rootVehicle.id, mob.isBaby)
			is Guardian -> focus.guardian(mob.rootVehicle.id, mob.activeAttackTarget?.rootVehicle?.id)
			is WitherSkeleton, is ZombifiedPiglin -> focus.demonlordSummon(mob.rootVehicle.id)
		}
	}

	internal fun ownedBoss(level: ClientLevel, mob: LivingEntity): SlayerTarget? {
		val name = when (mob) {
			is RemotePlayer -> SlayerEntityResolver.vampireName(mob.gameProfile.name()) ?: return null
			is Mob -> mob.customName?.string
			else -> return null
		}
		val target = resolveTarget(level, mob, name)
		if (target.role != SlayerRole.BOSS) return null
		return resolveOwnership(level, mob, target, null)
	}

	private fun resolveTarget(level: ClientLevel, mob: LivingEntity, name: String?): SlayerTarget =
		SlayerEntityResolver.resolve(mob.id, name) lookup@{ id ->
			val stand = level.getEntity(id) as? ArmorStand ?: return@lookup null
			if (!SlayerEntityResolver.inColumn(stand.x - mob.x, stand.y - mob.y, stand.z - mob.z, mob.bbHeight.toDouble())) {
				return@lookup null
			}
			stand.customName?.string.orEmpty()
		}

	private fun updateFocusRole(
		level: ClientLevel,
		mob: LivingEntity,
		target: SlayerTarget,
		wolves: SlayerWolves?,
		playerName: String,
	): SlayerRole {
		if (wolves == null) return target.role
		val nameAnchor = if (target.wolfMinion && target.nameOffset > 0) {
			level.getEntity(mob.id + target.nameOffset)?.uuid
		} else null
		return wolves.updateAndGetFocusRole(mob.uuid, target, playerName, nameAnchor)
	}

	private fun resolveOwnership(
		level: ClientLevel,
		mob: LivingEntity,
		target: SlayerTarget,
		wolves: SlayerWolves?,
	): SlayerTarget {
		if (target.ownershipAmbiguous) return target
		val recognized = target.role == SlayerRole.BOSS || target.wolfMinion
		if (!recognized && wolves?.contains(mob.uuid) != true) return target
		val remembered = wolves?.nameAnchor(mob.uuid)?.let { level.getEntity(it) as? ArmorStand }?.takeIf {
			it.isAlive && SlayerEntityResolver.inColumn(it.x - mob.x, it.y - mob.y, it.z - mob.z, mob.bbHeight.toDouble())
		}
		val anchor = if (target.nameOffset > 0) level.getEntity(mob.id + target.nameOffset) ?: mob else remembered ?: mob
		val ownerStand = target.ownerStandId?.let { level.getEntity(it) as? ArmorStand }
		if (ownerStand != null) {
			val distanceSquared = ownerStand.distanceToSqr(anchor)
			val otherNameDistanceSquared = competingNameDistanceSquared(level, ownerStand, anchor, distanceSquared)
			return SlayerEntityResolver.validateLinkedOwner(target, mob.id, distanceSquared, otherNameDistanceSquared)
		}
		if (target.owner != null || (!recognized && remembered == null)) return target
		return SlayerEntityResolver.withNearbyOwner(target, nearbyOwnerLabels(level, anchor))
	}

	private fun nearbyOwnerLabels(level: ClientLevel, anchor: Entity): List<SlayerOwnerLabel> =
		level.getEntitiesOfClass(ArmorStand::class.java, anchor.boundingBox.inflate(SlayerEntityResolver.NEARBY_OWNER_RADIUS))
			.mapNotNull { stand ->
				if (stand === anchor || !stand.hasCustomName()) return@mapNotNull null
				val distanceSquared = stand.distanceToSqr(anchor)
				if (distanceSquared !in 0.0..SlayerEntityResolver.NEARBY_OWNER_RADIUS_SQUARED) return@mapNotNull null
				val owner = SlayerEntityResolver.owner(stand.customName?.string.orEmpty()) ?: return@mapNotNull null
				val otherNameDistanceSquared = competingNameDistanceSquared(level, stand, anchor, distanceSquared)
				SlayerOwnerLabel(stand.id, owner, distanceSquared, otherNameDistanceSquared)
			}

	private fun competingNameDistanceSquared(level: ClientLevel, stand: ArmorStand, anchor: Entity, distanceSquared: Double): Double {
		val radius = maxOf(SlayerEntityResolver.NEARBY_OWNER_RADIUS, sqrt(distanceSquared))
		return level.getEntitiesOfClass(ArmorStand::class.java, stand.boundingBox.inflate(radius))
			.asSequence()
			.filter { it !== anchor && it !== stand && it.hasCustomName() }
			.filter {
				val name = it.customName?.string.orEmpty()
				SlayerNames.boss(name) != null || SlayerNames.isWolfMinion(name)
			}
			.minOfOrNull { it.distanceToSqr(stand) } ?: Double.POSITIVE_INFINITY
	}
}
