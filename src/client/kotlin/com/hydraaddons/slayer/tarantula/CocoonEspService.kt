package com.hydraaddons.slayer.tarantula

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.slayer.SlayerBossScope
import com.hydraaddons.slayer.SlayerLabelLocation
import com.hydraaddons.slayer.SlayerLabelStand
import com.hydraaddons.slayer.SlayerOwnerLookup
import com.hydraaddons.slayer.SlayerTracker
import com.hydraaddons.slayer.SlayerEncounterService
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

	fun tick(level: ClientLevel, player: LocalPlayer, playerActive: Boolean = false) {
		if (!state.enabled) return clear()
		val ownOnly = state.int(CocoonEspModule.TARGET) == CocoonEspModule.TARGET_OWN
		val ownEncounter = SlayerEncounterService.tarantula()
		if (ownOnly && ownEncounter == null) return clear()
		val hadBoxes = boxes.isNotEmpty()
		if (!schedule.due(ownEncounter, hadBoxes)) return

		val area = player.boundingBox.inflate(CocoonDetector.SCAN_RADIUS)
		val stands = level.getEntitiesOfClass(ArmorStand::class.java, area) { it.isAlive }
		val detected = detect(stands)
		boxes = when {
			detected.isEmpty() -> emptyList()
			ownOnly -> filterOwned(level, area, player.gameProfile.name(), detected, stands)
			else -> {
				val ownBoxes = if (ownEncounter != null) {
					filterOwned(level, area, player.gameProfile.name(), detected, stands)
				} else emptyList()
				if (!playerActive) {
					ownBoxes
				} else {
					val ownSet = ownBoxes.toHashSet()
					val playerPos = player.position()
					detected.filter { box ->
						box in ownSet || SlayerBossScope.allows(
							isOwned = false,
							box.center.distanceToSqr(playerPos),
							isActive = true,
						)
					}
				}
			}
		}
		if (ownOnly && hadBoxes && detected.isNotEmpty() && boxes.isEmpty()) schedule.clear()
	}

	private fun detect(stands: List<ArmorStand>): List<AABB> {
		val labels = mutableListOf<CocoonLabel>()
		val parts = mutableListOf<CocoonPart>()
		for (stand in stands) {
			val hasHead = !stand.getItemBySlot(EquipmentSlot.HEAD).isEmpty
			if (hasHead) parts.add(CocoonPart(stand.position(), stand.bbHeight.toDouble()))
			val text = stand.customName?.string ?: continue
			if (CocoonDetector.couldBeLabel(text)) labels.add(CocoonLabel(stand.position(), text, hasHead))
		}
		return CocoonDetector.detect(labels, parts)
	}

	private fun filterOwned(
		level: ClientLevel,
		area: AABB,
		playerName: String,
		detected: List<AABB>,
		stands: List<ArmorStand>,
	): List<AABB> {
		val cached = lazy(LazyThreadSafetyMode.NONE) {
			stands.mapNotNull { stand ->
				stand.customName?.string?.let {
					SlayerLabelStand.from(SlayerLabelLocation(stand.id, stand.position(), stand.boundingBox), it)
				}
			}
		}
		val ownership = SlayerOwnerLookup(area) { queryArea ->
			if (queryArea == area) cached.value
			else level.getEntitiesOfClass(ArmorStand::class.java, queryArea).mapNotNull { stand ->
				stand.takeIf { it.isAlive }?.customName?.string?.let {
					SlayerLabelStand.from(SlayerLabelLocation(stand.id, stand.position(), stand.boundingBox), it)
				}
			}
		}
		var ownBoss: Vec3? = null
		val foreignBosses = mutableListOf<Vec3>()
		for (spider in level.getEntitiesOfClass(Spider::class.java, area) { it.isAlive }) {
			val target = SlayerTracker.ownedBoss(level, spider, ownership) ?: continue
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
