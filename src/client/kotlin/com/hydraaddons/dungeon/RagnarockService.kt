package com.hydraaddons.dungeon

import com.hydraaddons.ModuleRegistry
import com.hydraaddons.gui.GuiController
import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.util.skyBlockItemId
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack

object RagnarockService {
	private val state = requireNotNull(ModuleRegistry.state(RagnarockModule.ID))
	private val tracker = RagnarockTracker()
	@Volatile private var bannerText: String? = null
	@Volatile private var bannerExpiresAt = 0L

	fun isEnabled(): Boolean = state.enabled

	fun reset() {
		tracker.reset()
		bannerText = null
		bannerExpiresAt = 0L
	}

	fun onChat(mc: Minecraft, content: Component) {
		if (!state.enabled) return
		val event = tracker.onChat(content.string, monotonicMillis()) ?: return
		dispatch(mc, event)
	}

	fun onActionBar(mc: Minecraft, content: Component) {
		if (!state.enabled) return
		val player = mc.player ?: return
		val held = isRagnarockAxe(player.mainHandItem) || isRagnarockAxe(player.offhandItem)
		val stack = findRagnarockStack(player, allowInventoryFallback = true)
		val gain = stack?.let(::readStrengthGain) ?: 0
		val event = tracker.onActionBar(content.string, held, gain, monotonicMillis()) ?: return
		dispatch(mc, event)
	}

	fun onSoundPacket(mc: Minecraft, packet: ClientboundSoundPacket) {
		if (!state.enabled) return
		val player = mc.player ?: return
		val dx = packet.x - player.x
		val dy = packet.y - player.y
		val dz = packet.z - player.z
		val nearPlayer = dx * dx + dy * dy + dz * dz <= 36.0
		handleWolfSound(mc, player, packet.sound.value().location.path, packet.pitch, nearPlayer)
	}

	fun onSoundEntityPacket(mc: Minecraft, packet: ClientboundSoundEntityPacket) {
		if (!state.enabled) return
		val player = mc.player ?: return
		handleWolfSound(mc, player, packet.sound.value().location.path, packet.pitch, packet.id == player.id)
	}

	private fun handleWolfSound(mc: Minecraft, player: Player, soundPath: String, pitch: Float, nearPlayer: Boolean) {
		val held = isRagnarockAxe(player.mainHandItem) || isRagnarockAxe(player.offhandItem)
		val stack = findRagnarockStack(player, allowInventoryFallback = nearPlayer)
		val gain = stack?.let(::readStrengthGain) ?: 0
		val event = tracker.onSound(soundPath, pitch, held, nearPlayer, gain, monotonicMillis()) ?: return
		dispatch(mc, event)
	}

	private fun dispatch(mc: Minecraft, event: RagnarockEvent) {
		val now = monotonicMillis()
		when (event) {
			is RagnarockEvent.CastCompleted -> {
				if (!state.bool(RagnarockModule.STRENGTH_GAINED)) return
				if (event.strengthGain > 0) {
					mc.gui.hud.chat.addClientSystemMessage(
						Component.literal("§d[Hydra] §fGained strength: §c+${event.strengthGain}"),
					)
					bannerText = "§a+${event.strengthGain} Strength!"
				} else {
					bannerText = "§aRagnarock Casted!"
				}
				bannerExpiresAt = now + 2500L
				if (state.bool(RagnarockModule.PLAY_SOUND)) {
					mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 1.2f, 0.8f))
				}
			}
			RagnarockEvent.Cancelled -> {
				if (!state.bool(RagnarockModule.CANCEL_ALERT)) return
				bannerText = "§cRagnarock Cancelled"
				bannerExpiresAt = now + 2000L
				if (state.bool(RagnarockModule.PLAY_SOUND)) {
					mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 0.25f, 1.0f))
				}
			}
		}
	}

	private fun readStrengthGain(stack: ItemStack): Int {
		val loreComp = stack.get(DataComponents.LORE) ?: return 0
		val direct = RagnarockLogic.parseStrengthGain(loreComp.lines().map { it.string })
		if (direct > 0) return direct
		return RagnarockLogic.parseStrengthGain(loreComp.styledLines().map { it.string })
	}

	private fun findRagnarockStack(player: Player, allowInventoryFallback: Boolean): ItemStack? {
		val held = player.mainHandItem
		if (isRagnarockAxe(held)) return held
		val offhand = player.offhandItem
		if (isRagnarockAxe(offhand)) return offhand
		if (!allowInventoryFallback) return null
		val inv = player.inventory
		for (slot in 0 until 9) {
			val stack = inv.getItem(slot)
			if (isRagnarockAxe(stack)) return stack
		}
		for (slot in 9 until 36) {
			val stack = inv.getItem(slot)
			if (isRagnarockAxe(stack)) return stack
		}
		return null
	}

	private fun isRagnarockAxe(stack: ItemStack): Boolean {
		if (stack.isEmpty) return false
		val id = skyBlockItemId(stack.get(DataComponents.CUSTOM_DATA))
		if (id == "RAGNAROCK_AXE") return true
		val name = DungeonRunState.stripFormatting(stack.hoverName.string)
		return name.contains("Ragnarock", ignoreCase = true)
	}

	fun renderHud(mc: Minecraft, graphics: GuiGraphicsExtractor) {
		if (!state.enabled || mc.player == null || mc.gui.hud.isHidden() || GuiController.isOpen()) return
		val text = bannerText ?: return
		if (monotonicMillis() >= bannerExpiresAt) {
			bannerText = null
			return
		}
		graphics.pose().pushMatrix()
		try {
			graphics.pose().translate(graphics.guiWidth() * 0.5f, graphics.guiHeight() * 0.36f)
			graphics.pose().scale(2.0f, 2.0f)
			graphics.centeredText(mc.font, text, 0, 0, 0xFFFFFFFF.toInt())
		} finally {
			graphics.pose().popMatrix()
		}
	}
}
