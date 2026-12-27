package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import net.minecraft.network.chat.Component

object BossbarHealthService {
	private val state = requireNotNull(ModuleRegistry.state(BossbarHealthModule.ID))

	fun isEnabled(): Boolean = state.enabled

	fun shouldHideBar(): Boolean =
		state.enabled && state.bool(BossbarHealthModule.HIDE_BAR) && DungeonMapService.inDungeon

	fun formatName(original: Component, progress: Float): Component {
		if (!state.enabled || !DungeonMapService.inDungeon) return original
		val floor = DungeonMapService.stats?.floor ?: DungeonFloor.ENTRANCE
		val maxHp = BossbarHealthLogic.maxHealth(
			cleanName = original.string,
			floorNumber = floor.number,
			isMaster = floor.isMaster,
			watcher = state.bool(BossbarHealthModule.WATCHER),
			thorn = state.bool(BossbarHealthModule.THORN),
			withers = state.bool(BossbarHealthModule.WITHERS),
		) ?: return original
		val current = (maxHp * progress.coerceIn(0f, 1f))
		val suffix = " §c(${BossbarHealthLogic.formatHealth(current)}/${BossbarHealthLogic.formatHealth(maxHp)})"
		return original.copy().append(Component.literal(suffix))
	}
}
