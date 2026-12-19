package com.hydraaddons.mixin;

import com.hydraaddons.gui.GuiController;
import com.hydraaddons.nativebridge.NativeUi;
import com.mojang.blaze3d.systems.GpuSurface;
import com.mojang.blaze3d.systems.SurfaceException;
import com.mojang.blaze3d.vulkan.VulkanDevice;
import com.mojang.blaze3d.vulkan.VulkanGpuSurface;
import it.unimi.dsi.fastutil.longs.LongList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VulkanGpuSurface.class)
public abstract class VulkanGpuSurfaceMixin {
	@Shadow @Final private LongList swapchainImages;
	@Shadow private int currentImageIndex;
	@Shadow private int swapchainWidth;
	@Shadow private int swapchainHeight;
	@Shadow @Final private int swapchainImageFormat;
	@Shadow @Final private VulkanDevice device;

	@Inject(method = "present", at = @At("HEAD"))
	private void hydraaddons_renderOverlay(CallbackInfo callback) {
		try {
			if (currentImageIndex < 0 || currentImageIndex >= swapchainImages.size()) return;
			long image = swapchainImages.getLong(currentImageIndex);
			GuiController.INSTANCE.renderOverlay(image, swapchainWidth, swapchainHeight, swapchainImageFormat);
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "configure", at = @At("HEAD"))
	private void hydraaddons_invalidateSwapchain(GpuSurface.Configuration configuration, CallbackInfo callback) throws SurfaceException {
		try {
			NativeUi.INSTANCE.invalidateSwapchain();
		} catch (Throwable ignored) {
		}
	}
}
