package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.module.ModuleRegistry
import com.hydraaddons.slayer.SlayerTracker
import com.hydraaddons.slayer.general.SlayerFocusService
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.monster.EnderMan
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

object BeaconEspService {
	private val state = requireNotNull(ModuleRegistry.state(BeaconEspModule.ID))
	private val track = BeaconTrack()
	private var style: GizmoStyle? = null
	private var styleVersion = -1L
	private var encounter: Long? = null

	private fun now() = System.nanoTime() / 1_000_000L

	fun clear() {
		track.clear()
		encounter = null
	}

	fun tick(level: ClientLevel, player: LocalPlayer) {
		val current = if (state.enabled) SlayerFocusService.voidgloomEncounter() else null
		if (current != encounter) {
			track.clear()
			encounter = current
		}
		if (current == null) return
		val time = now()
		track.expire(time)
		track.landed?.let {
			val chunk = level.chunkSource.getChunkNow(it.x shr 4, it.z shr 4)
			if (chunk?.getBlockState(it)?.block != Blocks.BEACON) track.clear()
			return
		}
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
		else if (player.tickCount % 4 == 0) findHolder(level, player)
	}

	private fun findHolder(level: ClientLevel, player: LocalPlayer) {
		val nearby = level.getEntitiesOfClass(EnderMan::class.java, player.boundingBox.inflate(32.0)) {
			it.isAlive && it.carriedBlock?.block == Blocks.BEACON
		}
		for (boss in nearby) {
			val target = SlayerTracker.ownedBoss(level, boss) ?: continue
			if (track.hold(boss.uuid, target, player.gameProfile.name(), boss.eyePosition)) return
		}
	}

	private fun findFlight(level: ClientLevel, origin: Vec3, time: Long) {
		val diameter = BeaconTrack.LAUNCH_RADIUS * 2
		val area = AABB.ofSize(origin, diameter, diameter, diameter)
		val stands = level.getEntitiesOfClass(ArmorStand::class.java, area) {
			it.tickCount <= 12 && isBeacon(it)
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
		if (beacon || pos == track.landed) track.block(pos, beacon, now())
	}

	fun emit() {
		val pos = track.landed ?: return
		if (!state.enabled || now() >= track.deadline) return
		val version = ModuleRegistry.version
		if (styleVersion != version) {
			style = BeaconEspModule.appearance(state)?.toGizmoStyle()
			styleVersion = version
		}
		Gizmos.cuboid(pos, style ?: return).setAlwaysOnTop()
	}

	private fun BeaconEspAppearance.toGizmoStyle(): GizmoStyle = when {
		hasStroke && hasFill -> GizmoStyle.strokeAndFill(strokeColor, strokeWidth, fillColor)
		hasStroke -> GizmoStyle.stroke(strokeColor, strokeWidth)
		else -> GizmoStyle.fill(fillColor)
	}
}
