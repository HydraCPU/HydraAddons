package com.hydraaddons.dungeon

import com.hydraaddons.gui.HudPanel
import com.hydraaddons.gui.UiErrors
import com.hydraaddons.nativebridge.NativeUi
import com.mojang.blaze3d.GpuFormat
import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.FilterMode
import com.mojang.blaze3d.textures.GpuTexture
import com.mojang.blaze3d.textures.GpuTextureView
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.state.gui.GuiElementRenderState
import java.nio.ByteOrder

object DungeonMapTabLayer {
	private var atlas: GpuTextureView? = null
	private var lastPanel: HudPanel? = null
	private var lastWidth = 0
	private var lastHeight = 0
	private var mesh: DungeonMapMesh? = null
	@Volatile var submitted = false
		private set

	fun beginFrame() {
		submitted = false
	}

	fun submit(graphics: GuiGraphicsExtractor) {
		val panel = DungeonMapService.panel
		if (!panel.visible || !NativeUi.isAvailable()) return
		val window = Minecraft.getInstance().window
		val width = window.width
		val height = window.height
		if (width <= 0 || height <= 0) return
		if (lastPanel !== panel || width != lastWidth || height != lastHeight) {
			val data = NativeUi.extractDungeonMap(panel.json, width, height, atlas == null) ?: return
			val next = DungeonMapMesh(data)
			if (next.atlasWidth > 0) uploadAtlas(next)
			mesh = next
			lastPanel = panel
			lastWidth = width
			lastHeight = height
		}
		val current = mesh ?: return
		val texture = atlas ?: return
		val sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)
		val setup = TextureSetup.singleTexture(texture, sampler)
		val scale = window.guiScale
		val bounds = ScreenRectangle(0, 0, graphics.guiWidth(), graphics.guiHeight())
		graphics.nextStratum()
		graphics.guiRenderState.addGuiElement(object : GuiElementRenderState {
			override fun pipeline() = RenderPipelines.GUI_TEXTURED
			override fun textureSetup() = setup
			override fun bounds() = bounds
			override fun scissorArea(): ScreenRectangle? = null
			override fun buildVertices(buffer: VertexConsumer) {
				current.forEachVertex(scale) { x, y, u, v, color ->
					buffer.addVertex(x, y, 0f).setUv(u, v).setColor(color)
				}
			}
		})
		submitted = true
	}

	private fun uploadAtlas(next: DungeonMapMesh) {
		val device = RenderSystem.getDevice()
		val usage = GpuTexture.USAGE_COPY_DST or GpuTexture.USAGE_TEXTURE_BINDING
		val texture = device.createTexture("Dungeon Map", usage, GpuFormat.RGBA8_UNORM, next.atlasWidth, next.atlasHeight, 1, 1)
		try {
			NativeImage(next.atlasWidth, next.atlasHeight, false).use { image ->
				image.pixelBytes.order(ByteOrder.nativeOrder()).asIntBuffer()
					.put(next.data, next.atlasOffset, next.data.size - next.atlasOffset)
				device.createCommandEncoder().writeToTexture(texture, image)
			}
			val view = device.createTextureView(texture)
			val previous = atlas
			atlas = view
			previous?.let(::release)
		} finally {
			if (atlas?.texture() !== texture) texture.close()
		}
	}

	private fun release(view: GpuTextureView) {
		val texture = view.texture()
		try {
			view.close()
		} finally {
			texture.close()
		}
	}

	fun clear() {
		submitted = false
		lastPanel = null
		mesh = null
		val previous = atlas ?: return
		atlas = null
		try {
			release(previous)
		} catch (error: RuntimeException) {
			UiErrors.report("Dungeon Map atlas release", error)
		}
	}
}
