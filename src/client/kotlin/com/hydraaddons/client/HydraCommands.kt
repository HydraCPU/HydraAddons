package com.hydraaddons.client

import com.hydraaddons.slayer.general.info.BossCountCommand
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal

object HydraCommands {
	fun register(openMenu: () -> Unit) {
		ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
			for (name in listOf("hydraaddons", "hydra", "ha")) {
				val root = literal(name).executes {
					openMenu()
					1
				}
				dispatcher.register(
					root.then(BossCountCommand.branch())
						.then(ConfigCommand.exportBranch())
						.then(ConfigCommand.importBranch()),
				)
			}
		}
	}
}
