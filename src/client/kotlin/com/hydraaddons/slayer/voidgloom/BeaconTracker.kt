package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.slayer.SlayerBossScope
import com.hydraaddons.slayer.SlayerTracker
import com.hydraaddons.slayer.SlayerEncounterService
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.monster.EnderMan
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

object BeaconTracker {
	private const val FOREIGN_ENCOUNTER = -1L
	private val track = BeaconTrack()
	private var encounter: Long? = null

	private fun now() = monotonicMillis()

	fun landedBeacon(allowOther: Boolean = false): BlockPos? =
		track.landed?.takeIf { now() < track.deadline && (track.owned || allowOther) }

	fun clear() {
		track.clear()
		encounter = null
		BeaconAlertService.clear()
		BeaconAssistService.clear()
	}

	fun tick(level: ClientLevel, player: LocalPlayer, playerActive: Boolean = false) {
		val active = BeaconEspService.isEnabled() || BeaconTracerService.isEnabled() ||
			BeaconAlertService.isEnabled() || BeaconAssistService.isEnabled()
		val needOther = BeaconEspService.allowsOtherBosses() || BeaconTracerService.allowsOtherBosses() ||
			BeaconAlertService.allowsOtherBosses() || BeaconAssistService.allowsOtherBosses()
		val current = if (active) {
			SlayerEncounterService.voidgloom() ?: if (needOther) FOREIGN_ENCOUNTER else null
		} else null
		if (current != encounter) {
			track.clear()
			encounter = current
			BeaconAlertService.clear()
			BeaconAssistService.clearBeacon()
		}
		val time = now()
		if (current == null) {
			BeaconAlertService.update(null, time)
			return
		}
		val previous = track.landed
		track.expire(time)
		if (previous != null && track.landed == null) BeaconAssistService.clearBeacon()
		track.landed?.let {
			val chunk = level.chunkSource.getChunkNow(it.x shr 4, it.z shr 4)
			if (chunk?.getBlockState(it)?.block != Blocks.BEACON) {
				track.clear()
				BeaconAssistService.clearBeacon()
			}
			BeaconAlertService.update(landedBeacon(BeaconAlertService.allowsOtherBosses()), time)
			return
		}
		BeaconAlertService.update(null, time)
		track.flying?.let {
			val stand = level.getEntity(it) as? ArmorStand ?: return
			if (isBeacon(stand)) track.move(it, stand.position(), time)
			return
		}
		track.holder?.let {
			val boss = level.getEntity(it) as? EnderMan
			if (boss == null || !boss.isAlive) return track.clear()
			if (boss.carriedBlock?.block == Blocks.BEACON) return
			track.release(time, boss.eyePosition)
		}
		val origin = track.origin
		if (origin != null) findFlight(level, origin, time)
		else findHolder(level, player, needOther, playerActive)
	}

	private fun findHolder(level: ClientLevel, player: LocalPlayer, allowOther: Boolean, playerActive: Boolean) {
		val nearby = level.getEntitiesOfClass(EnderMan::class.java, player.boundingBox.inflate(SlayerBossScope.OWN_RADIUS)) {
			it.isAlive && it.carriedBlock?.block == Blocks.BEACON
		}
		val playerName = player.gameProfile.name()
		var foreignCandidate: Pair<EnderMan, com.hydraaddons.slayer.SlayerTarget>? = null
		var foreignDistance = Double.POSITIVE_INFINITY
		for (boss in nearby) {
			val target = SlayerTracker.ownedBoss(level, boss) ?: continue
			if (track.holdAny(boss.uuid, target, playerName, boss.eyePosition, allowOther = false)) return
			if (allowOther && VoidgloomObservation.any(boss.uuid, target, playerName) != null) {
				val distance = boss.distanceToSqr(player)
				if (SlayerBossScope.allows(isOwned = false, distance, playerActive) && distance < foreignDistance) {
					foreignDistance = distance
					foreignCandidate = boss to target
				}
			}
		}
		foreignCandidate?.let { (boss, target) ->
			track.holdAny(boss.uuid, target, playerName, boss.eyePosition, allowOther = true)
		}
	}

	private fun findFlight(level: ClientLevel, origin: Vec3, time: Long) {
		val diameter = BeaconTrack.LAUNCH_RADIUS * 2
		val radiusSquared = BeaconTrack.LAUNCH_RADIUS * BeaconTrack.LAUNCH_RADIUS
		val area = AABB.ofSize(origin, diameter, diameter, diameter)
		val stands = level.getEntitiesOfClass(ArmorStand::class.java, area) {
			it.tickCount <= 12 && isBeacon(it) && origin.distanceToSqr(it.position()) <= radiusSquared
		}
		if (stands.size > 1) return track.clear()
		val stand = stands.singleOrNull() ?: return
		track.attach(stand.uuid, stand.position(), time)
	}

	private fun isBeacon(stand: ArmorStand) =
		stand.isAlive && stand.getItemBySlot(EquipmentSlot.HEAD).item == Items.BEACON

	fun blockChanged(pos: BlockPos, block: BlockState) {
		if (track.flying == null && pos != track.landed) return
		val beacon = block.block == Blocks.BEACON
		if (beacon || pos == track.landed) {
			val time = now()
			val hadLanded = track.landed != null
			track.block(pos, beacon, time)
			if (hadLanded && track.landed == null) BeaconAssistService.clearBeacon()
			BeaconAlertService.update(landedBeacon(BeaconAlertService.allowsOtherBosses()), time)
		}
	}
}
