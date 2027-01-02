package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.util.skyBlockItemId
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.level.block.entity.SkullBlockEntity

object BreakerHelperService {
	private val state = requireNotNull(ModuleRegistry.state(BreakerHelperModule.ID))
	private val charges = BreakerChargeTracker()

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		charges.reset()
	}

	fun onStartDestroyBlock(mc: Minecraft, pos: BlockPos): Boolean {
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) return false
		val player = mc.player ?: return false
		val level = mc.level ?: return false
		val held = player.mainHandItem
		val itemId = skyBlockItemId(held.get(DataComponents.CUSTOM_DATA))
		if (!BreakerHelperLogic.DUNGEONBREAKER_ID.equals(itemId, ignoreCase = true)) return false

		val blockState = level.getBlockState(pos)
		val blockPath = BuiltInRegistries.BLOCK.getKey(blockState.block).path
		val skullId = if (blockPath == "player_head" || blockPath == "player_wall_head") {
			(level.getBlockEntity(pos) as? SkullBlockEntity)?.ownerProfile?.partialProfile()?.id()?.toString()
		} else null

		if (state.bool(BreakerHelperModule.PREVENT_SECRET_MINE) &&
			BreakerHelperLogic.isSecretProtectedBlock(blockPath, false, skullId)) {
			return true
		}

		if (!BreakerHelperLogic.consumesCharge(blockPath, false, skullId)) return false

		val now = monotonicMillis()
		val loreLines = held.get(DataComponents.LORE)?.lines()?.map { it.string }.orEmpty()
		BreakerHelperLogic.parseItemCharges(loreLines)?.let { reported ->
			charges.syncFromLore(reported, now)
		}
		if (state.bool(BreakerHelperModule.PREVENT_NO_CHARGES) && charges.charges(now) <= 0) {
			return true
		}

		charges.consume(now)
		if (state.bool(BreakerHelperModule.CUSTOM_SOUND)) {
			player.playSound(SoundEvents.STONE_BREAK, 0.7f, 1.25f)
		}
		return false
	}
}
