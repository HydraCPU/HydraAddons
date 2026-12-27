package com.hydraaddons.general

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.util.skyBlockItemId
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.tags.BlockTags
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext

object GyroHelperService {
	private val state = requireNotNull(ModuleRegistry.state(GyroHelperModule.ID))

	fun isEnabled(): Boolean = state.enabled

	fun emit(mc: Minecraft) {
		if (!state.enabled) return
		val drawBox = state.bool(GyroHelperModule.DRAW_BOX)
		val drawRing = state.bool(GyroHelperModule.DRAW_RING)
		if (!drawBox && !drawRing) return
		val player = mc.player ?: return
		val level = mc.level ?: return
		val itemId = skyBlockItemId(player.mainHandItem.get(DataComponents.CUSTOM_DATA))
		if (!GyroHelperLogic.isGyroItem(itemId)) return

		val eye = player.eyePosition
		val look = player.lookAngle
		val context = CollisionContext.empty()
		val hit = level.clip(
			ClipContext(
				eye,
				eye.add(look.scale(GyroHelperLogic.RANGE)),
				ClipContext.Block.COLLIDER,
				ClipContext.Fluid.NONE,
				context,
			)
		)
		if (hit.type != HitResult.Type.BLOCK) return
		val pos = hit.blockPos
		val above = pos.above()
		val aboveState = level.getBlockState(above)
		val emptyAbove = aboveState.getCollisionShape(level, above, context).isEmpty
		val carpetAbove = aboveState.`is`(BlockTags.WOOL_CARPETS)
		if (!GyroHelperLogic.isValidSupportAbove(emptyAbove, carpetAbove)) return

		val throughWalls = state.bool(GyroHelperModule.THROUGH_WALLS)
		if (drawBox) {
			val rgb = state.int(GyroHelperModule.BOX_COLOR) and 0xFFFFFF
			val stroke = (0xFF shl 24) or rgb
			val fill = (0x4D shl 24) or rgb
			val gizmo = Gizmos.cuboid(AABB(pos), GizmoStyle.strokeAndFill(stroke, 2.0f, fill))
			if (throughWalls) gizmo.setAlwaysOnTop()
		}
		if (drawRing) {
			val ringRgb = state.int(GyroHelperModule.RING_COLOR) and 0xFFFFFF
			val ringArgb = (0xFF shl 24) or ringRgb
			val width = state.number(GyroHelperModule.RING_WIDTH).toFloat().coerceIn(1.0f, 6.0f)
			val cx = pos.x + 0.5
			val cy = pos.y + GyroHelperLogic.RING_Y_OFFSET
			val cz = pos.z + 0.5
			val offsets = GyroHelperLogic.ringOffsets()
			var prev = Vec3(cx + offsets.last().first, cy, cz + offsets.last().second)
			for ((dx, dz) in offsets) {
				val next = Vec3(cx + dx, cy, cz + dz)
				val gizmo = Gizmos.line(prev, next, ringArgb, width)
				if (throughWalls) gizmo.setAlwaysOnTop()
				prev = next
			}
		}
	}
}
