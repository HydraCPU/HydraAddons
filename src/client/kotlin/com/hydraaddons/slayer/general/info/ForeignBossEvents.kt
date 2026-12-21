package com.hydraaddons.slayer.general.info

import com.hydraaddons.slayer.SlayerTracker
import net.minecraft.client.Minecraft
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket
import net.minecraft.world.entity.EntityEvent
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.projectile.Projectile

object ForeignBossEvents {
	private val hits = ForeignBossHits()
	private fun now() = System.nanoTime() / 1_000_000L

	fun clear() = hits.clear()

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
			SlayerTracker.ownedBoss(level, victim)?.let { ForeignBossHits.familyOf(it, player.gameProfile.name()) }
		} else null
		hits.record(victim.uuid, family, now())
	}

	fun death(packet: ClientboundEntityEventPacket) {
		if (packet.eventId != EntityEvent.DEATH || !SlayerInfoService.includeOthers) return
		val level = Minecraft.getInstance().level ?: return
		val id = packet.getEntity(level)?.uuid ?: return
		hits.consume(id, now())?.let(SlayerInfoService::foreign)
	}
}
