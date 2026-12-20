package com.hydraaddons.slayer

object SlayerEntityResolver {
	private val ownerLabel = Regex("""^.*?Spawned by:\s*(?:\[[^]]+]\s*)*([A-Za-z0-9_]{1,16})\b""", RegexOption.IGNORE_CASE)
	private val bossOwner = Regex("""([A-Za-z0-9_]{1,16})['’]s?\s+SLAYER BOSS""", RegexOption.IGNORE_CASE)
	private val statusLabel = Regex("""^[\d.,/ :kKmMbBsS❤♥☠⚔✯✧%]+$""")
	private val ordinary = SlayerTarget(SlayerRole.OTHER, null, null, 0)

	const val NEARBY_OWNER_RADIUS = 1.0
	const val NEARBY_OWNER_RADIUS_SQUARED = NEARBY_OWNER_RADIUS * NEARBY_OWNER_RADIUS

	fun owner(label: String): String? = ownerFromCleanLabel(SlayerNames.stripFormatting(label))

	private fun ownerFromCleanLabel(label: String): String? =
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
			standCount = minOf(target.standCount, (ownerStandId - rootId - 1).coerceAtLeast(0)),
		)
	}

	fun vampireName(name: String): String? =
		name.takeIf { it.startsWith("Bloodfiend ") || it.startsWith("Riftstalker Bloodfiend") }

	fun inColumn(dx: Double, dy: Double, dz: Double, height: Double): Boolean =
		dx * dx + dz * dz <= 2.25 && dy in -1.0..(height + 3.0)

	fun resolve(id: Int, name: String?, standNameAt: (Int) -> String?): SlayerTarget {
		var title = name.orEmpty()
		var role = SlayerNames.role(title)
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
				val next = if (player == null) SlayerNames.role(label) else SlayerRole.OTHER
				when {
					player != null -> {
						if (owner != null && !owner.equals(player, ignoreCase = true)) ownershipAmbiguous = true
						owner = player.takeUnless { ownershipAmbiguous }
						ownerStandId = (id + offset).takeUnless { ownershipAmbiguous }
					}
					next != SlayerRole.OTHER && role == SlayerRole.OTHER -> {
						title = label
						nameOffset = offset
						role = next
					}
					next == SlayerRole.BOSS && role == next && SlayerNames.boss(title) == SlayerNames.boss(label) -> {
						title = label
						nameOffset = offset
					}
					next == SlayerRole.MECHANIC && role == next && sameWolfMinion(title, label) -> {
						title = label
						nameOffset = offset
					}
					next == SlayerRole.MINIBOSS && next == role -> title = label
					!statusLabel.matches(label) -> break
				}
			}
			count = offset
		}
		if (role == SlayerRole.OTHER && owner == null && !ownershipAmbiguous) return ordinary
		val wolf = role == SlayerRole.MECHANIC && SlayerNames.isWolfMinion(title)
		return SlayerTarget(
			role = role,
			bossName = SlayerNames.boss(title),
			owner = owner,
			standCount = count,
			wolfMinion = wolf,
			nameOffset = nameOffset,
			ownerStandId = ownerStandId,
			ownershipAmbiguous = ownershipAmbiguous,
		)
	}

	private fun sameWolfMinion(first: String, second: String): Boolean =
		SlayerNames.wolfMinion(first)?.let { it == SlayerNames.wolfMinion(second) } == true
}
