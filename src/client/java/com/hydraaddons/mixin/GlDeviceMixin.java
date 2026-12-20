package com.hydraaddons.mixin;

import com.hydraaddons.gui.GuiController;
import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.nativebridge.NativeUi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.mojang.blaze3d.opengl.GlDevice")
public class GlDeviceMixin {
	@Inject(method = "<init>", at = @At("TAIL"))
	private void hydraaddons_initializeOpenGl(CallbackInfo callback) {
		try {
			NativeUi.INSTANCE.initializeOpenGl();
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("initializeOpenGl", error);
		}
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void hydraaddons_shutdownOpenGl(CallbackInfo callback) {
		try {
			GuiController.INSTANCE.shutdown();
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("shutdownOpenGl", error);
		}
	}
}
