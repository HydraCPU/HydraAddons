package com.hydraaddons.dungeon.puzzles

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.dungeon.DungeonMapService
import com.hydraaddons.dungeon.DungeonRoomFrameResolver
import com.hydraaddons.dungeon.DungeonRoomGeometry
import com.hydraaddons.dungeon.DungeonRunState
import com.hydraaddons.dungeon.ResolvedRoomFrame
import com.hydraaddons.dungeon.ServerTickClock
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket
import net.minecraft.network.protocol.game.ClientboundSetTimePacket
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.roundToInt

object PuzzleSolversService {
	private val state = requireNotNull(ModuleRegistry.state(PuzzleSolversModule.ID))
	private val quizSolver = QuizClientSolver()
	private val solvers: List<ClientPuzzleSolver> = listOf(
		BlazeClientSolver(),
		BoulderClientSolver(),
		CreeperBeamClientSolver(),
		quizSolver,
		TeleportMazeClientSolver(),
		ThreeWeirdosClientSolver(),
		TicTacToeClientSolver(),
		WaterBoardClientSolver(),
		IceFillClientSolver(),
		IcePathClientSolver(),
	)
	private val activeSolvers: MutableSet<ClientPuzzleSolver> = Collections.newSetFromMap(IdentityHashMap())

	private val serverClock = ServerTickClock()
	private var lastLevel: ClientLevel? = null
	private var currentRoom: ResolvedRoomFrame? = null
	private var lastGridX = Int.MIN_VALUE
	private var lastGridZ = Int.MIN_VALUE
	private var wasInBoss = false
	var serverTicks: Long = 0L
		private set

	fun isEnabled(): Boolean = state.enabled

	fun resetWorld() {
		serverClock.reset()
		serverTicks = 0L
		lastLevel = null
		reset()
	}

	fun reset() {
		activeSolvers.clear()
		currentRoom = null
		lastGridX = Int.MIN_VALUE
		lastGridZ = Int.MIN_VALUE
		wasInBoss = false
		for (solver in solvers) solver.reset()
	}

	fun tick(mc: Minecraft) {
		val level = mc.level
		val player = mc.player
		if (level == null || player == null) {
			if (currentRoom != null || quizSolver.hasSession || lastLevel != null) {
				resetWorld()
			}
			return
		}
		if (lastLevel !== level) {
			lastLevel = level
			serverClock.reset()
			serverTicks = 0L
			reset()
		}
		advanceServerTicks(mc, serverClock.onClientTick())
		val inDungeon = DungeonMapService.inDungeon
		val inBoss = DungeonMapService.inBoss
		if (!state.enabled || !inDungeon) {
			if (currentRoom != null || quizSolver.hasSession || activeSolvers.isNotEmpty()) reset()
			wasInBoss = inBoss
			return
		}
		if (inBoss && !wasInBoss) {
			reset()
			wasInBoss = true
			return
		}
		wasInBoss = inBoss
		if (inBoss) return

		val rx = ((player.x - DungeonRoomGeometry.START_X) / DungeonRoomGeometry.ROOM_SIZE.toDouble()).roundToInt().coerceIn(0, 5)
		val rz = ((player.z - DungeonRoomGeometry.START_Z) / DungeonRoomGeometry.ROOM_SIZE.toDouble()).roundToInt().coerceIn(0, 5)
		if (rx != lastGridX || rz != lastGridZ || currentRoom == null) {
			val resolved = DungeonRoomFrameResolver.resolveTile(level, rx, rz)
			if (rx != lastGridX || rz != lastGridZ) {
				val exited = currentRoom
				lastGridX = rx
				lastGridZ = rz
				currentRoom = resolved
				if (exited != null) {
					for (solver in solvers) {
						if (activeSolvers.remove(solver)) solver.onRoomExit(mc)
					}
				}
				if (resolved != null) {
					for (solver in solvers) {
						if (solver.isEnabled(state)) {
							activeSolvers.add(solver)
							solver.onRoomEnter(mc, resolved)
						}
					}
				}
			} else if (resolved != null) {
				currentRoom = resolved
				for (solver in solvers) {
					if (solver.isEnabled(state)) {
						activeSolvers.add(solver)
						solver.onRoomEnter(mc, resolved)
					}
				}
			}
		}

		for (solver in solvers) {
			val enabled = solver.isEnabled(state)
			val wasActive = solver in activeSolvers
			if (enabled && !wasActive && currentRoom != null) {
				activeSolvers.add(solver)
				solver.onRoomEnter(mc, currentRoom!!)
			} else if (!enabled && wasActive) {
				activeSolvers.remove(solver)
				solver.onRoomExit(mc)
				solver.reset()
			}
		}
		if (!quizSolver.isEnabled(state) && quizSolver.hasSession) quizSolver.reset()

		for (solver in solvers) {
			if (solver.isEnabled(state)) solver.onClientTick(mc, state)
		}
	}

	fun onServerPing(mc: Minecraft, pingId: Int) {
		if (!WaterBoardTimerLabel.isServerTickPing(pingId)) return
		advanceServerTicks(mc, serverClock.onPing(pingId))
	}

	fun onSetTime(mc: Minecraft, packet: ClientboundSetTimePacket) {
		advanceServerTicks(mc, serverClock.onSetTime(packet.gameTime()))
	}

	private fun advanceServerTicks(mc: Minecraft, ticks: Int) {
		if (ticks <= 0) return
		val notify = state.enabled && DungeonMapService.inDungeon && !DungeonMapService.inBoss
		repeat(ticks) {
			serverTicks++
			if (notify) {
				for (solver in solvers) {
					if (solver.isEnabled(state)) solver.onServerTick(mc, state, serverTicks)
				}
			}
		}
	}

	fun onChat(mc: Minecraft, content: Component) {
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		val clean = DungeonRunState.stripFormatting(content.string)
		if (clean.isEmpty()) return
		for (solver in solvers) {
			if (solver.isEnabled(state)) solver.onChat(mc, state, clean, currentRoom, serverTicks)
		}
	}

	fun onPlayerPositionPacket(mc: Minecraft, packet: ClientboundPlayerPositionPacket) {
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		for (solver in solvers) {
			if (solver.isEnabled(state)) solver.onPlayerPositionPacket(mc, packet)
		}
	}

	fun onAddEntity(mc: Minecraft, packet: ClientboundAddEntityPacket) {
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		for (solver in solvers) {
			if (solver.isEnabled(state)) solver.onAddEntity(mc, packet)
		}
	}

	fun onRightClickBlock(mc: Minecraft, pos: BlockPos): Boolean {
		if (!state.enabled || !DungeonMapService.inDungeon) return false
		var cancel = false
		val inBoss = DungeonMapService.inBoss
		for (solver in solvers) {
			if (solver.isEnabled(state) && solver.onRightClickBlock(mc, state, pos, inBoss, serverTicks)) {
				cancel = true
			}
		}
		return cancel
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || !DungeonMapService.inDungeon || DungeonMapService.inBoss) return
		val partialTick = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
		for (solver in solvers) {
			if (solver.isEnabled(state)) solver.render(mc, state, serverTicks, partialTick)
		}
	}
}
