package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.client.VanillaClickController
import com.hydraaddons.general.GyroHelperLogic
import com.hydraaddons.util.VanillaClickButton
import com.hydraaddons.util.VanillaClickSource
import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.util.skyBlockItemId
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Input
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.shapes.CollisionContext
import kotlin.math.hypot
import kotlin.math.roundToLong

object AutoGyroService {
	private val state = requireNotNull(ModuleRegistry.state(AutoGyroModule.ID))
	private val bloodCampState = requireNotNull(ModuleRegistry.state(BloodCampModule.ID))
	private val controller = AutoGyroController()
	private val mover = AutoGyroMoveController()
	private val rotation = GyroHumanRotation.forGyroAim()

	@Volatile private var pressForward = false
	@Volatile private var portalHandoffUntilMs = 0L
	@Volatile private var bossMoveTriggered = false
	private var desiredYaw: Double? = null
	private var desiredPitch: Double? = null
	private var desiredTargetId = 0
	private var desiredMaxDuration = 0.85
	private var fallbackAimSeq = 500

	fun isEnabled(): Boolean = state.enabled

	fun isBossMoveActive(): Boolean = state.enabled && bossMoveTriggered

	fun armPortalHandoff(mc: Minecraft, nowMs: Long) {
		val eligible = AutoGyroLogic.allowsSeamlessPortalHandoff(
			autoGyroEnabled = state.enabled,
			autoMoveEnabled = state.bool(AutoGyroModule.AUTO_MOVE),
			autoEnterEnabled = bloodCampState.enabled && bloodCampState.bool(BloodCampModule.AUTO_ENTER),
			floorNumber = DungeonMapService.stats?.floor?.number ?: 0,
			classAllowed = isClassAllowed(mc),
		)
		if (eligible) {
			portalHandoffUntilMs = nowMs + 4_500L
		}
	}

	fun clearPortalHandoff() {
		portalHandoffUntilMs = 0L
	}

	fun reset() {
		controller.reset()
		mover.reset()
		rotation.clear()
		pressForward = false
		portalHandoffUntilMs = 0L
		VanillaClickController.cancel(VanillaClickSource.AUTO_GYRO)
		bossMoveTriggered = false
		desiredYaw = null
		desiredPitch = null
	}

	fun cancelPending() {
		controller.cancelPending()
		mover.onUserMoveInput()
		rotation.clear()
		pressForward = false
		portalHandoffUntilMs = 0L
		VanillaClickController.cancel(VanillaClickSource.AUTO_GYRO)
		desiredYaw = null
		desiredPitch = null
	}

	fun onUserMouseMove(dx: Double, dy: Double) {
		if (dx * dx + dy * dy <= 1e-8) return
		mover.onUserMouseMove(monotonicMillis())
		rotation.clear()
	}

	fun applyMovementInput(manual: Input): Input? {
		if (manual.forward || manual.backward || manual.left || manual.right || manual.jump) {
			pressForward = false
			portalHandoffUntilMs = 0L
			mover.onUserMoveInput()
			return null
		}
		if (!state.enabled || !state.bool(AutoGyroModule.AUTO_MOVE) || !isF6Floor()) {
			return null
		}
		val mc = Minecraft.getInstance()
		if (!canInteract(mc)) return null
		if (pressForward && (DungeonMapService.inBoss || bossMoveTriggered)) {
			return Input(true, false, false, false, false, manual.shift, manual.sprint)
		}
		if (!bossMoveTriggered && isPortalHandoffActive(monotonicMillis())) {
			val player = mc.player ?: return null
			if (isClassAllowed(mc) && (DungeonMapService.inBoss || DungeonFloor.F6.inBossBounds(player.x, player.y, player.z))) {
				return Input(true, false, false, false, false, manual.shift, manual.sprint)
			}
		}
		return null
	}

	fun onChat(content: Component) {
		if (!isF6Boss()) return
		controller.onChat(content.string)
		if (controller.waveState == AutoGyroWave.DONE) {
			pressForward = false
			portalHandoffUntilMs = 0L
			VanillaClickController.cancel(VanillaClickSource.AUTO_GYRO)
			mover.reset()
			rotation.clear()
			desiredYaw = null
			desiredPitch = null
		}
	}

	fun onTerracottaTimerTick() {
		if (!state.enabled || !isF6Boss()) return
		val mc = Minecraft.getInstance()
		if (!isClassAllowed(mc)) return
		val serverTick = TerracottaTimerService.currentServerTick()
		val lastCast = controller.lastCastServerTick()
		if (lastCast < 0L) return
		val pots = TerracottaTimerService.potsSince(lastCast)
		controller.syncTerracottaPots(
			serverTick = serverTick,
			pots = pots,
			radius = clusterRadius(),
			preCastMinMs = preCastMinMs(),
			preCastMaxMs = preCastMaxMs(),
			maxWaves = maxWaves(),
		)
	}

	fun onManualLeftClick(mc: Minecraft) {
		if (!state.enabled || !isF6Boss()) return
		val player = mc.player ?: return
		if (player.isHandsBusy || player.isSpectator) return
		val itemId = skyBlockItemId(player.mainHandItem.get(DataComponents.CUSTOM_DATA))
		if (!GyroHelperLogic.isGyroItem(itemId)) return
		VanillaClickController.cancel(VanillaClickSource.AUTO_GYRO)
		val (cx, cz) = raycastGyroPoint(mc)
		controller.onGyroCast(TerracottaTimerService.currentServerTick(), cx, cz, maxWaves = maxWaves())
	}

	fun tick(mc: Minecraft) {
		val nowMs = monotonicMillis()
		val handoffActive = isPortalHandoffActive(nowMs)
		val player = mc.player
		val inBossFloor = player != null && DungeonFloor.F6.inBossBounds(player.x, player.y, player.z) && player.y in 65.0..75.0
		val activeInBoss = isF6Boss() || (isF6Floor() && inBossFloor && (handoffActive || bossMoveTriggered))
		if (!state.enabled || !activeInBoss) {
			controller.cancelPending()
			mover.reset()
			rotation.clear()
			pressForward = false
			if (!state.enabled || !isF6Floor() || !handoffActive) {
				portalHandoffUntilMs = 0L
			}
			VanillaClickController.cancel(VanillaClickSource.AUTO_GYRO)
			bossMoveTriggered = false
			desiredYaw = null
			desiredPitch = null
			return
		}
		val level = mc.level ?: return
		if (player == null || !isClassAllowed(mc) || !canInteract(mc)) {
			controller.cancelPending()
			pressForward = false
			portalHandoffUntilMs = 0L
			VanillaClickController.cancel(VanillaClickSource.AUTO_GYRO)
			rotation.clear()
			desiredYaw = null
			desiredPitch = null
			return
		}

		VanillaClickController.expireStale(nowMs)

		if (!bossMoveTriggered && inBossFloor && controller.waveState == AutoGyroWave.WAITING_WAVE_1) {
			bossMoveTriggered = true
			val seamless = handoffActive
			portalHandoffUntilMs = 0L
			if (state.bool(AutoGyroModule.AUTO_MOVE)) {
				mover.onBossEnter(player.x, player.y, player.z, nowMs, targetX = targetX(), seamlessForward = seamless)
			}
		}

		val hSpeed = hypot(player.deltaMovement.x, player.deltaMovement.z)
		val moveStep = mover.tick(
			playerX = player.x,
			playerY = player.y,
			playerZ = player.z,
			playerYaw = player.yRot.toDouble(),
			horizontalSpeed = hSpeed,
			nowMs = nowMs,
			autoMoveEnabled = state.bool(AutoGyroModule.AUTO_MOVE),
			autoAimEnabled = state.bool(AutoGyroModule.AUTO_AIM),
			velX = player.deltaMovement.x,
			velZ = player.deltaMovement.z,
		)
		pressForward = moveStep.pressForward && state.bool(AutoGyroModule.AUTO_MOVE)

		val serverTick = TerracottaTimerService.currentServerTick()
		updateAimTarget(mc, moveStep, serverTick)

		if (controller.waveState == AutoGyroWave.WAITING_WAVE_1) {
			val samples = ArrayList<TerracottaSample>()
			for (entity in level.players()) {
				if (entity === player || !entity.isAlive) continue
				if (entity.uuid.version() != 2 && !AutoGyroLogic.isTerracottaName(entity.gameProfile.name())) continue
				if (!AutoGyroLogic.isTerracottaName(entity.gameProfile.name()) && !AutoGyroLogic.isTerracottaName(entity.displayName.string)) continue
				samples.add(TerracottaSample(entity.id, entity.x, entity.y, entity.z, entity.yRot, entity.yHeadRot))
			}
			if (samples.isNotEmpty()) {
				controller.observeTerracottas(samples, serverTick, minDelayMs(), maxDelayMs(), wave1ExtraDelayMs())
			}
		}

		if (VanillaClickController.hasPending(VanillaClickSource.AUTO_GYRO)) return

		val inv = player.inventory
		val gyroSlot = findGyroHotbarSlot(inv)
		val action = controller.tickExecution(
			serverTick = serverTick,
			selectedSlot = inv.selectedSlot,
			gyroSlot = gyroSlot,
			autoSwap = state.bool(AutoGyroModule.AUTO_SWAP),
		) ?: return

		when (action) {
			is AutoGyroAction.SelectSlot -> inv.selectedSlot = action.slot
			AutoGyroAction.CastLeftClick -> {
				if (!isGyroClickReady(mc)) {
					controller.cancelPending()
					return
				}
				VanillaClickController.request(
					source = VanillaClickSource.AUTO_GYRO,
					button = VanillaClickButton.LEFT,
					ttlMs = 600L,
					validate = { isGyroClickReady(it) },
					onDrop = { controller.cancelPending() },
				)
			}
			is AutoGyroAction.RestoreSlot -> inv.selectedSlot = action.slot
		}
	}

	fun onFrameRender(mc: Minecraft) {
		val bossActive = isF6Boss() || (isF6Floor() && bossMoveTriggered)
		if (!state.enabled || !bossActive || !isClassAllowed(mc) || !canInteract(mc) || mc.options.smoothCamera) {
			rotation.clear()
			return
		}
		val player = mc.player ?: return
		val wantYaw = desiredYaw
		val wantPitch = desiredPitch
		if (wantYaw == null || wantPitch == null) {
			rotation.clear()
			return
		}
		if (mover.isUserMouseActive(monotonicMillis())) {
			rotation.clear()
			return
		}
		val walking = mover.state == AutoGyroMoveState.WALKING
		val settling = mover.state == AutoGyroMoveState.SETTLING
		if (!walking && !settling && !state.bool(AutoGyroModule.AUTO_AIM)) {
			rotation.clear()
			return
		}
		val moved = rotation.advance(
			targetId = desiredTargetId,
			yaw = player.yRot.toDouble(),
			pitch = player.xRot.toDouble(),
			wantYaw = wantYaw,
			wantPitch = wantPitch,
			nowNs = System.nanoTime(),
			maxDurationSeconds = desiredMaxDuration,
		)
		if (!moved) {
			val errYaw = AutoGyroLogic.angularDiffDeg(player.yRot, wantYaw.toFloat())
			val errPitch = kotlin.math.abs(player.xRot - wantPitch)
			if (mover.state == AutoGyroMoveState.AIMING && errYaw < 1.2f && errPitch < 1.2) {
				mover.markAimed()
				desiredYaw = null
				desiredPitch = null
			} else if (!walking && !settling && errYaw < 1.2f && errPitch < 1.2) {
				desiredYaw = null
				desiredPitch = null
			}
			return
		}
		val scoped = MouseQuantizerLogic.isScopedSensitivity(mc.options.cameraType.isFirstPerson, player.isScoping)
		val turnUnits = MouseQuantizerLogic.turnUnitsPerCount(mc.options.sensitivity().get(), scoped)
		val degPerCount = MouseQuantizerLogic.degreesPerCount(turnUnits)
		val yawCounts = MouseQuantizerLogic.nearestCounts(rotation.stepYaw, player.yRot, degPerCount)
		val pitchCounts = MouseQuantizerLogic.nearestCounts(rotation.stepPitch, player.xRot, degPerCount)
		if (yawCounts != 0L || pitchCounts != 0L) {
			player.turn(yawCounts * turnUnits, pitchCounts * turnUnits)
		}
	}

	private fun updateAimTarget(mc: Minecraft, moveStep: AutoGyroMoveStep, serverTick: Long) {
		val player = mc.player ?: return
		if (moveStep.wantYaw != null && moveStep.wantPitch != null) {
			desiredYaw = moveStep.wantYaw
			desiredPitch = moveStep.wantPitch
			desiredTargetId = moveStep.targetId
			desiredMaxDuration = moveStep.maxDurationSec
			return
		}
		if (mover.state == AutoGyroMoveState.SETTLING ||
			mover.state == AutoGyroMoveState.START_DELAY ||
			!state.bool(AutoGyroModule.AUTO_AIM) ||
			controller.waveState == AutoGyroWave.DONE
		) {
			desiredYaw = null
			desiredPitch = null
			return
		}
		val eye = player.eyePosition
		val gx = targetX()
		if (AutoGyroLogic.isAimedNearTarget(eye.x, eye.y, eye.z, player.yRot.toDouble(), player.xRot.toDouble(), targetX = gx, toleranceDeg = 10.0)) {
			desiredYaw = null
			desiredPitch = null
			return
		}
		val upcoming = controller.upcomingCastServerTick()
		val nearCast = controller.waveState == AutoGyroWave.ARMED_CAST ||
			(upcoming >= 0L && upcoming - serverTick in 0L..32L)
		if (!nearCast) {
			desiredYaw = null
			desiredPitch = null
			return
		}
		val distToGyro = hypot(player.x - gx, player.z - AutoGyroLogic.GYRO_TARGET_Z)
		if (distToGyro > GyroHelperLogic.RANGE) {
			desiredYaw = null
			desiredPitch = null
			return
		}
		if (desiredYaw == null || desiredPitch == null) {
			mover.ensureAimPoint(gx)
			val aim = mover.aimPoint
			val (yaw, pitch) = AutoGyroMovePlanner.yawPitchTo(eye.x, eye.y, eye.z, aim.x, aim.y, aim.z)
			desiredYaw = yaw
			desiredPitch = pitch
			desiredTargetId = ++fallbackAimSeq
			desiredMaxDuration = 1.25
		}
	}

	private fun raycastGyroPoint(mc: Minecraft): Pair<Double, Double> {
		val fallbackX = targetX()
		val player = mc.player ?: return fallbackX to AutoGyroLogic.GYRO_TARGET_Z
		val level = mc.level ?: return fallbackX to AutoGyroLogic.GYRO_TARGET_Z
		val eye = player.eyePosition
		val look = player.lookAngle
		val hit = level.clip(
			ClipContext(
				eye,
				eye.add(look.scale(GyroHelperLogic.RANGE)),
				ClipContext.Block.COLLIDER,
				ClipContext.Fluid.NONE,
				CollisionContext.empty(),
			)
		)
		if (hit.type == HitResult.Type.BLOCK) {
			return (hit.blockPos.x + 0.5) to (hit.blockPos.z + 0.5)
		}
		return fallbackX to AutoGyroLogic.GYRO_TARGET_Z
	}

	private fun isGyroClickReady(mc: Minecraft): Boolean {
		if (!state.enabled || !isF6Boss() || !isClassAllowed(mc) || !canInteract(mc)) return false
		val player = mc.player ?: return false
		val heldId = skyBlockItemId(player.mainHandItem.get(DataComponents.CUSTOM_DATA))
		return GyroHelperLogic.isGyroItem(heldId)
	}

	private fun canInteract(mc: Minecraft): Boolean = VanillaClickController.canVanillaInteract(mc)

	private fun findGyroHotbarSlot(inv: net.minecraft.world.entity.player.Inventory): Int {
		for (slot in 0 until 9) {
			val id = skyBlockItemId(inv.getItem(slot).get(DataComponents.CUSTOM_DATA))
			if (GyroHelperLogic.isGyroItem(id)) return slot
		}
		return -1
	}

	private fun isClassAllowed(mc: Minecraft): Boolean {
		if (!state.bool(AutoGyroModule.MAGE_ONLY)) return true
		val name = mc.player?.gameProfile?.name() ?: return false
		return DungeonMapService.playerClass(name) == DungeonClass.MAGE
	}

	private fun isF6Floor(): Boolean =
		DungeonMapService.inDungeon && DungeonMapService.stats?.floor?.number == 6

	private fun isF6Boss(): Boolean =
		isF6Floor() && DungeonMapService.inBoss

	private fun isPortalHandoffActive(nowMs: Long): Boolean =
		portalHandoffUntilMs > 0L && nowMs <= portalHandoffUntilMs

	private fun wave1ExtraDelayMs(): Long = state.number(AutoGyroModule.WAVE1_EXTRA_DELAY).roundToLong().coerceIn(0L, 3000L)

	private fun minDelayMs(): Long = state.number(AutoGyroModule.MIN_DELAY).roundToLong().coerceIn(150L, 600L)

	private fun maxDelayMs(): Long = state.number(AutoGyroModule.MAX_DELAY).roundToLong().coerceIn(150L, 600L)

	private fun preCastMinMs(): Long = state.number(AutoGyroModule.PRE_CAST_MIN).roundToLong().coerceIn(0L, 1500L)

	private fun preCastMaxMs(): Long = state.number(AutoGyroModule.PRE_CAST_MAX).roundToLong().coerceIn(0L, 1500L)

	private fun clusterRadius(): Double = state.number(AutoGyroModule.CLUSTER_RADIUS).coerceIn(3.0, 10.0)

	private fun iHateCarpet(): Boolean = state.bool(AutoGyroModule.I_HATE_CARPET)

	private fun targetX(): Double = AutoGyroLogic.targetX(iHateCarpet())

	private fun maxWaves(): Int = AutoGyroLogic.maxWaves(iHateCarpet())
}
