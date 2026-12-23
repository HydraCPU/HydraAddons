package com.hydraaddons.slayer

import com.hydraaddons.slayer.voidgloom.VoidgloomNametag
import com.hydraaddons.slayer.voidgloom.VoidgloomPhase

object SlayerEntityResolver {
	private val ownerLabel = Regex("""^.*?Spawned by:\s*(?:\[[^]]+]\s*)*([A-Za-z0-9_]{1,16})\b""", RegexOption.IGNORE_CASE)
	private val bossOwner = Regex("""([A-Za-z0-9_]{1,16})['’]s?\s+SLAYER BOSS""", RegexOption.IGNORE_CASE)
	private val statusLabel = Regex("""^[\d.,/ :kKmMbBsS❤♥☠⚔✯✧%]+$""")
	private val ordinary = SlayerTarget(SlayerRole.OTHER, null, null, 0)

	const val NEARBY_OWNER_RADIUS = 1.0
	const val NEARBY_OWNER_RADIUS_SQUARED = NEARBY_OWNER_RADIUS * NEARBY_OWNER_RADIUS

	fun owner(label: String): String? = ownerFromCleanLabel(SlayerNames.stripFormatting(label))

	internal fun ownerFromCleanLabel(label: String): String? =
		bossOwner.matchEntire(label)?.groupValues?.get(1) ?: ownerLabel.find(label)?.groupValues?.get(1)

	fun withNearbyOwner(target: SlayerTarget, labels: List<SlayerOwnerLabel>): SlayerTarget {
		if (target.owner != null || target.ownershipAmbiguous) return target
		val candidates = labels.filter {
			it.distanceSquared in 0.0..NEARBY_OWNER_RADIUS_SQUARED && it.distanceSquared < it.otherNameDistanceSquared
		}
		val closest = candidates.minByOrNull { it.distanceSquared } ?: return target
		if (candidates.any { !it.owner.equals(closest.owner, ignoreCase = true) }) {
			return target.copy(ownershipAmbiguous = true)
		}
		return target.copy(owner = closest.owner, ownerStandId = closest.id)
	}

	fun validateLinkedOwner(
		target: SlayerTarget,
		rootId: Int,
		ownerDistanceSquared: Double,
		otherNameDistanceSquared: Double,
	): SlayerTarget {
		val ownerStandId = target.ownerStandId ?: return target
		if (ownerDistanceSquared < otherNameDistanceSquared) return target
		return target.copy(
			owner = null,
			ownerStandId = null,
			ownershipAmbiguous = true,
			standCount = maxOf(target.nameOffset, minOf(target.standCount, (ownerStandId - rootId - 1).coerceAtLeast(0))),
		)
	}

	fun vampireName(name: String): String? =
		name.takeIf { it.startsWith("Bloodfiend ") || it.startsWith("Riftstalker Bloodfiend") }

	fun inColumn(dx: Double, dy: Double, dz: Double, height: Double): Boolean =
		dx * dx + dz * dz <= 2.25 && dy in -1.0..(height + 3.0)

	fun resolve(id: Int, name: String?, standNameAt: (Int) -> String?): SlayerTarget {
		var match = SlayerNames.classify(name.orEmpty())
		var linkedPhase: VoidgloomPhase? = null
		var firstLinkedPhase: VoidgloomPhase? = null
		var linkedPhasesConflict = false
		var linkedVoidgloomRaw: String? = null
		var owner: String? = null
		var ownerStandId: Int? = null
		var ownershipAmbiguous = false
		var count = 0
		var nameOffset = 0
		for (offset in 1..16) {
			val raw = standNameAt(id + offset) ?: break
			val label = SlayerNames.stripFormatting(raw)
			if (label.isNotEmpty()) {
				val player = ownerFromCleanLabel(label)
				val next = if (player == null) SlayerNames.classifyClean(label) else null
				when {
					player != null -> {
						if (owner != null && !owner.equals(player, ignoreCase = true)) ownershipAmbiguous = true
						owner = player.takeUnless { ownershipAmbiguous }
						ownerStandId = (id + offset).takeUnless { ownershipAmbiguous }
					}
					next != null && match == null -> {
						match = next
						nameOffset = offset
					}
					next != null && next == match && (next.role == SlayerRole.BOSS || next.wolfMinion) -> {
						nameOffset = offset
					}
					next?.role == SlayerRole.MINIBOSS && match?.role == SlayerRole.MINIBOSS -> match = next
					!statusLabel.matches(label) -> break
				}
				if (nameOffset == offset && match?.name == VoidgloomNametag.BOSS_NAME) {
					linkedVoidgloomRaw = raw
					val phase = VoidgloomNametag.phase(label)
					if (phase != null) {
						linkedPhase = phase
						val first = firstLinkedPhase
						if (first == null) firstLinkedPhase = phase else if (first != phase) linkedPhasesConflict = true
					}
				}
			}
			count = offset
		}
		if (match == null && owner == null && !ownershipAmbiguous) return ordinary
		val rawVoidgloom = if (match?.name == VoidgloomNametag.BOSS_NAME) {
			if (nameOffset > 0) linkedVoidgloomRaw else name
		} else null
		val voidgloomPhase = if (match?.name != VoidgloomNametag.BOSS_NAME || linkedPhasesConflict) null
		else if (nameOffset > 0) linkedPhase else name?.let(VoidgloomNametag::phase)
		val voidgloomLabel = if (voidgloomPhase == null && !linkedPhasesConflict) rawVoidgloom else null
		val voidgloomStatus = if (linkedPhasesConflict) null else rawVoidgloom?.let(VoidgloomNametag::statusText)
		val voidgloomTier = rawVoidgloom?.let(VoidgloomNametag::tier)
		return SlayerTarget(
			role = match?.role ?: SlayerRole.OTHER,
			bossName = match?.takeIf { it.role == SlayerRole.BOSS }?.name,
			owner = owner,
			standCount = count,
			wolfMinion = match?.wolfMinion == true,
			nameOffset = nameOffset,
			ownerStandId = ownerStandId,
			ownershipAmbiguous = ownershipAmbiguous,
			family = match?.family,
			voidgloomPhase = voidgloomPhase,
			voidgloomPhasesConflict = linkedPhasesConflict,
			voidgloomLabel = voidgloomLabel,
			voidgloomStatus = voidgloomStatus,
			voidgloomTier = voidgloomTier,
		)
	}
}
