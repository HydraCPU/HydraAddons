package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.combat.AutoClickerService
import com.hydraaddons.mixin.KeyMappingAccessor
import com.hydraaddons.mixin.MinecraftInvoker
import com.hydraaddons.module.ModuleState
import com.hydraaddons.slayer.general.SlayerVisibilityPolicy
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapModule as Swap
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.player.Inventory
import java.util.UUID

class SoulcryController(private val state: ModuleState, private val swaps: SlayerSwapPlan) {
	private val plan = SoulcryPlan()
	private val attack = SoulcryAttack()
	private val targetWindow = SoulcryTarget()
	private var encounter: Long? = null
	private var boss: UUID? = null
	private var phase: VoidgloomPhase? = null
	private var expectedSlot = -1
	private var armed = false
	private var casting = false

	val timer get() = plan.timer

	fun clear() {
		timer.clear()
		resetFight()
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

	fun observe(input: SlayerSwapTick) {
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
		if (!casting) timer.used(System.nanoTime() / 1_000_000L)
	}

	fun beforeAttack(mc: Minecraft): Boolean {
		if (!armed || !state.bool(Swap.AUTO_ATOMSPLIT)) return false
		val player = mc.player ?: return false
		val target = mc.level?.getEntity(boss ?: return false) ?: return false
		if (!target.isAlive || target.distanceToSqr(player) > SlayerVisibilityPolicy.RADIUS_SQUARED) return false
		val inventory = player.inventory
		if (inventory.selectedSlot != expectedSlot) {
			pause()
			return false
		}
		val key = mc.options.keyAttack
		val use = mc.options.keyUse
		val useClicked = (use as KeyMappingAccessor).hydraaddons_clickCount() > 0
		val weapon = if (useClicked || use.isDown || swaps.waiting) SlayerSwapHotbar.weaponAt(inventory, expectedSlot) else null
		val attacking = attack.active(
			tick = player.tickCount,
			autoClick = AutoClickerService.isActive(mc),
			held = key.isDown,
			clicked = (key as KeyMappingAccessor).hydraaddons_clickCount() > 0,
			usingBow = weapon == SlayerSwapWeapon.TERMINATOR || plan.borrowedKatana,
			useHeld = use.isDown,
			useClicked = useClicked,
		)
		if (swaps.waiting && weapon != SlayerSwapWeapon.ATOMSPLIT) return false
		if (player.isHandsBusy || mc.hitResult == null || useClicked) return false
		val timing = SoulcryTiming(state.range(Swap.TO_KATANA), state.range(Swap.USE_TICKS), state.range(Swap.BACK))
		return plan.step(System.nanoTime() / 1_000_000L, inventory.selectedSlot, timing, attacking,
			{ SlayerSwapHotbar.weaponAt(inventory, it) },
			{ request ->
				val applied = SlayerSwapHotbar.apply(inventory, request)
				if (applied) {
					expectedSlot = request.toSlot
					swaps.selectedByAbility(request.toSlot)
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
	}
}
