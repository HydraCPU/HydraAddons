package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.mixin.KeyMappingAccessor
import com.hydraaddons.mixin.MinecraftInvoker
import com.hydraaddons.module.ModuleState
import com.hydraaddons.slayer.SlayerBossScope
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapModule as Swap
import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.util.skyBlockItemId
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.component.CustomData
import java.util.UUID
import kotlin.math.roundToLong

class AutoHealController(
	private val state: ModuleState,
	private val swaps: SlayerSwapPlan,
	private val onSlotSelected: (Int) -> Unit = {},
) {
	private val plan = AutoHealPlan()
	private val targetWindow = SoulcryTarget()
	private val vitality = VitalityTracker()
	private var encounter: Long? = null
	private var boss: UUID? = null
	private var bossOwned = true
	private var expectedSlot = -1
	private var armed = false
	private var lastHealData: CustomData? = null
	private var lastHealCost = VitalityTracker.DEFAULT_MIN_VITALITY

	val active: Boolean get() = plan.active
	val borrowedHeal: Boolean get() = plan.borrowedHeal
	val trackedBoss: UUID? get() = boss

	fun updateActionBar(message: String, nowMs: Long) {
		vitality.update(message, nowMs)
	}

	fun clear() {
		plan.clear()
		vitality.clear()
		lastHealData = null
		lastHealCost = VitalityTracker.DEFAULT_MIN_VITALITY
		resetFight()
	}

	private fun resetFight() {
		plan.cancel()
		targetWindow.clear()
		encounter = null
		boss = null
		bossOwned = true
		expectedSlot = -1
		armed = false
	}

	fun observe(
		input: SlayerSwapTick,
		inventory: Inventory,
		laserActive: Boolean = true,
		allowActions: Boolean = true,
		bossOwned: Boolean = true,
	) {
		armed = false
		this.bossOwned = bossOwned
		if (!state.bool(Swap.AUTO_HEAL)) return clear()
		if (input.encounter == null) return resetFight()
		val observation = input.observation
		if (input.encounter != encounter || (observation != null && observation.uuid != boss)) {
			plan.cancel()
			targetWindow.clear()
			encounter = input.encounter
			boss = observation?.uuid
			expectedSlot = -1
		}
		val manual = expectedSlot >= 0 && input.selectedSlot != expectedSlot
		expectedSlot = input.selectedSlot
		if (!input.canSelect || manual) return pause()
		val targetSlot = (state.int(Swap.HEAL_SLOT) - 1).coerceIn(0, 8)
		val hasVitality = vitality.hasEnough(input.nowMs, requiredVitality(inventory, targetSlot))
		val allowHeal = allowActions && (!state.bool(Swap.HEAL_LASER_ONLY) || laserActive) && hasVitality
		val cooldownMs = if (!hasVitality) (state.number(Swap.HEAL_COOLDOWN) * 1000.0).roundToLong().coerceAtLeast(0L) else null
		if (!allowHeal) {
			if (plan.borrowedHeal) {
				if (!input.busy) {
					plan.returnIfDue(input.nowMs, input.selectedSlot, { applySwap(inventory, it) }, force = true, cooldownMs = cooldownMs)
				}
			} else {
				plan.returnIfDue(input.nowMs, input.selectedSlot, { false }, force = true, cooldownMs = cooldownMs)
				plan.cancel()
			}
			targetWindow.clear()
			return
		}
		if (plan.borrowedHeal && !input.busy) {
			plan.returnIfDue(input.nowMs, input.selectedSlot, { applySwap(inventory, it) })
		}
		armed = targetWindow.accepts(boss, observation, input.missingOwner, input.nowMs)
	}

	fun selected(slot: Int) {
		expectedSlot = slot
	}

	private fun pause() {
		targetWindow.clear()
		plan.cancel()
		armed = false
	}

	private fun requiredVitality(inventory: Inventory, slot: Int): Int {
		val stack = inventory.getItem(slot)
		if (stack.isEmpty) {
			lastHealData = null
			lastHealCost = VitalityTracker.DEFAULT_MIN_VITALITY
			return lastHealCost
		}
		val data = stack.get(DataComponents.CUSTOM_DATA)
		if (data !== lastHealData) {
			lastHealData = data
			lastHealCost = VitalityTracker.requiredCost(skyBlockItemId(data))
		}
		return lastHealCost
	}

	fun beforeAttack(mc: Minecraft): Boolean {
		if (!armed || !state.bool(Swap.AUTO_HEAL)) return false
		val player = mc.player ?: return false
		val target = mc.level?.getEntity(boss ?: return false) ?: return false
		val maxDistSq = if (bossOwned) SlayerBossScope.OWN_RADIUS_SQUARED else SlayerBossScope.OTHER_RADIUS_SQUARED
		if (!target.isAlive || target.distanceToSqr(player) > maxDistSq) return false
		val inventory = player.inventory
		if (inventory.selectedSlot != expectedSlot) {
			pause()
			return false
		}
		val useClicked = (mc.options.keyUse as KeyMappingAccessor).hydraaddons_clickCount() > 0
		val canUse = !player.isUsingItem && !player.isHandsBusy && mc.hitResult != null && !useClicked
		val targetSlot = (state.int(Swap.HEAL_SLOT) - 1).coerceIn(0, 8)
		val now = monotonicMillis()
		val hasVitality = vitality.hasEnough(now, requiredVitality(inventory, targetSlot))
		val healHp = state.number(Swap.HEAL_HP)
		val multiCast = state.bool(Swap.MULTI_CAST)
		val needsHeal = AutoHealLogic.shouldHeal(player.health, player.maxHealth, healHp)
		val needsMoreHeal = multiCast && AutoHealLogic.shouldKeepHealing(
			player.health, player.maxHealth, healHp, state.number(Swap.HEAL_UNTIL_HP),
		)
		val timing = AutoHealTiming(
			toHeal = state.range(Swap.TO_HEAL),
			useTicks = state.range(Swap.HEAL_USE_TICKS),
			back = state.range(Swap.HEAL_BACK),
			cooldownMs = (state.number(Swap.HEAL_COOLDOWN) * 1000.0).roundToLong().coerceAtLeast(0L),
		)
		return plan.step(
			now = now,
			slot = inventory.selectedSlot,
			targetSlot = targetSlot,
			needsHeal = needsHeal,
			timing = timing,
			canUse = canUse,
			hasItem = { slot -> !inventory.getItem(slot).isEmpty },
			select = { applySwap(inventory, it) },
			multiCast = multiCast,
			needsMoreHeal = needsMoreHeal,
			hasVitality = hasVitality,
		) {
			(mc as MinecraftInvoker).hydraaddons_use()
		}
	}

	private fun applySwap(inventory: Inventory, request: AutoHealSwap): Boolean {
		if (request.fromSlot == request.toSlot || request.toSlot !in SlayerSwapPlan.HOTBAR ||
			inventory.selectedSlot != request.fromSlot) return false
		inventory.setSelectedSlot(request.toSlot)
		if (inventory.selectedSlot != request.toSlot) return false
		expectedSlot = request.toSlot
		swaps.selectedByAbility(request.toSlot)
		onSlotSelected(request.toSlot)
		return true
	}
}
