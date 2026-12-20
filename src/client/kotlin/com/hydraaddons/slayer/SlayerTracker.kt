package com.hydraaddons.slayer

import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.RemotePlayer
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.animal.wolf.Wolf
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.monster.Guardian
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin
import java.util.UUID

object SlayerTracker {
	private val empty = SlayerSnapshot()
	@Volatile var snapshot = empty
		private set

	fun clear() {
		snapshot = empty
		SlayerFocusService.clear()
		SlayerAlertsService.clear()
	}

	fun tick(mc: Minecraft) {
		snapshot = empty
		val focus = SlayerFocusService.beginTick()
		val esp = SlayerEspService.settings()
		if (focus == null && esp == null) return
		val level = mc.level ?: return
		val player = mc.player ?: return
		if (!player.isAlive) return clear()
		val targets = mutableMapOf<Int, UUID>()
		val roles = mutableMapOf<Int, SlayerRole>()
		val nearby = mutableListOf<SlayerTarget>()
		for (mob in level.entitiesForRendering()) {
			if (mob !is LivingEntity || (mob !is Mob && mob !is RemotePlayer)) continue
			if (!mob.isAlive) continue
			if (focus != null) trackMechanic(focus, mob)
			val close = focus != null && mob.distanceToSqr(player) <= SlayerVisibilityPolicy.RADIUS_SQUARED
			if (!close && esp == null) continue
			val name = when (mob) {
				is RemotePlayer -> SlayerEntityResolver.vampireName(mob.gameProfile.name()) ?: continue
				else -> mob.customName?.string
			}
			val target = resolve(level, mob, name)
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

	private fun trackMechanic(focus: SlayerMechanics, mob: LivingEntity) {
		when (mob) {
			is Wolf -> focus.wolf(mob.rootVehicle.id, mob.isBaby)
			is Guardian -> focus.guardian(mob.rootVehicle.id, mob.activeAttackTarget?.rootVehicle?.id)
			is WitherSkeleton, is ZombifiedPiglin -> focus.demonlordSummon(mob.rootVehicle.id)
		}
	}

	private fun resolve(level: ClientLevel, mob: LivingEntity, name: String?): SlayerTarget =
		SlayerEntityResolver.resolve(mob.id, name) lookup@{ id ->
			val stand = level.getEntity(id) as? ArmorStand ?: return@lookup null
			if (!SlayerEntityResolver.inColumn(stand.x - mob.x, stand.y - mob.y, stand.z - mob.z, mob.bbHeight.toDouble())) {
				return@lookup null
			}
			stand.customName?.string.orEmpty()
		}
}
