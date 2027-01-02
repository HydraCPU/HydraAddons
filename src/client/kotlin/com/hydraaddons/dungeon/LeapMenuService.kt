package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.util.monotonicMillis
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.state.gui.GuiElementRenderState
import net.minecraft.client.resources.DefaultPlayerSkin
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.Items
import org.joml.Matrix3x2f
import org.lwjgl.glfw.GLFW
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object LeapMenuService {
	private const val REF_WIDTH = 960f
	private const val REF_HEIGHT = 540f
	private const val GRID_BOX_WIDTH = 128f * 1.3f
	private const val GRID_BOX_HEIGHT = 80f * 0.8f
	private const val GRID_PADDING = 14f
	private const val GRID_HEAD_SIZE = 50
	private const val WHEEL_OUTER_RADIUS = 130f
	private const val WHEEL_INNER_RADIUS = WHEEL_OUTER_RADIUS * 0.45f
	private const val WHEEL_HEAD_SIZE = 32
	private const val BOX_ALPHA = 190
	private const val SEPARATOR_ARGB = (40 shl 24) or 0xFFFFFF

	private val state = requireNotNull(ModuleRegistry.state(LeapMenuModule.ID))
	private var lastDoorOpener: String? = null
	private var hidePlayersUntilMs = 0L
	private val cachedPlayers = arrayOfNulls<LeapTeammate>(4)
	private var cachedWheelSlots = arrayOfNulls<LeapTeammate>(LeapMenuLogic.WHEEL_SLOTS)
	private var hoveredWheelIndex: Int? = null
	private var activeContainerId = -1
	private var leapClicked = false

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		lastDoorOpener = null
		hidePlayersUntilMs = 0L
		cachedPlayers.fill(null)
		cachedWheelSlots.fill(null)
		hoveredWheelIndex = null
		activeContainerId = -1
		leapClicked = false
	}

	fun onChat(mc: Minecraft, content: Component) {
		val text = content.string
		if (text.contains("Mort: Here, I found this map")) {
			lastDoorOpener = null
		}
		LeapMenuLogic.parseDoorOpener(text)?.let { opener ->
			lastDoorOpener = opener
		}
		if (!state.enabled || !DungeonMapService.inDungeon) return
		val target = LeapMenuLogic.parseTeleportedPlayer(text) ?: return
		if (state.bool(LeapMenuModule.ANNOUNCE_LEAP)) {
			mc.connection?.sendCommand("pc Leaped to $target!")
		}
		if (state.bool(LeapMenuModule.HIDE_AFTER_LEAP)) {
			val durationMs = (state.number(LeapMenuModule.HIDE_TIME) * 1000.0).roundToInt().coerceIn(500, 5000).toLong()
			hidePlayersUntilMs = monotonicMillis() + durationMs
		}
	}

	fun shouldHidePlayer(entity: Entity): Boolean {
		if (!state.enabled || !state.bool(LeapMenuModule.HIDE_AFTER_LEAP)) return false
		if (!DungeonMapService.inDungeon || monotonicMillis() >= hidePlayersUntilMs) return false
		if (entity !is Player) return false
		val mc = Minecraft.getInstance()
		val local = mc.player ?: return false
		if (entity === local || entity.uuid.version() != 4) return false
		return entity.distanceToSqr(local) <= 64.0
	}

	fun isCustomMenuActive(screen: AbstractContainerScreen<*>): Boolean =
		state.enabled && state.bool(LeapMenuModule.CUSTOM_MENU) && DungeonMapService.inDungeon &&
			LeapMenuLogic.isLeapTitle(screen.title.string)

	fun isCustomMenuOpen(): Boolean {
		val screen = Minecraft.getInstance().gui.screen() as? AbstractContainerScreen<*> ?: return false
		return isCustomMenuActive(screen)
	}

	fun renderCustomMenu(
		screen: AbstractContainerScreen<*>,
		graphics: GuiGraphicsExtractor,
		mouseX: Int,
		mouseY: Int,
	): Boolean {
		if (!isCustomMenuActive(screen)) {
			cachedPlayers.fill(null)
			cachedWheelSlots.fill(null)
			hoveredWheelIndex = null
			activeContainerId = -1
			leapClicked = false
			return false
		}
		val mc = Minecraft.getInstance()
		val containerId = screen.menu.containerId
		if (containerId != activeContainerId) {
			activeContainerId = containerId
			leapClicked = false
		}
		if (!leapClicked) {
			refreshPlayers(mc, screen)
		}
		graphics.nextStratum()

		val guiW = mc.window.guiScaledWidth.toFloat().coerceAtLeast(1f)
		val guiH = mc.window.guiScaledHeight.toFloat().coerceAtLeast(1f)
		val resScale = min(guiW / REF_WIDTH, guiH / REF_HEIGHT)
		val resW = guiW / resScale
		val resH = guiH / resScale

		val hasAny = cachedPlayers.any { it != null }
		if (!hasAny) {
			graphics.pose().pushMatrix()
			try {
				graphics.pose().scale(resScale, resScale)
				drawScaledCenteredText(mc, graphics, "§4§lNo players found", resW / 2f, resH / 2f, 0xFFFFFFFF.toInt(), 4f)
			} finally {
				graphics.pose().popMatrix()
			}
			return true
		}

		val userScale = LeapMenuLogic.menuScaleFactor(state.number(LeapMenuModule.SCALE))
		if (state.int(LeapMenuModule.RENDER_MODE) == LeapMenuModule.MODE_WHEEL) {
			renderWheel(mc, graphics, mouseX, mouseY, resScale, resW, resH, userScale)
		} else {
			renderGrid(mc, graphics, resScale, resW, resH, userScale)
		}
		return true
	}

	fun onMouseClick(screen: AbstractContainerScreen<*>, event: MouseButtonEvent): Boolean {
		if (!isCustomMenuActive(screen)) return false
		if (state.bool(LeapMenuModule.LEFT_CLICK_ONLY) && event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) return true
		val mc = Minecraft.getInstance()
		val idx = if (state.int(LeapMenuModule.RENDER_MODE) == LeapMenuModule.MODE_WHEEL) {
			hoveredWheelIndex
		} else {
			LeapMenuLogic.hoveredQuadrant(mc.mouseHandler.xpos(), mc.mouseHandler.ypos(), mc.window.screenWidth, mc.window.screenHeight)
		} ?: return true
		triggerLeap(mc, screen, idx)
		return true
	}

	fun onKeyPressed(screen: AbstractContainerScreen<*>, event: KeyEvent): Boolean {
		if (!isCustomMenuActive(screen)) return false
		val key = event.input()
		if (key == GLFW.GLFW_KEY_ESCAPE) return false
		if (!state.bool(LeapMenuModule.LEAP_KEYBINDS)) return false
		val slot = when (key) {
			GLFW.GLFW_KEY_1 -> 0
			GLFW.GLFW_KEY_2 -> 1
			GLFW.GLFW_KEY_3 -> 2
			GLFW.GLFW_KEY_4 -> 3
			else -> return false
		}
		val targetIndex = if (state.int(LeapMenuModule.RENDER_MODE) == LeapMenuModule.MODE_WHEEL) {
			val target = cachedWheelSlots.filterNotNull().filter { !it.isSelf }.getOrNull(slot) ?: return true
			cachedPlayers.indexOfFirst { it?.name.equals(target.name, ignoreCase = true) }
		} else {
			slot
		}
		if (targetIndex in cachedPlayers.indices) {
			triggerLeap(Minecraft.getInstance(), screen, targetIndex)
		}
		return true
	}

	private fun triggerLeap(mc: Minecraft, screen: AbstractContainerScreen<*>, index: Int) {
		if (leapClicked) return
		val teammate = cachedPlayers.getOrNull(index) ?: return
		if (teammate.dead) {
			mc.gui.hud.chat.addClientSystemMessage(Component.literal("§d[Hydra] §c${teammate.name} is dead!"))
			return
		}
		val player = mc.player ?: return
		leapClicked = true
		activeContainerId = screen.menu.containerId
		mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0f, 0.25f))
		mc.gameMode?.handleContainerInput(screen.menu.containerId, teammate.slotIndex, 0, ContainerInput.PICKUP, player)
	}

	private fun renderGrid(
		mc: Minecraft,
		graphics: GuiGraphicsExtractor,
		resScale: Float,
		resW: Float,
		resH: Float,
		userScale: Float,
	) {
		val screenW = resW / userScale
		val screenH = resH / userScale
		val gridW = GRID_BOX_WIDTH * 2f + GRID_PADDING
		val gridH = GRID_BOX_HEIGHT * 2f + GRID_PADDING
		val startX = (screenW - gridW) / 2f
		val startY = (screenH - gridH) / 2f
		val offsets = arrayOf(
			startX to startY,
			(startX + GRID_BOX_WIDTH + GRID_PADDING) to startY,
			startX to (startY + GRID_BOX_HEIGHT + GRID_PADDING),
			(startX + GRID_BOX_WIDTH + GRID_PADDING) to (startY + GRID_BOX_HEIGHT + GRID_PADDING),
		)
		val hoveredIdx = LeapMenuLogic.hoveredQuadrant(
			mc.mouseHandler.xpos(),
			mc.mouseHandler.ypos(),
			mc.window.screenWidth,
			mc.window.screenHeight,
		)
		val showDoor = state.bool(LeapMenuModule.LAST_DOOR_OPENER)
		val tintDead = state.bool(LeapMenuModule.TINT_DEAD)
		val highlightCore = state.bool(LeapMenuModule.HIGHLIGHT_CORE)

		graphics.pose().pushMatrix()
		try {
			graphics.pose().scale(resScale * userScale, resScale * userScale)
			for (i in cachedPlayers.indices) {
				val teammate = cachedPlayers[i] ?: continue
				val (x, y) = offsets[i]
				val hovered = i == hoveredIdx
				val bgRgb = LeapMenuLogic.cardBgRgb(teammate, hovered, showDoor, tintDead, highlightCore)
				drawFloatingRect(graphics, x, y, GRID_BOX_WIDTH, GRID_BOX_HEIGHT, bgRgb, BOX_ALPHA)

				val headX = (x + 10f).toInt()
				val headY = (y + GRID_BOX_HEIGHT / 2f - GRID_HEAD_SIZE / 2f).toInt()
				val classArgb = (0xFF shl 24) or LeapMenuLogic.noammClassRgb(teammate.dungeonClass)
				drawPlayerHead(graphics, headX, headY, GRID_HEAD_SIZE, resolveSkin(mc, teammate.name))
				drawBorder(graphics, headX, headY, GRID_HEAD_SIZE, GRID_HEAD_SIZE, classArgb)

				val textX = (x + 10f + GRID_HEAD_SIZE + 5f).toInt()
				val textY = (y + GRID_BOX_HEIGHT / 2f - mc.font.lineHeight).toInt()
				graphics.text(mc.font, teammate.name, textX, textY + 2, classArgb, true)
				val status = if (teammate.dead) "§cDEAD" else LeapMenuLogic.classDisplayName(teammate.dungeonClass)
				graphics.text(mc.font, status, textX, textY + 12, classArgb, true)
			}
		} finally {
			graphics.pose().popMatrix()
		}
	}

	private fun renderWheel(
		mc: Minecraft,
		graphics: GuiGraphicsExtractor,
		mouseX: Int,
		mouseY: Int,
		resScale: Float,
		resW: Float,
		resH: Float,
		userScale: Float,
	) {
		val centerX = resW / userScale / 2f
		val centerY = resH / userScale / 2f
		val mx = (mouseX / resScale) / userScale
		val my = (mouseY / resScale) / userScale

		val showDoor = state.bool(LeapMenuModule.LAST_DOOR_OPENER)
		val tintDead = state.bool(LeapMenuModule.TINT_DEAD)
		val highlightCore = state.bool(LeapMenuModule.HIGHLIGHT_CORE)

		hoveredWheelIndex = null
		val hoveredSlot = LeapMenuLogic.hoveredWheelSlot(mx - centerX, my - centerY)
		var hoveredPlayer: LeapTeammate? = null

		graphics.pose().pushMatrix()
		try {
			graphics.pose().scale(resScale, resScale)
			graphics.fill(0, 0, ceil(resW).toInt(), ceil(resH).toInt(), (150 shl 24))
			graphics.pose().scale(userScale, userScale)

			for (i in cachedWheelSlots.indices) {
				val teammate = cachedWheelSlots[i] ?: continue
				val playerIndex = if (teammate.isSelf) -1 else cachedPlayers.indexOfFirst { it?.name.equals(teammate.name, ignoreCase = true) }
				if (!teammate.isSelf && playerIndex < 0) continue

				val hovered = !teammate.isSelf && i == hoveredSlot
				if (hovered) {
					hoveredWheelIndex = playerIndex
					hoveredPlayer = teammate
				}

				val bgRgb = LeapMenuLogic.cardBgRgb(teammate, hovered, showDoor, tintDead, highlightCore)
				val angle = -PI / 2.0 + i * LeapMenuLogic.WHEEL_SEGMENT_ANGLE
				drawAnnularSegment(
					graphics,
					centerX,
					centerY,
					WHEEL_INNER_RADIUS,
					WHEEL_OUTER_RADIUS,
					angle - LeapMenuLogic.WHEEL_SEGMENT_ANGLE / 2.0,
					angle + LeapMenuLogic.WHEEL_SEGMENT_ANGLE / 2.0,
					(BOX_ALPHA shl 24) or bgRgb,
				)

				val midR = (WHEEL_INNER_RADIUS + WHEEL_OUTER_RADIUS) / 2f
				val headX = (centerX + cos(angle).toFloat() * midR - WHEEL_HEAD_SIZE / 2f).toInt()
				val headY = (centerY + sin(angle).toFloat() * midR - WHEEL_HEAD_SIZE / 2f - 5f).toInt()
				val classArgb = (0xFF shl 24) or LeapMenuLogic.noammClassRgb(teammate.dungeonClass)
				drawPlayerHead(graphics, headX, headY, WHEEL_HEAD_SIZE, resolveSkin(mc, teammate.name))
				drawBorder(graphics, headX, headY, WHEEL_HEAD_SIZE, WHEEL_HEAD_SIZE, classArgb)

				val label = if (teammate.isSelf) "§7You" else teammate.name
				drawScaledCenteredText(mc, graphics, label, headX + WHEEL_HEAD_SIZE / 2f, headY + WHEEL_HEAD_SIZE + 3f, classArgb, 0.75f)
			}

			for (i in 0 until LeapMenuLogic.WHEEL_SLOTS) {
				val angle = -PI / 2.0 - LeapMenuLogic.WHEEL_SEGMENT_ANGLE / 2.0 + i * LeapMenuLogic.WHEEL_SEGMENT_ANGLE
				val ca = cos(angle).toFloat()
				val sa = sin(angle).toFloat()
				drawLine(
					graphics,
					centerX + ca * (WHEEL_INNER_RADIUS - 1f),
					centerY + sa * (WHEEL_INNER_RADIUS - 1f),
					centerX + ca * (WHEEL_OUTER_RADIUS + 1f),
					centerY + sa * (WHEEL_OUTER_RADIUS + 1f),
					SEPARATOR_ARGB,
					2f,
				)
			}

			hoveredPlayer?.let { tm ->
				val classArgb = (0xFF shl 24) or LeapMenuLogic.noammClassRgb(tm.dungeonClass)
				drawScaledCenteredText(mc, graphics, tm.name, centerX, centerY - 9f, classArgb, 1f)
				val status = if (tm.dead) "§cDEAD" else LeapMenuLogic.classDisplayName(tm.dungeonClass)
				drawScaledCenteredText(mc, graphics, status, centerX, centerY + 2f, classArgb, 0.8f)
			}
		} finally {
			graphics.pose().popMatrix()
		}
	}

	private fun refreshPlayers(mc: Minecraft, screen: AbstractContainerScreen<*>) {
		cachedPlayers.fill(null)
		cachedWheelSlots.fill(null)

		val level = mc.level
		val local = mc.player
		val selfName = local?.gameProfile?.name().orEmpty()
		val selfClass = if (selfName.isNotEmpty()) DungeonMapService.playerClass(selfName) else DungeonClass.UNKNOWN
		val liveByName = HashMap<String, Player>()
		if (level != null) {
			for (p in level.players()) {
				liveByName[p.gameProfile.name().lowercase()] = p
			}
		}

		val raw = mutableListOf<LeapTeammate>()
		val menu = screen.menu
		val containerSlots = (menu.slots.size - 36).coerceAtLeast(0).coerceAtMost(menu.slots.size)
		val seen = HashSet<String>()
		for (slotIdx in 0 until containerSlots) {
			val stack = menu.slots[slotIdx].item
			if (stack.isEmpty || !stack.`is`(Items.PLAYER_HEAD)) continue
			val name = LeapMenuLogic.parseHeadPlayerName(stack.hoverName.string) ?: continue
			if (!seen.add(name.lowercase())) continue
			val cls = DungeonMapService.playerClass(name)
			val dead = DungeonMapService.isPlayerDead(name)
			val live = liveByName[name.lowercase()]
			val inCore = live != null && DungeonMapService.stats?.floor?.number == 7 &&
				DungeonMapService.inBoss && LeapMenuLogic.isInF7Core(live.x, live.y, live.z)
			val isDoor = lastDoorOpener?.equals(name, ignoreCase = true) == true
			raw.add(LeapTeammate(name, cls, dead, slotIdx, inCore, isDoor, isSelf = false))
		}

		val sortMode = state.int(LeapMenuModule.SORTING)
		val sorted = LeapMenuLogic.sortTeammates(raw, sortMode, selfClass).take(4)
		for (i in sorted.indices) {
			cachedPlayers[i] = sorted[i]
		}

		val allForWheel = mutableListOf<LeapTeammate>()
		allForWheel.addAll(raw)
		if (selfName.isNotEmpty() && raw.none { it.name.equals(selfName, ignoreCase = true) }) {
			allForWheel.add(LeapTeammate(selfName, selfClass, dead = false, slotIndex = -1, isSelf = true))
		}
		cachedWheelSlots = LeapMenuLogic.buildWheelSlots(allForWheel, sortMode, selfClass)
	}

	private fun resolveSkin(mc: Minecraft, playerName: String): Identifier {
		val info = mc.connection?.getPlayerInfo(playerName)
			?: mc.connection?.onlinePlayers?.firstOrNull { it.profile.name().equals(playerName, ignoreCase = true) }
		return (info?.skin ?: DefaultPlayerSkin.getDefaultSkin()).body().texturePath()
	}

	private fun drawFloatingRect(
		graphics: GuiGraphicsExtractor,
		x: Float,
		y: Float,
		width: Float,
		height: Float,
		rgb: Int,
		alpha: Int,
	) {
		val a = (alpha and 0xFF) shl 24
		val base = a or (rgb and 0xFFFFFF)
		val light = a or LeapMenuLogic.brighterRgb(rgb)
		val dark = a or LeapMenuLogic.darkerRgb(rgb)
		val ix = x.toInt()
		val iy = y.toInt()
		val iw = width.toInt()
		val ih = height.toInt()

		graphics.fill(ix, iy, ix + 1, iy + ih, light)
		graphics.fill(ix + 1, iy, ix + iw, iy + 1, light)
		graphics.fill(ix + iw - 1, iy + 1, ix + iw, iy + ih, dark)
		graphics.fill(ix + 1, iy + ih - 1, ix + iw - 1, iy + ih, dark)
		graphics.fill(ix + 1, iy + 1, ix + iw - 1, iy + ih - 1, base)
	}

	private fun drawBorder(graphics: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, argb: Int) {
		graphics.fill(x, y, x + w, y + 1, argb)
		graphics.fill(x, y + h - 1, x + w, y + h, argb)
		graphics.fill(x, y + 1, x + 1, y + h - 1, argb)
		graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, argb)
	}

	private fun drawPlayerHead(graphics: GuiGraphicsExtractor, x: Int, y: Int, size: Int, skin: Identifier) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, skin, x, y, 8f, 8f, size, size, 8, 8, 64, 64, -1)
		graphics.blit(RenderPipelines.GUI_TEXTURED, skin, x, y, 40f, 8f, size, size, 8, 8, 64, 64, -1)
	}

	private fun drawScaledCenteredText(
		mc: Minecraft,
		graphics: GuiGraphicsExtractor,
		text: String,
		cx: Float,
		y: Float,
		argb: Int,
		scale: Float,
	) {
		val width = mc.font.width(text) * scale
		val x = cx - width / 2f
		graphics.pose().pushMatrix()
		try {
			graphics.pose().translate(x, y)
			if (scale != 1f) graphics.pose().scale(scale, scale)
			graphics.text(mc.font, text, 0, 0, argb, true)
		} finally {
			graphics.pose().popMatrix()
		}
	}

	private fun drawLine(
		graphics: GuiGraphicsExtractor,
		x1: Float,
		y1: Float,
		x2: Float,
		y2: Float,
		argb: Int,
		thickness: Float,
	) {
		val dx = x2 - x1
		val dy = y2 - y1
		val distance = sqrt(dx * dx + dy * dy)
		val angle = atan2(dy, dx)
		graphics.pose().pushMatrix()
		try {
			graphics.pose().translate(x1, y1)
			graphics.pose().rotate(angle)
			graphics.pose().translate(0f, -thickness / 2f)
			graphics.pose().scale(distance, thickness)
			graphics.fill(0, 0, 1, 1, argb)
		} finally {
			graphics.pose().popMatrix()
		}
	}

	private fun drawAnnularSegment(
		graphics: GuiGraphicsExtractor,
		centerX: Float,
		centerY: Float,
		innerRadius: Float,
		outerRadius: Float,
		startAngle: Double,
		endAngle: Double,
		argb: Int,
	) {
		val diameter = ceil(outerRadius * 2f).toInt() + 2
		val pose = Matrix3x2f(graphics.pose())
		graphics.guiRenderState.addGuiElement(object : GuiElementRenderState {
			override fun buildVertices(buffer: VertexConsumer) {
				val steps = ceil((endAngle - startAngle) * outerRadius / 2.0).toInt().coerceAtLeast(1)
				val step = (endAngle - startAngle) / steps
				for (index in 0 until steps) {
					val a1 = startAngle + index * step
					val a2 = a1 + step
					val c1 = cos(a1).toFloat()
					val s1 = sin(a1).toFloat()
					val c2 = cos(a2).toFloat()
					val s2 = sin(a2).toFloat()
					buffer.addVertexWith2DPose(pose, centerX + c1 * outerRadius, centerY + s1 * outerRadius).setColor(argb)
					buffer.addVertexWith2DPose(pose, centerX + c1 * innerRadius, centerY + s1 * innerRadius).setColor(argb)
					buffer.addVertexWith2DPose(pose, centerX + c2 * innerRadius, centerY + s2 * innerRadius).setColor(argb)
					buffer.addVertexWith2DPose(pose, centerX + c2 * outerRadius, centerY + s2 * outerRadius).setColor(argb)
				}
			}

			override fun pipeline() = RenderPipelines.GUI
			override fun textureSetup() = TextureSetup.noTexture()
			override fun scissorArea(): ScreenRectangle? = null
			override fun bounds(): ScreenRectangle = ScreenRectangle(
				floor(centerX - outerRadius).toInt() - 1,
				floor(centerY - outerRadius).toInt() - 1,
				diameter,
				diameter,
			).transformMaxBounds(pose)
		})
	}
}
