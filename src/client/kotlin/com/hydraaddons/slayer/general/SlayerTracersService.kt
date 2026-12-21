package com.hydraaddons.slayer.general

import com.hydraaddons.module.ModuleRegistry
import com.hydraaddons.slayer.SlayerTracker
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey
import net.minecraft.client.Camera
import net.minecraft.client.renderer.LevelRenderer
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.state.GameRenderState
import net.minecraft.client.renderer.state.level.LevelRenderState
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4fc

object SlayerTracersService {
	private const val LINE_COLOR = 0xD9FFFFFF.toInt()
	private const val LINE_WIDTH = 1.5f
	private val state = requireNotNull(ModuleRegistry.state(SlayerTracersModule.ID))
	private val frameTargets = RenderStateDataKey.create<MutableList<Vec3>> { "hydraaddons:slayer_tracers" }

	fun selection(): SlayerTracerSelection? = SlayerTracersModule.selection(state)

	fun collect(frame: LevelRenderState, camera: Camera, entity: Entity, rendered: EntityRenderState) {
		if (!state.enabled) return
		val uuid = SlayerTracker.snapshot.tracerTargets[entity.id] ?: return
		if (entity.uuid != uuid || !entity.isAlive || rendered.isInvisible) return
		val cameraEntity = camera.entity() ?: return
		val level = entity.level()
		if (cameraEntity.level() !== level) return
		val origin = camera.position()
		val point = Vec3(rendered.x, rendered.y + rendered.boundingBoxHeight * 0.5, rendered.z)
			.add(rendered.passengerOffset ?: Vec3.ZERO)
		if (!isUnobstructed(frame, cameraEntity, origin, point)) return
		val targets = frame.getData(frameTargets)
		if (targets == null) frame.setData(frameTargets, mutableListOf(point)) else targets.add(point)
	}

	private fun isUnobstructed(frame: LevelRenderState, cameraEntity: Entity, origin: Vec3, point: Vec3): Boolean {
		if (!origin.isFinite() || !point.isFinite()) return false
		val fog = frame.cameraRenderState.fogData
		val fogEnd = minOf(fog.environmentalEnd, fog.renderDistanceEnd).toDouble()
		if (fogEnd > 0.0 && origin.distanceToSqr(point) >= fogEnd * fogEnd) return false
		val ray = ClipContext(origin, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, cameraEntity)
		return cameraEntity.level().clip(ray).type == HitResult.Type.MISS
	}

	fun emit(renderer: LevelRenderer, frame: GameRenderState, projection: Matrix4fc) {
		if (!state.enabled || frame.guiRenderState.isHudHidden) return
		val targets = frame.levelRenderState.getData(frameTargets) ?: return
		val camera = frame.levelRenderState.cameraRenderState
		if (!camera.initialized) return
		val transform = SlayerTracerProjection(camera.pos, projection, camera.viewRotationMatrix)
		val start = transform.centerStart() ?: return
		renderer.collectPerFrameRenderThreadGizmos().use {
			for (target in targets) {
				if (transform.contains(target) && start.distanceToSqr(target) > 1e-8) {
					Gizmos.line(start, target, LINE_COLOR, LINE_WIDTH)
				}
			}
		}
	}
}
