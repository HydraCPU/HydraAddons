package com.hydraaddons.slayer.general

import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext

object SlayerTracerOcclusion {
	fun clearPath(level: BlockGetter, from: Vec3, to: Vec3, context: CollisionContext): Boolean =
		level.clip(ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, context)).type == HitResult.Type.MISS
}
