package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.slayer.general.toGizmoStyle
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos

object BeaconEspService {
	private val state = requireNotNull(ModuleRegistry.state(BeaconEspModule.ID))
	private var style: GizmoStyle? = null
	private var styleVersion = -1L

	fun isEnabled(): Boolean = state.enabled

	fun allowsOtherBosses(): Boolean = state.enabled && state.bool(BeaconEspModule.OTHER_BOSSES)

	fun emit() {
		if (!state.enabled) return
		val pos = BeaconTracker.landedBeacon(state.bool(BeaconEspModule.OTHER_BOSSES)) ?: return
		val version = ModuleRegistry.version
		if (styleVersion != version) {
			style = BeaconEspModule.appearance(state)?.toGizmoStyle()
			styleVersion = version
		}
		Gizmos.cuboid(pos, style ?: return).setAlwaysOnTop()
	}
}
