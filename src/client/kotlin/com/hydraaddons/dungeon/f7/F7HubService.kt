package com.hydraaddons.dungeon.f7

import com.hydraaddons.dungeon.DungeonMapService
import com.hydraaddons.dungeon.DungeonRunState
import com.hydraaddons.dungeon.ServerTickClock
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.gui.HudPanelSource
import com.hydraaddons.mixin.LerpingBossEventAccessor
import com.hydraaddons.module.HudPosition
import com.hydraaddons.slayer.general.SlayerTracerProjection
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.LerpingBossEvent
import net.minecraft.client.renderer.state.level.LevelRenderState
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket
import net.minecraft.network.protocol.game.ClientboundBossEventPacket
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket
import net.minecraft.network.protocol.game.ClientboundSetTimePacket
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.BossEvent
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

object F7HubService {
	internal data class TracerTarget(val position: Vec3, val color: Int, val width: Float)

	private val tracerKey = RenderStateDataKey.create<List<TracerTarget>> { "hydraaddons:f7_tracers" }
	private val serverClock = ServerTickClock()
	var serverTick: Long = 0L
		private set
	var bossEntryServerTick: Long = -1L
		private set
	var f7Phase: Int? = null
		private set
	var p3Section: Int? = null
		private set
	var inF7Boss: Boolean = false
		private set
	private var necronStart = false
	private var necronDead = false

	fun isAnyEnabled(): Boolean =
		F7TickTimersService.isEnabled() ||
			F7TitlesService.isEnabled() ||
			WitherEspService.isEnabled() ||
			MaxorsCrystalsService.isEnabled() ||
			IHateDioriteService.isEnabled() ||
			GateHighlightService.isEnabled() ||
			TerminalEspService.isEnabled() ||
			TerminalSolverService.isEnabled() ||
			MelodyAlertService.isEnabled() ||
			LeapCounterService.isEnabled() ||
			SimonSaysService.isEnabled() ||
			LightsDeviceService.isEnabled() ||
			ArrowAlignService.isEnabled() ||
			I4HelperService.isEnabled() ||
			M7RelicsService.isEnabled() ||
			WitherDragonsService.isEnabled()

	fun panelSources(): List<HudPanelSource> = listOf(
		F7TickTimersService,
		MelodyAlertService,
		LeapCounterService,
		SimonSaysService,
		M7RelicsService,
		WitherDragonsService,
	)

	fun resetWorld() {
		serverClock.reset()
		reset()
	}

	fun reset() {
		serverTick = 0L
		bossEntryServerTick = -1L
		f7Phase = null
		p3Section = null
		inF7Boss = false
		necronStart = false
		necronDead = false
		F7TickTimersService.reset()
		F7TitlesService.reset()
		WitherEspService.reset()
		MaxorsCrystalsService.reset()
		GateHighlightService.reset()
		TerminalEspService.reset()
		TerminalSolverService.reset()
		MelodyAlertService.reset()
		LeapCounterService.reset()
		SimonSaysService.reset()
		LightsDeviceService.reset()
		ArrowAlignService.reset()
		I4HelperService.reset()
		M7RelicsService.reset()
		WitherDragonsService.reset()
	}

	fun onServerPing(mc: Minecraft, id: Int) {
		advanceServerTicks(mc, serverClock.onPing(id))
	}

	fun onSetTime(mc: Minecraft, packet: ClientboundSetTimePacket) {
		advanceServerTicks(mc, serverClock.onSetTime(packet.gameTime()))
	}

	private fun advanceServerTicks(mc: Minecraft, ticks: Int) {
		if (ticks <= 0) return
		repeat(ticks) {
			serverTick++
			F7TickTimersService.onServerTick()
			F7TitlesService.onServerTick(mc, serverTick)
			MaxorsCrystalsService.onServerTick()
			SimonSaysService.onServerTick(mc)
			TerminalSolverService.onServerTick(mc)
			WitherDragonsService.onServerTick(mc)
		}
	}

	fun tick(mc: Minecraft) {
		advanceServerTicks(mc, serverClock.onClientTick())
		val player = mc.player
		val floor = DungeonMapService.stats?.floor?.number
		val coordBoss = player != null && F7PhaseLogic.isInF7BossRoom(floor, player.x, player.y, player.z)
		inF7Boss = DungeonMapService.inDungeon && floor == 7 && (DungeonMapService.inBoss || coordBoss)
		if (inF7Boss && bossEntryServerTick < 0L) {
			bossEntryServerTick = serverTick
		} else if (!inF7Boss) {
			bossEntryServerTick = -1L
		}
		if (player != null) {
			f7Phase = F7PhaseLogic.phaseFor(floor, inF7Boss, player.y)
			p3Section = F7PhaseLogic.p3Section(f7Phase, player.x, player.y, player.z)
		} else {
			f7Phase = null
			p3Section = null
		}
		F7TickTimersService.tick()
		IHateDioriteService.tick(mc)
		TerminalEspService.tick(mc)
		MelodyAlertService.tick(mc)
		LeapCounterService.tick(mc)
		SimonSaysService.tick(mc)
		LightsDeviceService.tick(mc)
		ArrowAlignService.tick(mc)
		TerminalSolverService.tick(mc)
		M7RelicsService.tick(mc)
		WitherDragonsService.tick()
	}

	fun onChat(mc: Minecraft, content: Component) {
		val clean = DungeonRunState.stripFormatting(content.string).trim()
		if (inF7Boss && clean == "[BOSS] Necron: ARGH!") {
			necronStart = true
		}
		F7TickTimersService.onChat(content)
		F7TitlesService.onChat(mc, content)
		MaxorsCrystalsService.onChat(mc, content)
		MelodyAlertService.onChat(mc, content)
		SimonSaysService.onChat(mc, content)
		LightsDeviceService.onChat(mc, content)
		I4HelperService.onChat(mc, content)
		M7RelicsService.onChat(content)
	}

	fun onSubtitle(mc: Minecraft, packet: ClientboundSetSubtitleTextPacket): Boolean =
		F7TitlesService.onSubtitle(mc, packet)

	fun onTitle(packet: ClientboundSetTitleTextPacket): Boolean =
		F7TitlesService.onTitle(packet, serverTick)

	fun onBossEventPacket(mc: Minecraft, packet: ClientboundBossEventPacket, events: Map<UUID, LerpingBossEvent>) {
		packet.dispatch(object : ClientboundBossEventPacket.Handler {
			override fun add(
				id: UUID,
				name: Component,
				progress: Float,
				color: BossEvent.BossBarColor,
				overlay: BossEvent.BossBarOverlay,
				darkenScreen: Boolean,
				playMusic: Boolean,
				createWorldFog: Boolean,
			) {
				onBossBar(mc, name, progress)
			}

			override fun updateProgress(id: UUID, progress: Float) {
				val ev = events[id] ?: return
				onBossBar(mc, ev.name, progress)
			}

			override fun updateName(id: UUID, name: Component) {
				val ev = events[id] ?: return
				val target = (ev as? LerpingBossEventAccessor)?.hydraaddons_targetPercent() ?: ev.progress
				onBossBar(mc, name, target)
			}
		})
	}

	fun onBossBar(mc: Minecraft, name: Component, progress: Float) {
		WitherEspService.onBossBar(name)
		F7TitlesService.onBossBar(mc, name, progress)
	}

	fun onBlockUpdate(mc: Minecraft, packet: ClientboundBlockUpdatePacket) {
		val level = mc.level ?: return
		val pos = packet.pos
		val oldBlock = level.getBlockState(pos).block
		val newState = packet.blockState
		val newBlock = newState.block
		SimonSaysService.onBlockChange(pos, newState)
		I4HelperService.onBlockChange(mc, pos, oldBlock, newBlock)
		WitherDragonsService.onBlockChange(pos, oldBlock, newBlock)
	}

	fun onSectionBlocksUpdate(mc: Minecraft, packet: ClientboundSectionBlocksUpdatePacket) {
		val level = mc.level ?: return
		packet.runUpdates { pos: BlockPos, state ->
			val oldBlock = level.getBlockState(pos).block
			val newBlock = state.block
			SimonSaysService.onBlockChange(pos, state)
			I4HelperService.onBlockChange(mc, pos, oldBlock, newBlock)
			WitherDragonsService.onBlockChange(pos, oldBlock, newBlock)
		}
	}

	fun onAddEntity(mc: Minecraft, packet: ClientboundAddEntityPacket) {
		MaxorsCrystalsService.onAddEntity(mc, packet)
		LeapCounterService.onAddEntity(mc, packet)
		WitherDragonsService.onAddEntity(packet)
	}

	fun onEntityData(mc: Minecraft, packet: ClientboundSetEntityDataPacket) {
		WitherEspService.onEntityData(mc, packet)
		TerminalEspService.onEntityData(mc, packet)
		I4HelperService.onEntityData(mc, packet)
		WitherDragonsService.onEntityData(mc, packet)
	}

	fun onRemoveEntities(packet: ClientboundRemoveEntitiesPacket) {
		WitherEspService.onRemoveEntities(packet)
		TerminalEspService.onRemoveEntities(packet)
		WitherDragonsService.onRemoveEntities(packet)
	}

	fun onSetEquipment(mc: Minecraft, packet: ClientboundSetEquipmentPacket) {
		WitherDragonsService.onSetEquipment(mc, packet)
	}

	fun onParticle(mc: Minecraft, packet: ClientboundLevelParticlesPacket) {
		WitherDragonsService.onParticle(mc, packet)
	}

	fun onSound(packet: ClientboundSoundPacket): Boolean {
		if (necronStart && !necronDead && packet.sound.value() == SoundEvents.WITHER_HURT &&
			packet.volume == 15f && packet.pitch == 1f) {
			necronDead = true
			M7RelicsService.onNecronDeath()
		}
		WitherDragonsService.onSound(packet)
		return TerminalSolverService.onServerSound(packet)
	}

	fun onOpenScreen(mc: Minecraft, packet: ClientboundOpenScreenPacket) {
		MelodyAlertService.onOpenScreen(mc, packet)
		TerminalSolverService.onOpenScreen(packet)
	}

	fun onContainerContent(mc: Minecraft, packet: ClientboundContainerSetContentPacket) {
		TerminalSolverService.onContainerContent(mc, packet)
	}

	fun onContainerSetSlot(mc: Minecraft, packet: ClientboundContainerSetSlotPacket) {
		TerminalSolverService.onContainerSetSlot(mc, packet)
	}

	fun onContainerClose(packet: ClientboundContainerClosePacket) {
		MelodyAlertService.onContainerClose()
		TerminalSolverService.onContainerClose(packet)
	}

	fun onMoveEntity(mc: Minecraft, packet: ClientboundMoveEntityPacket) {
		LeapCounterService.onMoveEntity(mc, packet)
	}

	fun onTeleportEntity(mc: Minecraft, packet: ClientboundTeleportEntityPacket) {
		LeapCounterService.onTeleportEntity(mc, packet)
	}

	fun onEntityPositionSync(mc: Minecraft, packet: ClientboundEntityPositionSyncPacket) {
		LeapCounterService.onEntityPositionSync(mc, packet)
	}

	fun onBlockClick(mc: Minecraft, pos: BlockPos): Boolean =
		SimonSaysService.onBlockClick(mc, pos) || LightsDeviceService.onBlockClick(mc, pos)

	fun shouldBlockEntityInteract(mc: Minecraft, entity: Entity): Boolean =
		ArrowAlignService.shouldBlockInteract(mc, entity)

	fun onEntityInteract(mc: Minecraft, entity: Entity, attack: Boolean): Boolean {
		TerminalEspService.onEntityHit(entity)
		if (TerminalSolverService.onTerminalInteract(entity)) return true
		if (!attack) {
			if (ArrowAlignService.onInteractEntity(mc, entity)) return true
		}
		return false
	}

	fun onFrameRender(mc: Minecraft) {
		SimonSaysService.onFrameRender(mc)
		TerminalSolverService.onFrameRender(mc)
	}

	fun emit(mc: Minecraft) {
		WitherEspService.emit(mc)
		GateHighlightService.emit(mc)
		TerminalEspService.emit(mc)
		SimonSaysService.emit(mc)
		LightsDeviceService.emit(mc)
		ArrowAlignService.emit(mc)
		I4HelperService.emit(mc)
		M7RelicsService.emit(mc)
		WitherDragonsService.emit(mc)
	}

	fun captureTracers(frame: LevelRenderState) {
		val mc = Minecraft.getInstance()
		val targets = mutableListOf<TracerTarget>()
		M7RelicsService.collectTracer(mc)?.let(targets::add)
		WitherDragonsService.collectTracer()?.let(targets::add)
		frame.setData(tracerKey, if (targets.isEmpty()) null else targets)
	}

	internal fun tracerTargets(frame: LevelRenderState): List<TracerTarget> =
		frame.getData(tracerKey).orEmpty()

	internal fun emitTracers(targets: List<TracerTarget>, transform: SlayerTracerProjection, start: Vec3) {
		for (target in targets) {
			val end = transform.directionEnd(start, target.position) ?: continue
			if (start.distanceToSqr(end) <= 1e-8) continue
			Gizmos.line(start, end, target.color, target.width).setAlwaysOnTop()
		}
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		F7TickTimersService.renderHud(mc, graphics)
		F7TitlesService.renderHud(mc, graphics)
		MaxorsCrystalsService.renderHud(mc, graphics)
		MelodyAlertService.renderHud(mc, graphics)
		LeapCounterService.renderHud(mc, graphics)
		SimonSaysService.renderHud(mc, graphics)
		I4HelperService.renderHud(mc, graphics)
		M7RelicsService.renderHud(mc, graphics)
		WitherDragonsService.renderHud(mc, graphics)
	}

	fun drawBox(box: AABB, mode: Int, fillRgb: Int, outlineRgb: Int, fillAlpha: Int, phase: Boolean) {
		val outline = (0xFF shl 24) or (outlineRgb and 0xFFFFFF)
		val fill = ((fillAlpha and 0xFF) shl 24) or (fillRgb and 0xFFFFFF)
		val style = when (mode) {
			0 -> GizmoStyle.stroke(outline, 2.0f)
			1 -> GizmoStyle.fill(fill)
			else -> GizmoStyle.strokeAndFill(outline, 2.0f, fill)
		}
		val props = Gizmos.cuboid(box, style)
		if (phase) props.setAlwaysOnTop()
	}

	fun drawAnchoredText(
		graphics: GuiGraphicsExtractor,
		font: Font,
		pos: HudPosition,
		scale: Float,
		text: String,
		color: Int = 0xFFFFFFFF.toInt(),
	) {
		val textW = font.width(text) * scale
		val textH = 9f * scale
		val anchorX = (pos.x / 10000.0f).coerceIn(0f, 1f)
		val anchorY = (pos.y / 10000.0f).coerceIn(0f, 1f)
		val drawX = (max(0f, graphics.guiWidth() - textW) * anchorX).roundToInt() + (textW * 0.5f)
		val drawY = (max(0f, graphics.guiHeight() - textH) * anchorY).roundToInt().toFloat()
		graphics.pose().pushMatrix()
		try {
			graphics.pose().translate(drawX, drawY)
			graphics.pose().scale(scale, scale)
			graphics.centeredText(font, text, 0, 0, color)
		} finally {
			graphics.pose().popMatrix()
		}
	}

	fun toAabb(box: F7Box): AABB = AABB(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ)
}
