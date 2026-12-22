package com.hydraaddons.slayer.general.info

import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.minecraft.network.chat.Component

object BossCountCommand {
	fun branch(): LiteralArgumentBuilder<FabricClientCommandSource> {
		val count = literal("count").executes { show(it.source) }
		count.then(argument("edit", StringArgumentType.greedyString())
			.suggests { _, builder ->
				for (option in listOf("add ", "add count ", "add goal ", "subtract ", "subtract goal ", "remove ", "clear")) {
					if (option.startsWith(builder.remaining, ignoreCase = true)) builder.suggest(option)
				}
				builder.buildFuture()
			}
			.executes {
				if (SlayerInfoService.edit(StringArgumentType.getString(it, "edit"))) show(it.source)
				else {
					it.source.sendError(Component.literal("Use <goal>, <kills> <goal>, add|subtract [goal] <n>, or clear."))
					0
				}
			})
		return literal("boss").then(count)
	}

	private fun show(source: FabricClientCommandSource): Int {
		source.sendFeedback(Component.literal("Slayer Info • Boss count ${SlayerInfoService.countDisplay}"))
		return 1
	}
}
