package com.hydraaddons.mixin;

import com.hydraaddons.gui.GuiController;
import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.nativebridge.NativeUi;
import com.mojang.blaze3d.vulkan.VulkanDevice;
import com.mojang.blaze3d.vulkan.VulkanQueue;
import org.lwjgl.vulkan.VkDevice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VulkanDevice.class)
public class VulkanDeviceMixin {
	@Inject(method = "<init>", at = @At("TAIL"))
	private void hydraaddons_initializeNative(CallbackInfo callback) {
		try {
			VulkanDevice self = (VulkanDevice) (Object) this;
			VkDevice device = self.vkDevice();
			VulkanQueue queue = self.graphicsQueue();
			NativeUi.INSTANCE.initialize(
				self.instance().vkInstance().address(),
				device.getPhysicalDevice().address(),
				device.address(),
				queue.queueFamilyIndex(),
				queue.vkQueue().address()
			);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("initializeNative", error);
		}
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void hydraaddons_shutdownNative(CallbackInfo callback) {
		// Do not destroy the logical device if Hydra still owns in-use children.
		GuiController.INSTANCE.shutdown();
	}
}
