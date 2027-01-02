package com.hydraaddons.slayer

import com.hydraaddons.slayer.general.SlayerAlertsService
import com.hydraaddons.slayer.general.SlayerEspPolicy
import com.hydraaddons.slayer.general.SlayerEspService
import com.hydraaddons.slayer.general.SlayerFocusService
import com.hydraaddons.slayer.general.SlayerMechanics
import com.hydraaddons.slayer.general.SlayerTracersService
import com.hydraaddons.slayer.general.SlayerVisibilityPolicy
import com.hydraaddons.slayer.tarantula.CocoonEspService
import com.hydraaddons.slayer.voidgloom.BeaconTracker
import com.hydraaddons.slayer.voidgloom.GuardianBeam
import com.hydraaddons.slayer.voidgloom.PlayerActivity
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapService
import com.hydraaddons.slayer.voidgloom.StageInfoService
import com.hydraaddons.slayer.voidgloom.VoidgloomCandidates
import com.hydraaddons.slayer.voidgloom.VoidgloomLaser
import com.hydraaddons.slayer.voidgloom.VoidgloomNametag
import com.hydraaddons.slayer.wolf.SlayerWolves
import com.hydraaddons.util.monotonicMillis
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
import net.minecraft.world.phys.AABB
import java.util.UUID

object SlayerTracker {
	private const val OWNER_SCAN_MARGIN = 16.0
	private val empty = SlayerSnapshot()
	private val activity = PlayerActivity()
	@Volatile var snapshot = empty
		private set

	fun clear() {
		snapshot = empty
		activity.clear()
		SlayerEncounterService.clear()
		SlayerFocusService.clear()
		SlayerAlertsService.clear()
		SlayerAutoSwapService.clear()
		StageInfoService.clear()
		BeaconTracker.clear()
		CocoonEspService.clear()
	}

	fun tick(mc: Minecraft) {
		snapshot = empty
		val level = mc.level ?: return clear()
		val player = mc.player ?: return clear()
		if (!player.isAlive) return clear()
		val playerActive = activity.isActive(
			monotonicMillis(),
			SlayerAutoSwapService.hasPlayerInput(mc),
			player.yRot,
			player.xRot,
		)
		BeaconTracker.tick(level, player, playerActive)
		CocoonEspService.tick(level, player, playerActive)
		val focus = SlayerFocusService.beginTick()
		val esp = SlayerEspService.settings()
		val tracers = SlayerTracersService.selection()
		val swapEncounter = SlayerAutoSwapService.encounter()
		val stageEnabled = StageInfoService.isEnabled()
		val needVoidgloom = swapEncounter != null || stageEnabled
		if (focus == null && esp == null && tracers == null && !needVoidgloom) {
			SlayerAutoSwapService.tick(mc, null, null)
			StageInfoService.tick(mc, null, null, false)
			return
		}
		val ownership = ownerLabels(level, player.boundingBox.inflate(SlayerVisibilityPolicy.RADIUS + OWNER_SCAN_MARGIN))
		val playerName = player.gameProfile.name()
		val wolves = focus?.wolves
		wolves?.retain { level.getEntity(it)?.isAlive == true }
		val targets = mutableMapOf<Int, SlayerEspTarget>()
		val tracerTargets = mutableMapOf<Int, SlayerEspTarget>()
		val roles = mutableMapOf<Int, SlayerRole>()
		val nearby = mutableListOf<SlayerTarget>()
		val swapAllowOther = SlayerAutoSwapService.allowsOtherBosses()
		val stageAllowOther = StageInfoService.allowsOtherBosses()
		val swapCandidates = if (swapEncounter != null) {
			VoidgloomCandidates(playerName, SlayerAutoSwapService.trackedBoss, swapAllowOther)
		} else null
		val stageCandidates = if (stageEnabled) {
			VoidgloomCandidates(playerName, StageInfoService.trackedBoss, stageAllowOther)
		} else null
		val wantsMiniboss = swapEncounter != null && SlayerAutoSwapService.allowsMinibosses()
		val trackedMiniboss = if (wantsMiniboss) SlayerAutoSwapService.trackedMiniboss else null
		var minibossUuid: UUID? = null
		var minibossDistance = Double.POSITIVE_INFINITY
		val beams = if (needVoidgloom) mutableListOf<GuardianBeam>() else null
		for (mob in level.entitiesForRendering()) {
			if (mob !is LivingEntity || (mob !is Mob && mob !is RemotePlayer)) continue
			if (!mob.isAlive) continue
			if (focus != null) trackMechanic(focus, mob)
			if (beams != null && mob is Guardian && mob.hasActiveAttackTarget()) {
				beams.add(GuardianBeam(mob.rootVehicle.id, mob.activeAttackTarget?.rootVehicle?.id, mob.x, mob.y, mob.z))
			}
			val swapEnderman = needVoidgloom && mob is EnderMan
			val distanceSq = if (focus != null || swapEnderman) mob.distanceToSqr(player) else Double.POSITIVE_INFINITY
			val inSlayerRange = distanceSq <= SlayerVisibilityPolicy.RADIUS_SQUARED
			val inFocusRange = focus != null && inSlayerRange
			val inSwapRange = swapEnderman && inSlayerRange
			if (!inFocusRange && !inSwapRange && esp == null && tracers == null) continue
			val name = when (mob) {
				is RemotePlayer -> SlayerEntityResolver.vampireName(mob.gameProfile.name()) ?: continue
				else -> mob.customName?.string
			}
			val target = resolveTarget(level, mob, name)
			if (esp != null && SlayerEspPolicy.shouldHighlight(target.role, esp)) {
				targets[mob.id] = SlayerEspTarget(mob.uuid, target.role)
			}
			if (tracers?.includes(target) == true) tracerTargets[mob.id] = SlayerEspTarget(mob.uuid, target.role)
			val wolfMemory = wolves?.takeIf { mob is Wolf }
			val needsOwner = inFocusRange || (inSwapRange && target.bossName == VoidgloomNametag.BOSS_NAME)
			val focusTarget = if (needsOwner) resolveOwnership(level, mob, target, wolfMemory, ownership) else target
			if (inSwapRange) {
				swapCandidates?.add(mob.uuid, focusTarget, distanceSq)
				stageCandidates?.add(mob.uuid, focusTarget, distanceSq)
				if (wantsMiniboss && distanceSq <= SlayerBossScope.OTHER_RADIUS_SQUARED &&
					target.role == SlayerRole.MINIBOSS && target.family == SlayerFamily.VOIDGLOOM) {
					val keepTracked = mob.uuid == trackedMiniboss
					if (minibossUuid == null || keepTracked || (minibossUuid != trackedMiniboss && distanceSq < minibossDistance)) {
						minibossUuid = mob.uuid
						minibossDistance = distanceSq
					}
				}
			}
			if (!inFocusRange) continue
			val focusRole = updateFocusRole(level, mob, focusTarget, wolfMemory, playerName)
			if (focusRole == SlayerRole.OTHER && focusTarget.role == SlayerRole.OTHER) continue
			for (offset in 0..focusTarget.standCount) roles[mob.id + offset] = focusRole
			if (mob.rootVehicle !== mob) roles.putIfAbsent(mob.rootVehicle.id, focusRole)
			focusTarget.ownerStandId?.let { roles[it] = focusRole }
			if (focusTarget.role == SlayerRole.BOSS) nearby.add(focusTarget)
		}
		val hidden = if (focus != null) {
			SlayerFocusService.hidden(level, player, roles, nearby, focus)
		} else emptySet()
		snapshot = SlayerSnapshot(targets = targets, hidden = hidden, tracerTargets = tracerTargets)
		fun isLaserActive(uuid: UUID?): Boolean {
			if (uuid == null || beams.isNullOrEmpty()) return false
			val bossEntity = level.getEntity(uuid) ?: return false
			return VoidgloomLaser.isActive(
				bossEntity.rootVehicle.id, bossEntity.x, bossEntity.y, bossEntity.z, beams
			)
		}
		val swapUuid = swapCandidates?.selected?.uuid ?: swapCandidates?.missingOwner
		val stageUuid = stageCandidates?.selected?.uuid ?: stageCandidates?.missingOwner ?: StageInfoService.trackedBoss
		val swapLaser = isLaserActive(swapUuid)
		val stageLaser = if (stageUuid == swapUuid) swapLaser else isLaserActive(stageUuid)
		SlayerAutoSwapService.tick(mc, swapEncounter, swapCandidates?.selected, swapCandidates?.missingOwner, swapLaser, minibossUuid)
		StageInfoService.tick(mc, stageCandidates?.selected, stageCandidates?.missingOwner, stageLaser, playerActive)
	}

	private fun trackMechanic(focus: SlayerMechanics, mob: LivingEntity) {
		when (mob) {
			is Wolf -> focus.wolf(mob.rootVehicle.id, mob.isBaby)
			is Guardian -> focus.guardian(mob.rootVehicle.id, mob.activeAttackTarget?.rootVehicle?.id)
			is WitherSkeleton, is ZombifiedPiglin -> focus.demonlordSummon(mob.rootVehicle.id)
		}
	}

	internal fun ownedBoss(level: ClientLevel, mob: LivingEntity, ownership: SlayerOwnerLookup = ownerLabels(level)): SlayerTarget? {
		val name = when (mob) {
			is RemotePlayer -> SlayerEntityResolver.vampireName(mob.gameProfile.name()) ?: return null
			is Mob -> mob.customName?.string
			else -> return null
		}
		val target = resolveTarget(level, mob, name)
		if (target.role != SlayerRole.BOSS) return null
		return resolveOwnership(level, mob, target, null, ownership)
	}

	private fun resolveTarget(level: ClientLevel, mob: LivingEntity, name: String?): SlayerTarget =
		SlayerEntityResolver.resolve(mob.id, name) lookup@{ id ->
			val stand = (level.getEntity(id) as? ArmorStand)?.takeIf { it.isAlive } ?: return@lookup null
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
		ownership: SlayerOwnerLookup,
	): SlayerTarget {
		if (target.ownershipAmbiguous) return target
		val recognized = target.role == SlayerRole.BOSS || target.wolfMinion
		if (!recognized && wolves?.contains(mob.uuid) != true) return target
		val remembered = wolves?.nameAnchor(mob.uuid)?.let { level.getEntity(it) as? ArmorStand }?.takeIf {
			it.isAlive && SlayerEntityResolver.inColumn(it.x - mob.x, it.y - mob.y, it.z - mob.z, mob.bbHeight.toDouble())
		}
		val anchor = if (target.nameOffset > 0) level.getEntity(mob.id + target.nameOffset) ?: mob else remembered ?: mob
		val ownerStand = target.ownerStandId?.let { level.getEntity(it) as? ArmorStand }?.takeIf { it.isAlive }
		val ownStands = mob.id..(mob.id + target.standCount)
		if (ownerStand != null) {
			val distanceSquared = ownerStand.distanceToSqr(anchor)
			val otherNameDistanceSquared = ownership.competingNameDistanceSquared(ownerStand.location(), anchor.id, ownStands, distanceSquared)
			return SlayerEntityResolver.validateLinkedOwner(target, mob.id, distanceSquared, otherNameDistanceSquared)
		}
		if (target.owner != null || (!recognized && remembered == null)) return target
		return SlayerEntityResolver.withNearbyOwner(target, ownership.nearbyOwnerLabels(anchor.location(), ownStands))
	}

	private fun Entity.location() = SlayerLabelLocation(id, position(), boundingBox)

	private fun ownerLabels(level: ClientLevel, coverage: AABB? = null) = SlayerOwnerLookup(coverage) { area ->
		level.getEntitiesOfClass(ArmorStand::class.java, area)
			.mapNotNull { stand -> stand.takeIf { it.isAlive }?.customName?.string?.let { SlayerLabelStand.from(stand.location(), it) } }
	}
}
