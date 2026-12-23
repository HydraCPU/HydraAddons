package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.util.skyBlockItemId
import com.hydraaddons.gui.GuiController
import com.hydraaddons.mixin.KeyMappingAccessor
import com.hydraaddons.mixin.MinecraftInvoker
import com.hydraaddons.ModuleRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import org.slf4j.LoggerFactory

object BeaconAssistService {
	private const val IDLE_RESET_NS = 150_000_000L
	private const val INITIAL_DT = 1.0 / 60.0
	private val state = requireNotNull(ModuleRegistry.state(BeaconAssistModule.ID))
	private val logger = LoggerFactory.getLogger("hydraaddons")
	private val aimAssist = BeaconAimAssist()
	private val castPlan = BeaconCastPlan()
	private var lastData: CustomData? = null
	private var lastIsAotv = false
	private var lastTurnNs = 0L
	private var casting: BlockPos? = null
	private var lastSkipReason = ""

	var adjustedDx = 0.0
		private set
	var adjustedDy = 0.0
		private set

	fun isEnabled(): Boolean = state.enabled

	fun allowsOtherBosses(): Boolean = state.enabled && state.bool(BeaconAssistModule.OTHER_BOSSES)

	fun cancelPending() {
		aimAssist.reset()
		castPlan.cancelPending()
		lastTurnNs = 0L
	}

	fun clearBeacon() {
		aimAssist.reset()
		castPlan.reset()
		lastTurnNs = 0L
		lastSkipReason = ""
	}

	fun clear() {
		aimAssist.reset()
		castPlan.clear()
		lastData = null
		lastIsAotv = false
		lastTurnNs = 0L
		lastSkipReason = ""
	}

	fun adjustTurn(player: LocalPlayer, dx: Double, dy: Double): Boolean {
		if (!state.enabled || !state.bool(BeaconAssistModule.AIM_ASSIST)) {
			aimAssist.reset()
			lastTurnNs = 0L
			return false
		}
		val mc = Minecraft.getInstance()
		if (!canAim(mc, player) || mc.options.smoothCamera || player.isScoping) {
			aimAssist.reset()
			lastTurnNs = 0L
			return false
		}
		val pos = BeaconTracker.landedBeacon(state.bool(BeaconAssistModule.OTHER_BOSSES)) ?: run {
			aimAssist.reset()
			lastTurnNs = 0L
			return false
		}
		if (dx == 0.0 && dy == 0.0) return false
		if (!hasLineOfSight(mc, player, pos)) {
			aimAssist.reset()
			lastTurnNs = 0L
			return false
		}
		val nowNs = System.nanoTime()
		val dt = if (lastTurnNs == 0L || nowNs - lastTurnNs > IDLE_RESET_NS) {
			aimAssist.reset()
			INITIAL_DT
		} else {
			((nowNs - lastTurnNs) / 1_000_000_000.0).coerceIn(0.0, 0.05)
		}
		lastTurnNs = nowNs
		val sensitivity = mc.options.sensitivity().get()
		val (nextDx, nextDy) = aimAssist.assist(
			eye = player.eyePosition,
			look = player.lookAngle,
			targetPos = pos,
			currentYaw = player.yRot.toDouble(),
			currentPitch = player.xRot.toDouble(),
			rawDx = dx,
			rawDy = dy,
			sensitivity = sensitivity,
			speedPercent = state.number(BeaconAssistModule.AIM_SPEED),
			dtSeconds = dt,
		)
		if (nextDx == dx && nextDy == dy) return false
		adjustedDx = nextDx
		adjustedDy = nextDy
		return true
	}

	fun beforeAttack(mc: Minecraft): Boolean {
		if (!state.enabled) {
			clear()
			return false
		}
		if (!state.bool(BeaconAssistModule.AUTO_CAST)) {
			castPlan.cancelPending()
			return false
		}
		val player = mc.player ?: run {
			clear()
			return false
		}
		val mode = mc.gameMode ?: return false
		val pos = BeaconTracker.landedBeacon(state.bool(BeaconAssistModule.OTHER_BOSSES))
		val useKey = mc.options.keyUse
		val manualUse = useKey.isDown || (useKey as KeyMappingAccessor).hydraaddons_clickCount() > 0
		val canCast = pos != null && canAim(mc, player) &&
			!player.isUsingItem && !player.isHandsBusy && !mode.isDestroying &&
			mc.hitResult != null && !manualUse
		val aimed = pos != null && canAim(mc, player) && isAimed(mc, player, pos)
		if (aimed && !canCast) {
			val reason = when {
				manualUse -> "manualUse"
				player.isUsingItem -> "usingItem"
				player.isHandsBusy -> "handsBusy"
				mode.isDestroying -> "destroying"
				mc.hitResult == null -> "noHitResult"
				else -> "blocked"
			}
			if (reason != lastSkipReason) {
				lastSkipReason = reason
				logger.info("Auto Cast: skipped reason={} pos={}", reason, pos)
			}
		} else if (!aimed) {
			lastSkipReason = ""
		}
		if (!castPlan.step(player.tickCount, pos, canCast, aimed, state.range(BeaconAssistModule.CAST_DELAY), monotonicMillis())) {
			return false
		}
		lastSkipReason = ""
		casting = pos
		logger.info("Auto Cast: attempted pos={}", pos)
		try {
			(mc as MinecraftInvoker).hydraaddons_use()
		} finally {
			casting = null
		}
		return true
	}

	fun onUse(mc: Minecraft, hand: InteractionHand, result: InteractionResult, onBlock: Boolean) {
		if (hand != InteractionHand.MAIN_HAND || !BeaconAssistLogic.finishesUse(result, onBlock)) return
		casting?.let {
			logger.info("Auto Cast: confirmed pos={} onBlock={} result={}", it, onBlock, result)
			return castPlan.confirmCast(it)
		}
		if (!state.enabled || !state.bool(BeaconAssistModule.AUTO_CAST)) return
		val player = mc.player ?: return
		if (!mc.options.keyShift.isDown || !player.isShiftKeyDown || !holdingAotv(player.mainHandItem)) return
		val pos = BeaconTracker.landedBeacon(state.bool(BeaconAssistModule.OTHER_BOSSES)) ?: return
		if (isAimed(mc, player, pos)) castPlan.confirmCast(pos)
	}

	private fun canAim(mc: Minecraft, player: LocalPlayer): Boolean =
		mc.level != null && mc.gameMode != null && player.isAlive && !player.isSpectator &&
			mc.options.keyShift.isDown && player.isShiftKeyDown && holdingAotv(player.mainHandItem) &&
			!GuiController.isOpen() && mc.gui.screen() == null && mc.gui.overlay() == null &&
			mc.isWindowActive && !mc.isPaused && mc.mouseHandler.isMouseGrabbed

	private fun holdingAotv(stack: ItemStack): Boolean {
		if (stack.isEmpty) return false
		val data = stack.get(DataComponents.CUSTOM_DATA)
		if (lastData !== data) {
			lastData = data
			lastIsAotv = BeaconAssistLogic.isAotvId(skyBlockItemId(data))
		}
		return lastIsAotv
	}

	private fun hasLineOfSight(mc: Minecraft, player: LocalPlayer, pos: BlockPos): Boolean {
		val level = mc.level ?: return false
		val eye = player.eyePosition
		val center = Vec3.atCenterOf(pos)
		if (eye.distanceToSqr(center) > BeaconAssistLogic.MAX_CAST_DISTANCE * BeaconAssistLogic.MAX_CAST_DISTANCE) return false
		val clipped = level.clip(ClipContext(eye, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
		return clipped.type == HitResult.Type.MISS || clipped.blockPos == pos
	}

	private fun isAimed(mc: Minecraft, player: LocalPlayer, pos: BlockPos): Boolean {
		val eye = player.eyePosition
		if (AABB(pos).inflate(0.5).contains(eye)) return false
		val hit = mc.hitResult ?: return false
		if (hit is BlockHitResult && hit.type == HitResult.Type.BLOCK && hit.blockPos == pos) return true
		val look = player.lookAngle
		if (!BeaconAssistLogic.isAimedAtBeacon(eye, look, pos)) return false
		val level = mc.level ?: return false
		val end = eye.add(look.normalize().scale(BeaconAssistLogic.MAX_CAST_DISTANCE))
		val clipped = level.clip(ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
		return clipped.type == HitResult.Type.BLOCK && clipped.blockPos == pos
	}
}
