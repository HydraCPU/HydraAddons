package com.hydraaddons.slayer.general

import com.hydraaddons.module.ModuleRegistry
import com.hydraaddons.slayer.SlayerTracker
import net.minecraft.client.Minecraft
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.entity.LivingEntity

object SlayerEspService {
	private val state = requireNotNull(ModuleRegistry.state(SlayerEspModule.ID))
	private val style = GizmoStyle.strokeAndFill(
		SlayerEspStyle.STROKE_COLOR,
		SlayerEspStyle.STROKE_WIDTH,
		SlayerEspStyle.FILL_COLOR,
	)

	fun settings(): SlayerEspSettings? {
		if (!state.enabled) return null
		val bosses = state.bool(SlayerEspModule.BOSS_ESP)
		val minibosses = state.bool(SlayerEspModule.MINIBOSS_ESP)
		return if (bosses || minibosses) SlayerEspSettings(bosses, minibosses) else null
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || mc.player == null) return
		val level = mc.level ?: return
		val partialTick = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
		for ((id, uuid) in SlayerTracker.snapshot.targets) {
			val entity = level.getEntity(id) as? LivingEntity ?: continue
			if (entity.uuid != uuid || !entity.isAlive) continue
			val shiftX = SlayerEspPolicy.interpolationShift(entity.xOld, entity.x, partialTick)
			val shiftY = SlayerEspPolicy.interpolationShift(entity.yOld, entity.y, partialTick)
			val shiftZ = SlayerEspPolicy.interpolationShift(entity.zOld, entity.z, partialTick)
			val box = entity.boundingBox.move(shiftX, shiftY, shiftZ)
			Gizmos.cuboid(box, style).setAlwaysOnTop()
		}
	}
}
