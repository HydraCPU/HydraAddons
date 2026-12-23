package com.hydraaddons.slayer.voidgloom

data class AutoHealTiming(
	val toHeal: IntRange,
	val useTicks: IntRange,
	val back: IntRange,
	val cooldownMs: Long,
)

data class AutoHealSwap(val fromSlot: Int, val toSlot: Int)

object AutoHealLogic {
	fun shouldHeal(health: Float, maxHealth: Float, thresholdPercent: Double): Boolean {
		if (!health.isFinite() || !maxHealth.isFinite() || maxHealth <= 0f || health <= 0f) return false
		val percent = (health.toDouble() / maxHealth.toDouble()) * 100.0
		return percent <= thresholdPercent.coerceIn(1.0, 99.0)
	}

	fun shouldKeepHealing(health: Float, maxHealth: Float, healThreshold: Double, untilThreshold: Double): Boolean {
		if (!health.isFinite() || !maxHealth.isFinite() || maxHealth <= 0f || health <= 0f) return false
		val target = maxOf(healThreshold.coerceIn(1.0, 99.0), untilThreshold.coerceIn(1.0, 99.0))
		val percent = (health.toDouble() / maxHealth.toDouble()) * 100.0
		return percent < target
	}
}

class AutoHealPlan(
	private val tickSample: (IntRange) -> Int = { it.random() },
	private val sample: (IntRange) -> Int = SoulcryPlan::gaussian,
) {
	private enum class Stage { READY, SELECT, USE, RETURN }

	private var stage = Stage.READY
	private var previousSlot = -1
	private var healSlot = -1
	private var deadline = 0L
	private var ticks = 0
	private var castsInBurst = 0
	private var readyAt = Long.MIN_VALUE

	val active: Boolean get() = stage != Stage.READY
	val borrowedHeal: Boolean get() = previousSlot >= 0 && (stage == Stage.USE || stage == Stage.RETURN)

	fun clear() {
		cancel()
		readyAt = Long.MIN_VALUE
	}

	fun cancel() {
		stage = Stage.READY
		previousSlot = -1
		healSlot = -1
		deadline = 0L
		ticks = 0
		castsInBurst = 0
	}

	fun returnIfDue(
		now: Long,
		slot: Int,
		select: (AutoHealSwap) -> Boolean,
		force: Boolean = false,
		cooldownMs: Long? = null,
	): Boolean {
		if (stage != Stage.RETURN && !(force && stage == Stage.USE)) return false
		if (!force && now < deadline) return false
		if (force && castsInBurst > 0 && cooldownMs != null) {
			readyAt = now + cooldownMs.coerceAtLeast(0L)
		}
		if (slot == healSlot && previousSlot in SlayerSwapPlan.HOTBAR && previousSlot != healSlot) {
			val returned = select(AutoHealSwap(healSlot, previousSlot))
			cancel()
			return returned
		}
		cancel()
		return true
	}

	private fun finishBurst(now: Long, timing: AutoHealTiming) {
		readyAt = now + timing.cooldownMs.coerceAtLeast(0L)
		if (previousSlot >= 0) {
			deadline = now + sample(timing.back)
			stage = Stage.RETURN
		} else {
			cancel()
		}
	}

	fun step(
		now: Long,
		slot: Int,
		targetSlot: Int,
		needsHeal: Boolean,
		timing: AutoHealTiming,
		canUse: Boolean,
		hasItem: (Int) -> Boolean,
		select: (AutoHealSwap) -> Boolean,
		multiCast: Boolean = false,
		needsMoreHeal: Boolean = false,
		hasVitality: Boolean = true,
		use: () -> Unit,
	): Boolean {
		if (stage == Stage.READY) {
			if (!needsHeal || !hasVitality || now < readyAt || targetSlot !in SlayerSwapPlan.HOTBAR || !hasItem(targetSlot)) return false
			castsInBurst = 0
			if (slot == targetSlot) {
				previousSlot = -1
				healSlot = targetSlot
				ticks = 0
				stage = Stage.USE
			} else {
				previousSlot = slot
				healSlot = targetSlot
				deadline = now + sample(timing.toHeal)
				stage = Stage.SELECT
			}
		}
		if (stage == Stage.SELECT) {
			if (!needsHeal || !hasVitality || slot != previousSlot || targetSlot != healSlot || !hasItem(healSlot)) {
				cancel()
				return false
			}
			if (now < deadline || !canUse) return false
			if (!select(AutoHealSwap(previousSlot, healSlot))) {
				cancel()
				return false
			}
			ticks = tickSample(timing.useTicks)
			stage = Stage.USE
		} else if (stage == Stage.USE) {
			if (slot != healSlot || !hasItem(healSlot)) {
				cancel()
				return false
			}
			if (castsInBurst > 0 && (!multiCast || !needsMoreHeal || !hasVitality)) {
				finishBurst(now, timing)
				return false
			}
			if (!hasVitality) {
				finishBurst(now, timing)
				return false
			}
			if (!canUse) return false
		}
		if (stage == Stage.RETURN) {
			returnIfDue(now, slot, select)
			return false
		}
		if (ticks-- > 0) return false
		try {
			use()
		} catch (error: Throwable) {
			cancel()
			throw error
		}
		castsInBurst++
		if (multiCast && needsMoreHeal && castsInBurst < MAX_MULTI_CASTS) {
			ticks = maxOf(MULTI_CAST_RETRY_TICKS, tickSample(timing.useTicks))
			return true
		}
		finishBurst(now, timing)
		return true
	}

	companion object {
		const val MAX_MULTI_CASTS = 5
		private const val MULTI_CAST_RETRY_TICKS = 4
	}
}
