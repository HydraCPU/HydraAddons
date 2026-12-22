package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.combat.AutoClickerService
import com.hydraaddons.mixin.KeyMappingAccessor
import com.hydraaddons.mixin.MinecraftInvoker
import com.hydraaddons.module.ModuleState
import com.hydraaddons.slayer.general.SlayerVisibilityPolicy
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapModule as Swap
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.player.Inventory
import org.slf4j.LoggerFactory
import java.util.UUID

class SoulcryController(
	private val state: ModuleState,
	private val swaps: SlayerSwapPlan,
	private val onSlotSelected: (Int) -> Unit = {},
) {
	private val logger = LoggerFactory.getLogger("hydraaddons")
	private val plan = SoulcryPlan()
	private val attack = SoulcryAttack()
	private val targetWindow = SoulcryTarget()
	private var encounter: Long? = null
	private var boss: UUID? = null
	private var phase: VoidgloomPhase? = null
	private var expectedSlot = -1
	private var armed = false
	private var casting = false
	private var lastSkip = ""

	val timer get() = plan.timer
	val trackedBoss: UUID? get() = boss
	val borrowedKatana: Boolean get() = plan.borrowedKatana
	val isCasting: Boolean get() = casting
	val currentPhase: VoidgloomPhase? get() = phase

	fun clear() {
		timer.clear()
		lastSkip = ""
		resetFight()
	}

	private fun skip(reason: String): Boolean {
		if (reason != lastSkip) {
			lastSkip = reason
			logger.info("Auto Atomsplit: skipped reason={}", reason)
		}
		return false
	}

	private fun resetFight() {
		plan.cancel()
		targetWindow.clear()
		encounter = null
		boss = null
		phase = null
		expectedSlot = -1
		attack.clear()
		armed = false
	}

	fun observe(input: SlayerSwapTick, inventory: Inventory? = null, allowActions: Boolean = true) {
		armed = false
		if (!state.bool(Swap.AUTO_ATOMSPLIT)) return clear()
		if (input.encounter == null) return resetFight()
		val observation = input.observation
		if (input.encounter != encounter || observation != null && observation.uuid != boss) {
			plan.cancel()
			targetWindow.clear()
			attack.clear()
			encounter = input.encounter
			boss = observation?.uuid
			phase = null
			expectedSlot = -1
		}
		if (observation?.phase != null && observation.phase != phase) {
			plan.cancel()
			phase = observation.phase
			attack.clear()
		}
		val manual = expectedSlot >= 0 && input.selectedSlot != expectedSlot
		expectedSlot = input.selectedSlot
		if (!input.canSelect || manual) return pause()
		if (plan.borrowedKatana && !input.busy && inventory != null) {
			plan.returnIfDue(input.nowMs, input.selectedSlot, { SlayerSwapHotbar.weaponAt(inventory, it) }) { request ->
				val applied = SlayerSwapHotbar.apply(inventory, request)
				if (applied) {
					expectedSlot = request.toSlot
					swaps.selectedByAbility(request.toSlot)
					onSlotSelected(request.toSlot)
				}
				applied
			}
		}
		if (!allowActions) {
			if (!plan.borrowedKatana) plan.cancel()
			attack.clear()
			targetWindow.clear()
			return
		}
		armed = targetWindow.accepts(boss, observation, input.missingOwner, input.nowMs)
	}

	fun selected(slot: Int) {
		expectedSlot = slot
	}

	private fun pause() {
		targetWindow.clear()
		plan.cancel()
		attack.clear()
		armed = false
	}

	fun onUse(inventory: Inventory) {
		if (!state.enabled || !state.bool(Swap.AUTO_ATOMSPLIT)) return
		if (SlayerSwapHotbar.weaponAt(inventory, inventory.selectedSlot) != SlayerSwapWeapon.ATOMSPLIT) {
			timer.otherItemUsed()
			return
		}
		swaps.katanaUsed()
		if (!casting) timer.used(monotonicMillis())
	}

	fun beforeAttack(mc: Minecraft): Boolean {
		if (!armed || !state.bool(Swap.AUTO_ATOMSPLIT)) return false
		val now = monotonicMillis()
		val ready = timer.ready(now)
		val player = mc.player ?: return false
		val target = mc.level?.getEntity(boss ?: return if (ready) skip("noBoss") else false)
			?: return if (ready) skip("targetGone") else false
		if (!target.isAlive || target.distanceToSqr(player) > Swap.ACTION_RADIUS_SQUARED) {
			return if (ready) skip("distanceOrDead") else false
		}
		val inventory = player.inventory
		if (inventory.selectedSlot != expectedSlot) {
			pause()
			return if (ready) skip("expectedSlot") else false
		}
		val key = mc.options.keyAttack
		val use = mc.options.keyUse
		val useClicked = (use as KeyMappingAccessor).hydraaddons_clickCount() > 0
		val weapon = if (useClicked || use.isDown || swaps.waiting) SlayerSwapHotbar.weaponAt(inventory, expectedSlot) else null
		val attacking = attack.active(
			tick = player.tickCount,
			autoClick = AutoClickerService.isActive(mc, allowAnyWeapon = plan.borrowedKatana),
			held = key.isDown,
			clicked = (key as KeyMappingAccessor).hydraaddons_clickCount() > 0,
			usingBow = weapon == SlayerSwapWeapon.TERMINATOR || plan.borrowedKatana,
			useHeld = use.isDown,
			useClicked = useClicked,
		)
		if (swaps.waiting && weapon != SlayerSwapWeapon.ATOMSPLIT) return if (ready) skip("swapsWaiting") else false
		if (player.isHandsBusy) return if (ready) skip("handsBusy") else false
		if (mc.hitResult == null) return if (ready) skip("noHitResult") else false
		if (useClicked) return if (ready) skip("useClicked") else false
		val timing = SoulcryTiming(state.range(Swap.TO_KATANA), state.range(Swap.USE_TICKS), state.range(Swap.BACK))
		val used = plan.step(now, inventory.selectedSlot, timing, attacking,
			{ SlayerSwapHotbar.weaponAt(inventory, it) },
			{ request ->
				val applied = SlayerSwapHotbar.apply(inventory, request)
				if (applied) {
					expectedSlot = request.toSlot
					swaps.selectedByAbility(request.toSlot)
					onSlotSelected(request.toSlot)
				}
				applied
			}) {
			casting = true
			try {
				(mc as MinecraftInvoker).hydraaddons_use()
			} finally {
				casting = false
			}
		}
		if (used) {
			lastSkip = ""
		} else if (ready && !attacking) {
			skip("notAttacking")
		}
		return used
	}
}
