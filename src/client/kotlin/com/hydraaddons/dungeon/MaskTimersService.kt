package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.gui.HudPanelSource
import com.hydraaddons.module.HudPosition
import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.util.skyBlockItemId
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundSetTimePacket
import net.minecraft.world.entity.EquipmentSlot
import kotlin.math.max
import kotlin.math.roundToInt

object MaskTimersService : HudPanelSource {
	private data class TitleBanner(val text: String, val expiresAt: Long, val activeKind: MaskTimerKind? = null)

	private const val READY_TITLE_DURATION_MS = 2000L
	private val state = requireNotNull(ModuleRegistry.state(MaskTimersModule.ID))
	private val tracker = MaskTimersTracker()
	private val serverClock = ServerTickClock()
	private var equippedHelmet = EquippedMask.NONE
	private var phoenixEquipped = false
	private var lastVersion = -1L
	@Volatile private var activeTitle: TitleBanner? = null

	@Volatile override var panel: HudPanel = MaskTimersPanel.buildEditorStub(state)
		private set

	fun isEnabled(): Boolean = state.enabled

	fun resetWorld() {
		serverClock.reset()
		reset()
	}

	fun reset() {
		tracker.reset()
		equippedHelmet = EquippedMask.NONE
		activeTitle = null
		syncEditorStub()
	}

	fun onChat(mc: Minecraft, content: Component) {
		val text = content.string
		MaskTimersLogic.parsePhoenixEquippedChange(text)?.let { phoenixEquipped = it }
		if (!state.enabled || !isAllowedContext()) return
		val kind = MaskTimersLogic.matchProc(text) ?: return
		val bonzoTicks = if (kind == MaskTimerKind.BONZO) {
			val helmet = mc.player?.getItemBySlot(EquipmentSlot.HEAD)
			val lore = helmet?.get(DataComponents.LORE)?.lines()?.map { it.string }.orEmpty()
			MaskTimersLogic.parseBonzoCooldownTicks(lore)
		} else MaskTimerKind.BONZO.defaultCooldownTicks
		tracker.onProc(kind, bonzoTicks)
		if (state.bool(MaskTimersModule.PROC_NOTIFICATION)) {
			activeTitle = TitleBanner(kind.procTitle, monotonicMillis() + kind.procDurationMs, kind)
		}
		if (state.bool(MaskTimersModule.ANNOUNCE_PROC)) {
			mc.connection?.sendCommand("pc ${kind.partyMessage}")
		}
	}

	fun onServerPing(id: Int) {
		val ticks = serverClock.onPing(id)
		advanceServerTicks(ticks)
	}

	fun onSetTime(packet: ClientboundSetTimePacket) {
		val ticks = serverClock.onSetTime(packet.gameTime())
		advanceServerTicks(ticks)
	}

	fun tick(mc: Minecraft) {
		syncEditorStub()
		val player = mc.player
		if (!state.enabled || player == null || mc.level == null) return
		val ticks = serverClock.onClientTick()
		advanceServerTicks(ticks)
		val helmet = player.getItemBySlot(EquipmentSlot.HEAD)
		equippedHelmet = MaskTimersLogic.equippedMask(skyBlockItemId(helmet.get(DataComponents.CUSTOM_DATA)))
	}

	private fun advanceServerTicks(ticks: Int) {
		if (ticks <= 0 || !tracker.hasAnyRunning()) return
		repeat(ticks) {
			handleNewlyReady(tracker.tickServer())
		}
	}

	fun render(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || mc.player == null || mc.gui.hud.isHidden()) return
		if (!isAllowedContext()) return
		val font = mc.font
		val style = state.int(MaskTimersModule.STYLE)
		val alwaysShow = state.bool(MaskTimersModule.ALWAYS_SHOW)
		val scale = state.number(MaskTimersModule.SCALE).toFloat().coerceIn(0.5f, 3.0f)

		val lines = mutableListOf<String>()
		for (kind in MaskTimerKind.entries) {
			if (!alwaysShow && tracker.cooldownTicks(kind) <= 0) continue
			val worn = when (kind) {
				MaskTimerKind.BONZO -> equippedHelmet == EquippedMask.BONZO
				MaskTimerKind.SPIRIT -> equippedHelmet == EquippedMask.SPIRIT
				MaskTimerKind.PHOENIX -> phoenixEquipped
			}
			lines.add(tracker.formatHudLine(kind, style, worn))
		}

		if (lines.isNotEmpty()) {
			var maxW = 0
			for (line in lines) maxW = max(maxW, font.width(line))
			val blockW = maxW * scale
			val blockH = lines.size * 10f * scale
			val pos = state.value(MaskTimersModule.POSITION) as HudPosition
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

		if (state.bool(MaskTimersModule.CENTER_COOLDOWN)) {
			val centerLines = tracker.formatCenterCooldownLines()
			if (centerLines.isNotEmpty()) {
				graphics.pose().pushMatrix()
				try {
					graphics.pose().translate(graphics.guiWidth() * 0.5f, graphics.guiHeight() * 0.535f)
					for (i in centerLines.indices) {
						graphics.centeredText(font, centerLines[i], 0, i * 10, 0xFFFFFFFF.toInt())
					}
				} finally {
					graphics.pose().popMatrix()
				}
			}
		}

		if (state.bool(MaskTimersModule.INVULN_TIMERS)) {
			val invuln = tracker.formatInvulnerabilityBanner()
			if (invuln != null) {
				graphics.pose().pushMatrix()
				try {
					graphics.pose().translate(graphics.guiWidth() * 0.5f, graphics.guiHeight() * 0.32f)
					graphics.pose().scale(1.5f, 1.5f)
					graphics.centeredText(font, invuln, 0, 0, 0xFFFFFFFF.toInt())
				} finally {
					graphics.pose().popMatrix()
				}
			}
		}

		val title = activeTitle
		if (title != null) {
			val alive = if (title.activeKind != null) {
				tracker.activeTicks(title.activeKind) > 0
			} else {
				monotonicMillis() < title.expiresAt
			}
			if (!alive) {
				activeTitle = null
			} else {
				val titleY = graphics.guiHeight() * 0.5f - (graphics.guiHeight() * 0.056f).roundToInt()
				graphics.pose().pushMatrix()
				try {
					graphics.pose().translate(graphics.guiWidth() * 0.5f, titleY)
					graphics.pose().scale(2.5f, 2.5f)
					graphics.centeredText(font, title.text, 0, 0, 0xFFFFFFFF.toInt())
				} finally {
					graphics.pose().popMatrix()
				}
			}
		}
	}

	private fun handleNewlyReady(ready: List<MaskTimerKind>) {
		if (ready.isEmpty() || !state.bool(MaskTimersModule.READY_NOTIFICATION) || !isAllowedContext()) return
		activeTitle = TitleBanner(ready.last().readyTitle, monotonicMillis() + READY_TITLE_DURATION_MS)
	}

	private fun isAllowedContext(): Boolean {
		if (!state.enabled) return false
		val dungeonsOnly = state.bool(MaskTimersModule.DUNGEONS_ONLY)
		val bossOnly = state.bool(MaskTimersModule.BOSS_ONLY)
		if (bossOnly) return DungeonMapService.inDungeon && DungeonMapService.inBoss
		if (dungeonsOnly) return DungeonMapService.inDungeon
		return true
	}

	private fun syncEditorStub() {
		val version = ModuleRegistry.version
		if (version == lastVersion) return
		lastVersion = version
		panel = MaskTimersPanel.buildEditorStub(state)
	}
}
