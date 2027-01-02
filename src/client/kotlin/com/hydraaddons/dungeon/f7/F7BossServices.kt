package com.hydraaddons.dungeon.f7

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.dungeon.DungeonMapService
import com.hydraaddons.dungeon.DungeonRunState
import com.hydraaddons.gui.GuiController
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.gui.HudPanelSource
import com.hydraaddons.module.HudPosition
import com.hydraaddons.slayer.general.SlayerEspPolicy
import com.hydraaddons.util.monotonicMillis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToLong

object F7TickTimersService : HudPanelSource {
	private val state = requireNotNull(ModuleRegistry.state(F7TickTimersModule.ID))
	private val tracker = F7TickTimersTracker()
	private var lastVersion = -1L

	@Volatile override var panel: HudPanel =
		F7HudPanelHelper.buildEditorStub(F7TickTimersModule.ID, state, F7TickTimersModule.POSITION, listOf("Start: 4.15s"))
		private set

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		tracker.reset()
		syncPanel()
	}

	fun tick() {
		syncPanel()
	}

	fun onChat(content: Component) {
		if (!state.enabled) return
		tracker.onChat(
			rawMessage = content.string,
			maxor = state.bool(F7TickTimersModule.MAXOR),
			pad = state.bool(F7TickTimersModule.PAD),
			py = state.bool(F7TickTimersModule.PY),
			goldor = state.bool(F7TickTimersModule.GOLDOR),
		)
	}

	fun onServerTick() {
		if (!state.enabled) return
		tracker.onServerTick(pyEnabled = state.bool(F7TickTimersModule.PY))
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || !DungeonMapService.inDungeon) return
		if (mc.player == null || mc.gui.hud.isHidden() || GuiController.isOpen()) return
		val text = tracker.formatActive(
			showPrefix = state.bool(F7TickTimersModule.PREFIX),
			showSuffix = state.bool(F7TickTimersModule.SUFFIX),
			inTicks = state.int(F7TickTimersModule.FORMAT) == 1,
		) ?: return
		val pos = state.value(F7TickTimersModule.POSITION) as HudPosition
		val scale = state.number(F7TickTimersModule.SCALE).toFloat().coerceIn(0.5f, 3.0f)
		F7HubService.drawAnchoredText(graphics, mc.font, pos, scale, text)
	}

	private fun syncPanel() {
		val v = ModuleRegistry.version
		if (v == lastVersion) return
		lastVersion = v
		panel = F7HudPanelHelper.buildEditorStub(F7TickTimersModule.ID, state, F7TickTimersModule.POSITION, listOf("Start: 4.15s"))
	}
}

object F7TitlesService {
	private data class TimedTitle(var text: String = "", var expiresAtMs: Long = 0L) {
		fun show(value: String, durationMs: Long) {
			text = value
			expiresAtMs = monotonicMillis() + durationMs
		}

		fun active(nowMs: Long): String? {
			if (text.isEmpty()) return null
			if (nowMs >= expiresAtMs) {
				text = ""
				return null
			}
			return text
		}

		fun clear() {
			text = ""
			expiresAtMs = 0L
		}
	}

	private val state = requireNotNull(ModuleRegistry.state(F7TitlesModule.ID))
	private val tracker = F7TitlesTracker()
	private val crystalTitle = TimedTitle()
	private val witherTitle = TimedTitle()
	private val lightningTitle = TimedTitle()
	private val terminalTitle = TimedTitle()

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		tracker.reset()
		crystalTitle.clear()
		witherTitle.clear()
		lightningTitle.clear()
		terminalTitle.clear()
	}

	fun onServerTick(mc: Minecraft, serverTick: Long) {
		if (!state.enabled) return
		if (tracker.onServerTick(serverTick) && state.bool(F7TitlesModule.LIGHTNING_TIMER)) {
			lightningTitle.show("§aStorm's Lightning Ended!", 2000L)
			mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 0.25f, 1.0f))
		}
	}

	fun onChat(mc: Minecraft, content: Component) {
		if (!isF7Boss()) return
		val clean = DungeonRunState.stripFormatting(content.string).trim()
		if (clean == "[BOSS] Necron: ARGH!") tracker.necronStart = true
		if (clean == "The Core entrance is opening!") tracker.goldorStart = true
		if (!state.enabled || !state.bool(F7TitlesModule.WITHER_TITLES)) return
		val title = F7TitlesLogic.matchWitherChatTitle(clean) ?: return
		showWitherTitle(mc, title)
	}

	fun onSubtitle(mc: Minecraft, packet: ClientboundSetSubtitleTextPacket): Boolean {
		if (!state.enabled || !isF7Boss()) return false
		val clean = DungeonRunState.stripFormatting(packet.text().string).trim()
		if (clean.isEmpty()) return false

		if (state.bool(F7TitlesModule.CRYSTAL_TITLES)) {
			if (F7TitlesLogic.isChargingLaserSubtitle(clean)) return true
			F7TitlesLogic.formatCrystalSubtitle(clean)?.let {
				crystalTitle.show(it, 2000L)
				return true
			}
		}

		if (state.bool(F7TitlesModule.WITHER_TITLES)) {
			F7TitlesLogic.formatEnragedSubtitle(clean)?.let {
				showWitherTitle(mc, it)
				return true
			}
		}

		if (state.bool(F7TitlesModule.TERMINAL_TITLES) && F7HubService.f7Phase == 3) {
			val playerName = F7TitlesLogic.extractTerminalPlayerName(clean)
			val cls = if (playerName != null) DungeonMapService.playerClass(playerName) else com.hydraaddons.dungeon.DungeonClass.UNKNOWN
			val formatted = F7TitlesLogic.formatTerminalSubtitle(
				subtitle = clean,
				playerClass = cls,
				phaseDone = state.bool(F7TitlesModule.TERMINAL_PHASE_DONE),
				gateTitles = state.bool(F7TitlesModule.TERMINAL_GATE_TITLES),
			)
			if (formatted != null) {
				val durMs = (state.number(F7TitlesModule.TERMINAL_DURATION) * 1000.0).roundToLong().coerceIn(500L, 6000L)
				terminalTitle.show(formatted, durMs)
				return true
			}
		}
		return false
	}

	fun onTitle(packet: ClientboundSetTitleTextPacket, serverTick: Long): Boolean {
		if (!state.enabled || !isF7Boss()) return false
		if (!state.bool(F7TitlesModule.LIGHTNING_TIMER)) return false
		val clean = DungeonRunState.stripFormatting(packet.text().string).trim()
		if (clean.isEmpty()) return false
		val prevEnd = tracker.lightningEndTick
		val handled = tracker.onTitlePacket(clean, serverTick, true)
		if (handled && prevEnd == 0L && tracker.lightningEndTick > 0L) lightningTitle.clear()
		return handled
	}

	fun onBossBar(mc: Minecraft, name: Component, progress: Float) {
		if (!isF7Boss() || progress > 0f) return
		val clean = DungeonRunState.stripFormatting(name.string)
		val entry = F7HubService.bossEntryServerTick
		if (clean.contains("Maxor") && !tracker.maxorDead && entry >= 0L && F7HubService.serverTick - entry > 120L) {
			tracker.maxorDead = true
			if (state.enabled && state.bool(F7TitlesModule.WITHER_TITLES)) showWitherTitle(mc, "§dMaxor Dead!")
		} else if (clean.contains("Goldor") && !tracker.goldorDead && tracker.goldorStart) {
			tracker.goldorDead = true
			if (state.enabled && state.bool(F7TitlesModule.WITHER_TITLES)) showWitherTitle(mc, "§7Goldor Dead!")
		} else if (clean.contains("Necron") && !tracker.necronDead && tracker.necronStart) {
			tracker.necronDead = true
			M7RelicsService.onNecronDeath()
			if (state.enabled && state.bool(F7TitlesModule.WITHER_TITLES)) showWitherTitle(mc, "§cNecron Dead!!")
		}
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || !isF7Boss()) return
		if (mc.player == null || mc.gui.hud.isHidden() || GuiController.isOpen()) return
		val now = monotonicMillis()
		val cx = graphics.guiWidth() * 0.5f
		val h = graphics.guiHeight().toFloat()

		val hasWither = state.bool(F7TitlesModule.WITHER_TITLES) && witherTitle.active(now) != null
		if (state.bool(F7TitlesModule.CRYSTAL_TITLES)) {
			crystalTitle.active(now)?.let { drawCentered(graphics, mc, it, cx, if (hasWither) h * 0.47f else h * 0.51f, 1.5f) }
		}
		if (state.bool(F7TitlesModule.WITHER_TITLES)) {
			witherTitle.active(now)?.let { drawCentered(graphics, mc, it, cx, h * 0.51f, 1.5f) }
		}
		if (state.bool(F7TitlesModule.LIGHTNING_TIMER)) {
			val rem = tracker.lightningEndTick - F7HubService.serverTick
			if (tracker.lightningEndTick > 0L && rem > 0L) {
				val sec = String.format(Locale.US, "%.1f", rem / 20.0)
				drawCentered(graphics, mc, "§c§l$sec", cx, h * 0.42f, 2.8f)
			}
			lightningTitle.active(now)?.let { drawCentered(graphics, mc, it, cx, if (hasWither) h * 0.55f else h * 0.51f, 1.5f) }
		}
		if (state.bool(F7TitlesModule.TERMINAL_TITLES)) {
			terminalTitle.active(now)?.let { drawCentered(graphics, mc, it, cx, h * 0.45f, 1.5f) }
		}
	}

	private fun showWitherTitle(mc: Minecraft, text: String) {
		witherTitle.show(text, 2000L)
		mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 0.25f, 1.0f))
	}

	private fun drawCentered(graphics: GuiGraphicsExtractor, mc: Minecraft, text: String, x: Float, y: Float, scale: Float) {
		graphics.pose().pushMatrix()
		try {
			graphics.pose().translate(x, y)
			graphics.pose().scale(scale, scale)
			graphics.centeredText(mc.font, text, 0, 0, 0xFFFFFFFF.toInt())
		} finally {
			graphics.pose().popMatrix()
		}
	}

	private fun isF7Boss(): Boolean = F7HubService.inF7Boss
}

object WitherEspService {
	private enum class WitherKind(val settingId: String) {
		MAXOR(WitherEspModule.MAXOR_COLOR),
		STORM(WitherEspModule.STORM_COLOR),
		GOLDOR(WitherEspModule.GOLDOR_COLOR),
		NECRON(WitherEspModule.NECRON_COLOR),
	}

	private val state = requireNotNull(ModuleRegistry.state(WitherEspModule.ID))
	private var currentWitherId = -1
	private var currentKind = WitherKind.MAXOR

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		currentWitherId = -1
		currentKind = WitherKind.MAXOR
	}

	fun onEntityData(mc: Minecraft, packet: ClientboundSetEntityDataPacket) {
		if (!isValidLocation()) return
		val entity = mc.level?.getEntity(packet.id) as? WitherBoss ?: return
		if (entity.isInvisible || entity.invulnerableTicks == 800) return
		currentWitherId = entity.id
	}

	fun onRemoveEntities(packet: ClientboundRemoveEntitiesPacket) {
		val ids = packet.entityIds
		for (i in 0 until ids.size) {
			if (ids.getInt(i) == currentWitherId) {
				currentWitherId = -1
				return
			}
		}
	}

	fun onBossBar(name: Component) {
		if (!isValidLocation()) return
		val clean = DungeonRunState.stripFormatting(name.string)
		WitherKind.entries.firstOrNull { clean.contains(it.name, ignoreCase = true) }?.let {
			currentKind = it
		}
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || !isValidLocation()) return
		val level = mc.level ?: return
		var entity = if (currentWitherId >= 0) level.getEntity(currentWitherId) as? WitherBoss else null
		if (entity == null || !entity.isAlive || entity.isInvisible || entity.invulnerableTicks == 800) {
			entity = level.entitiesForRendering().asSequence()
				.filterIsInstance<WitherBoss>()
				.firstOrNull { it.isAlive && !it.isInvisible && it.invulnerableTicks != 800 }
				?: return
			currentWitherId = entity.id
		}
		val pt = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
		val dx = SlayerEspPolicy.interpolationShift(entity.xOld, entity.x, pt)
		val dy = SlayerEspPolicy.interpolationShift(entity.yOld, entity.y, pt)
		val dz = SlayerEspPolicy.interpolationShift(entity.zOld, entity.z, pt)
		val rgb = state.int(currentKind.settingId) and 0xFFFFFF
		val stroke = (0xFF shl 24) or rgb
		val fill = (0x38 shl 24) or rgb
		Gizmos.cuboid(entity.boundingBox.move(dx, dy, dz), GizmoStyle.strokeAndFill(stroke, 2.0f, fill)).setAlwaysOnTop()
	}

	private fun isValidLocation(): Boolean =
		F7HubService.inF7Boss && F7HubService.f7Phase != 5
}

object MaxorsCrystalsService {
	private val state = requireNotNull(ModuleRegistry.state(MaxorsCrystalsModule.ID))
	private val tracker = MaxorsCrystalsTracker()

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		tracker.resetRun()
	}

	fun onServerTick() {
		if (!state.enabled) return
		tracker.onServerTick()
	}

	fun onChat(mc: Minecraft, content: Component) {
		if (!state.enabled) return
		val selfName = mc.player?.gameProfile?.name().orEmpty()
		tracker.onChat(
			rawMessage = content.string,
			selfName = selfName,
			nowMs = monotonicMillis(),
			spawnTimerEnabled = state.bool(MaxorsCrystalsModule.SPAWN_TIMER),
			placeTimerEnabled = state.bool(MaxorsCrystalsModule.PLACE_TIMER),
		)
	}

	fun onAddEntity(mc: Minecraft, packet: ClientboundAddEntityPacket) {
		if (!state.enabled || !state.bool(MaxorsCrystalsModule.PLACE_TIMER) || !tracker.hasPickupPending()) return
		if (packet.type != EntityTypes.END_CRYSTAL || packet.y.toInt() != 224) return
		val player = mc.player ?: return
		if (hypot(player.x - packet.x, player.z - packet.z) >= 5.0) return
		val result = tracker.onCrystalPlaced(monotonicMillis()) ?: return
		val sec = String.format(Locale.US, "%.3f", result.seconds)
		val suffix = if (result.isPb) " §d§l(PB)" else ""
		mc.gui.hud.chat.addClientSystemMessage(Component.literal("§d[Hydra] §aCrystal placed in §e${sec}s§a.$suffix"))
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || !F7HubService.inF7Boss) return
		val player = mc.player ?: return
		if (mc.gui.hud.isHidden() || GuiController.isOpen()) return
		val cx = graphics.guiWidth() * 0.5f
		val h = graphics.guiHeight().toFloat()

		if (state.bool(MaxorsCrystalsModule.SPAWN_TIMER) && tracker.spawnTimerTicks >= 0) {
			val text = "§b" + String.format(Locale.US, "%.2f", tracker.spawnTimerTicks / 20.0)
			graphics.pose().pushMatrix()
			try {
				graphics.pose().translate(cx, h * 0.5f + 12f)
				graphics.pose().scale(2.2f, 2.2f)
				graphics.centeredText(mc.font, text, 0, 0, 0xFFFFFFFF.toInt())
			} finally {
				graphics.pose().popMatrix()
			}
		}

		if (state.bool(MaxorsCrystalsModule.PLACE_ALERT) && F7HubService.f7Phase == 1) {
			val held = DungeonRunState.stripFormatting(player.inventory.getItem(8).hoverName.string)
			if (held.equals("energy crystal", ignoreCase = true)) {
				graphics.pose().pushMatrix()
				try {
					graphics.pose().translate(cx, h * 0.20f)
					graphics.pose().scale(2.8f, 2.8f)
					graphics.centeredText(mc.font, "§e§l⚠ §b§lCrystal §e§l⚠", 0, 0, 0xFFFFFFFF.toInt())
				} finally {
					graphics.pose().popMatrix()
				}
			}
		}
	}
}

object IHateDioriteService {
	private class Pillar(val origin: BlockPos, val glass: BlockState)

	private val state = requireNotNull(ModuleRegistry.state(IHateDioriteModule.ID))
	private val pillars = arrayOf(
		Pillar(BlockPos(46, 169, 41), Blocks.STAINED_GLASS.lime().defaultBlockState()),
		Pillar(BlockPos(46, 169, 65), Blocks.STAINED_GLASS.yellow().defaultBlockState()),
		Pillar(BlockPos(100, 169, 65), Blocks.STAINED_GLASS.purple().defaultBlockState()),
		Pillar(BlockPos(100, 169, 41), Blocks.STAINED_GLASS.red().defaultBlockState()),
	)

	fun isEnabled(): Boolean = state.enabled

	fun tick(mc: Minecraft) {
		if (!state.enabled || F7HubService.f7Phase != 2) return
		val level = mc.level ?: return
		val mutable = BlockPos.MutableBlockPos()
		for (pillar in pillars) {
			val ox = pillar.origin.x
			val oy = pillar.origin.y
			val oz = pillar.origin.z
			for (dx in -3..3) {
				for (dz in -3..3) {
					for (dy in 0..37) {
						mutable.set(ox + dx, oy + dy, oz + dz)
						val block = level.getBlockState(mutable).block
						if (block === Blocks.DIORITE || block === Blocks.POLISHED_DIORITE) {
							level.setBlock(mutable.immutable(), pillar.glass, 2)
						}
					}
				}
			}
		}
	}
}
