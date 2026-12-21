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
	private const val OWN_BOSS_TTL_MS = 5_000L
	private val state = requireNotNull(ModuleRegistry.state(CocoonEspModule.ID))
	@Volatile
	private var boxes: List<AABB> = emptyList()
	private var style: GizmoStyle? = null
	private var styleVersion = -1L
	private var encounter: Long? = null
	private var lastOwnBoss: Vec3? = null
	private var lastOwnBossAt = 0L

	private fun now() = System.nanoTime() / 1_000_000L

	fun clear() {
		boxes = emptyList()
		encounter = null
		lastOwnBoss = null
		lastOwnBossAt = 0L
	}

	fun tick(level: ClientLevel, player: LocalPlayer) {
		if (!state.enabled) {
			if (boxes.isNotEmpty() || encounter != null || lastOwnBoss != null) clear()
			return
		}
		val ownOnly = state.int(CocoonEspModule.TARGET) == CocoonEspModule.TARGET_OWN
		val current = if (ownOnly) SlayerFocusService.tarantulaEncounter() else null
		if (current != encounter) {
			boxes = emptyList()
			lastOwnBoss = null
			lastOwnBossAt = 0L
			encounter = current
		}
		if (ownOnly && current == null) {
			if (boxes.isNotEmpty()) boxes = emptyList()
			return
		}
		val area = player.boundingBox.inflate(CocoonDetector.SCAN_RADIUS)
		val labels = mutableListOf<CocoonLabel>()
		val parts = mutableListOf<CocoonPart>()
		for (stand in level.getEntitiesOfClass(ArmorStand::class.java, area) { it.isAlive }) {
			val hasHead = !stand.getItemBySlot(EquipmentSlot.HEAD).isEmpty
			if (stand.hasCustomName()) {
				labels.add(CocoonLabel(stand.position(), stand.customName?.string.orEmpty(), hasHead))
			}
			if (hasHead) {
				parts.add(CocoonPart(stand.position(), stand.bbHeight.toDouble()))
			}
		}
		val detected = CocoonDetector.detect(labels, parts)
		if (detected.isEmpty()) {
			if (boxes.isNotEmpty()) boxes = emptyList()
			return
		}
		if (!ownOnly) {
			boxes = detected
			return
		}
		val time = now()
		val playerName = player.gameProfile.name()
		var ownBoss: Vec3? = null
		val foreignBosses = mutableListOf<Vec3>()
		for (spider in level.getEntitiesOfClass(Spider::class.java, area) { it.isAlive }) {
			val target = SlayerTracker.ownedBoss(level, spider) ?: continue
			if (target.bossName !in TARANTULA_BOSSES) continue
			val owner = target.owner ?: continue
			if (owner.equals(playerName, ignoreCase = true) && !target.ownershipAmbiguous) {
				ownBoss = spider.position()
				lastOwnBoss = ownBoss
				lastOwnBossAt = time
			} else {
				foreignBosses.add(spider.position())
			}
		}
		if (ownBoss == null && time - lastOwnBossAt <= OWN_BOSS_TTL_MS) {
			ownBoss = lastOwnBoss
		} else if (ownBoss == null) {
			lastOwnBoss = null
		}
		boxes = CocoonDetector.filterBoxes(
			boxes = detected,
			ownOnly = true,
			hasEncounter = true,
			ownBoss = ownBoss,
			foreignBosses = foreignBosses,
		)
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
