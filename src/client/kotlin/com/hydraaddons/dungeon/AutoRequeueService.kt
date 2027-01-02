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
	private var handledRunEnd = false

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		pendingCommand = null
		executeAtMs = -1L
		handledRunEnd = false
	}

	fun onChat(mc: Minecraft, content: Component) {
		if (!DungeonMapService.inDungeon) return
		if (!AutoRequeueLogic.isRunEndMessage(content.string)) return
		if (handledRunEnd) return
		handledRunEnd = true
		val party = PartyHelperService.partyState
		val hasDowntime = party.hasDowntime()
		if (hasDowntime) PartyHelperService.onRunEnd(mc)
		if (!state.enabled) return
		val floor = DungeonMapService.stats?.floor
		val cmd = AutoRequeueLogic.buildCommand(floor, state.bool(AutoRequeueModule.USE_INSTANCE_REQUEUE)) ?: return
		val reason = evaluateBlockReason(mc, hasDowntime)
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
			val reason = evaluateBlockReason(mc, PartyHelperService.partyState.hasDowntime())
			reset()
			if (reason != null) {
				mc.gui.hud.chat.addClientSystemMessage(Component.literal("§d[Hydra] §eAuto Requeue skipped: §f$reason"))
				return
			}
			mc.connection?.sendCommand(cmd)
		}
	}

	private fun evaluateBlockReason(mc: Minecraft, hasDowntime: Boolean): String? {
		val selfName = mc.player?.gameProfile?.name().orEmpty()
		val party = PartyHelperService.partyState
		val effectiveSize = AutoRequeueLogic.effectivePartySize(
			trackedSize = party.partySize,
			membersKnown = party.membersKnown,
			dungeonTabSize = DungeonMapService.partyMemberCount(),
		)
		return AutoRequeueLogic.blockReason(
			checkParty = state.bool(AutoRequeueModule.CHECK_PARTY),
			inParty = party.isInParty,
			isLeader = party.isLeader(selfName),
			partySize = effectiveSize,
			minPartySize = state.number(AutoRequeueModule.MIN_PARTY_SIZE).roundToInt(),
			hasDowntime = hasDowntime,
		)
	}
}
