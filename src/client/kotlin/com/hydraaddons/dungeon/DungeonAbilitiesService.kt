package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.gui.GuiController
import com.hydraaddons.gui.MouseBinding
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket
import org.lwjgl.glfw.GLFW

object DungeonAbilitiesService {
	private val state = requireNotNull(ModuleRegistry.state(DungeonAbilitiesModule.ID))
	private var pendingUltTicks = -1

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		pendingUltTicks = -1
	}

	fun onKey(key: Int, action: Int): Boolean {
		if (!state.enabled || action != GLFW.GLFW_PRESS || key <= 0) return false
		return handleBind(key)
	}

	fun onMouseButton(button: Int, action: Int): Boolean {
		if (!state.enabled || action != GLFW.GLFW_PRESS) return false
		val key = MouseBinding.key(button)
		return key != 0 && handleBind(key)
	}

	private fun handleBind(key: Int): Boolean {
		val abilityKey = state.int(DungeonAbilitiesModule.ABILITY_KEY)
		val ultimateKey = state.int(DungeonAbilitiesModule.ULTIMATE_KEY)
		val isAbility = abilityKey > 0 && key == abilityKey
		val isUltimate = ultimateKey > 0 && key == ultimateKey
		if (!isAbility && !isUltimate) return false

		val mc = Minecraft.getInstance()
		val player = mc.player ?: return false
		if (!DungeonMapService.inDungeon || GuiController.isOpen() || mc.gui.screen() != null || mc.gui.overlay() != null) {
			return false
		}
		if (!mc.isWindowActive || mc.isPaused || !player.isAlive || player.isSpectator) return false
		sendAbilityPacket(mc, isUltimate)
		return true
	}

	fun onChat(mc: Minecraft, content: Component) {
		if (!state.enabled || !state.bool(DungeonAbilitiesModule.AUTO_ULT) || !DungeonMapService.inDungeon || !DungeonMapService.inBoss) return
		val player = mc.player ?: return
		val stats = DungeonMapService.stats ?: return
		val dungeonClass = DungeonMapService.playerClass(player.gameProfile.name())
		if (!DungeonAbilitiesLogic.shouldAutoUltimate(stats.floor, dungeonClass, content.string)) return
		val delay = state.number(DungeonAbilitiesModule.AUTO_ULT_DELAY).toInt().coerceAtLeast(0)
		if (delay == 0) {
			sendAbilityPacket(mc, ultimate = true)
		} else {
			pendingUltTicks = delay
		}
	}

	fun tick(mc: Minecraft) {
		if (pendingUltTicks < 0) return
		if (!state.enabled || !DungeonMapService.inDungeon || !DungeonMapService.inBoss) {
			pendingUltTicks = -1
			return
		}
		pendingUltTicks--
		if (pendingUltTicks == 0) {
			pendingUltTicks = -1
			val player = mc.player ?: return
			if (player.isAlive && !player.isSpectator) sendAbilityPacket(mc, ultimate = true)
		}
	}

	private fun sendAbilityPacket(mc: Minecraft, ultimate: Boolean) {
		val connection = mc.connection ?: return
		connection.send(ServerboundPlayerActionPacket(DungeonAbilitiesLogic.dropAction(ultimate), BlockPos.ZERO, Direction.DOWN))
	}
}
