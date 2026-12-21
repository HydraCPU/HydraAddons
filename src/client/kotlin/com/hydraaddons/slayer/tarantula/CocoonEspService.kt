package com.hydraaddons.slayer.tarantula

import com.hydraaddons.module.ModuleRegistry
import com.hydraaddons.slayer.SlayerTracker
import com.hydraaddons.slayer.general.SlayerFocusService
import com.hydraaddons.slayer.general.toGizmoStyle
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.monster.spider.Spider
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

object CocoonEspService {
	private val schedule = CocoonScanSchedule()
	private val state = requireNotNull(ModuleRegistry.state(CocoonEspModule.ID))
	@Volatile
	private var boxes: List<AABB> = emptyList()
	private var style: GizmoStyle? = null
	private var styleVersion = -1L

	fun clear() {
		boxes = emptyList()
		schedule.clear()
	}

	fun tick(level: ClientLevel, player: LocalPlayer) {
		if (!state.enabled) return clear()
		val ownOnly = state.int(CocoonEspModule.TARGET) == CocoonEspModule.TARGET_OWN
		val encounter = if (ownOnly) SlayerFocusService.tarantulaEncounter() ?: return clear() else null
		if (!schedule.due(encounter, boxes.isNotEmpty())) return

		val area = player.boundingBox.inflate(CocoonDetector.SCAN_RADIUS)
		val detected = detect(level, area)
		boxes = if (ownOnly && detected.isNotEmpty()) {
			filterOwned(level, area, player.gameProfile.name(), detected)
		} else detected
	}

	private fun detect(level: ClientLevel, area: AABB): List<AABB> {
		val stands = level.getEntitiesOfClass(ArmorStand::class.java, area) { it.isAlive }
		val labels = stands.asSequence().mapNotNull { stand ->
			val text = stand.customName?.string ?: return@mapNotNull null
			if (!CocoonDetector.couldBeLabel(text)) return@mapNotNull null
			CocoonLabel(stand.position(), text, !stand.getItemBySlot(EquipmentSlot.HEAD).isEmpty)
		}
		val parts = stands.asSequence().filter { !it.getItemBySlot(EquipmentSlot.HEAD).isEmpty }
			.map { CocoonPart(it.position(), it.bbHeight.toDouble()) }
		return CocoonDetector.detect(labels.asIterable(), parts.asIterable())
	}

	private fun filterOwned(level: ClientLevel, area: AABB, playerName: String, detected: List<AABB>): List<AABB> {
		var ownBoss: Vec3? = null
		val foreignBosses = mutableListOf<Vec3>()
		for (spider in level.getEntitiesOfClass(Spider::class.java, area) { it.isAlive }) {
			val target = SlayerTracker.ownedBoss(level, spider) ?: continue
			if (target.bossName !in TARANTULA_BOSSES) continue
			if (!target.ownershipAmbiguous && target.owner.equals(playerName, ignoreCase = true)) {
				if (ownBoss != null) return emptyList()
				ownBoss = spider.position()
			} else {
				foreignBosses.add(spider.position())
			}
		}
		return CocoonDetector.filterBoxes(detected, ownOnly = true, hasEncounter = true, ownBoss, foreignBosses)
	}

	fun emit() {
		if (!state.enabled) return
		val current = boxes
		if (current.isEmpty()) return
		val version = ModuleRegistry.version
		if (styleVersion != version) {
			style = CocoonEspModule.appearance(state)?.toGizmoStyle()
			styleVersion = version
		}
		val currentStyle = style ?: return
		for (box in current) {
			Gizmos.cuboid(box, currentStyle).setAlwaysOnTop()
		}
	}
}
