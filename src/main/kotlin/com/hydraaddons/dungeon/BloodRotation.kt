package com.hydraaddons.dungeon

import java.io.DataInputStream
import java.io.IOException
import java.util.Random
import java.util.UUID
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.ulp

object MouseQuantizerLogic {
	fun isScopedSensitivity(firstPerson: Boolean, scoping: Boolean): Boolean =
		firstPerson && scoping

	fun turnUnitsPerCount(sensitivity: Double, scoped: Boolean): Double {
		val factor = sensitivity * 0.6f + 0.2f
		val scale = factor * factor * factor
		return if (scoped) scale else scale * 8.0
	}

	fun degreesPerCount(turnUnitsPerCount: Double): Double =
		(turnUnitsPerCount.toFloat() * 0.15f).toDouble()

	fun nearestCounts(error: Double, currentAngle: Float, degPerCount: Double): Long {
		if (!error.isFinite() || !degPerCount.isFinite() || degPerCount <= 0.0) return 0L
		val deadband = degPerCount * 0.5 + currentAngle.ulp * 0.5
		if (abs(error) <= deadband) return 0L
		return Math.rint(error / degPerCount).toLong()
	}
}

class BloodRotationModel private constructor(private val mixture: Boolean) {
	private val weights = FloatArray(if (mixture) MDN_PARAMS + 2 * DIM + 6 * 30 else 2271)

	private fun layer(start: Int, inputs: Int, outputs: Int, x: FloatArray, y: FloatArray, activate: Boolean): Int {
		var wIdx = start
		val bias = start + inputs * outputs
		for (j in 0 until outputs) {
			var sum = weights[bias + j]
			for (i in 0 until inputs) {
				sum += x[i] * weights[wIdx++]
			}
			y[j] = if (activate) (sum / (1.0 + exp(-sum.toDouble()))).toFloat() else sum
		}
		return bias + outputs
	}

	fun predict(dx: Double, dy: Double, pitch: Double, work: FloatArray, result: FloatArray) {
		val length = hypot(dx, dy)
		work[0] = (dx / 30.0).toFloat()
		work[1] = (dy / 20.0).toFloat()
		work[2] = (length / 30.0).toFloat()
		work[3] = ((pitch + 32.0) / 20.0).toFloat()
		work[4] = ln(max(0.5, length) / 15.0).toFloat()
		var next = layer(0, 5, 32, work, result, true)
		next = layer(next, 32, 32, result, work, true)
		layer(next, 32, if (mixture) 51 else 31, work, result, false)
	}

	fun sample(output: FloatArray, z: FloatArray, rng: Random, amplitude: Double) {
		val m = max(output[0].toDouble(), max(output[17].toDouble(), output[34].toDouble()))
		val a = exp(output[0] - m)
		val b = exp(output[17] - m)
		val draw = rng.nextDouble() * (a + b + exp(output[34] - m))
		val component = when {
			draw < a -> 0
			draw < a + b -> 17
			else -> 34
		}
		val drawClamp = if (amplitude < 12.0) 1.65 else 2.1
		for (i in 0 until DIM) {
			val raw = output[component + 1 + DIM + i].toDouble()
			val sigma = max(raw, 0.0) + ln1p(exp(-abs(raw))) + 0.08
			val drawZ = rng.nextGaussian().coerceIn(-drawClamp, drawClamp)
			val normal = output[component + 1 + i] + sigma * drawZ
			z[i] = (weights[MDN_PARAMS + i] + weights[MDN_PARAMS + DIM + i] * normal).toFloat()
		}
		val base = MDN_PARAMS + 2 * DIM
		for (i in 0 until 30) {
			var value = weights[base + i]
			for (k in 1..5) value += z[k] * weights[base + 30 * k + i]
			output[1 + i] = value
		}
	}

	companion object {
		const val KNOTS = 16
		private const val MDN_PARAMS = 2931
		private const val DIM = 8
		private const val RESOURCE_PREFIX = "/assets/hydraaddons/dungeon/"

		val MLP: BloodRotationModel? = load(false)
		val MDN: BloodRotationModel? = load(true)

		private fun load(mixture: Boolean): BloodRotationModel? {
			val resource = if (mixture) "rotation-mdn-v1.bin" else "rotation-v1.bin"
			val stream = BloodRotationModel::class.java.getResourceAsStream(RESOURCE_PREFIX + resource) ?: return null
			return try {
				DataInputStream(stream).use { input ->
					val expectedMagic = if (mixture) 0x43474431 else 0x43474d31
					if (input.readInt() != expectedMagic) return null
					val model = BloodRotationModel(mixture)
					for (i in model.weights.indices) {
						val value = input.readFloat()
						if (!value.isFinite()) return null
						model.weights[i] = value
					}
					if (input.read() == -1) model else null
				}
			} catch (_: IOException) {
				null
			}
		}
	}
}

class BloodRotation(private val random: Random = Random()) {
	private val work = FloatArray(32)
	private val curve = FloatArray(51)
	private val times = DoubleArray(BloodRotationModel.KNOTS + 1)
	private var profile: BloodRotationModel? = null
	private var endYaw = 0.0
	private var endPitch = 0.0
	private var speedLimit = 150.0
	private var acrossScale = 1.0

	private var owner: UUID? = null
	private var finishedId: UUID? = null
	private var startYaw = 0.0
	private var startPitch = 0.0
	private var dx = 0.0
	private var dy = 0.0
	private var duration = 0.0
	private var expectedYaw = Double.NaN
	private var expectedPitch = Double.NaN
	private var started = 0L
	private var lastFrame = 0L

	var stepYaw: Double = 0.0
		private set
	var stepPitch: Double = 0.0
		private set

	fun clear() {
		owner = null
		finishedId = null
		expectedYaw = Double.NaN
		expectedPitch = Double.NaN
	}

	fun following(id: UUID?): Boolean = owner != null && owner == id

	fun finished(id: UUID?): Boolean = finishedId != null && finishedId == id

	fun advance(
		id: UUID?,
		yaw: Double,
		pitch: Double,
		wantYaw: Double,
		wantPitch: Double,
		now: Long,
		mode: Int,
		radius: Double,
		maxDurationSeconds: Double = 1.35,
	): Boolean {
		val model = if (mode == BloodCampModule.ROTATION_MDN) BloodRotationModel.MDN else BloodRotationModel.MLP
		val yawError = wrapDegrees(wantYaw - yaw)
		val pitchError = wantPitch - pitch
		if (id == null || model == null || !yawError.isFinite() || !pitchError.isFinite() || abs(wantPitch) > 85.0) {
			clear()
			return false
		}
		var driftX = wrapDegrees(wantYaw - startYaw - dx)
		var driftY = wantPitch - startPitch - dy
		val externalShift = expectedYaw.isFinite() &&
			hypot(wrapDegrees(yaw - expectedYaw), pitch - expectedPitch) > 2.5
		if (model !== profile || id != owner || now - lastFrame > 100_000_000L ||
			hypot(driftX, driftY) > 5.0 || externalShift) {
			clear()
			val length = hypot(yawError, pitchError)
			if (length < 1.5 || length > 65.0 || pitch < -75.0 || pitch > 25.0) return false
			val inYaw = yawError.coerceIn(-55.0, 55.0)
			val inPitch = pitchError.coerceIn(-40.0, 40.0)
			val inCurPitch = pitch.coerceIn(-65.0, 0.0)
			model.predict(inYaw, inPitch, inCurPitch, work, curve)
			endYaw = 0.0
			endPitch = 0.0
			val minDur = max(0.18, length / 95.0)
			val maxDur = max(minDur, (if (maxDurationSeconds.isFinite()) maxDurationSeconds else 1.35).coerceIn(0.12, 1.35))
			if (mode == BloodCampModule.ROTATION_MDN) {
				model.sample(curve, work, random, length)
				duration = work[0].toDouble().coerceIn(minDur, maxDur)
				if (radius > 0.0) {
					val errScale = min(1.0, radius / max(1e-8, hypot(work[6].toDouble(), work[7].toDouble())))
					endYaw = (work[6] * yawError - work[7] * pitchError) * errScale / length
					endPitch = (work[6] * pitchError + work[7] * yawError) * errScale / length
				}
			} else {
				duration = (0.55 + 0.2 * curve[0]).coerceIn(minDur, maxDur)
			}
			if (!(duration + endYaw + endPitch).isFinite()) return false
			for (i in 0 until 31) if (!curve[i].isFinite()) return false
			stabilizeSmallRotation(length)
			profile = model
			startYaw = yaw
			startPitch = pitch
			dx = yawError
			dy = pitchError
			schedule(length)
			driftX = 0.0
			driftY = 0.0
			started = now
			lastFrame = now
			owner = id
		}
		val dt = max(0L, now - lastFrame) * 1e-9
		lastFrame = now
		val elapsed = ((now - started) * 1e-9).coerceIn(0.0, duration)
		var i = 0
		while (i < BloodRotationModel.KNOTS - 1 && elapsed > times[i + 1]) i++
		val segSpan = max(1e-6, times[i + 1] - times[i])
		val f = ((elapsed - times[i]) / segSpan).coerceIn(0.0, 1.0)
		val t = (i + f) / BloodRotationModel.KNOTS
		val along = lerp(f, knot(i, 0), knot(i + 1, 0))
		val across = lerp(f, knot(i, 1), knot(i + 1, 1)) * acrossScale
		val sampleYaw = startYaw + dx * along - dy * across + t * (driftX + endYaw)
		val samplePitch = (startPitch + dy * along + dx * across + t * (driftY + endPitch)).coerceIn(-90.0, 90.0)

		val rounded = expectedYaw.isFinite() &&
			hypot(wrapDegrees(yaw - expectedYaw), pitch - expectedPitch) <= 0.45
		val baseYaw = if (rounded) expectedYaw else yaw
		val basePitch = if (rounded) expectedPitch else pitch
		val x = wrapDegrees(sampleYaw - baseYaw)
		val y = samplePitch - basePitch
		val distance = hypot(x, y)
		val budget = min(7.0, dt * speedLimit)
		val scale = if (distance > budget && distance > 1e-9) budget / distance else 1.0
		stepYaw = wrapDegrees(baseYaw + x * scale - yaw)
		stepPitch = basePitch + y * scale - pitch
		if (elapsed >= duration && scale == 1.0) {
			finishedId = owner
			owner = null
			expectedYaw = Double.NaN
			expectedPitch = Double.NaN
		}
		if (owner != null) {
			expectedYaw = wrapDegrees(yaw + stepYaw)
			expectedPitch = (pitch + stepPitch).coerceIn(-90.0, 90.0)
		}
		return true
	}

	private fun stabilizeSmallRotation(length: Double) {
		val maxAcrossNorm = min(0.24, 0.10 + 0.011 * length)
		var prevAlong = 0.0
		for (k in 1 until BloodRotationModel.KNOTS) {
			val alongIdx = 2 * k - 1
			val acrossIdx = 2 * k
			val t = k.toDouble() / BloodRotationModel.KNOTS
			val envelope = sin(t * Math.PI)
			val minAlong = if (k <= 5) -0.015 else prevAlong - 0.02
			val along = curve[alongIdx].toDouble().coerceIn(minAlong, 1.08)
			val cap = maxAcrossNorm * (0.35 + 0.65 * envelope)
			val across = curve[acrossIdx].toDouble().coerceIn(-cap, cap)
			curve[alongIdx] = along.toFloat()
			curve[acrossIdx] = across.toFloat()
			prevAlong = max(prevAlong, along)
		}
	}

	private fun schedule(length: Double) {
		speedLimit = min(205.0, 85.0 + 3.0 * length)
		acrossScale = if (length < 10.0) (0.55 + 0.045 * length).coerceAtMost(1.0) else 1.0
		val interval = duration / BloodRotationModel.KNOTS
		var excess = 0.0
		var spare = 0.0
		times[0] = 0.0
		for (i in 1..BloodRotationModel.KNOTS) {
			val along = knot(i, 0) - knot(i - 1, 0)
			val across = (knot(i, 1) - knot(i - 1, 1)) * acrossScale
			val x = dx * along - dy * across + endYaw / BloodRotationModel.KNOTS
			val y = dy * along + dx * across + endPitch / BloodRotationModel.KNOTS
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

	companion object {
		fun wrapDegrees(angle: Double): Double {
			var a = angle % 360.0
			if (a >= 180.0) a -= 360.0
			if (a < -180.0) a += 360.0
			return a
		}

		private fun lerp(t: Double, a: Double, b: Double): Double = a + (b - a) * t
	}
}
