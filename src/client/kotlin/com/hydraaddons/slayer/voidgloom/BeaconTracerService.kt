package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.slayer.general.SlayerTracerProjection
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey
import net.minecraft.client.renderer.state.level.LevelRenderState
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.phys.Vec3

object BeaconTracerService {
	internal data class FrameTarget(val position: Vec3, val color: Int)

	private val frameTarget = RenderStateDataKey.create<FrameTarget> { "hydraaddons:beacon_tracer" }
	private val state = requireNotNull(ModuleRegistry.state(BeaconTracerModule.ID))

	fun isEnabled(): Boolean = state.enabled

	fun allowsOtherBosses(): Boolean = state.enabled && state.bool(BeaconTracerModule.OTHER_BOSSES)

	fun capture(frame: LevelRenderState) {
		val target = if (state.enabled) BeaconTracker.landedBeacon(state.bool(BeaconTracerModule.OTHER_BOSSES)) else null
		frame.setData(frameTarget, target?.let { FrameTarget(Vec3.atCenterOf(it), BeaconTracerModule.lineColor(state)) })
	}

	internal fun target(frame: LevelRenderState): FrameTarget? = frame.getData(frameTarget)

	internal fun emit(target: FrameTarget, transform: SlayerTracerProjection, start: Vec3) {
		val end = transform.directionEnd(start, target.position) ?: return
		if (start.distanceToSqr(end) <= 1e-8) return
		Gizmos.line(start, end, target.color, BeaconTracerModule.LINE_WIDTH).setAlwaysOnTop()
	}
}
