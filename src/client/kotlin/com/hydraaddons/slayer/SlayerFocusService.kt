package com.hydraaddons.slayer

import com.hydraaddons.mixin.BossHealthOverlayAccessor
import com.hydraaddons.module.ModuleRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.player.AbstractClientPlayer
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.scores.DisplaySlot

object SlayerFocusService {
	fun shouldHideEntity(entity: Entity): Boolean {
		val mc = Minecraft.getInstance() ?: return false
		val state = ModuleRegistry.state(SlayerFocusModule.ID) ?: return false
		if (!state.enabled) return false
		val player = mc.player ?: return false
		if (entity === player || entity is LocalPlayer) return false

		val kind = classify(entity)
		if (kind == EntityKind.OTHER) return false

		val settings = settingsOf(state)
		val customName = entity.customName?.string
		if (kind == EntityKind.MOB && customName != null && SlayerNames.isSlayerBossName(customName)) return false

		val info = EntityInfo(
			kind = kind,
			customName = customName,
			isPartyMember = kind == EntityKind.PLAYER && isPartyMember(mc, player.scoreboardName, entity.scoreboardName),
			isMiniboss = kind == EntityKind.MOB && SlayerNames.isMiniboss(customName),
		)
		if (!SlayerVisibilityPolicy.shouldHide(info, bossAlive = true, settings = settings)) return false

		return SlayerVisibilityPolicy.shouldHide(info, bossAlive = isBossAlive(mc), settings = settings)
	}

	fun isBossAlive(mc: Minecraft): Boolean {
		val sidebar = sidebarLines(mc)
		val bossBars = try {
			mc.gui.hud.bossOverlay?.let { overlay ->
				val events = (overlay as BossHealthOverlayAccessor).hydraaddons_getEvents()
				events.values.map { it.name.string }
			} ?: emptyList()
		} catch (_: Throwable) {
			emptyList()
		}
		return SlayerBossDetector.isBossAlive(sidebar, bossBars)
	}

	fun sidebarLines(mc: Minecraft): List<String> {
		return try {
			val connection = mc.connection ?: return emptyList()
			val scoreboard = connection.scoreboard() ?: return emptyList()
			val objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR) ?: return emptyList()
			scoreboard.listPlayerScores(objective)
				.sortedByDescending { it.value() }
				.map { entry -> entry.display()?.string ?: entry.owner() }
		} catch (_: Throwable) {
			emptyList()
		}
	}

	private fun classify(entity: Entity): EntityKind = when {
		entity is ArmorStand -> EntityKind.ARMOR_STAND
		entity is AbstractClientPlayer -> EntityKind.PLAYER
		entity is Mob -> EntityKind.MOB
		else -> EntityKind.OTHER
	}

	private fun isPartyMember(mc: Minecraft, localName: String, otherName: String): Boolean {
		if (localName.isEmpty() || otherName.isEmpty()) return false
		val connection = mc.connection ?: return false
		val scoreboard = connection.scoreboard() ?: return false
		val localTeam = scoreboard.getPlayerTeam(localName)
		if (localTeam != null && localTeam === scoreboard.getPlayerTeam(otherName)) return true

		val level = mc.level ?: return false
		val onlineNames = level.players().map { it.scoreboardName }
		val party = SlayerNames.extractPartyMembers(sidebarLines(mc), onlineNames)
		return party.any { it.equals(otherName, ignoreCase = true) }
	}

	private fun settingsOf(state: com.hydraaddons.module.ModuleState): SlayerFocusSettings = SlayerFocusSettings(
		hideMobs = state.bool(SlayerFocusModule.HIDE_MOBS),
		hidePlayers = state.bool(SlayerFocusModule.HIDE_PLAYERS),
		hideArmorStands = state.bool(SlayerFocusModule.HIDE_ARMOR_STANDS),
		keepPartyVisible = state.bool(SlayerFocusModule.KEEP_PARTY_VISIBLE),
		keepMinibossesVisible = state.bool(SlayerFocusModule.KEEP_MINIBOSSES_VISIBLE),
	)
}
