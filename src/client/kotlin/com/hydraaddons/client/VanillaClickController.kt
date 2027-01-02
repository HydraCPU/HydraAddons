package com.hydraaddons.client

import com.hydraaddons.combat.AutoClickerService
import com.hydraaddons.dungeon.f7.ArrowAlignService
import com.hydraaddons.dungeon.f7.LightsDeviceService
import com.hydraaddons.dungeon.f7.SimonSaysService
import com.hydraaddons.gui.GuiController
import com.hydraaddons.gui.UiErrors
import com.hydraaddons.mixin.KeyMappingAccessor
import com.hydraaddons.mixin.MinecraftInvoker
import com.hydraaddons.slayer.voidgloom.BeaconAssistService
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapService
import com.hydraaddons.util.VanillaClickButton
import com.hydraaddons.util.VanillaClickQueue
import com.hydraaddons.util.VanillaClickSource
import com.hydraaddons.util.monotonicMillis
import net.minecraft.client.Minecraft
import java.util.EnumMap

object VanillaClickController {
	private class Callbacks(
		val validate: (Minecraft) -> Boolean,
		val onDrop: (() -> Unit)?,
	)

	private val queue = VanillaClickQueue()
	private val callbacks = EnumMap<VanillaClickSource, Callbacks>(VanillaClickSource::class.java)

	fun hasPending(source: VanillaClickSource): Boolean = queue.hasPending(source)

	fun request(
		source: VanillaClickSource,
		button: VanillaClickButton,
		ttlMs: Long = 350L,
		validate: (Minecraft) -> Boolean = { true },
		onDrop: (() -> Unit)? = null,
	): Boolean {
		val now = monotonicMillis()
		expireStale(now)
		val added = queue.enqueue(source, button, now, ttlMs)
		if (added) {
			callbacks[source] = Callbacks(validate, onDrop)
		}
		return added
	}

	fun cancel(source: VanillaClickSource, notifyDrop: Boolean = false) {
		val removed = queue.cancel(source)
		val cb = callbacks.remove(source)
		if (removed && notifyDrop) {
			cb?.onDrop?.invoke()
		}
	}

	fun clear(notifyDrops: Boolean = false) {
		val dropped = if (notifyDrops) callbacks.values.mapNotNull { it.onDrop } else emptyList()
		queue.clear()
		callbacks.clear()
		for (drop in dropped) {
			try {
				drop()
			} catch (error: RuntimeException) {
				UiErrors.report("vanilla click drop", error)
			}
		}
	}

	fun expireStale(nowMs: Long = monotonicMillis()) {
		val expired = queue.expire(nowMs)
		for (source in expired) {
			val cb = callbacks.remove(source)
			try {
				cb?.onDrop?.invoke()
			} catch (error: RuntimeException) {
				UiErrors.report("vanilla click expire", error)
			}
		}
	}

	fun onHandleKeybinds(mc: Minecraft) {
		val now = monotonicMillis()
		expireStale(now)
		if (dispatchQueued(mc, now)) return

		var handled = false
		try {
			handled = SlayerAutoSwapService.beforeAttack(mc)
		} catch (error: RuntimeException) {
			UiErrors.report("soulcry attack", error)
		} catch (error: LinkageError) {
			UiErrors.report("soulcry attack", error)
		}
		if (!handled) {
			try {
				handled = BeaconAssistService.beforeAttack(mc)
			} catch (error: RuntimeException) {
				UiErrors.report("beacon attack", error)
			} catch (error: LinkageError) {
				UiErrors.report("beacon attack", error)
			}
		}
		if (!handled) {
			try {
				handled = SimonSaysService.beforeAttack(mc)
			} catch (error: RuntimeException) {
				UiErrors.report("simon says click", error)
			} catch (error: LinkageError) {
				UiErrors.report("simon says click", error)
			}
		}
		if (!handled) {
			try {
				handled = LightsDeviceService.beforeAttack(mc)
			} catch (error: RuntimeException) {
				UiErrors.report("lights device trigger", error)
			} catch (error: LinkageError) {
				UiErrors.report("lights device trigger", error)
			}
		}
		if (!handled) {
			try {
				handled = ArrowAlignService.beforeAttack(mc)
			} catch (error: RuntimeException) {
				UiErrors.report("arrow align trigger", error)
			} catch (error: LinkageError) {
				UiErrors.report("arrow align trigger", error)
			}
		}
		if (!handled) {
			try {
				AutoClickerService.queueClick(mc)
			} catch (error: RuntimeException) {
				UiErrors.report("auto clicker attack", error)
			} catch (error: LinkageError) {
				UiErrors.report("auto clicker attack", error)
			}
		}
	}

	fun queueKeybindClick(
		mc: Minecraft,
		button: VanillaClickButton,
		repick: Boolean = true,
	): Boolean {
		if (!canVanillaInteract(mc)) return false
		val player = mc.player ?: return false
		val mode = mc.gameMode ?: return false
		if (player.isUsingItem || player.isHandsBusy || mode.isDestroying) return false
		val primaryKey = if (button == VanillaClickButton.RIGHT) mc.options.keyUse else mc.options.keyAttack
		val otherKey = if (button == VanillaClickButton.RIGHT) mc.options.keyAttack else mc.options.keyUse
		if ((otherKey as KeyMappingAccessor).hydraaddons_clickCount() > 0) return false
		if (repick) {
			(mc as MinecraftInvoker).hydraaddons_pick(1.0f)
		}
		val accessor = primaryKey as KeyMappingAccessor
		if (accessor.hydraaddons_clickCount() <= 0) {
			accessor.hydraaddons_setClickCount(1)
		}
		return true
	}

	fun canVanillaInteract(mc: Minecraft): Boolean {
		val player = mc.player ?: return false
		return mc.level != null && mc.gameMode != null && player.isAlive && !player.isSpectator &&
			!GuiController.isOpen() && mc.gui.screen() == null && mc.gui.overlay() == null &&
			mc.isWindowActive && !mc.isPaused && mc.mouseHandler.isMouseGrabbed
	}

	private fun dispatchQueued(mc: Minecraft, now: Long): Boolean {
		while (true) {
			val next = queue.peekHighest(now) ?: return false
			if (!canVanillaInteract(mc)) {
				clear(notifyDrops = true)
				return false
			}
			val cb = callbacks[next.source]
			val valid = try {
				cb?.validate?.invoke(mc) ?: true
			} catch (error: RuntimeException) {
				UiErrors.report("vanilla click validate", error)
				false
			}
			if (!valid) {
				queue.consume(next.source)
				callbacks.remove(next.source)
				try {
					cb?.onDrop?.invoke()
				} catch (error: RuntimeException) {
					UiErrors.report("vanilla click drop", error)
				}
				continue
			}
			val player = mc.player ?: return false
			val mode = mc.gameMode ?: return false
			if (player.isUsingItem || player.isHandsBusy || mode.isDestroying) {
				return true
			}
			val otherKey = if (next.button == VanillaClickButton.RIGHT) mc.options.keyAttack else mc.options.keyUse
			if ((otherKey as KeyMappingAccessor).hydraaddons_clickCount() > 0) {
				return true
			}
			queue.consume(next.source)
			callbacks.remove(next.source)
			return queueKeybindClick(mc, next.button, repick = true)
		}
	}
}
