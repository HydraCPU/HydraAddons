package com.hydraaddons.slayer

import com.hydraaddons.slayer.general.SlayerAlertsService
import com.hydraaddons.slayer.general.SlayerFocusService
import com.hydraaddons.slayer.general.info.SlayerInfoService
import com.hydraaddons.slayer.voidgloom.SlayerAutoSwapService
import com.hydraaddons.util.monotonicMillis
import net.minecraft.network.chat.Component

object SlayerChatPipeline {
	fun systemPacket(content: Component) = SlayerInfoService.receive(content)

	fun gameMessage(content: Component, overlay: Boolean) {
		if (overlay) return
		val now = monotonicMillis()
		val text = content.string
		SlayerEncounterService.receive(text, now)
		SlayerFocusService.receive(text, now)
		SlayerAlertsService.receive(text, now)
		SlayerAutoSwapService.systemMessage(text)
	}

	fun overlayActionBar(content: Component) = SlayerAutoSwapService.actionBar(content.string, fromOverlay = true)

	fun actionBar(content: Component) = SlayerAutoSwapService.actionBar(content.string, fromOverlay = false)
}
