package com.hydraaddons.combat

import com.hydraaddons.client.VanillaClickController
import com.hydraaddons.util.VanillaClickButton
import com.hydraaddons.util.skyBlockItemId
import com.hydraaddons.combat.AutoClickerModule as Clicker
import com.hydraaddons.gui.GuiController
import com.hydraaddons.gui.MouseBinding
import com.hydraaddons.mixin.KeyMappingAccessor
import com.hydraaddons.mixin.MinecraftInvoker
import com.hydraaddons.ModuleRegistry
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapService
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.Minecraft
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.phys.HitResult
import org.lwjgl.glfw.GLFW

object AutoClickerService {
	private val state = requireNotNull(ModuleRegistry.state(Clicker.ID))
	private val schedule = ClickSchedule()
	private var player: LocalPlayer? = null
	private var level: ClientLevel? = null
	private var heldKey: InputConstants.Key? = null
	private var repeating = false
	private var lastData: CustomData? = null
	private var lastId = ""

	fun onBinding(key: InputConstants.Key, pressed: Boolean) {
		if (!pressed) {
			if (heldKey == key) stop()
			return
		}
		if (!state.enabled || state.int(Clicker.MODE) != Clicker.HOLD || schedule.active) return
		val mc = Minecraft.getInstance()
		if (!canRun(mc) || !mc.options.keyAttack.matches(key)) return
		player = mc.player
		level = mc.level
		heldKey = key
		schedule.startHold(System.nanoTime(), state.range(Clicker.HOLD_MS))
	}

	fun onKey(event: KeyEvent, action: Int): Boolean {
		if (!state.enabled) return false
		if (state.int(Clicker.MODE) == Clicker.HOLD) {
			return action == GLFW.GLFW_REPEAT && heldKey != null && heldKey == InputConstants.getKey(event)
		}
		return onToggleKey(event.input(), action)
	}

	fun onMouseButton(button: Int, action: Int): Boolean {
		if (!state.enabled || state.int(Clicker.MODE) != Clicker.TOGGLE) return false
		return onToggleKey(MouseBinding.key(button), action)
	}

	private fun onToggleKey(key: Int, action: Int): Boolean {
		if (key <= 0 || key != state.int(Clicker.KEY) || action == GLFW.GLFW_RELEASE) return false
		val mc = Minecraft.getInstance()
		if (!canRun(mc)) return false
		if (action == GLFW.GLFW_PRESS) {
			if (schedule.active) {
				stop()
			} else {
				player = mc.player
				level = mc.level
				schedule.toggle(System.nanoTime())
			}
		}
		return true
	}

	fun tick(mc: Minecraft) {
		if (!schedule.active) return
		val key = heldKey
		if (!canRun(mc) || player !== mc.player || level !== mc.level ||
			(key == null) != (state.int(Clicker.MODE) == Clicker.TOGGLE) ||
			(key != null && (!mc.options.keyAttack.isDown || !mc.options.keyAttack.matches(key)))) {
			stop()
		}
	}

	private fun isPaused() = SlayerAutoSwapService.isHealing

	fun isActive(mc: Minecraft, allowAnyWeapon: Boolean = false): Boolean =
		schedule.active && !isPaused() && player === mc.player && level === mc.level && canRun(mc) &&
			(heldKey == null || mc.options.keyAttack.isDown) && canRepeat(mc, allowAnyWeapon)

	fun queueClick(mc: Minecraft) {
		if (!schedule.active) return
		tick(mc)
		if (!schedule.active || isPaused()) return
		val now = System.nanoTime()
		if (!schedule.due(now)) return
		val local = mc.player ?: return
		val mode = mc.gameMode ?: return
		if (local.isUsingItem || mode.isDestroying || !Clicker.allowsItem(itemId(local), state.bool(Clicker.TERMINATOR))) return
		(mc as MinecraftInvoker).hydraaddons_pick(1.0f)
		if (!canRepeat(mc)) return
		val attack = mc.options.keyAttack as KeyMappingAccessor
		if (schedule.take(now, state.range(Clicker.CPS), state.bool(Clicker.GAUSSIAN), attack.hydraaddons_clickCount() > 0)) {
			VanillaClickController.queueKeybindClick(mc, VanillaClickButton.LEFT, repick = false)
		}
		repeating = heldKey != null
	}

	fun suppressHeldAttack(mc: Minecraft) = (schedule.active && isPaused()) || (repeating && canRepeat(mc))

	private fun canRun(mc: Minecraft): Boolean {
		val local = mc.player ?: return false
		return state.enabled && mc.level != null && mc.gameMode != null && local.isAlive && !local.isSpectator &&
			!GuiController.isOpen() && mc.gui.screen() == null && mc.gui.overlay() == null &&
			mc.isWindowActive && !mc.isPaused && mc.mouseHandler.isMouseGrabbed && !mc.options.keyAttack.isUnbound
	}

	private fun itemId(local: LocalPlayer): String {
		val data = local.mainHandItem.get(DataComponents.CUSTOM_DATA)
		if (lastData !== data) {
			lastData = data
			lastId = skyBlockItemId(data).orEmpty()
		}
		return lastId
	}

	private fun canRepeat(mc: Minecraft, allowAnyWeapon: Boolean = false): Boolean {
		val local = mc.player ?: return false
		val mode = mc.gameMode ?: return false
		val hit = mc.hitResult ?: return false
		return if (allowAnyWeapon) {
			hit.type != HitResult.Type.BLOCK && !local.isUsingItem && !mode.isDestroying
		} else {
			Clicker.canRepeat(hit.type != HitResult.Type.BLOCK, local.isUsingItem, mode.isDestroying,
				itemId(local), state.bool(Clicker.TERMINATOR))
		}
	}

	fun stop() {
		schedule.stop()
		player = null
		level = null
		heldKey = null
		repeating = false
		lastData = null
		lastId = ""
	}
}
