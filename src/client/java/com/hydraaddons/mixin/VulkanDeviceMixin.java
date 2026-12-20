package com.hydraaddons.mixin;

import com.hydraaddons.gui.GuiController;
import com.hydraaddons.gui.UiErrors;
import com.hydraaddons.nativebridge.NativeUi;
import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.vulkan.VulkanDevice;
import com.mojang.blaze3d.vulkan.VulkanInstance;
import com.mojang.blaze3d.vulkan.VulkanPhysicalDevice;
import com.mojang.blaze3d.vulkan.VulkanQueue;
import com.mojang.blaze3d.vulkan.checkpoints.CheckpointExtension;
import java.util.Set;
import org.lwjgl.vulkan.VkDevice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VulkanDevice.class)
public class VulkanDeviceMixin {
	@Inject(method = "<init>", at = @At("TAIL"))
	private void hydraaddons_initializeNative(
		ShaderSource source,
		VulkanInstance instance,
		VulkanPhysicalDevice physicalDevice,
		Set<String> extensions,
		VkDevice vkDevice,
		long vma,
		CheckpointExtension checkpointExtension,
		CallbackInfo callback
	) {
		try {
			VulkanDevice self = (VulkanDevice) (Object) this;
			VulkanQueue queue = self.graphicsQueue();
			NativeUi.INSTANCE.initialize(
				instance.vkInstance().address(),
				physicalDevice.vkPhysicalDevice().address(),
				vkDevice.address(),
				queue.queueFamilyIndex(),
				queue.vkQueue().address()
			);
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("initializeNative", error);
		}
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void hydraaddons_shutdownNative(CallbackInfo callback) {
		try {
			GuiController.INSTANCE.shutdown();
		} catch (RuntimeException | LinkageError error) {
			UiErrors.report("shutdownNative", error);
		}
	}
}
