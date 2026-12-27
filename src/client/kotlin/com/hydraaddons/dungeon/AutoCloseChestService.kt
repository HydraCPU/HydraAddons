package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import net.minecraft.client.Minecraft
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket

object AutoCloseChestService {
	private val state = requireNotNull(ModuleRegistry.state(AutoCloseChestModule.ID))

	fun isEnabled(): Boolean = state.enabled

	fun onOpenScreen(mc: Minecraft, packet: ClientboundOpenScreenPacket): Boolean {
		if (!state.enabled) return false
		val title = packet.title.string
		if (!AutoCloseChestLogic.shouldAutoClose(title, DungeonMapService.inDungeon, DungeonMapService.inBoss)) return false
		mc.connection?.send(ServerboundContainerClosePacket(packet.containerId))
		return true
	}
}
