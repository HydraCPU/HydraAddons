package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.gui.GuiController
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.gui.HudPanelSource
import com.hydraaddons.module.HudPosition
import com.hydraaddons.util.monotonicMillis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundSetTimePacket
import kotlin.math.max
import kotlin.math.roundToInt

object RunSplitsService : HudPanelSource {
	private val state = requireNotNull(ModuleRegistry.state(RunSplitsModule.ID))
	private val mapState = requireNotNull(ModuleRegistry.state(DungeonMapModule.ID))
	private val tracker = RunSplitsTracker()
	private val serverClock = ServerTickClock()
	private var serverTick = 0L
	private var printedEnd = false
	private var lastVersion = -1L

	@Volatile override var panel: HudPanel = RunSplitsPanel.buildEditorStub(state)
		private set

	fun isEnabled(): Boolean = state.enabled

	fun resetWorld() {
		serverClock.reset()
		reset()
	}

	fun reset() {
		tracker.reset()
		serverTick = 0L
		printedEnd = false
		syncEditorStub()
	}

	fun onServerPing(id: Int) {
		val ticks = serverClock.onPing(id)
		if (ticks > 0) serverTick += ticks
	}

	fun onSetTime(packet: ClientboundSetTimePacket) {
		val ticks = serverClock.onSetTime(packet.gameTime())
		if (ticks > 0) serverTick += ticks
	}

	fun onChat(mc: Minecraft, content: Component) {
		if (!DungeonMapService.inDungeon) return
		val floor = DungeonMapService.stats?.floor ?: DungeonFloor.ENTRANCE
		val wasEnded = tracker.isEnded
		tracker.onChat(floor, content.string, monotonicMillis(), serverTick)
		if (!wasEnded && tracker.isEnded && state.enabled && state.bool(RunSplitsModule.PRINT_SPLITS) && !printedEnd) {
			printedEnd = true
			val lines = currentLines(floor)
			if (lines.isNotEmpty()) {
				mc.gui.hud.chat.addClientSystemMessage(Component.literal("§d[Hydra] §bRun Splits (${floor.label}):"))
				for (line in lines) {
					mc.gui.hud.chat.addClientSystemMessage(Component.literal(" §7• $line"))
				}
			}
		}
	}

	fun tick(mc: Minecraft) {
		syncEditorStub()
		val ticks = serverClock.onClientTick()
		if (ticks > 0) serverTick += ticks
		if (!DungeonMapService.inDungeon) return
		val stats = DungeonMapService.stats ?: return
		val paul = DungeonMapService.isPaulActive || mapState.bool(DungeonMapModule.PAUL_EZPZ)
		val score = DungeonScoreCalculator.calculate(stats, paulEzpz = paul).total
		if (tracker.isStarted && score >= 300) {
			tracker.onScore300(monotonicMillis(), serverTick)
		}
		if (tracker.isStarted && stats.inBoss) {
			tracker.onPortal(monotonicMillis(), serverTick)
		}
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || !DungeonMapService.inDungeon) return
		if (mc.player == null || mc.gui.hud.isHidden() || GuiController.isOpen()) return
		val floor = DungeonMapService.stats?.floor ?: DungeonFloor.ENTRANCE
		val lines = currentLines(floor)
		if (lines.isEmpty()) return
		val font = mc.font
		val scale = state.number(RunSplitsModule.SCALE).toFloat().coerceIn(0.5f, 2.5f)
		var maxW = 0
		for (line in lines) maxW = max(maxW, font.width(line))
		val blockW = maxW * scale
		val blockH = lines.size * 10f * scale
		val pos = state.value(RunSplitsModule.POSITION) as HudPosition
		val anchorX = (pos.x / 10000.0f).coerceIn(0f, 1f)
		val anchorY = (pos.y / 10000.0f).coerceIn(0f, 1f)
		val drawX = (max(0f, graphics.guiWidth() - blockW) * anchorX).roundToInt()
		val drawY = (max(0f, graphics.guiHeight() - blockH) * anchorY).roundToInt()
		graphics.pose().pushMatrix()
		try {
			graphics.pose().translate(drawX.toFloat(), drawY.toFloat())
			graphics.pose().scale(scale, scale)
			for (i in lines.indices) {
				graphics.text(font, lines[i], 0, i * 10, 0xFFFFFFFF.toInt(), true)
			}
		} finally {
			graphics.pose().popMatrix()
		}
	}

	private fun currentLines(floor: DungeonFloor): List<String> = tracker.buildLines(
		floor = floor,
		nowMs = monotonicMillis(),
		serverTick = serverTick,
		witherDoors = DungeonMapService.witherDoorsOpened,
		showWitherDoors = state.bool(RunSplitsModule.SHOW_WITHER_DOORS),
		show300 = state.bool(RunSplitsModule.SHOW_300),
		showTotal = state.bool(RunSplitsModule.SHOW_TOTAL),
		showLagLost = state.bool(RunSplitsModule.SHOW_LAG_LOST),
	)

	private fun syncEditorStub() {
		val version = ModuleRegistry.version
		if (version == lastVersion) return
		lastVersion = version
		panel = RunSplitsPanel.buildEditorStub(state)
	}
}
