package com.hydraaddons.mixin;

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
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void hydraaddons_shutdownOpenGl(CallbackInfo callback) {
		try {
			NativeUi.INSTANCE.shutdown();
		} catch (Throwable ignored) {
		}
	}
}
