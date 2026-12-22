package com.hydraaddons.mixin;

import com.hydraaddons.gui.GuiController;
import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.nativebridge.NativeUi;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.systems.GpuSurface;
import com.mojang.blaze3d.vulkan.VulkanGpuSurface;
import it.unimi.dsi.fastutil.longs.LongList;
import java.nio.LongBuffer;
import org.lwjgl.vulkan.VkSurfaceCapabilitiesKHR;
import org.lwjgl.vulkan.VkSwapchainCreateInfoKHR;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VulkanGpuSurface.class)
public abstract class VulkanGpuSurfaceMixin {
	@Shadow @Final private LongList swapchainImages;
	@Shadow private int currentImageIndex;
	@Shadow private int swapchainWidth;
	@Shadow private int swapchainHeight;
	@Shadow @Final private int swapchainImageFormat;

	@ModifyArg(method = "present", at = @At(value = "INVOKE",
		target = "Lorg/lwjgl/vulkan/VkPresentInfoKHR;pWaitSemaphores(Ljava/nio/LongBuffer;)Lorg/lwjgl/vulkan/VkPresentInfoKHR;"), index = 0)
	private LongBuffer hydraaddons_renderOverlay(LongBuffer wait) {
		if (currentImageIndex < 0 || currentImageIndex >= swapchainImages.size()) return wait;
		try {
			long image = swapchainImages.getLong(currentImageIndex);
			GuiController.INSTANCE.renderOverlay(image, swapchainWidth, swapchainHeight, swapchainImageFormat, wait);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("renderOverlay", error);
		}
		return wait;
	}

	@Inject(method = "configure", at = @At(value = "INVOKE",
		target = "Lorg/lwjgl/vulkan/VkSwapchainCreateInfoKHR;imageUsage(I)Lorg/lwjgl/vulkan/VkSwapchainCreateInfoKHR;",
		shift = At.Shift.AFTER))
	private void hydraaddons_configureUsage(GpuSurface.Configuration configuration, CallbackInfo callback,
		@Local VkSurfaceCapabilitiesKHR capabilities, @Local VkSwapchainCreateInfoKHR info) {
		try {
			NativeUi.INSTANCE.configureSwapchain(info, capabilities.supportedUsageFlags());
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("configureSwapchain", error);
		}
	}

	@Inject(method = "destroySwapchain", at = @At("HEAD"))
	private void hydraaddons_invalidateSwapchain(CallbackInfo callback) {
		// If Hydra's children could not be retired, do not reach vkDestroySwapchainKHR.
		NativeUi.INSTANCE.invalidateSwapchain();
	}
}
