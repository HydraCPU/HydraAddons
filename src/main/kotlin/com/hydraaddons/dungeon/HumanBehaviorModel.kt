package com.hydraaddons.dungeon

import java.io.DataInputStream
import java.io.IOException
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.sqrt

class ScaledRotationMdnModel private constructor(
	val scaleDx: Double,
	val scaleDy: Double,
	val scaleLen: Double,
	val pitchCenter: Double,
	val pitchScale: Double,
	val logRef: Double,
	val clampDx: Double,
	val clampDy: Double,
	val minCurPitch: Double,
	val maxCurPitch: Double,
	val minDurSec: Double,
	val maxSpeedDegPerSec: Double,
	private val weights: FloatArray,
) {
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
		val inDx = dx.coerceIn(-clampDx, clampDx)
		val inDy = dy.coerceIn(-clampDy, clampDy)
		val length = hypot(inDx, inDy)
		val inPitch = pitch.coerceIn(minCurPitch, maxCurPitch)
		work[0] = (inDx / scaleDx).toFloat()
		work[1] = (inDy / scaleDy).toFloat()
		work[2] = (length / scaleLen).toFloat()
		work[3] = ((inPitch - pitchCenter) / pitchScale).toFloat()
		work[4] = ln(max(0.5, length) / logRef).toFloat()
		var next = layer(0, 5, 32, work, result, true)
		next = layer(next, 32, 32, result, work, true)
		layer(next, 32, 51, work, result, false)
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
		private const val MAGIC = 0x48524d32
		private const val MDN_PARAMS = 2931
		private const val DIM = 8
		private const val TOTAL_WEIGHTS = MDN_PARAMS + 2 * DIM + 6 * 30
		private const val RESOURCE_PREFIX = "/assets/hydraaddons/dungeon/"

		val PORTAL: ScaledRotationMdnModel? = load("portal-mdn-v1.bin")
		val GYRO_AIM: ScaledRotationMdnModel? = load("gyro-aim-mdn-v1.bin")

		private fun load(resource: String): ScaledRotationMdnModel? {
			val stream = ScaledRotationMdnModel::class.java.getResourceAsStream(RESOURCE_PREFIX + resource) ?: return null
			return try {
				DataInputStream(stream).use { input ->
					if (input.readInt() != MAGIC) return null
					val cfg = DoubleArray(12)
					for (i in cfg.indices) {
						val v = input.readFloat().toDouble()
						if (!v.isFinite()) return null
						cfg[i] = v
					}
					if (cfg[0] <= 0.0 || cfg[1] <= 0.0 || cfg[2] <= 0.0 || cfg[4] <= 0.0 || cfg[5] <= 0.0) return null
					if (cfg[10] <= 0.0 || cfg[11] <= 0.0) return null
					val weights = FloatArray(TOTAL_WEIGHTS)
					for (i in weights.indices) {
						val v = input.readFloat()
						if (!v.isFinite()) return null
						weights[i] = v
					}
					if (input.read() != -1) return null
					ScaledRotationMdnModel(
						scaleDx = cfg[0],
						scaleDy = cfg[1],
						scaleLen = cfg[2],
						pitchCenter = cfg[3],
						pitchScale = cfg[4],
						logRef = cfg[5],
						clampDx = cfg[6],
						clampDy = cfg[7],
						minCurPitch = cfg[8],
						maxCurPitch = cfg[9],
						minDurSec = cfg[10],
						maxSpeedDegPerSec = cfg[11],
						weights = weights,
					)
				}
			} catch (_: IOException) {
				null
			}
		}
	}
}

data class BossApproachSample(
	val stopAlong: Double,
	val stopLeft: Double,
	val walkYawResidualDeg: Double,
	val walkPitchDeg: Double,
	val flickStartDist: Double,
)

class HumanBehaviorModel private constructor(
	private val gmmWeights: DoubleArray,
	private val gmmMeans: Array<DoubleArray>,
	private val gmmChols: Array<DoubleArray>,
	private val clampMin: DoubleArray,
	private val clampMax: DoubleArray,
	val portalCwProbability: Double,
	private val score300RxTable: DoubleArray,
	private val bloodClearTurnRxTable: DoubleArray,
	private val portalEndPitchTable: DoubleArray,
	private val bossFreshDelayTable: DoubleArray,
) {
	fun sampleBossApproach(rng: Random): BossApproachSample =
		sampleBossApproachInternal(rng::nextDouble) { rng.nextGaussian() }

	fun sampleBossApproach(rng: kotlin.random.Random): BossApproachSample =
		sampleBossApproachInternal(rng::nextDouble) { kotlinGaussian(rng) }

	fun sampleScore300ReactionMs(rng: Random): Long =
		sampleQuantile(score300RxTable, rng.nextDouble()).toLong().coerceIn(150L, 700L)

	fun sampleBloodClearTurnReactionMs(rng: Random): Long =
		sampleQuantile(bloodClearTurnRxTable, rng.nextDouble()).toLong().coerceIn(40L, 650L)

	fun samplePortalEndPitchDeg(rng: Random): Double =
		sampleQuantile(portalEndPitchTable, rng.nextDouble()).coerceIn(0.4, 12.0)

	fun sampleBossFreshStartDelayMs(rng: Random): Long =
		sampleQuantile(bossFreshDelayTable, rng.nextDouble()).toLong().coerceIn(40L, 550L)

	fun sampleBossFreshStartDelayMs(rng: kotlin.random.Random): Long =
		sampleQuantile(bossFreshDelayTable, rng.nextDouble()).toLong().coerceIn(40L, 550L)

	private fun sampleBossApproachInternal(
		nextUniform: () -> Double,
		nextGaussian: () -> Double,
	): BossApproachSample {
		val u = nextUniform()
		var comp = gmmWeights.lastIndex
		var acc = 0.0
		for (i in gmmWeights.indices) {
			acc += gmmWeights[i]
			if (u <= acc) {
				comp = i
				break
			}
		}
		val z = DoubleArray(GMM_DIM) { nextGaussian().coerceIn(-2.2, 2.2) }
		val mean = gmmMeans[comp]
		val chol = gmmChols[comp]
		val out = DoubleArray(GMM_DIM)
		for (r in 0 until GMM_DIM) {
			var sum = mean[r]
			val rowOff = r * GMM_DIM
			for (c in 0..r) {
				sum += chol[rowOff + c] * z[c]
			}
			out[r] = sum.coerceIn(clampMin[r], clampMax[r])
		}
		return BossApproachSample(
			stopAlong = out[0],
			stopLeft = out[1],
			walkYawResidualDeg = out[2],
			walkPitchDeg = out[3],
			flickStartDist = out[4],
		)
	}

	private fun sampleQuantile(table: DoubleArray, uRaw: Double): Double {
		val u = uRaw.coerceIn(0.0, 1.0)
		val pos = u * (table.size - 1)
		val lo = pos.toInt().coerceIn(0, table.size - 1)
		val hi = (lo + 1).coerceAtMost(table.size - 1)
		val frac = pos - lo
		return table[lo] + (table[hi] - table[lo]) * frac
	}

	private fun kotlinGaussian(rng: kotlin.random.Random): Double {
		val u1 = rng.nextDouble().coerceIn(1e-9, 1.0 - 1e-9)
		val u2 = rng.nextDouble()
		return sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
	}

	companion object {
		private const val MAGIC = 0x48424831
		private const val VERSION = 1
		private const val GMM_DIM = 5
		private const val RESOURCE_PREFIX = "/assets/hydraaddons/dungeon/"

		val INSTANCE: HumanBehaviorModel? = load("human-behavior-v1.bin")

		private fun load(resource: String): HumanBehaviorModel? {
			val stream = HumanBehaviorModel::class.java.getResourceAsStream(RESOURCE_PREFIX + resource) ?: return null
			return try {
				DataInputStream(stream).use { input ->
					if (input.readInt() != MAGIC) return null
					if (input.readInt() != VERSION) return null
					val k = input.readInt()
					val d = input.readInt()
					if (k !in 1..16 || d != GMM_DIM) return null
					val weights = DoubleArray(k)
					val means = Array(k) { DoubleArray(d) }
					val chols = Array(k) { DoubleArray(d * d) }
					var weightSum = 0.0
					for (c in 0 until k) {
						val w = input.readFloat().toDouble()
						if (!w.isFinite() || w < 0.0) return null
						weights[c] = w
						weightSum += w
						for (j in 0 until d) {
							val m = input.readFloat().toDouble()
							if (!m.isFinite()) return null
							means[c][j] = m
						}
						for (j in 0 until d * d) {
							val l = input.readFloat().toDouble()
							if (!l.isFinite()) return null
							chols[c][j] = l
						}
					}
					if (weightSum <= 0.0) return null
					for (c in 0 until k) weights[c] /= weightSum
					val clampMin = DoubleArray(d)
					val clampMax = DoubleArray(d)
					for (j in 0 until d) {
						val v = input.readFloat().toDouble()
						if (!v.isFinite()) return null
						clampMin[j] = v
					}
					for (j in 0 until d) {
						val v = input.readFloat().toDouble()
						if (!v.isFinite() || v < clampMin[j]) return null
						clampMax[j] = v
					}
					val portalCwProb = input.readFloat().toDouble()
					if (!portalCwProb.isFinite()) return null
					val tableCount = input.readInt()
					if (tableCount < 4) return null
					val tables = Array(tableCount) {
						val len = input.readInt()
						if (len < 2 || len > 512) return null
						val arr = DoubleArray(len)
						for (i in 0 until len) {
							val v = input.readFloat().toDouble()
							if (!v.isFinite()) return null
							arr[i] = v
						}
						arr
					}
					if (input.read() != -1) return null
					HumanBehaviorModel(
						gmmWeights = weights,
						gmmMeans = means,
						gmmChols = chols,
						clampMin = clampMin,
						clampMax = clampMax,
						portalCwProbability = portalCwProb.coerceIn(0.0, 1.0),
						score300RxTable = tables[0],
						bloodClearTurnRxTable = tables[1],
						portalEndPitchTable = tables[2],
						bossFreshDelayTable = tables[3],
					)
				}
			} catch (_: IOException) {
				null
			}
		}
	}
}
