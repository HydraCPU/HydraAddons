#pragma once

#include <vulkan/vulkan.h>
#include <unordered_map>

namespace hydra {

struct CachedFrame {
	VkImageView view = VK_NULL_HANDLE;
	VkFramebuffer framebuffer = VK_NULL_HANDLE;
	VkSemaphore ready = VK_NULL_HANDLE;
	int width = 0;
	int height = 0;
};

class VulkanBackend {
public:
	void configure(long long instance, long long physicalDevice, long long device, int queueFamily, long long queue);
	bool initialize(VkFormat format);
	void shutdown();
	void invalidate();
	bool matches(VkFormat format) const { return format == swapchainFormat; }
	bool begin();
	bool present(long long image, int width, int height, long long& wait);

private:
	VkInstance instance = VK_NULL_HANDLE;
	VkPhysicalDevice physicalDevice = VK_NULL_HANDLE;
	VkDevice device = VK_NULL_HANDLE;
	uint32_t queueFamily = 0;
	VkQueue queue = VK_NULL_HANDLE;
	VkFormat swapchainFormat = VK_FORMAT_UNDEFINED;
	VkRenderPass renderPass = VK_NULL_HANDLE;
	VkCommandPool commandPool = VK_NULL_HANDLE;
	VkCommandBuffer commandBuffer = VK_NULL_HANDLE;
	std::unordered_map<unsigned long long, CachedFrame> frames;
	VkFence submitted = VK_NULL_HANDLE;
	bool inFlight = false;
	bool initialized = false;

	bool createRenderPass(VkFormat format);
	bool createCommands();
	bool initImGui();
	void destroyFrames();
	void destroyFrame(CachedFrame& frame);
	CachedFrame* getFrame(unsigned long long image, int width, int height);
	bool record(VkImage image, VkFramebuffer framebuffer, int width, int height);
};

}
