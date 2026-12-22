package com.hydraaddons.slayer.general

import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import org.joml.Matrix4fc
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.abs

class SlayerTracerProjection(cameraPosition: Vec3, projection: Matrix4fc, viewRotation: Matrix4fc) {
	private val origin = cameraPosition
	private val viewProjection = Matrix4f(projection).mul(viewRotation)
	private val invertible = abs(viewProjection.determinant()) > 1e-8f
	private val inverse = if (invertible) Matrix4f(viewProjection).invert() else Matrix4f().zero()

	fun centerStart(): Vec3? = unproject(0f, 0f)

	private fun unproject(x: Float, y: Float): Vec3? {
		if (!invertible) return null
		val relative = inverse.transformProject(Vector3f(x, y, 0.5f))
		val start = origin.add(relative.x.toDouble(), relative.y.toDouble(), relative.z.toDouble())
		return start.takeIf(::contains)
	}

	fun contains(point: Vec3): Boolean {
		if (!point.isFinite()) return false
		val offset = point.subtract(origin)
		val clip = viewProjection.transform(Vector4f(offset.x.toFloat(), offset.y.toFloat(), offset.z.toFloat(), 1f))
		return clip.isFinite && clip.w > 0f &&
			abs(clip.x) <= clip.w && abs(clip.y) <= clip.w && clip.z in 0f..clip.w
	}

	fun directionEnd(start: Vec3, point: Vec3): Vec3? {
		if (!start.isFinite() || !point.isFinite()) return null
		if (contains(point)) return point
		val offset = point.subtract(origin)
		val clip = viewProjection.transform(Vector4f(offset.x.toFloat(), offset.y.toFloat(), offset.z.toFloat(), 1f))
		if (!clip.isFinite) return null
		if (clip.w > 0f && abs(clip.x) <= clip.w && abs(clip.y) <= clip.w) {
			return unproject(clip.x / clip.w, clip.y / clip.w)
		}
		val extent = maxOf(abs(clip.x), abs(clip.y))
		if (extent < 1e-6f) return if (clip.w < 0f) unproject(0f, -0.98f) else null
		return unproject(0.98f * clip.x / extent, 0.98f * clip.y / extent)
	}
}
