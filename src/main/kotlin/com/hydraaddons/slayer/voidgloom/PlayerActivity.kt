package com.hydraaddons.slayer.voidgloom

import kotlin.math.abs

class PlayerActivity(private val windowMs: Long = DEFAULT_WINDOW_MS) {
	private var lastActiveAt: Long? = null
	private var lastYaw = Float.NaN
	private var lastPitch = Float.NaN

	fun isActive(now: Long, inputActive: Boolean, yaw: Float, pitch: Float): Boolean {
		val looked = !lastYaw.isNaN() && (abs(yaw - lastYaw) > 0.01f || abs(pitch - lastPitch) > 0.01f)
		lastYaw = yaw
		lastPitch = pitch
		if (inputActive || looked) lastActiveAt = now
		val last = lastActiveAt ?: return false
		return now - last in 0L..windowMs
	}

	fun clear() {
		lastActiveAt = null
		lastYaw = Float.NaN
		lastPitch = Float.NaN
	}

	companion object {
		const val DEFAULT_WINDOW_MS = 3000L
	}
}
