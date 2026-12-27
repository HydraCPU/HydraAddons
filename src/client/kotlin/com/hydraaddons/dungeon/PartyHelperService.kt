package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.gui.GuiController
import com.hydraaddons.util.monotonicMillis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundSetTimePacket
import java.util.Locale
import kotlin.math.roundToInt

object PartyHelperService {
	private val state = requireNotNull(ModuleRegistry.state(PartyHelperModule.ID))
	val partyState = PartyState()
	private val commandQueue = PartyCommandQueue()
	private var lastTimePacketMs = 0L
	private var lastGameTime = -1L
	private var estimatedTps = 20.0
	@Volatile private var downtimeBanner: String? = null
	@Volatile private var downtimeBannerUntil = 0L

	fun isEnabled(): Boolean = state.enabled

	fun resetConnection() {
		partyState.reset()
		commandQueue.clear()
		lastTimePacketMs = 0L
		lastGameTime = -1L
		estimatedTps = 20.0
		downtimeBanner = null
		downtimeBannerUntil = 0L
	}

	fun tick(mc: Minecraft) {
		val connection = mc.connection ?: return
		val cmd = commandQueue.pollDue(monotonicMillis()) ?: return
		connection.sendCommand(cmd)
	}

	fun onSetTime(packet: ClientboundSetTimePacket) {
		val now = monotonicMillis()
		val gt = packet.gameTime()
		if (lastGameTime >= 0L && now > lastTimePacketMs) {
			val deltaTicks = gt - lastGameTime
			val deltaSec = (now - lastTimePacketMs) / 1000.0
			if (deltaTicks in 1L..200L && deltaSec >= 0.25) {
				val instant = (deltaTicks / deltaSec).coerceIn(1.0, 20.0)
				estimatedTps = estimatedTps * 0.7 + instant * 0.3
			}
		}
		lastGameTime = gt
		lastTimePacketMs = now
	}

	fun onChat(mc: Minecraft, content: Component) {
		val text = content.string
		val selfName = mc.player?.gameProfile?.name().orEmpty()
		partyState.onChat(text, selfName)
		if (!state.enabled || !state.bool(PartyHelperModule.PARTY_COMMANDS)) return
		val prefix = PartyHelperModule.prefixChar(state.int(PartyHelperModule.PREFIX))
		val parsed = PartyCommandLogic.parsePartyChat(text, prefix) ?: return
		handleCommand(mc, parsed, selfName)
	}

	fun onRunEnd(mc: Minecraft): Boolean {
		if (!partyState.hasDowntime()) return false
		val details = partyState.peekDowntime()
		val names = partyState.consumeDowntimeNames()
		val summary = names.joinToString(", ") { name ->
			val reason = details[name].orEmpty()
			if (reason.isBlank()) name else "$name ($reason)"
		}
		downtimeBanner = "§cDowntime: §f$summary"
		downtimeBannerUntil = monotonicMillis() + 5000L
		mc.gui.hud.chat.addClientSystemMessage(Component.literal("§d[Hydra] §cDowntime requested by: §f$summary"))
		return true
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		val banner = downtimeBanner ?: return
		if (mc.player == null || mc.gui.hud.isHidden() || GuiController.isOpen()) return
		if (monotonicMillis() >= downtimeBannerUntil) {
			downtimeBanner = null
			return
		}
		graphics.pose().pushMatrix()
		try {
			graphics.pose().translate(graphics.guiWidth() * 0.5f, graphics.guiHeight() * 0.28f)
			graphics.pose().scale(1.8f, 1.8f)
			graphics.centeredText(mc.font, banner, 0, 0, 0xFFFF5555.toInt())
		} finally {
			graphics.pose().popMatrix()
		}
	}

	private fun handleCommand(mc: Minecraft, cmd: PartyCommand, selfName: String) {
		val now = monotonicMillis()
		val connection = mc.connection ?: return
		val player = mc.player ?: return
		val requireLeader = state.bool(PartyHelperModule.LEADER_ONLY)
		val canLead = !requireLeader || partyState.isLeader(selfName)
		val isSelf = cmd.sender.equals(selfName, ignoreCase = true)

		fun send(command: String) {
			commandQueue.enqueue(command, now, isSelf)
		}

		if (state.bool(PartyHelperModule.CMD_FLOORS)) {
			PartyCommandLogic.parseFloorShorthand(cmd.command)?.let { (master, floor) ->
				if (!canLead) return
				PartyCommandLogic.floorJoinCommand(master, floor)?.let { send(it) }
				return
			}
		}

		when (cmd.command) {
			"w", "warp" -> {
				if (state.bool(PartyHelperModule.CMD_WARP) && canLead) send("p warp")
			}
			"pt", "ptme", "transfer" -> {
				if (!state.bool(PartyHelperModule.CMD_TRANSFER) || !canLead) return
				val target = if (cmd.args.isNotBlank() && cmd.command != "ptme") cmd.args.substringBefore(' ') else cmd.sender
				if (target.isNotBlank()) send("p transfer $target")
			}
			"ai", "allinv", "allinvite" -> {
				if (state.bool(PartyHelperModule.CMD_ALLINVITE) && canLead) send("p settings allinvite")
			}
			"inv", "invite" -> {
				if (!state.bool(PartyHelperModule.CMD_INVITE) || !canLead) return
				val target = cmd.args.substringBefore(' ').trim()
				if (target.isNotBlank()) send("p invite $target")
			}
			"kick" -> {
				if (!state.bool(PartyHelperModule.CMD_KICK) || !canLead) return
				val target = cmd.args.substringBefore(' ').trim()
				if (target.isNotBlank()) send("p kick $target")
			}
			"reinv", "reinvite" -> {
				if (!state.bool(PartyHelperModule.CMD_REINVITE) || !canLead) return
				val target = cmd.args.substringBefore(' ').trim()
				if (target.isNotBlank()) send("p invite $target")
			}
			"dt", "downtime" -> {
				if (!state.bool(PartyHelperModule.CMD_DOWNTIME)) return
				partyState.recordDowntime(cmd.sender, cmd.args)
				val msg = if (cmd.args.isBlank()) "Downtime recorded for ${cmd.sender}." else "Downtime recorded for ${cmd.sender}: ${cmd.args}"
				mc.gui.hud.chat.addClientSystemMessage(Component.literal("§d[Hydra] §e$msg"))
			}
			"coords" -> {
				if (!state.bool(PartyHelperModule.CMD_UTILS)) return
				val x = player.x.roundToInt()
				val y = player.y.roundToInt()
				val z = player.z.roundToInt()
				send("pc x: $x, y: $y, z: $z")
			}
			"ping" -> {
				if (!state.bool(PartyHelperModule.CMD_UTILS)) return
				val latency = connection.getPlayerInfo(player.uuid)?.latency ?: 0
				send("pc Ping: ${latency}ms")
			}
			"fps" -> {
				if (!state.bool(PartyHelperModule.CMD_UTILS)) return
				send("pc FPS: ${mc.fps}")
			}
			"tps" -> {
				if (!state.bool(PartyHelperModule.CMD_UTILS)) return
				send("pc TPS: ${String.format(Locale.ROOT, "%.1f", estimatedTps)}")
			}
		}
	}
}
