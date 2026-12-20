package com.hydraaddons.combat

import com.hydraaddons.gui.GuiController
import com.hydraaddons.gui.UiErrors
import com.hydraaddons.module.ModuleRegistry
import net.minecraft.client.Minecraft

object AutoSprintService {
	private val state = requireNotNull(ModuleRegistry.state(AutoSprintModule.ID))

	fun sprintInput(manual: Boolean): Boolean {
		return try {
			AutoSprintPolicy.requested(manual, state.enabled) { canRun(Minecraft.getInstance()) }
		} catch (error: RuntimeException) {
			UiErrors.report("auto sprint", error)
			manual
		} catch (error: LinkageError) {
			UiErrors.report("auto sprint", error)
			manual
		}
	}

	private fun canRun(mc: Minecraft): Boolean {
		val player = mc.player ?: return false
		return mc.level != null && player.isAlive && !player.isSpectator &&
			!GuiController.isOpen() && mc.gui.screen() == null && mc.gui.overlay() == null &&
			mc.isWindowActive && !mc.isPaused && mc.mouseHandler.isMouseGrabbed
	}
}
