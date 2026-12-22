#include "vulkan_backend.h"
#include "imgui.h"
#include "imgui_impl_vulkan.h"
#include <cstdint>
#include <cstdio>
#include <stdexcept>

namespace hydra {

namespace {
bool gImGuiVkError = false;

void checkVkResult(VkResult err) {
	if (err == VK_SUCCESS) return;
	if (err < 0) gImGuiVkError = true;
	std::fprintf(stderr, "[hydra] ImGui Vulkan error: %d\n", static_cast<int>(err));
}
}

VulkanBackend::~VulkanBackend() {
	try {
		shutdown();
	} catch (const std::exception& error) {
		// At native library teardown there is no owner to roll back to.
		// Never destroy potentially in-use Vulkan children during this fallback.
		std::fprintf(stderr, "[hydra] Abandoning Vulkan backend at process teardown: %s\n", error.what());
	}
}

void VulkanBackend::reset() {
	shutdown();
	instance = VK_NULL_HANDLE;
	physicalDevice = VK_NULL_HANDLE;
	device = VK_NULL_HANDLE;
	queueFamily = 0;
	queue = VK_NULL_HANDLE;
	deviceLost = false;
}

void VulkanBackend::configure(long long vkInstance, long long gpu, long long vkDevice, int family, long long vkQueue) {
	if (family < 0) {
		reset();
		return;
	}
	instance = reinterpret_cast<VkInstance>(static_cast<uintptr_t>(vkInstance));
	physicalDevice = reinterpret_cast<VkPhysicalDevice>(static_cast<uintptr_t>(gpu));
	device = reinterpret_cast<VkDevice>(static_cast<uintptr_t>(vkDevice));
	queueFamily = static_cast<uint32_t>(family);
	queue = reinterpret_cast<VkQueue>(static_cast<uintptr_t>(vkQueue));
}

bool VulkanBackend::initialize(VkFormat format) {
	if (deviceLost) return false;
	if (context) return true;
	if (!device || !physicalDevice || !instance || !queue || !ImGui::GetCurrentContext()) return false;
	swapchainFormat = format;
	if (vk.load(instance, device) && createRenderPass(format) && createCommands() && initImGui()) {
		context = ImGui::GetCurrentContext();
		return true;
	}
	shutdown();
	return false;
}

void VulkanBackend::shutdown() {
	if (context) {
		invalidate();
		if (ImGui::GetCurrentContext() == context && ImGui::GetIO().BackendRendererUserData) {
			ImGui_ImplVulkan_Shutdown();
		}
		context = nullptr;
	}
	if (device) {
		for (auto& slot : submissions) {
			if (slot.fence) vk.vkDestroyFence(device, slot.fence, nullptr);
		}
		if (renderPass) vk.vkDestroyRenderPass(device, renderPass, nullptr);
		if (commandPool) vk.vkDestroyCommandPool(device, commandPool, nullptr);
	}
	submissions = {};
	nextSubmission = 0;
	renderPass = VK_NULL_HANDLE;
	commandPool = VK_NULL_HANDLE;
	swapchainFormat = VK_FORMAT_UNDEFINED;
	frames.clear();
}

void VulkanBackend::invalidate() {
	if (!device || !context) return;
	if (!deviceLost) {
		auto result = vk.vkDeviceWaitIdle(device);
		if (result == VK_ERROR_OUT_OF_HOST_MEMORY || result == VK_ERROR_OUT_OF_DEVICE_MEMORY) {
			std::fprintf(stderr, "[hydra] Vulkan device wait failed (%d); retrying once\n", static_cast<int>(result));
			result = vk.vkDeviceWaitIdle(device);
		}
		if (result == VK_ERROR_DEVICE_LOST) {
			// Vulkan treats device loss like success for pending and in-use resources only.
			deviceLost = true;
		} else if (result != VK_SUCCESS) {
			// Do not release our children or let the caller destroy their swapchain/device.
			std::fprintf(stderr, "[hydra] Vulkan teardown blocked: vkDeviceWaitIdle failed (%d)\n", static_cast<int>(result));
			throw std::runtime_error("Vulkan teardown blocked: device idle wait failed");
		}
	}
	for (auto& slot : submissions) slot.pending = false;
	destroyFrames();
}

void VulkanBackend::destroyFrame(CachedFrame& frame) {
	if (frame.ready) vk.vkDestroySemaphore(device, frame.ready, nullptr);
	if (frame.framebuffer) vk.vkDestroyFramebuffer(device, frame.framebuffer, nullptr);
	if (frame.view) vk.vkDestroyImageView(device, frame.view, nullptr);
}

void VulkanBackend::destroyFrames() {
	for (auto& entry : frames) destroyFrame(entry.second);
	frames.clear();
}

bool VulkanBackend::createRenderPass(VkFormat format) {
	VkAttachmentDescription attachment{};
	attachment.format = format;
	attachment.samples = VK_SAMPLE_COUNT_1_BIT;
	attachment.loadOp = VK_ATTACHMENT_LOAD_OP_LOAD;
	attachment.storeOp = VK_ATTACHMENT_STORE_OP_STORE;
	attachment.stencilLoadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
	attachment.stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
	attachment.initialLayout = VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;
	attachment.finalLayout = VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;

	VkAttachmentReference reference{};
	reference.attachment = 0;
	reference.layout = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;

	VkSubpassDescription subpass{};
	subpass.pipelineBindPoint = VK_PIPELINE_BIND_POINT_GRAPHICS;
	subpass.colorAttachmentCount = 1;
	subpass.pColorAttachments = &reference;

	VkSubpassDependency dependencies[2]{};
	dependencies[0].srcSubpass = VK_SUBPASS_EXTERNAL;
	dependencies[0].dstSubpass = 0;
	dependencies[0].srcStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
	dependencies[0].dstStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
	dependencies[0].dstAccessMask = VK_ACCESS_COLOR_ATTACHMENT_READ_BIT | VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;

	dependencies[1].srcSubpass = 0;
	dependencies[1].dstSubpass = VK_SUBPASS_EXTERNAL;
	dependencies[1].srcStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
	dependencies[1].dstStageMask = VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT;
	dependencies[1].srcAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;

	VkRenderPassCreateInfo info{};
	info.sType = VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO;
	info.attachmentCount = 1;
	info.pAttachments = &attachment;
	info.subpassCount = 1;
	info.pSubpasses = &subpass;
	info.dependencyCount = 2;
	info.pDependencies = dependencies;

	const VkResult result = vk.vkCreateRenderPass(device, &info, nullptr, &renderPass);
	if (result != VK_SUCCESS) {
		std::fprintf(stderr, "[hydra] vkCreateRenderPass failed: %d\n", static_cast<int>(result));
		renderPass = VK_NULL_HANDLE;
		return false;
	}
	return true;
}

bool VulkanBackend::createCommands() {
	VkCommandPoolCreateInfo poolInfo{};
	poolInfo.sType = VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO;
	poolInfo.flags = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;
	poolInfo.queueFamilyIndex = queueFamily;
	VkCommandPool pool{};
	if (vk.vkCreateCommandPool(device, &poolInfo, nullptr, &pool) != VK_SUCCESS) {
		std::fprintf(stderr, "[hydra] vkCreateCommandPool failed\n");
		return false;
	}
	commandPool = pool;
	VkCommandBufferAllocateInfo allocInfo{};
	allocInfo.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO;
	allocInfo.commandPool = commandPool;
	allocInfo.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
	allocInfo.commandBufferCount = FRAME_SLOTS;
	std::array<VkCommandBuffer, FRAME_SLOTS> buffers{};
	if (vk.vkAllocateCommandBuffers(device, &allocInfo, buffers.data()) != VK_SUCCESS) {
		std::fprintf(stderr, "[hydra] vkAllocateCommandBuffers failed\n");
		return false;
	}
	VkFenceCreateInfo info{};
	info.sType = VK_STRUCTURE_TYPE_FENCE_CREATE_INFO;
	for (std::size_t i = 0; i < buffers.size(); ++i) {
		submissions[i].commands = buffers[i];
		VkFence fence{};
		if (vk.vkCreateFence(device, &info, nullptr, &fence) != VK_SUCCESS) {
			std::fprintf(stderr, "[hydra] vkCreateFence failed\n");
			return false;
		}
		submissions[i].fence = fence;
	}
	return true;
}

bool VulkanBackend::initImGui() {
	ImGui_ImplVulkan_InitInfo initInfo{};
	initInfo.ApiVersion = VK_API_VERSION_1_3;
	initInfo.Instance = instance;
	initInfo.PhysicalDevice = physicalDevice;
	initInfo.Device = device;
	initInfo.QueueFamily = queueFamily;
	initInfo.Queue = queue;
	initInfo.DescriptorPoolSize = 32;
	initInfo.MinImageCount = 2;
	initInfo.ImageCount = FRAME_SLOTS;
	initInfo.CheckVkResultFn = checkVkResult;
	initInfo.PipelineInfoMain.RenderPass = renderPass;
	initInfo.PipelineInfoMain.Subpass = 0;
	initInfo.PipelineInfoMain.MSAASamples = VK_SAMPLE_COUNT_1_BIT;
	if (!ImGui_ImplVulkan_LoadFunctions(initInfo.ApiVersion,
		[](const char* name, void* context) -> PFN_vkVoidFunction {
			return static_cast<const VulkanLoader*>(context)->resolve(name);
		}, &vk)) {
		std::fprintf(stderr, "[hydra] Could not load ImGui Vulkan dispatch\n");
		return false;
	}
	gImGuiVkError = false;
	if (!ImGui_ImplVulkan_Init(&initInfo)) return false;
	if (gImGuiVkError) {
		ImGui_ImplVulkan_Shutdown();
		return false;
	}
	return true;
}

CachedFrame* VulkanBackend::getFrame(unsigned long long image, int width, int height) {
	auto it = frames.find(image);
	if (it != frames.end()) {
		if (it->second.width == width && it->second.height == height) {
			return &it->second;
		}
		const auto result = vk.vkDeviceWaitIdle(device);
		if (result != VK_SUCCESS) return nullptr;
		for (auto& slot : submissions) slot.pending = false;
		destroyFrames();
	}
	CachedFrame frame{};
	VkImageViewCreateInfo viewInfo{};
	viewInfo.sType = VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO;
	viewInfo.image = reinterpret_cast<VkImage>(static_cast<uintptr_t>(image));
	viewInfo.viewType = VK_IMAGE_VIEW_TYPE_2D;
	viewInfo.format = swapchainFormat;
	viewInfo.components.r = VK_COMPONENT_SWIZZLE_IDENTITY;
	viewInfo.components.g = VK_COMPONENT_SWIZZLE_IDENTITY;
	viewInfo.components.b = VK_COMPONENT_SWIZZLE_IDENTITY;
	viewInfo.components.a = VK_COMPONENT_SWIZZLE_IDENTITY;
	viewInfo.subresourceRange.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT;
	viewInfo.subresourceRange.baseMipLevel = 0;
	viewInfo.subresourceRange.levelCount = 1;
	viewInfo.subresourceRange.baseArrayLayer = 0;
	viewInfo.subresourceRange.layerCount = 1;
	VkResult result = vk.vkCreateImageView(device, &viewInfo, nullptr, &frame.view);
	if (result != VK_SUCCESS) {
		std::fprintf(stderr, "[hydra] vkCreateImageView failed: %d\n", static_cast<int>(result));
		return nullptr;
	}
	VkFramebufferCreateInfo fbInfo{};
	fbInfo.sType = VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO;
	fbInfo.renderPass = renderPass;
	fbInfo.attachmentCount = 1;
	fbInfo.pAttachments = &frame.view;
	fbInfo.width = static_cast<uint32_t>(width);
	fbInfo.height = static_cast<uint32_t>(height);
	fbInfo.layers = 1;
	result = vk.vkCreateFramebuffer(device, &fbInfo, nullptr, &frame.framebuffer);
	if (result != VK_SUCCESS) {
		std::fprintf(stderr, "[hydra] vkCreateFramebuffer failed: %d\n", static_cast<int>(result));
		vk.vkDestroyImageView(device, frame.view, nullptr);
		return nullptr;
	}
	VkSemaphoreCreateInfo info{};
	info.sType = VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO;
	VkSemaphore ready{};
	if (vk.vkCreateSemaphore(device, &info, nullptr, &ready) != VK_SUCCESS) {
		destroyFrame(frame);
		return nullptr;
	}
	frame.ready = ready;
	frame.width = width;
	frame.height = height;
	try {
		return &frames.emplace(image, frame).first->second;
	} catch (...) {
		destroyFrame(frame);
		throw;
	}
}

bool VulkanBackend::begin() {
	if (deviceLost || !context || ImGui::GetCurrentContext() != context) return false;
	gImGuiVkError = false;
	ImGui_ImplVulkan_NewFrame();
	return !gImGuiVkError;
}

VkResult VulkanBackend::poll(Submission& slot, uint64_t timeoutNs) {
	if (!slot.pending) return VK_SUCCESS;
	const VkResult result = vk.vkWaitForFences(device, 1, &slot.fence, VK_TRUE, timeoutNs);
	if (result == VK_SUCCESS) slot.pending = false;
	else if (result == VK_ERROR_DEVICE_LOST) deviceLost = true;
	return result;
}

VkResult VulkanBackend::waitForSlot(Submission& slot) {
	const VkResult quick = poll(slot, 0);
	return quick == VK_TIMEOUT ? poll(slot, FENCE_WAIT_NS) : quick;
}

bool VulkanBackend::record(VkCommandBuffer commandBuffer, VkFramebuffer framebuffer, int width, int height) {
	if (vk.vkResetCommandBuffer(commandBuffer, 0) != VK_SUCCESS) return false;
	VkCommandBufferBeginInfo beginInfo{};
	beginInfo.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO;
	beginInfo.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
	if (vk.vkBeginCommandBuffer(commandBuffer, &beginInfo) != VK_SUCCESS) return false;

	VkRenderPassBeginInfo passInfo{};
	passInfo.sType = VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO;
	passInfo.renderPass = renderPass;
	passInfo.framebuffer = framebuffer;
	passInfo.renderArea.offset = {0, 0};
	passInfo.renderArea.extent = {static_cast<uint32_t>(width), static_cast<uint32_t>(height)};
	passInfo.clearValueCount = 0;
	passInfo.pClearValues = nullptr;
	vk.vkCmdBeginRenderPass(commandBuffer, &passInfo, VK_SUBPASS_CONTENTS_INLINE);
	gImGuiVkError = false;
	ImGui_ImplVulkan_RenderDrawData(ImGui::GetDrawData(), commandBuffer);
	vk.vkCmdEndRenderPass(commandBuffer);

	return vk.vkEndCommandBuffer(commandBuffer) == VK_SUCCESS && !gImGuiVkError;
}

bool VulkanBackend::present(long long image, int width, int height, long long& wait) {
	if (width <= 0 || height <= 0) return true;
	if (deviceLost || !context || ImGui::GetCurrentContext() != context) return false;
	const auto* drawData = ImGui::GetDrawData();
	if (!drawData || drawData->TotalVtxCount == 0) return true;
	if (!image || !wait) return false;

	if (static_cast<int>(drawData->DisplaySize.x * drawData->FramebufferScale.x) <= 0 ||
		static_cast<int>(drawData->DisplaySize.y * drawData->FramebufferScale.y) <= 0) return true;
	CachedFrame* frame = getFrame(static_cast<unsigned long long>(image), width, height);
	if (!frame) return false;
	VkResult result = VK_SUCCESS;
	if (frame->lastSlot < submissions.size()) {
		result = waitForSlot(submissions[frame->lastSlot]);
		if (result != VK_SUCCESS) return result == VK_TIMEOUT;
	}
	std::size_t slotIndex = nextSubmission;
	bool foundFree = false;
	for (std::size_t i = 0; i < submissions.size(); ++i) {
		const std::size_t candidate = (nextSubmission + i) % submissions.size();
		result = poll(submissions[candidate], 0);
		if (result == VK_SUCCESS) {
			slotIndex = candidate;
			foundFree = true;
			break;
		}
		if (result != VK_TIMEOUT) return false;
	}
	auto& slot = submissions[slotIndex];
	if (!foundFree) {
		result = poll(slot, FENCE_WAIT_NS);
		if (result != VK_SUCCESS) return result == VK_TIMEOUT;
	}

	if (auto* textures = drawData->Textures) {
		for (const auto* texture : *textures) {
			if (texture->Status == ImTextureStatus_WantDestroy && texture->UnusedFrames >= static_cast<int>(FRAME_SLOTS)) {
				for (auto& queued : submissions) {
					result = waitForSlot(queued);
					if (result != VK_SUCCESS) return result == VK_TIMEOUT;
				}
				break;
			}
		}
	}

	if (!record(slot.commands, frame->framebuffer, width, height)) return false;
	if (vk.vkResetFences(device, 1, &slot.fence) != VK_SUCCESS) return false;
	const VkSemaphore gameReady = reinterpret_cast<VkSemaphore>(static_cast<uintptr_t>(wait));
	const VkPipelineStageFlags stage = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
	VkSubmitInfo submitInfo{};
	submitInfo.sType = VK_STRUCTURE_TYPE_SUBMIT_INFO;
	submitInfo.commandBufferCount = 1;
	submitInfo.pCommandBuffers = &slot.commands;
	submitInfo.waitSemaphoreCount = 1;
	submitInfo.pWaitSemaphores = &gameReady;
	submitInfo.pWaitDstStageMask = &stage;
	submitInfo.signalSemaphoreCount = 1;
	submitInfo.pSignalSemaphores = &frame->ready;
	if (vk.vkQueueSubmit(queue, 1, &submitInfo, slot.fence) != VK_SUCCESS) return false;
	slot.pending = true;
	frame->lastSlot = slotIndex;
	nextSubmission = (slotIndex + 1) % submissions.size();

	wait = static_cast<long long>(reinterpret_cast<uintptr_t>(frame->ready));
	return true;
}

}
