package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.util.skyBlockItemId
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import kotlin.math.roundToInt

object AutoGfsService {
	private val state = requireNotNull(ModuleRegistry.state(AutoGfsModule.ID))
	private val tracker = AutoGfsTracker()
	private var lastCheckMs = 0L
	private var pyDone = false

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		tracker.reset()
		lastCheckMs = 0L
		pyDone = false
	}

	fun onChat(mc: Minecraft, content: Component) {
		val text = content.string
		if (text.contains("Mort: Here, I found this map")) {
			reset()
			return
		}
		tracker.onChat(text)
		if (!state.enabled || !DungeonMapService.inDungeon) return
		val floor = DungeonMapService.stats?.floor ?: return
		if (floor != DungeonFloor.M7) return
		val player = mc.player ?: return
		val cls = DungeonMapService.playerClass(player.gameProfile.name())
		val shouldRefill = AutoGfsLogic.shouldRefillM7Twilight(
			dungeonClass = cls,
			rawMessage = text,
			py = state.bool(AutoGfsModule.REFILL_TWILIGHT_PY),
			core = state.bool(AutoGfsModule.REFILL_TWILIGHT_CORE),
			p5 = state.bool(AutoGfsModule.REFILL_TWILIGHT_P5),
			pyDone = pyDone,
		)
		if (AutoGfsLogic.isPyCue(text)) pyDone = true
		if (shouldRefill && !tracker.isEmptySack("twilight_arrow_poison")) {
			mc.connection?.sendCommand("gfs twilight_arrow_poison 64")
		}
	}

	fun tick(mc: Minecraft) {
		if (!state.enabled || !DungeonMapService.inDungeon) return
		val player = mc.player ?: return
		if (mc.gui.screen() != null) return
		val intervalMs = (state.number(AutoGfsModule.TIMER_SECONDS) * 1000.0).roundToInt().coerceIn(1000, 15_000).toLong()
		val now = monotonicMillis()
		if (now - lastCheckMs < intervalMs) return
		lastCheckMs = now

		var pearls = 0
		var tnt = 0
		var jerry = 0
		var leaps = 0
		var twilight = 0
		val inv = player.inventory
		for (i in 0 until inv.containerSize) {
			val stack = inv.getItem(i)
			if (stack.isEmpty) continue
			when (skyBlockItemId(stack.get(DataComponents.CUSTOM_DATA))) {
				"ENDER_PEARL" -> pearls += stack.count
				"SUPERBOOM_TNT" -> tnt += stack.count
				"INFLATABLE_JERRY" -> jerry += stack.count
				"SPIRIT_LEAP" -> leaps += stack.count
				"TWILIGHT_ARROW_POISON" -> twilight += stack.count
			}
		}

		val isMage = DungeonMapService.playerClass(player.gameProfile.name()) == DungeonClass.MAGE
		val cmd = tracker.nextRefillCommand(
			pearls = pearls,
			tnt = tnt,
			jerry = jerry,
			leaps = leaps,
			twilight = twilight,
			refillPearl = state.bool(AutoGfsModule.REFILL_PEARL),
			refillTnt = state.bool(AutoGfsModule.REFILL_TNT),
			refillJerry = state.bool(AutoGfsModule.REFILL_JERRY),
			refillLeaps = state.bool(AutoGfsModule.REFILL_LEAPS),
			refillTwilightMage = isMage && state.bool(AutoGfsModule.REFILL_TWILIGHT_MAGE),
		)
		if (cmd != null) {
			mc.connection?.sendCommand(cmd)
		}
	}
}
