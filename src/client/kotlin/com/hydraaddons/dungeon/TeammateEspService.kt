package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.slayer.general.SlayerEspPolicy
import net.minecraft.client.Minecraft
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.gizmos.TextGizmo
import net.minecraft.world.phys.Vec3

object TeammateEspService {
	private val state = requireNotNull(ModuleRegistry.state(TeammateEspModule.ID))

	fun isEnabled(): Boolean = state.enabled

	fun emit(mc: Minecraft) {
		if (!state.enabled || !DungeonMapService.inDungeon) return
		val level = mc.level ?: return
		val local = mc.player ?: return
		val drawBox = state.bool(TeammateEspModule.HIGHLIGHT)
		val drawName = state.bool(TeammateEspModule.DRAW_NAME)
		if (!drawBox && !drawName) return
		val partialTick = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
		for (player in level.players()) {
			if (player === local || !player.isAlive || player.isSpectator) continue
			if (player.uuid.version() != 4) continue
			val name = player.gameProfile.name()
			val cls = DungeonMapService.playerClass(name)
			if (cls == DungeonClass.UNKNOWN && !DungeonMapService.isKnownTeammate(name)) continue
			val rgb = TeammateEspLogic.classRgb(cls)
			val argb = (0xFF shl 24) or rgb
			val dx = SlayerEspPolicy.interpolationShift(player.xOld, player.x, partialTick)
			val dy = SlayerEspPolicy.interpolationShift(player.yOld, player.y, partialTick)
			val dz = SlayerEspPolicy.interpolationShift(player.zOld, player.z, partialTick)
			if (drawBox) {
				val box = player.boundingBox.move(dx, dy, dz)
				Gizmos.cuboid(box, GizmoStyle.stroke(argb, 2.0f)).setAlwaysOnTop()
			}
			if (drawName) {
				val label = TeammateEspLogic.label(name, cls)
				val pos = Vec3(player.x + dx, player.y + dy + player.bbHeight + 0.45, player.z + dz)
				val style = TextGizmo.Style.forColorAndCentered(argb).withScale(0.65f)
				Gizmos.billboardText(label, pos, style).setAlwaysOnTop()
			}
		}
	}
}
