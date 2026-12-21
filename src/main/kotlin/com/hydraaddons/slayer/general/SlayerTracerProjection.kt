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

	fun centerStart(): Vec3? {
		val relative = Matrix4f(viewProjection).invert().transformProject(Vector3f(0f, 0f, 0.5f))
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
}
