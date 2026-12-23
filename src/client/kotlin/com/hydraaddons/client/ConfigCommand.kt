package com.hydraaddons.client

import com.hydraaddons.config.ConfigProfiles
import com.hydraaddons.gui.GuiController
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

object ConfigCommand {
	fun exportBranch(): LiteralArgumentBuilder<FabricClientCommandSource> {
		val config = literal("config").executes { export(it.source, null) }
		config.then(
			argument("name", StringArgumentType.greedyString())
				.suggests { _, builder ->
					for (name in ConfigProfiles.list()) {
						if (name.startsWith(builder.remaining, ignoreCase = true)) builder.suggest(name)
					}
					builder.buildFuture()
				}
				.executes { export(it.source, StringArgumentType.getString(it, "name")) },
		)
		return literal("export").then(config)
	}

	fun importBranch(): LiteralArgumentBuilder<FabricClientCommandSource> {
		val config = literal("config").executes {
			import(it.source, Minecraft.getInstance().keyboardHandler.clipboard, fromChatArg = false)
		}
		config.then(
			argument("data", StringArgumentType.greedyString())
				.executes { import(it.source, StringArgumentType.getString(it, "data"), fromChatArg = true) },
		)
		return literal("import").then(config)
	}

	private fun export(source: FabricClientCommandSource, name: String?): Int {
		GuiController.flushPendingSave()
		val exported = ConfigProfiles.exportConfig(name)
		if (exported == null) {
			val message = if (name.isNullOrBlank()) "No active config to export." else "Config \"$name\" not found."
			source.sendError(Component.literal(message))
			return 0
		}
		Minecraft.getInstance().keyboardHandler.clipboard = exported.data
		source.sendFeedback(Component.literal("Exported config \"${exported.name}\" to clipboard. Run /ha import config to import."))
		return 1
	}

	private fun import(source: FabricClientCommandSource, raw: String, fromChatArg: Boolean): Int {
		GuiController.flushPendingSave()
		val result = ConfigProfiles.importConfig(raw)
		if (!result.ok) {
			val message = if (fromChatArg) {
				"Import failed: chat cuts messages at 256 chars. Copy the string and run /ha import config with no arguments."
			} else {
				"Import failed: ${result.error}."
			}
			source.sendError(Component.literal(message))
			return 0
		}
		GuiController.refreshBindLabelsIfOpen()
		val note = if (result.renamed) " (renamed to avoid conflict)" else ""
		source.sendFeedback(Component.literal("Imported config \"${result.name}\"$note and switched to it."))
		return 1
	}
}
