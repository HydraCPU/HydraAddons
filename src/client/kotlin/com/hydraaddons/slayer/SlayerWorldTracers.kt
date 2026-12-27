package com.hydraaddons.slayer

import com.hydraaddons.dungeon.DoorKeysService
import com.hydraaddons.gui.UiErrors
import com.hydraaddons.slayer.general.SlayerTracerProjection
import com.hydraaddons.slayer.general.SlayerTracersService
import com.hydraaddons.slayer.voidgloom.BeaconTracerService
import net.minecraft.client.renderer.LevelRenderer
import net.minecraft.client.renderer.state.GameRenderState
import org.joml.Matrix4fc

object SlayerWorldTracers {
	fun emit(renderer: LevelRenderer, frame: GameRenderState, projection: Matrix4fc) {
		guarded("tracer frame") {
			val levelFrame = frame.levelRenderState
			val camera = levelFrame.cameraRenderState
			if (frame.guiRenderState.isHudHidden || !camera.initialized) return
			val targets = guarded("slayer tracer targets") { SlayerTracersService.targets(levelFrame) }.orEmpty()
			val beacon = guarded("beacon tracer target") { BeaconTracerService.target(levelFrame) }
			val keys = guarded("door key tracer targets") { DoorKeysService.tracerTargets(levelFrame) }.orEmpty()
			if (targets.isEmpty() && beacon == null && keys.isEmpty()) return
			val transform = SlayerTracerProjection(camera.pos, projection, camera.viewRotationMatrix)
			val start = transform.centerStart() ?: return
			renderer.collectPerFrameRenderThreadGizmos().use {
				if (targets.isNotEmpty()) guarded("slayer tracer render") { SlayerTracersService.emit(targets, transform, start) }
				if (beacon != null) guarded("beacon tracer render") { BeaconTracerService.emit(beacon, transform, start) }
				if (keys.isNotEmpty()) guarded("door key tracer render") { DoorKeysService.emitTracers(keys, transform, start) }
			}
		}
	}

	private inline fun <T> guarded(operation: String, action: () -> T): T? = try {
		action()
	} catch (error: RuntimeException) {
		UiErrors.report(operation, error)
		null
	} catch (error: LinkageError) {
		UiErrors.report(operation, error)
		null
	}
}
