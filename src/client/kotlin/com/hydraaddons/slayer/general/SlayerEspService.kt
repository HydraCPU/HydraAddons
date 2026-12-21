package com.hydraaddons.slayer.general

import com.hydraaddons.module.ModuleRegistry
import com.hydraaddons.slayer.SlayerRole
import com.hydraaddons.slayer.SlayerTracker
import net.minecraft.client.Minecraft
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.entity.LivingEntity

internal fun EspAppearance.toGizmoStyle(): GizmoStyle = when {
	hasStroke && hasFill -> GizmoStyle.strokeAndFill(strokeColor, strokeWidth, fillColor)
	hasStroke -> GizmoStyle.stroke(strokeColor, strokeWidth)
	else -> GizmoStyle.fill(fillColor)
}

object SlayerEspService {
	private val state = requireNotNull(ModuleRegistry.state(SlayerEspModule.ID))
	private var bossStyle: GizmoStyle? = null
	private var minibossStyle: GizmoStyle? = null
	private var styleVersion = -1L

	fun settings(): SlayerEspSettings? {
		if (!state.enabled) return null
		val bosses = state.bool(SlayerEspModule.BOSS_ESP)
		val minibosses = state.bool(SlayerEspModule.MINIBOSS_ESP)
		return if (bosses || minibosses) SlayerEspSettings(bosses, minibosses) else null
	}

	private fun styleFor(role: SlayerRole?): GizmoStyle? {
		val version = ModuleRegistry.version
		if (styleVersion != version) {
			bossStyle = SlayerEspModule.appearance(state, SlayerRole.BOSS)?.toGizmoStyle()
			minibossStyle = SlayerEspModule.appearance(state, SlayerRole.MINIBOSS)?.toGizmoStyle()
			styleVersion = version
		}
		return when (role) {
			SlayerRole.BOSS -> bossStyle
			SlayerRole.MINIBOSS -> minibossStyle
			else -> null
		}
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || mc.player == null) return
		val level = mc.level ?: return
		val partialTick = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
		val snapshot = SlayerTracker.snapshot
		for ((id, uuid) in snapshot.targets) {
			val style = styleFor(snapshot.targetRoles[id]) ?: continue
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
