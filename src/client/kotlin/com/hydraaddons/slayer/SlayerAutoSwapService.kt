package com.hydraaddons.slayer

import com.hydraaddons.gui.GuiController
import com.hydraaddons.module.ModuleRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import org.slf4j.LoggerFactory
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

object SlayerAutoSwapService {
	private val state = requireNotNull(ModuleRegistry.state(SlayerAutoSwapModule.ID))
	private val plan = SlayerSwapPlan()
	private val soulcry = SoulcryController(state, plan)
	private val logger = LoggerFactory.getLogger("hydraaddons")
	private var lastStatus = ""
	private val invalidated = AtomicBoolean()

	val trackedBoss: UUID? get() = plan.boss

	fun encounter(): Long? = if (state.enabled) SlayerFocusService.voidgloomEncounter() else null

	fun clear() {
		lastStatus = ""
		plan.clear()
		soulcry.clear()
		invalidated.set(false)
	}

	fun cancelPending() {
		invalidated.set(true)
	}

	fun tick(mc: Minecraft, encounter: Long?, observation: VoidgloomObservation?, missingOwner: UUID? = null) {
		val player = mc.player ?: return clear()
		if (!state.enabled || mc.level == null || !player.isAlive || player.isSpectator) return clear()
		val interrupted = invalidated.getAndSet(false)
		if (interrupted) plan.cancelPending()
		val inventory = player.inventory
		val input = SlayerSwapTick(
			encounter = encounter,
			observation = observation,
			selectedSlot = inventory.selectedSlot,
			canSelect = !interrupted && inputActive(mc),
			busy = busy(mc, player),
			missingOwner = missingOwner,
			nowMs = System.nanoTime() / 1_000_000L,
			delayMs = state.range(SlayerAutoSwapModule.DELAY_MS),
		)
		val manual = plan.manuallyChanged(input.selectedSlot)
		soulcry.observe(input)
		val request = plan.update(input, { range -> Random.nextInt(range.first, range.last + 1) }) {
			SlayerSwapHotbar.weaponAt(inventory, it)
		}
		report(input, manual) { SlayerSwapHotbar.weaponAt(inventory, input.selectedSlot) }
		if (request == null) return
		if (invalidated.get() || !state.enabled || mc.player !== player || !inputActive(mc)) {
			plan.cancelPending()
			return
		}
		if (!busy(mc, player) && SlayerSwapHotbar.apply(inventory, request)) {
			plan.applied(request)
			logger.info("Auto Swap: selected {}", request.weapon)
			soulcry.selected(request.toSlot)
		}
	}

	private inline fun report(input: SlayerSwapTick, manual: Boolean, held: () -> SlayerSwapWeapon?) {
		val observation = input.observation
		val status = when {
			input.encounter == null -> ""
			input.missingOwner != null -> "waiting for label"
			observation == null -> "no confirmed boss"
			observation.phasesConflict -> "conflicting phases"
			else -> observation.phase?.name ?: "unrecognized phase"
		}
		if (status == lastStatus && !manual) return
		lastStatus = status
		if (status.isEmpty()) return
		logger.info("Auto Swap: {} held={} manual={} pending={} input={} busy={}",
			status, held() ?: "other", manual, plan.waiting, input.canSelect, input.busy)
	}

	fun beforeAttack(mc: Minecraft): Boolean {
		val player = mc.player ?: return false
		if (!state.enabled || invalidated.get() || !player.isAlive || player.isSpectator ||
			!inputActive(mc) || busy(mc, player) || encounter() == null) return false
		val used = soulcry.beforeAttack(mc)
		if (used) logger.info("Auto Atomsplit: Soulcry use attempted")
		return used
	}

	fun actionBar(message: String) {
		if (state.enabled && soulcry.timer.confirm(message, System.nanoTime() / 1_000_000L)) {
			logger.info("Auto Atomsplit: confirmed by action bar")
		}
	}

	fun sound(packet: ClientboundSoundPacket) {
		if (!state.enabled || !state.bool(SlayerAutoSwapModule.AUTO_ATOMSPLIT)) return
		val now = System.nanoTime() / 1_000_000L
		if (!soulcry.timer.awaiting(now)) return
		val player = Minecraft.getInstance().player ?: return
		val id = packet.sound.value().location().toString()
		val distance = player.distanceToSqr(packet.x, packet.y, packet.z)
		if (soulcry.timer.sound(id, packet.pitch, packet.volume, distance, now)) {
			logger.info("Auto Atomsplit: confirmed by sound")
		}
	}

	fun systemMessage(message: String) {
		if (state.enabled && state.bool(SlayerAutoSwapModule.AUTO_ATOMSPLIT) && soulcry.timer.cooldown(message, System.nanoTime() / 1_000_000L)) {
			logger.info("Auto Atomsplit: adjusted cooldown from server response")
		}
	}

	fun onUse(mc: Minecraft) {
		mc.player?.let { soulcry.onUse(it.inventory) }
	}

	private fun inputActive(mc: Minecraft): Boolean =
		mc.gameMode != null && !GuiController.isOpen() && mc.gui.screen() == null && mc.gui.overlay() == null &&
			mc.isWindowActive && !mc.isPaused && mc.mouseHandler.isMouseGrabbed

	private fun busy(mc: Minecraft, player: LocalPlayer): Boolean =
		player.isUsingItem || mc.gameMode?.isDestroying == true
}
