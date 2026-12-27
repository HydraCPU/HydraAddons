package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.slayer.general.SlayerEspPolicy
import com.hydraaddons.slayer.general.toGizmoStyle
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.ambient.Bat
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.monster.EnderMan
import net.minecraft.world.entity.monster.Giant
import net.minecraft.world.entity.player.Player
import net.minecraft.world.phys.AABB

object StarMobEspService {
	private data class Label(val stand: ArmorStand, val rawName: String)

	private const val MAX_RANGE_SQ = 96.0 * 96.0
	private val state = requireNotNull(ModuleRegistry.state(StarMobEspModule.ID))
	private val trackedTargets = LinkedHashMap<Int, Int>()
	private var tickCounter = 0

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		trackedTargets.clear()
		tickCounter = 0
	}

	fun tick(mc: Minecraft) {
		val level = mc.level
		val viewer = mc.player
		if (!state.enabled || level == null || viewer == null || !DungeonMapService.inDungeon || DungeonMapService.inBoss) {
			if (trackedTargets.isNotEmpty()) trackedTargets.clear()
			return
		}
		if (state.bool(StarMobEspModule.HIDDEN_MOBS)) {
			revealHiddenMobs(level)
		}
		tickCounter++
		if (tickCounter % 2 != 0 && trackedTargets.isNotEmpty()) return
		trackedTargets.clear()

		val showStarred = state.bool(StarMobEspModule.STARRED_MOBS)
		val showFels = state.bool(StarMobEspModule.FEL_MOBS)
		val showBats = state.bool(StarMobEspModule.BATS)
		val starredColor = state.int(StarMobEspModule.STARRED_COLOR)
		val felColor = state.int(StarMobEspModule.FEL_COLOR)
		val batColor = state.int(StarMobEspModule.BAT_COLOR)

		val labels = mutableListOf<Label>()
		for (entity in level.entitiesForRendering()) {
			if (!eligibleForScan(entity, viewer)) continue
			if (entity is Bat) {
				if (showBats && !entity.isInvisible && StarMobEspLogic.isDungeonBat(entity.maxHealth)) {
					trackedTargets[entity.id] = batColor
				}
				continue
			}
			val raw = entity.customName?.string ?: continue
			if (!StarMobEspLogic.isStarredNametag(raw)) continue
			if (entity is ArmorStand) {
				labels.add(Label(entity, raw))
			} else if (isMobBody(entity)) {
				colorForBody(entity, showStarred, showFels, starredColor, felColor)?.let { trackedTargets[entity.id] = it }
			}
		}

		val unresolved = mutableListOf<Label>()
		for (label in labels) {
			val targetId = label.stand.id - StarMobEspLogic.entityIdOffset(label.rawName)
			val body = level.getEntity(targetId)
			if (body != null && validBody(body, label.stand, viewer)) {
				colorForBody(body, showStarred, showFels, starredColor, felColor)?.let {
					trackedTargets.putIfAbsent(body.id, it)
				}
			} else {
				unresolved.add(label)
			}
		}

		for (label in unresolved) {
			val stand = label.stand
			val search = AABB(stand.x - 1.0, stand.y - 3.5, stand.z - 1.0, stand.x + 1.0, stand.y + 1.0, stand.z + 1.0)
			var best: LivingEntity? = null
			var bestScore = Double.MAX_VALUE
			for (candidate in level.getEntitiesOfClass(LivingEntity::class.java, search)) {
				if (candidate.id in trackedTargets || !validBody(candidate, stand, viewer)) continue
				val dx = candidate.x - stand.x
				val dz = candidate.z - stand.z
				val dh = candidate.boundingBox.maxY - stand.y
				val score = dx * dx + dz * dz + 0.1 * dh * dh
				if (score < bestScore) {
					bestScore = score
					best = candidate
				}
			}
			if (best != null) {
				colorForBody(best, showStarred, showFels, starredColor, felColor)?.let {
					trackedTargets[best.id] = it
				}
			}
		}
	}

	private fun eligibleForScan(entity: Entity, viewer: Player): Boolean =
		entity !== viewer && entity.isAlive && !entity.isRemoved && entity.distanceToSqr(viewer) <= MAX_RANGE_SQ

	private fun isMobBody(entity: Entity): Boolean {
		if (entity is Player) return entity.uuid.version() == 2 && !entity.isInvisible
		return entity is Mob && entity !is WitherBoss && entity !is Bat
	}

	private fun validBody(body: Entity, stand: ArmorStand, viewer: Player): Boolean {
		if (!isMobBody(body) || !eligibleForScan(body, viewer)) return false
		return StarMobEspLogic.isValidBodyOffset(
			dx = body.x - stand.x,
			dy = body.y - stand.y,
			dz = body.z - stand.z,
			bodyMaxY = body.boundingBox.maxY,
			standY = stand.y,
		)
	}

	private fun colorForBody(
		body: Entity,
		showStarred: Boolean,
		showFels: Boolean,
		starredColor: Int,
		felColor: Int,
	): Int? = when {
		body is EnderMan -> if (showFels) felColor else null
		showStarred -> starredColor
		else -> null
	}

	private fun revealHiddenMobs(level: ClientLevel) {
		val revealFels = state.bool(StarMobEspModule.HIDDEN_FELS)
		val revealSa = state.bool(StarMobEspModule.HIDDEN_SA)
		val revealStealthy = state.bool(StarMobEspModule.HIDDEN_STEALTHY)
		if (!revealFels && !revealSa && !revealStealthy) return
		for (entity in level.entitiesForRendering()) {
			if (!entity.isInvisible) continue
			when (entity) {
				is EnderMan -> {
					if (revealFels && StarMobEspLogic.shouldRevealFel(entity.customName?.string)) {
						entity.isInvisible = false
					}
				}
				is Player -> {
					val name = entity.name.string
					if ((revealSa && StarMobEspLogic.shouldRevealShadowAssassin(name)) ||
						(revealStealthy && StarMobEspLogic.shouldRevealStealthyPlayer(name))) {
						entity.isInvisible = false
					}
				}
				is Giant -> {
					if (revealStealthy && StarMobEspLogic.shouldRevealGiant(!entity.getItemBySlot(EquipmentSlot.FEET).isEmpty)) {
						entity.isInvisible = false
					}
				}
			}
		}
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss || trackedTargets.isEmpty()) return
		val level = mc.level ?: return
		val partialTick = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
		for ((entityId, rgb) in trackedTargets) {
			val entity = level.getEntity(entityId) as? LivingEntity ?: continue
			if (!entity.isAlive || entity.isRemoved) continue
			val appearance = StarMobEspModule.appearance(state, rgb) ?: continue
			val shiftX = SlayerEspPolicy.interpolationShift(entity.xOld, entity.x, partialTick)
			val shiftY = SlayerEspPolicy.interpolationShift(entity.yOld, entity.y, partialTick)
			val shiftZ = SlayerEspPolicy.interpolationShift(entity.zOld, entity.z, partialTick)
			val box = entity.boundingBox.move(shiftX, shiftY, shiftZ)
			Gizmos.cuboid(box, appearance.toGizmoStyle()).setAlwaysOnTop()
		}
	}
}
