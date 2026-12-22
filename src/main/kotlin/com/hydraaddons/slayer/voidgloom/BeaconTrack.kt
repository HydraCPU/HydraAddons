package com.hydraaddons.slayer.voidgloom

import com.hydraaddons.slayer.SlayerTarget
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import java.util.UUID

class BeaconTrack {
	var holder: UUID? = null
		private set
	var origin: Vec3? = null
		private set
	var flying: UUID? = null
		private set
	var landed: BlockPos? = null
		private set
	var owned = false
		private set
	var deadline = 0L
		private set
	private var lastSeen = 0L
	private var position: Vec3? = null

	fun hold(id: UUID, target: SlayerTarget, player: String, point: Vec3): Boolean =
		holdAny(id, target, player, point, allowOther = false)

	fun holdAny(id: UUID, target: SlayerTarget, player: String, point: Vec3, allowOther: Boolean): Boolean {
		if (origin != null || landed != null) return false
		val observation = if (allowOther) VoidgloomObservation.any(id, target, player)
			else VoidgloomObservation.owned(id, target, player)
		if (observation == null) return false
		holder = id
		origin = point
		owned = observation.owned
		return true
	}

	fun release(now: Long, point: Vec3? = origin) {
		if (holder == null) return
		holder = null
		origin = point
		deadline = now + LAUNCH_WINDOW
	}

	fun attach(id: UUID, point: Vec3, now: Long): Boolean {
		val start = origin ?: return false
		if (holder != null || flying != null || now >= deadline || start.distanceToSqr(point) > LAUNCH_RADIUS_SQUARED) return false
		flying = id
		position = point
		lastSeen = now
		deadline = now + MAX_FLIGHT
		return true
	}

	fun move(id: UUID, point: Vec3, now: Long) {
		expire(now)
		if (id != flying) return
		position = point
		lastSeen = now
	}

	fun block(pos: BlockPos, beacon: Boolean, now: Long) {
		expire(now)
		if (!beacon && pos == landed) clear()
		val last = position ?: return
		if (!beacon || last.distanceToSqr(Vec3.atCenterOf(pos)) > LANDING_RADIUS_SQUARED) return
		val wasOwned = owned
		clear()
		owned = wasOwned
		landed = pos.immutable()
		deadline = now + GLYPH_LIFETIME
	}

	fun expire(now: Long) {
		if (deadline == 0L) return
		if (now >= deadline || (flying != null && now - lastSeen > LANDING_GRACE)) clear()
	}

	fun clear() {
		holder = null
		origin = null
		flying = null
		position = null
		landed = null
		owned = false
		deadline = 0L
		lastSeen = 0L
	}

	companion object {
		const val LAUNCH_RADIUS = 4.0
		private const val LAUNCH_RADIUS_SQUARED = LAUNCH_RADIUS * LAUNCH_RADIUS
		private const val LANDING_RADIUS_SQUARED = 9.0
		private const val LAUNCH_WINDOW = 500L
		private const val MAX_FLIGHT = 2500L
		private const val LANDING_GRACE = 350L
		private const val GLYPH_LIFETIME = 5000L
	}
}
