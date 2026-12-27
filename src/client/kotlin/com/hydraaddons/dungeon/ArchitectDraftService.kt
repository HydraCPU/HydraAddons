package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.util.monotonicMillis
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style

object ArchitectDraftService {
	private val state = requireNotNull(ModuleRegistry.state(ArchitectDraftModule.ID))
	private var pendingDraftAtMs = -1L

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		pendingDraftAtMs = -1L
	}

	fun onChat(mc: Minecraft, content: Component) {
		if (!state.enabled || !DungeonMapService.inDungeon) return
		val text = content.string
		ArchitectDraftLogic.resetPuzzleName(text)?.let { puzzle ->
			if (state.bool(ArchitectDraftModule.ANNOUNCE_DRAFT)) {
				mc.connection?.sendCommand("pc Used Architect's First Draft on $puzzle!")
			}
			return
		}
		val failedBy = ArchitectDraftLogic.failedPlayer(text) ?: return
		val localName = mc.player?.gameProfile?.name().orEmpty()
		if (state.bool(ArchitectDraftModule.PUZZLE_FAIL_ALERT)) {
			val button = Component.literal("§d[Hydra] §c$failedBy failed a puzzle! §a§l[Click to get Architect's First Draft]")
				.withStyle(
					Style.EMPTY
						.withClickEvent(ClickEvent.RunCommand("/gfs ARCHITECT_FIRST_DRAFT 1"))
						.withHoverEvent(HoverEvent.ShowText(Component.literal("§eClick to run /gfs ARCHITECT_FIRST_DRAFT 1"))),
				)
			mc.gui.hud.chat.addClientSystemMessage(button)
		}
		if (state.bool(ArchitectDraftModule.AUTO_DRAFT) && failedBy.equals(localName, ignoreCase = true)) {
			pendingDraftAtMs = monotonicMillis() + 1500L
		}
	}

	fun tick(mc: Minecraft) {
		if (pendingDraftAtMs < 0L) return
		if (!state.enabled || !DungeonMapService.inDungeon) {
			pendingDraftAtMs = -1L
			return
		}
		if (monotonicMillis() >= pendingDraftAtMs) {
			pendingDraftAtMs = -1L
			mc.connection?.sendCommand("gfs ARCHITECT_FIRST_DRAFT 1")
		}
	}
}
