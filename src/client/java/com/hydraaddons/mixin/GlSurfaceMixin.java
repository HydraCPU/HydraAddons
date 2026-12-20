package com.hydraaddons.mixin;

import com.hydraaddons.gui.GuiController;
import com.hydraaddons.gui.UiErrors;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.mojang.blaze3d.opengl.GlSurface")
public class GlSurfaceMixin {
	@Shadow private int swapchainWidth;
	@Shadow private int swapchainHeight;

	@Inject(method = "present", at = @At("HEAD"))
	private void hydraaddons_renderOpenGlOverlay(CallbackInfo callback) {
		try {
			GuiController.INSTANCE.renderOverlayOpenGl(swapchainWidth, swapchainHeight);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("renderOpenGlOverlay", error);
		}
	}
}
