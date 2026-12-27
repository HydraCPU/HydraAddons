package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.slayer.general.SlayerEspPolicy
import com.hydraaddons.slayer.general.SlayerTracerProjection
import com.hydraaddons.slayer.general.toGizmoStyle
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.state.level.LevelRenderState
import net.minecraft.gizmos.Gizmos
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

object DoorKeysService {
	internal data class FrameTarget(val position: Vec3, val color: Int)

	private val frameTargets = RenderStateDataKey.create<List<FrameTarget>> { "hydraaddons:door_key_tracers" }
	private val state = requireNotNull(ModuleRegistry.state(DoorKeysModule.ID))
	private val trackedKeys = LinkedHashMap<Int, DoorKeyKind>()

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		trackedKeys.clear()
	}

	fun onEntityData(mc: Minecraft, packet: ClientboundSetEntityDataPacket) {
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		val level = mc.level ?: return
		val stand = level.getEntity(packet.id()) as? ArmorStand ?: return
		val kind = DoorKeysLogic.classifyNametag(stand.customName?.string) ?: return
		trackedKeys[stand.id] = kind
	}

	fun tick(mc: Minecraft) {
		val level = mc.level
		if (!state.enabled || level == null || !DungeonMapService.inDungeon || DungeonMapService.inBoss) {
			if (trackedKeys.isNotEmpty()) trackedKeys.clear()
			return
		}
		val iterator = trackedKeys.entries.iterator()
		while (iterator.hasNext()) {
			val (id, _) = iterator.next()
			val entity = level.getEntity(id)
			if (entity == null || !entity.isAlive || entity.isRemoved) iterator.remove()
		}
		for (entity in level.entitiesForRendering()) {
			if (entity !is ArmorStand || !entity.isAlive) continue
			val kind = DoorKeysLogic.classifyNametag(entity.customName?.string) ?: continue
			trackedKeys[entity.id] = kind
		}
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || !state.bool(DoorKeysModule.KEY_ESP) || !DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		if (trackedKeys.isEmpty()) return
		val level = mc.level ?: return
		val partialTick = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
		for ((id, kind) in trackedKeys) {
			if (!DoorKeysModule.allowsKind(state, kind)) continue
			val entity = level.getEntity(id) ?: continue
			if (!entity.isAlive || entity.isRemoved) continue
			val x = entity.x + SlayerEspPolicy.interpolationShift(entity.xOld, entity.x, partialTick)
			val y = entity.y + SlayerEspPolicy.interpolationShift(entity.yOld, entity.y, partialTick)
			val z = entity.z + SlayerEspPolicy.interpolationShift(entity.zOld, entity.z, partialTick)
			val box = AABB(x - 0.4, y + 1.1, z - 0.4, x + 0.4, y + 2.1, z + 0.4)
			val appearance = DoorKeysModule.appearance(state, kind)
			Gizmos.cuboid(box, appearance.toGizmoStyle()).setAlwaysOnTop()
		}
	}

	fun captureTracers(frame: LevelRenderState) {
		if (!state.enabled || !state.bool(DoorKeysModule.KEY_TRACER) || !DungeonMapService.inDungeon || DungeonMapService.inBoss) {
			frame.setData(frameTargets, null)
			return
		}
		val mc = Minecraft.getInstance()
		val level = mc.level
		if (level == null || trackedKeys.isEmpty()) {
			frame.setData(frameTargets, null)
			return
		}
		val partialTick = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
		val out = mutableListOf<FrameTarget>()
		for ((id, kind) in trackedKeys) {
			if (!DoorKeysModule.allowsKind(state, kind)) continue
			val entity = level.getEntity(id) ?: continue
			if (!entity.isAlive || entity.isRemoved) continue
			val x = entity.x + SlayerEspPolicy.interpolationShift(entity.xOld, entity.x, partialTick)
			val y = entity.y + SlayerEspPolicy.interpolationShift(entity.yOld, entity.y, partialTick) + 1.6
			val z = entity.z + SlayerEspPolicy.interpolationShift(entity.zOld, entity.z, partialTick)
			out.add(FrameTarget(Vec3(x, y, z), DoorKeysModule.tracerColor(state, kind)))
		}
		frame.setData(frameTargets, out.takeIf { it.isNotEmpty() })
	}

	internal fun tracerTargets(frame: LevelRenderState): List<FrameTarget> =
		if (state.enabled && state.bool(DoorKeysModule.KEY_TRACER)) frame.getData(frameTargets).orEmpty() else emptyList()

	internal fun emitTracers(targets: List<FrameTarget>, transform: SlayerTracerProjection, start: Vec3) {
		for (target in targets) {
			val end = transform.directionEnd(start, target.position) ?: continue
			if (start.distanceToSqr(end) <= 1e-8) continue
			Gizmos.line(start, end, target.color, DoorKeysModule.LINE_WIDTH).setAlwaysOnTop()
		}
	}
}
