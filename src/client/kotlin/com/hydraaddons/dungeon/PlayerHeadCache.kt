package com.hydraaddons.dungeon

import com.hydraaddons.gui.UiErrors
import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.core.ClientAsset
import net.minecraft.resources.Identifier

object PlayerHeadCache {
	private data class Head(val texture: Identifier, val hex: String)
	private val heads = mutableMapOf<String, Head>()

	fun clear() = heads.clear()

	fun hexFor(mc: Minecraft, marker: PlayerMarker): String {
		if (marker.name.isEmpty()) return ""
		val key = marker.name.lowercase()
		val previous = heads[key]
		val skin = mc.connection?.getPlayerInfoIgnoreCase(marker.name)?.skin
		val body = skin?.body() ?: return previous?.hex.orEmpty()
		val path = body.texturePath()
		if (previous?.texture == path) return previous.hex
		val hex = try {
			if (body is ClientAsset.ResourceTexture) {
				mc.resourceManager.open(path).use { stream -> NativeImage.read(stream).use(::encode) }
			} else {
				val texture = mc.textureManager.getTexture(path) as? DynamicTexture
				texture?.pixels?.let(::encode).orEmpty()
			}
		} catch (error: Exception) {
			UiErrors.report("Dungeon Map player skin", error)
			""
		}
		if (hex.isNotEmpty()) {
			heads[key] = Head(path, hex)
			return hex
		}
		return previous?.hex.orEmpty()
	}

	private fun encode(image: NativeImage): String =
		PlayerHeadPixels.encode(PlayerHeadPixels.compose(image.width, image.height, image::getPixel))
}
