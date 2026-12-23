package com.hydraaddons.slayer.voidgloom

import net.minecraft.core.BlockPos
import net.minecraft.world.InteractionResult
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.Random
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.truncate

object BeaconAimMath {
	fun gcdScale(sensitivity: Double): Double {
		val f = sensitivity * 0.6000000238418579 + 0.20000000298023224
		return f * f * f * 8.0
	}

	fun wrapDegrees(angle: Double): Double {
		var wrapped = angle % 360.0
		if (wrapped <= -180.0) wrapped += 360.0
		if (wrapped > 180.0) wrapped -= 360.0
		return wrapped
	}

	fun anglesTo(eye: Vec3, target: Vec3): Pair<Double, Double> {
		val dx = target.x - eye.x
		val dy = target.y - eye.y
		val dz = target.z - eye.z
		val horizontal = sqrt(dx * dx + dz * dz)
		val yaw = Math.toDegrees(atan2(-dx, dz))
		val pitch = Math.toDegrees(-atan2(dy, horizontal))
		return yaw to pitch
	}
}

class BeaconAimAssist {
	private var remX = 0.0
	private var remY = 0.0
	private var lastTarget: BlockPos? = null

	fun reset() {
		remX = 0.0
		remY = 0.0
		lastTarget = null
	}

	fun assist(
		eye: Vec3,
		look: Vec3,
		targetPos: BlockPos,
		currentYaw: Double,
		currentPitch: Double,
		rawDx: Double,
		rawDy: Double,
		sensitivity: Double,
		speedPercent: Double,
		dtSeconds: Double,
	): Pair<Double, Double> {
		if (targetPos != lastTarget) {
			remX = 0.0
			remY = 0.0
			lastTarget = targetPos.immutable()
		}
		if (rawDx == 0.0 && rawDy == 0.0) {
			return rawDx to rawDy
		}
		if (BeaconAssistLogic.isAimedAtBeacon(eye, look, targetPos, inset = DEADZONE_INSET)) {
			remX = 0.0
			remY = 0.0
			return rawDx to rawDy
		}
		val (targetYaw, targetPitch) = BeaconAimMath.anglesTo(eye, Vec3.atCenterOf(targetPos))
		val yawErr = BeaconAimMath.wrapDegrees(targetYaw - currentYaw)
		val pitchErr = targetPitch - currentPitch
		if (abs(yawErr) > MAX_YAW_FOV || abs(pitchErr) > MAX_PITCH_FOV) {
			remX = 0.0
			remY = 0.0
			return rawDx to rawDy
		}
		val scale = BeaconAimMath.gcdScale(sensitivity)
		val dt = dtSeconds.coerceIn(0.0, MAX_DT)
		if (scale <= 0.0 || !scale.isFinite() || dt <= 0.0) return rawDx to rawDy

		val rawYawDeg = rawDx * TURN_TO_DEG
		val rawPitchDeg = rawDy * TURN_TO_DEG
		val yawToward = rawYawDeg * yawErr > 0.0
		val pitchToward = rawPitchDeg * pitchErr > 0.0
		val dot = rawYawDeg * yawErr + rawPitchDeg * pitchErr
		if (dot <= 0.0 || (!yawToward && !pitchToward)) {
			remX = 0.0
			remY = 0.0
			return rawDx to rawDy
		}

		val t = (speedPercent / 100.0).coerceIn(0.0, 1.0)
		val maxStepDeg = (MIN_DEG_PER_SEC + (MAX_DEG_PER_SEC - MIN_DEG_PER_SEC) * t) * dt
		val yawWeight = when {
			yawToward -> 1.0
			rawDx == 0.0 && pitchToward -> SECONDARY_AXIS_WEIGHT
			else -> 0.0
		}
		val pitchWeight = when {
			pitchToward -> 1.0
			rawDy == 0.0 && yawToward -> SECONDARY_AXIS_WEIGHT
			else -> 0.0
		}

		val (assistX, nextRemX) = stepAxis(yawErr, rawYawDeg, scale, maxStepDeg * yawWeight, remX)
		val (assistY, nextRemY) = stepAxis(pitchErr, rawPitchDeg, scale, maxStepDeg * pitchWeight, remY)
		remX = nextRemX
		remY = nextRemY
		return (rawDx + assistX) to (rawDy + assistY)
	}

	private fun stepAxis(
		errorDeg: Double,
		rawDeg: Double,
		scale: Double,
		budgetDeg: Double,
		remainder: Double,
	): Pair<Double, Double> {
		if (budgetDeg <= 0.0 || errorDeg == 0.0) return 0.0 to 0.0
		val remainingDeg = abs(errorDeg) - abs(rawDeg)
		if (remainingDeg <= 0.0) return 0.0 to 0.0
		val ease = (remainingDeg / EASE_ANGLE).coerceIn(MIN_EASE, 1.0)
		val desiredDeg = minOf(remainingDeg, budgetDeg * ease)
		val degPerUnit = scale * TURN_TO_DEG
		val signedUnits = (if (errorDeg > 0.0) desiredDeg else -desiredDeg) / degPerUnit
		var acc = if (remainder * signedUnits < 0.0) 0.0 else remainder
		acc += signedUnits
		val maxUnits = floor(remainingDeg / degPerUnit)
		val whole = truncate(acc).coerceIn(-maxUnits, maxUnits)
		val nextRem = (acc - whole).coerceIn(-0.999999, 0.999999)
		return (whole * scale) to nextRem
	}

	companion object {
		private const val TURN_TO_DEG = 0.15
		private const val MAX_YAW_FOV = 90.0
		private const val MAX_PITCH_FOV = 60.0
		private const val MIN_DEG_PER_SEC = 40.0
		private const val MAX_DEG_PER_SEC = 300.0
		private const val EASE_ANGLE = 12.0
		private const val MIN_EASE = 0.2
		private const val SECONDARY_AXIS_WEIGHT = 0.5
		private const val DEADZONE_INSET = 0.15
		private const val MAX_DT = 0.05
	}
}

object BeaconAssistLogic {
	const val AOTV_ID = "ASPECT_OF_THE_VOID"
	const val MAX_CAST_DISTANCE = 57.0

	fun finishesUse(result: InteractionResult, onBlock: Boolean): Boolean =
		result.consumesAction() || (!onBlock && result == InteractionResult.PASS)

	fun isAotvId(id: String?): Boolean = id != null && id.equals(AOTV_ID, ignoreCase = true)

	fun isAimedAtBeacon(
		eye: Vec3,
		look: Vec3,
		pos: BlockPos,
		maxDistance: Double = MAX_CAST_DISTANCE,
		inset: Double = 0.0,
	): Boolean {
		val norm = look.normalize()
		if (!norm.isFinite) return false
		val end = eye.add(norm.scale(maxDistance))
		val box = if (inset > 0.0) AABB(pos).deflate(inset) else AABB(pos)
		return box.contains(eye) || box.clip(eye, end).isPresent
	}
}

class BeaconCastPlan(private val random: Random = Random()) {
	private var lastBeacon: BlockPos? = null
	private var castedBeacon: BlockPos? = null
	private var dueTick: Int? = null
	private var attempts = 0
	private var nextCastAtMs = Long.MIN_VALUE

	private companion object {
		const val MAX_ATTEMPTS = 2
		const val COOLDOWN_MS = 1000L
	}

	fun clear() {
		reset()
		nextCastAtMs = Long.MIN_VALUE
	}

	fun reset() {
		lastBeacon = null
		attempts = 0
		castedBeacon = null
		dueTick = null
	}

	fun cancelPending() {
		dueTick = null
	}

	fun confirmCast(beacon: BlockPos?) {
		val pos = beacon?.immutable() ?: return
		lastBeacon = pos
		castedBeacon = pos
		dueTick = null
	}

	fun step(
		tick: Int,
		beacon: BlockPos?,
		canCast: Boolean,
		aimed: Boolean,
		delayRange: IntRange,
		nowMs: Long = tick * 50L,
	): Boolean {
		if (beacon != lastBeacon) {
			reset()
			lastBeacon = beacon?.immutable()
		}
		val current = beacon ?: return false
		if (!canCast || !aimed || current == castedBeacon || attempts >= MAX_ATTEMPTS) {
			dueTick = null
			return false
		}
		val targetTick = dueTick ?: (tick + sampleDelay(delayRange)).also { dueTick = it }
		if (tick < targetTick || nowMs < nextCastAtMs) return false
		attempts++
		nextCastAtMs = nowMs + COOLDOWN_MS
		dueTick = null
		return true
	}

	private fun sampleDelay(range: IntRange): Int {
		if (range.first >= range.last) return range.first.coerceAtLeast(0)
		var sample: Double
		do {
			sample = 0.5 + random.nextGaussian() / 6.0
		} while (sample !in 0.0..1.0)
		return (range.first + sample * (range.last - range.first)).roundToInt().coerceIn(range.first, range.last)
	}
}
