package com.hydraaddons.slayer.general.info

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.slayer.SlayerTracker
import net.minecraft.client.Minecraft
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket
import net.minecraft.world.entity.EntityEvent
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.projectile.Projectile

object ForeignBossEvents {
	private val hits = ForeignBossHits()
	private val ownership = ForeignBossOwnershipCache<LivingEntity>()

	fun beginTick() = ownership.clear()

	fun clear() {
		hits.clear()
		ownership.clear()
	}

	fun damage(packet: ClientboundDamageEventPacket) {
		if (!SlayerInfoService.includeOthers) return
		val mc = Minecraft.getInstance()
		val level = mc.level ?: return
		val player = mc.player ?: return
		val victim = level.getEntity(packet.entityId) as? LivingEntity ?: return
		val direct = packet.sourceDirectId
		val projectileOwner = if (packet.sourceCauseId < 0 && direct >= 0 && direct != player.id) {
			(level.getEntity(direct) as? Projectile)?.owner?.id
		} else null
		val family = if (ForeignBossHits.fromPlayer(player.id, packet.sourceCauseId, direct, projectileOwner)) {
			ownership.resolve(victim, level, player, ModuleRegistry.version, SlayerInfoService.encounterRevision) {
				SlayerTracker.ownedBoss(level, victim)?.let { ForeignBossHits.familyOf(it, player.gameProfile.name()) }
			}
		} else null
		hits.record(victim.uuid, family, monotonicMillis())
	}

	fun death(packet: ClientboundEntityEventPacket) {
		if (packet.eventId != EntityEvent.DEATH || !SlayerInfoService.includeOthers) return
		val level = Minecraft.getInstance().level ?: return
		val victim = packet.getEntity(level) ?: return
		if (victim is LivingEntity) ownership.forget(victim)
		hits.consume(victim.uuid, monotonicMillis())?.let(SlayerInfoService::foreign)
	}
}
