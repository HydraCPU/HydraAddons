package com.hydraaddons.slayer.general

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.slayer.SlayerTracker
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey
import net.minecraft.client.Camera
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.state.level.LevelRenderState
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext

object SlayerTracersService {
	internal data class FrameTarget(val position: Vec3, val color: Int)

	private const val LINE_WIDTH = 1.5f
	private val state = requireNotNull(ModuleRegistry.state(SlayerTracersModule.ID))
	private val frameTargets = RenderStateDataKey.create<MutableList<FrameTarget>> { "hydraaddons:slayer_tracers" }
	private val selectionCache = SlayerTracerSelectionCache(state)

	fun selection(): SlayerTracerSelection? = selectionCache.selection(ModuleRegistry.version)

	fun collect(frame: LevelRenderState, camera: Camera, entity: Entity, rendered: EntityRenderState) {
		if (!state.enabled) return
		val entry = SlayerTracker.snapshot.tracerTargets[entity.id] ?: return
		if (entity.uuid != entry.uuid || !entity.isAlive || rendered.isInvisible) return
		val cameraEntity = camera.entity() ?: return
		val level = entity.level()
		if (cameraEntity.level() !== level) return
		val origin = camera.position()
		val point = Vec3(rendered.x, rendered.y + rendered.boundingBoxHeight * 0.5, rendered.z)
			.add(rendered.passengerOffset ?: Vec3.ZERO)
		if (!isUnobstructed(frame, cameraEntity, origin, point)) return
		val target = FrameTarget(point, SlayerTracersModule.lineColor(state, entry.role))
		val targets = frame.getData(frameTargets)
		if (targets == null) frame.setData(frameTargets, mutableListOf(target)) else targets.add(target)
	}

	private fun isUnobstructed(frame: LevelRenderState, cameraEntity: Entity, origin: Vec3, point: Vec3): Boolean {
		if (!origin.isFinite() || !point.isFinite()) return false
		val fog = frame.cameraRenderState.fogData
		val fogEnd = minOf(fog.environmentalEnd, fog.renderDistanceEnd).toDouble()
		if (fogEnd > 0.0 && origin.distanceToSqr(point) >= fogEnd * fogEnd) return false
		return SlayerTracerOcclusion.clearPath(cameraEntity.level(), origin, point, CollisionContext.of(cameraEntity))
	}

	internal fun targets(frame: LevelRenderState): List<FrameTarget> =
		if (state.enabled) frame.getData(frameTargets).orEmpty() else emptyList()

	internal fun emit(targets: List<FrameTarget>, transform: SlayerTracerProjection, start: Vec3) {
		for (target in targets) {
			if (transform.contains(target.position) && start.distanceToSqr(target.position) > 1e-8) {
				Gizmos.line(start, target.position, target.color, LINE_WIDTH)
			}
		}
	}
}
