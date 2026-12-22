package com.hydraaddons.slayer.general.info

import com.hydraaddons.util.monotonicMillis
import com.hydraaddons.gui.HudPanel
import com.hydraaddons.gui.HudPanelSource
import com.hydraaddons.ModuleRegistry
import com.hydraaddons.slayer.SlayerFamily
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

object SlayerInfoService : HudPanelSource {
	private val state = requireNotNull(ModuleRegistry.state(SlayerInfoModule.ID))
	private var session = SlayerSession()
	private val count = BossCount()
	private var version = -1L
	private var enabled = false
	private var active = false
	private var trackingOthers = false

	@Volatile override var panel: HudPanel = InfoPanel.build(state, null, false, count.display)
		private set

	val countDisplay get() = count.display
	val includeOthers get() = state.enabled && !state.bool("own")
	internal val encounterRevision get() = session.encounterRevision
	private fun now() = monotonicMillis()

	fun tick() {
		if (enabled && !state.enabled) pause()
		if (trackingOthers && !includeOthers) ForeignBossEvents.clear()
		trackingOthers = includeOthers
		if (enabled != state.enabled || version != ModuleRegistry.version || active != session.active(now())) refresh()
	}

	fun pause() {
		session.pause()
		ForeignBossEvents.clear()
		refresh()
	}

	fun disconnect() {
		session = SlayerSession()
		count.edit("clear")
		pause()
	}

	fun edit(input: String): Boolean {
		if (!count.edit(input)) return false
		refresh()
		return true
	}

	fun receive(content: Component) {
		if (!state.enabled) return
		val message = content.string
		if (!message.contains("slayer", ignoreCase = true)) return
		val time = now()
		for (line in message.lineSequence()) session.message(line, time)?.let(::completed)
	}

	fun foreign(family: SlayerFamily) {
		if (!includeOthers) return
		session.foreign(family, now())
		completed(family)
	}

	private fun completed(family: SlayerFamily) {
		val command = count.killed(family, sendToParty = state.bool(SlayerInfoModule.SEND_TO_PARTY))
		refresh()
		if (command != null) Minecraft.getInstance().connection?.sendCommand(command)
	}

	private fun refresh() {
		version = ModuleRegistry.version
		enabled = state.enabled
		active = session.active(now())
		panel = InfoPanel.build(state, session.stats, active, count.display)
	}
}
