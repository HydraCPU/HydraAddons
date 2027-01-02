package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.client.VanillaClickController
import com.hydraaddons.gui.GuiController
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.gui.HudPanelSource
import com.hydraaddons.module.HudPosition
import com.hydraaddons.util.VanillaClickButton
import com.hydraaddons.util.VanillaClickSource
import com.hydraaddons.util.monotonicMillis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.gizmos.TextGizmo
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket
import net.minecraft.network.protocol.game.ClientboundSetTimePacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.ambient.Bat
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.monster.zombie.Zombie
import net.minecraft.world.entity.player.Input
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import java.util.Random
import java.util.UUID
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

object BloodCampService : HudPanelSource {
	private class TrackedPrediction(
		val entityId: Int,
		val uuid: UUID,
		val prediction: BloodCampPrediction,
		val jitterTicks: Int,
		var clicked: Boolean = false,
		var entityRemoved: Boolean = false,
		var smoothedEnd: Vec3? = null,
	)

	private const val SHIMMER_CYCLE_NANOS = 2_400_000_000.0
	private const val WAVE_RAD_PER_SEC = 5.0
	private const val GRADIENT_SEGMENTS = 10
	private const val LINE_WIDTH = 2.0f

	private val state = requireNotNull(ModuleRegistry.state(BloodCampModule.ID))
	private val mapState = requireNotNull(ModuleRegistry.state(DungeonMapModule.ID))
	private val serverClock = ServerTickClock()
	private val moveTimer = BloodCampMoveTimer()
	private val rotation = BloodRotation()
	private val portalRotation = GyroHumanRotation.forPortal()
	private val autoEnter = BloodAutoEnterController()
	private val rng = Random()
	private val predictions = LinkedHashMap<Int, TrackedPrediction>()
	private val clickedMobs = LinkedHashMap<Int, Long>()
	private val firstWaveMobIds = HashSet<Int>()
	private var watcherEntityId = -1
	private var serverTick = 0L
	private var firstWave = true
	private var bloodStarted = false
	private var watcherDoneSpawning = false
	private var bloodCleared = false
	private var cachedPortal: BloodPortalInfo? = null
	@Volatile private var autoEnterCommand: BloodAutoEnterCommand = BloodAutoEnterCommand.EMPTY
	private var skipAlertFired = false
	private var alertTitleText: String? = null
	private var alertTitleUntilMs = 0L
	private var lastTriggerClickMs = 0L
	private var lastRenderNanos = 0L
	private var lastUserMouseMoveMs = 0L
	private var lastVersion = -1L

	@Volatile override var panel: HudPanel = BloodCampMoveTimerPanel.buildEditorStub(state)
		private set

	fun isEnabled(): Boolean = state.enabled

	fun resetWorld() {
		serverClock.reset()
		reset()
	}

	fun reset() {
		moveTimer.reset()
		rotation.clear()
		portalRotation.clear()
		autoEnter.reset()
		VanillaClickController.cancel(VanillaClickSource.BLOOD_CAMP)
		AutoGyroService.clearPortalHandoff()
		predictions.clear()
		clickedMobs.clear()
		firstWaveMobIds.clear()
		watcherEntityId = -1
		serverTick = 0L
		firstWave = true
		bloodStarted = false
		watcherDoneSpawning = false
		bloodCleared = false
		cachedPortal = null
		autoEnterCommand = BloodAutoEnterCommand.EMPTY
		skipAlertFired = false
		alertTitleText = null
		alertTitleUntilMs = 0L
		lastTriggerClickMs = 0L
		lastRenderNanos = 0L
		lastUserMouseMoveMs = 0L
		syncEditorStub()
	}

	fun cancelAuto() {
		rotation.clear()
		portalRotation.clear()
		VanillaClickController.cancel(VanillaClickSource.BLOOD_CAMP)
		AutoGyroService.clearPortalHandoff()
		autoEnterCommand = BloodAutoEnterCommand.EMPTY
	}

	fun onUserMouseMove(dx: Double, dy: Double) {
		if (dx * dx + dy * dy <= 1e-8) return
		lastUserMouseMoveMs = monotonicMillis()
		rotation.clear()
		portalRotation.clear()
	}

	fun applyMovementInput(manual: Input): Input? {
		if (manual.forward || manual.backward || manual.left || manual.right || manual.jump) {
			autoEnter.onUserMoveInput(monotonicMillis())
			AutoGyroService.clearPortalHandoff()
			autoEnterCommand = BloodAutoEnterCommand.EMPTY
			return null
		}
		val cmd = autoEnterCommand
		if (!cmd.anyMove || !state.enabled || !state.bool(BloodCampModule.AUTO_ENTER) || !isVisualActive() || AutoGyroService.isBossMoveActive()) {
			return null
		}
		val mc = Minecraft.getInstance()
		if (!canInteract(mc)) return null
		return Input(cmd.forward, cmd.backward, cmd.left, cmd.right, false, manual.shift, manual.sprint)
	}

	fun onServerPing(id: Int) {
		val ticks = serverClock.onPing(id)
		if (ticks > 0) serverTick += ticks
	}

	fun onSetTime(packet: ClientboundSetTimePacket) {
		val ticks = serverClock.onSetTime(packet.gameTime())
		if (ticks > 0) serverTick += ticks
	}

	fun onChat(content: Component) {
		val clean = DungeonRunState.stripFormatting(content.string).trim()
		if (clean.isEmpty()) return
		if (clean.contains("Mort: Here, I found this map")) {
			reset()
			return
		}
		if (BloodCampLogic.isWatcherClearedMessage(clean)) {
			moveTimer.reset()
			bloodStarted = true
			watcherDoneSpawning = true
			bloodCleared = true
			return
		}
		if (BloodCampLogic.isWatcherDoneSpawningMessage(clean)) {
			bloodStarted = true
			watcherDoneSpawning = true
			return
		}
		if (clean.startsWith("The BLOOD DOOR has been opened!")) {
			skipAlertFired = false
			firstWave = true
			bloodStarted = true
			watcherDoneSpawning = false
			bloodCleared = false
			firstWaveMobIds.clear()
		}
		if (BloodCampMoveTimer.isGreeting(clean)) {
			skipAlertFired = false
			firstWave = true
			bloodStarted = true
			watcherDoneSpawning = false
			bloodCleared = false
			firstWaveMobIds.clear()
			moveTimer.reset()
			moveTimer.observe(clean, serverTick, DungeonMapService.stats?.floor?.number)
		}
		if (BloodCampMoveTimer.isMoveCue(clean)) {
			firstWave = false
		}
	}

	fun onSetEquipment(mc: Minecraft, packet: ClientboundSetEquipmentPacket) {
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		val level = mc.level ?: return
		val entity = level.getEntity(packet.entity) as? Zombie ?: return
		for (pair in packet.slots) {
			if (pair.first != EquipmentSlot.HEAD) continue
			val head = pair.second
			if (head.isEmpty || !head.`is`(Items.PLAYER_HEAD)) continue
			val texture = extractSkullTexture(head) ?: continue
			if (BloodCampSkulls.isWatcherSkull(texture)) {
				watcherEntityId = entity.id
				return
			}
		}
	}

	fun onMoveEntity(mc: Minecraft, packet: ClientboundMoveEntityPacket) {
		if (!isVisualActive() || !state.bool(BloodCampModule.HELPER)) return
		if (!packet.hasPosition()) return
		val xa = packet.xa.toInt()
		val za = packet.za.toInt()
		if (xa == 0 && za == 0) return
		val level = mc.level ?: return
		val stand = packet.getEntity(level) as? ArmorStand ?: return

		val existing = predictions[stand.id]
		if (existing != null && existing.uuid == stand.uuid) {
			val decoded = stand.positionCodec.decode(packet.xa.toLong(), packet.ya.toLong(), packet.za.toLong())
			existing.prediction.observe(decoded.x, decoded.y, decoded.z, serverTick)
			return
		}

		val head = stand.getItemBySlot(EquipmentSlot.HEAD)
		if (head.isEmpty || !head.`is`(Items.PLAYER_HEAD)) return
		val texture = extractSkullTexture(head) ?: return
		if (!BloodCampSkulls.isMobSkull(texture)) return

		val watcher = resolveWatcher(mc)
		val nearWatcher = watcher != null && watcher.distanceToSqr(stand) <= 400.0
		if (!nearWatcher && !isInBloodRoom(stand.x, stand.z)) {
			val player = mc.player
			if (player == null || !isInBloodRoom(player.x, player.z)) return
		}

		val decoded = stand.positionCodec.decode(packet.xa.toLong(), packet.ya.toLong(), packet.za.toLong())
		val pred = BloodCampPrediction(stand.x, stand.y, stand.z, serverTick, firstWave)
		pred.observe(decoded.x, decoded.y, decoded.z, serverTick)
		val jitter = BloodCampLogic.sampleGaussianTickJitter(rng)
		predictions[stand.id] = TrackedPrediction(stand.id, stand.uuid, pred, jitter)
	}

	fun onRemoveEntities(packet: ClientboundRemoveEntitiesPacket) {
		val ids = packet.entityIds
		val tickOffset = state.number(BloodCampModule.TICK_OFFSET).roundToInt()
		for (i in 0 until ids.size) {
			val id = ids.getInt(i)
			if (id == watcherEntityId) watcherEntityId = -1
			clickedMobs.remove(id)
			firstWaveMobIds.remove(id)
			val tracked = predictions[id] ?: continue
			tracked.entityRemoved = true
			if (!BloodCampLogic.shouldRetainAfterRemoval(
					clicked = tracked.clicked,
					remainingTicks = tracked.prediction.remainingTicks(serverTick),
					tickOffset = tickOffset,
					jitterTicks = tracked.jitterTicks,
				)) {
				predictions.remove(id)
			}
		}
	}

	fun tick(mc: Minecraft) {
		syncEditorStub()
		val ticks = serverClock.onClientTick()
		if (ticks > 0) serverTick += ticks
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss || AutoGyroService.isBossMoveActive()) {
			if (predictions.isNotEmpty()) predictions.clear()
			rotation.clear()
			portalRotation.clear()
			VanillaClickController.cancel(VanillaClickSource.BLOOD_CAMP)
			autoEnterCommand = BloodAutoEnterCommand.EMPTY
			if (DungeonMapService.inBoss || AutoGyroService.isBossMoveActive()) {
				autoEnter.reset()
				cachedPortal = null
			}
			return
		}

		val level = mc.level ?: return
		val player = mc.player ?: return
		val playerClass = DungeonMapService.playerClass(player.gameProfile.name())

		if (moveTimer.pollDue(serverTick) && !skipAlertFired) {
			val allowed = BloodCampSkipTracker.allowsSkipAlert(
				skipAlertEnabled = state.bool(BloodCampModule.SKIP_ALERT),
				mageOnly = state.bool(BloodCampModule.SKIP_ALERT_MAGE_ONLY),
				playerClass = playerClass,
			)
			if (allowed) {
				skipAlertFired = true
				triggerBanner(mc, "§c§lKill Mobs", playSound = true)
			}
		}

		if (firstWave || moveTimer.remainingTicks(serverTick) > 0L) {
			recordFirstWaveMobs(mc)
		}

		val tickOffset = state.number(BloodCampModule.TICK_OFFSET).roundToInt()
		val it = predictions.entries.iterator()
		while (it.hasNext()) {
			val (id, tracked) = it.next()
			val entity = level.getEntity(id)
			val alive = entity != null && entity.isAlive && !entity.isRemoved && entity.uuid == tracked.uuid
			if (!alive) tracked.entityRemoved = true
			val rem = tracked.prediction.remainingTicks(serverTick)
			if (tracked.entityRemoved) {
				if (!BloodCampLogic.shouldRetainAfterRemoval(tracked.clicked, rem, tickOffset, tracked.jitterTicks)) {
					it.remove()
				}
			} else if (rem < -35) {
				it.remove()
			}
		}
		val now = monotonicMillis()
		val mobIt = clickedMobs.entries.iterator()
		while (mobIt.hasNext()) {
			if (now - mobIt.next().value > 700L) mobIt.remove()
		}
		if (isAutoAllowed(mc)) {
			processAutoActions(mc)
			updateAutoEnter(mc, now)
		} else {
			rotation.clear()
			portalRotation.clear()
			VanillaClickController.cancel(VanillaClickSource.BLOOD_CAMP)
			autoEnterCommand = BloodAutoEnterCommand.EMPTY
		}
	}

	private fun updateAutoEnter(mc: Minecraft, nowMs: Long) {
		if (!state.bool(BloodCampModule.AUTO_ENTER) || !canInteract(mc)) {
			autoEnterCommand = BloodAutoEnterCommand.EMPTY
			portalRotation.clear()
			return
		}
		val player = mc.player ?: return
		val stats = DungeonMapService.stats ?: return
		val portal = resolveBloodPortal(mc) ?: run {
			autoEnterCommand = BloodAutoEnterCommand.EMPTY
			return
		}
		if (resolveWatcher(mc) != null || predictions.isNotEmpty()) {
			bloodStarted = true
		}
		val hasActivePredictions = predictions.values.any { !it.entityRemoved && !it.clicked }
		val hasLivingBloodMobs = if (bloodCleared || stats.bloodDone || portal.open) false else hasAliveBloodMob(mc)
		val cleared = BloodCampLogic.isBloodClearedForAutoEnter(
			watcherClearedChat = bloodCleared,
			watcherDoneSpawning = watcherDoneSpawning,
			statsBloodDone = stats.bloodDone,
			portalOpen = portal.open,
			hasActivePredictions = hasActivePredictions,
			hasAliveBloodMob = hasLivingBloodMobs,
		)
		val paul = DungeonMapService.isPaulActive || mapState.bool(DungeonMapModule.PAUL_EZPZ)
		val score = DungeonScoreCalculator.calculate(stats, paulEzpz = paul).total
		autoEnterCommand = autoEnter.tick(
			enabled = true,
			bloodStarted = bloodStarted,
			bloodCleared = cleared,
			score = score,
			portal = portal,
			playerX = player.x,
			playerY = player.y,
			playerZ = player.z,
			playerYaw = player.yRot.toDouble(),
			nowMs = nowMs,
			playerPitch = player.xRot.toDouble(),
		)
		val armHandoff = autoEnter.phase == BloodAutoEnterPhase.ENTERING ||
			(score >= 300 && (autoEnter.phase == BloodAutoEnterPhase.FACING_PORTAL || autoEnter.phase == BloodAutoEnterPhase.PRE_ENTER_BACKING))
		if (armHandoff) {
			AutoGyroService.armPortalHandoff(mc, nowMs)
		}
	}

	private fun hasAliveBloodMob(mc: Minecraft): Boolean {
		val level = mc.level ?: return false
		val player = mc.player ?: return false
		for (entity in level.entitiesForRendering()) {
			if (entity === player || entity !is LivingEntity || !entity.isAlive || entity.isRemoved) continue
			if (isBloodMob(mc, entity)) return true
		}
		return false
	}

	private fun resolveBloodPortal(mc: Minecraft): BloodPortalInfo? {
		val level = mc.level ?: return null
		val player = mc.player ?: return null
		val snap = DungeonMapService.snapshot
		val bloodCell = snap?.cells?.entries?.firstOrNull { it.value.type == RoomType.BLOOD }?.key
		val col = bloodCell?.first ?: (((player.x - DungeonWorldScanner.START_X) / DungeonWorldScanner.ROOM_STEP.toDouble()).roundToInt().coerceIn(0, 5))
		val row = bloodCell?.second ?: (((player.z - DungeonWorldScanner.START_Z) / DungeonWorldScanner.ROOM_STEP.toDouble()).roundToInt().coerceIn(0, 5))
		val centerX = DungeonWorldScanner.START_X + col * DungeonWorldScanner.ROOM_STEP
		val centerZ = DungeonWorldScanner.START_Z + row * DungeonWorldScanner.ROOM_STEP
		val floorY = kotlin.math.floor(player.y).toInt().coerceIn(68, 72)

		val dirs = arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
		val pos = BlockPos.MutableBlockPos()
		var portalSumX = 0.0
		var portalSumY = 0.0
		var portalSumZ = 0.0
		var portalBlocks = 0
		var openDir: Pair<Int, Int>? = null
		var bestFrameDir: Pair<Int, Int>? = null
		var bestFrameCount = 0
		var doorwayDir: Pair<Int, Int>? = null
		var doorwayMatches = 0

		for ((ux, uz) in dirs) {
			val px = -uz
			val pz = ux
			var frameCount = 0
			var dirPortalCount = 0
			var sumX = 0.0
			var sumY = 0.0
			var sumZ = 0.0
			for (dist in 13..15) {
				for (lateral in -2..2) {
					for (dy in 0..4) {
						val bx = centerX + ux * dist + px * lateral
						val by = floorY + dy
						val bz = centerZ + uz * dist + pz * lateral
						pos.set(bx, by, bz)
						val block = level.getBlockState(pos).block
						if (block === Blocks.NETHER_PORTAL || block === Blocks.END_PORTAL) {
							dirPortalCount++
							sumX += bx + 0.5
							sumY += by + 0.5
							sumZ += bz + 0.5
						} else if (block === Blocks.OBSIDIAN || block === Blocks.COAL_BLOCK) {
							frameCount++
						}
					}
				}
			}
			var seamAir = 0
			for (lateral in -1..1) {
				for (dy in 0..2) {
					pos.set(centerX + ux * DungeonWorldScanner.HALF_ROOM + px * lateral, floorY + dy, centerZ + uz * DungeonWorldScanner.HALF_ROOM + pz * lateral)
					if (level.getBlockState(pos).isAir) seamAir++
				}
			}
			if (seamAir >= 6) {
				doorwayDir = (-ux) to (-uz)
				doorwayMatches++
			}
			if (dirPortalCount > portalBlocks) {
				portalBlocks = dirPortalCount
				portalSumX = sumX
				portalSumY = sumY
				portalSumZ = sumZ
				openDir = ux to uz
			}
			if (frameCount >= 2 && frameCount > bestFrameCount) {
				bestFrameCount = frameCount
				bestFrameDir = ux to uz
			}
		}

		if (openDir != null && portalBlocks > 0) {
			val (ux, uz) = openDir
			val ex = portalSumX / portalBlocks
			val ey = (portalSumY / portalBlocks).coerceIn(floorY + 0.8, floorY + 2.2)
			val ez = portalSumZ / portalBlocks
			val info = BloodPortalInfo(
				enterX = ex + ux * 0.25,
				enterY = ey,
				enterZ = ez + uz * 0.25,
				preEnterX = ex,
				preEnterZ = ez,
				dirX = ux,
				dirZ = uz,
				open = true,
			)
			cachedPortal = info
			return info
		}

		val doorInferredDir = snap?.let { BloodCampLogic.inferPortalDirectionFromDoors(col, row, it.doors) }
		val uniqueDoorwayDir = if (doorwayMatches == 1) doorwayDir else null
		val dir = doorInferredDir ?: uniqueDoorwayDir ?: bestFrameDir ?: cachedPortal?.let { it.dirX to it.dirZ } ?: return null

		val (ux, uz) = dir
		val info = BloodPortalInfo(
			enterX = centerX + ux * 14.5 + 0.5,
			enterY = floorY + 1.2,
			enterZ = centerZ + uz * 14.5 + 0.5,
			preEnterX = centerX + ux * 14.2 + 0.5,
			preEnterZ = centerZ + uz * 14.2 + 0.5,
			dirX = ux,
			dirZ = uz,
			open = false,
		)
		cachedPortal = info
		return info
	}

	private fun triggerBanner(mc: Minecraft, text: String, playSound: Boolean) {
		alertTitleText = text
		alertTitleUntilMs = monotonicMillis() + 2500L
		if (playSound) {
			mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 1.5f, 1.0f))
		}
	}

	fun onFrameRender(mc: Minecraft) {
		if (!isAutoAllowed(mc) || !canInteract(mc) || AutoGyroService.isBossMoveActive() || mc.options.smoothCamera) {
			rotation.clear()
			portalRotation.clear()
			return
		}
		val cmd = autoEnterCommand
		if (state.bool(BloodCampModule.AUTO_ENTER) && cmd.wantYaw != null && cmd.wantPitch != null) {
			rotation.clear()
			stepPortalAim(mc, cmd)
			return
		}
		portalRotation.clear()
		val autoMode = state.int(BloodCampModule.AUTO_MODE)
		if (autoMode != BloodCampModule.MODE_AUTO) return
		stepAutoAim(mc)
	}

	private fun stepPortalAim(mc: Minecraft, cmd: BloodAutoEnterCommand) {
		val player = mc.player ?: return
		if (BloodCampLogic.isUserMouseActive(monotonicMillis(), lastUserMouseMoveMs, holdMs = 300L)) {
			portalRotation.clear()
			return
		}
		val wantYaw = cmd.wantYaw ?: return
		val wantPitch = cmd.wantPitch ?: return
		val moved = portalRotation.advance(
			targetId = cmd.targetId,
			yaw = player.yRot.toDouble(),
			pitch = player.xRot.toDouble(),
			wantYaw = wantYaw,
			wantPitch = wantPitch,
			nowNs = System.nanoTime(),
			maxDurationSeconds = 1.55,
		)
		if (!moved) return
		val scoped = MouseQuantizerLogic.isScopedSensitivity(mc.options.cameraType.isFirstPerson, player.isScoping)
		val turnUnits = MouseQuantizerLogic.turnUnitsPerCount(mc.options.sensitivity().get(), scoped)
		val degPerCount = MouseQuantizerLogic.degreesPerCount(turnUnits)
		val yawCounts = MouseQuantizerLogic.nearestCounts(portalRotation.stepYaw, player.yRot, degPerCount)
		val pitchCounts = MouseQuantizerLogic.nearestCounts(portalRotation.stepPitch, player.xRot, degPerCount)
		if (yawCounts != 0L || pitchCounts != 0L) {
			player.turn(yawCounts * turnUnits, pitchCounts * turnUnits)
		}
	}

	private fun stepAutoAim(mc: Minecraft) {
		val player = mc.player ?: return
		if (firstWave || BloodCampLogic.isUserMouseActive(monotonicMillis(), lastUserMouseMoveMs)) {
			rotation.clear()
			return
		}
		val tickOffset = state.number(BloodCampModule.TICK_OFFSET).roundToInt()
		val candidate = predictions.values
			.filter {
				!it.prediction.firstWave &&
					it.prediction.hasDirection() &&
					!it.clicked &&
					it.prediction.remainingTicks(serverTick) >= -(tickOffset + it.jitterTicks + 14)
			}
			.minByOrNull { it.prediction.remainingTicks(serverTick) }
		if (candidate == null) {
			rotation.clear()
			return
		}
		val boxSize = state.number(BloodCampModule.BOX_SIZE).coerceIn(0.5, 1.5)
		val eye = player.eyePosition
		val targetX = candidate.prediction.endX
		val targetY = boxCenterY(candidate.prediction.endY, boxSize)
		val targetZ = candidate.prediction.endZ
		val dx = targetX - eye.x
		val dy = targetY - eye.y
		val dz = targetZ - eye.z
		val horiz = hypot(dx, dz)
		if (horiz < 1e-4) return
		val wantYaw = Math.toDegrees(atan2(-dx, dz))
		val wantPitch = Math.toDegrees(-atan2(dy, horiz)).coerceIn(-85.0, 85.0)
		val remSec = max(0.20, candidate.prediction.remainingMillis(serverTick) / 1000.0)
		val modelMode = if (state.int(BloodCampModule.ROTATION_MODEL) == 1) {
			BloodCampModule.ROTATION_MLP
		} else {
			BloodCampModule.ROTATION_MDN
		}
		val moved = rotation.advance(
			id = candidate.uuid,
			yaw = player.yRot.toDouble(),
			pitch = player.xRot.toDouble(),
			wantYaw = wantYaw,
			wantPitch = wantPitch,
			now = System.nanoTime(),
			mode = modelMode,
			radius = 0.75,
			maxDurationSeconds = remSec.coerceAtMost(1.25),
		)
		if (!moved) return
		val scoped = MouseQuantizerLogic.isScopedSensitivity(mc.options.cameraType.isFirstPerson, player.isScoping)
		val turnUnits = MouseQuantizerLogic.turnUnitsPerCount(mc.options.sensitivity().get(), scoped)
		val degPerCount = MouseQuantizerLogic.degreesPerCount(turnUnits)
		val yawCounts = MouseQuantizerLogic.nearestCounts(rotation.stepYaw, player.yRot, degPerCount)
		val pitchCounts = MouseQuantizerLogic.nearestCounts(rotation.stepPitch, player.xRot, degPerCount)
		if (yawCounts != 0L || pitchCounts != 0L) {
			player.turn(yawCounts * turnUnits, pitchCounts * turnUnits)
		}
	}

	private fun processAutoActions(mc: Minecraft) {
		val autoMode = state.int(BloodCampModule.AUTO_MODE)
		if (autoMode == BloodCampModule.MODE_OFF || firstWave || moveTimer.remainingTicks(serverTick) > 0L || !canInteract(mc)) return
		val useClick = when (autoMode) {
			BloodCampModule.MODE_CLICK -> true
			BloodCampModule.MODE_TRIGGERBOT -> false
			BloodCampModule.MODE_AUTO -> state.int(BloodCampModule.AUTO_ACTION) == BloodCampModule.ACTION_CLICK
			else -> return
		}
		if (useClick) {
			processTimedClick(mc)
		} else {
			processTriggerbot(mc)
		}
	}

	private fun recordFirstWaveMobs(mc: Minecraft) {
		val level = mc.level ?: return
		val player = mc.player ?: return
		for (entity in level.entitiesForRendering()) {
			if (entity !is LivingEntity || !entity.isAlive || entity.isRemoved || entity === player) continue
			if (isBloodMob(mc, entity)) {
				firstWaveMobIds.add(entity.id)
			}
		}
	}

	private fun processTimedClick(mc: Minecraft) {
		val player = mc.player ?: return
		val eye = player.eyePosition
		val look = player.lookAngle
		val boxSize = state.number(BloodCampModule.BOX_SIZE).coerceIn(0.5, 1.5)
		val tickOffset = state.number(BloodCampModule.TICK_OFFSET).roundToInt()
		for (tracked in predictions.values) {
			if (tracked.clicked || tracked.prediction.firstWave || !tracked.prediction.hasDirection()) continue
			val rem = tracked.prediction.remainingTicks(serverTick)
			if (!BloodCampLogic.isClickWindowDue(rem, tickOffset, tracked.jitterTicks)) continue
			val hit = BloodCampLogic.isRayHittingBox(
				eyeX = eye.x,
				eyeY = eye.y,
				eyeZ = eye.z,
				lookX = look.x,
				lookY = look.y,
				lookZ = look.z,
				boxCenterX = tracked.prediction.endX,
				boxCenterY = boxCenterY(tracked.prediction.endY, boxSize),
				boxCenterZ = tracked.prediction.endZ,
				boxSize = boxSize,
				maxDistance = 30.0,
			)
			if (hit) {
				if (dispatchClick(mc)) {
					tracked.clicked = true
					if (tracked.entityRemoved) predictions.remove(tracked.entityId)
				}
				return
			}
		}
	}

	private fun processTriggerbot(mc: Minecraft) {
		val player = mc.player ?: return
		val level = mc.level ?: return
		val now = monotonicMillis()
		if (now - lastTriggerClickMs < 110L) return
		val eye = player.eyePosition
		val look = player.lookAngle
		val maxRange = 28.0
		val end = eye.add(look.scale(maxRange))
		val blockHit = level.clip(ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
		var nearestDistSq = if (blockHit.type != HitResult.Type.MISS) {
			blockHit.location.distanceToSqr(eye)
		} else {
			maxRange * maxRange
		}
		val remMoveTicks = moveTimer.remainingTicks(serverTick)
		var target: LivingEntity? = null
		for (entity in level.entitiesForRendering()) {
			if (entity !is LivingEntity || !entity.isAlive || entity.isRemoved) continue
			if (entity === player || entity.id in clickedMobs) continue
			if (!BloodCampLogic.canRunTriggerbot(firstWave, remMoveTicks, entity.id, firstWaveMobIds)) continue
			if (!isBloodMob(mc, entity)) continue
			if (entity.distanceToSqr(player) > maxRange * maxRange) continue
			val hit = entity.boundingBox.inflate(0.35).clip(eye, end)
			if (hit.isPresent) {
				val distSq = hit.get().distanceToSqr(eye)
				if (distSq < nearestDistSq) {
					nearestDistSq = distSq
					target = entity
				}
			}
		}
		if (target != null && dispatchClick(mc)) {
			clickedMobs[target.id] = now
			lastTriggerClickMs = now
			var bestMatch: TrackedPrediction? = null
			var bestDistSq = Double.MAX_VALUE
			for (tracked in predictions.values) {
				val dx = tracked.prediction.endX - target.x
				val dz = tracked.prediction.endZ - target.z
				val distSq = dx * dx + dz * dz
				val rem = tracked.prediction.remainingTicks(serverTick)
				if (BloodCampLogic.canMatchTriggerKill(tracked.clicked, tracked.entityRemoved, rem, distSq) && distSq < bestDistSq) {
					bestDistSq = distSq
					bestMatch = tracked
				}
			}
			if (bestMatch != null) {
				bestMatch.clicked = true
				if (bestMatch.entityRemoved) predictions.remove(bestMatch.entityId)
			}
		}
	}

	private fun isBloodMob(mc: Minecraft, entity: LivingEntity): Boolean {
		if (entity is ArmorStand || entity is Bat || entity is WitherBoss) return false
		if (entity.id == watcherEntityId) return false
		if (entity is Player) {
			if (!BloodCampLogic.isBloodNpcPlayer(entity.uuid.version(), entity.isInvisible)) return false
		} else if (entity !is Mob || entity.isInvisible) {
			return false
		}
		val watcher = resolveWatcher(mc)
		if (watcher != null && watcher.isAlive) {
			if (entity.id == watcher.id) return false
			return entity.distanceToSqr(watcher) <= 24.0 * 24.0
		}
		return isInBloodRoom(entity.x, entity.z)
	}

	private fun dispatchClick(mc: Minecraft): Boolean {
		val player = mc.player ?: return false
		val mode = mc.gameMode ?: return false
		if (player.isHandsBusy || player.isUsingItem || mode.isDestroying) return false
		val button = if (state.int(BloodCampModule.CLICK_TYPE) == BloodCampModule.CLICK_RIGHT) {
			VanillaClickButton.RIGHT
		} else {
			VanillaClickButton.LEFT
		}
		return VanillaClickController.request(
			source = VanillaClickSource.BLOOD_CAMP,
			button = button,
			ttlMs = 350L,
			validate = { isAutoAllowed(it) && canInteract(it) },
		)
	}

	fun emit(mc: Minecraft) {
		if (!isVisualActive() || !state.bool(BloodCampModule.HELPER) || predictions.isEmpty()) return
		val level = mc.level ?: return
		val frameNanos = System.nanoTime()
		val deltaSec = if (lastRenderNanos == 0L) 0.016 else ((frameNanos - lastRenderNanos) / 1_000_000_000.0).coerceIn(0.0, 0.1)
		lastRenderNanos = frameNanos
		val smoothAlpha = (1.0 - exp(-22.0 * deltaSec)).coerceIn(0.0, 1.0)
		val partialTick = mc.deltaTracker.getGameTimeDeltaPartialTick(false)

		val palette = BloodCampPalette.select(state.int(BloodCampModule.PALETTE))
		val monochrome = palette.monochrome
		val boxSize = state.number(BloodCampModule.BOX_SIZE).coerceIn(0.5, 1.5)
		val half = boxSize * 0.5
		val showLine = state.bool(BloodCampModule.SHOW_LINE)
		val showTimer = state.bool(BloodCampModule.SHOW_TIMER)
		val shimmerBase = (frameNanos % SHIMMER_CYCLE_NANOS.toLong()) / SHIMMER_CYCLE_NANOS
		val waveSeconds = frameNanos / 1_000_000_000.0

		for ((entityId, tracked) in predictions) {
			if (!BloodCampLogic.shouldRenderPrediction(tracked.clicked, tracked.entityRemoved)) continue
			val pred = tracked.prediction
			if (!pred.hasDirection()) continue
			val remMs = pred.remainingMillis(serverTick)
			val ready = remMs <= 0L || tracked.entityRemoved

			val endPoint = Vec3(pred.endX, pred.endY, pred.endZ)
			val prevSmooth = tracked.smoothedEnd
			val drawEnd = if (prevSmooth == null || prevSmooth.distanceToSqr(endPoint) > 9.0) {
				endPoint
			} else {
				prevSmooth.lerp(endPoint, smoothAlpha)
			}
			tracked.smoothedEnd = drawEnd

			val minYOffset = 1.5
			val centerYOffset = minYOffset + half
			val endBox = AABB(
				drawEnd.x - half, drawEnd.y + minYOffset, drawEnd.z - half,
				drawEnd.x + half, drawEnd.y + minYOffset + boxSize, drawEnd.z + half,
			)
			val endCenter = Vec3(drawEnd.x, drawEnd.y + centerYOffset, drawEnd.z)
			val timerScale = 0.85f
			val timerPos = endCenter.add(0.0, 0.25 * timerScale, 0.0)

			val liveEntity = if (!tracked.entityRemoved) level.getEntity(entityId) else null
			val livePos = if (liveEntity != null && liveEntity.isAlive) {
				liveEntity.getPosition(partialTick)
			} else {
				Vec3(pred.lastX, pred.lastY, pred.lastZ)
			}
			val pingBox = AABB(
				livePos.x - half, livePos.y + minYOffset, livePos.z - half,
				livePos.x + half, livePos.y + minYOffset + boxSize, livePos.z + half,
			)
			val liveCenter = Vec3(livePos.x, livePos.y + centerYOffset, livePos.z)

			if (monochrome) {
				val entityPhase = shimmerBase + (entityId * 0.17)
				if (!ready) {
					drawShimmerBox(pingBox, entityPhase + 0.35, false)
				}
				drawShimmerBox(endBox, entityPhase, ready)
				if (!ready && showLine) {
					drawShimmerLine(liveCenter, endCenter, entityPhase)
				}
				if (showTimer) {
					val timerRgb = BloodCampPalette.shimmerWhite(entityPhase, ready || remMs <= 500L)
					val label = BloodCampLogic.formatCountdown(remMs)
					val style = TextGizmo.Style.forColorAndCentered((0xFF shl 24) or timerRgb).withScale(timerScale)
					Gizmos.billboardText(label, timerPos, style).setAlwaysOnTop()
				}
			} else {
				val totalMs = max(1L, pred.totalTicks() * 50L)
				val progress = (1.0 - remMs.toDouble() / totalMs.toDouble()).coerceIn(0.0, 1.0)
				val wave = 0.5 + 0.5 * sin(waveSeconds * WAVE_RAD_PER_SEC + entityId * 0.7)
				val bottomRgb = palette.bottom(progress, wave, ready)
				val topRgb = palette.top(progress, wave, ready)

				if (!ready) {
					Gizmos.cuboid(pingBox, GizmoStyle.stroke((0xFF shl 24) or palette.tracker, LINE_WIDTH)).setAlwaysOnTop()
				}
				drawGradientBox(endBox, bottomRgb, topRgb)
				if (!ready && showLine) {
					drawGradientLine(liveCenter, endCenter, palette.tracker, bottomRgb, GRADIENT_SEGMENTS)
				}
				if (showTimer) {
					val timerRgb = palette.timerColor(remMs, ready)
					val label = BloodCampLogic.formatCountdown(remMs)
					val style = TextGizmo.Style.forColorAndCentered((0xFF shl 24) or timerRgb).withScale(timerScale)
					Gizmos.billboardText(label, timerPos, style).setAlwaysOnTop()
				}
			}
		}
	}

	private fun drawShimmerBox(box: AABB, phase: Double, ready: Boolean) {
		val b00 = Vec3(box.minX, box.minY, box.minZ)
		val b10 = Vec3(box.maxX, box.minY, box.minZ)
		val b11 = Vec3(box.maxX, box.minY, box.maxZ)
		val b01 = Vec3(box.minX, box.minY, box.maxZ)
		val t00 = Vec3(box.minX, box.maxY, box.minZ)
		val t10 = Vec3(box.maxX, box.maxY, box.minZ)
		val t11 = Vec3(box.maxX, box.maxY, box.maxZ)
		val t01 = Vec3(box.minX, box.maxY, box.maxZ)

		val c0 = BloodCampPalette.shimmerWhite(phase + 0.00, ready)
		val c1 = BloodCampPalette.shimmerWhite(phase + 0.25, ready)
		val c2 = BloodCampPalette.shimmerWhite(phase + 0.50, ready)
		val c3 = BloodCampPalette.shimmerWhite(phase + 0.75, ready)
		val t0 = BloodCampPalette.shimmerWhite(phase + 0.15, ready)
		val t1 = BloodCampPalette.shimmerWhite(phase + 0.40, ready)
		val t2 = BloodCampPalette.shimmerWhite(phase + 0.65, ready)
		val t3 = BloodCampPalette.shimmerWhite(phase + 0.90, ready)

		drawGradientLine(b00, b10, c0, c1, 3)
		drawGradientLine(b10, b11, c1, c2, 3)
		drawGradientLine(b11, b01, c2, c3, 3)
		drawGradientLine(b01, b00, c3, c0, 3)

		drawGradientLine(t00, t10, t0, t1, 3)
		drawGradientLine(t10, t11, t1, t2, 3)
		drawGradientLine(t11, t01, t2, t3, 3)
		drawGradientLine(t01, t00, t3, t0, 3)

		drawGradientLine(b00, t00, c0, t0, 4)
		drawGradientLine(b10, t10, c1, t1, 4)
		drawGradientLine(b11, t11, c2, t2, 4)
		drawGradientLine(b01, t01, c3, t3, 4)
	}

	private fun drawShimmerLine(from: Vec3, to: Vec3, phase: Double) {
		var prev = from
		for (i in 1..GRADIENT_SEGMENTS) {
			val t = i.toDouble() / GRADIENT_SEGMENTS
			val midT = (i - 0.5) / GRADIENT_SEGMENTS
			val next = from.lerp(to, t)
			val rgb = BloodCampPalette.shimmerWhite(phase - midT * 0.65, false)
			Gizmos.line(prev, next, (0xFF shl 24) or rgb, LINE_WIDTH).setAlwaysOnTop()
			prev = next
		}
	}

	private fun drawGradientBox(box: AABB, bottomRgb: Int, topRgb: Int) {
		val b00 = Vec3(box.minX, box.minY, box.minZ)
		val b10 = Vec3(box.maxX, box.minY, box.minZ)
		val b11 = Vec3(box.maxX, box.minY, box.maxZ)
		val b01 = Vec3(box.minX, box.minY, box.maxZ)
		val t00 = Vec3(box.minX, box.maxY, box.minZ)
		val t10 = Vec3(box.maxX, box.maxY, box.minZ)
		val t11 = Vec3(box.maxX, box.maxY, box.maxZ)
		val t01 = Vec3(box.minX, box.maxY, box.maxZ)

		val bottomArgb = (0xFF shl 24) or bottomRgb
		val topArgb = (0xFF shl 24) or topRgb
		Gizmos.line(b00, b10, bottomArgb, LINE_WIDTH).setAlwaysOnTop()
		Gizmos.line(b10, b11, bottomArgb, LINE_WIDTH).setAlwaysOnTop()
		Gizmos.line(b11, b01, bottomArgb, LINE_WIDTH).setAlwaysOnTop()
		Gizmos.line(b01, b00, bottomArgb, LINE_WIDTH).setAlwaysOnTop()
		Gizmos.line(t00, t10, topArgb, LINE_WIDTH).setAlwaysOnTop()
		Gizmos.line(t10, t11, topArgb, LINE_WIDTH).setAlwaysOnTop()
		Gizmos.line(t11, t01, topArgb, LINE_WIDTH).setAlwaysOnTop()
		Gizmos.line(t01, t00, topArgb, LINE_WIDTH).setAlwaysOnTop()

		drawGradientLine(b00, t00, bottomRgb, topRgb, 4)
		drawGradientLine(b10, t10, bottomRgb, topRgb, 4)
		drawGradientLine(b11, t11, bottomRgb, topRgb, 4)
		drawGradientLine(b01, t01, bottomRgb, topRgb, 4)
	}

	private fun drawGradientLine(from: Vec3, to: Vec3, fromRgb: Int, toRgb: Int, segments: Int) {
		var prev = from
		for (i in 1..segments) {
			val t = i.toDouble() / segments
			val midT = (i - 0.5) / segments
			val next = from.lerp(to, t)
			val rgb = BloodCampPalette.interpolate(fromRgb, toRgb, midT)
			Gizmos.line(prev, next, (0xFF shl 24) or rgb, LINE_WIDTH).setAlwaysOnTop()
			prev = next
		}
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		val player = mc.player ?: return
		if (mc.gui.hud.isHidden() || GuiController.isOpen()) return
		val font = mc.font
		val playerClass = DungeonMapService.playerClass(player.gameProfile.name())
		val alertsAllowed = !state.bool(BloodCampModule.SKIP_ALERT_MAGE_ONLY) || playerClass == DungeonClass.MAGE

		if (state.bool(BloodCampModule.MOVE_TIMER) && alertsAllowed) {
			val remTicks = moveTimer.remainingTicks(serverTick)
			if (remTicks > 0L) {
				val label = BloodCampLogic.formatCountdown(remTicks * 50L)
				val palette = BloodCampPalette.select(state.int(BloodCampModule.PALETTE))
				val color = if (palette.monochrome) {
					val shimmerBase = (System.nanoTime() % SHIMMER_CYCLE_NANOS.toLong()) / SHIMMER_CYCLE_NANOS
					(0xFF shl 24) or BloodCampPalette.shimmerWhite(shimmerBase, true)
				} else {
					0xFFFF5555.toInt()
				}
				val pos = state.value(BloodCampModule.POSITION) as HudPosition
				val anchorX = (pos.x / 10000.0f).coerceIn(0f, 1f)
				val anchorY = (pos.y / 10000.0f).coerceIn(0f, 1f)
				val w = font.width(label)
				val drawX = (max(0f, graphics.guiWidth() - w.toFloat()) * anchorX).roundToInt()
				val drawY = (max(0f, graphics.guiHeight() - 10f) * anchorY).roundToInt()
				graphics.text(font, label, drawX, drawY, color, true)
			}
		}
		val banner = alertTitleText
		if (banner != null && monotonicMillis() < alertTitleUntilMs) {
			graphics.pose().pushMatrix()
			try {
				graphics.pose().translate(graphics.guiWidth() * 0.5f, graphics.guiHeight() * 0.42f)
				graphics.pose().scale(2.5f, 2.5f)
				graphics.centeredText(font, banner, 0, 0, 0xFFFFFFFF.toInt())
			} finally {
				graphics.pose().popMatrix()
			}
		}
	}

	private fun boxCenterY(endY: Double, boxSize: Double): Double = endY + 1.5 + boxSize * 0.5

	private fun resolveWatcher(mc: Minecraft): Zombie? {
		val level = mc.level ?: return null
		if (watcherEntityId >= 0) {
			val existing = level.getEntity(watcherEntityId) as? Zombie
			if (existing != null && existing.isAlive && !existing.isRemoved) return existing
			watcherEntityId = -1
		}
		for (entity in level.entitiesForRendering()) {
			if (entity !is Zombie || !entity.isAlive || entity.isRemoved) continue
			val head = entity.getItemBySlot(EquipmentSlot.HEAD)
			if (head.isEmpty || !head.`is`(Items.PLAYER_HEAD)) continue
			if (BloodCampSkulls.isWatcherSkull(extractSkullTexture(head))) {
				watcherEntityId = entity.id
				return entity
			}
		}
		return null
	}

	private fun isInBloodRoom(x: Double, z: Double): Boolean {
		val snap = DungeonMapService.snapshot ?: return false
		val cell = DungeonWorldScanner.worldToCellIndex(x, z, snap.gridCols, snap.gridRows)
		if (cell !in 0 until (snap.gridCols * snap.gridRows)) return false
		return snap.cells[(cell % snap.gridCols) to (cell / snap.gridCols)]?.type == RoomType.BLOOD
	}

	private fun isVisualActive(): Boolean =
		state.enabled && DungeonMapService.inDungeon && !DungeonMapService.inBoss

	private fun isPlayerInBloodRoom(mc: Minecraft): Boolean {
		val player = mc.player ?: return false
		val snap = DungeonMapService.snapshot
		val cell = if (snap != null) {
			val idx = DungeonWorldScanner.worldToCellIndex(player.x, player.z, snap.gridCols, snap.gridRows)
			if (idx in 0 until (snap.gridCols * snap.gridRows)) {
				snap.cells[(idx % snap.gridCols) to (idx / snap.gridCols)]
			} else null
		} else null
		val watcher = resolveWatcher(mc)
		val nearWatcher = watcher != null && watcher.isAlive && player.distanceToSqr(watcher) <= 18.0 * 18.0
		return BloodCampLogic.allowsAutoInRoom(
			inBloodRoom = cell?.type == RoomType.BLOOD,
			playerCellKnown = cell != null,
			nearWatcher = nearWatcher,
		)
	}

	private fun isAutoAllowed(mc: Minecraft): Boolean {
		if (!isVisualActive()) return false
		val player = mc.player ?: return false
		if (!isPlayerInBloodRoom(mc)) return false
		if (state.bool(BloodCampModule.MAGE_ONLY)) {
			if (DungeonMapService.playerClass(player.gameProfile.name()) != DungeonClass.MAGE) return false
		}
		return true
	}

	private fun canInteract(mc: Minecraft): Boolean {
		val player = mc.player ?: return false
		return mc.level != null && mc.gameMode != null && player.isAlive && !player.isSpectator &&
			!GuiController.isOpen() && mc.gui.screen() == null && mc.gui.overlay() == null &&
			mc.isWindowActive && !mc.isPaused && mc.mouseHandler.isMouseGrabbed
	}

	private fun extractSkullTexture(stack: ItemStack): String? {
		if (stack.isEmpty) return null
		val profile = stack.get(DataComponents.PROFILE) ?: return null
		val props = profile.partialProfile().properties().get("textures")
		for (prop in props) {
			if (prop.value().isNotEmpty()) return prop.value()
		}
		return null
	}

	private fun syncEditorStub() {
		val version = ModuleRegistry.version
		if (version == lastVersion) return
		lastVersion = version
		panel = BloodCampMoveTimerPanel.buildEditorStub(state)
	}
}
