package com.hydraaddons.dungeon.f7

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.dungeon.BloodCampPalette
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
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToLong

object GateHighlightService {
	private class Gate(val checkPos: BlockPos, val box: AABB)

	private val state = requireNotNull(ModuleRegistry.state(GateHighlightModule.ID))
	private val gates = mapOf(
		1 to Gate(BlockPos(103, 134, 123), AABB(95.0, 114.0, 122.0, 106.0, 134.0, 124.0)),
		2 to Gate(BlockPos(17, 134, 135), AABB(18.0, 114.0, 127.0, 19.0, 134.0, 138.0)),
		3 to Gate(BlockPos(5, 134, 49), AABB(1.0, 114.0, 49.0, 14.0, 134.0, 51.0)),
	)

	fun isEnabled(): Boolean = state.enabled

	fun reset() = Unit

	fun emit(mc: Minecraft) {
		if (!state.enabled || F7HubService.f7Phase != 3) return
		val section = F7HubService.p3Section ?: return
		val gate = gates[section] ?: return
		val level = mc.level ?: return
		val block = level.getBlockState(gate.checkPos).block
		if (block !== Blocks.CRACKED_STONE_BRICKS && block !== Blocks.INFESTED_STONE_BRICKS) return
		F7HubService.drawBox(
			box = gate.box,
			mode = state.int(GateHighlightModule.MODE),
			fillRgb = state.int(GateHighlightModule.FILL_COLOR),
			outlineRgb = state.int(GateHighlightModule.OUTLINE_COLOR),
			fillAlpha = 50,
			phase = state.bool(GateHighlightModule.PHASE),
		)
	}
}

object TerminalEspService {
	private class HitboxInfo(val section: Int, var lastHitMs: Long = 0L)

	private val state = requireNotNull(ModuleRegistry.state(TerminalEspModule.ID))
	private val positions = listOf(
		listOf(Vec3(110.0, 113.0, 73.0), Vec3(110.0, 119.0, 79.0), Vec3(90.0, 112.0, 92.0), Vec3(90.0, 122.0, 101.0)),
		listOf(Vec3(68.0, 109.0, 122.0), Vec3(59.0, 119.0, 123.0), Vec3(47.0, 109.0, 122.0), Vec3(39.0, 108.0, 142.0), Vec3(40.0, 124.0, 123.0)),
		listOf(Vec3(-2.0, 109.0, 112.0), Vec3(-2.0, 119.0, 93.0), Vec3(18.0, 123.0, 93.0), Vec3(-2.0, 109.0, 77.0)),
		listOf(Vec3(41.0, 109.0, 30.0), Vec3(44.0, 121.0, 30.0), Vec3(67.0, 109.0, 30.0), Vec3(72.0, 114.0, 47.0)),
	)
	private val terminals = ConcurrentHashMap<Int, HitboxInfo>()
	private var scanTicks = 0

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		terminals.clear()
		scanTicks = 0
	}

	fun tick(mc: Minecraft) {
		if (!state.enabled || F7HubService.f7Phase != 3) return
		scanTicks++
		if (scanTicks % 10 != 0) return
		val level = mc.level ?: return
		for (entity in level.entitiesForRendering()) {
			if (entity !is ArmorStand || entity.isRemoved) continue
			classifyStand(entity)
		}
	}

	fun onEntityData(mc: Minecraft, packet: ClientboundSetEntityDataPacket) {
		if (!state.enabled || F7HubService.f7Phase != 3) return
		val entity = mc.level?.getEntity(packet.id) as? ArmorStand ?: return
		classifyStand(entity)
	}

	private fun classifyStand(entity: ArmorStand) {
		val name = DungeonRunState.stripFormatting(entity.customName?.string.orEmpty()).trim()
		if (name == "Inactive Terminal") {
			for ((idx, list) in positions.withIndex()) {
				if (list.any { entity.distanceToSqr(it) <= 2.25 }) {
					terminals.putIfAbsent(entity.id, HitboxInfo(idx + 1))
					return
				}
			}
		} else if (name == "Terminal Active") {
			terminals.remove(entity.id)
		}
	}

	fun onEntityHit(entity: Entity) {
		if (!state.enabled || !state.bool(TerminalEspModule.FLASH_ON_CLICK)) return
		terminals[entity.id]?.lastHitMs = monotonicMillis()
	}

	fun onRemoveEntities(packet: ClientboundRemoveEntitiesPacket) {
		if (terminals.isEmpty()) return
		val ids = packet.entityIds
		for (i in 0 until ids.size) {
			terminals.remove(ids.getInt(i))
		}
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || F7HubService.f7Phase != 3 || terminals.isEmpty()) return
		val section = F7HubService.p3Section ?: return
		val level = mc.level ?: return
		val now = monotonicMillis()
		val pt = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
		val mode = state.int(TerminalEspModule.MODE)
		val phase = state.bool(TerminalEspModule.PHASE)
		val baseFill = state.int(TerminalEspModule.FILL_COLOR) and 0xFFFFFF
		val baseOutline = state.int(TerminalEspModule.OUTLINE_COLOR) and 0xFFFFFF
		val flash = state.bool(TerminalEspModule.FLASH_ON_CLICK)
		val flashRgb = state.int(TerminalEspModule.FLASH_COLOR) and 0xFFFFFF

		for ((id, info) in terminals) {
			if (info.section != section) continue
			val entity = level.getEntity(id) as? ArmorStand ?: continue
			if (entity.isRemoved) continue
			val elapsed = now - info.lastHitMs
			val blend = if (flash && info.lastHitMs > 0L && elapsed in 0L..450L) {
				if (elapsed < 250L) 1.0 else (1.0 - (elapsed - 250L) / 200.0).coerceIn(0.0, 1.0)
			} else 0.0
			val fillRgb = if (blend > 0.0) BloodCampPalette.interpolate(baseFill, flashRgb, blend) else baseFill
			val outlineRgb = if (blend > 0.0) BloodCampPalette.interpolate(baseOutline, flashRgb, blend) else baseOutline
			val dx = SlayerEspPolicy.interpolationShift(entity.xOld, entity.x, pt)
			val dy = SlayerEspPolicy.interpolationShift(entity.yOld, entity.y, pt)
			val dz = SlayerEspPolicy.interpolationShift(entity.zOld, entity.z, pt)
			F7HubService.drawBox(entity.boundingBox.move(dx, dy, dz), mode, fillRgb, outlineRgb, 80, phase)
		}
	}
}

object MelodyAlertService : HudPanelSource {
	private data class ActiveMelody(val text: String, val expiresAtMs: Long)

	private val state = requireNotNull(ModuleRegistry.state(MelodyAlertModule.ID))
	private var isMelodyOpen = false
	private var currentStage = -1
	@Volatile private var activeDisplay: ActiveMelody? = null
	private var lastVersion = -1L

	@Volatile override var panel: HudPanel =
		F7HudPanelHelper.buildEditorStub(MelodyAlertModule.ID, state, MelodyAlertModule.POSITION, listOf("Teammate has 1/3 melody"))
		private set

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		isMelodyOpen = false
		currentStage = -1
		activeDisplay = null
		syncPanel()
	}

	fun onOpenScreen(mc: Minecraft, packet: ClientboundOpenScreenPacket) {
		if (!state.enabled || !state.bool(MelodyAlertModule.SEND_PARTY) || F7HubService.f7Phase != 3) return
		val title = DungeonRunState.stripFormatting(packet.title.string).trim()
		if (title != "Click the button on time!") return
		mc.connection?.sendCommand("pc I <3 Melody")
		isMelodyOpen = true
		currentStage = -1
	}

	fun onContainerClose() {
		isMelodyOpen = false
		currentStage = -1
	}

	fun tick(mc: Minecraft) {
		syncPanel()
		if (!isMelodyOpen) return
		val player = mc.player
		if (mc.gui.screen() == null || player == null) {
			isMelodyOpen = false
			currentStage = -1
			return
		}
		if (!state.enabled || !state.bool(MelodyAlertModule.SEND_PARTY)) return
		val menu = player.containerMenu
		val percentMode = state.int(MelodyAlertModule.PROGRESS_MODE) == 1
		for (i in MelodyLogic.PROGRESS_SLOTS.indices) {
			if (i <= currentStage) continue
			val slotIdx = MelodyLogic.PROGRESS_SLOTS[i]
			if (slotIdx >= menu.slots.size) continue
			if (menu.getSlot(slotIdx).item.`is`(Items.DYED_TERRACOTTA.lime())) {
				val progress = MelodyLogic.formatProgress(i, percentMode)
				mc.connection?.sendCommand("pc I <3 Melody $progress")
				currentStage = i
			}
		}
	}

	fun onChat(mc: Minecraft, content: Component) {
		if (!state.enabled || !state.bool(MelodyAlertModule.DISPLAY_TEAMMATES) || F7HubService.f7Phase != 3) return
		val selfName = mc.player?.gameProfile?.name().orEmpty()
		val parsed = MelodyLogic.parsePartyMelody(content.string, selfName) ?: return
		val cls = DungeonMapService.playerClass(parsed.playerName)
		val code = F7PhaseLogic.classColorCode(cls)
		val durationMs = (state.number(MelodyAlertModule.DURATION) * 1000.0).roundToLong().coerceIn(500L, 5000L)
		activeDisplay = ActiveMelody("$code${parsed.playerName}§r has §d${parsed.progress}/3§r melody", monotonicMillis() + durationMs)
		if (state.bool(MelodyAlertModule.PLAY_SOUND)) {
			mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f))
		}
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || !state.bool(MelodyAlertModule.DISPLAY_TEAMMATES) || F7HubService.f7Phase != 3) return
		if (mc.player == null || mc.gui.hud.isHidden() || GuiController.isOpen()) return
		val active = activeDisplay ?: return
		if (monotonicMillis() >= active.expiresAtMs) {
			activeDisplay = null
			return
		}
		val pos = state.value(MelodyAlertModule.POSITION) as HudPosition
		F7HubService.drawAnchoredText(graphics, mc.font, pos, 1.3f, active.text)
	}

	private fun syncPanel() {
		val v = ModuleRegistry.version
		if (v == lastVersion) return
		lastVersion = v
		panel = F7HudPanelHelper.buildEditorStub(MelodyAlertModule.ID, state, MelodyAlertModule.POSITION, listOf("Teammate has 1/3 melody"))
	}
}

object LeapCounterService : HudPanelSource {
	private val state = requireNotNull(ModuleRegistry.state(LeapCounterModule.ID))
	private val tracker = LeapCounterTracker()
	@Volatile private var completeBannerUntilMs = 0L
	private var lastVersion = -1L

	@Volatile override var panel: HudPanel =
		F7HudPanelHelper.buildEditorStub(LeapCounterModule.ID, state, LeapCounterModule.POSITION, listOf("3/4 Players Leaped"))
		private set

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		tracker.reset()
		completeBannerUntilMs = 0L
		syncPanel()
	}

	fun tick(mc: Minecraft) {
		syncPanel()
		if (!state.enabled || !isF7Boss()) return
		val player = mc.player ?: return
		val region = tracker.updatePlayerPosition(player.x, player.y, player.z, F7HubService.f7Phase, monotonicMillis())
		if (region != null) {
			val level = mc.level ?: return
			for (other in level.players()) {
				if (other.id == player.id) continue
				handleTeammateMove(mc, other.id, other.x, other.y, other.z)
			}
		}
	}

	fun onAddEntity(mc: Minecraft, packet: ClientboundAddEntityPacket) {
		handleTeammateMove(mc, packet.id, packet.x, packet.y, packet.z)
	}

	fun onMoveEntity(mc: Minecraft, packet: ClientboundMoveEntityPacket) {
		if (!state.enabled || !isF7Boss()) return
		val level = mc.level ?: return
		val entity = packet.getEntity(level) ?: return
		val pos = entity.position()
		handleTeammateMove(mc, entity.id, pos.x, pos.y, pos.z)
	}

	fun onTeleportEntity(mc: Minecraft, packet: ClientboundTeleportEntityPacket) {
		val pos = packet.change().position()
		handleTeammateMove(mc, packet.id(), pos.x, pos.y, pos.z)
	}

	fun onEntityPositionSync(mc: Minecraft, packet: ClientboundEntityPositionSyncPacket) {
		val pos = packet.values().position()
		handleTeammateMove(mc, packet.id(), pos.x, pos.y, pos.z)
	}

	private fun handleTeammateMove(mc: Minecraft, entityId: Int, x: Double, y: Double, z: Double) {
		if (!state.enabled || !isF7Boss()) return
		val player = mc.player ?: return
		val level = mc.level ?: return
		if (entityId == player.id) return
		val entity = level.getEntity(entityId) as? net.minecraft.client.player.AbstractClientPlayer ?: return
		if (!DungeonMapService.isKnownTeammate(entity.gameProfile.name())) return
		val now = monotonicMillis()
		tracker.updatePlayerPosition(player.x, player.y, player.z, F7HubService.f7Phase, now)
		val teammatesNoSelf = (DungeonMapService.partyMemberCount() - 1).coerceAtLeast(0)
		if (tracker.recordTeammateMove(entityId, x, y, z, F7HubService.f7Phase, teammatesNoSelf, now)) {
			if (state.bool(LeapCounterModule.ALERT_COMPLETE)) {
				completeBannerUntilMs = monotonicMillis() + 2000L
				if (state.bool(LeapCounterModule.PLAY_SOUND)) {
					mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f))
				}
			}
		}
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || !isF7Boss()) return
		if (mc.player == null || mc.gui.hud.isHidden() || GuiController.isOpen()) return
		val teammatesNoSelf = (DungeonMapService.partyMemberCount() - 1).coerceAtLeast(0)
		tracker.formatHud(teammatesNoSelf)?.let { text ->
			val pos = state.value(LeapCounterModule.POSITION) as HudPosition
			F7HubService.drawAnchoredText(graphics, mc.font, pos, 1.3f, text)
		}
		if (monotonicMillis() < completeBannerUntilMs) {
			graphics.pose().pushMatrix()
			try {
				graphics.pose().translate(graphics.guiWidth() * 0.5f, graphics.guiHeight() * 0.36f)
				graphics.pose().scale(2.2f, 2.2f)
				graphics.centeredText(mc.font, "§aEveryone Leaped!", 0, 0, 0xFFFFFFFF.toInt())
			} finally {
				graphics.pose().popMatrix()
			}
		}
	}

	private fun isF7Boss(): Boolean = F7HubService.inF7Boss

	private fun syncPanel() {
		val v = ModuleRegistry.version
		if (v == lastVersion) return
		lastVersion = v
		panel = F7HudPanelHelper.buildEditorStub(LeapCounterModule.ID, state, LeapCounterModule.POSITION, listOf("3/4 Players Leaped"))
	}
}
