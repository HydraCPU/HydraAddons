package com.hydraaddons.visuals

import com.hydraaddons.module.ModuleRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.entity.state.AvatarRenderState
import net.minecraft.client.renderer.entity.state.HumanoidRenderState

object HideArmorService {
	private val state = requireNotNull(ModuleRegistry.state(HideArmorModule.ID))

	fun shouldHide(renderState: HumanoidRenderState): Boolean {
		if (renderState !is AvatarRenderState) return false
		return HideArmorPolicy.shouldHide(
			state.enabled,
			state.int(HideArmorModule.TARGET),
			renderState.id,
			Minecraft.getInstance().player?.id,
		)
	}
}
