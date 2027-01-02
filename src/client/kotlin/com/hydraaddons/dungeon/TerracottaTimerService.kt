package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.Gizmos
import net.minecraft.gizmos.TextGizmo
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket
import net.minecraft.network.protocol.game.ClientboundSetTimePacket
import net.minecraft.world.level.block.FlowerPotBlock
import net.minecraft.world.phys.Vec3
import java.util.Locale

object TerracottaTimerService {
	private val state = requireNotNull(ModuleRegistry.state(TerracottaTimerModule.ID))
	private val tracker = TerracottaTimerTracker()
	private val serverClock = ServerTickClock()

	fun isEnabled(): Boolean = state.enabled

	fun currentServerTick(): Long = tracker.currentServerTick()

	fun earliestExpireTickSince(minSpawnTick: Long): Long? = tracker.earliestExpireTickSince(minSpawnTick)

	fun potsSince(minSpawnTick: Long): List<TerracottaPotRecord> = tracker.potsSince(minSpawnTick)

	fun resetWorld() {
		serverClock.reset()
		reset()
	}

	fun reset() {
		tracker.reset()
	}

	fun onServerPing(id: Int) {
		val ticks = serverClock.onPing(id)
		advanceServerTicks(ticks)
	}

	fun onSetTime(packet: ClientboundSetTimePacket) {
		val ticks = serverClock.onSetTime(packet.gameTime())
		advanceServerTicks(ticks)
	}

	fun tick() {
		val ticks = serverClock.onClientTick()
		advanceServerTicks(ticks)
	}

	private fun advanceServerTicks(ticks: Int) {
		if (ticks <= 0) return
		repeat(ticks) {
			tracker.onServerTick()
			AutoGyroService.onTerracottaTimerTick()
		}
	}

	fun onBlockUpdate(packet: ClientboundBlockUpdatePacket) {
		if (!isF6Boss()) return
		val pos = packet.pos
		val isPot = packet.blockState.block is FlowerPotBlock
		tracker.onBlockChange(TerracottaPos(pos.x, pos.y, pos.z), isPot, isMasterMode())
		if (isPot) AutoGyroService.onTerracottaTimerTick()
	}

	fun onSectionBlocksUpdate(packet: ClientboundSectionBlocksUpdatePacket) {
		if (!isF6Boss()) return
		val master = isMasterMode()
		var anyPot = false
		packet.runUpdates { pos: BlockPos, blockState ->
			val isPot = blockState.block is FlowerPotBlock
			tracker.onBlockChange(TerracottaPos(pos.x, pos.y, pos.z), isPot, master)
			if (isPot) anyPot = true
		}
		if (anyPot) AutoGyroService.onTerracottaTimerTick()
	}

	fun onChat(content: Component) {
		if (!isF6Boss()) return
		tracker.onChat(content.string)
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || !isF6Boss() || mc.level == null) return
		val timers = tracker.activeTimers()
		if (timers.isEmpty()) return
		val scale = state.number(TerracottaTimerModule.SCALE).toFloat().coerceIn(0.5f, 2.0f) * 0.85f
		for (timer in timers) {
			val text = String.format(Locale.US, "%.1fs", timer.seconds)
			val argb = (0xFF shl 24) or timer.colorRgb
			val pos = Vec3(timer.pos.x + 0.5, timer.pos.y + 0.5, timer.pos.z + 0.5)
			val style = TextGizmo.Style.forColorAndCentered(argb).withScale(scale)
			Gizmos.billboardText(text, pos, style).setAlwaysOnTop()
		}
	}

	private fun isF6Boss(): Boolean =
		DungeonMapService.inDungeon && DungeonMapService.inBoss && DungeonMapService.stats?.floor?.number == 6

	private fun isMasterMode(): Boolean =
		DungeonMapService.stats?.floor?.isMaster == true
}
