package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.util.monotonicMillis
import net.minecraft.client.Minecraft
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.gizmos.Gizmos
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.world.entity.EntityType
import net.minecraft.world.phys.Vec3
import java.awt.Color
import kotlin.math.roundToInt

object MageBeamService {
	private class Beam(
		val start: Vec3,
		var prev: Vec3,
		var end: Vec3,
		var updatedAtMs: Long,
		val createdAtMs: Long,
		var count: Int = 2,
	)

	private val state = requireNotNull(ModuleRegistry.state(MageBeamModule.ID))
	private val beams = ArrayList<Beam>()
	private var pendingPoint: Vec3? = null
	private var pendingAtMs = 0L

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		beams.clear()
		pendingPoint = null
		pendingAtMs = 0L
	}

	fun onParticle(mc: Minecraft, packet: ClientboundLevelParticlesPacket): Boolean {
		if (!state.enabled || !DungeonMapService.inDungeon) return false
		if (packet.particle.type != ParticleTypes.FIREWORK) return false
		val player = mc.player ?: return false
		val pt = Vec3(packet.x, packet.y, packet.z)
		if (pt.distanceToSqr(player.eyePosition) > 4096.0) return false
		val now = monotonicMillis()

		for (i in beams.indices.reversed()) {
			val beam = beams[i]
			if (now - beam.updatedAtMs > 120L) continue
			if (MageBeamLogic.isCollinearNext(
					beam.prev.x, beam.prev.y, beam.prev.z,
					beam.end.x, beam.end.y, beam.end.z,
					pt.x, pt.y, pt.z,
				)) {
				beam.prev = beam.end
				beam.end = pt
				beam.updatedAtMs = now
				beam.count++
				return true
			}
		}

		val prev = pendingPoint
		if (prev != null && now - pendingAtMs <= 80L) {
			val dist = prev.distanceTo(pt)
			if (dist in 0.08..1.6) {
				beams.add(Beam(prev, prev, pt, now, now))
				pendingPoint = null
				return true
			}
		}
		pendingPoint = pt
		pendingAtMs = now
		return true
	}

	fun onAddEntity(packet: ClientboundAddEntityPacket): Boolean {
		if (!state.enabled || !state.bool(MageBeamModule.HIDE_SHEEP) || !DungeonMapService.inDungeon) return false
		return EntityType.getKey(packet.type).path == "sheep"
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || !DungeonMapService.inDungeon || beams.isEmpty()) return
		val now = monotonicMillis()
		val durationMs = (state.number(MageBeamModule.DURATION) * 1000.0).roundToInt().coerceIn(200, 2000).toLong()
		val width = state.number(MageBeamModule.WIDTH).toFloat().coerceIn(1.0f, 6.0f)
		val rainbow = state.bool(MageBeamModule.RAINBOW)
		val baseRgb = state.int(MageBeamModule.COLOR) and 0xFFFFFF
		val throughWalls = state.bool(MageBeamModule.THROUGH_WALLS)

		val it = beams.iterator()
		while (it.hasNext()) {
			val beam = it.next()
			val age = now - beam.createdAtMs
			if (age >= durationMs) {
				it.remove()
				continue
			}
			if (beam.count < 3) continue
			val alpha = ((1.0 - age.toDouble() / durationMs.toDouble()) * 255.0).roundToInt().coerceIn(20, 255)
			val rgb = if (rainbow) {
				val hue = ((now % 2400L) / 2400.0f)
				Color.HSBtoRGB(hue, 0.85f, 1.0f) and 0xFFFFFF
			} else {
				baseRgb
			}
			val argb = (alpha shl 24) or rgb
			val gizmo = Gizmos.line(beam.start, beam.end, argb, width)
			if (throughWalls) gizmo.setAlwaysOnTop()
		}
	}
}
