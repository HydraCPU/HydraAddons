package com.hydraaddons.slayer

import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.decoration.ArmorStand
import java.util.UUID

object SlayerTracker {
	private val empty = SlayerSnapshot()
	@Volatile var snapshot = empty
		private set

	fun clear() {
		snapshot = empty
		SlayerFocusService.clear()
	}

	fun tick(mc: Minecraft) {
		snapshot = empty
		val focus = SlayerFocusService.settings()
		val esp = SlayerEspService.settings()
		if (focus == null && esp == null) return
		val level = mc.level ?: return
		val player = mc.player ?: return
		if (!player.isAlive) return clear()
		val targets = mutableMapOf<Int, UUID>()
		val roles = mutableMapOf<Int, SlayerRole>()
		val nearby = mutableListOf<SlayerTarget>()
		for (mob in level.entitiesForRendering()) {
			if (mob !is Mob || !mob.isAlive) continue
			val close = focus != null && mob.distanceToSqr(player) <= SlayerVisibilityPolicy.RADIUS_SQUARED
			if (!close && esp == null) continue
			val target = resolve(level, mob)
			if (target.role == SlayerRole.OTHER) continue
			if (esp != null && SlayerEspPolicy.shouldHighlight(target.role, esp)) targets[mob.id] = mob.uuid
			if (!close) continue
			for (offset in 0..target.standCount) roles[mob.id + offset] = target.role
			if (target.role == SlayerRole.BOSS) nearby.add(target)
		}
		val hidden = if (focus != null) {
			SlayerFocusService.hidden(level, player, roles, nearby, focus)
		} else emptySet()
		snapshot = SlayerSnapshot(targets, hidden)
	}

	private fun resolve(level: ClientLevel, mob: Mob): SlayerTarget =
		SlayerEntityResolver.resolve(mob.id, mob.customName?.string) lookup@{ id ->
			val stand = level.getEntity(id) as? ArmorStand ?: return@lookup null
			if (!SlayerEntityResolver.inColumn(stand.x - mob.x, stand.y - mob.y, stand.z - mob.z, mob.bbHeight.toDouble())) {
				return@lookup null
			}
			stand.customName?.string.orEmpty()
		}
}
