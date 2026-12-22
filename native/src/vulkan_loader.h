#pragma once

#include <vulkan/vulkan.h>

#define HYDRA_VULKAN_COMMANDS(X) \
	X(vkAllocateCommandBuffers) \
	X(vkBeginCommandBuffer) \
	X(vkCmdBeginRenderPass) \
	X(vkCmdEndRenderPass) \
	X(vkCreateCommandPool) \
	X(vkCreateFence) \
	X(vkCreateFramebuffer) \
	X(vkCreateImageView) \
	X(vkCreateRenderPass) \
	X(vkCreateSemaphore) \
	X(vkDestroyCommandPool) \
	X(vkDestroyFence) \
	X(vkDestroyFramebuffer) \
	X(vkDestroyImageView) \
	X(vkDestroyRenderPass) \
	X(vkDestroySemaphore) \
	X(vkDeviceWaitIdle) \
	X(vkEndCommandBuffer) \
	X(vkQueueSubmit) \
	X(vkResetCommandBuffer) \
	X(vkResetFences) \
	X(vkWaitForFences)

namespace hydra {

class VulkanLoader {
public:
	VulkanLoader() = default;
	~VulkanLoader();
	VulkanLoader(const VulkanLoader&) = delete;
	VulkanLoader& operator=(const VulkanLoader&) = delete;

	bool load(VkInstance instance, VkDevice device);
	PFN_vkVoidFunction resolve(const char* name) const;

#define HYDRA_DECLARE(name) PFN_##name name = nullptr;
	HYDRA_VULKAN_COMMANDS(HYDRA_DECLARE)
#undef HYDRA_DECLARE

private:
	void* library = nullptr;
	VkInstance instance = VK_NULL_HANDLE;
	VkDevice device = VK_NULL_HANDLE;
	PFN_vkGetInstanceProcAddr getInstanceProcAddr = nullptr;
	PFN_vkGetDeviceProcAddr getDeviceProcAddr = nullptr;
};

}
