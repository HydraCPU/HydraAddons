#pragma once

#include "vulkan_loader.h"
#include <array>
#include <cstddef>
#include <unordered_map>

struct ImGuiContext;

namespace hydra {

struct CachedFrame {
	static constexpr std::size_t NO_SLOT = static_cast<std::size_t>(-1);
	VkImageView view = VK_NULL_HANDLE;
	VkFramebuffer framebuffer = VK_NULL_HANDLE;
	VkSemaphore ready = VK_NULL_HANDLE;
	int width = 0;
	int height = 0;
	std::size_t lastSlot = NO_SLOT;
};

class VulkanBackend {
public:
	VulkanBackend() = default;
	~VulkanBackend();
	VulkanBackend(const VulkanBackend&) = delete;
	VulkanBackend& operator=(const VulkanBackend&) = delete;
	void reset();
	void configure(long long instance, long long physicalDevice, long long device, int queueFamily, long long queue);
	bool initialize(VkFormat format);
	void shutdown();
	void invalidate();
	bool matches(VkFormat format) const { return format == swapchainFormat; }
	bool begin();
	bool present(long long image, int width, int height, long long& wait);

private:
	static constexpr uint32_t FRAME_SLOTS = 3;
	static constexpr uint64_t FENCE_WAIT_NS = 100'000'000ULL;

	struct Submission {
		VkCommandBuffer commands = VK_NULL_HANDLE;
		VkFence fence = VK_NULL_HANDLE;
		bool pending = false;
	};

	VulkanLoader vk;
	VkInstance instance = VK_NULL_HANDLE;
	VkPhysicalDevice physicalDevice = VK_NULL_HANDLE;
	VkDevice device = VK_NULL_HANDLE;
	uint32_t queueFamily = 0;
	VkQueue queue = VK_NULL_HANDLE;
	VkFormat swapchainFormat = VK_FORMAT_UNDEFINED;
	VkRenderPass renderPass = VK_NULL_HANDLE;
	VkCommandPool commandPool = VK_NULL_HANDLE;
	std::array<Submission, FRAME_SLOTS> submissions{};
	std::size_t nextSubmission = 0;
	std::unordered_map<unsigned long long, CachedFrame> frames;
	ImGuiContext* context = nullptr;
	bool deviceLost = false;

	bool createRenderPass(VkFormat format);
	bool createCommands();
	bool initImGui();
	void destroyFrames();
	void destroyFrame(CachedFrame& frame);
	CachedFrame* getFrame(unsigned long long image, int width, int height);
	VkResult poll(Submission& slot, uint64_t timeoutNs = 0);
	VkResult waitForSlot(Submission& slot);
	bool record(VkCommandBuffer commandBuffer, VkFramebuffer framebuffer, int width, int height);
};

}
