package com.hydraaddons.dungeon.f7

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.client.VanillaClickController
import com.hydraaddons.dungeon.DungeonRunState
import com.hydraaddons.dungeon.MouseQuantizerLogic
import com.hydraaddons.gui.GuiController
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.gui.HudPanelSource
import com.hydraaddons.mixin.KeyMappingAccessor
import com.hydraaddons.mixin.MinecraftInvoker
import com.hydraaddons.module.HudPosition
import com.hydraaddons.util.VanillaClickButton
import com.hydraaddons.util.monotonicMillis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gizmos.Gizmos
import net.minecraft.gizmos.TextGizmo
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.decoration.ItemFrame
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.ButtonBlock
import net.minecraft.world.level.block.LeverBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.sqrt
import kotlin.random.Random

object SimonSaysService : HudPanelSource {
	private val state = requireNotNull(ModuleRegistry.state(SimonSaysModule.ID))
	private val tracker = SimonSaysTracker()
	private val breakGuard = SimonSaysBreakGuard()
	private val autoController = SimonSaysAutoController()
	private val rotationStepper = SimonSaysRotationStepper()
	private val deviceRegex = Regex("""(.+) (activated|completed) a (terminal|device|lever)! \((\d)/(\d)\)""")
	private val stormDeathLine = "[BOSS] Storm: I should have known that I stood no chance."
	private val startLine = "[BOSS] Goldor: Who dares trespass into my domain?"
	private val deviceCenter = Vec3(110.5, 121.5, 93.5)
	private val startButtonCenter = Vec3(110.5, 121.5, 91.5)
	private val standBox = AABB(108.0, 120.0, 90.0, 115.0, 125.0, 95.0)
	private val lastKnownPositions = HashMap<String, Vec3>()

	private var running = false
	private var startUsesCrosshair = false
	private var suppressStartReset = false
	private var suppressNextStartReset = false
	private var aimReady = false
	private var aimOffsetY = 0.0
	private var aimOffsetZ = 0.0
	@Volatile private var bannerText: String? = null
	@Volatile private var bannerUntilMs = 0L
	private var lastVersion = -1L

	@Volatile override var panel: HudPanel =
		F7HudPanelHelper.buildEditorStub(SimonSaysModule.ID, state, SimonSaysModule.POSITION, listOf("SS: 3/5"))
		private set

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		tracker.resetSolver()
		breakGuard.reset()
		autoController.reset()
		rotationStepper.reset()
		lastKnownPositions.clear()
		running = false
		startUsesCrosshair = false
		suppressStartReset = false
		suppressNextStartReset = false
		aimReady = false
		aimOffsetY = 0.0
		aimOffsetZ = 0.0
		bannerText = null
		bannerUntilMs = 0L
		syncPanel()
	}

	private fun clearAutoAim() {
		rotationStepper.reset()
		autoController.clearPending()
		aimReady = false
	}

	fun tick(mc: Minecraft) {
		syncPanel()
		suppressNextStartReset = false
		if (!state.enabled || F7HubService.f7Phase != 3) {
			clearAutoAim()
			return
		}
		val level = mc.level ?: return
		val player = mc.player ?: return
		for (p in level.players()) {
			lastKnownPositions[p.gameProfile.name()] = p.position()
		}
		val now = monotonicMillis()
		autoController.expirePendingIfStale(now)

		if (running || tracker.hasActiveSequence()) {
			val (_, activeStand) = standStatus(mc)
			if (activeStand) {
				running = false
				tracker.resetSolver()
				autoController.reset()
				clearAutoAim()
				return
			}
		}

		if (player.isDeadOrDying || mc.gui.screen() != null || GuiController.isOpen()) {
			clearAutoAim()
			return
		}

		val mode = SimonSaysAutoMode.fromIndex(state.int(SimonSaysModule.AUTO_MODE))
		val rotMode = SimonSaysRotationMode.fromIndex(state.int(SimonSaysModule.ROTATION_MODE))
		val startClicks = state.number(SimonSaysModule.START_CLICKS).toInt().coerceIn(1, 10)
		val startDelayMs = state.number(SimonSaysModule.START_DELAY).toLong().coerceIn(50L, 1250L)

		if (autoController.startActive) {
			val hitStart = (mc.hitResult as? BlockHitResult)?.takeIf { it.type == HitResult.Type.BLOCK }?.blockPos ==
				BlockPos(SimonSaysTracker.START_BUTTON.x, SimonSaysTracker.START_BUTTON.y, SimonSaysTracker.START_BUTTON.z)
			if (player.distanceToSqr(startButtonCenter) > 25.0 ||
				(mode == SimonSaysAutoMode.AUTO && rotMode != SimonSaysRotationMode.NONE && !hitStart)
			) {
				autoController.reset()
				clearAutoAim()
				return
			}
			if (mode != SimonSaysAutoMode.AUTO) {
				running = true
				autoController.reset()
				return
			}
			if (rotMode != SimonSaysRotationMode.NONE) {
				return
			}
			val gameMode = mc.gameMode ?: return
			if (!VanillaClickController.canVanillaInteract(mc) || player.isUsingItem || player.isHandsBusy || gameMode.isDestroying) {
				return
			}
			if (autoController.canSendStartClick(now, startClicks)) {
				val shouldReset = autoController.shouldResetOnStartClick(startClicks)
				if (shouldReset) tracker.resetSolver()
				suppressStartReset = !shouldReset
				try {
					autoController.markClickSent(SimonSaysTracker.START_BUTTON, now, F7HubService.serverTick)
					val ok = clickBlock(mc, SimonSaysTracker.START_BUTTON, useRaycast = false)
					if (ok) {
						val finished = autoController.confirmSentClick(SimonSaysTracker.START_BUTTON, now, startClicks, startDelayMs)
						if (finished) {
							running = true
							if (!breakGuard.watchingBreak) {
								val (_, hasDeviceActiveStand) = standStatus(mc)
								if (!hasDeviceActiveStand) breakGuard.onStart(F7HubService.serverTick)
							}
						}
					} else {
						autoController.clearPending()
					}
				} finally {
					suppressStartReset = false
				}
			}
			return
		}

		if (mode == SimonSaysAutoMode.TRIGGERBOT) {
			clearAutoAim()
			return
		}

		if (mode != SimonSaysAutoMode.AUTO) {
			clearAutoAim()
			return
		}

		if (!running && tracker.solution.isNotEmpty()) {
			val (_, activeStand) = standStatus(mc)
			if (!activeStand) running = true
		}
		if (!running) {
			clearAutoAim()
			return
		}
		if (player.distanceToSqr(startButtonCenter) > 25.0) {
			clearAutoAim()
			return
		}
		if (rotMode != SimonSaysRotationMode.NONE) {
			return
		}

		val gameMode = mc.gameMode ?: return
		if (!VanillaClickController.canVanillaInteract(mc) || player.isUsingItem || player.isHandsBusy || gameMode.isDestroying) {
			return
		}
		val next = tracker.solution.firstOrNull()?.button ?: return
		val nextBp = BlockPos(next.x, next.y, next.z)
		if (level.getBlockState(nextBp).block !== Blocks.STONE_BUTTON) return
		val delayMs = state.number(SimonSaysModule.AUTO_DELAY).toLong().coerceIn(50L, 500L)
		if (!autoController.canClickTarget(now, delayMs)) return

		autoController.markClickSent(next, now, F7HubService.serverTick)
		val ok = clickBlock(mc, next, useRaycast = false)
		if (ok) {
			autoController.confirmSentClick(next, now, startClicks, startDelayMs)
		} else {
			autoController.clearPending()
		}
	}

	fun beforeAttack(mc: Minecraft): Boolean {
		if (!state.enabled || F7HubService.f7Phase != 3) return false
		if (!VanillaClickController.canVanillaInteract(mc)) return false
		val level = mc.level ?: return false
		val player = mc.player ?: return false
		val gameMode = mc.gameMode ?: return false
		if (player.isDeadOrDying || player.isUsingItem || player.isHandsBusy || gameMode.isDestroying) return false
		if ((mc.options.keyUse as KeyMappingAccessor).hydraaddons_clickCount() > 0) return false
		val mode = SimonSaysAutoMode.fromIndex(state.int(SimonSaysModule.AUTO_MODE))
		val rotMode = SimonSaysRotationMode.fromIndex(state.int(SimonSaysModule.ROTATION_MODE))
		val now = monotonicMillis()

		if (autoController.startActive) {
			if (mode != SimonSaysAutoMode.AUTO || rotMode == SimonSaysRotationMode.NONE) return false
			if (player.distanceToSqr(startButtonCenter) > 25.0) return false
			val startClicks = state.number(SimonSaysModule.START_CLICKS).toInt().coerceIn(1, 10)
			val startDelayMs = state.number(SimonSaysModule.START_DELAY).toLong().coerceIn(50L, 1250L)
			if (!autoController.canSendStartClick(now, startClicks)) return false
			(mc as MinecraftInvoker).hydraaddons_pick(1.0f)
			val startBp = BlockPos(SimonSaysTracker.START_BUTTON.x, SimonSaysTracker.START_BUTTON.y, SimonSaysTracker.START_BUTTON.z)
			val hit = mc.hitResult as? BlockHitResult ?: return false
			if (hit.type != HitResult.Type.BLOCK || hit.blockPos != startBp) return false
			val shouldReset = autoController.shouldResetOnStartClick(startClicks)
			if (shouldReset) tracker.resetSolver()
			suppressNextStartReset = !shouldReset
			autoController.markClickSent(SimonSaysTracker.START_BUTTON, now, F7HubService.serverTick)
			val queued = VanillaClickController.queueKeybindClick(mc, VanillaClickButton.RIGHT, repick = false)
			if (queued) {
				val finished = autoController.confirmSentClick(SimonSaysTracker.START_BUTTON, now, startClicks, startDelayMs)
				if (finished) {
					running = true
					if (!breakGuard.watchingBreak) {
						val (_, hasDeviceActiveStand) = standStatus(mc)
						if (!hasDeviceActiveStand) breakGuard.onStart(F7HubService.serverTick)
					}
				}
			} else {
				suppressNextStartReset = false
				autoController.clearPending()
			}
			return queued
		}

		if (mode == SimonSaysAutoMode.TRIGGERBOT) {
			if (!autoController.canTriggerbotClick(F7HubService.serverTick)) return false
			val expected = tracker.solution.firstOrNull() ?: return false
			val expectedBp = BlockPos(expected.button.x, expected.button.y, expected.button.z)
			if (level.getBlockState(expectedBp).block !== Blocks.STONE_BUTTON) return false
			(mc as MinecraftInvoker).hydraaddons_pick(1.0f)
			val hit = mc.hitResult as? BlockHitResult ?: return false
			if (hit.type != HitResult.Type.BLOCK || hit.blockPos != expectedBp) return false
			val queued = VanillaClickController.queueKeybindClick(mc, VanillaClickButton.RIGHT, repick = false)
			if (queued) {
				autoController.markClickSent(expected.button, now, F7HubService.serverTick)
				autoController.clearPending()
			}
			return queued
		}

		if (mode != SimonSaysAutoMode.AUTO || rotMode == SimonSaysRotationMode.NONE) return false
		if (!running || player.distanceToSqr(startButtonCenter) > 25.0) return false
		val next = tracker.solution.firstOrNull()?.button ?: return false
		val nextBp = BlockPos(next.x, next.y, next.z)
		if (level.getBlockState(nextBp).block !== Blocks.STONE_BUTTON) return false
		val delayMs = state.number(SimonSaysModule.AUTO_DELAY).toLong().coerceIn(50L, 500L)
		if (!autoController.canClickTarget(now, delayMs)) return false
		if (rotationStepper.currentTarget() != next || !aimReady) return false
		(mc as MinecraftInvoker).hydraaddons_pick(1.0f)
		val hit = mc.hitResult as? BlockHitResult ?: return false
		if (hit.type != HitResult.Type.BLOCK || hit.blockPos != nextBp) {
			rotationStepper.reset()
			aimReady = false
			return false
		}
		val startClicks = state.number(SimonSaysModule.START_CLICKS).toInt().coerceIn(1, 10)
		val startDelayMs = state.number(SimonSaysModule.START_DELAY).toLong().coerceIn(50L, 1250L)
		autoController.markClickSent(next, now, F7HubService.serverTick)
		val queued = VanillaClickController.queueKeybindClick(mc, VanillaClickButton.RIGHT, repick = false)
		if (queued) {
			autoController.confirmSentClick(next, now, startClicks, startDelayMs)
			rotationStepper.reset()
			aimReady = false
		} else {
			autoController.clearPending()
		}
		return queued
	}

	fun onFrameRender(mc: Minecraft) {
		if (!state.enabled || F7HubService.f7Phase != 3) return
		if (SimonSaysAutoMode.fromIndex(state.int(SimonSaysModule.AUTO_MODE)) != SimonSaysAutoMode.AUTO) return
		val rotMode = SimonSaysRotationMode.fromIndex(state.int(SimonSaysModule.ROTATION_MODE))
		if (rotMode == SimonSaysRotationMode.NONE) {
			aimReady = true
			return
		}
		if (!running || autoController.startActive) return
		val player = mc.player ?: return
		val level = mc.level ?: return
		if (player.isDeadOrDying || mc.gui.screen() != null || GuiController.isOpen() || player.distanceToSqr(startButtonCenter) > 25.0) {
			rotationStepper.reset()
			aimReady = false
			return
		}
		val startClicks = state.number(SimonSaysModule.START_CLICKS).toInt().coerceIn(1, 10)
		val target = autoController.pickAimTarget(tracker.solution, tracker.isSkipOver, startClicks) ?: return
		val now = monotonicMillis()
		if (rotationStepper.currentTarget() != target) {
			aimOffsetY = Random.nextDouble(-0.045, 0.045)
			aimOffsetZ = Random.nextDouble(-0.075, 0.075)
			aimReady = false
			val dur = state.number(SimonSaysModule.ROTATION_TIME).toInt().coerceIn(50, 500)
			rotationStepper.begin(target, rotMode, dur, now)
		}
		val targetBp = BlockPos(target.x, target.y, target.z)
		val existingHit = player.pick(5.0, 1.0f, false) as? BlockHitResult
		if (existingHit?.type == HitResult.Type.BLOCK && existingHit.blockPos == targetBp) {
			aimReady = true
			return
		}
		val blockState = level.getBlockState(targetBp)
		val depth = (if (blockState.block === Blocks.STONE_BUTTON && blockState.getValue(ButtonBlock.POWERED)) 1.0 else 2.0) / 16.0
		val aimPoint = Vec3(target.x + 1.0 - depth * 0.5, target.y + 0.5 + aimOffsetY, target.z + 0.5 + aimOffsetZ)
		val eye = player.eyePosition
		val dx = aimPoint.x - eye.x
		val dy = aimPoint.y - eye.y
		val dz = aimPoint.z - eye.z
		val targetYaw = Math.toDegrees(atan2(-dx, dz))
		val targetPitch = Math.toDegrees(-atan2(dy, sqrt(dx * dx + dz * dz))).coerceIn(-90.0, 90.0)
		val sens = mc.options.sensitivity().get()
		val scoped = MouseQuantizerLogic.isScopedSensitivity(mc.options.cameraType.isFirstPerson, player.isScoping)
		val step = rotationStepper.sampleDeltaCounts(player.yRot, player.xRot, targetYaw, targetPitch, sens, scoped, now)
		if (step.yawCounts != 0L || step.pitchCounts != 0L) {
			val turnUnits = MouseQuantizerLogic.turnUnitsPerCount(sens, scoped)
			player.turn(step.yawCounts * turnUnits, step.pitchCounts * turnUnits)
		}
		aimReady = step.finished
	}

	fun onServerTick(mc: Minecraft) {
		if (!state.enabled || !breakGuard.watchingBreak || F7HubService.f7Phase != 3) return
		val section = F7HubService.p3Section
		if (section != null && section > 1) {
			breakGuard.onSectionDone()
			return
		}
		val level = mc.level ?: return
		val allLoaded = SimonSaysTracker.OBSIDIANS.all { level.isLoaded(BlockPos(it.x, it.y, it.z)) } &&
			SimonSaysTracker.BUTTONS.all { level.isLoaded(BlockPos(it.x, it.y, it.z)) }
		if (!allLoaded) return
		val (hasDeviceStand, hasDeviceActiveStand) = standStatus(mc)
		if (hasDeviceActiveStand) {
			running = false
			clearAutoAim()
		}
		val anyNotObsidian = SimonSaysTracker.OBSIDIANS.any { p ->
			level.getBlockState(BlockPos(p.x, p.y, p.z)).block !== Blocks.OBSIDIAN
		}
		val allButtonsAir = SimonSaysTracker.BUTTONS.all { p ->
			level.getBlockState(BlockPos(p.x, p.y, p.z)).block === Blocks.AIR
		}
		when (breakGuard.onServerTick(allLoaded, anyNotObsidian, allButtonsAir, hasDeviceActiveStand, hasDeviceStand)) {
			SimonSaysBreakEvent.RESTARTED -> {
				if (state.bool(SimonSaysModule.ALERTS_ENABLED)) {
					if (state.bool(SimonSaysModule.SEND_RESTART_CHAT)) mc.connection?.sendCommand("pc SS Started Again!")
					if (state.bool(SimonSaysModule.SHOW_TITLE)) showBanner("§a§lSS Started!")
				}
			}
			SimonSaysBreakEvent.BROKEN -> {
				if (state.bool(SimonSaysModule.ALERTS_ENABLED)) {
					if (state.bool(SimonSaysModule.ALERT_SOUND)) {
						mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.ANVIL_LAND, 0.5f, 1.0f))
					}
					if (state.bool(SimonSaysModule.SHOW_TITLE)) showBanner("§c§lSS BROKE!")
					if (state.bool(SimonSaysModule.SEND_BREAK_CHAT)) mc.connection?.sendCommand("pc SS Broke!")
				}
				tracker.resetSolver()
				clearAutoAim()
			}
			SimonSaysBreakEvent.NONE -> Unit
		}
	}

	fun onBlockChange(pos: BlockPos, newState: BlockState) {
		if (!state.enabled) return
		val newBlock = newState.block
		val sp = SimonSaysPos(pos.x, pos.y, pos.z)
		if (sp in SimonSaysTracker.OBSIDIANS) {
			tracker.onObsidianUpdate(sp, newBlock === Blocks.SEA_LANTERN, state.bool(SimonSaysModule.SS_SKIP))
		}
		if (sp == SimonSaysTracker.BUTTON_CHECK_POS) {
			tracker.onButtonCheckUpdate(newBlock === Blocks.AIR, newBlock === Blocks.STONE_BUTTON, state.bool(SimonSaysModule.SS_SKIP))
		}
		if (sp in SimonSaysTracker.BUTTONS && newBlock === Blocks.STONE_BUTTON) {
			tracker.onButtonBlockUpdate(sp, isStoneButton = true, powered = newState.getValue(ButtonBlock.POWERED))
		}
	}

	fun onBlockClick(mc: Minecraft, pos: BlockPos): Boolean {
		if (!state.enabled || F7HubService.f7Phase != 3) return false
		val level = mc.level ?: return false
		val player = mc.player ?: return false
		val sp = SimonSaysPos(pos.x, pos.y, pos.z)
		if (sp != SimonSaysTracker.START_BUTTON && (sp !in SimonSaysTracker.BUTTONS || level.getBlockState(pos).block !== Blocks.STONE_BUTTON)) return false
		val suppress = suppressStartReset || suppressNextStartReset
		if (suppressNextStartReset && sp == SimonSaysTracker.START_BUTTON) {
			suppressNextStartReset = false
		}
		val allow = tracker.handleButtonClick(
			pos = sp,
			serverTick = F7HubService.serverTick,
			blockWrong = state.bool(SimonSaysModule.BLOCK_WRONG),
			sneaking = player.isCrouching,
			resetOnStart = !suppress,
		)
		if (allow && sp == SimonSaysTracker.START_BUTTON && !suppress && !autoController.startActive) {
			val (_, activeStand) = standStatus(mc)
			if (!activeStand) {
				if (state.bool(SimonSaysModule.AUTO_START) &&
					SimonSaysAutoMode.fromIndex(state.int(SimonSaysModule.AUTO_MODE)) == SimonSaysAutoMode.AUTO
				) {
					val armed = autoController.armAutoStart(
						nowMs = monotonicMillis(),
						inRange = player.distanceToSqr(startButtonCenter) <= 25.0,
						lookingAtStart = true,
						running = false,
						requireCrosshair = false,
					)
					if (armed) startUsesCrosshair = false
				} else {
					running = true
				}
			}
		}
		return !allow
	}

	private fun tryArmAutoStart(mc: Minecraft) {
		val player = mc.player ?: return
		if (!state.bool(SimonSaysModule.AUTO_START) ||
			SimonSaysAutoMode.fromIndex(state.int(SimonSaysModule.AUTO_MODE)) != SimonSaysAutoMode.AUTO
		) return
		val hitStart = (mc.hitResult as? BlockHitResult)?.takeIf { it.type == HitResult.Type.BLOCK }?.blockPos ==
			BlockPos(SimonSaysTracker.START_BUTTON.x, SimonSaysTracker.START_BUTTON.y, SimonSaysTracker.START_BUTTON.z)
		val armed = autoController.armAutoStart(
			nowMs = monotonicMillis(),
			inRange = player.distanceToSqr(startButtonCenter) <= 25.0,
			lookingAtStart = hitStart,
			running = running,
			requireCrosshair = SimonSaysRotationMode.fromIndex(state.int(SimonSaysModule.ROTATION_MODE)) != SimonSaysRotationMode.NONE,
		)
		if (armed) startUsesCrosshair = true
	}

	fun onChat(mc: Minecraft, content: Component) {
		if (!state.enabled || !F7HubService.inF7Boss) return
		val clean = DungeonRunState.stripFormatting(content.string).trim()
		if (clean == stormDeathLine) {
			if (SimonSaysAutoController.shouldResetOnGoldorStart(running, autoController.startActive, tracker.hasActiveSequence())) {
				tryArmAutoStart(mc)
			}
			return
		}
		if (clean == startLine) {
			if (SimonSaysAutoController.shouldResetOnGoldorStart(running, autoController.startActive, tracker.hasActiveSequence())) {
				reset()
			}
			val (_, hasDeviceActiveStand) = standStatus(mc)
			if (!hasDeviceActiveStand) {
				breakGuard.onStart(F7HubService.serverTick)
			}
			if (!running && !autoController.startActive) {
				tryArmAutoStart(mc)
			}
			return
		}
		if (clean == "The gate has been destroyed!" || clean == "The Core entrance is opening!") {
			breakGuard.onSectionDone()
			return
		}
		val match = deviceRegex.find(clean) ?: return
		val name = match.groupValues[1]
		val type = match.groupValues[3]
		val completed = match.groupValues[4].toIntOrNull() ?: 0
		val total = match.groupValues[5].toIntOrNull() ?: 0
		val (hasDeviceStand, hasDeviceActiveStand) = standStatus(mc)
		if (type == "device") {
			val pos = mc.level?.players()?.firstOrNull { it.gameProfile.name() == name }?.position() ?: lastKnownPositions[name]
			val nearSs = pos != null && pos.distanceToSqr(deviceCenter) <= 64.0
			if (nearSs || (breakGuard.watchingBreak && hasDeviceActiveStand)) {
				val sec = String.format(Locale.US, "%.2f", ((F7HubService.serverTick - breakGuard.startServerTick).coerceAtLeast(0L)) / 20.0)
				breakGuard.onDeviceCompletedAtSs()
				tracker.resetSolver()
				autoController.reset()
				rotationStepper.reset()
				running = false
				aimReady = false
				mc.gui.hud.chat.addClientSystemMessage(Component.literal("§d[Hydra] §bSimon Says took §e${sec}s§b!"))
				return
			}
		}
		breakGuard.onChatProgress(type, completed, ssActive = hasDeviceStand && !hasDeviceActiveStand)
		if (total > 0 && completed >= total) {
			breakGuard.onSectionDone()
		}
	}

	private fun standStatus(mc: Minecraft): Pair<Boolean, Boolean> {
		val level = mc.level ?: return false to false
		var hasDevice = false
		var hasActive = false
		for (stand in level.getEntitiesOfClass(ArmorStand::class.java, standBox)) {
			val text = DungeonRunState.stripFormatting(stand.displayName?.string.orEmpty())
			if ("Device Active" in text) hasActive = true
			if ("Device" in text) hasDevice = true
		}
		return hasDevice to hasActive
	}

	private fun clickBlock(mc: Minecraft, pos: SimonSaysPos, useRaycast: Boolean): Boolean {
		val player = mc.player ?: return false
		val level = mc.level ?: return false
		val gameMode = mc.gameMode ?: return false
		val bp = BlockPos(pos.x, pos.y, pos.z)
		val hit = if (useRaycast) {
			val picked = player.pick(5.0, 1.0f, false) as? BlockHitResult ?: return false
			if (picked.type != HitResult.Type.BLOCK || picked.blockPos != bp) return false
			picked
		} else {
			val blockState = level.getBlockState(bp)
			val depth = (if (blockState.block === Blocks.STONE_BUTTON && blockState.getValue(ButtonBlock.POWERED)) 1.0 else 2.0) / 16.0
			BlockHitResult(Vec3(pos.x + 1.0 - depth, pos.y + 0.5, pos.z + 0.5), Direction.WEST, bp, false)
		}
		val result = gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit)
		if (result == net.minecraft.world.InteractionResult.FAIL) return false
		player.swing(InteractionHand.MAIN_HAND)
		return true
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || F7HubService.f7Phase != 3 || tracker.solution.isEmpty()) return
		val level = mc.level ?: return
		val outline = state.bool(SimonSaysModule.OUTLINE)
		val phase = state.bool(SimonSaysModule.PHASE)
		val c1 = state.int(SimonSaysModule.COLOR_1)
		val c2 = state.int(SimonSaysModule.COLOR_2)
		val c3 = state.int(SimonSaysModule.COLOR_3)
		val mode = if (outline) 2 else 1

		val snapshot = tracker.solution.toList()
		for (i in snapshot.indices) {
			val btn = snapshot[i].button
			val bp = BlockPos(btn.x, btn.y, btn.z)
			val blockState = level.getBlockState(bp)
			val depth = (if (blockState.block === Blocks.STONE_BUTTON && blockState.getValue(ButtonBlock.POWERED)) 1.0 else 2.0) / 16.0
			val rgb = when (i) {
				0 -> c1
				1 -> c2
				else -> c3
			}
			val box = AABB(
				btn.x + 1.0 - depth, btn.y + 0.375, btn.z + 0.3125,
				btn.x + 1.0, btn.y + 0.625, btn.z + 0.6875,
			)
			F7HubService.drawBox(box, mode, rgb, rgb, 120, phase)
		}

		if (state.bool(SimonSaysModule.BUTTON_NUMBERS)) {
			for ((btn, steps) in snapshot.groupBy { it.button }) {
				val label = steps.joinToString(", ") { "${it.number}" }
				val style = TextGizmo.Style.forColorAndCentered(0xFFFFFFFF.toInt()).withScale(0.6f)
				val props = Gizmos.billboardText(label, Vec3(btn.x + 0.8, btn.y + 0.6, btn.z + 0.5), style)
				if (phase) props.setAlwaysOnTop()
			}
		}
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || F7HubService.f7Phase != 3) return
		if (mc.player == null || mc.gui.hud.isHidden() || GuiController.isOpen()) return
		if (state.bool(SimonSaysModule.PROGRESS_DISPLAY) && tracker.stage > 0) {
			val color = F7PhaseLogic.colorCodeByPercent(tracker.stage, SimonSaysTracker.MAX_STAGE)
			val text = "§7SS: $color${tracker.stage}§7/§a${SimonSaysTracker.MAX_STAGE}"
			val pos = state.value(SimonSaysModule.POSITION) as HudPosition
			F7HubService.drawAnchoredText(graphics, mc.font, pos, 1.3f, text)
		}
		val banner = bannerText ?: return
		if (monotonicMillis() >= bannerUntilMs) {
			bannerText = null
			return
		}
		graphics.pose().pushMatrix()
		try {
			graphics.pose().translate(graphics.guiWidth() * 0.5f, graphics.guiHeight() * 0.36f)
			graphics.pose().scale(2.3f, 2.3f)
			graphics.centeredText(mc.font, banner, 0, 0, 0xFFFFFFFF.toInt())
		} finally {
			graphics.pose().popMatrix()
		}
	}

	private fun showBanner(text: String) {
		bannerText = text
		bannerUntilMs = monotonicMillis() + 2200L
	}

	private fun syncPanel() {
		val v = ModuleRegistry.version
		if (v == lastVersion) return
		lastVersion = v
		panel = F7HudPanelHelper.buildEditorStub(SimonSaysModule.ID, state, SimonSaysModule.POSITION, listOf("SS: 3/5"))
	}
}

object ArrowAlignService {
	private val state = requireNotNull(ModuleRegistry.state(ArrowAlignModule.ID))
	private val tracker = ArrowAlignTracker()
	private val triggerScheduler = ArrowAlignTriggerScheduler()
	private val corner = BlockPos(ArrowAlignLogic.CORNER_X, ArrowAlignLogic.CORNER_Y, ArrowAlignLogic.CORNER_Z)
	private val gridBox = AABB(
		corner.x.toDouble(), corner.y.toDouble(), corner.z.toDouble(),
		(corner.x + 1).toDouble(), (corner.y + 5).toDouble(), (corner.z + 5).toDouble(),
	)
	private val cornerVec = Vec3(corner.x.toDouble(), corner.y.toDouble(), corner.z.toDouble())

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		tracker.reset()
		triggerScheduler.reset()
	}

	fun cancelTrigger() {
		triggerScheduler.reset()
	}

	fun tick(mc: Minecraft) {
		if (!state.enabled || F7HubService.f7Phase != 3) {
			if (tracker.hasState()) reset() else triggerScheduler.reset()
			return
		}
		val player = mc.player ?: return
		val level = mc.level ?: return
		if (player.distanceToSqr(cornerVec) > 200.0) {
			if (tracker.hasState()) reset() else triggerScheduler.reset()
			return
		}
		val now = monotonicMillis()
		val frames = level.getEntitiesOfClass(ItemFrame::class.java, gridBox) { it.item.item == Items.ARROW }
		val rotationsByIndex = HashMap<Int, Int>(frames.size)
		for (frame in frames) {
			val pos = frame.blockPosition()
			val idx = tracker.frameIndex(pos.x, pos.y, pos.z)
			if (idx >= 0) {
				rotationsByIndex[idx] = frame.rotation
			}
		}
		tracker.syncWorldFrames(rotationsByIndex, now)
	}

	fun shouldBlockInteract(mc: Minecraft, entity: Entity): Boolean {
		if (!state.enabled || F7HubService.f7Phase != 3) return false
		val frame = entity as? ItemFrame ?: return false
		if (frame.item.item != Items.ARROW) return false
		val pos = frame.blockPosition()
		val idx = tracker.frameIndex(pos.x, pos.y, pos.z)
		if (idx < 0) return false
		val player = mc.player ?: return false
		return tracker.shouldBlockInteract(
			idx = idx,
			blockWrong = state.bool(ArrowAlignModule.BLOCK_WRONG),
			crouching = player.isCrouching,
			invertSneak = state.bool(ArrowAlignModule.INVERT_SNEAK),
		)
	}

	fun onInteractEntity(mc: Minecraft, entity: Entity): Boolean {
		if (!state.enabled || F7HubService.f7Phase != 3) return false
		val frame = entity as? ItemFrame ?: return false
		if (frame.item.item != Items.ARROW) return false
		val pos = frame.blockPosition()
		val idx = tracker.frameIndex(pos.x, pos.y, pos.z)
		if (idx < 0) return false
		val player = mc.player ?: return false
		if (tracker.shouldBlockInteract(
				idx = idx,
				blockWrong = state.bool(ArrowAlignModule.BLOCK_WRONG),
				crouching = player.isCrouching,
				invertSneak = state.bool(ArrowAlignModule.INVERT_SNEAK),
			)
		) {
			return true
		}
		tracker.recordClick(idx, monotonicMillis())
		return false
	}

	fun beforeAttack(mc: Minecraft): Boolean {
		if (!state.enabled || !state.bool(ArrowAlignModule.TRIGGER_ARROWS) || F7HubService.f7Phase != 3) {
			triggerScheduler.reset()
			return false
		}
		if (!VanillaClickController.canVanillaInteract(mc)) {
			triggerScheduler.reset()
			return false
		}
		val player = mc.player ?: return false
		val mode = mc.gameMode ?: return false
		if (player.isCrouching || player.isUsingItem || player.isHandsBusy || mode.isDestroying) return false
		if (tracker.currentSolution == null) return false
		if ((mc.options.keyUse as KeyMappingAccessor).hydraaddons_clickCount() > 0) return false
		(mc as MinecraftInvoker).hydraaddons_pick(1.0f)
		val hit = mc.hitResult as? EntityHitResult ?: return false
		val frame = hit.entity as? ItemFrame ?: return false
		if (frame.item.item != Items.ARROW) return false
		if (!player.isWithinEntityInteractionRange(frame, 0.0)) return false
		val pos = frame.blockPosition()
		val idx = tracker.frameIndex(pos.x, pos.y, pos.z)
		if (idx < 0 || tracker.clicksNeededFor(idx) <= 0) return false
		val cps = state.number(ArrowAlignModule.TRIGGER_CPS).coerceIn(1.0, 20.0)
		if (!triggerScheduler.pollClick(System.nanoTime(), cps)) return false
		return VanillaClickController.queueKeybindClick(mc, VanillaClickButton.RIGHT, repick = false)
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || F7HubService.f7Phase != 3) return
		val remaining = tracker.snapshotRemaining()
		if (remaining.isEmpty()) return
		val customStyle = state.int(ArrowAlignModule.COLOR_STYLE) == 1
		val customRgb = state.int(ArrowAlignModule.CUSTOM_COLOR) and 0xFFFFFF
		for ((idx, count) in remaining) {
			val rgb = if (customStyle) customRgb else ArrowAlignLogic.dynamicColorRgb(count)
			val x = corner.x + 0.1
			val y = corner.y + (idx % 5) + 0.55
			val z = corner.z + (idx / 5) + 0.5
			val style = TextGizmo.Style.forColorAndCentered((0xFF shl 24) or rgb).withScale(0.75f)
			Gizmos.billboardText(count.toString(), Vec3(x, y, z), style).setAlwaysOnTop()
		}
	}
}

object I4HelperService {
	private val state = requireNotNull(ModuleRegistry.state(I4HelperModule.ID))
	private val doneCoords = ConcurrentHashMap.newKeySet<I4Pos>()
	private val attempts = ConcurrentHashMap<I4Pos, Int>()
	@Volatile private var target: I4Pos? = null
	@Volatile private var targetAim: Triple<Double, Double, Double>? = null
	@Volatile private var prediction: I4Pos? = null
	@Volatile private var predictionAim: Triple<Double, Double, Double>? = null
	@Volatile private var alerted = false
	@Volatile private var completeTitle: String? = null
	@Volatile private var completeSub: String? = null
	@Volatile private var completeUntilMs = 0L

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		clearGrid()
		alerted = false
		completeTitle = null
		completeSub = null
		completeUntilMs = 0L
	}

	private fun clearGrid() {
		doneCoords.clear()
		attempts.clear()
		target = null
		targetAim = null
		prediction = null
		predictionAim = null
	}

	fun onBlockChange(mc: Minecraft, pos: BlockPos, oldBlock: Block, newBlock: Block) {
		if (!state.enabled || F7HubService.p3Section != 4) return
		val p = I4Pos(pos.x, pos.y, pos.z)
		if (p !in I4HelperLogic.DEV_BLOCKS) return
		val blueTerracotta = Blocks.DYED_TERRACOTTA.blue()
		if (oldBlock === Blocks.EMERALD_BLOCK && newBlock === blueTerracotta) {
			doneCoords.add(p)
		} else if (newBlock !== Blocks.EMERALD_BLOCK) {
			return
		}
		target = p
		targetAim = I4HelperLogic.targetAim(p, doneCoords)
		if (!state.bool(I4HelperModule.SHOW_PREDICTION)) {
			prediction = null
			predictionAim = null
			return
		}
		val level = mc.level ?: return
		val blueSet = I4HelperLogic.DEV_BLOCKS.filter { dev ->
			level.getBlockState(BlockPos(dev.x, dev.y, dev.z)).block === blueTerracotta
		}.toSet()
		var pred = I4HelperLogic.pickPrediction(p, doneCoords, blueSet, attempts)
		var predAim = pred?.let { I4HelperLogic.targetAim(it, doneCoords) }
		val excluded = mutableSetOf<I4Pos>()
		var rerolls = 0
		while (pred != null && predAim == targetAim && rerolls < 3) {
			excluded.add(pred)
			pred = I4HelperLogic.pickPrediction(p, doneCoords, blueSet, attempts, excluded)
			predAim = pred?.let { I4HelperLogic.targetAim(it, doneCoords) }
			rerolls++
		}
		prediction = pred
		predictionAim = predAim
	}

	fun onChat(mc: Minecraft, content: Component) {
		if (!state.enabled || F7HubService.p3Section != 4) return
		val clean = DungeonRunState.stripFormatting(content.string).trim()
		val match = I4HelperLogic.DEVICE_DONE_REGEX.matchEntire(clean) ?: return
		val selfName = mc.player?.gameProfile?.name().orEmpty()
		if (match.groupValues[1].equals(selfName, ignoreCase = true)) {
			triggerComplete()
		}
	}

	fun onEntityData(mc: Minecraft, packet: ClientboundSetEntityDataPacket) {
		if (!state.enabled || F7HubService.p3Section != 4) return
		val raw = mc.level?.getEntity(packet.id)?.name?.string ?: return
		if (DungeonRunState.stripFormatting(raw).trim() == "Active") triggerComplete()
	}

	private fun triggerComplete() {
		if (alerted) return
		alerted = true
		val remaining = I4HelperLogic.DEV_BLOCKS.size - doneCoords.size
		completeTitle = "§aCompleted Device!"
		completeSub = if (remaining < 9) "§ePredicted: $remaining/9" else ""
		completeUntilMs = monotonicMillis() + 2500L
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || F7HubService.p3Section != 4) return
		val player = mc.player ?: return
		if (!I4HelperLogic.isOnDev(player.x, player.y, player.z)) {
			if (target != null || doneCoords.isNotEmpty()) clearGrid()
			return
		}
		val level = mc.level ?: return
		val currentTarget = target ?: return
		val mode = state.int(I4HelperModule.MODE)
		val phase = state.bool(I4HelperModule.PHASE)
		val paneMode = state.int(I4HelperModule.HIGHLIGHT_POSITION) == 1
		val targetRgb = state.int(I4HelperModule.TARGET_COLOR)
		val doneRgb = state.int(I4HelperModule.DONE_COLOR)
		val predRgb = state.int(I4HelperModule.PREDICTION_COLOR)

		fun boxFor(bp: BlockPos): AABB {
			val blockState = level.getBlockState(bp)
			val shape = if (blockState.block !== Blocks.AIR) blockState.getShape(level, bp) else null
			return if (shape != null && !shape.isEmpty) shape.bounds().move(bp) else AABB(bp)
		}

		fun renderAt(pos: I4Pos, aim: Triple<Double, Double, Double>?, rgb: Int) {
			val bp = if (paneMode && aim != null) {
				BlockPos(floor(aim.first).toInt(), floor(aim.second).toInt() - 1, floor(aim.third).toInt())
			} else {
				BlockPos(pos.x, pos.y, pos.z)
			}
			F7HubService.drawBox(boxFor(bp), mode, rgb, rgb, 110, phase)
		}

		renderAt(currentTarget, targetAim, targetRgb)
		for (done in doneCoords) {
			F7HubService.drawBox(AABB(BlockPos(done.x, done.y, done.z)), mode, doneRgb, doneRgb, 90, phase)
		}
		val pred = prediction
		if (state.bool(I4HelperModule.SHOW_PREDICTION) && pred != null && pred != currentTarget) {
			renderAt(pred, predictionAim, predRgb)
		}
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		val title = completeTitle ?: return
		if (!state.enabled || mc.player == null || mc.gui.hud.isHidden() || GuiController.isOpen()) return
		if (monotonicMillis() >= completeUntilMs) {
			completeTitle = null
			completeSub = null
			return
		}
		val cx = graphics.guiWidth() * 0.5f
		graphics.pose().pushMatrix()
		try {
			graphics.pose().translate(cx, graphics.guiHeight() * 0.36f)
			graphics.pose().scale(2.0f, 2.0f)
			graphics.centeredText(mc.font, title, 0, 0, 0xFFFFFFFF.toInt())
			val sub = completeSub
			if (!sub.isNullOrEmpty()) {
				graphics.pose().scale(0.65f, 0.65f)
				graphics.centeredText(mc.font, sub, 0, 16, 0xFFFFFFFF.toInt())
			}
		} finally {
			graphics.pose().popMatrix()
		}
	}
}

object LightsDeviceService {
	private val state = requireNotNull(ModuleRegistry.state(LightsDeviceModule.ID))
	private val tracker = LightsDeviceTracker()
	private val hideState = LightsDeviceHideState<BlockState>()
	private val phaseTracker = LightsDevicePhaseTracker()
	private const val BLOCK_UPDATE_FLAGS = Block.UPDATE_CLIENTS or Block.UPDATE_KNOWN_SHAPE

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		tracker.reset()
		hideState.clear()
		phaseTracker.reset()
	}

	fun cancelTrigger() {
		tracker.delayNextClick(monotonicMillis())
	}

	fun onChat(mc: Minecraft, content: Component) {
		if (!F7HubService.inF7Boss) return
		val prev = phaseTracker.p3Started
		phaseTracker.onChat(content.string)
		if (prev != phaseTracker.p3Started) {
			syncHiddenLevers(mc)
		}
	}

	private fun isHideActive(): Boolean = LightsDeviceLogic.isHideActive(
		moduleEnabled = state.enabled,
		hideUseless = state.bool(LightsDeviceModule.HIDE_USELESS),
		inF7Boss = F7HubService.inF7Boss,
		f7Phase = F7HubService.f7Phase,
		unhideOnEe2 = state.bool(LightsDeviceModule.UNHIDE_ON_EE2),
		p3Started = phaseTracker.p3Started,
	)

	fun shouldHideLever(pos: BlockPos): Boolean = LightsDeviceLogic.shouldHideLever(
		x = pos.x,
		y = pos.y,
		z = pos.z,
		moduleEnabled = state.enabled,
		hideUseless = state.bool(LightsDeviceModule.HIDE_USELESS),
		inF7Boss = F7HubService.inF7Boss,
		f7Phase = F7HubService.f7Phase,
		unhideOnEe2 = state.bool(LightsDeviceModule.UNHIDE_ON_EE2),
		p3Started = phaseTracker.p3Started,
	)

	fun onServerBlockState(pos: BlockPos, newState: BlockState): Boolean =
		hideState.onServerState(
			pos = LightsPos(pos.x, pos.y, pos.z),
			newState = newState,
			isAir = newState.isAir,
			hideActive = isHideActive(),
		)

	private fun syncHiddenLevers(mc: Minecraft) {
		val level = mc.level ?: return
		if (isHideActive()) {
			for (lp in LightsDeviceLogic.USELESS_LEVERS) {
				val bp = BlockPos(lp.x, lp.y, lp.z)
				if (!level.isLoaded(bp)) continue
				val current = level.getBlockState(bp)
				if (hideState.onHideBlock(lp, current, current.isAir)) {
					level.setBlock(bp, Blocks.AIR.defaultBlockState(), BLOCK_UPDATE_FLAGS)
				}
			}
		} else if (hideState.hasSaved()) {
			for ((lp, savedBlockState) in hideState.drainToRestore()) {
				val bp = BlockPos(lp.x, lp.y, lp.z)
				if (level.isLoaded(bp) && level.getBlockState(bp).isAir) {
					level.setBlock(bp, savedBlockState, BLOCK_UPDATE_FLAGS)
				}
			}
		}
	}

	fun tick(mc: Minecraft) {
		val level = mc.level
		if (level == null) {
			reset()
			return
		}
		syncHiddenLevers(mc)
		if (!state.enabled || !F7HubService.inF7Boss || F7HubService.f7Phase != 3) {
			if (tracker.hasPending()) tracker.reset()
			return
		}
		if (tracker.hasPending()) {
			val delayMs = state.number(LightsDeviceModule.DELAY).toLong()
			tracker.prunePending(monotonicMillis(), delayMs) { lp ->
				val bp = BlockPos(lp.x, lp.y, lp.z)
				level.isLoaded(bp) && isUnpoweredLever(level.getBlockState(bp))
			}
		}
	}

	fun onBlockClick(mc: Minecraft, pos: BlockPos): Boolean {
		val level = mc.level
		val blockState = level?.getBlockState(pos)
		val isLever = blockState != null && blockState.block === Blocks.LEVER
		val isPowered = isLever &&
			blockState.hasProperty(LeverBlock.POWERED) &&
			blockState.getValue(LeverBlock.POWERED)
		val sneaking = mc.player?.isCrouching == true
		if (LightsDeviceLogic.shouldBlockLeverClick(
				x = pos.x,
				y = pos.y,
				z = pos.z,
				moduleEnabled = state.enabled,
				hideUseless = state.bool(LightsDeviceModule.HIDE_USELESS),
				unhideOnEe2 = state.bool(LightsDeviceModule.UNHIDE_ON_EE2),
				blockPowered = state.bool(LightsDeviceModule.BLOCK_POWERED),
				inF7Boss = F7HubService.inF7Boss,
				f7Phase = F7HubService.f7Phase,
				p3Started = phaseTracker.p3Started,
				isLever = isLever,
				isPowered = isPowered,
				sneaking = sneaking,
			)
		) {
			return true
		}
		if (state.enabled && F7HubService.inF7Boss && F7HubService.f7Phase == 3 &&
			isLever && !isPowered && LightsDeviceLogic.isUsefulLever(pos.x, pos.y, pos.z)
		) {
			tracker.recordManualClick(LightsPos(pos.x, pos.y, pos.z), monotonicMillis())
		}
		return false
	}

	fun beforeAttack(mc: Minecraft): Boolean {
		if (!state.enabled || !state.bool(LightsDeviceModule.TRIGGERBOT) || !F7HubService.inF7Boss || F7HubService.f7Phase != 3) {
			return false
		}
		if (!VanillaClickController.canVanillaInteract(mc)) return false
		val level = mc.level ?: return false
		val player = mc.player ?: return false
		val mode = mc.gameMode ?: return false
		if (player.isCrouching || player.isDeadOrDying || player.isUsingItem || player.isHandsBusy || mode.isDestroying) return false
		if ((mc.options.keyUse as KeyMappingAccessor).hydraaddons_clickCount() > 0) return false
		val now = monotonicMillis()
		val delayMs = state.number(LightsDeviceModule.DELAY).toLong()
		if (tracker.hasPending()) {
			tracker.prunePending(now, delayMs) { lp ->
				val bp = BlockPos(lp.x, lp.y, lp.z)
				level.isLoaded(bp) && isUnpoweredLever(level.getBlockState(bp))
			}
		}
		(mc as MinecraftInvoker).hydraaddons_pick(1.0f)
		val hit = mc.hitResult as? BlockHitResult ?: return false
		if (hit.type != HitResult.Type.BLOCK) return false
		val bp = hit.blockPos
		val lp = LightsPos(bp.x, bp.y, bp.z)
		if (!tracker.canTrigger(lp, now, isUnpoweredLever(level.getBlockState(bp)))) return false
		val queued = VanillaClickController.queueKeybindClick(mc, VanillaClickButton.RIGHT, repick = false)
		if (queued) {
			tracker.recordTriggerClick(lp, now, delayMs)
		}
		return queued
	}

	fun emit(mc: Minecraft) {
		if (!state.enabled || !state.bool(LightsDeviceModule.HIGHLIGHT) || !F7HubService.inF7Boss || F7HubService.f7Phase != 3) return
		val level = mc.level ?: return
		val rgb = state.int(LightsDeviceModule.HIGHLIGHT_COLOR) and 0xFFFFFF
		for (lp in LightsDeviceLogic.USEFUL_LEVERS) {
			val bp = BlockPos(lp.x, lp.y, lp.z)
			if (!level.isLoaded(bp)) continue
			val blockState = level.getBlockState(bp)
			if (!isUnpoweredLever(blockState)) continue
			val shape = blockState.getShape(level, bp)
			val box = if (!shape.isEmpty) shape.bounds().move(bp) else AABB(bp)
			F7HubService.drawBox(box, 2, rgb, rgb, 110, false)
		}
	}

	private fun isUnpoweredLever(blockState: BlockState): Boolean =
		blockState.block === Blocks.LEVER &&
			blockState.hasProperty(LeverBlock.POWERED) &&
			!blockState.getValue(LeverBlock.POWERED)
}
