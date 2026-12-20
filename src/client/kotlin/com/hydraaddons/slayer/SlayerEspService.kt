package com.hydraaddons.slayer

import com.hydraaddons.module.ModuleRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.decoration.ArmorStand

object SlayerEspService {
	private val state = requireNotNull(ModuleRegistry.state(SlayerEspModule.ID))
	private val style = GizmoStyle.strokeAndFill(
		SlayerEspStyle.STROKE_COLOR,
		SlayerEspStyle.STROKE_WIDTH,
		SlayerEspStyle.FILL_COLOR,
	)

	fun emit(mc: Minecraft) {
		if (!state.enabled || mc.player == null) return
		val settings = SlayerEspSettings(
			bosses = state.bool(SlayerEspModule.BOSS_ESP),
			minibosses = state.bool(SlayerEspModule.MINIBOSS_ESP),
		)
		if (!settings.bosses && !settings.minibosses) return
		val level = mc.level ?: return
		val partialTick = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
		for (entity in level.entitiesForRendering()) {
			if (entity !is Mob || entity.level() !== level) continue
			if (!shouldHighlight(level, entity, settings)) continue
			val shiftX = SlayerEspPolicy.interpolationShift(entity.xOld, entity.x, partialTick)
			val shiftY = SlayerEspPolicy.interpolationShift(entity.yOld, entity.y, partialTick)
			val shiftZ = SlayerEspPolicy.interpolationShift(entity.zOld, entity.z, partialTick)
			val box = entity.boundingBox.move(shiftX, shiftY, shiftZ)
			Gizmos.cuboid(box, style).setAlwaysOnTop()
		}
	}

	private fun shouldHighlight(level: ClientLevel, mob: Mob, settings: SlayerEspSettings): Boolean =
		SlayerEspPolicy.shouldHighlight(EntityKind.MOB, mob.customName?.string, settings) {
			SlayerEspPolicy.linkedNametagName(mob.id) { id ->
				val stand = level.getEntity(id) as? ArmorStand ?: return@linkedNametagName null
				stand.customName?.string.orEmpty()
			}
		}
}
