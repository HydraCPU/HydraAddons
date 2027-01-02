package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.dungeon.f7.F7HubService
import com.hydraaddons.dungeon.puzzles.PuzzleSolversService
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.gui.HudPanelSource
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.multiplayer.PlayerInfo
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket
import net.minecraft.world.entity.monster.zombie.Zombie
import net.minecraft.world.item.MapItem
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.StainedGlassBlock
import net.minecraft.world.level.block.StainedGlassPaneBlock
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes
import net.minecraft.world.level.saveddata.maps.MapItemSavedData
import net.minecraft.world.scores.DisplaySlot
import net.minecraft.world.scores.PlayerTeam

object DungeonMapService : HudPanelSource {
	private val state = requireNotNull(ModuleRegistry.state(DungeonMapModule.ID))
	private val runState = DungeonRunState()
	private val scanner = DungeonWorldScanner()
	private val roomSecrets = DungeonRoomSecretsTracker()
	private val knownWitherDoors = mutableSetOf<Triple<Int, Int, Boolean>>()
	private var lastVanilla = ParsedVanillaMap()
	private var lastScanned = ScannedDungeonLayout()
	private var lastSnapshot: DungeonSnapshot? = null
	private var tickCounter = 0
	private var lastVersion = -1L
	private var lastEnabled = false
	private var lastInDungeon = false
	private var openedWitherDoors = 0

	@Volatile private var basePanel: HudPanel = DungeonMapPanel.build(state, null, false)
	@Volatile private var hiddenBasePanel: HudPanel = DungeonMapPanel.build(state, null, false, screenAllowed = false)

	override val panel: HudPanel
		get() {
			val base = basePanel
			if (!base.visible) return base
			if (DungeonMapTabLayer.submitted) return hiddenBasePanel
			val screen = Minecraft.getInstance().gui.screen()
			val allowed = DungeonScreenPolicy.allows(
				hasScreen = screen != null,
				isInventory = screen is InventoryScreen,
				isChat = screen is ChatScreen,
			)
			return if (allowed) base else hiddenBasePanel
		}

	fun clear() {
		DungeonMapTabLayer.clear()
		runState.reset()
		PlayerHeadCache.clear()
		scanner.clear()
		roomSecrets.clear()
		knownWitherDoors.clear()
		lastVanilla = ParsedVanillaMap()
		lastScanned = ScannedDungeonLayout()
		lastSnapshot = null
		tickCounter = 0
		openedWitherDoors = 0
		publish()
	}

	val inDungeon: Boolean get() = runState.inDungeon
	val inBoss: Boolean get() = runState.stats.inBoss
	val isPaulActive: Boolean get() = DungeonMayorService.paulActive
	val witherKeys: Int get() = runState.witherKeys
	val hasBloodKey: Boolean get() = runState.hasBloodKey
	val snapshot: DungeonSnapshot? get() = lastSnapshot
	val stats: DungeonStats? get() = if (runState.inDungeon) runState.stats else null
	val witherDoorsOpened: Int get() = openedWitherDoors
	val lastRoomSecretsFound: Int get() = runState.lastActionBarSecretsFound
	val lastRoomSecretsTotal: Int get() = runState.lastActionBarSecretsTotal

	fun playerClass(name: String): DungeonClass =
		runState.playerClasses[name]
			?: runState.playerClasses.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
			?: DungeonClass.UNKNOWN

	fun isKnownTeammate(name: String): Boolean = runState.playerClasses.keys.any { it.equals(name, ignoreCase = true) }

	fun isPlayerDead(name: String): Boolean = runState.deadPlayers.any { it.equals(name, ignoreCase = true) }

	fun partyMemberCount(): Int = maxOf(runState.teamOrder.size, runState.playerClasses.size)

	fun scannedRoom(cell: Int): ScannedRoom? {
		if (cell !in 0 until 36) return null
		return lastScanned.cells[(cell % 6) to (cell / 6)]
	}

	fun doorTypeAt(edgeIndex: Int): DoorType? {
		if (edgeIndex !in 0 until DoorEspState.EDGE_COUNT) return null
		val row = edgeIndex / DoorEspState.GRID_SIDE
		val col = edgeIndex % DoorEspState.GRID_SIDE
		if ((row and 1) == (col and 1)) return null
		val horizontal = (row and 1) == 0
		val doorCol = col / 2
		val doorRow = row / 2
		lastVanilla.doors.firstOrNull { it.col == doorCol && it.row == doorRow && it.horizontal == horizontal }?.let {
			if (it.type == DoorType.WITHER || it.type == DoorType.BLOOD || it.type == DoorType.ENTRANCE) return it.type
		}
		lastScanned.doors.firstOrNull { it.col == doorCol && it.row == doorRow && it.horizontal == horizontal }?.let {
			if (it.type == DoorType.WITHER || it.type == DoorType.BLOOD || it.type == DoorType.ENTRANCE) return it.type
		}
		return null
	}

	private fun anyDungeonFeatureEnabled(): Boolean =
		state.enabled ||
			DoorEspService.isEnabled() ||
			DungeonWaypointsService.isEnabled() ||
			PuzzleSolversService.isEnabled() ||
			StarMobEspService.isEnabled() ||
			AutoCloseChestService.isEnabled() ||
			DoorKeysService.isEnabled() ||
			RoomAlertsService.isEnabled() ||
			ScoreAlertsService.isEnabled() ||
			IHateDoorsService.isEnabled() ||
			BreakerHelperService.isEnabled() ||
			ChestProfitService.isEnabled() ||
			DungeonAbilitiesService.isEnabled() ||
			MaskTimersService.isEnabled() ||
			BloodCampService.isEnabled() ||
			SecretsService.isEnabled() ||
			LeapMenuService.isEnabled() ||
			TeammateEspService.isEnabled() ||
			ArchitectDraftService.isEnabled() ||
			AutoGfsService.isEnabled() ||
			RunSplitsService.isEnabled() ||
			PartyHelperService.isEnabled() ||
			AutoRequeueService.isEnabled() ||
			RagnarockService.isEnabled() ||
			BossbarHealthService.isEnabled() ||
			MageBeamService.isEnabled() ||
			TerracottaTimerService.isEnabled() ||
			AutoGyroService.isEnabled() ||
			LividSolverService.isEnabled() ||
			F7HubService.isAnyEnabled()

	private fun resetDependentServices() {
		PlayerHeadCache.clear()
		DoorEspService.reset()
		DungeonWaypointsService.reset()
		PuzzleSolversService.reset()
		StarMobEspService.reset()
		DoorKeysService.reset()
		RoomAlertsService.reset()
		ScoreAlertsService.reset()
		IHateDoorsService.reset()
		BreakerHelperService.reset()
		DungeonAbilitiesService.reset()
		MaskTimersService.reset()
		BloodCampService.reset()
		SecretsService.reset()
		LeapMenuService.reset()
		ArchitectDraftService.reset()
		AutoGfsService.reset()
		RunSplitsService.reset()
		AutoRequeueService.reset()
		RagnarockService.reset()
		MageBeamService.reset()
		TerracottaTimerService.reset()
		AutoGyroService.reset()
		LividSolverService.reset()
		F7HubService.reset()
	}

	fun chat(content: Component) {
		if (!anyDungeonFeatureEnabled() && !runState.inDungeon) return
		val text = content.string
		if (text.isEmpty()) return
		val wasInBoss = runState.stats.inBoss
		val selfName = Minecraft.getInstance().player?.gameProfile?.name().orEmpty()
		runState.onChat(text, selfName)
		if (LeapMenuLogic.parseDoorOpener(text) != null) {
			openedWitherDoors++
		}
		if (text.contains("Mort: Here, I found this map")) {
			DungeonMayorService.refreshIfNeeded()
			scanner.clear()
			roomSecrets.clear()
			knownWitherDoors.clear()
			lastVanilla = ParsedVanillaMap()
			lastScanned = ScannedDungeonLayout()
			openedWitherDoors = 0
			resetDependentServices()
		}
		if (wasInBoss != runState.stats.inBoss) publish()
	}

	fun actionBar(content: Component) {
		if (!runState.inDungeon) return
		val prevFound = runState.lastActionBarSecretsFound
		val prevTotal = runState.lastActionBarSecretsTotal
		runState.onActionBar(content.string)
		if (runState.lastActionBarSecretsFound != prevFound || runState.lastActionBarSecretsTotal != prevTotal) {
			val snap = lastSnapshot ?: return
			roomSecrets.record(
				cells = snap.cells,
				currentCell = snap.currentCell,
				gridCols = snap.gridCols,
				found = runState.lastActionBarSecretsFound,
				total = runState.lastActionBarSecretsTotal,
			)
		}
	}

	fun entityEvent(packet: ClientboundEntityEventPacket) {
		if (!runState.inDungeon || runState.stats.inBoss || !runState.stats.floor.hasMimic || runState.stats.mimicKilled) return
		if (packet.eventId.toInt() != 3) return
		val level = Minecraft.getInstance().level ?: return
		val entity = packet.getEntity(level) as? Zombie ?: return
		if (entity.isBaby) runState.markMimicKilled()
	}

	fun tick(mc: Minecraft) {
		val level = mc.level
		val player = mc.player
		if (level == null || player == null) {
			if (lastSnapshot != null || runState.inDungeon) clear()
			return
		}
		tickCounter++
		val versionChanged = lastVersion != ModuleRegistry.version || lastEnabled != state.enabled
		if (!anyDungeonFeatureEnabled()) {
			if (versionChanged) publish()
			return
		}

		if (tickCounter % 5 == 1 || versionChanged) {
			val wasInDungeon = runState.inDungeon
			val previousFloor = runState.stats.floor
			runState.updateScoreboard(readScoreboard(level))
			if (runState.inDungeon) {
				runState.updateTabList(readTabList(mc))
				if (!wasInDungeon || previousFloor != runState.stats.floor) {
					DungeonMayorService.refreshIfNeeded()
					scanner.clear()
					roomSecrets.clear()
					knownWitherDoors.clear()
					lastVanilla = ParsedVanillaMap()
					lastScanned = ScannedDungeonLayout()
					resetDependentServices()
				}
			} else if (wasInDungeon) {
				scanner.clear()
				roomSecrets.clear()
				knownWitherDoors.clear()
				lastVanilla = ParsedVanillaMap()
				lastScanned = ScannedDungeonLayout()
				lastSnapshot = null
				resetDependentServices()
			}
		}

		if (!runState.inDungeon) {
			if (versionChanged || lastInDungeon || state.bool(DungeonMapModule.PREVIEW)) publish()
			return
		}

		val wasInBoss = runState.stats.inBoss
		runState.updatePlayerPosition(player.x, player.y, player.z)
		if (wasInBoss != runState.stats.inBoss) publish()

		val cheat = state.bool(DungeonMapModule.CHEAT)
		if (tickCounter % 2 == 1 || versionChanged) {
			readMapData(mc, level)?.let { mapData ->
				val rawMarkers = extractMarkers(mapData, player.gameProfile.name())
				val parsed = DungeonMapParser.parse(mapData.colors, runState.stats.floor, rawMarkers)
				if (parsed.valid) {
					lastVanilla = parsed
					for (door in parsed.doors) {
						if (door.type == DoorType.WITHER) {
							knownWitherDoors.add(Triple(door.col, door.row, door.horizontal))
						}
					}
				}
			}
		}

		if (tickCounter % 2 == 1 || versionChanged) {
			lastScanned = scanner.scan(ClientLevelBlockSampler(level), runState.stats.floor)
			for (door in lastScanned.doors) {
				if (door.type == DoorType.WITHER) {
					knownWitherDoors.add(Triple(door.col, door.row, door.horizontal))
				}
			}
		}

		if (!state.enabled && !RoomAlertsService.isEnabled()) {
			if (versionChanged) publish()
			return
		}

		val livePlayers = readLivePlayers(mc, level)
		val merged = DungeonMapMerger.merge(
			vanilla = lastVanilla,
			scanned = lastScanned,
			cheat = cheat,
			livePlayers = livePlayers,
			playerClasses = runState.playerClasses,
			deadPlayers = runState.deadPlayers,
			knownWitherDoors = knownWitherDoors,
		)

		val enrichedCells = roomSecrets.apply(merged.cells)

		val floor = runState.stats.floor
		val currentCell = if (inDungeonBounds(player.x, player.z)) {
			DungeonWorldScanner.worldToCellIndex(player.x, player.z, floor.cols, floor.rows)
		} else -1

		val unknownCount = enrichedCells.values.count { !it.explored || it.type == RoomType.UNKNOWN }
		val scannedSecrets = DungeonMapPanel.sumUniqueSecrets(enrichedCells)
		val effectiveSecretsTotal = if (runState.stats.secretsTotalEstimate > 0) runState.stats.secretsTotalEstimate else scannedSecrets
		val stats = runState.stats.copy(
			unknownRooms = unknownCount,
			secretsTotalEstimate = effectiveSecretsTotal,
		)

		lastSnapshot = DungeonSnapshot(
			gridCols = floor.cols,
			gridRows = floor.rows,
			cells = enrichedCells,
			doors = merged.doors,
			players = if (state.enabled) merged.players.map { marker ->
				if (marker.self) marker else marker.copy(headHex = PlayerHeadCache.hexFor(mc, marker))
			} else merged.players,
			stats = stats,
			currentCell = currentCell,
		)
		publish()
	}

	private fun publish() {
		lastVersion = ModuleRegistry.version
		lastEnabled = state.enabled
		lastInDungeon = runState.inDungeon
		val autoPaul = DungeonMayorService.paulActive
		val next = DungeonMapPanel.build(state, lastSnapshot, runState.inDungeon, screenAllowed = true, autoPaul = autoPaul)
		if (next != basePanel) {
			basePanel = next
			hiddenBasePanel = DungeonMapPanel.build(state, lastSnapshot, runState.inDungeon, screenAllowed = false, autoPaul = autoPaul)
		}
	}

	private fun readScoreboard(level: ClientLevel): List<String> {
		val scoreboard = level.scoreboard
		val objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR) ?: return emptyList()
		val entries = scoreboard.listPlayerScores(objective)
		if (entries.isEmpty()) return emptyList()
		return entries.asSequence()
			.filter { !it.isHidden }
			.sortedByDescending { it.value }
			.map { entry ->
				val display = entry.display
				if (display != null) {
					display.string
				} else {
					val team = scoreboard.getPlayersTeam(entry.owner)
					PlayerTeam.formatNameForTeam(team, entry.ownerName()).string
				}
			}
			.toList()
	}

	private fun readTabList(mc: Minecraft): List<String> {
		val connection = mc.connection ?: return emptyList()
		val order = compareByDescending<PlayerInfo> { it.tabListOrder }
			.thenBy { it.gameMode == GameType.SPECTATOR }
			.thenBy { it.team?.name.orEmpty() }
			.thenBy(String.CASE_INSENSITIVE_ORDER) { it.profile.name() }
		return connection.listedOnlinePlayers.sortedWith(order).map { info ->
			val display = info.tabListDisplayName
			if (display != null) {
				display.string
			} else {
				PlayerTeam.formatNameForTeam(info.team, Component.literal(info.profile.name())).string
			}
		}
	}

	private fun readMapData(mc: Minecraft, level: ClientLevel): MapItemSavedData? {
		val inventory = mc.player?.inventory ?: return null
		val slot8 = inventory.getItem(8)
		slot8.get(DataComponents.MAP_ID)?.let { id ->
			MapItem.getSavedData(id, level)?.let { return it }
		}
		for (slot in 0..8) {
			if (slot == 8) continue
			val stack = inventory.getItem(slot)
			val id = stack.get(DataComponents.MAP_ID) ?: continue
			MapItem.getSavedData(id, level)?.let { return it }
		}
		return null
	}

	private fun extractMarkers(mapData: MapItemSavedData, selfName: String): List<RawMapMarker> {
		val markers = mapData.decorations.mapNotNull { deco ->
			val self = when (deco.type()) {
				MapDecorationTypes.FRAME -> true
				MapDecorationTypes.PLAYER, MapDecorationTypes.BLUE_MARKER, MapDecorationTypes.RED_MARKER -> false
				else -> return@mapNotNull null
			}
			val label = deco.name().map { DungeonRunState.stripFormatting(it.string) }.orElse("")
			RawMapMarker(deco.x().toInt(), deco.y().toInt(), deco.rot().toInt(), self, label)
		}
		return DungeonMapPlayers.assignNames(markers, runState.teamOrder, runState.deadPlayers, selfName)
	}

	private fun readLivePlayers(mc: Minecraft, level: ClientLevel): List<PlayerMarker> {
		val local = mc.player ?: return emptyList()
		val localName = local.gameProfile.name()
		val result = mutableListOf<PlayerMarker>()
		for (entity in level.players()) {
			val isSelf = entity === local
			val name = entity.gameProfile.name()
			if (!isSelf && name !in runState.playerClasses) continue
			if (!inDungeonBounds(entity.x, entity.z)) continue
			val (gx, gz) = DungeonWorldScanner.worldToGrid(entity.x, entity.z)
			val yaw = ((entity.yRot % 360f) + 360f) % 360f
			result.add(
				PlayerMarker(
					name = if (isSelf) localName else name,
					dungeonClass = runState.playerClasses[name] ?: DungeonClass.UNKNOWN,
					x = gx,
					z = gz,
					yaw = yaw,
					self = isSelf,
					dead = entity.isSpectator || name in runState.deadPlayers,
				)
			)
		}
		return result
	}

	private fun inDungeonBounds(x: Double, z: Double): Boolean = x in -205.0..15.0 && z in -205.0..15.0

	private class ClientLevelBlockSampler(private val level: ClientLevel) : DungeonBlockSampler {
		private val pos = BlockPos.MutableBlockPos()

		override fun isChunkLoaded(chunkX: Int, chunkZ: Int): Boolean = level.hasChunk(chunkX, chunkZ)

		override fun sample(x: Int, y: Int, z: Int): ScanBlock {
			val state = level.getBlockState(pos.set(x, y, z))
			if (state.isAir) return ScanBlock.AIR
			return classify(state.block)
		}

		override fun blockString(x: Int, y: Int, z: Int): String = level.getBlockState(pos.set(x, y, z)).block.toString()

		private fun classify(block: Block): ScanBlock = when {
			block === Blocks.GOLD_BLOCK -> ScanBlock.GOLD_BLOCK
			block === Blocks.BEDROCK -> ScanBlock.BEDROCK
			block === Blocks.OAK_PLANKS || block === Blocks.CHEST -> ScanBlock.SKIPPED_CORE
			block === Blocks.TRAPPED_CHEST -> ScanBlock.TRAPPED_CHEST
			block === Blocks.COAL_BLOCK -> ScanBlock.COAL_BLOCK
			block === Blocks.DYED_TERRACOTTA.red() -> ScanBlock.RED_TERRACOTTA
			block === Blocks.INFESTED_CHISELED_STONE_BRICKS -> ScanBlock.ENTRANCE_DOOR
			block === Blocks.GLASS || block === Blocks.GLASS_PANE || block is StainedGlassBlock || block is StainedGlassPaneBlock -> ScanBlock.GLASS
			else -> ScanBlock.SOLID
		}
	}
}
