package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.util.monotonicMillis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.lwjgl.glfw.GLFW
import kotlin.math.abs
import kotlin.math.roundToInt

object LeapMenuService {
	private data class CardEntry(
		val teammate: LeapTeammate,
		val stack: ItemStack,
		val x: Int,
		val y: Int,
		val w: Int,
		val h: Int,
	)

	private val state = requireNotNull(ModuleRegistry.state(LeapMenuModule.ID))
	private var lastDoorOpener: String? = null
	private var hidePlayersUntilMs = 0L
	private var cachedCards: List<CardEntry> = emptyList()

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		lastDoorOpener = null
		hidePlayersUntilMs = 0L
		cachedCards = emptyList()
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

	fun renderCustomMenu(
		screen: AbstractContainerScreen<*>,
		graphics: GuiGraphicsExtractor,
		mouseX: Int,
		mouseY: Int,
	): Boolean {
		if (!isCustomMenuActive(screen)) {
			cachedCards = emptyList()
			return false
		}
		val mc = Minecraft.getInstance()
		val cards = buildCards(mc, screen, graphics.guiWidth(), graphics.guiHeight())
		cachedCards = cards

		graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), 0x880B0D14.toInt())
		val title = "Spirit Leap"
		graphics.centeredText(mc.font, title, graphics.guiWidth() / 2, (graphics.guiHeight() * 0.16f).roundToInt(), 0xFFFFFFFF.toInt())

		if (cards.isEmpty()) {
			graphics.centeredText(mc.font, "§7No teammates found", graphics.guiWidth() / 2, graphics.guiHeight() / 2, 0xFFAAAAAA.toInt())
			return true
		}

		val tintDead = state.bool(LeapMenuModule.TINT_DEAD)
		val highlightCore = state.bool(LeapMenuModule.HIGHLIGHT_CORE)
		val highlightDoor = state.bool(LeapMenuModule.LAST_DOOR_OPENER)
		val showKeys = state.bool(LeapMenuModule.LEAP_KEYBINDS)

		for (i in cards.indices) {
			val card = cards[i]
			val hovered = mouseX in card.x until (card.x + card.w) && mouseY in card.y until (card.y + card.h)
			val classRgb = TeammateEspLogic.classRgb(card.teammate.dungeonClass)
			val bg = when {
				card.teammate.dead && tintDead -> if (hovered) 0xCC4A1818.toInt() else 0xBB341212.toInt()
				card.teammate.inCore && highlightCore -> if (hovered) 0xCC1E3A4A.toInt() else 0xBB142834.toInt()
				card.teammate.lastDoorOpener && highlightDoor -> if (hovered) 0xCC3C3216.toInt() else 0xBB2A2210.toInt()
				hovered -> 0xDD222736.toInt()
				else -> 0xCC141822.toInt()
			}
			val border = if (hovered) (0xFF shl 24) or classRgb else 0xAA3A4258.toInt()
			graphics.fill(card.x, card.y, card.x + card.w, card.y + card.h, bg)
			graphics.fill(card.x, card.y, card.x + 4, card.y + card.h, (0xFF shl 24) or classRgb)
			graphics.outline(card.x, card.y, card.w, card.h, border)

			val iconX = card.x + 12
			val iconY = card.y + (card.h - 16) / 2
			graphics.item(card.stack, iconX, iconY)

			val textX = iconX + 24
			val nameColor = if (card.teammate.dead && tintDead) 0xFFFF6666.toInt() else 0xFFFFFFFF.toInt()
			graphics.text(mc.font, card.teammate.name, textX, card.y + 10, nameColor, true)
			val classLabel = card.teammate.dungeonClass.name.lowercase().replaceFirstChar { it.uppercase() }
			graphics.text(mc.font, classLabel, textX, card.y + 23, (0xFF shl 24) or classRgb, true)

			val badges = buildString {
				if (card.teammate.dead) append("§cDEAD ")
				if (card.teammate.inCore && highlightCore) append("§bCORE ")
				if (card.teammate.lastDoorOpener && highlightDoor) append("§6DOOR ")
			}.trim()
			if (badges.isNotEmpty()) {
				graphics.text(mc.font, badges, textX, card.y + 35, 0xFFFFFFFF.toInt(), true)
			}
			if (showKeys && i < 4) {
				val keyBadge = "[${i + 1}]"
				val kw = mc.font.width(keyBadge)
				graphics.text(mc.font, keyBadge, card.x + card.w - kw - 8, card.y + 10, 0xFF8A94A6.toInt(), true)
			}
		}
		return true
	}

	fun onMouseClick(screen: AbstractContainerScreen<*>, event: MouseButtonEvent): Boolean {
		if (!isCustomMenuActive(screen)) return false
		val button = event.button()
		if (state.bool(LeapMenuModule.LEFT_CLICK_ONLY) && button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return true
		val mx = event.x().roundToInt()
		val my = event.y().roundToInt()
		val hit = cachedCards.firstOrNull { mx in it.x until (it.x + it.w) && my in it.y until (it.y + it.h) }
		if (hit != null) {
			clickTeammate(Minecraft.getInstance(), screen, hit.teammate)
		}
		return true
	}

	fun onKeyPressed(screen: AbstractContainerScreen<*>, event: KeyEvent): Boolean {
		if (!isCustomMenuActive(screen)) return false
		val key = event.input()
		if (key == GLFW.GLFW_KEY_ESCAPE) return false
		if (!state.bool(LeapMenuModule.LEAP_KEYBINDS)) return false
		val idx = when (key) {
			GLFW.GLFW_KEY_1 -> 0
			GLFW.GLFW_KEY_2 -> 1
			GLFW.GLFW_KEY_3 -> 2
			GLFW.GLFW_KEY_4 -> 3
			else -> return false
		}
		val card = cachedCards.getOrNull(idx) ?: return true
		clickTeammate(Minecraft.getInstance(), screen, card.teammate)
		return true
	}

	private fun clickTeammate(mc: Minecraft, screen: AbstractContainerScreen<*>, teammate: LeapTeammate) {
		val player = mc.player ?: return
		mc.gameMode?.handleContainerInput(screen.menu.containerId, teammate.slotIndex, 0, ContainerInput.PICKUP, player)
	}

	private fun buildCards(
		mc: Minecraft,
		screen: AbstractContainerScreen<*>,
		guiW: Int,
		guiH: Int,
	): List<CardEntry> {
		val level = mc.level
		val local = mc.player
		val selfClass = local?.let { DungeonMapService.playerClass(it.gameProfile.name()) } ?: DungeonClass.UNKNOWN
		val liveByName = HashMap<String, Player>()
		if (level != null) {
			for (p in level.players()) {
				liveByName[p.gameProfile.name().lowercase()] = p
			}
		}

		val raw = mutableListOf<Pair<LeapTeammate, ItemStack>>()
		val menu = screen.menu
		val maxSlot = minOf(menu.slots.size, 36)
		for (slotIdx in 0 until maxSlot) {
			val stack = menu.slots[slotIdx].item
			if (stack.isEmpty || !stack.`is`(Items.PLAYER_HEAD)) continue
			val name = LeapMenuLogic.parseHeadPlayerName(stack.hoverName.string) ?: continue
			val cls = DungeonMapService.playerClass(name)
			val dead = DungeonMapService.isPlayerDead(name)
			val live = liveByName[name.lowercase()]
			val inCore = live != null && DungeonMapService.stats?.floor?.number == 7 &&
				LeapMenuLogic.isInF7Core(live.x, live.y, live.z)
			val isDoor = lastDoorOpener?.equals(name, ignoreCase = true) == true
			raw.add(LeapTeammate(name, cls, dead, slotIdx, inCore, isDoor) to stack)
		}

		val stackMap = raw.associate { it.first.name to it.second }
		val sorted = LeapMenuLogic.sortTeammates(raw.map { it.first }, state.int(LeapMenuModule.SORTING), selfClass).take(4)
		val scale = (state.number(LeapMenuModule.SCALE) / 100.0).coerceIn(0.4, 1.2)
		val cardW = (175.0 * scale).roundToInt().coerceAtLeast(110)
		val cardH = (56.0 * scale).roundToInt().coerceAtLeast(44)
		val gap = (14.0 * scale).roundToInt().coerceAtLeast(8)
		val cx = guiW / 2
		val cy = guiH / 2
		val wheel = state.int(LeapMenuModule.RENDER_MODE) == LeapMenuModule.MODE_WHEEL

		val out = mutableListOf<CardEntry>()
		for (i in sorted.indices) {
			val tm = sorted[i]
			val (x, y) = if (wheel) {
				val radiusX = cardW / 2 + gap * 2 + 24
				val radiusY = cardH / 2 + gap * 2 + 16
				when (i) {
					0 -> (cx - cardW / 2) to (cy - radiusY - cardH / 2)
					1 -> (cx + radiusX - cardW / 2) to (cy - cardH / 2)
					2 -> (cx - cardW / 2) to (cy + radiusY - cardH / 2)
					else -> (cx - radiusX - cardW / 2) to (cy - cardH / 2)
				}
			} else {
				val col = i % 2
				val row = i / 2
				val totalW = cardW * 2 + gap
				val totalH = cardH * 2 + gap
				val startX = cx - totalW / 2
				val startY = cy - totalH / 2
				(startX + col * (cardW + gap)) to (startY + row * (cardH + gap))
			}
			out.add(CardEntry(tm, stackMap[tm.name] ?: ItemStack(Items.PLAYER_HEAD), x, y, cardW, cardH))
		}
		return out
	}
}
