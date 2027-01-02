package com.hydraaddons.dungeon

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.HudPosition
import com.hydraaddons.module.ModuleState
import com.hydraaddons.module.SettingSpec
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object BloodCampModule {
	const val ID = "blood_camp"
	const val POSITION = "position"
	const val HELPER = "helper"
	const val PALETTE = "palette"
	const val BOX_SIZE = "box_size"
	const val SHOW_LINE = "show_line"
	const val SHOW_TIMER = "show_timer"
	const val MOVE_TIMER = "move_timer"
	const val SKIP_ALERT = "skip_alert"
	const val SKIP_ALERT_MAGE_ONLY = "skip_alert_mage_only"
	const val MAGE_ONLY = "mage_only"
	const val AUTO_MODE = "auto_mode"
	const val AUTO_ACTION = "auto_action"
	const val CLICK_TYPE = "click_type"
	const val TICK_OFFSET = "tick_offset"
	const val ROTATION_MODEL = "rotation_model"
	const val AUTO_ENTER = "auto_enter"

	const val PALETTE_DEFAULT = 0
	const val PALETTE_CLASSIC = 1
	const val PALETTE_MONOCHROME = 2

	const val MODE_OFF = 0
	const val MODE_AUTO = 1
	const val MODE_TRIGGERBOT = 2
	const val MODE_CLICK = 3

	const val ACTION_CLICK = 0
	const val ACTION_TRIGGERBOT = 1

	const val CLICK_LEFT = 0
	const val CLICK_RIGHT = 1

	const val ROTATION_MLP = 1
	const val ROTATION_MDN = 2

	fun build() = GenericModule(
		id = ID,
		name = "Blood Camp",
		description = "Watcher spawn prediction, move timer, and optional auto aim/click.",
		category = Category.DUNGEONS,
		section = DungeonSection.CLEAR.name,
		defaultEnabled = true,
		settings = listOf(
			SettingSpec.Position(POSITION, "Edit Move Timer Position", HudPosition(5000, 1400)),
			SettingSpec.Toggle(HELPER, "Spawn Prediction", true),
			SettingSpec.Dropdown(PALETTE, "Palette", listOf("Default", "Classic", "Monochrome"), PALETTE_MONOCHROME),
			SettingSpec.Slider(BOX_SIZE, "Box Size", 0.5, 1.5, 0.05, 1.0),
			SettingSpec.Toggle(SHOW_LINE, "Draw Line", true),
			SettingSpec.Toggle(SHOW_TIMER, "Show Countdown", true),
			SettingSpec.Toggle(MOVE_TIMER, "Move Timer HUD", true),
			SettingSpec.Toggle(SKIP_ALERT, "Skip Alert", true),
			SettingSpec.Toggle(SKIP_ALERT_MAGE_ONLY, "Skip Alert: Mage Only", true),
			SettingSpec.Toggle(MAGE_ONLY, "Mage Only", true),
			SettingSpec.Dropdown(AUTO_MODE, "Auto Mode", listOf("Off", "Auto", "Triggerbot", "Click"), MODE_AUTO),
			SettingSpec.Dropdown(AUTO_ACTION, "Auto Action", listOf("Click", "Triggerbot"), ACTION_CLICK),
			SettingSpec.Dropdown(CLICK_TYPE, "Click Type", listOf("Left Click", "Right Click"), CLICK_LEFT),
			SettingSpec.Slider(TICK_OFFSET, "Tick Offset", -5.0, 5.0, 1.0, 1.0, "t"),
			SettingSpec.Dropdown(ROTATION_MODEL, "Aim Model", listOf("MLP + MDN", "MLP"), 0),
			SettingSpec.Toggle(AUTO_ENTER, "Auto Enter (300 Score)", false),
		),
	)
}

class BloodCampPrediction(
	val startX: Double,
	val startY: Double,
	val startZ: Double,
	val startedTick: Long,
	val firstWave: Boolean,
) {
	var endX: Double = startX
		private set
	var endY: Double = startY
		private set
	var endZ: Double = startZ
		private set
	var lastX: Double = startX
		private set
	var lastY: Double = startY
		private set
	var lastZ: Double = startZ
		private set
	var velXPerMs: Double = 0.0
		private set
	var velYPerMs: Double = 0.0
		private set
	var velZPerMs: Double = 0.0
		private set
	var samples: Int = 0
		private set

	fun observe(posX: Double, posY: Double, posZ: Double, serverTick: Long) {
		lastX = posX
		lastY = posY
		lastZ = posZ
		val dx = posX - startX
		val dy = posY - startY
		val dz = posZ - startZ
		val len = sqrt(dx * dx + dy * dy + dz * dz)
		if (len <= 1e-6) return
		samples++
		val dist = if (firstWave) 16.1 else 11.9
		endX = startX + (dx / len) * dist
		endY = startY + (dy / len) * dist
		endZ = startZ + (dz / len) * dist
		val elapsedMs = max(50L, (serverTick - startedTick) * 50L).toDouble()
		velXPerMs = dx / elapsedMs
		velYPerMs = dy / elapsedMs
		velZPerMs = dz / elapsedMs
	}

	fun hasDirection(): Boolean {
		val dx = endX - startX
		val dy = endY - startY
		val dz = endZ - startZ
		return dx * dx + dy * dy + dz * dz > 1e-6
	}

	fun totalTicks(): Int = (if (firstWave) 40 else 0) + 38

	fun remainingTicks(serverTick: Long): Int = (totalTicks() - (serverTick - startedTick)).toInt()

	fun remainingMillis(serverTick: Long): Long = remainingTicks(serverTick) * 50L
}

class BloodCampMoveTimer {
	private var armed = false
	private var deadlineTick = -1L

	fun reset() {
		armed = false
		deadlineTick = -1L
	}

	fun observe(cleanMessage: String, serverTick: Long, floorNumber: Int? = null) {
		if (!armed && isGreeting(cleanMessage)) {
			armed = true
			deadlineTick = serverTick + moveDelayTicks(floorNumber)
		}
	}

	fun remainingTicks(serverTick: Long): Long =
		if (deadlineTick < 0L) 0L else (deadlineTick - serverTick).coerceAtLeast(0L)

	fun pollDue(serverTick: Long): Boolean {
		if (deadlineTick < 0L || serverTick < deadlineTick) return false
		deadlineTick = -1L
		return true
	}

	companion object {
		private val MOVE_DELAY_BY_FLOOR = longArrayOf(480L, 580L, 500L, 500L, 500L, 470L, 470L, 420L)
		private val GREETING = Regex(
			"""^\[BOSS] The Watcher: (?:Congratulations, you made it through the Entrance\.|Ah, you've finally arrived\.|Ah, we meet again\.\.\.|So you made it this far\.\.\. interesting\.|You've managed to scratch and claw your way here, eh\?|I'm starting to get tired of seeing you around here\.\.\.|Oh\.\. hello\?|Things feel a little more roomy now, eh\?|Ah, we meet again\. As I foresaw\.\.\.)$"""
		)
		const val MOVE_LINE = "Let's see how you can handle this."
		const val MOVE_CUE = "[BOSS] The Watcher: $MOVE_LINE"

		fun moveDelayTicks(floorNumber: Int?): Long {
			val index = floorNumber ?: return 420L
			return MOVE_DELAY_BY_FLOOR.getOrElse(index) { 420L }
		}

		fun isGreeting(cleanMessage: String): Boolean = GREETING.matches(cleanMessage)

		fun isMoveCue(cleanMessage: String): Boolean = cleanMessage == MOVE_CUE
	}
}

class BloodCampSkipTracker {
	private var sawHologram = false

	fun reset() {
		sawHologram = false
	}

	fun poll(hologramVisible: Boolean, areaVisible: Boolean): Boolean {
		if (!areaVisible) {
			sawHologram = false
			return false
		}
		if (hologramVisible) {
			sawHologram = true
			return false
		}
		if (sawHologram) {
			sawHologram = false
			return true
		}
		return false
	}

	companion object {
		fun isSkipHologramText(raw: String?): Boolean {
			if (raw.isNullOrBlank()) return false
			val clean = DungeonRunState.stripFormatting(raw).replace('’', '\'').trim()
			return BloodCampMoveTimer.MOVE_LINE.equals(clean, ignoreCase = true) ||
				("The Watcher: " + BloodCampMoveTimer.MOVE_LINE).equals(clean, ignoreCase = true) ||
				BloodCampMoveTimer.MOVE_CUE.equals(clean, ignoreCase = true)
		}

		fun allowsSkipAlert(skipAlertEnabled: Boolean, mageOnly: Boolean, playerClass: DungeonClass): Boolean =
			skipAlertEnabled && (!mageOnly || playerClass == DungeonClass.MAGE)
	}
}

data class BloodCampPalette(
	val start: Int,
	val middle: Int,
	val end: Int,
	val tracker: Int,
	val readyHighlight: Int,
	val timerStart: Int,
	val timerEnd: Int,
	val monochrome: Boolean,
) {
	fun progressionColor(progress: Double): Int =
		if (progress <= 0.5) interpolate(start, middle, progress * 2.0)
		else interpolate(middle, end, (progress - 0.5) * 2.0)

	fun bottom(progress: Double, wave: Double, ready: Boolean): Int =
		if (ready) end else progressionColor(progress - 0.12 + wave * 0.14)

	fun top(progress: Double, wave: Double, ready: Boolean): Int =
		if (ready) interpolate(end, readyHighlight, wave * 0.45)
		else progressionColor(progress + 0.14 + wave * 0.14)

	fun timerColor(remainingMs: Long, ready: Boolean): Int = when {
		ready || remainingMs <= 0L -> timerEnd
		remainingMs <= 500L -> middle
		else -> timerStart
	}

	companion object {
		private val DEFAULT = BloodCampPalette(0x33FF55, 0xFFAA00, 0xFF3333, 0x33FF55, 0xFF9999, 0x55FF55, 0xFF5555, false)
		private val CLASSIC = BloodCampPalette(0xFF3333, 0xFFAA00, 0x33FF55, 0x33FF55, 0x99FF99, 0xFF5555, 0x55FF55, false)
		private val MONOCHROME = BloodCampPalette(0x5C5C5C, 0xBDBDBD, 0xFFFFFF, 0x9E9E9E, 0xFFFFFF, 0xC8C8C8, 0xFFFFFF, true)

		fun select(mode: Int): BloodCampPalette = when (mode) {
			BloodCampModule.PALETTE_CLASSIC -> CLASSIC
			BloodCampModule.PALETTE_MONOCHROME -> MONOCHROME
			else -> DEFAULT
		}

		fun shimmerWhite(phase: Double, ready: Boolean): Int {
			val wave = 0.5 + 0.5 * sin(phase * PI * 2.0)
			val shaped = wave * wave * (3.0 - 2.0 * wave)
			val low = if (ready) 0xB8 else 0x5A
			val lum = (low + (0xFF - low) * shaped).roundToInt().coerceIn(0, 255)
			return (lum shl 16) or (lum shl 8) or lum
		}

		fun interpolate(from: Int, to: Int, weight: Double): Int {
			val ratio = weight.coerceIn(0.0, 1.0)
			val r = channel(from, to, 16, ratio)
			val g = channel(from, to, 8, ratio)
			val b = channel(from, to, 0, ratio)
			return (r shl 16) or (g shl 8) or b
		}

		private fun channel(from: Int, to: Int, shift: Int, ratio: Double): Int {
			val s = (from shr shift) and 0xFF
			val e = (to shr shift) and 0xFF
			return (s + (e - s) * ratio).roundToInt().coerceIn(0, 255)
		}
	}
}

object BloodCampLogic {
	fun sampleGaussianTickJitter(rng: Random): Int {
		val g = abs(rng.nextGaussian())
		return when {
			g >= 1.812 -> 2
			g >= 0.75 -> 1
			else -> 0
		}
	}

	fun isRayHittingBox(
		eyeX: Double,
		eyeY: Double,
		eyeZ: Double,
		lookX: Double,
		lookY: Double,
		lookZ: Double,
		boxCenterX: Double,
		boxCenterY: Double,
		boxCenterZ: Double,
		boxSize: Double,
		maxDistance: Double = 25.0,
	): Boolean {
		val half = boxSize * 0.5
		val minX = boxCenterX - half
		val maxX = boxCenterX + half
		val minY = boxCenterY - half
		val maxY = boxCenterY + half
		val minZ = boxCenterZ - half
		val maxZ = boxCenterZ + half

		var tMin = 0.0
		var tMax = maxDistance

		fun slab(origin: Double, dir: Double, lo: Double, hi: Double): Boolean {
			if (abs(dir) < 1e-9) return origin in lo..hi
			var t1 = (lo - origin) / dir
			var t2 = (hi - origin) / dir
			if (t1 > t2) {
				val tmp = t1
				t1 = t2
				t2 = tmp
			}
			tMin = max(tMin, t1)
			tMax = min(tMax, t2)
			return tMax >= tMin
		}

		if (!slab(eyeX, lookX, minX, maxX)) return false
		if (!slab(eyeY, lookY, minY, maxY)) return false
		if (!slab(eyeZ, lookZ, minZ, maxZ)) return false
		return tMax >= 0.0 && tMin <= maxDistance
	}

	fun formatCountdown(remainingMs: Long): String =
		String.format(Locale.ROOT, "%.2f", max(0L, remainingMs) / 1000.0)

	fun isClickWindowDue(remainingTicks: Int, tickOffset: Int, jitterTicks: Int, windowTicks: Int = 14): Boolean {
		val elapsedSinceArrival = -remainingTicks
		val triggerAt = tickOffset + jitterTicks
		return elapsedSinceArrival >= triggerAt && elapsedSinceArrival <= triggerAt + windowTicks
	}

	fun shouldRetainAfterRemoval(clicked: Boolean, remainingTicks: Int, tickOffset: Int, jitterTicks: Int): Boolean {
		if (clicked) return false
		val expireAt = tickOffset + jitterTicks + 14
		return -remainingTicks <= max(16, expireAt)
	}

	fun shouldRenderPrediction(clicked: Boolean, entityRemoved: Boolean): Boolean =
		!clicked && !entityRemoved

	fun allowsAutoInRoom(inBloodRoom: Boolean, playerCellKnown: Boolean, nearWatcher: Boolean): Boolean {
		if (inBloodRoom) return true
		if (playerCellKnown) return false
		return nearWatcher
	}

	fun canMatchTriggerKill(clicked: Boolean, entityRemoved: Boolean, remainingTicks: Int, distSq: Double): Boolean =
		!clicked && distSq <= 6.25 && (entityRemoved || remainingTicks <= 6)

	fun isUserMouseActive(nowMs: Long, lastMouseMoveMs: Long, holdMs: Long = 150L): Boolean =
		lastMouseMoveMs > 0L && nowMs >= lastMouseMoveMs && (nowMs - lastMouseMoveMs) < holdMs

	fun isBloodNpcPlayer(uuidVersion: Int, invisible: Boolean): Boolean =
		!invisible && uuidVersion == 2

	fun canRunTriggerbot(
		firstWave: Boolean,
		moveTimerRemainingTicks: Long,
		entityId: Int,
		firstWaveMobIds: Set<Int>,
	): Boolean = !firstWave && moveTimerRemainingTicks <= 0L && entityId !in firstWaveMobIds

	fun isWatcherDoneSpawningMessage(clean: String): Boolean =
		clean == "[BOSS] The Watcher: That will be enough for now."

	fun isWatcherClearedMessage(clean: String): Boolean =
		clean == "[BOSS] The Watcher: You have proven yourself. You may pass."

	fun isBloodClearedForAutoEnter(
		watcherClearedChat: Boolean,
		watcherDoneSpawning: Boolean,
		statsBloodDone: Boolean,
		portalOpen: Boolean,
		hasActivePredictions: Boolean,
		hasAliveBloodMob: Boolean,
	): Boolean {
		if (watcherClearedChat || statsBloodDone || portalOpen) return true
		return watcherDoneSpawning && !hasActivePredictions && !hasAliveBloodMob
	}

	fun inferPortalDirectionFromDoors(
		bloodCol: Int,
		bloodRow: Int,
		doors: List<DoorEdge>,
	): Pair<Int, Int>? {
		var fallback: Pair<Int, Int>? = null
		for (door in doors) {
			if (door.type == DoorType.MERGED) continue
			val dir = when {
				door.horizontal && door.row == bloodRow && door.col == bloodCol -> -1 to 0
				door.horizontal && door.row == bloodRow && door.col == bloodCol - 1 -> 1 to 0
				!door.horizontal && door.col == bloodCol && door.row == bloodRow -> 0 to -1
				!door.horizontal && door.col == bloodCol && door.row == bloodRow - 1 -> 0 to 1
				else -> null
			} ?: continue
			if (door.type == DoorType.BLOOD) return dir
			if (fallback == null) fallback = dir
		}
		return fallback
	}
}

data class BloodPortalInfo(
	val enterX: Double,
	val enterY: Double,
	val enterZ: Double,
	val preEnterX: Double,
	val preEnterZ: Double,
	val dirX: Int,
	val dirZ: Int,
	val open: Boolean,
)

enum class BloodAutoEnterPhase {
	IDLE,
	PRE_ENTER_BACKING,
	FACING_PORTAL,
	ENTERING,
	CANCELLED_BY_USER,
}

data class BloodAutoEnterCommand(
	val forward: Boolean,
	val backward: Boolean,
	val left: Boolean,
	val right: Boolean,
	val wantYaw: Double?,
	val wantPitch: Double?,
	val targetId: Int,
) {
	val anyMove: Boolean get() = forward || backward || left || right

	companion object {
		val EMPTY = BloodAutoEnterCommand(false, false, false, false, null, null, 0)
	}
}

class BloodAutoEnterController(private val random: Random = Random()) {
	var phase: BloodAutoEnterPhase = BloodAutoEnterPhase.IDLE
		private set

	private var lateralJitter = 0.0
	private var lookPitchBias = 5.2
	private var jitterSampled = false
	private var turnArmed = false
	private var turnStartAtMs = 0L
	private var enterGoAtMs = 0L
	private var enterStartedMs = 0L
	private var manualPauseUntilMs = 0L
	private var targetSeq = 1

	fun reset() {
		phase = BloodAutoEnterPhase.IDLE
		jitterSampled = false
		turnArmed = false
		turnStartAtMs = 0L
		enterGoAtMs = 0L
		enterStartedMs = 0L
		manualPauseUntilMs = 0L
		targetSeq++
	}

	fun onUserMoveInput(nowMs: Long) {
		when (phase) {
			BloodAutoEnterPhase.ENTERING -> phase = BloodAutoEnterPhase.CANCELLED_BY_USER
			BloodAutoEnterPhase.PRE_ENTER_BACKING, BloodAutoEnterPhase.FACING_PORTAL -> {
				manualPauseUntilMs = max(manualPauseUntilMs, nowMs + 350L)
			}
			BloodAutoEnterPhase.IDLE, BloodAutoEnterPhase.CANCELLED_BY_USER -> Unit
		}
	}

	fun tick(
		enabled: Boolean,
		bloodStarted: Boolean,
		bloodCleared: Boolean,
		score: Int,
		portal: BloodPortalInfo?,
		playerX: Double,
		playerY: Double,
		playerZ: Double,
		playerYaw: Double,
		nowMs: Long,
		playerPitch: Double = Double.NaN,
	): BloodAutoEnterCommand {
		if (!enabled || portal == null) {
			if (phase != BloodAutoEnterPhase.CANCELLED_BY_USER) phase = BloodAutoEnterPhase.IDLE
			return BloodAutoEnterCommand.EMPTY
		}
		if (phase == BloodAutoEnterPhase.CANCELLED_BY_USER) return BloodAutoEnterCommand.EMPTY

		val behavior = HumanBehaviorModel.INSTANCE
		if (!jitterSampled) {
			jitterSampled = true
			lateralJitter = (random.nextGaussian() * 0.25).coerceIn(-0.55, 0.55)
			var sampledPitch = behavior?.samplePortalEndPitchDeg(random)
				?: (5.2 + random.nextGaussian() * 2.4).coerceIn(0.5, 11.0)
			if (playerPitch.isFinite() && abs(playerPitch - sampledPitch) < 1.2) {
				val shift = 1.6 + random.nextDouble() * 1.4
				sampledPitch = if (playerPitch + shift <= 11.0) {
					playerPitch + shift
				} else {
					(playerPitch - shift).coerceAtLeast(0.5)
				}
			}
			lookPitchBias = sampledPitch.coerceIn(0.5, 11.0)
			targetSeq++
		}

		val perpX = -portal.dirZ.toDouble()
		val perpZ = portal.dirX.toDouble()
		val targetPreX = portal.preEnterX + perpX * lateralJitter
		val targetPreZ = portal.preEnterZ + perpZ * lateralJitter
		val targetEnterX = portal.enterX + perpX * lateralJitter
		val targetEnterZ = portal.enterZ + perpZ * lateralJitter

		val readyToFacePortal = bloodCleared || portal.open
		if (!readyToFacePortal) {
			if (!bloodStarted || score < 300) {
				phase = BloodAutoEnterPhase.IDLE
				return BloodAutoEnterCommand.EMPTY
			}
			phase = BloodAutoEnterPhase.PRE_ENTER_BACKING
			if (nowMs < manualPauseUntilMs) return BloodAutoEnterCommand.EMPTY
			val keys = approachWithoutRetreat(targetPreX, targetPreZ, portal, perpX, perpZ, playerX, playerZ, playerYaw)
				?: return BloodAutoEnterCommand.EMPTY
			return BloodAutoEnterCommand(keys.forward, keys.backward, keys.left, keys.right, null, null, targetSeq)
		}

		if (!turnArmed) {
			turnArmed = true
			val turnDelayMs = behavior?.sampleBloodClearTurnReactionMs(random)
				?: (210.0 + random.nextGaussian() * 75.0).roundToInt().coerceIn(90, 520).toLong()
			turnStartAtMs = nowMs + turnDelayMs
		}

		val (rawYaw, _) = AutoGyroMovePlanner.yawPitchTo(
			eyeX = playerX,
			eyeY = playerY + 1.62,
			eyeZ = playerZ,
			targetX = targetEnterX,
			targetY = portal.enterY,
			targetZ = targetEnterZ,
		)
		val facePitch = lookPitchBias.coerceIn(0.4, 11.5)
		val turnReady = nowMs >= turnStartAtMs
		val aimYaw = if (turnReady) rawYaw else null
		val aimPitch = if (turnReady) facePitch else null

		if (score < 300) {
			phase = BloodAutoEnterPhase.FACING_PORTAL
			if (nowMs < manualPauseUntilMs) return BloodAutoEnterCommand.EMPTY
			return BloodAutoEnterCommand(false, false, false, false, aimYaw, aimPitch, targetSeq)
		}

		if (!portal.open) {
			phase = BloodAutoEnterPhase.FACING_PORTAL
			if (nowMs < manualPauseUntilMs) return BloodAutoEnterCommand.EMPTY
			val keys = approachWithoutRetreat(targetPreX, targetPreZ, portal, perpX, perpZ, playerX, playerZ, playerYaw)
				?: return BloodAutoEnterCommand(false, false, false, false, aimYaw, aimPitch, targetSeq)
			return BloodAutoEnterCommand(keys.forward, keys.backward, keys.left, keys.right, aimYaw, aimPitch, targetSeq)
		}

		if (phase != BloodAutoEnterPhase.ENTERING) {
			val scoreDelayMs = behavior?.sampleScore300ReactionMs(random)
				?: (300.0 + random.nextGaussian() * 65.0).roundToInt().coerceIn(200, 500).toLong()
			val goAt = if (phase == BloodAutoEnterPhase.FACING_PORTAL) {
				nowMs + scoreDelayMs
			} else {
				max(turnStartAtMs, nowMs + scoreDelayMs)
			}
			phase = BloodAutoEnterPhase.ENTERING
			enterStartedMs = nowMs
			enterGoAtMs = goAt
			targetSeq++
		}

		if (nowMs - enterStartedMs > 7_000L) {
			phase = BloodAutoEnterPhase.IDLE
			return BloodAutoEnterCommand.EMPTY
		}

		if (nowMs < enterGoAtMs) {
			return BloodAutoEnterCommand(false, false, false, false, aimYaw, aimPitch, targetSeq)
		}

		val rawDx = targetEnterX - playerX
		val rawDz = targetEnterZ - playerZ
		val alongEnter = rawDx * portal.dirX + rawDz * portal.dirZ
		var dx = rawDx
		var dz = rawDz
		var dist = sqrt(dx * dx + dz * dz)
		if (dist <= 0.35 || alongEnter <= 0.35) {
			dx = portal.dirX.toDouble()
			dz = portal.dirZ.toDouble()
			dist = 1.0
		}
		val (f, b, l, r) = cameraRelativeKeys(dx / dist, dz / dist, playerYaw)
		return BloodAutoEnterCommand(f, b, l, r, aimYaw, aimPitch, targetSeq)
	}

	private fun approachWithoutRetreat(
		targetX: Double,
		targetZ: Double,
		portal: BloodPortalInfo,
		perpX: Double,
		perpZ: Double,
		playerX: Double,
		playerZ: Double,
		playerYaw: Double,
	): MoveKeys? {
		val rawDx = targetX - playerX
		val rawDz = targetZ - playerZ
		val along = rawDx * portal.dirX + rawDz * portal.dirZ
		val lateral = rawDx * perpX + rawDz * perpZ
		if (along <= 0.35 && abs(lateral) <= 0.85) return null
		val clampedAlong = max(0.0, along)
		val moveX = portal.dirX * clampedAlong + perpX * lateral
		val moveZ = portal.dirZ * clampedAlong + perpZ * lateral
		val moveDist = sqrt(moveX * moveX + moveZ * moveZ)
		if (moveDist <= 0.25) return null
		return cameraRelativeKeys(moveX / moveDist, moveZ / moveDist, playerYaw)
	}

	private fun cameraRelativeKeys(dirX: Double, dirZ: Double, yawDeg: Double): MoveKeys {
		val rad = Math.toRadians(yawDeg)
		val fwdX = -sin(rad)
		val fwdZ = kotlin.math.cos(rad)
		val leftX = kotlin.math.cos(rad)
		val leftZ = sin(rad)
		val fProj = dirX * fwdX + dirZ * fwdZ
		val lProj = dirX * leftX + dirZ * leftZ
		return MoveKeys(
			forward = fProj > 0.35,
			backward = fProj < -0.35,
			left = lProj > 0.35,
			right = lProj < -0.35,
		)
	}

	private data class MoveKeys(val forward: Boolean, val backward: Boolean, val left: Boolean, val right: Boolean)
}

object BloodCampSkulls {
	val WATCHER_SKULLS = setOf(
		"ewogICJ0aW1lc3RhbXAiIDogMTY5NzMwOTQxNzI1NiwKICAicHJvZmlsZUlkIiA6ICJjYjYxY2U5ODc4ZWI0NDljODA5MzliNWYxNTkwMzE1MiIsCiAgInByb2ZpbGVOYW1lIiA6ICJWb2lkZWRUcmFzaDUxODUiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNTY2MmI2ZmI0YjhiNTg2ZGM0Y2RmODAzYjA0NDRkOWI0MWQyNDVjZGY2NjhkYWIzOGZhNmMwNjRhZmU4ZTQ2MSIsCiAgICAgICJtZXRhZGF0YSIgOiB7CiAgICAgICAgIm1vZGVsIiA6ICJzbGltIgogICAgICB9CiAgICB9CiAgfQp9",
		"ewogICJ0aW1lc3RhbXAiIDogMTcxOTYwNjM1MjMyMiwKICAicHJvZmlsZUlkIiA6ICI3MmY5MTdjNWQyNDU0OTk0YjlmYzQ1YjVhM2YyMjIzMCIsCiAgInByb2ZpbGVOYW1lIiA6ICJUaGF0X0d1eV9Jc19NZSIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS8yNzM5ZDdmNGU2NmE3ZGIyZWE2Y2Q0MTRlNGM0YmE0MWRmN2E5MjQ1NWM5ZmM0MmNhYWIwMTQ2NjVjMzY3YWQ1IiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=",
		"ewogICJ0aW1lc3RhbXAiIDogMTcxOTYwNjI5MjgzNiwKICAicHJvZmlsZUlkIiA6ICIzZDIxZTYyMTk2NzQ0Y2QwYjM3NjNkNTU3MWNlNGJlZSIsCiAgInByb2ZpbGVOYW1lIiA6ICJTcl83MUJsYWNrYmlyZCIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9iZjZlMWU3ZWQzNjU4NmMyZDk4MDU3MDAyYmMxYWRjOTgxZTI4ODlmN2JkN2I1YjM4NTJiYzU1Y2M3ODAyMjA0IiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=",
		"ewogICJ0aW1lc3RhbXAiIDogMTY5NzIzODQ0NjgxMiwKICAicHJvZmlsZUlkIiA6ICJmMjc0YzRkNjI1MDQ0ZTQxOGVmYmYwNmM3NWIyMDIxMyIsCiAgInByb2ZpbGVOYW1lIiA6ICJIeXBpZ3NlbCIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS80Y2VjNDAwMDhlMWMzMWMxOTg0ZjRkNjUwYWJiMzQxMGYyMDM3MTE5ZmQ2MjRhZmM5NTM1NjNiNzM1MTVhMDc3IiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=",
		"ewogICJ0aW1lc3RhbXAiIDogMTcxOTYwNjAwOTg2NywKICAicHJvZmlsZUlkIiA6ICJiMGQ0YjI4YmMxZDc0ODg5YWYwZTg2NjFjZWU5NmFhYiIsCiAgInByb2ZpbGVOYW1lIiA6ICJNaW5lU2tpbl9vcmciLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYjM3ZGQxOGI1OTgzYTc2N2U1NTZkYzY0NDI0YWY0YjlhYmRiNzVkNGM5ZThiMDk3ODE4YWZiYzQzMWJmMGUwOSIsCiAgICAgICJtZXRhZGF0YSIgOiB7CiAgICAgICAgIm1vZGVsIiA6ICJzbGltIgogICAgICB9CiAgICB9CiAgfQp9",
		"ewogICJ0aW1lc3RhbXAiIDogMTcxOTYwNTkyNDIwNSwKICAicHJvZmlsZUlkIiA6ICIzZDIxZTYyMTk2NzQ0Y2QwYjM3NjNkNTU3MWNlNGJlZSIsCiAgInByb2ZpbGVOYW1lIiA6ICJTcl83MUJsYWNrYmlyZCIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9mNWYwZDc4ZmUzOGQxZDdmNzVmMDhjZGNmMmExODU1ZDZkYTAzMzdlMTE0YTNjNjNlM2JmM2M2MThiYzczMmIwIiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=",
		"ewogICJ0aW1lc3RhbXAiIDogMTU4OTU1MDkyNjM2MSwKICAicHJvZmlsZUlkIiA6ICI0ZDcwNDg2ZjUwOTI0ZDMzODZiYmZjOWMxMmJhYjRhZSIsCiAgInByb2ZpbGVOYW1lIiA6ICJzaXJGYWJpb3pzY2hlIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzUxOTY3ZGI1ZTMxOTk5MTYyNTIwMjE5MDNjZjRlOTk1MmVmN2NlYzIyMGZhYWNhMWJhNzliYWZlNTkzOGJkODAiCiAgICB9CiAgfQp9",
		"ewogICJ0aW1lc3RhbXAiIDogMTcxOTYwNjIxMjc1NSwKICAicHJvZmlsZUlkIiA6ICI2NGRiNmMwNTliOTk0OTM2YTY0M2QwODEwODE0ZmJkMyIsCiAgInByb2ZpbGVOYW1lIiA6ICJUaGVTaWx2ZXJEcmVhbXMiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOWZkNjFlODA1NWY2ZWU5N2FiNWI2MTk2YThkN2VjOTgwNzhhYzM3ZTAwMzc2MTU3YjZiNTIwZWFhYTJmOTNhZiIsCiAgICAgICJtZXRhZGF0YSIgOiB7CiAgICAgICAgIm1vZGVsIiA6ICJzbGltIgogICAgICB9CiAgICB9CiAgfQp9",
		"ewogICJ0aW1lc3RhbXAiIDogMTcxOTYwNjIzOTU4NiwKICAicHJvZmlsZUlkIiA6ICJhYWZmMDUwYTExOTk0NzM1YjEyNDVlNDk0MGFlZjY4NCIsCiAgInByb2ZpbGVOYW1lIiA6ICJMYXN0SW1tb3J0YWwiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZTVjMWRjNDdhMDRjZTU3MDAxYThiNzI2ZjAxOGNkZWY0MGI3ZWE5ZDdiZDZkODM1Y2E0OTVhMGVmMTY5Zjg5MyIsCiAgICAgICJtZXRhZGF0YSIgOiB7CiAgICAgICAgIm1vZGVsIiA6ICJzbGltIgogICAgICB9CiAgICB9CiAgfQp9",
	)

	val MOB_SKULLS = setOf(
		"eyJ0aW1lc3RhbXAiOjE1ODYwNDEwNjQwNTAsInByb2ZpbGVJZCI6ImRhNDk4YWM0ZTkzNzRlNWNiNjEyN2IzODA4NTU3OTgzIiwicHJvZmlsZU5hbWUiOiJOaXRyb2hvbGljXzIiLCJzaWduYXR1cmVSZXF1aXJlZCI6dHJ1ZSwidGV4dHVyZXMiOnsiU0tJTiI6eyJ1cmwiOiJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzVhNzk4NjBhY2E3OTk0MDdjMGZhYTEwYjFiYmNmNDI5OThmYWQ0ZWJjZjMxZDdhMjE0MTgwODI2YjRhYzk0ZTEifX19",
		"eyJ0aW1lc3RhbXAiOjE1ODYwNDExODY2MzYsInByb2ZpbGVJZCI6ImRhNDk4YWM0ZTkzNzRlNWNiNjEyN2IzODA4NTU3OTgzIiwicHJvZmlsZU5hbWUiOiJOaXRyb2hvbGljXzIiLCJzaWduYXR1cmVSZXF1aXJlZCI6dHJ1ZSwidGV4dHVyZXMiOnsiU0tJTiI6eyJ1cmwiOiJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzQ3NzQ4NzExOTBjODc4YzlhMmM0NDk2YzFlMTAyNTdjNmM0ZWExMzgwN2Q3MmMxNWQ3YWM2YWIzYTdhOWE4ZGMifX19",
		"eyJ0aW1lc3RhbXAiOjE1ODYwNDAyMDM1NzMsInByb2ZpbGVJZCI6ImRhNDk4YWM0ZTkzNzRlNWNiNjEyN2IzODA4NTU3OTgzIiwicHJvZmlsZU5hbWUiOiJOaXRyb2hvbGljXzIiLCJzaWduYXR1cmVSZXF1aXJlZCI6dHJ1ZSwidGV4dHVyZXMiOnsiU0tJTiI6eyJ1cmwiOiJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2Y0NjI0YTlhOGM2OWNhMjA0NTA0YWJiMDQzZDQ3NDU2Y2Q5YjA5NzQ5YTM2MzU3NDYyMzAzZjI3NmEyMjlkNCJ9fX0=",
		"eyJ0aW1lc3RhbXAiOjE1ODYwNDExNDUyMjIsInByb2ZpbGVJZCI6ImRhNDk4YWM0ZTkzNzRlNWNiNjEyN2IzODA4NTU3OTgzIiwicHJvZmlsZU5hbWUiOiJOaXRyb2hvbGljXzIiLCJzaWduYXR1cmVSZXF1aXJlZCI6dHJ1ZSwidGV4dHVyZXMiOnsiU0tJTiI6eyJ1cmwiOiJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2M5MTllNWI4ZDU2ZjA2MmEyMWQyMjRkZTE0YWY3NzFlMmY1NWQwOWI1OWU3YjA5OWQwOWRhYTU3NTQwYjc5Y2YiLCJtZXRhZGF0YSI6eyJtb2RlbCI6InNsaW0ifX19fQ==",
		"eyJ0aW1lc3RhbXAiOjE1ODYwNDA1MzgzODIsInByb2ZpbGVJZCI6ImRhNDk4YWM0ZTkzNzRlNWNiNjEyN2IzODA4NTU3OTgzIiwicHJvZmlsZU5hbWUiOiJOaXRyb2hvbGljXzIiLCJzaWduYXR1cmVSZXF1aXJlZCI6dHJ1ZSwidGV4dHVyZXMiOnsiU0tJTiI6eyJ1cmwiOiJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2E4OWY2MzAzYWY4NTg3NzYxMDkxMmRjMDRiOGIxZTg5NzI0NzUyZjBhN2VlYTA1YWI2NTQ3ZTIyODE3OWMwNmYiLCJtZXRhZGF0YSI6eyJtb2RlbCI6InNsaW0ifX19fQ==",
		"eyJ0aW1lc3RhbXAiOjE1ODYwNDA5ODk1NTgsInByb2ZpbGVJZCI6ImRhNDk4YWM0ZTkzNzRlNWNiNjEyN2IzODA4NTU3OTgzIiwicHJvZmlsZU5hbWUiOiJOaXRyb2hvbGljXzIiLCJzaWduYXR1cmVSZXF1aXJlZCI6dHJ1ZSwidGV4dHVyZXMiOnsiU0tJTiI6eyJ1cmwiOiJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzY3MjM3ZWRkYWViZGJiZGFhY2ZhOTEyODg1NTYwY2NkYzY1ZGE5M2I0YzNkNTEzNTMyODY4ZWMyM2JiNWI0NDgifX19",
		"eyJ0aW1lc3RhbXAiOjE1ODYwNDA0OTUwMjgsInByb2ZpbGVJZCI6ImRhNDk4YWM0ZTkzNzRlNWNiNjEyN2IzODA4NTU3OTgzIiwicHJvZmlsZU5hbWUiOiJOaXRyb2hvbGljXzIiLCJzaWduYXR1cmVSZXF1aXJlZCI6dHJ1ZSwidGV4dHVyZXMiOnsiU0tJTiI6eyJ1cmwiOiJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2ZmMTg0YzE5ZTcyNTYyM2QzMjgyOGEwYTRlNzQxZTg2ZjEzNWFjNjNkYmM4MjhmZjNjODQ2ODMzOGYzNjgzYiJ9fX0=",
		"eyJ0aW1lc3RhbXAiOjE1ODYwNDEwMzA3NjUsInByb2ZpbGVJZCI6ImRhNDk4YWM0ZTkzNzRlNWNiNjEyN2IzODA4NTU3OTgzIiwicHJvZmlsZU5hbWUiOiJOaXRyb2hvbGljXzIiLCJzaWduYXR1cmVSZXF1aXJlZCI6dHJ1ZSwidGV4dHVyZXMiOnsiU0tJTiI6eyJ1cmwiOiJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzVjY2NkNTNmNTE5MWMyOWE5ZGM4ZjAxNzBmYmRjNGU1OWU2NjQ3NmFhZTMzZGUyN2I0NjhmMWRlMWI3Y2YzYjIifX19",
		"eyJ0aW1lc3RhbXAiOjE1ODYwNDA5MTc4NzYsInByb2ZpbGVJZCI6ImRhNDk4YWM0ZTkzNzRlNWNiNjEyN2IzODA4NTU3OTgzIiwicHJvZmlsZU5hbWUiOiJOaXRyb2hvbGljXzIiLCJzaWduYXR1cmVSZXF1aXJlZCI6dHJ1ZSwidGV4dHVyZXMiOnsiU0tJTiI6eyJ1cmwiOiJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2I1YmE3NmUwMmNhYjcyZmE3ZDhhYzU0Y2VlYzg0OTk3NmFiMGIwMGEwMTA2OGQ2OGMyNjY3NjZiZjcwYzM5OTcifX19",
		"eyJ0aW1lc3RhbXAiOjE1ODYwNDA3Njk2MTQsInByb2ZpbGVJZCI6ImRhNDk4YWM0ZTkzNzRlNWNiNjEyN2IzODA4NTU3OTgzIiwicHJvZmlsZU5hbWUiOiJOaXRyb2hvbGljXzIiLCJzaWduYXR1cmVSZXF1aXJlZCI6dHJ1ZSwidGV4dHVyZXMiOnsiU0tJTiI6eyJ1cmwiOiJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2FhMjNjOGNkZTI5NDNjODQyNDlkZTgzNTFiYzM1NDBiZTVmOGFmYWFiYThiMmNiMDMyZmM1YWNhZDc4YTI2OWIifX19",
		"eyJ0aW1lc3RhbXAiOjE1ODYwNDA4MTg4MDMsInByb2ZpbGVJZCI6ImRhNDk4YWM0ZTkzNzRlNWNiNjEyN2IzODA4NTU3OTgzIiwicHJvZmlsZU5hbWUiOiJOaXRyb2hvbGljXzIiLCJzaWduYXR1cmVSZXF1aXJlZCI6dHJ1ZSwidGV4dHVyZXMiOnsiU0tJTiI6eyJ1cmwiOiJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzkxNzFmMzViOGY1MDgxNDJiZDhjNjU0MTdkMGYzMjQxNTNhYjkxNDc3MzllZTRkMTBkZWE3MzNjYzgwZWFhMjAifX19",
		"eyJ0aW1lc3RhbXAiOjE1ODYwNDA5NTY0MjIsInByb2ZpbGVJZCI6ImRhNDk4YWM0ZTkzNzRlNWNiNjEyN2IzODA4NTU3OTgzIiwicHJvZmlsZU5hbWUiOiJOaXRyb2hvbGljXzIiLCJzaWduYXR1cmVSZXF1aXJlZCI6dHJ1ZSwidGV4dHVyZXMiOnsiU0tJTiI6eyJ1cmwiOiJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzdkMTJiMmFkZTQxM2E2Y2Q3Y2NhM2M5NWU5NjFiYTlmMGFlNzE2NWZhNDFmYzdiNWQ1ZjA5NGEwMTI0MGM2MDkifX19",
		"eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOTZjM2UzMWNmYzY2NzMzMjc1YzQyZmNmYjVkOWE0NDM0MmQ2NDNiNTVjZDE0YzljNzdkMjczYTIzNTIifX19",
		"ewogICJ0aW1lc3RhbXAiIDogMTU4OTkyMzE2OTIxMSwKICAicHJvZmlsZUlkIiA6ICJhMmY4MzQ1OTVjODk0YTI3YWRkMzA0OTcxNmNhOTEwYyIsCiAgInByb2ZpbGVOYW1lIiA6ICJiUHVuY2giLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvODQyMWJhNWI4ZTM1NzNlZjk3YmViNWI0MGUxNWQxNWIyMGYzMDYzMWM0YzUzMzBjM2RlZGEzMDQ3ZGYwZTkyIgogICAgfQogIH0KfQ==",
		"ewogICJ0aW1lc3RhbXAiIDogMTU4OTkyMzExMjUwMCwKICAicHJvZmlsZUlkIiA6ICJhMmY4MzQ1OTVjODk0YTI3YWRkMzA0OTcxNmNhOTEwYyIsCiAgInByb2ZpbGVOYW1lIiA6ICJiUHVuY2giLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYWQyMjc3MmY3NjkwNDVmZGM1YmU4MTlhZDY4YjAxYTk3YWMwNGM2MDg4NmQyY2E3YWZlZTM5YjI4MmY3YTM4MyIKICAgIH0KICB9Cn0=",
		"ewogICJ0aW1lc3RhbXAiIDogMTU4OTkyMzM4Njc5NCwKICAicHJvZmlsZUlkIiA6ICJhMmY4MzQ1OTVjODk0YTI3YWRkMzA0OTcxNmNhOTEwYyIsCiAgInByb2ZpbGVOYW1lIiA6ICJiUHVuY2giLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYWQ2N2Y5N2Q3ZjgyMTcyOWJlYjM0YTgyYzNmMTM1OTJiNDA0MzlmZTUyNDhlNzI1NzZmZGU3YWExODBiZjc3IgogICAgfQogIH0KfQ==",
		"ewogICJ0aW1lc3RhbXAiIDogMTU4OTkyMzIxNTkwNSwKICAicHJvZmlsZUlkIiA6ICJhMmY4MzQ1OTVjODk0YTI3YWRkMzA0OTcxNmNhOTEwYyIsCiAgInByb2ZpbGVOYW1lIiA6ICJiUHVuY2giLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZmIzOTczYTc1MmIyNGEyZjNhYmIwMDM0MjdmNmRiZTZjYTNhNjFkYjBhMWJjZjM1MWM2ZWFiMjdlYzI3ZTUwIgogICAgfQogIH0KfQ==",
		"eyJ0aW1lc3RhbXAiOjE1NzQ0MTkzMTAxNjQsInByb2ZpbGVJZCI6Ijc1MTQ0NDgxOTFlNjQ1NDY4Yzk3MzlhNmUzOTU3YmViIiwicHJvZmlsZU5hbWUiOiJUaGFua3NNb2phbmciLCJzaWduYXR1cmVSZXF1aXJlZCI6dHJ1ZSwidGV4dHVyZXMiOnsiU0tJTiI6eyJ1cmwiOiJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzEyNzE2ZWNiZjViOGRhMDBiMDVmMzE2ZWM2YWY2MWU4YmQwMjgwNWIyMWViOGU0NDAxNTE0NjhkYzY1NjU0OWMifX19",
		"ewogICJ0aW1lc3RhbXAiIDogMTU4OTkyMzAyODAxNSwKICAicHJvZmlsZUlkIiA6ICJhMmY4MzQ1OTVjODk0YTI3YWRkMzA0OTcxNmNhOTEwYyIsCiAgInByb2ZpbGVOYW1lIiA6ICJiUHVuY2giLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMzI2MDMyNTE3MWE3YmE4NDYwODMwYzBlZWE1MTVjNzU3YTY2NWU1YjE2YTE0MjA3YmExYTMxODI3NTJiZWU4NyIKICAgIH0KICB9Cn0=",
		"ewogICJ0aW1lc3RhbXAiIDogMTU5NTQyODIyMDAyMCwKICAicHJvZmlsZUlkIiA6ICJkYTQ5OGFjNGU5Mzc0ZTVjYjYxMjdiMzgwODU1Nzk4MyIsCiAgInByb2ZpbGVOYW1lIiA6ICJOaXRyb2hvbGljXzIiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNjJkOGZkM2FhNTYxN2IxZGFjMGFhZTljODFmNmRkNzBhZDkzYTU5OTQyZjQ2MGQyN2U0ZDU1YTVjYjg5MThlOCIKICAgIH0KICB9Cn0=",
		"eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNTZmYzg1NGJiODRjZjRiNzY5NzI5Nzk3M2UwMmI3OWJjMTA2OTg0NjBiNTFhNjM5YzYwZTVlNDE3NzM0ZTExIn19fQ==",
		"ewogICJ0aW1lc3RhbXAiIDogMTU4OTc5MzA2ODgzOSwKICAicHJvZmlsZUlkIiA6ICIyYzEwNjRmY2Q5MTc0MjgyODRlM2JmN2ZhYTdlM2UxYSIsCiAgInByb2ZpbGVOYW1lIiA6ICJOYWVtZSIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS83ZGU3YmJiZGYyMmJmZTE3OTgwZDRlMjA2ODdlMzg2ZjExZDU5ZWUxZGI2ZjhiNDc2MjM5MWI3OWE1YWM1MzJkIgogICAgfQogIH0KfQ==",
		"ewogICJ0aW1lc3RhbXAiIDogMTU5ODk3NzI1OTM1NywKICAicHJvZmlsZUlkIiA6ICJlNzkzYjJjYTdhMmY0MTI2YTA5ODA5MmQ3Yzk5NDE3YiIsCiAgInByb2ZpbGVOYW1lIiA6ICJUaGVfSG9zdGVyX01hbiIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9jMTAwN2M1YjcxMTRhYmVjNzM0MjA2ZDRmYzYxM2RhNGYzYTBlOTlmNzFmZjk0OWNlZGFkYzk5MDc5MTM1YTBiIgogICAgfQogIH0KfQ==",
	)

	private val TEXTURE_URL_REGEX = Regex("""textures\.minecraft\.net/texture/([0-9a-fA-F]+)""")
	private val WATCHER_HASHES: Set<String> = WATCHER_SKULLS.mapNotNull(::extractTextureHash).toSet()
	private val MOB_HASHES: Set<String> = MOB_SKULLS.mapNotNull(::extractTextureHash).toSet()

	fun extractTextureHash(base64: String): String? {
		if (base64.isEmpty()) return null
		val decoded = try {
			String(Base64.getMimeDecoder().decode(base64), StandardCharsets.UTF_8)
		} catch (_: IllegalArgumentException) {
			return null
		}
		return TEXTURE_URL_REGEX.find(decoded)?.groupValues?.get(1)?.lowercase(Locale.ROOT)
	}

	fun isWatcherSkull(base64: String?): Boolean {
		if (base64.isNullOrEmpty()) return false
		if (base64 in WATCHER_SKULLS) return true
		val hash = extractTextureHash(base64) ?: return false
		return hash in WATCHER_HASHES
	}

	fun isMobSkull(base64: String?): Boolean {
		if (base64.isNullOrEmpty()) return false
		if (base64 in MOB_SKULLS) return true
		val hash = extractTextureHash(base64) ?: return false
		return hash in MOB_HASHES
	}
}

object BloodCampMoveTimerPanel {
	fun buildEditorStub(state: ModuleState): HudPanel {
		val position = state.value(BloodCampModule.POSITION) as HudPosition
		val lines = JsonArray().apply { add("20.00") }
		val json = JsonObject().apply {
			addProperty("id", BloodCampModule.ID)
			addProperty("style", "compact")
			addProperty("visible", false)
			addProperty("background", false)
			addProperty("x", position.x)
			addProperty("y", position.y)
			add("lines", lines)
		}
		return HudPanel(false, json.toString())
	}
}
