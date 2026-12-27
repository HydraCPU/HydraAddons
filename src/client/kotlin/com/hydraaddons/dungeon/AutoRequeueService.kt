package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.util.monotonicMillis
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import kotlin.math.roundToInt

object AutoRequeueService {
	private val state = requireNotNull(ModuleRegistry.state(AutoRequeueModule.ID))
	private var pendingCommand: String? = null
	private var executeAtMs = -1L

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		pendingCommand = null
		executeAtMs = -1L
	}

	fun onChat(mc: Minecraft, content: Component) {
		if (!DungeonMapService.inDungeon) return
		if (!AutoRequeueLogic.isRunEndMessage(content.string)) return
		val hadDowntime = PartyHelperService.onRunEnd(mc)
		if (!state.enabled) return
		val floor = DungeonMapService.stats?.floor
		val cmd = AutoRequeueLogic.buildCommand(floor, state.bool(AutoRequeueModule.USE_INSTANCE_REQUEUE)) ?: return
		val selfName = mc.player?.gameProfile?.name().orEmpty()
		val party = PartyHelperService.partyState
		val reason = AutoRequeueLogic.blockReason(
			checkParty = state.bool(AutoRequeueModule.CHECK_PARTY),
			inParty = party.isInParty,
			isLeader = party.isLeader(selfName),
			partySize = party.partySize,
			minPartySize = state.number(AutoRequeueModule.MIN_PARTY_SIZE).roundToInt(),
			hasDowntime = hadDowntime || party.hasDowntime(),
		)
		if (reason != null) {
			mc.gui.hud.chat.addClientSystemMessage(Component.literal("§d[Hydra] §eAuto Requeue skipped: §f$reason"))
			return
		}
		val delayMs = (state.number(AutoRequeueModule.DELAY) * 1000.0).roundToInt().coerceIn(500, 10_000).toLong()
		pendingCommand = cmd
		executeAtMs = monotonicMillis() + delayMs
	}

	fun tick(mc: Minecraft) {
		val cmd = pendingCommand ?: return
		if (!state.enabled || !DungeonMapService.inDungeon) {
			reset()
			return
		}
		if (monotonicMillis() >= executeAtMs) {
			reset()
			mc.connection?.sendCommand(cmd)
		}
	}
}
