package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.combat.AutoClickerService
import com.hydraaddons.dungeon.ServerTickClock
import com.hydraaddons.gui.GuiController
import com.hydraaddons.mixin.KeyMappingAccessor
import com.hydraaddons.ModuleRegistry
import com.hydraaddons.slayer.SlayerBossScope
import com.hydraaddons.slayer.SlayerEncounterService
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.protocol.game.ClientboundSetTimePacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.projectile.arrow.AbstractArrow
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

object SlayerAutoSwapService {
	private const val FOREIGN_ENCOUNTER = -1L
	private val state = requireNotNull(ModuleRegistry.state(SlayerAutoSwapModule.ID))
	private val plan = SlayerSwapPlan()
	private val soulcry: SoulcryController
	private val autoHeal: AutoHealController
	private val activity = PlayerActivity()
	private val serverClock = ServerTickClock()
	private val logger = LoggerFactory.getLogger("hydraaddons")
	private var lastStatus = ""
	private var lastUnrecognizedLabel = ""
	private var unrecognizedLogged = 0
	private var lastSelectedOwned = false
	private var seenSetTime = false
	private var seenPing = false
	private val invalidated = AtomicBoolean()

	init {
		soulcry = SoulcryController(state, plan) { autoHeal.selected(it) }
		autoHeal = AutoHealController(state, plan) { soulcry.selected(it) }
	}

	val trackedBoss: UUID? get() = plan.boss ?: soulcry.trackedBoss ?: autoHeal.trackedBoss
	val trackedMiniboss: UUID? get() = soulcry.trackedMiniboss
	val isHealing: Boolean get() = state.enabled && autoHeal.active

	fun allowsOtherBosses(): Boolean = state.enabled && state.bool(SlayerAutoSwapModule.OTHER_BOSSES)
	fun allowsMinibosses(): Boolean = state.enabled &&
		state.bool(SlayerAutoSwapModule.AUTO_ATOMSPLIT) && state.bool(SlayerAutoSwapModule.ATOMSPLIT_MINIBOSSES)

	fun encounter(): Long? {
		if (!state.enabled) return null
		return SlayerEncounterService.voidgloom() ?: if (allowsOtherBosses() || allowsMinibosses()) FOREIGN_ENCOUNTER else null
	}

	fun clear() {
		lastStatus = ""
		lastUnrecognizedLabel = ""
		unrecognizedLogged = 0
		lastSelectedOwned = false
		seenSetTime = false
		seenPing = false
		activity.clear()
		serverClock.reset()
		plan.clear()
		soulcry.clear()
		autoHeal.clear()
		SlayerSwapHotbar.clear()
		invalidated.set(false)
	}

	fun onServerPing(id: Int) {
		val ticks = serverClock.onPing(id)
		if (ticks > 0) {
			seenPing = true
			soulcry.timer.onServerTicks(ticks)
		}
	}

	fun onSetTime(packet: ClientboundSetTimePacket) {
		seenSetTime = true
		val ticks = serverClock.onSetTime(packet.gameTime())
		if (ticks > 0) soulcry.timer.onServerTicks(ticks)
	}

	fun cancelPending() {
		invalidated.set(true)
	}

	fun tick(
		mc: Minecraft,
		encounter: Long?,
		observation: VoidgloomObservation?,
		missingOwner: UUID? = null,
		laserActive: Boolean = false,
		miniboss: UUID? = null,
	) {
		val player = mc.player ?: return clear()
		if (!state.enabled || mc.level == null || !player.isAlive || player.isSpectator) return clear()
		val interrupted = invalidated.getAndSet(false)
		if (interrupted) plan.cancelPending()
		if (observation != null) lastSelectedOwned = observation.owned
		else if (missingOwner == null) lastSelectedOwned = false
		val ownEncounter = encounter != null && encounter != FOREIGN_ENCOUNTER
		val hasTarget = observation != null || missingOwner != null
		val effectiveOwned = observation?.owned == true || (observation == null && missingOwner != null && lastSelectedOwned)
		val targetEncounter = if (ownEncounter || hasTarget) encounter else null
		val featureAllowed = effectiveOwned || state.bool(SlayerAutoSwapModule.OTHER_BOSSES)
		val targetUuid = observation?.uuid ?: missingOwner
		val nowMs = monotonicMillis()
		if (seenSetTime && !seenPing) {
			val ticks = serverClock.onClientTick()
			if (ticks > 0) soulcry.timer.onServerTicks(ticks)
		}
		val canInput = !interrupted && inputActive(mc)
		val playerActive = canInput && isPlayerActive(mc, player, nowMs)
		val distanceSq = targetUuid?.let { mc.level?.getEntity(it)?.distanceToSqr(player) } ?: Double.POSITIVE_INFINITY
		val actionAllowed = targetUuid != null && SlayerBossScope.allows(effectiveOwned, distanceSq, playerActive)
		val inventory = player.inventory
		val input = SlayerSwapTick(
			encounter = targetEncounter,
			observation = observation,
			selectedSlot = inventory.selectedSlot,
			canSelect = canInput,
			busy = busy(mc, player),
			missingOwner = missingOwner,
			nowMs = nowMs,
			delayMs = state.range(SlayerAutoSwapModule.DELAY_MS),
		)
		val manual = plan.manuallyChanged(input.selectedSlot)
		val healInput = input.copy(
			encounter = if (featureAllowed) targetEncounter else null,
			observation = observation?.takeIf { featureAllowed },
			missingOwner = missingOwner?.takeIf { featureAllowed },
		)
		autoHeal.observe(healInput, inventory, laserActive, allowActions = actionAllowed, bossOwned = effectiveOwned)
		val afterSlot = inventory.selectedSlot
		val soulcryInput = healInput.copy(selectedSlot = afterSlot)
		soulcry.observe(soulcryInput, inventory, allowActions = actionAllowed, bossOwned = effectiveOwned, miniboss = miniboss, allowMiniboss = playerActive)
		val finalSlot = inventory.selectedSlot
		val swapInput = healInput.copy(
			selectedSlot = finalSlot,
			canSelect = healInput.canSelect && actionAllowed,
			predictSwap = state.bool(SlayerAutoSwapModule.PREDICT_SWAP),
			predictLeadMs = state.range(SlayerAutoSwapModule.PREDICT_LEAD_MS),
			hitTelemetry = collectHitTelemetry(mc, targetUuid, observation?.phase, nowMs),
		)
		if (autoHeal.borrowedHeal) {
			report(swapInput, manual) { SlayerSwapHotbar.weaponAt(inventory, finalSlot) }
			return
		}
		val request = plan.update(swapInput, { it.random() }) {
			SlayerSwapHotbar.weaponAt(inventory, it)
		}
		report(swapInput, manual) { SlayerSwapHotbar.weaponAt(inventory, finalSlot) }
		if (request == null) return
		if (invalidated.get() || !state.enabled || mc.player !== player || !inputActive(mc)) {
			plan.cancelPending()
			return
		}
		if (!busy(mc, player) && SlayerSwapHotbar.apply(inventory, request)) {
			plan.applied(request)
			logger.info("Auto Swap: selected {} owned={}", request.weapon, observation?.owned)
			soulcry.selected(request.toSlot)
			autoHeal.selected(request.toSlot)
		}
	}

	internal fun hasPlayerInput(mc: Minecraft): Boolean {
		val options = mc.options
		return options.keyUp.isDown || options.keyDown.isDown || options.keyLeft.isDown ||
			options.keyRight.isDown || options.keyJump.isDown || options.keyShift.isDown ||
			options.keyAttack.isDown || options.keyUse.isDown ||
			(options.keyAttack as KeyMappingAccessor).hydraaddons_clickCount() > 0 ||
			(options.keyUse as KeyMappingAccessor).hydraaddons_clickCount() > 0 ||
			AutoClickerService.isActive(mc, allowAnyWeapon = true)
	}

	private fun isPlayerActive(mc: Minecraft, player: LocalPlayer, nowMs: Long): Boolean =
		activity.isActive(nowMs, hasPlayerInput(mc), player.yRot, player.xRot)

	private inline fun report(input: SlayerSwapTick, manual: Boolean, held: () -> SlayerSwapWeapon?) {
		val observation = input.observation
		val status = when {
			input.encounter == null -> ""
			input.encounter == FOREIGN_ENCOUNTER && observation == null && input.missingOwner == null -> ""
			input.missingOwner != null -> "waiting for label"
			observation == null -> "no confirmed boss"
			observation.phasesConflict -> "conflicting phases"
			else -> observation.phase?.name ?: "unrecognized phase"
		}
		val rawLabel = if (status == "unrecognized phase") observation?.unrecognizedLabel else null
		val escaped = rawLabel?.let(VoidgloomNametag::formatForLog)
		val newLabel = escaped != null && escaped != lastUnrecognizedLabel && unrecognizedLogged < 6
		if (status == lastStatus && !manual && !newLabel) return
		lastStatus = status
		if (status.isEmpty()) return
		if (newLabel) {
			lastUnrecognizedLabel = escaped
			unrecognizedLogged++
		}
		if (escaped != null && newLabel) {
			logger.info("Auto Swap: {} label=\"{}\" held={} manual={} pending={} input={} busy={}",
				status, escaped, held() ?: "other", manual, plan.waiting, input.canSelect, input.busy)
		} else {
			logger.info("Auto Swap: {} held={} manual={} pending={} input={} busy={}",
				status, held() ?: "other", manual, plan.waiting, input.canSelect, input.busy)
		}
	}

	fun beforeAttack(mc: Minecraft): Boolean {
		val player = mc.player ?: return false
		if (!state.enabled || invalidated.get() || !player.isAlive || player.isSpectator ||
			!inputActive(mc) || busy(mc, player) || encounter() == null) return false
		if ((!soulcry.borrowedKatana || autoHeal.active) && autoHeal.beforeAttack(mc)) {
			logger.info("Auto Heal: heal use attempted")
			return true
		}
		if (autoHeal.active) return false
		val retry = soulcry.timer.isRetrying(monotonicMillis())
		val used = soulcry.beforeAttack(mc)
		if (used) {
			if (retry) logger.info("Auto Atomsplit: Soulcry use attempted (retry)")
			else logger.info("Auto Atomsplit: Soulcry use attempted")
		}
		return used
	}

	fun actionBar(message: String) {
		if (!state.enabled || message.isBlank()) return
		val now = monotonicMillis()
		if (state.bool(SlayerAutoSwapModule.AUTO_HEAL)) {
			autoHeal.updateActionBar(message, now)
		}
		if (state.bool(SlayerAutoSwapModule.AUTO_ATOMSPLIT) && soulcry.timer.confirm(message, now)) {
			soulcry.clearCastPos()
			logger.info("Auto Atomsplit: confirmed by action bar")
		}
	}

	fun sound(packet: ClientboundSoundPacket) {
		if (!state.enabled || !state.bool(SlayerAutoSwapModule.AUTO_ATOMSPLIT)) return
		val now = monotonicMillis()
		if (!soulcry.timer.awaiting(now)) return
		val player = Minecraft.getInstance().player ?: return
		val id = packet.sound.value().location().toString()
		val distance = soulcry.soundDistanceSq(player.position(), packet.x, packet.y, packet.z)
		if (soulcry.timer.sound(id, packet.pitch, packet.volume, distance, now)) {
			soulcry.clearCastPos()
			logger.info("Auto Atomsplit: confirmed by sound")
		}
	}

	fun systemMessage(message: String) {
		if (state.enabled && state.bool(SlayerAutoSwapModule.AUTO_ATOMSPLIT) &&
			soulcry.timer.cooldown(message, monotonicMillis())) {
			soulcry.clearCastPos()
			logger.info("Auto Atomsplit: adjusted cooldown from server response")
		}
	}

	fun onUse(mc: Minecraft, hand: InteractionHand, result: InteractionResult, onBlock: Boolean) {
		if (hand != InteractionHand.MAIN_HAND) return
		if (!result.consumesAction() && (onBlock || result != InteractionResult.PASS)) return
		mc.player?.let { soulcry.onUse(it) }
	}

	private fun inputActive(mc: Minecraft): Boolean =
		mc.gameMode != null && !GuiController.isOpen() && mc.gui.screen() == null && mc.gui.overlay() == null &&
			mc.isWindowActive && !mc.isPaused && mc.mouseHandler.isMouseGrabbed

	private fun collectHitTelemetry(mc: Minecraft, bossUuid: UUID?, phase: VoidgloomPhase?, nowMs: Long): HitShieldTelemetry {
		val soulcryActive = !soulcry.timer.ready(nowMs)
		if (bossUuid == null || phase != VoidgloomPhase.HITS || !state.bool(SlayerAutoSwapModule.PREDICT_SWAP)) {
			return HitShieldTelemetry(soulcryActive = soulcryActive)
		}
		val level = mc.level ?: return HitShieldTelemetry(soulcryActive = soulcryActive)
		val boss = level.getEntity(bossUuid) ?: return HitShieldTelemetry(soulcryActive = soulcryActive)
		val bossCenter = boss.boundingBox.center
		val searchBox = boss.boundingBox.inflate(24.0)
		var count = 0
		var flightSumMs = 0.0
		for (arrow in level.getEntitiesOfClass(AbstractArrow::class.java, searchBox)) {
			if (!arrow.isAlive || arrow.isRemoved || arrow.onGround()) continue
			val vel = arrow.deltaMovement
			val speed = vel.length()
			if (speed <= 0.25) continue
			val toBoss = bossCenter.subtract(arrow.position())
			val dist = toBoss.length()
			if (dist < 0.1 || dist > 24.0) continue
			val forward = toBoss.dot(vel) / speed
			if (forward <= 0.0) continue
			if (forward / dist < 0.72) continue
			val closest = arrow.position().add(vel.scale(forward / speed))
			if (closest.distanceToSqr(bossCenter) > 4.84) continue
			count++
			flightSumMs += (dist / speed) * 50.0
		}
		val avgFlightMs = if (count > 0) flightSumMs / count else 0.0
		return HitShieldTelemetry(
			incomingArrows = count,
			avgArrowFlightMs = avgFlightMs,
			soulcryActive = soulcryActive,
		)
	}

	private fun isDrawingSwapWeapon(player: LocalPlayer): Boolean {
		if (!player.isUsingItem) return false
		val weapon = SlayerSwapHotbar.weaponFor(player.useItem) ?: return false
		return weapon == SlayerSwapWeapon.TERMINATOR || (weapon == SlayerSwapWeapon.ATOMSPLIT && soulcry.borrowedKatana)
	}

	private fun busy(mc: Minecraft, player: LocalPlayer): Boolean =
		(player.isUsingItem && !isDrawingSwapWeapon(player)) || mc.gameMode?.isDestroying == true
}
