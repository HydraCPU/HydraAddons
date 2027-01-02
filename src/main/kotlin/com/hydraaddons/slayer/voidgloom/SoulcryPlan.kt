package com.hydraaddons.slayer.voidgloom

import java.util.concurrent.ThreadLocalRandom
import kotlin.math.roundToInt

data class SoulcryTiming(val toKatana: IntRange, val useTicks: IntRange, val back: IntRange)

class SoulcryPlan(
	private val tickSample: (IntRange) -> Int = { it.random() },
	retryUnconfirmed: Boolean = false,
	private val sample: (IntRange) -> Int = ::gaussian,
) {
	private enum class Stage { READY, SELECT, USE, RETURN }

	private var stage = Stage.READY
	private var bow = -1
	private var katana = -1
	private var deadline = 0L
	private var useSince = 0L
	private var ticks = 0
	val timer = SoulcryTimer(retryUnconfirmed)

	val borrowedKatana: Boolean get() = bow >= 0 && (stage == Stage.USE || stage == Stage.RETURN)

	fun clear() {
		cancel()
		timer.clear()
	}

	fun cancel() {
		stage = Stage.READY
		bow = -1
		katana = -1
		useSince = 0L
	}

	fun keepKatana() {
		if (bow < 0) return
		when (stage) {
			Stage.USE -> bow = -1
			Stage.RETURN -> cancel()
			else -> {}
		}
	}

	fun returnIfDue(
		now: Long,
		slot: Int,
		weaponAt: (Int) -> SlayerSwapWeapon?,
		select: (SlayerSwapRequest) -> Boolean,
		force: Boolean = false,
	): Boolean {
		if (stage != Stage.RETURN && !(force && stage == Stage.USE)) return false
		if (!force && now < deadline) return false
		if (bow in SlayerSwapPlan.HOTBAR && slot == katana &&
			weaponAt(slot) == SlayerSwapWeapon.ATOMSPLIT && weaponAt(bow) == SlayerSwapWeapon.TERMINATOR) {
			select(SlayerSwapRequest(katana, bow, SlayerSwapWeapon.TERMINATOR))
		}
		cancel()
		return true
	}

	fun step(
		now: Long,
		slot: Int,
		timing: SoulcryTiming,
		attacking: Boolean,
		weaponAt: (Int) -> SlayerSwapWeapon?,
		select: (SlayerSwapRequest) -> Boolean,
		use: () -> Unit,
	): Boolean = stepChecked(now, slot, timing, attacking, true, weaponAt, select) {
		use()
		true
	}

	fun stepChecked(
		now: Long,
		slot: Int,
		timing: SoulcryTiming,
		attacking: Boolean,
		canUse: Boolean,
		weaponAt: (Int) -> SlayerSwapWeapon?,
		select: (SlayerSwapRequest) -> Boolean,
		use: () -> Boolean,
	): Boolean {
		if (!attacking && (stage == Stage.READY || stage == Stage.SELECT)) return abort()
		if (stage == Stage.READY && !begin(slot, now, timing, weaponAt)) return false
		if (stage == Stage.SELECT) {
			if (slot != bow || weaponAt(bow) != SlayerSwapWeapon.TERMINATOR) return abort()
			if (now < deadline) return false
			katana = SlayerSwapPlan.HOTBAR.firstOrNull { weaponAt(it) == SlayerSwapWeapon.ATOMSPLIT } ?: return false
			if (!select(SlayerSwapRequest(bow, katana, SlayerSwapWeapon.ATOMSPLIT))) return abort()
			ticks = tickSample(timing.useTicks)
			useSince = now
			stage = Stage.USE
		} else if (slot != katana || weaponAt(slot) != SlayerSwapWeapon.ATOMSPLIT) return abort()

		if (stage == Stage.RETURN) {
			if (now >= deadline) {
				if (weaponAt(bow) == SlayerSwapWeapon.TERMINATOR) select(SlayerSwapRequest(katana, bow, SlayerSwapWeapon.TERMINATOR))
				cancel()
			}
			return false
		}
		val cast = attacking && timer.ready(now)
		if (cast) {
			if (!canUse) {
				if (bow >= 0 && now - useSince >= MAX_BORROW_USE_WAIT_MS) {
					deadline = now + sample(timing.back)
					stage = Stage.RETURN
				}
				return false
			}
			if (ticks-- > 0) return false
			val sent = try {
				use()
			} catch (error: Throwable) {
				cancel()
				throw error
			}
			if (sent) {
				timer.used(now)
			} else {
				timer.backoff(now)
			}
			if (bow >= 0) {
				deadline = now + sample(timing.back)
				stage = Stage.RETURN
			} else cancel()
			return sent
		}
		if (bow >= 0) {
			deadline = now + sample(timing.back)
			stage = Stage.RETURN
		} else cancel()
		return false
	}

	private fun begin(slot: Int, now: Long, timing: SoulcryTiming, weaponAt: (Int) -> SlayerSwapWeapon?): Boolean {
		if (!timer.ready(now)) return false
		when (weaponAt(slot)) {
			SlayerSwapWeapon.ATOMSPLIT -> {
				katana = slot
				ticks = 0
				stage = Stage.USE
			}
			SlayerSwapWeapon.TERMINATOR -> {
				bow = slot
				deadline = now + sample(timing.toKatana)
				stage = Stage.SELECT
			}
			null -> return false
		}
		return true
	}

	private fun abort(): Boolean {
		cancel()
		return false
	}

	companion object {
		private const val MAX_BORROW_USE_WAIT_MS = 400L

		fun gaussian(range: IntRange): Int {
			if (range.first >= range.last) return range.first.coerceAtLeast(0)
			var x: Double
			do {
				x = 0.5 + ThreadLocalRandom.current().nextGaussian() / 6.0
			} while (x !in 0.0..1.0)
			return (range.first + (x * (range.last - range.first)).roundToInt()).coerceIn(range.first, range.last)
		}
	}
}
