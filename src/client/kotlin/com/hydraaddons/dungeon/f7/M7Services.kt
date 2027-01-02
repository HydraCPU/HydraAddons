package com.hydraaddons.dungeon.f7

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.dungeon.DungeonMapService
import com.hydraaddons.gui.GuiController
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.gui.HudPanelSource
import com.hydraaddons.mixin.LivingEntityAccessor
import com.hydraaddons.module.HudPosition
import com.hydraaddons.slayer.general.SlayerEspPolicy
import com.hydraaddons.util.monotonicMillis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.gizmos.TextGizmo
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.minecraft.world.scores.DisplaySlot
import net.minecraft.world.scores.PlayerTeam
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object M7RelicsService : HudPanelSource {
	private val state = requireNotNull(ModuleRegistry.state(M7RelicsModule.ID))
	private val tracker = M7RelicsTracker()
	private var necronTriggered = false
	private var lastVersion = -1L

	@Volatile override var panel: HudPanel =
		F7HudPanelHelper.buildEditorStub(M7RelicsModule.ID, state, M7RelicsModule.POSITION, listOf("1.25"))
		private set

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		tracker.resetRun()
		necronTriggered = false
		syncPanel()
	}

	fun onNecronDeath() {
		if (necronTriggered) return
		necronTriggered = true
		val isMaster = DungeonMapService.stats?.floor?.isMaster == true
		tracker.onNecronDeath(F7HubService.serverTick, isMaster)
	}

	fun onChat(content: Component) {
		if (!state.enabled || !state.bool(M7RelicsModule.PLACE_TIMER)) return
		val floor = DungeonMapService.stats?.floor ?: return
		if (!F7HubService.inF7Boss || !floor.isMaster) return
		tracker.onChat(content.string, monotonicMillis())
	}

	fun tick(mc: Minecraft) {
		syncPanel()
		if (F7HubService.f7Phase == 5 && !necronTriggered) {
			tracker.ensureP5Started(F7HubService.serverTick, DungeonMapService.stats?.floor?.isMaster == true)
		}
		if (!state.enabled || !state.bool(M7RelicsModule.PLACE_TIMER) || F7HubService.f7Phase != 5) return
		val level = mc.level ?: return
		val selfName = mc.player?.gameProfile?.name().orEmpty()
		val stands = ArrayList<Pair<Double, Double>>()
		for (entity in level.entitiesForRendering()) {
			if (entity !is ArmorStand) continue
			if (entity.getItemBySlot(EquipmentSlot.HEAD).hoverName.string.contains("Relic", ignoreCase = true)) {
				stands.add(entity.x to entity.z)
			}
		}
		if (stands.isEmpty()) return
		val completed = tracker.checkPlaced(stands, F7HubService.serverTick, selfName) ?: return
		for (entry in completed) {
			val pb = if (entry.isPb) " §d§l(PB)" else ""
			val sec = String.format(Locale.US, "%.2f", entry.placeTimeSeconds)
			mc.gui.hud.chat.addClientSystemMessage(Component.literal("§d[Hydra] ${entry.relic.coloredName} §aRelic placed in §e${sec}s§a.$pb"))
		}
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || !state.bool(M7RelicsModule.RELIC_BOX) || F7HubService.f7Phase != 5) return
		val relic = heldRelic(mc) ?: return
		val box = AABB(BlockPos(relic.cauldronX, relic.cauldronY, relic.cauldronZ))
		F7HubService.drawBox(box, 2, relic.colorRgb, relic.colorRgb, 75, phase = true)
	}

	internal fun collectTracer(mc: Minecraft): F7HubService.TracerTarget? {
		if (!state.enabled || !state.bool(M7RelicsModule.RELIC_BOX) || F7HubService.f7Phase != 5) return null
		val relic = heldRelic(mc) ?: return null
		return F7HubService.TracerTarget(
			position = Vec3(relic.cauldronX + 0.5, relic.cauldronY + 0.5, relic.cauldronZ + 0.5),
			color = (0xFF shl 24) or relic.colorRgb,
			width = 2.0f,
		)
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || !state.bool(M7RelicsModule.SPAWN_TIMER)) return
		if (mc.player == null || mc.gui.hud.isHidden() || GuiController.isOpen()) return
		val rem = tracker.remainingSpawnTicks(F7HubService.serverTick)
		if (rem <= 0L) return
		val text = String.format(Locale.US, "%.2f", rem / 20.0)
		val cls = DungeonMapService.playerClass(mc.player!!.gameProfile.name())
		val argb = (0xFF shl 24) or F7PhaseLogic.classRgb(cls)
		val pos = state.value(M7RelicsModule.POSITION) as HudPosition
		F7HubService.drawAnchoredText(graphics, mc.font, pos, 1.8f, text, argb)
	}

	private fun heldRelic(mc: Minecraft): M7RelicKind? {
		val player = mc.player ?: return null
		return M7RelicKind.fromName(player.inventory.getItem(8).hoverName.string)
	}

	private fun syncPanel() {
		val v = ModuleRegistry.version
		if (v == lastVersion) return
		lastVersion = v
		panel = F7HudPanelHelper.buildEditorStub(M7RelicsModule.ID, state, M7RelicsModule.POSITION, listOf("1.25"))
	}
}

object WitherDragonsService : HudPanelSource {
	private val state = requireNotNull(ModuleRegistry.state(WitherDragonsModule.ID))
	private val tracker = WitherDragonsTracker()
	private var lastVersion = -1L

	@Volatile override var panel: HudPanel =
		F7HudPanelHelper.buildEditorStub(WitherDragonsModule.ID, state, WitherDragonsModule.POSITION, listOf("5000ms"))
		private set

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		tracker.reset()
		syncPanel()
	}

	fun tick() {
		syncPanel()
	}

	fun onParticle(mc: Minecraft, packet: ClientboundLevelParticlesPacket) {
		if (!state.enabled || F7HubService.f7Phase != 5) return
		if (packet.particle.type !== ParticleTypes.FLAME) return
		val cls = mc.player?.let { DungeonMapService.playerClass(it.gameProfile.name()) }
			?: com.hydraaddons.dungeon.DungeonClass.UNKNOWN
		tracker.onFlameSpawnParticle(
			x = packet.x,
			y = packet.y,
			z = packet.z,
			xDist = packet.xDist,
			yDist = packet.yDist,
			zDist = packet.zDist,
			count = packet.count,
			maxSpeed = packet.maxSpeed,
			overrideLimiter = packet.isOverrideLimiter,
			dragPrio = state.bool(WitherDragonsModule.DRAG_PRIO),
			soloPriorityTank = state.int(WitherDragonsModule.SOLO_PRIO) == 1,
			firstDragonOnly = state.bool(WitherDragonsModule.FIRST_ONLY),
			playerClass = cls,
		)
	}

	fun onAddEntity(packet: ClientboundAddEntityPacket) {
		if (F7HubService.f7Phase != 5 || packet.type != EntityTypes.ENDER_DRAGON) return
		tracker.onDragonEntityAdded(packet.id, packet.x, packet.z)
	}

	fun onEntityData(mc: Minecraft, packet: ClientboundSetEntityDataPacket) {
		if (F7HubService.f7Phase != 5) return
		val healthId = LivingEntityAccessor.hydraaddons_healthId().id()
		val health = packet.packedItems.firstOrNull { it.id() == healthId }?.value() as? Float ?: return
		val report = tracker.onDragonHealthUpdate(packet.id, health) ?: return
		sendDeathReport(mc, report)
	}

	fun onRemoveEntities(packet: ClientboundRemoveEntitiesPacket) {
		if (F7HubService.f7Phase != 5) return
		val ids = packet.entityIds
		for (i in 0 until ids.size) {
			tracker.onDragonUnloaded(ids.getInt(i))
		}
	}

	fun onBlockChange(pos: BlockPos, oldBlock: Block, newBlock: Block) {
		if (F7HubService.f7Phase != 5) return
		if (newBlock === Blocks.AIR && oldBlock === Blocks.COBBLESTONE_SLAB) {
			tracker.onChinSlabBroken(pos.x, pos.z)
		}
	}

	fun onSetEquipment(mc: Minecraft, packet: ClientboundSetEquipmentPacket) {
		if (F7HubService.f7Phase != 5) return
		if (packet.slots.none { it.second.item === Items.PACKED_ICE }) return
		val level = mc.level ?: return
		val stand = level.getEntity(packet.entity) as? ArmorStand ?: return
		for (rt in tracker.all()) {
			val eid = rt.entityId ?: continue
			if (rt.state != WitherDragonState.ALIVE || rt.sprayedTicks != null) continue
			val dragon = level.getEntity(eid) as? EnderDragon ?: continue
			if (stand.distanceTo(dragon) <= 8.0f) {
				tracker.onIceSprayNear(rt.kind)
			}
		}
	}

	fun onSound(packet: ClientboundSoundPacket) {
		if (F7HubService.f7Phase != 5) return
		if (packet.sound.value() == SoundEvents.ARROW_HIT_PLAYER) {
			tracker.onArrowHitSound()
		}
	}

	fun onServerTick(mc: Minecraft) {
		val anyActive = tracker.all().any { it.state != WitherDragonState.DEAD }
		if (!anyActive && F7HubService.f7Phase != 5) return
		val needsScoreboard = tracker.all().any { it.state == WitherDragonState.ALIVE && it.unloaded }
		val sbLines = if (needsScoreboard) readScoreboardLines(mc) else emptyList()
		val reports = tracker.onServerTick { kind -> tracker.isAliveInScoreboardLines(kind, sbLines) }
		for (report in reports) sendDeathReport(mc, report)
	}

	private fun sendDeathReport(mc: Minecraft, report: DragonDeathReport) {
		if (!state.enabled) return
		val parts = mutableListOf<String>()
		if (state.bool(WitherDragonsModule.SEND_TIME)) {
			parts.add("§7Time: §6${String.format(Locale.US, "%.2f", report.aliveSeconds)}s")
		}
		if (state.bool(WitherDragonsModule.SEND_ARROWS) && report.wasPriority) {
			parts.add("§fArrows: §6${report.arrowsHit}")
		}
		if (state.bool(WitherDragonsModule.SEND_SPRAY) && report.sprayedTicks != null) {
			parts.add("§bSprayed: §c${report.sprayedTicks}t")
		}
		if (parts.isEmpty()) return
		val msg = "§d[Hydra] §${report.kind.colorCode}${report.kind.label}: §f${parts.joinToString(" §7| ")}"
		mc.gui.hud.chat.addClientSystemMessage(Component.literal(msg))
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || F7HubService.f7Phase != 5) return
		val level = mc.level ?: return
		val player = mc.player ?: return
		val pt = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
		val showHealth = state.bool(WitherDragonsModule.DRAGON_HEALTH)
		val showTimer = state.bool(WitherDragonsModule.DRAGON_TIMER)
		val timerStyle = state.int(WitherDragonsModule.TIMER_STYLE)
		val timerSym = state.bool(WitherDragonsModule.TIMER_SYMBOL)
		val showBoxes = state.bool(WitherDragonsModule.DRAGON_BOXES)
		val highlight = state.bool(WitherDragonsModule.HIGHLIGHT_DRAGONS)
		val arrowStack = state.bool(WitherDragonsModule.ARROW_STACK)
		val indColor = (0xFF shl 24) or (state.int(WitherDragonsModule.INDICATOR_COLOR) and 0xFFFFFF)
		val indSize = state.number(WitherDragonsModule.INDICATOR_SIZE).coerceIn(0.5, 4.0)
		val eye = player.eyePosition

		for (rt in tracker.all()) {
			val kind = rt.kind
			if (rt.state != WitherDragonState.DEAD && showBoxes) {
				val boxArgb = (0xA0 shl 24) or kind.colorRgb
				Gizmos.cuboid(F7HubService.toAabb(kind.box), GizmoStyle.stroke(boxArgb, 2.0f)).setAlwaysOnTop()
			}
			if (rt.state == WitherDragonState.SPAWNING) {
				if (showTimer && rt.timeToSpawn > 0) {
					val label = "${kind.label}: ${tracker.formatTimer(rt.timeToSpawn, timerStyle, timerSym)}"
					val style = TextGizmo.Style.forColorAndCentered((0xFF shl 24) or kind.colorRgb).withScale(1.6f)
					Gizmos.billboardText(label, Vec3(kind.spawnX, kind.spawnY + 1.0, kind.spawnZ), style).setAlwaysOnTop()
				}
				if (arrowStack) {
					val target = Vec3(kind.stackX + 0.5, kind.spawnY + 3.5, kind.stackZ + 0.5)
					val lead = tracker.calculateArrowLead(eye.x, eye.y, eye.z, target.x, target.y, target.z)
					if (lead != null) {
						val leadPos = Vec3(lead.first, lead.second, lead.third)
						val dist = eye.distanceTo(target)
						val radius = indSize * sqrt(dist / 50.0).coerceAtLeast(0.5)
						drawBillboardRing(leadPos, eye, radius, indColor, 3.0f)
					}
				}
			}
			if (rt.state == WitherDragonState.ALIVE) {
				val entity = rt.entityId?.let { level.getEntity(it) as? EnderDragon } ?: continue
				val dx = SlayerEspPolicy.interpolationShift(entity.xOld, entity.x, pt)
				val dy = SlayerEspPolicy.interpolationShift(entity.yOld, entity.y, pt)
				val dz = SlayerEspPolicy.interpolationShift(entity.zOld, entity.z, pt)
				if (highlight) {
					val stroke = (0xFF shl 24) or kind.colorRgb
					val fill = (0x30 shl 24) or kind.colorRgb
					Gizmos.cuboid(entity.boundingBox.move(dx, dy, dz), GizmoStyle.strokeAndFill(stroke, 2.0f, fill)).setAlwaysOnTop()
				}
				if (showHealth) {
					val hpText = tracker.formatHealthText(rt.health)
					val hpArgb = (0xFF shl 24) or tracker.healthColorRgb(rt.health)
					val pos = Vec3(entity.x + dx, entity.y + dy - 1.0, entity.z + dz)
					val style = TextGizmo.Style.forColorAndCentered(hpArgb).withScale(1.8f)
					Gizmos.billboardText(hpText, pos, style).setAlwaysOnTop()
				}
			}
		}
	}

	internal fun collectTracer(): F7HubService.TracerTarget? {
		if (!state.enabled || !state.bool(WitherDragonsModule.DRAGON_TRACER) || F7HubService.f7Phase != 5) return null
		val prio = tracker.priorityDragon ?: return null
		val rt = tracker.info(prio)
		if (rt.state != WitherDragonState.SPAWNING) return null
		return F7HubService.TracerTarget(
			position = Vec3(prio.spawnX + 0.5, prio.spawnY + 3.5, prio.spawnZ + 0.5),
			color = (0xFF shl 24) or prio.colorRgb,
			width = 2.0f,
		)
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || !state.bool(WitherDragonsModule.DRAGON_TIMER) || F7HubService.f7Phase != 5) return
		if (mc.player == null || mc.gui.hud.isHidden() || GuiController.isOpen()) return
		val prio = tracker.priorityDragon ?: return
		val rt = tracker.info(prio)
		if (rt.state != WitherDragonState.SPAWNING || rt.timeToSpawn <= 0) return
		val text = "§${prio.colorCode}${tracker.formatTimer(rt.timeToSpawn, state.int(WitherDragonsModule.TIMER_STYLE), state.bool(WitherDragonsModule.TIMER_SYMBOL))}"
		val pos = state.value(WitherDragonsModule.POSITION) as HudPosition
		F7HubService.drawAnchoredText(graphics, mc.font, pos, 2.6f, text)
	}

	private fun drawBillboardRing(center: Vec3, eye: Vec3, radius: Double, argb: Int, width: Float) {
		val toEye = eye.subtract(center)
		val len = toEye.length()
		if (len <= 1e-4) return
		val forward = toEye.scale(1.0 / len)
		val upRef = if (kotlin.math.abs(forward.y) < 0.95) Vec3(0.0, 1.0, 0.0) else Vec3(1.0, 0.0, 0.0)
		val right = upRef.cross(forward).normalize().scale(radius)
		val up = forward.cross(right).normalize().scale(radius)
		val segments = 24
		var prev = center.add(right)
		for (i in 1..segments) {
			val angle = (i.toDouble() / segments) * (2.0 * PI)
			val next = center.add(right.scale(cos(angle))).add(up.scale(sin(angle)))
			Gizmos.line(prev, next, argb, width).setAlwaysOnTop()
			prev = next
		}
	}

	private fun readScoreboardLines(mc: Minecraft): List<String> {
		val scoreboard = mc.level?.scoreboard ?: return emptyList()
		val objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR) ?: return emptyList()
		return scoreboard.listPlayerScores(objective).asSequence()
			.filter { !it.isHidden }
			.map { entry ->
				val display = entry.display
				if (display != null) {
					display.string
				} else {
					val team = scoreboard.getPlayersTeam(entry.owner)
					PlayerTeam.formatNameForTeam(team, entry.ownerName()).string
				}
			}
			.toList()
	}

	private fun syncPanel() {
		val v = ModuleRegistry.version
		if (v == lastVersion) return
		lastVersion = v
		panel = F7HudPanelHelper.buildEditorStub(WitherDragonsModule.ID, state, WitherDragonsModule.POSITION, listOf("5000ms"))
	}
}
