package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.combat.AutoClickerService
import com.hydraaddons.gui.GuiController
import com.hydraaddons.mixin.KeyMappingAccessor
import com.hydraaddons.ModuleRegistry
import com.hydraaddons.slayer.SlayerEncounterService
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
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
	private val logger = LoggerFactory.getLogger("hydraaddons")
	private var lastStatus = ""
	private var lastUnrecognizedLabel = ""
	private var unrecognizedLogged = 0
	private var lastHealMs = Long.MIN_VALUE
	private var actionBarLogged = 0
	private var lastSoulcryActionBar = ""
	private var soundLogged = 0
	private var healMsgLogged = 0
	private var healActionBarLogged = 0
	private var lastHealActionBar = ""
	private var useLogged = 0
	private var lastSelectedOwned = false
	private var lastLaserActive = false
	private val invalidated = AtomicBoolean()

	init {
		soulcry = SoulcryController(state, plan) { autoHeal.selected(it) }
		autoHeal = AutoHealController(state, plan) { soulcry.selected(it) }
	}

	val trackedBoss: UUID? get() = plan.boss ?: soulcry.trackedBoss ?: autoHeal.trackedBoss
	val isHealing: Boolean get() = state.enabled && autoHeal.active

	fun allowsOtherBosses(): Boolean = state.enabled && state.bool(SlayerAutoSwapModule.OTHER_BOSSES)

	fun encounter(): Long? {
		if (!state.enabled) return null
		return SlayerEncounterService.voidgloom() ?: if (allowsOtherBosses()) FOREIGN_ENCOUNTER else null
	}

	fun clear() {
		lastStatus = ""
		lastUnrecognizedLabel = ""
		unrecognizedLogged = 0
		lastHealMs = Long.MIN_VALUE
		actionBarLogged = 0
		lastSoulcryActionBar = ""
		soundLogged = 0
		healMsgLogged = 0
		healActionBarLogged = 0
		lastHealActionBar = ""
		useLogged = 0
		lastSelectedOwned = false
		lastLaserActive = false
		activity.clear()
		plan.clear()
		soulcry.clear()
		autoHeal.clear()
		SlayerSwapHotbar.clear()
		invalidated.set(false)
	}

	fun cancelPending() {
		invalidated.set(true)
	}

	fun tick(mc: Minecraft, encounter: Long?, observation: VoidgloomObservation?, missingOwner: UUID? = null, laserActive: Boolean = false) {
		val player = mc.player ?: return clear()
		if (!state.enabled || mc.level == null || !player.isAlive || player.isSpectator) return clear()
		val interrupted = invalidated.getAndSet(false)
		if (interrupted) plan.cancelPending()
		if (laserActive != lastLaserActive) {
			lastLaserActive = laserActive
			if (state.bool(SlayerAutoSwapModule.AUTO_HEAL) && (laserActive || state.bool(SlayerAutoSwapModule.HEAL_LASER_ONLY))) {
				logger.info("Auto Heal: laserPhase={}", laserActive)
			}
		}
		if (observation != null) lastSelectedOwned = observation.owned
		else if (missingOwner == null) lastSelectedOwned = false
		val ownEncounter = encounter != null && encounter != FOREIGN_ENCOUNTER
		val hasTarget = observation != null || missingOwner != null
		val effectiveOwned = observation?.owned == true || (observation == null && missingOwner != null && lastSelectedOwned)
		val targetEncounter = if (ownEncounter || hasTarget) encounter else null
		val featureAllowed = effectiveOwned || state.bool(SlayerAutoSwapModule.OTHER_BOSSES)
		val targetUuid = observation?.uuid ?: missingOwner
		val nowMs = monotonicMillis()
		val canInput = !interrupted && inputActive(mc)
		val playerActive = canInput && isPlayerActive(mc, player, nowMs)
		val inActionRange = targetUuid != null &&
			(mc.level?.getEntity(targetUuid)?.distanceToSqr(player) ?: Double.POSITIVE_INFINITY) <=
			SlayerAutoSwapModule.ACTION_RADIUS_SQUARED
		val actionAllowed = playerActive && inActionRange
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
		autoHeal.observe(healInput, inventory, laserActive)
		val afterSlot = inventory.selectedSlot
		val soulcryInput = healInput.copy(selectedSlot = afterSlot)
		soulcry.observe(soulcryInput, inventory, allowActions = actionAllowed)
		val finalSlot = inventory.selectedSlot
		val swapInput = healInput.copy(
			selectedSlot = finalSlot,
			canSelect = healInput.canSelect && actionAllowed,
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

	private fun isPlayerActive(mc: Minecraft, player: LocalPlayer, nowMs: Long): Boolean {
		val options = mc.options
		val pressed = options.keyUp.isDown || options.keyDown.isDown || options.keyLeft.isDown ||
			options.keyRight.isDown || options.keyJump.isDown || options.keyShift.isDown ||
			options.keyAttack.isDown || options.keyUse.isDown ||
			(options.keyAttack as KeyMappingAccessor).hydraaddons_clickCount() > 0 ||
			(options.keyUse as KeyMappingAccessor).hydraaddons_clickCount() > 0 ||
			AutoClickerService.isActive(mc, allowAnyWeapon = true)
		return activity.isActive(nowMs, pressed, player.yRot, player.xRot)
	}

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
		if (autoHeal.beforeAttack(mc)) {
			lastHealMs = monotonicMillis()
			logger.info("Auto Heal: heal use attempted")
			return true
		}
		if (autoHeal.active) return false
		val used = soulcry.beforeAttack(mc)
		if (used) {
			logger.info("Auto Atomsplit: Soulcry use attempted slot={} borrowed={} hit={} phase={}",
				player.inventory.selectedSlot, soulcry.borrowedKatana, mc.hitResult?.type, soulcry.currentPhase)
		}
		return used
	}

	fun actionBar(message: String, fromOverlay: Boolean = false) {
		if (!state.enabled || message.isBlank()) return
		val now = monotonicMillis()
		if (state.bool(SlayerAutoSwapModule.AUTO_ATOMSPLIT)) {
			if (soulcry.timer.confirm(message, now)) {
				logger.info("Auto Atomsplit: confirmed by action bar overlay={}", fromOverlay)
			} else if (soulcry.timer.awaiting(now) && actionBarLogged < 4) {
				val escaped = VoidgloomNametag.formatForLog(message)
				if (escaped != lastSoulcryActionBar) {
					lastSoulcryActionBar = escaped
					actionBarLogged++
					logger.info("Auto Atomsplit: unmatched actionBar overlay={} text=\"{}\"", fromOverlay, escaped)
				}
			}
		}
		if (state.bool(SlayerAutoSwapModule.AUTO_HEAL) && healActionBarLogged < 8 &&
			(autoHeal.active || now - lastHealMs in 0L..2000L)) {
			val escaped = VoidgloomNametag.formatForLog(message)
			if (escaped != lastHealActionBar) {
				lastHealActionBar = escaped
				healActionBarLogged++
				logger.info("Auto Heal: actionBar overlay={} text=\"{}\"", fromOverlay, escaped)
			}
		}
	}

	fun sound(packet: ClientboundSoundPacket) {
		if (!state.enabled || !state.bool(SlayerAutoSwapModule.AUTO_ATOMSPLIT)) return
		val now = monotonicMillis()
		if (!soulcry.timer.awaiting(now)) return
		val player = Minecraft.getInstance().player ?: return
		val id = packet.sound.value().location().toString()
		val distance = player.distanceToSqr(packet.x, packet.y, packet.z)
		if (soulcry.timer.sound(id, packet.pitch, packet.volume, distance, now)) {
			logger.info("Auto Atomsplit: confirmed by sound")
		} else if (soundLogged < 4 && (id.contains("ghast", ignoreCase = true) ||
			id.contains("wither", ignoreCase = true) || id.contains("soul", ignoreCase = true))) {
			soundLogged++
			logger.info("Auto Atomsplit: unmatched sound id={} pitch={} vol={} distSq={}",
				id, packet.pitch, packet.volume, "%.2f".format(distance))
		}
	}

	fun systemMessage(message: String) {
		if (!state.enabled) return
		val now = monotonicMillis()
		if (state.bool(SlayerAutoSwapModule.AUTO_ATOMSPLIT) && soulcry.timer.cooldown(message, now)) {
			logger.info("Auto Atomsplit: adjusted cooldown from server response msg=\"{}\"",
				VoidgloomNametag.formatForLog(message))
		}
		if (state.bool(SlayerAutoSwapModule.AUTO_HEAL) && healMsgLogged < 4 &&
			(autoHeal.active || now - lastHealMs in 0L..1500L) &&
			(message.contains("charge", ignoreCase = true) ||
				message.contains("vitality", ignoreCase = true) ||
				message.contains("mana", ignoreCase = true))) {
			healMsgLogged++
			logger.info("Auto Heal: server msg=\"{}\"", VoidgloomNametag.formatForLog(message))
		}
	}

	fun onUse(mc: Minecraft, hand: InteractionHand, result: InteractionResult, onBlock: Boolean) {
		if (hand != InteractionHand.MAIN_HAND) return
		if (!result.consumesAction() && (onBlock || result != InteractionResult.PASS)) return
		val player = mc.player ?: return
		if (state.enabled && state.bool(SlayerAutoSwapModule.AUTO_ATOMSPLIT) && !soulcry.isCasting &&
			encounter() != null && useLogged < 8 &&
			SlayerSwapHotbar.weaponAt(player.inventory, player.inventory.selectedSlot) == SlayerSwapWeapon.ATOMSPLIT) {
			useLogged++
			logger.info("Auto Atomsplit: item use onBlock={} result={} hit={}", onBlock, result, mc.hitResult?.type)
		}
		soulcry.onUse(player.inventory)
	}

	private fun inputActive(mc: Minecraft): Boolean =
		mc.gameMode != null && !GuiController.isOpen() && mc.gui.screen() == null && mc.gui.overlay() == null &&
			mc.isWindowActive && !mc.isPaused && mc.mouseHandler.isMouseGrabbed

	private fun busy(mc: Minecraft, player: LocalPlayer): Boolean =
		player.isUsingItem || mc.gameMode?.isDestroying == true
}
