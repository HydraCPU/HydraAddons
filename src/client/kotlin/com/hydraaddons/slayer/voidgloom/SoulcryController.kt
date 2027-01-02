package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.combat.AutoClickerService
import com.hydraaddons.mixin.KeyMappingAccessor
import com.hydraaddons.mixin.MinecraftInvoker
import com.hydraaddons.module.ModuleState
import com.hydraaddons.slayer.SlayerBossScope
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapModule as Swap
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.Vec3
import java.util.UUID

class SoulcryController(
	private val state: ModuleState,
	private val swaps: SlayerSwapPlan,
	private val onSlotSelected: (Int) -> Unit = {},
) {
	private val plan = SoulcryPlan(retryUnconfirmed = true)
	private val attack = SoulcryAttack()
	private val targetWindow = SoulcryTarget()
	private var encounter: Long? = null
	private var boss: UUID? = null
	private var bossOwned = false
	private var minibossTarget: UUID? = null
	private var phase: VoidgloomPhase? = null
	private var expectedSlot = -1
	private var armed = false
	private var casting = false
	private var castSent = false
	private var castPos: Vec3? = null

	val timer get() = plan.timer
	val borrowedKatana: Boolean get() = plan.borrowedKatana
	val trackedBoss: UUID? get() = boss
	val trackedMiniboss: UUID? get() = minibossTarget

	fun clear() {
		timer.clear()
		castPos = null
		resetFight()
	}

	fun soundDistanceSq(playerPos: Vec3, x: Double, y: Double, z: Double): Double {
		val current = playerPos.distanceToSqr(x, y, z)
		val cast = castPos?.distanceToSqr(x, y, z) ?: return current
		return minOf(current, cast)
	}

	fun clearCastPos() {
		castPos = null
	}

	private fun resetFight() {
		plan.cancel()
		targetWindow.clear()
		encounter = null
		boss = null
		bossOwned = false
		minibossTarget = null
		phase = null
		expectedSlot = -1
		attack.clear()
		armed = false
	}

	fun observe(
		input: SlayerSwapTick,
		inventory: Inventory? = null,
		allowActions: Boolean = true,
		bossOwned: Boolean = true,
		miniboss: UUID? = null,
		allowMiniboss: Boolean = false,
	) {
		this.bossOwned = bossOwned
		armed = false
		if (!state.bool(Swap.AUTO_ATOMSPLIT)) return clear()
		val manual = expectedSlot >= 0 && input.selectedSlot != expectedSlot
		val canReturn = input.canSelect && !manual
		val hasMinibossOption = state.bool(Swap.ATOMSPLIT_MINIBOSSES) && miniboss != null
		val bossScope = allowActions || bossOwned
		val activeEncounter = if (bossScope) input.encounter else null
		val activeObservation = if (bossScope) input.observation else null
		val activeMissingOwner = if (bossScope) input.missingOwner else null
		if (activeEncounter == null && !hasMinibossOption) {
			if (canReturn) returnBorrowedKatana(input, inventory, force = true)
			return resetFight()
		}
		if (activeEncounter == null) {
			if (boss != null) {
				if (canReturn) returnBorrowedKatana(input, inventory, force = true)
				if (!plan.borrowedKatana) plan.cancel()
				targetWindow.clear()
				boss = null
				phase = null
				encounter = null
			}
		} else if (activeEncounter != encounter || (activeObservation != null && activeObservation.uuid != boss)) {
			if (canReturn) returnBorrowedKatana(input, inventory, force = true)
			plan.cancel()
			targetWindow.clear()
			attack.clear()
			encounter = activeEncounter
			boss = activeObservation?.uuid
			minibossTarget = null
			phase = null
			expectedSlot = -1
		}
		if (activeObservation?.phase != null && activeObservation.phase != phase) {
			if (activeObservation.phase == VoidgloomPhase.DAMAGE && plan.borrowedKatana) {
				plan.keepKatana()
			} else {
				if (canReturn) returnBorrowedKatana(input, inventory, force = true)
				plan.cancel()
			}
			phase = activeObservation.phase
		}
		expectedSlot = inventory?.selectedSlot ?: input.selectedSlot
		if (!input.canSelect || manual) return pause()
		returnBorrowedKatana(input, inventory, force = false)
		val bossReady = allowActions && activeEncounter != null &&
			targetWindow.accepts(boss, activeObservation, activeMissingOwner, input.nowMs)
		if (bossReady) {
			minibossTarget = null
			armed = true
			return
		}
		if (hasMinibossOption && allowMiniboss) {
			if (miniboss != minibossTarget) {
				if (canReturn) returnBorrowedKatana(input, inventory, force = true)
				if (!plan.borrowedKatana) plan.cancel()
				attack.clear()
				minibossTarget = miniboss
			}
			targetWindow.clear()
			armed = true
			return
		}
		minibossTarget = null
		if (!plan.borrowedKatana) plan.cancel()
		attack.clear()
		if (!allowActions) targetWindow.clear()
	}

	private fun returnBorrowedKatana(input: SlayerSwapTick, inventory: Inventory?, force: Boolean) {
		if (!plan.borrowedKatana || input.busy || inventory == null) return
		plan.returnIfDue(input.nowMs, input.selectedSlot, { SlayerSwapHotbar.weaponAt(inventory, it) }, { request ->
			val applied = SlayerSwapHotbar.apply(inventory, request)
			if (applied) {
				expectedSlot = request.toSlot
				swaps.selectedByAbility(request.toSlot)
				onSlotSelected(request.toSlot)
			}
			applied
		}, force = force)
	}

	fun selected(slot: Int) {
		expectedSlot = slot
	}

	private fun pause() {
		targetWindow.clear()
		minibossTarget = null
		plan.cancel()
		attack.clear()
		armed = false
	}

	fun onUse(player: LocalPlayer) {
		if (!state.enabled || !state.bool(Swap.AUTO_ATOMSPLIT)) return
		val inventory = player.inventory
		if (SlayerSwapHotbar.weaponAt(inventory, inventory.selectedSlot) != SlayerSwapWeapon.ATOMSPLIT) {
			timer.otherItemUsed()
			return
		}
		castPos = player.position()
		swaps.katanaUsed()
		if (casting) {
			castSent = true
		} else {
			timer.manualUsed(monotonicMillis())
		}
	}

	private fun isBlockedUseTarget(mc: Minecraft): Boolean {
		val hit = mc.hitResult as? EntityHitResult ?: return false
		val entity = hit.entity
		return entity is ArmorStand && !entity.isMarker
	}

	fun beforeAttack(mc: Minecraft): Boolean {
		if (!armed || !state.bool(Swap.AUTO_ATOMSPLIT)) return false
		val player = mc.player ?: return false
		val targetId = if (minibossTarget != null) minibossTarget else boss
		val target = mc.level?.getEntity(targetId ?: return false) ?: return false
		val maxDistSq = if (minibossTarget == null && bossOwned) {
			SlayerBossScope.OWN_RADIUS_SQUARED
		} else SlayerBossScope.OTHER_RADIUS_SQUARED
		if (!target.isAlive || target.distanceToSqr(player) > maxDistSq) return false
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
			autoClick = AutoClickerService.isActive(mc, allowAnyWeapon = plan.borrowedKatana),
			held = key.isDown,
			clicked = (key as KeyMappingAccessor).hydraaddons_clickCount() > 0,
			usingBow = weapon == SlayerSwapWeapon.TERMINATOR || plan.borrowedKatana,
			useHeld = use.isDown,
			useClicked = useClicked,
		)
		if (swaps.waiting && weapon != SlayerSwapWeapon.ATOMSPLIT) return false
		val canUse = !player.isUsingItem && !player.isHandsBusy && mc.hitResult != null && !useClicked && !isBlockedUseTarget(mc)
		val timing = SoulcryTiming(state.range(Swap.TO_KATANA), state.range(Swap.USE_TICKS), state.range(Swap.BACK))
		return plan.stepChecked(monotonicMillis(), inventory.selectedSlot, timing, attacking, canUse,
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
			castSent = false
			casting = true
			try {
				(mc as MinecraftInvoker).hydraaddons_use()
			} finally {
				casting = false
			}
			castSent
		}
	}
}
