package com.hydraaddons.combat

import com.hydraaddons.gui.GuiController
import com.hydraaddons.module.ModuleRegistry
import net.minecraft.client.Minecraft

object AutoSprintService {
	private val state = requireNotNull(ModuleRegistry.state(AutoSprintModule.ID))
	private val policy = AutoSprintPolicy()

	fun tick(mc: Minecraft) {
		val key = mc.options.keySprint
		when (policy.update(state.enabled, canRun(mc), key.isDown)) {
			SprintAction.PRESS -> key.setDown(true)
			SprintAction.RELEASE -> key.setDown(false)
			SprintAction.NONE -> Unit
		}
	}

	fun stop() {
		if (policy.cancel()) Minecraft.getInstance().options.keySprint.setDown(false)
	}

	private fun canRun(mc: Minecraft): Boolean {
		val player = mc.player ?: return false
		return state.enabled && mc.level != null && player.isAlive && !player.isSpectator &&
			!GuiController.isOpen() && mc.gui.screen() == null && mc.gui.overlay() == null &&
			mc.isWindowActive && !mc.isPaused && mc.mouseHandler.isMouseGrabbed
	}
}
