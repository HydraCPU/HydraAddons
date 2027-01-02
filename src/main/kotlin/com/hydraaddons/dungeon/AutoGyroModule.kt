package com.hydraaddons.dungeon

import com.hydraaddons.module.Category
import com.hydraaddons.module.GenericModule
import com.hydraaddons.module.SettingSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class TerracottaSample(
	val id: Int,
	val x: Double,
	val y: Double,
	val z: Double,
	val yaw: Float,
	val headYaw: Float,
)

data class TerracottaCluster(
	val size: Int,
	val expireTick: Long,
	val firstSpawnTick: Long,
	val centerX: Double,
	val centerZ: Double,
)

data class GyroAimPoint(
	val x: Double,
	val y: Double,
	val z: Double,
)

enum class AutoGyroWave {
	WAITING_WAVE_1,
	ARMED_CAST,
	WAITING_WAVE_2,
	WAITING_WAVE_3,
	DONE,
}

enum class AutoGyroMoveState {
	IDLE,
	START_DELAY,
	WALKING,
	SETTLING,
	AIMING,
	READY,
	CANCELLED_BY_USER,
}

data class AutoGyroMoveStep(
	val pressForward: Boolean,
	val wantYaw: Double?,
	val wantPitch: Double?,
	val targetId: Int,
	val maxDurationSec: Double = 0.85,
)

sealed interface AutoGyroAction {
	data class SelectSlot(val slot: Int) : AutoGyroAction
	data object CastLeftClick : AutoGyroAction
	data class RestoreSlot(val slot: Int) : AutoGyroAction
}

object AutoGyroModule {
	const val ID = "auto_gyro"
	const val MAGE_ONLY = "mage_only"
	const val AUTO_MOVE = "auto_move"
	const val AUTO_AIM = "auto_aim"
	const val AUTO_SWAP = "auto_swap"
	const val I_HATE_CARPET = "i_hate_carpet"
	const val WAVE1_EXTRA_DELAY = "wave1_extra_delay"
	const val MIN_DELAY = "min_delay"
	const val MAX_DELAY = "max_delay"
	const val PRE_CAST_MIN = "pre_cast_min"
	const val PRE_CAST_MAX = "pre_cast_max"
	const val CLUSTER_RADIUS = "cluster_radius"

	fun build() = GenericModule(
		id = ID,
		name = "Auto Gyro",
		description = "Automatically walks to the F6/M6 gyro spot, aims with human MDN rotation, and casts 3 Terracotta waves.",
		category = Category.DUNGEONS,
		section = DungeonSection.F6.name,
		defaultEnabled = false,
		settings = listOf(
			SettingSpec.Toggle(MAGE_ONLY, "Mage Only", true),
			SettingSpec.Toggle(AUTO_MOVE, "Auto Move", true),
			SettingSpec.Toggle(AUTO_AIM, "Auto Aim", true),
			SettingSpec.Toggle(AUTO_SWAP, "Auto Swap", true),
			SettingSpec.Toggle(I_HATE_CARPET, "I Hate Carpet", false),
			SettingSpec.Slider(WAVE1_EXTRA_DELAY, "First Wave Extra Delay", 0.0, 3000.0, 50.0, 1500.0, "ms"),
			SettingSpec.Slider(MIN_DELAY, "Min Delay", 150.0, 400.0, 10.0, 250.0, "ms"),
			SettingSpec.Slider(MAX_DELAY, "Max Delay", 250.0, 600.0, 10.0, 400.0, "ms"),
			SettingSpec.Slider(PRE_CAST_MIN, "Wave 2/3 Pre-Cast Min", 0.0, 1000.0, 50.0, 0.0, "ms"),
			SettingSpec.Slider(PRE_CAST_MAX, "Wave 2/3 Pre-Cast Max", 0.0, 1500.0, 50.0, 700.0, "ms"),
			SettingSpec.Slider(CLUSTER_RADIUS, "Terracotta Cluster Radius", 3.0, 10.0, 0.5, 6.0, "b"),
		),
	)
}

object AutoGyroLogic {
	const val CAST_DEDUPE_TICKS = 30L
	const val GYRO_TARGET_X = -10.5
	const val GYRO_NO_CARPET_TARGET_X = -11.5
	const val GYRO_TARGET_Y = 69.625
	const val GYRO_TARGET_Z = 39.5

	fun targetX(iHateCarpet: Boolean): Double =
		if (iHateCarpet) GYRO_NO_CARPET_TARGET_X else GYRO_TARGET_X

	fun maxWaves(iHateCarpet: Boolean): Int =
		if (iHateCarpet) 1 else 3

	fun allowsSeamlessPortalHandoff(
		autoGyroEnabled: Boolean,
		autoMoveEnabled: Boolean,
		autoEnterEnabled: Boolean,
		floorNumber: Int,
		classAllowed: Boolean,
	): Boolean = autoGyroEnabled && autoMoveEnabled && autoEnterEnabled && floorNumber == 6 && classAllowed
	const val POST_CAST_WINDOW_TICKS = 65L
	const val CLUSTER_SPAN_TICKS = 20L
	const val USER_MOUSE_PRIORITY_MS = 300L

	fun isSadanEnoughMessage(rawMessage: String): Boolean =
		DungeonRunState.stripFormatting(rawMessage).trim() == "[BOSS] Sadan: ENOUGH!"

	fun isTerracottaName(rawName: String): Boolean =
		DungeonRunState.stripFormatting(rawName).trim().startsWith("Terracotta", ignoreCase = true)

	fun angularDiffDeg(a: Float, b: Float): Float {
		var diff = (a - b) % 360f
		if (diff > 180f) diff -= 360f
		if (diff < -180f) diff += 360f
		return abs(diff)
	}

	fun isAimedNearTarget(
		eyeX: Double,
		eyeY: Double,
		eyeZ: Double,
		yawDeg: Double,
		pitchDeg: Double,
		targetX: Double = GYRO_TARGET_X,
		targetY: Double = GYRO_TARGET_Y,
		targetZ: Double = GYRO_TARGET_Z,
		toleranceDeg: Double = 10.0,
	): Boolean {
		val (wantYaw, wantPitch) = AutoGyroMovePlanner.yawPitchTo(eyeX, eyeY, eyeZ, targetX, targetY, targetZ)
		val errYaw = angularDiffDeg(yawDeg.toFloat(), wantYaw.toFloat()).toDouble()
		val errPitch = abs(pitchDeg - wantPitch)
		return hypot(errYaw, errPitch) <= toleranceDeg
	}

	fun sampleGaussianDelayTicks(
		minMs: Long,
		maxMs: Long,
		wave: Int,
		wave1ExtraMs: Long = 0L,
		random: Random = Random.Default,
	): Long {
		val extra = if (wave == 1) wave1ExtraMs.coerceAtLeast(0L) else 0L
		val lo = (minOf(minMs, maxMs).coerceAtLeast(0L) + extra)
		val hi = (maxOf(minMs, maxMs).coerceAtLeast(0L) + extra).coerceAtLeast(lo)
		val sampledMs = if (lo == hi) {
			lo
		} else {
			val centerRatio = when (wave) {
				1 -> 0.46
				2 -> 0.52
				else -> 0.56
			}
			truncatedGaussianLong(lo, hi, centerRatio, 0.22, random)
		}
		return (sampledMs / 50.0).roundToLong().coerceAtLeast(1L)
	}

	fun samplePreCastLeadTicks(
		minMs: Long,
		maxMs: Long,
		wave: Int,
		random: Random = Random.Default,
	): Long {
		val lo = minOf(minMs, maxMs).coerceAtLeast(0L)
		val hi = maxOf(minMs, maxMs).coerceAtLeast(lo)
		val sampledMs = if (lo == hi) {
			lo
		} else {
			val centerRatio = if (wave == 2) 0.48 else 0.54
			truncatedGaussianLong(lo, hi, centerRatio, 0.24, random)
		}
		return (sampledMs / 50.0).roundToLong().coerceAtLeast(0L)
	}

	fun sampleSwapPreClickTicks(random: Random = Random.Default): Long =
		truncatedGaussianLong(1L, 3L, 0.48, 0.28, random)

	fun sampleSwapBackTicks(random: Random = Random.Default): Long =
		truncatedGaussianLong(2L, 4L, 0.50, 0.28, random)

	internal fun truncatedGaussianDouble(
		lo: Double,
		hi: Double,
		center: Double,
		sigma: Double,
		random: Random,
	): Double {
		if (hi <= lo) return lo
		val u1 = random.nextDouble().coerceIn(1e-9, 1.0 - 1e-9)
		val u2 = random.nextDouble()
		val z = sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
		return (center + z * sigma.coerceAtLeast(1e-6)).coerceIn(lo, hi)
	}

	internal fun truncatedGaussianLong(
		lo: Long,
		hi: Long,
		centerRatio: Double,
		sigmaRatio: Double,
		random: Random,
	): Long {
		val span = (hi - lo).toDouble()
		val mean = lo + span * centerRatio
		val sigma = (span * sigmaRatio).coerceAtLeast(1.0)
		return truncatedGaussianDouble(lo.toDouble(), hi.toDouble(), mean, sigma, random).roundToLong().coerceIn(lo, hi)
	}
}

object AutoGyroClusterSelector {
	fun selectWaveCluster(
		pots: List<TerracottaPotRecord>,
		castX: Double,
		castZ: Double,
		castTick: Long,
		currentTick: Long,
		radius: Double = 6.0,
		postCastWindowTicks: Long = AutoGyroLogic.POST_CAST_WINDOW_TICKS,
		clusterSpanTicks: Long = AutoGyroLogic.CLUSTER_SPAN_TICKS,
		minClusterSize: Int = 3,
	): TerracottaCluster? {
		if (pots.isEmpty()) return null
		val rSq = radius * radius
		val spatial = pots.filter { pot ->
			val dx = (pot.pos.x + 0.5) - castX
			val dz = (pot.pos.z + 0.5) - castZ
			dx * dx + dz * dz <= rSq
		}
		if (spatial.isEmpty()) return null
		val maxPrimarySpawn = castTick + postCastWindowTicks
		val primary = spatial.filter { it.spawnTick in castTick..maxPrimarySpawn }
		findBestCluster(primary, clusterSpanTicks, minClusterSize)?.let { return it }
		if (currentTick >= maxPrimarySpawn + 10L) {
			findBestCluster(primary, clusterSpanTicks, 2)?.let { return it }
			findBestCluster(spatial, clusterSpanTicks, minClusterSize)?.let { return it }
		}
		return null
	}

	private fun findBestCluster(
		candidates: List<TerracottaPotRecord>,
		spanTicks: Long,
		minSize: Int,
	): TerracottaCluster? {
		if (candidates.size < minSize) return null
		val sorted = candidates.sortedBy { it.expireTick }
		var bestStart = -1
		var bestEnd = -1
		var bestCount = 0
		var bestFirstSpawn = Long.MAX_VALUE
		var j = 0
		for (i in sorted.indices) {
			if (j < i) j = i
			while (j + 1 < sorted.size && sorted[j + 1].expireTick - sorted[i].expireTick <= spanTicks) {
				j++
			}
			val count = j - i + 1
			if (count < minSize) continue
			var firstSpawn = Long.MAX_VALUE
			for (k in i..j) {
				if (sorted[k].spawnTick < firstSpawn) firstSpawn = sorted[k].spawnTick
			}
			val better = count > bestCount || (count == bestCount && firstSpawn < bestFirstSpawn)
			if (better) {
				bestCount = count
				bestStart = i
				bestEnd = j
				bestFirstSpawn = firstSpawn
			}
		}
		if (bestStart < 0) return null
		val slice = sorted.subList(bestStart, bestEnd + 1)
		val repExpire = slice[slice.size / 4].expireTick
		var sumX = 0.0
		var sumZ = 0.0
		for (pot in slice) {
			sumX += pot.pos.x + 0.5
			sumZ += pot.pos.z + 0.5
		}
		return TerracottaCluster(
			size = slice.size,
			expireTick = repExpire,
			firstSpawnTick = bestFirstSpawn,
			centerX = sumX / slice.size,
			centerZ = sumZ / slice.size,
		)
	}
}

object AutoGyroMovePlanner {
	fun sampleStopPoint(
		startX: Double,
		startZ: Double,
		targetX: Double = AutoGyroLogic.GYRO_TARGET_X,
		targetZ: Double = AutoGyroLogic.GYRO_TARGET_Z,
		random: Random = Random.Default,
	): Pair<Double, Double> {
		val dx = targetX - startX
		val dz = targetZ - startZ
		val dist = hypot(dx, dz)
		val ux = if (dist > 1e-4) dx / dist else 0.0
		val uz = if (dist > 1e-4) dz / dist else -1.0
		val leftX = uz
		val leftZ = -ux

		val behavior = HumanBehaviorModel.INSTANCE
		val alongOffset: Double
		val leftOffset: Double
		if (behavior != null) {
			val approach = behavior.sampleBossApproach(random)
			alongOffset = approach.stopAlong
			leftOffset = approach.stopLeft.coerceAtLeast(0.0)
		} else {
			alongOffset = if (random.nextDouble() < 0.015) {
				AutoGyroLogic.truncatedGaussianDouble(0.05, 0.36, 0.16, 0.09, random)
			} else {
				AutoGyroLogic.truncatedGaussianDouble(-1.55, 0.05, -0.52, 0.38, random)
			}
			leftOffset = AutoGyroLogic.truncatedGaussianDouble(0.0, 1.45, 0.42, 0.38, random).coerceAtLeast(0.0)
		}

		val stopX = targetX + ux * alongOffset + leftX * leftOffset
		val stopZ = targetZ + uz * alongOffset + leftZ * leftOffset
		return stopX to stopZ
	}

	fun sampleAimPoint(
		random: Random = Random.Default,
		baseX: Double = AutoGyroLogic.GYRO_TARGET_X,
		baseY: Double = AutoGyroLogic.GYRO_TARGET_Y,
		baseZ: Double = AutoGyroLogic.GYRO_TARGET_Z,
		spreadXz: Double = 0.24,
	): GyroAimPoint {
		val ox = AutoGyroLogic.truncatedGaussianDouble(-spreadXz, spreadXz, 0.0, spreadXz * 0.45, random)
		val oy = AutoGyroLogic.truncatedGaussianDouble(-0.02, 0.02, 0.0, 0.01, random)
		val oz = AutoGyroLogic.truncatedGaussianDouble(-spreadXz, spreadXz, 0.0, spreadXz * 0.45, random)
		return GyroAimPoint(baseX + ox, baseY + oy, baseZ + oz)
	}

	fun yawPitchTo(eyeX: Double, eyeY: Double, eyeZ: Double, targetX: Double, targetY: Double, targetZ: Double): Pair<Double, Double> {
		val dx = targetX - eyeX
		val dy = targetY - eyeY
		val dz = targetZ - eyeZ
		val horiz = hypot(dx, dz).coerceAtLeast(1e-5)
		val yaw = Math.toDegrees(atan2(-dx, dz))
		val pitch = Math.toDegrees(-atan2(dy, horiz)).coerceIn(-89.0, 89.0)
		return yaw to pitch
	}
}

class AutoGyroMoveController(private val random: Random = Random.Default) {
	var state: AutoGyroMoveState = AutoGyroMoveState.IDLE
		private set
	var stopX: Double = AutoGyroLogic.GYRO_TARGET_X
		private set
	var stopZ: Double = AutoGyroLogic.GYRO_TARGET_Z
		private set
	var aimPoint: GyroAimPoint = GyroAimPoint(
		AutoGyroLogic.GYRO_TARGET_X,
		AutoGyroLogic.GYRO_TARGET_Y,
		AutoGyroLogic.GYRO_TARGET_Z,
	)
		private set

	private var fwdX = 0.0
	private var fwdZ = -1.0
	private var startDelayUntilMs = 0L
	private var walkStartedMs = 0L
	private var settleUntilMs = 0L
	private var walkYaw = 0.0
	private var walkPitchBase = 1.2
	private var flickStartDist = 10.6
	private var midRunFlickStarted = false
	private var lockedPreviewPitch: Double? = null
	private var previewMaxDuration = 0.60
	private var predictedStopYaw: Double? = null
	private var predictedStopPitch: Double? = null
	private var keepForwardHeld = false
	private var lockedAimYaw: Double? = null
	private var lockedAimPitch: Double? = null
	private var lastUserMouseMs = 0L
	private var targetSeq = 1

	val isFlickingToTarget: Boolean
		get() = midRunFlickStarted || state == AutoGyroMoveState.SETTLING || state == AutoGyroMoveState.AIMING

	fun reset() {
		state = AutoGyroMoveState.IDLE
		startDelayUntilMs = 0L
		walkStartedMs = 0L
		settleUntilMs = 0L
		midRunFlickStarted = false
		lockedPreviewPitch = null
		previewMaxDuration = 0.60
		predictedStopYaw = null
		predictedStopPitch = null
		keepForwardHeld = false
		lockedAimYaw = null
		lockedAimPitch = null
		lastUserMouseMs = 0L
	}

	fun onUserMoveInput() {
		keepForwardHeld = false
		if (state == AutoGyroMoveState.START_DELAY ||
			state == AutoGyroMoveState.WALKING ||
			state == AutoGyroMoveState.SETTLING
		) {
			state = AutoGyroMoveState.CANCELLED_BY_USER
		}
	}

	fun onUserMouseMove(nowMs: Long) {
		lastUserMouseMs = nowMs
	}

	fun isUserMouseActive(nowMs: Long): Boolean =
		lastUserMouseMs > 0L && nowMs - lastUserMouseMs < AutoGyroLogic.USER_MOUSE_PRIORITY_MS

	fun onBossEnter(
		startX: Double,
		startY: Double,
		startZ: Double,
		nowMs: Long,
		targetX: Double = AutoGyroLogic.GYRO_TARGET_X,
		seamlessForward: Boolean = false,
	) {
		if (startY !in 65.0..75.0) return
		val dist = hypot(targetX - startX, AutoGyroLogic.GYRO_TARGET_Z - startZ)
		if (dist > 95.0) return
		aimPoint = AutoGyroMovePlanner.sampleAimPoint(random, baseX = targetX, spreadXz = 0.20)
		lockedAimYaw = null
		lockedAimPitch = null
		midRunFlickStarted = false
		lockedPreviewPitch = null
		previewMaxDuration = 0.60
		predictedStopYaw = null
		predictedStopPitch = null
		targetSeq++
		if (dist <= 1.65) {
			stopX = startX
			stopZ = startZ
			keepForwardHeld = false
			state = AutoGyroMoveState.AIMING
			return
		}
		val behavior = HumanBehaviorModel.INSTANCE
		val dx = targetX - startX
		val dz = AutoGyroLogic.GYRO_TARGET_Z - startZ
		val ux = if (dist > 1e-4) dx / dist else 0.0
		val uz = if (dist > 1e-4) dz / dist else -1.0
		val leftX = uz
		val leftZ = -ux
		val sx: Double
		val sz: Double
		val yawRes: Double
		if (behavior != null) {
			val approach = behavior.sampleBossApproach(random)
			val clampedAlong = approach.stopAlong.coerceIn(-2.65, -0.35)
			val clampedLeft = approach.stopLeft.coerceIn(0.25, 1.55)
			sx = targetX + ux * clampedAlong + leftX * clampedLeft
			sz = AutoGyroLogic.GYRO_TARGET_Z + uz * clampedAlong + leftZ * clampedLeft
			yawRes = approach.walkYawResidualDeg.coerceIn(-0.45, 0.15)
			walkPitchBase = approach.walkPitchDeg.coerceIn(0.0, 5.5)
			flickStartDist = approach.flickStartDist.coerceIn(5.0, 18.0)
		} else {
			val pair = AutoGyroMovePlanner.sampleStopPoint(startX, startZ, targetX = targetX, random = random)
			sx = pair.first
			sz = pair.second
			yawRes = AutoGyroLogic.truncatedGaussianDouble(-0.65, 0.65, 0.0, 0.35, random)
			walkPitchBase = AutoGyroLogic.truncatedGaussianDouble(0.0, 5.0, 1.2, 1.4, random)
			flickStartDist = AutoGyroLogic.truncatedGaussianDouble(5.5, 17.0, 10.6, 3.8, random)
		}
		stopX = sx
		stopZ = sz
		val vx = sx - startX
		val vz = sz - startZ
		val len = hypot(vx, vz).coerceAtLeast(1e-4)
		fwdX = vx / len
		fwdZ = vz / len
		walkYaw = BloodRotation.wrapDegrees(Math.toDegrees(atan2(-vx, vz)) + yawRes)
		if (seamlessForward) {
			keepForwardHeld = true
			walkStartedMs = nowMs
			startDelayUntilMs = nowMs
			state = AutoGyroMoveState.WALKING
		} else {
			keepForwardHeld = false
			val delayMs = behavior?.sampleBossFreshStartDelayMs(random)
				?: AutoGyroLogic.truncatedGaussianLong(100L, 420L, 0.45, 0.25, random)
			startDelayUntilMs = nowMs + delayMs
			state = AutoGyroMoveState.START_DELAY
		}
	}

	fun ensureAimPoint(targetX: Double) {
		if (abs(aimPoint.x - targetX) > 0.35) {
			aimPoint = AutoGyroMovePlanner.sampleAimPoint(random, baseX = targetX, spreadXz = 0.20)
			lockedAimYaw = null
			lockedAimPitch = null
		}
	}

	fun tick(
		playerX: Double,
		playerY: Double,
		playerZ: Double,
		playerYaw: Double,
		horizontalSpeed: Double,
		nowMs: Long,
		autoMoveEnabled: Boolean = true,
		autoAimEnabled: Boolean = true,
		velX: Double = 0.0,
		velZ: Double = 0.0,
	): AutoGyroMoveStep {
		if (!autoMoveEnabled && (state == AutoGyroMoveState.START_DELAY || state == AutoGyroMoveState.WALKING || state == AutoGyroMoveState.SETTLING)) {
			state = AutoGyroMoveState.IDLE
		}
		when (state) {
			AutoGyroMoveState.IDLE, AutoGyroMoveState.CANCELLED_BY_USER, AutoGyroMoveState.READY -> {
				return AutoGyroMoveStep(false, null, null, targetSeq)
			}
			AutoGyroMoveState.START_DELAY -> {
				if (nowMs < startDelayUntilMs) return AutoGyroMoveStep(false, null, null, targetSeq)
				walkStartedMs = nowMs
				state = AutoGyroMoveState.WALKING
				return computeWalkStep(playerX, playerY, playerZ, playerYaw, horizontalSpeed, nowMs, autoAimEnabled, velX, velZ)
			}
			AutoGyroMoveState.WALKING -> {
				return computeWalkStep(playerX, playerY, playerZ, playerYaw, horizontalSpeed, nowMs, autoAimEnabled, velX, velZ)
			}
			AutoGyroMoveState.SETTLING -> {
				if (!autoAimEnabled) {
					if (nowMs < settleUntilMs && horizontalSpeed >= 0.012) {
						return AutoGyroMoveStep(false, null, null, targetSeq)
					}
					state = AutoGyroMoveState.READY
					return AutoGyroMoveStep(false, null, null, targetSeq)
				}
				if (nowMs < settleUntilMs && horizontalSpeed >= 0.012) {
					val yaw = predictedStopYaw ?: AutoGyroMovePlanner.yawPitchTo(playerX, playerY + 1.62, playerZ, aimPoint.x, aimPoint.y, aimPoint.z).first
					val pitch = predictedStopPitch ?: AutoGyroMovePlanner.yawPitchTo(playerX, playerY + 1.62, playerZ, aimPoint.x, aimPoint.y, aimPoint.z).second
					return AutoGyroMoveStep(false, yaw, pitch, targetSeq, maxDurationSec = 0.65)
				}
				val (exactYaw, exactPitch) = AutoGyroMovePlanner.yawPitchTo(playerX, playerY + 1.62, playerZ, aimPoint.x, aimPoint.y, aimPoint.z)
				state = AutoGyroMoveState.AIMING
				lockedAimYaw = exactYaw
				lockedAimPitch = exactPitch
				return AutoGyroMoveStep(false, exactYaw, exactPitch, targetSeq, maxDurationSec = 0.65)
			}
			AutoGyroMoveState.AIMING -> {
				if (!autoAimEnabled) {
					state = AutoGyroMoveState.READY
					return AutoGyroMoveStep(false, null, null, targetSeq)
				}
				var yaw = lockedAimYaw
				var pitch = lockedAimPitch
				if (yaw == null || pitch == null) {
					val computed = AutoGyroMovePlanner.yawPitchTo(playerX, playerY + 1.62, playerZ, aimPoint.x, aimPoint.y, aimPoint.z)
					yaw = computed.first
					pitch = computed.second
					lockedAimYaw = yaw
					lockedAimPitch = pitch
				}
				return AutoGyroMoveStep(false, yaw, pitch, targetSeq, maxDurationSec = 0.65)
			}
		}
	}

	fun markAimed() {
		if (state == AutoGyroMoveState.AIMING) {
			state = AutoGyroMoveState.READY
		}
	}

	private fun computeWalkStep(
		playerX: Double,
		playerY: Double,
		playerZ: Double,
		playerYaw: Double,
		horizontalSpeed: Double,
		nowMs: Long,
		autoAimEnabled: Boolean,
		velX: Double,
		velZ: Double,
	): AutoGyroMoveStep {
		if (nowMs - walkStartedMs > 10_000L || abs(playerY - AutoGyroLogic.GYRO_TARGET_Y) > 5.0) {
			keepForwardHeld = false
			state = AutoGyroMoveState.IDLE
			return AutoGyroMoveStep(false, null, null, targetSeq)
		}
		val remX = stopX - playerX
		val remZ = stopZ - playerZ
		val dist = hypot(remX, remZ)
		val forwardProj = remX * fwdX + remZ * fwdZ
		val stopMargin = max(0.30, horizontalSpeed * 3.35)
		if (dist <= stopMargin || forwardProj <= max(0.14, stopMargin * 0.92)) {
			keepForwardHeld = false
			state = AutoGyroMoveState.SETTLING
			settleUntilMs = nowMs + 400L
			targetSeq++
			if (!autoAimEnabled) {
				return AutoGyroMoveStep(false, null, null, targetSeq)
			}
			val velLen = hypot(velX, velZ)
			val predX = if (velLen >= 0.05) playerX + velX * 2.20 else stopX
			val predZ = if (velLen >= 0.05) playerZ + velZ * 2.20 else stopZ
			val (predYaw, predPitch) = AutoGyroMovePlanner.yawPitchTo(predX, playerY + 1.62, predZ, aimPoint.x, aimPoint.y, aimPoint.z)
			predictedStopYaw = predYaw
			predictedStopPitch = predPitch
			return AutoGyroMoveStep(false, predYaw, predPitch, targetSeq, maxDurationSec = 0.65)
		}
		if (dist > 12.0 && !midRunFlickStarted) {
			val directYaw = Math.toDegrees(atan2(-remX, remZ))
			if (AutoGyroLogic.angularDiffDeg(walkYaw.toFloat(), directYaw.toFloat()) > 4.5f) {
				walkYaw = directYaw
			}
		}
		val distToTarget = hypot(aimPoint.x - playerX, aimPoint.z - playerZ)
		val pressW = keepForwardHeld || AutoGyroLogic.angularDiffDeg(playerYaw.toFloat(), walkYaw.toFloat()) <= 24.0f
		if (autoAimEnabled && distToTarget <= flickStartDist) {
			if (!midRunFlickStarted) {
				midRunFlickStarted = true
				val relX = stopX - fwdX * 1.25
				val relZ = stopZ - fwdZ * 1.25
				val rawPreview = AutoGyroMovePlanner.yawPitchTo(relX, playerY + 1.62, relZ, aimPoint.x, aimPoint.y, aimPoint.z).second
				lockedPreviewPitch = rawPreview.coerceIn(max(walkPitchBase + 8.0, 14.0), 27.0)
				val speedBps = max(6.0, horizontalSpeed * 36.6)
				previewMaxDuration = ((dist - 1.25).coerceAtLeast(1.5) / speedBps).coerceIn(0.32, 0.90)
				targetSeq++
			}
			return AutoGyroMoveStep(pressW, walkYaw, lockedPreviewPitch ?: walkPitchBase, targetSeq, maxDurationSec = previewMaxDuration)
		}
		return AutoGyroMoveStep(pressW, walkYaw, walkPitchBase, targetSeq, maxDurationSec = 0.45)
	}
}

class GyroHumanRotation(
	private val random: java.util.Random = java.util.Random(),
	private val primaryModel: ScaledRotationMdnModel? = ScaledRotationMdnModel.GYRO_AIM,
	private val fallbackSmallModel: ScaledRotationMdnModel? = ScaledRotationMdnModel.GYRO_AIM,
	private val preferCwNear180: Boolean = false,
	private val maxAlongCap: Double = 1.06,
	private val maxAcrossCap: Double = 0.20,
) {
	private val work = FloatArray(32)
	private val curve = FloatArray(51)
	private val times = DoubleArray(BloodRotationModel.KNOTS + 1)
	private var activeId = -1
	private var startYaw = 0.0
	private var startPitch = 0.0
	private var dx = 0.0
	private var dy = 0.0
	private var duration = 0.0
	private var speedLimit = 320.0
	private var acrossScale = 1.0
	private var expectedYaw = Double.NaN
	private var expectedPitch = Double.NaN
	private var startedNs = 0L
	private var lastFrameNs = 0L

	var stepYaw: Double = 0.0
		private set
	var stepPitch: Double = 0.0
		private set

	fun clear() {
		activeId = -1
		expectedYaw = Double.NaN
		expectedPitch = Double.NaN
	}

	fun advance(
		targetId: Int,
		yaw: Double,
		pitch: Double,
		wantYaw: Double,
		wantPitch: Double,
		nowNs: Long,
		maxDurationSeconds: Double = 1.45,
	): Boolean {
		val yawError = BloodRotation.wrapDegrees(wantYaw - yaw)
		val pitchError = wantPitch - pitch
		if (!yawError.isFinite() || !pitchError.isFinite()) {
			clear()
			return false
		}
		val errLen = hypot(yawError, pitchError)
		if (errLen < 0.35) {
			clear()
			stepYaw = 0.0
			stepPitch = 0.0
			return false
		}
		var driftX = BloodRotation.wrapDegrees(wantYaw - startYaw - dx)
		var driftY = wantPitch - startPitch - dy
		val externalShift = expectedYaw.isFinite() &&
			hypot(BloodRotation.wrapDegrees(yaw - expectedYaw), pitch - expectedPitch) > 3.5
		if (targetId != activeId || nowNs - lastFrameNs > 120_000_000L || hypot(driftX, driftY) > 10.0 || externalShift) {
			startSegment(targetId, yaw, pitch, yawError, pitchError, nowNs, maxDurationSeconds)
			driftX = 0.0
			driftY = 0.0
		}
		val dt = max(0L, nowNs - lastFrameNs) * 1e-9
		lastFrameNs = nowNs
		val elapsed = ((nowNs - startedNs) * 1e-9).coerceIn(0.0, duration)
		var i = 0
		while (i < BloodRotationModel.KNOTS - 1 && elapsed > times[i + 1]) i++
		val segSpan = max(1e-6, times[i + 1] - times[i])
		val f = ((elapsed - times[i]) / segSpan).coerceIn(0.0, 1.0)
		val t = (i + f) / BloodRotationModel.KNOTS
		val along = lerp(f, knot(i, 0), knot(i + 1, 0))
		val across = lerp(f, knot(i, 1), knot(i + 1, 1)) * acrossScale
		val sampleYaw = startYaw + dx * along - dy * across + t * driftX
		val samplePitch = (startPitch + dy * along + dx * across + t * driftY).coerceIn(-89.0, 89.0)

		val rounded = expectedYaw.isFinite() &&
			hypot(BloodRotation.wrapDegrees(yaw - expectedYaw), pitch - expectedPitch) <= 0.65
		val baseYaw = if (rounded) expectedYaw else yaw
		val basePitch = if (rounded) expectedPitch else pitch
		val sx = BloodRotation.wrapDegrees(sampleYaw - baseYaw)
		val sy = samplePitch - basePitch
		val dist = hypot(sx, sy)
		val maxStep = if (preferCwNear180) 24.0 else 14.0
		val budget = min(maxStep, dt * speedLimit)
		val scale = if (dist > budget && dist > 1e-9) budget / dist else 1.0
		stepYaw = BloodRotation.wrapDegrees(baseYaw + sx * scale - yaw)
		stepPitch = basePitch + sy * scale - pitch
		if (elapsed >= duration && scale == 1.0) {
			activeId = -1
			expectedYaw = Double.NaN
			expectedPitch = Double.NaN
		} else {
			expectedYaw = BloodRotation.wrapDegrees(yaw + stepYaw)
			expectedPitch = (pitch + stepPitch).coerceIn(-89.0, 89.0)
		}
		return true
	}

	private fun startSegment(
		targetId: Int,
		yaw: Double,
		pitch: Double,
		rawYawError: Double,
		pitchError: Double,
		nowNs: Long,
		maxDurationSeconds: Double,
	) {
		val cwProb = HumanBehaviorModel.INSTANCE?.portalCwProbability ?: 0.98
		val yawError = if (preferCwNear180 && abs(rawYawError) >= 165.0 && rawYawError < 0.0 && random.nextDouble() < cwProb) {
			rawYawError + 360.0
		} else {
			rawYawError
		}
		val length = hypot(yawError, pitchError)
		val model = if (preferCwNear180 && length < 55.0) {
			fallbackSmallModel ?: primaryModel
		} else {
			primaryModel
		}
		val modelMinDur = model?.minDurSec ?: 0.14
		val modelMaxSpeed = model?.maxSpeedDegPerSec ?: 450.0
		val minDur = max(modelMinDur, length / modelMaxSpeed)
		val maxDur = max(minDur, maxDurationSeconds.coerceIn(0.18, 1.75))
		var validMdn = false
		if (model != null) {
			model.predict(yawError, pitchError, pitch, work, curve)
			model.sample(curve, work, random, length)
			val sampledDur = work[0].toDouble()
			if (sampledDur.isFinite() && (0 until 31).all { curve[it].isFinite() }) {
				duration = sampledDur.coerceIn(minDur, maxDur)
				validMdn = true
			}
		}
		if (!validMdn) {
			duration = (minDur + (maxDur - minDur) * 0.45).coerceIn(minDur, maxDur)
			val arcSign = if (random.nextBoolean()) 1.0 else -1.0
			val arcAmp = arcSign * (0.04 + 0.05 * random.nextDouble())
			for (k in 1 until BloodRotationModel.KNOTS) {
				val u = k.toDouble() / BloodRotationModel.KNOTS
				val s = u * u * u * (10.0 + u * (-15.0 + 6.0 * u))
				curve[2 * k - 1] = s.toFloat()
				curve[2 * k] = (arcAmp * sin(PI * u)).toFloat()
			}
		}
		stabilizeCurve(length)
		startYaw = yaw
		startPitch = pitch
		dx = yawError
		dy = pitchError
		schedule(length, modelMaxSpeed)
		startedNs = nowNs
		lastFrameNs = nowNs
		activeId = targetId
		expectedYaw = Double.NaN
		expectedPitch = Double.NaN
	}

	private fun stabilizeCurve(length: Double) {
		val capBase = if (maxAcrossCap <= 0.08) maxAcrossCap else min(maxAcrossCap, 0.06 + 0.008 * min(length, 40.0))
		var prevAlong = 0.0
		for (k in 1 until BloodRotationModel.KNOTS) {
			val alongIdx = 2 * k - 1
			val acrossIdx = 2 * k
			val t = k.toDouble() / BloodRotationModel.KNOTS
			val envelope = sin(t * PI)
			val minAlong = if (k <= 4) -0.01 else prevAlong - 0.015
			val along = curve[alongIdx].toDouble().coerceIn(minAlong, maxAlongCap)
			val cap = capBase * (0.3 + 0.7 * envelope)
			val across = curve[acrossIdx].toDouble().coerceIn(-cap, cap)
			curve[alongIdx] = along.toFloat()
			curve[acrossIdx] = across.toFloat()
			prevAlong = max(prevAlong, along)
		}
	}

	private fun schedule(length: Double, modelMaxSpeed: Double) {
		speedLimit = if (preferCwNear180 && length >= 55.0) {
			modelMaxSpeed
		} else {
			min(modelMaxSpeed, 120.0 + 4.5 * length)
		}
		acrossScale = if (length < 10.0) (0.45 + 0.055 * length).coerceAtMost(1.0) else 1.0
		val interval = duration / BloodRotationModel.KNOTS
		var excess = 0.0
		var spare = 0.0
		times[0] = 0.0
		for (i in 1..BloodRotationModel.KNOTS) {
			val along = knot(i, 0) - knot(i - 1, 0)
			val across = (knot(i, 1) - knot(i - 1, 1)) * acrossScale
			val x = dx * along - dy * across
			val y = dy * along + dx * across
			times[i] = max(interval * 0.4, hypot(x, y) / speedLimit)
			excess += max(0.0, times[i] - interval)
			spare += max(0.0, interval - times[i])
		}
		val fraction = if (spare > 0.0) min(1.0, excess / spare) else 0.0
		for (i in 1..BloodRotationModel.KNOTS) {
			val span = if (times[i] >= interval) times[i] else lerp(fraction, interval, times[i])
			times[i] = times[i - 1] + span
		}
		duration = times[BloodRotationModel.KNOTS]
	}

	private fun knot(i: Int, axis: Int): Double = when (i) {
		0 -> 0.0
		BloodRotationModel.KNOTS -> if (axis == 0) 1.0 else 0.0
		else -> curve[2 * i - 1 + axis].toDouble()
	}

	private fun lerp(t: Double, a: Double, b: Double): Double = a + (b - a) * t

	companion object {
		fun forGyroAim(random: java.util.Random = java.util.Random()): GyroHumanRotation =
			GyroHumanRotation(
				random = random,
				primaryModel = ScaledRotationMdnModel.GYRO_AIM,
				fallbackSmallModel = ScaledRotationMdnModel.GYRO_AIM,
				preferCwNear180 = false,
				maxAlongCap = 1.06,
				maxAcrossCap = 0.20,
			)

		fun forPortal(random: java.util.Random = java.util.Random()): GyroHumanRotation =
			GyroHumanRotation(
				random = random,
				primaryModel = ScaledRotationMdnModel.PORTAL,
				fallbackSmallModel = ScaledRotationMdnModel.GYRO_AIM,
				preferCwNear180 = true,
				maxAlongCap = 1.08,
				maxAcrossCap = 0.06,
			)
	}
}

class AutoGyroController(private val random: Random = Random.Default) {
	private enum class SwapPhase {
		IDLE,
		SWAPPING_TO_GYRO,
	}

	private val baselines = mutableMapOf<Int, TerracottaSample>()

	var waveState: AutoGyroWave = AutoGyroWave.WAITING_WAVE_1
		private set

	var lastCastX: Double = AutoGyroLogic.GYRO_TARGET_X
		private set
	var lastCastZ: Double = AutoGyroLogic.GYRO_TARGET_Z
		private set

	private var completedWaves = 0
	private var lastCastTick = -1L
	private var nextWaveExpireTick = -1L
	private var lockedClusterExpireTick = -1L
	private var waveLeadTicks = -1L
	private var plannedSwapPreTicks = 0L
	private var scheduledCastTick = -1L
	private var scheduledSwapTick = -1L
	private var manualCancelUntilTick = -1L

	private var swapPhase = SwapPhase.IDLE
	private var targetGyroSlot = -1
	private var swapActionAtTick = -1L

	fun lastCastServerTick(): Long = lastCastTick

	fun upcomingCastServerTick(): Long {
		if (waveState == AutoGyroWave.ARMED_CAST && scheduledCastTick >= 0L) return scheduledCastTick
		if ((waveState == AutoGyroWave.WAITING_WAVE_2 || waveState == AutoGyroWave.WAITING_WAVE_3) && nextWaveExpireTick >= 0L) {
			val lead = if (waveLeadTicks >= 0L) waveLeadTicks else 0L
			return (nextWaveExpireTick - lead).coerceAtLeast(0L)
		}
		return -1L
	}

	fun reset() {
		baselines.clear()
		waveState = AutoGyroWave.WAITING_WAVE_1
		completedWaves = 0
		lastCastTick = -1L
		lastCastX = AutoGyroLogic.GYRO_TARGET_X
		lastCastZ = AutoGyroLogic.GYRO_TARGET_Z
		nextWaveExpireTick = -1L
		lockedClusterExpireTick = -1L
		waveLeadTicks = -1L
		plannedSwapPreTicks = 0L
		scheduledCastTick = -1L
		scheduledSwapTick = -1L
		manualCancelUntilTick = -1L
		cancelSwap()
	}

	fun cancelPending() {
		if (waveState == AutoGyroWave.ARMED_CAST) {
			waveState = nextWaitingWave()
		}
		scheduledCastTick = -1L
		scheduledSwapTick = -1L
		cancelSwap()
	}

	private fun cancelSwap() {
		swapPhase = SwapPhase.IDLE
		targetGyroSlot = -1
		swapActionAtTick = -1L
	}

	fun onChat(rawMessage: String) {
		if (AutoGyroLogic.isSadanEnoughMessage(rawMessage)) {
			baselines.clear()
			nextWaveExpireTick = -1L
			lockedClusterExpireTick = -1L
			waveLeadTicks = -1L
			waveState = AutoGyroWave.DONE
			scheduledCastTick = -1L
			scheduledSwapTick = -1L
			cancelSwap()
		}
	}

	fun observeTerracottas(
		samples: List<TerracottaSample>,
		serverTick: Long,
		minDelayMs: Long,
		maxDelayMs: Long,
		wave1ExtraMs: Long = 1_500L,
	) {
		if (waveState != AutoGyroWave.WAITING_WAVE_1) return
		if (manualCancelUntilTick >= 0L && serverTick < manualCancelUntilTick) return
		for (sample in samples) {
			val base = baselines[sample.id]
			if (base == null) {
				baselines[sample.id] = sample
				continue
			}
			val headMoved = AutoGyroLogic.angularDiffDeg(sample.headYaw, base.headYaw) > 2.5f
			val bodyTurned = AutoGyroLogic.angularDiffDeg(sample.yaw, base.yaw) > 2.5f
			val dx = sample.x - base.x
			val dz = sample.z - base.z
			val posMoved = dx * dx + dz * dz > 0.04
			if (headMoved || bodyTurned || posMoved) {
				armCast(serverTick, wave = 1, minDelayMs = minDelayMs, maxDelayMs = maxDelayMs, wave1ExtraMs = wave1ExtraMs)
				return
			}
		}
	}

	fun syncTerracottaTimer(
		serverTick: Long,
		earliestExpireTick: Long?,
		minDelayMs: Long,
		maxDelayMs: Long,
		maxWaves: Int = 3,
	) {
		if (completedWaves >= maxWaves) {
			waveState = AutoGyroWave.DONE
			return
		}
		if (waveState != AutoGyroWave.WAITING_WAVE_2 && waveState != AutoGyroWave.WAITING_WAVE_3) return
		if (earliestExpireTick != null && (nextWaveExpireTick < 0L || earliestExpireTick < nextWaveExpireTick)) {
			nextWaveExpireTick = earliestExpireTick
		}
		if (nextWaveExpireTick >= 0L && serverTick >= nextWaveExpireTick) {
			nextWaveExpireTick = -1L
			armCast(serverTick, wave = completedWaves + 1, minDelayMs = minDelayMs, maxDelayMs = maxDelayMs, wave1ExtraMs = 0L)
		}
	}

	fun syncTerracottaPots(
		serverTick: Long,
		pots: List<TerracottaPotRecord>,
		radius: Double,
		preCastMinMs: Long,
		preCastMaxMs: Long,
		maxWaves: Int = 3,
	) {
		if (completedWaves >= maxWaves) {
			waveState = AutoGyroWave.DONE
			return
		}
		if (waveState != AutoGyroWave.WAITING_WAVE_2 && waveState != AutoGyroWave.WAITING_WAVE_3) return
		if (lastCastTick < 0L) return
		val nextWave = completedWaves + 1
		if (waveLeadTicks < 0L) {
			waveLeadTicks = AutoGyroLogic.samplePreCastLeadTicks(preCastMinMs, preCastMaxMs, nextWave, random)
			plannedSwapPreTicks = AutoGyroLogic.sampleSwapPreClickTicks(random)
		}
		if (lockedClusterExpireTick < 0L) {
			val cluster = AutoGyroClusterSelector.selectWaveCluster(
				pots = pots,
				castX = lastCastX,
				castZ = lastCastZ,
				castTick = lastCastTick,
				currentTick = serverTick,
				radius = radius,
			)
			if (cluster != null) {
				nextWaveExpireTick = cluster.expireTick
				if (cluster.size >= 3 && serverTick >= lastCastTick + AutoGyroLogic.POST_CAST_WINDOW_TICKS) {
					lockedClusterExpireTick = cluster.expireTick
				}
			}
		} else {
			nextWaveExpireTick = lockedClusterExpireTick
		}
		if (nextWaveExpireTick < 0L) return
		val targetCastTick = (nextWaveExpireTick - waveLeadTicks).coerceAtLeast(serverTick)
		val swapStartTick = (targetCastTick - plannedSwapPreTicks).coerceAtLeast(serverTick)
		if (serverTick >= swapStartTick) {
			scheduledCastTick = targetCastTick
			scheduledSwapTick = swapStartTick
			waveState = AutoGyroWave.ARMED_CAST
		}
	}

	fun onGyroCast(
		serverTick: Long,
		castX: Double = lastCastX,
		castZ: Double = lastCastZ,
		maxWaves: Int = 3,
	) {
		if (lastCastTick >= 0L && serverTick - lastCastTick < AutoGyroLogic.CAST_DEDUPE_TICKS) return
		lastCastTick = serverTick
		lastCastX = castX
		lastCastZ = castZ
		nextWaveExpireTick = -1L
		lockedClusterExpireTick = -1L
		waveLeadTicks = -1L
		plannedSwapPreTicks = 0L
		scheduledCastTick = -1L
		scheduledSwapTick = -1L
		cancelSwap()
		completedWaves = (completedWaves + 1).coerceAtMost(maxWaves.coerceIn(1, 3))
		waveState = nextWaitingWave(maxWaves)
	}

	fun tickExecution(
		serverTick: Long,
		selectedSlot: Int,
		gyroSlot: Int,
		autoSwap: Boolean,
	): AutoGyroAction? {
		if (swapPhase == SwapPhase.SWAPPING_TO_GYRO) {
			if (selectedSlot != targetGyroSlot) {
				cancelSwap()
				manualCancelUntilTick = serverTick + 30L
				if (waveState == AutoGyroWave.ARMED_CAST) waveState = nextWaitingWave()
				return null
			}
			if (serverTick < swapActionAtTick) return null
			cancelSwap()
			return AutoGyroAction.CastLeftClick
		}

		if (waveState != AutoGyroWave.ARMED_CAST || scheduledCastTick < 0L) return null
		if (gyroSlot !in 0..8) {
			waveState = nextWaitingWave()
			scheduledCastTick = -1L
			scheduledSwapTick = -1L
			return null
		}
		if (selectedSlot == gyroSlot) {
			if (serverTick < scheduledCastTick) return null
			scheduledCastTick = -1L
			scheduledSwapTick = -1L
			return AutoGyroAction.CastLeftClick
		}
		val triggerSwapAt = if (scheduledSwapTick >= 0L) scheduledSwapTick else scheduledCastTick
		if (serverTick < triggerSwapAt) return null
		if (!autoSwap) {
			waveState = nextWaitingWave()
			scheduledCastTick = -1L
			scheduledSwapTick = -1L
			return null
		}
		val preTicks = if (plannedSwapPreTicks > 0L) plannedSwapPreTicks else AutoGyroLogic.sampleSwapPreClickTicks(random)
		targetGyroSlot = gyroSlot
		swapPhase = SwapPhase.SWAPPING_TO_GYRO
		swapActionAtTick = maxOf(scheduledCastTick, serverTick + preTicks)
		scheduledCastTick = -1L
		scheduledSwapTick = -1L
		return AutoGyroAction.SelectSlot(gyroSlot)
	}

	private fun armCast(
		serverTick: Long,
		wave: Int,
		minDelayMs: Long,
		maxDelayMs: Long,
		wave1ExtraMs: Long,
	) {
		if (waveState == AutoGyroWave.ARMED_CAST || waveState == AutoGyroWave.DONE) return
		val delayTicks = AutoGyroLogic.sampleGaussianDelayTicks(minDelayMs, maxDelayMs, wave, wave1ExtraMs, random)
		scheduledCastTick = serverTick + delayTicks
		scheduledSwapTick = scheduledCastTick
		waveState = AutoGyroWave.ARMED_CAST
	}

	private fun nextWaitingWave(maxWaves: Int = 3): AutoGyroWave {
		if (completedWaves >= maxWaves) return AutoGyroWave.DONE
		return when (completedWaves) {
			0 -> AutoGyroWave.WAITING_WAVE_1
			1 -> AutoGyroWave.WAITING_WAVE_2
			2 -> AutoGyroWave.WAITING_WAVE_3
			else -> AutoGyroWave.DONE
		}
	}
}
