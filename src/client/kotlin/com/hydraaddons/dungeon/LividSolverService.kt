package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.gui.GuiController
import com.hydraaddons.slayer.general.SlayerEspPolicy
import com.hydraaddons.slayer.general.SlayerTracerProjection
import com.hydraaddons.util.monotonicMillis
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.player.AbstractClientPlayer
import net.minecraft.client.renderer.state.level.LevelRenderState
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.gizmos.TextGizmo
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundSetTimePacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.UUID

object LividSolverService {
	internal data class FrameTarget(val position: Vec3, val color: Int)

	private val frameTarget = RenderStateDataKey.create<FrameTarget> { "hydraaddons:livid_tracer" }
	private val ceilingPos = BlockPos(LividSolverLogic.CEILING_X, LividSolverLogic.CEILING_Y, LividSolverLogic.CEILING_Z)
	private val state = requireNotNull(ModuleRegistry.state(LividSolverModule.ID))
	private val invuln = LividInvulnTimer()
	private val serverClock = ServerTickClock()
	@Volatile private var lividUuid: UUID? = null
	@Volatile private var bannerText: String? = null
	@Volatile private var bannerUntilMs = 0L

	fun isEnabled(): Boolean = state.enabled

	fun resetWorld() {
		serverClock.reset()
		reset()
	}

	fun reset() {
		lividUuid = null
		invuln.reset()
		bannerText = null
		bannerUntilMs = 0L
	}

	fun onChat(content: Component) {
		if (!state.enabled || !state.bool(LividSolverModule.INVULN_TIMER)) return
		if (!DungeonMapService.inDungeon || DungeonMapService.stats?.floor?.number != 5) return
		invuln.onChat(content.string)
	}

	fun onServerPing(mc: Minecraft, id: Int) {
		advanceServerTicks(mc, serverClock.onPing(id))
	}

	fun onSetTime(mc: Minecraft, packet: ClientboundSetTimePacket) {
		advanceServerTicks(mc, serverClock.onSetTime(packet.gameTime()))
	}

	fun tick(mc: Minecraft) {
		advanceServerTicks(mc, serverClock.onClientTick())
		if (!state.enabled || !isF5Boss()) {
			lividUuid = null
			return
		}
		val level = mc.level ?: return
		val woolPath = BuiltInRegistries.BLOCK.getKey(level.getBlockState(ceilingPos).block).path
		val targetName = LividSolverLogic.lividNameForWool(woolPath) ?: return
		val current = findLivid(mc)
		if (current != null && current.gameProfile.name() == targetName && !current.isRemoved) return
		lividUuid = level.players().firstOrNull { it.gameProfile.name() == targetName }?.uuid
	}

	private fun advanceServerTicks(mc: Minecraft, ticks: Int) {
		if (ticks <= 0 || !state.enabled) return
		repeat(ticks) {
			if (invuln.onServerTick()) {
				if (state.bool(LividSolverModule.ICE_SPRAY_TITLE)) {
					bannerText = "§bIce Spray Livid!"
					bannerUntilMs = monotonicMillis() + 2500L
				}
				if (state.bool(LividSolverModule.ICE_SPRAY_SOUND)) {
					mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 0.25f, 1.0f))
				}
			}
		}
	}

	fun shouldHideEntity(mc: Minecraft, entity: Entity): Boolean {
		if (!state.enabled || !state.bool(LividSolverModule.HIDE_WRONG) || !isF5Boss()) return false
		val realId = lividUuid ?: return false
		if (entity.uuid == realId) return false
		val local = mc.player
		if (local != null && entity.uuid == local.uuid) return false
		val realLivid = findLivid(mc)
		if (realLivid != null && realLivid.isSleeping) return false
		if (entity is AbstractClientPlayer) {
			val name = entity.gameProfile.name()
			if (DungeonMapService.isKnownTeammate(name)) return false
			return name.contains("Livid")
		}
		if (entity is ArmorStand) {
			val clean = DungeonRunState.stripFormatting(entity.name.string)
			return clean.contains("Livid")
		}
		return false
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || !isF5Boss()) return
		val livid = findLivid(mc) ?: return
		if (isLividDead(livid)) return
		val partialTick = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
		val dx = SlayerEspPolicy.interpolationShift(livid.xOld, livid.x, partialTick)
		val dy = SlayerEspPolicy.interpolationShift(livid.yOld, livid.y, partialTick)
		val dz = SlayerEspPolicy.interpolationShift(livid.zOld, livid.z, partialTick)
		val rgb = state.int(LividSolverModule.HIGHLIGHT_COLOR) and 0xFFFFFF
		val stroke = (0xFF shl 24) or rgb
		val fill = (0x38 shl 24) or rgb
		val raw = livid.boundingBox.move(dx, dy, dz)
		val bounds = LividSolverLogic.normalizeEspBounds(
			x = livid.x + dx,
			y = livid.y + dy,
			z = livid.z + dz,
			rawMinX = raw.minX,
			rawMinY = raw.minY,
			rawMinZ = raw.minZ,
			rawMaxX = raw.maxX,
			rawMaxY = raw.maxY,
			rawMaxZ = raw.maxZ,
			isSleeping = livid.isSleeping,
		)
		val box = AABB(bounds.minX, bounds.minY, bounds.minZ, bounds.maxX, bounds.maxY, bounds.maxZ)
		Gizmos.cuboid(box, GizmoStyle.strokeAndFill(stroke, 2.0f, fill)).setAlwaysOnTop()

		if (state.bool(LividSolverModule.SHOW_HP)) {
			val label = LividSolverLogic.formatHpText(livid.health)
			val hpArgb = (0xFF shl 24) or LividSolverLogic.hpColorRgb(livid.health, livid.maxHealth)
			val pos = Vec3(livid.x + dx, livid.y + dy + 2.55, livid.z + dz)
			val style = TextGizmo.Style.forColorAndCentered(hpArgb).withScale(0.55f)
			Gizmos.billboardText(label, pos, style).setAlwaysOnTop()
		}
	}

	fun captureTracers(frame: LevelRenderState) {
		if (!state.enabled || !state.bool(LividSolverModule.TRACER) || !isF5Boss()) {
			frame.setData(frameTarget, null)
			return
		}
		val mc = Minecraft.getInstance()
		val livid = findLivid(mc)
		if (livid == null || isLividDead(livid)) {
			frame.setData(frameTarget, null)
			return
		}
		val partialTick = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
		val x = livid.x + SlayerEspPolicy.interpolationShift(livid.xOld, livid.x, partialTick)
		val y = livid.y + SlayerEspPolicy.interpolationShift(livid.yOld, livid.y, partialTick) + 0.9
		val z = livid.z + SlayerEspPolicy.interpolationShift(livid.zOld, livid.z, partialTick)
		val color = (0xFF shl 24) or (state.int(LividSolverModule.TRACER_COLOR) and 0xFFFFFF)
		frame.setData(frameTarget, FrameTarget(Vec3(x, y, z), color))
	}

	internal fun tracerTarget(frame: LevelRenderState): FrameTarget? =
		if (state.enabled && state.bool(LividSolverModule.TRACER)) frame.getData(frameTarget) else null

	internal fun emitTracer(target: FrameTarget, transform: SlayerTracerProjection, start: Vec3) {
		val end = transform.directionEnd(start, target.position) ?: return
		if (start.distanceToSqr(end) <= 1e-8) return
		Gizmos.line(start, end, target.color, LividSolverModule.LINE_WIDTH).setAlwaysOnTop()
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || mc.player == null || mc.gui.hud.isHidden() || GuiController.isOpen()) return
		val now = monotonicMillis()
		val cx = graphics.guiWidth() * 0.5f

		if (state.bool(LividSolverModule.INVULN_TIMER) && invuln.remainingTicks > 0) {
			val text = LividSolverLogic.formatInvulnText(invuln.remainingTicks)
			graphics.pose().pushMatrix()
			try {
				graphics.pose().translate(cx, graphics.guiHeight() * 0.24f)
				graphics.pose().scale(1.3f, 1.3f)
				graphics.centeredText(mc.font, text, 0, 0, 0xFFFFFFFF.toInt())
			} finally {
				graphics.pose().popMatrix()
			}
		}

		val banner = bannerText ?: return
		if (now >= bannerUntilMs) {
			bannerText = null
			return
		}
		graphics.pose().pushMatrix()
		try {
			graphics.pose().translate(cx, graphics.guiHeight() * 0.36f)
			graphics.pose().scale(2.2f, 2.2f)
			graphics.centeredText(mc.font, banner, 0, 0, 0xFFFFFFFF.toInt())
		} finally {
			graphics.pose().popMatrix()
		}
	}

	private fun isLividDead(livid: AbstractClientPlayer): Boolean =
		livid.isDeadOrDying || livid.health <= 0f || livid.deathTime > 0

	private fun findLivid(mc: Minecraft): AbstractClientPlayer? {
		val id = lividUuid ?: return null
		val level = mc.level ?: return null
		return level.getEntity(id) as? AbstractClientPlayer
			?: level.players().firstOrNull { it.uuid == id }
	}

	private fun isF5Boss(): Boolean =
		DungeonMapService.inDungeon && DungeonMapService.inBoss && DungeonMapService.stats?.floor?.number == 5
}
