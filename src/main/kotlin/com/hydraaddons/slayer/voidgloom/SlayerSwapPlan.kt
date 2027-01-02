package com.hydraaddons.slayer.voidgloom

import java.util.UUID

enum class SlayerSwapWeapon(val itemId: String) {
	TERMINATOR("TERMINATOR"),
	ATOMSPLIT("ATOMSPLIT_KATANA"),
}

data class SlayerSwapTick @JvmOverloads constructor(
	val encounter: Long?,
	val observation: VoidgloomObservation?,
	val selectedSlot: Int,
	val canSelect: Boolean,
	val nowMs: Long,
	val delayMs: IntRange,
	val busy: Boolean = false,
	val missingOwner: UUID? = null,
	val predictSwap: Boolean = false,
	val predictLeadMs: IntRange = 100..220,
	val hitTelemetry: HitShieldTelemetry = HitShieldTelemetry(),
)

data class SlayerSwapRequest(val fromSlot: Int, val toSlot: Int, val weapon: SlayerSwapWeapon)

class SlayerSwapPlan {
	private data class Pending(
		val fromSlot: Int,
		val weapon: SlayerSwapWeapon,
		val startedMs: Long,
		val waitMs: Int,
		val delayRange: IntRange,
		val predicted: Boolean = false,
	)

	private val predictor = HitShieldPredictor()
	private var encounter: Long? = null
	var boss: UUID? = null
		private set
	private var phase: VoidgloomPhase? = null
	private var shieldObserved = false
	private var predictedDamageSwap = false
	private var uncertainSince: Long? = null
	private var previousSlot: Int? = null
	private var usedKatana = false
	private var pending: Pending? = null

	val waiting: Boolean get() = pending != null

	fun manuallyChanged(slot: Int): Boolean = previousSlot?.let { it != slot } == true

	fun selectedByAbility(slot: Int) {
		previousSlot = slot
	}

	fun katanaUsed() {
		usedKatana = true
	}

	fun clear() {
		usedKatana = false
		encounter = null
		trackBoss(null)
		previousSlot = null
	}

	fun cancelPending() {
		pending = null
	}

	fun update(
		tick: SlayerSwapTick,
		chooseDelay: (IntRange) -> Int,
		weaponAt: (Int) -> SlayerSwapWeapon?,
	): SlayerSwapRequest? = update(
		tick = tick,
		chooseDelay = chooseDelay,
		choosePredictLead = { HitShieldPredictor.sampleGaussianMs(it) },
		choosePredictJitter = { HitShieldPredictor.samplePredictJitterMs() },
		weaponAt = weaponAt,
	)

	fun update(
		tick: SlayerSwapTick,
		chooseDelay: (IntRange) -> Int,
		choosePredictLead: (IntRange) -> Int,
		choosePredictJitter: () -> Int,
		weaponAt: (Int) -> SlayerSwapWeapon?,
	): SlayerSwapRequest? {
		if (tick.selectedSlot !in HOTBAR) {
			clear()
			return null
		}
		val deferSelection = usedKatana
		usedKatana = false
		val slotChanged = manuallyChanged(tick.selectedSlot)
		previousSlot = tick.selectedSlot
		if (encounter != tick.encounter) {
			encounter = tick.encounter
			trackBoss(null)
		}
		val canSelect = tick.canSelect && !slotChanged
		if (!canSelect) cancelPending()
		val observation = tick.observation
		if (encounter == null || observation == null) {
			val sameBoss = boss != null && tick.missingOwner == boss
			if (canSelect && sameBoss && withinGrace(tick.nowMs)) return null
			discardShield()
			return null
		}
		if (boss != observation.uuid) trackBoss(observation.uuid)
		val nextPhase = observation.phase
		if (observation.phasesConflict || nextPhase == null) {
			if (!canSelect || !withinGrace(tick.nowMs)) discardShield()
			return null
		}
		if (uncertainSince != null && !withinGrace(tick.nowMs)) discardShield()
		uncertainSince = null
		val hadShield = shieldObserved
		shieldObserved = nextPhase == VoidgloomPhase.HITS
		if (nextPhase != phase) {
			phase = nextPhase
			cancelPending()
			if (nextPhase == VoidgloomPhase.HITS) {
				predictor.reset()
				predictedDamageSwap = false
			}
			if (canSelect) schedule(tick, hadShield, nextPhase, chooseDelay, weaponAt)
		}
		if (nextPhase == VoidgloomPhase.HITS) {
			val hits = VoidgloomNametag.hitCount(observation.statusText)
			if (hits != null) {
				predictor.observe(hits, tick.nowMs)
				if (tick.predictSwap && !predictedDamageSwap && pending == null && canSelect &&
					weaponAt(tick.selectedSlot) == SlayerSwapWeapon.TERMINATOR &&
					tick.predictLeadMs.first in SlayerAutoSwapModule.delayBounds &&
					tick.predictLeadMs.last in SlayerAutoSwapModule.delayBounds &&
					predictor.shouldSwapEarly(hits, tick.nowMs, tick.hitTelemetry, tick.predictLeadMs, choosePredictLead)) {
					predictedDamageSwap = true
					val jitter = choosePredictJitter().coerceIn(0, 100)
					pending = Pending(
						fromSlot = tick.selectedSlot,
						weapon = SlayerSwapWeapon.ATOMSPLIT,
						startedMs = tick.nowMs,
						waitMs = jitter,
						delayRange = tick.delayMs,
						predicted = true,
					)
				}
			}
		}
		return if (deferSelection) null else readyRequest(tick, weaponAt)
	}

	fun applied(request: SlayerSwapRequest) {
		val queued = pending ?: return
		if (queued.fromSlot != request.fromSlot || queued.weapon != request.weapon) return
		previousSlot = request.toSlot
		cancelPending()
	}

	private fun withinGrace(nowMs: Long): Boolean {
		val start = uncertainSince ?: nowMs.also { uncertainSince = it }
		return nowMs - start in 0..LABEL_GRACE_MS
	}

	private fun discardShield() {
		uncertainSince = null
		shieldObserved = false
		predictedDamageSwap = false
		predictor.reset()
		cancelPending()
	}

	private fun trackBoss(uuid: UUID?) {
		boss = uuid
		phase = null
		discardShield()
	}

	private fun schedule(
		tick: SlayerSwapTick,
		hadShield: Boolean,
		next: VoidgloomPhase,
		chooseDelay: (IntRange) -> Int,
		weaponAt: (Int) -> SlayerSwapWeapon?,
	) {
		val weapon = when {
			next == VoidgloomPhase.HITS -> SlayerSwapWeapon.TERMINATOR
			hadShield -> SlayerSwapWeapon.ATOMSPLIT
			else -> return
		}
		val delayRange = tick.delayMs
		if (delayRange.isEmpty() || delayRange.first !in SlayerAutoSwapModule.delayBounds ||
			delayRange.last !in SlayerAutoSwapModule.delayBounds || weaponAt(tick.selectedSlot) == weapon) return
		val delay = chooseDelay(delayRange).coerceIn(delayRange)
		pending = Pending(tick.selectedSlot, weapon, tick.nowMs, delay, delayRange)
	}

	private fun readyRequest(tick: SlayerSwapTick, weaponAt: (Int) -> SlayerSwapWeapon?): SlayerSwapRequest? {
		val queued = pending ?: return null
		val elapsed = tick.nowMs - queued.startedMs
		if (queued.fromSlot != tick.selectedSlot || (!queued.predicted && tick.delayMs != queued.delayRange) || elapsed < 0) {
			cancelPending()
			return null
		}
		if (tick.busy || elapsed < queued.waitMs) return null
		if (weaponAt(tick.selectedSlot) == queued.weapon) {
			cancelPending()
			return null
		}
		val toSlot = HOTBAR.firstOrNull { it != tick.selectedSlot && weaponAt(it) == queued.weapon } ?: return null
		return SlayerSwapRequest(queued.fromSlot, toSlot, queued.weapon)
	}

	companion object {
		private const val LABEL_GRACE_MS = 500L
		val HOTBAR = 0..8
	}
}
