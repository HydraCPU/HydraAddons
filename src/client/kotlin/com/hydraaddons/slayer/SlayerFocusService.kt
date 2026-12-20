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
	@Volatile private var snapshot: SlayerSnapshot? = null

	fun tick(mc: Minecraft) {
		snapshot = null
		val state = ModuleRegistry.state(SlayerFocusModule.ID) ?: return
		if (!state.enabled || mc.player == null) return
		val level = mc.level ?: return
		val scoreboard = mc.connection?.scoreboard() ?: return
		val objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR)
		val sidebar = if (objective == null) emptyList() else scoreboard.listPlayerScores(objective)
			.sortedByDescending { it.value() }
			.map { it.display()?.string ?: it.owner() }
		val overlay = mc.gui.hud.bossOverlay as? BossHealthOverlayAccessor
		val bars = overlay?.hydraaddons_getEvents()?.values?.map { it.name.string }.orEmpty()
		snapshot = SlayerSnapshot.create(settingsOf(state), sidebar, bars) {
			level.players().map { it.scoreboardName }
		}
	}

	fun shouldHideEntity(entity: Entity): Boolean {
		val active = snapshot ?: return false
		val mc = Minecraft.getInstance()
		val player = mc.player ?: return false
		if (entity is LocalPlayer || entity.level() !== mc.level) return false
		val kind = classify(entity)
		if (kind == EntityKind.OTHER) return false
		val settings = active.settings
		val name = if (kind == EntityKind.MOB) entity.customName?.string else null
		if (name != null && SlayerNames.isSlayerBossName(name)) return false
		val info = EntityInfo(
			kind = kind,
			customName = name,
			isPartyMember = kind == EntityKind.PLAYER && settings.hidePlayers && settings.keepPartyVisible &&
				(entity.scoreboardName in active.party || sameTeam(mc, player.scoreboardName, entity.scoreboardName)),
			isMiniboss = settings.keepMinibossesVisible && SlayerNames.isMiniboss(name),
		)
		return SlayerVisibilityPolicy.shouldHide(info, bossAlive = true, settings)
	}

	private fun sameTeam(mc: Minecraft, local: String, other: String): Boolean {
		val scoreboard = mc.connection?.scoreboard() ?: return false
		val team = scoreboard.getPlayerTeam(local) ?: return false
		return team === scoreboard.getPlayerTeam(other)
	}

	private fun classify(entity: Entity): EntityKind = when {
		entity is ArmorStand -> EntityKind.ARMOR_STAND
		entity is AbstractClientPlayer -> EntityKind.PLAYER
		entity is Mob -> EntityKind.MOB
		else -> EntityKind.OTHER
	}

	private fun settingsOf(state: com.hydraaddons.module.ModuleState): SlayerFocusSettings = SlayerFocusSettings(
		hideMobs = state.bool(SlayerFocusModule.HIDE_MOBS),
		hidePlayers = state.bool(SlayerFocusModule.HIDE_PLAYERS),
		hideArmorStands = state.bool(SlayerFocusModule.HIDE_ARMOR_STANDS),
		keepPartyVisible = state.bool(SlayerFocusModule.KEEP_PARTY_VISIBLE),
		keepMinibossesVisible = state.bool(SlayerFocusModule.KEEP_MINIBOSSES_VISIBLE),
	)
}
