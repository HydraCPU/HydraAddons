package com.hydraaddons.dungeon.puzzles

import com.hydraaddons.dungeon.ResolvedRoomFrame
import com.hydraaddons.module.ModuleState
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.gizmos.TextGizmo
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.roundToInt
import kotlin.math.sqrt

object PuzzleRender {
	private const val LINE_WIDTH = 2.5f
	private const val STROKE_WIDTH = 2.0f

	fun box(aabb: AABB, rgb: Int, fillAlpha: Int = 100, label: String? = null) {
		val cleanRgb = rgb and 0xFFFFFF
		val strokeColor = (0xFF shl 24) or cleanRgb
		val target = (fillAlpha.coerceIn(0, 255)) / 255.0
		val perFace = if (target > 0.0) ((1.0 - sqrt(1.0 - target)) * 255.0).roundToInt().coerceIn(0, 255) else 0
		val style = if (perFace > 0) {
			GizmoStyle.strokeAndFill(strokeColor, STROKE_WIDTH, (perFace shl 24) or cleanRgb)
		} else {
			GizmoStyle.stroke(strokeColor, STROKE_WIDTH)
		}
		Gizmos.cuboid(aabb, style).setAlwaysOnTop()
		if (!label.isNullOrEmpty()) {
			val top = Vec3((aabb.minX + aabb.maxX) * 0.5, aabb.maxY + 0.2, (aabb.minZ + aabb.maxZ) * 0.5)
			label(top, label, cleanRgb)
		}
	}

	fun block(mc: Minecraft, pos: BlockPos, rgb: Int, fillAlpha: Int = 100, label: String? = null) {
		val level = mc.level ?: return
		val state = level.getBlockState(pos)
		val shape = if (state.isAir) null else state.getShape(level, pos)
		if (shape != null && !shape.isEmpty) {
			val parts = shape.toAabbs()
			if (parts.isNotEmpty()) {
				for (i in parts.indices) {
					box(parts[i].move(pos).inflate(0.002), rgb, fillAlpha, if (i == 0) label else null)
				}
				return
			}
		}
		box(AABB(pos).inflate(0.002), rgb, fillAlpha, label)
	}

	fun line(from: Vec3, to: Vec3, rgb: Int, width: Float = LINE_WIDTH) {
		if (from.distanceToSqr(to) <= 1e-8) return
		Gizmos.line(from, to, (0xFF shl 24) or (rgb and 0xFFFFFF), width).setAlwaysOnTop()
	}

	fun tracer(mc: Minecraft, target: Vec3, rgb: Int) {
		val camera = mc.gameRenderer.mainCamera()
		if (!camera.isInitialized()) return
		val origin = camera.position().add(Vec3.directionFromRotation(camera.xRot(), camera.yRot()).scale(0.5))
		line(origin, target, rgb, 2.0f)
	}

	fun label(pos: Vec3, text: String, rgb: Int, scale: Float = 0.30f) {
		if (text.isEmpty()) return
		val argb = (0xFF shl 24) or (rgb and 0xFFFFFF)
		Gizmos.billboardText(text, pos, TextGizmo.Style.forColorAndCentered(argb).withScale(scale)).setAlwaysOnTop()
	}
}

interface ClientPuzzleSolver {
	fun isEnabled(state: ModuleState): Boolean
	fun reset() {}
	fun onRoomExit(mc: Minecraft) { reset() }
	fun onRoomEnter(mc: Minecraft, room: ResolvedRoomFrame) {}
	fun onClientTick(mc: Minecraft, state: ModuleState) {}
	fun onServerTick(mc: Minecraft, state: ModuleState, serverTick: Long) {}
	fun onChat(mc: Minecraft, state: ModuleState, unformatted: String, currentRoom: ResolvedRoomFrame?, serverTick: Long) {}
	fun onPlayerPositionPacket(mc: Minecraft, packet: ClientboundPlayerPositionPacket) {}
	fun onAddEntity(mc: Minecraft, packet: ClientboundAddEntityPacket) {}
	fun onRightClickBlock(mc: Minecraft, state: ModuleState, pos: BlockPos, inBoss: Boolean, serverTick: Long): Boolean = false
	fun render(mc: Minecraft, state: ModuleState, serverTick: Long, partialTick: Float) {}
}
