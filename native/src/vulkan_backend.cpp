#include "vulkan_backend.h"
#include "imgui.h"
#include "imgui_impl_vulkan.h"
#include <cstdio>

namespace hydra {

void VulkanBackend::configure(long long vkInstance, long long gpu, long long vkDevice, int family, long long vkQueue) {
	instance = reinterpret_cast<VkInstance>(vkInstance);
	physicalDevice = reinterpret_cast<VkPhysicalDevice>(gpu);
	device = reinterpret_cast<VkDevice>(vkDevice);
	queueFamily = static_cast<uint32_t>(family);
	queue = reinterpret_cast<VkQueue>(vkQueue);
}

bool VulkanBackend::initialize(VkFormat format) {
	swapchainFormat = format;
	if (createRenderPass(format) && createCommands() && initImGui()) {
		initialized = true;
		return true;
	}
	shutdown();
	return false;
}

void VulkanBackend::shutdown() {
	if (initialized) {
		invalidate();
		ImGui_ImplVulkan_Shutdown();
		initialized = false;
	}
	if (submitted) vkDestroyFence(device, submitted, nullptr);
	submitted = VK_NULL_HANDLE;
	if (renderPass) {
		vkDestroyRenderPass(device, renderPass, nullptr);
		renderPass = VK_NULL_HANDLE;
	}
	if (commandPool) {
		vkDestroyCommandPool(device, commandPool, nullptr);
		commandPool = VK_NULL_HANDLE;
	}
	commandBuffer = VK_NULL_HANDLE;
	swapchainFormat = VK_FORMAT_UNDEFINED;
}

void VulkanBackend::invalidate() {
	if (!initialized) return;
	vkDeviceWaitIdle(device);
	inFlight = false;
	destroyFrames();
}

void VulkanBackend::destroyFrame(CachedFrame& frame) {
	if (frame.ready) vkDestroySemaphore(device, frame.ready, nullptr);
	if (frame.framebuffer) vkDestroyFramebuffer(device, frame.framebuffer, nullptr);
	if (frame.view) vkDestroyImageView(device, frame.view, nullptr);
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
	attachment.initialLayout = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;
	attachment.finalLayout = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;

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
	dependencies[0].dependencyFlags = VK_DEPENDENCY_BY_REGION_BIT;

	dependencies[1].srcSubpass = 0;
	dependencies[1].dstSubpass = VK_SUBPASS_EXTERNAL;
	dependencies[1].srcStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
	dependencies[1].dstStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
	dependencies[1].srcAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
	dependencies[1].dependencyFlags = VK_DEPENDENCY_BY_REGION_BIT;

	VkRenderPassCreateInfo info{};
	info.sType = VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO;
	info.attachmentCount = 1;
	info.pAttachments = &attachment;
	info.subpassCount = 1;
	info.pSubpasses = &subpass;
	info.dependencyCount = 2;
	info.pDependencies = dependencies;

	const VkResult result = vkCreateRenderPass(device, &info, nullptr, &renderPass);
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
	if (vkCreateCommandPool(device, &poolInfo, nullptr, &pool) != VK_SUCCESS) {
		std::fprintf(stderr, "[hydra] vkCreateCommandPool failed\n");
		return false;
	}
	commandPool = pool;
	VkCommandBufferAllocateInfo allocInfo{};
	allocInfo.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO;
	allocInfo.commandPool = commandPool;
	allocInfo.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
	allocInfo.commandBufferCount = 1;
	if (vkAllocateCommandBuffers(device, &allocInfo, &commandBuffer) != VK_SUCCESS) {
		std::fprintf(stderr, "[hydra] vkAllocateCommandBuffers failed\n");
		return false;
	}
	VkFenceCreateInfo info{};
	info.sType = VK_STRUCTURE_TYPE_FENCE_CREATE_INFO;
	VkFence fence{};
	if (vkCreateFence(device, &info, nullptr, &fence) != VK_SUCCESS) return false;
	submitted = fence;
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
	initInfo.ImageCount = 3;
	initInfo.PipelineInfoMain.RenderPass = renderPass;
	initInfo.PipelineInfoMain.Subpass = 0;
	initInfo.PipelineInfoMain.MSAASamples = VK_SAMPLE_COUNT_1_BIT;
	return ImGui_ImplVulkan_Init(&initInfo);
}

CachedFrame* VulkanBackend::getFrame(unsigned long long image, int width, int height) {
	auto it = frames.find(image);
	if (it != frames.end()) {
		if (it->second.width == width && it->second.height == height) {
			return &it->second;
		}
		destroyFrame(it->second);
		frames.erase(it);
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
	VkResult result = vkCreateImageView(device, &viewInfo, nullptr, &frame.view);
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
	result = vkCreateFramebuffer(device, &fbInfo, nullptr, &frame.framebuffer);
	if (result != VK_SUCCESS) {
		std::fprintf(stderr, "[hydra] vkCreateFramebuffer failed: %d\n", static_cast<int>(result));
		vkDestroyImageView(device, frame.view, nullptr);
		return nullptr;
	}
	VkSemaphoreCreateInfo info{};
	info.sType = VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO;
	VkSemaphore ready{};
	if (vkCreateSemaphore(device, &info, nullptr, &ready) != VK_SUCCESS) {
		destroyFrame(frame);
		return nullptr;
	}
	frame.ready = ready;
	frame.width = width;
	frame.height = height;
	return &frames.emplace(image, frame).first->second;
}

static void imageBarrier(VkCommandBuffer cmd, VkImage image, VkImageLayout oldLayout, VkImageLayout newLayout) {
	VkImageMemoryBarrier barrier{};
	barrier.sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER;
	const bool entering = newLayout == VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;
	barrier.srcAccessMask = entering ? VK_ACCESS_TRANSFER_WRITE_BIT : VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
	barrier.dstAccessMask = entering ? VK_ACCESS_COLOR_ATTACHMENT_READ_BIT | VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT : 0;
	barrier.oldLayout = oldLayout;
	barrier.newLayout = newLayout;
	barrier.srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
	barrier.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
	barrier.image = image;
	barrier.subresourceRange.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT;
	barrier.subresourceRange.baseMipLevel = 0;
	barrier.subresourceRange.levelCount = 1;
	barrier.subresourceRange.baseArrayLayer = 0;
	barrier.subresourceRange.layerCount = 1;
	vkCmdPipelineBarrier(
		cmd,
		entering ? VK_PIPELINE_STAGE_TRANSFER_BIT : VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT,
		entering ? VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT : VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT,
		0,
		0, nullptr,
		0, nullptr,
		1, &barrier
	);
}

bool VulkanBackend::begin() {
	if (inFlight) {
		if (vkWaitForFences(device, 1, &submitted, VK_TRUE, UINT64_MAX) != VK_SUCCESS) return false;
		inFlight = false;
	}
	ImGui_ImplVulkan_NewFrame();
	return true;
}

bool VulkanBackend::record(VkImage image, VkFramebuffer framebuffer, int width, int height) {
	VkCommandBufferBeginInfo beginInfo{};
	beginInfo.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO;
	beginInfo.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
	if (vkBeginCommandBuffer(commandBuffer, &beginInfo) != VK_SUCCESS) return false;

	imageBarrier(commandBuffer, image, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);

	VkRenderPassBeginInfo passInfo{};
	passInfo.sType = VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO;
	passInfo.renderPass = renderPass;
	passInfo.framebuffer = framebuffer;
	passInfo.renderArea.offset = {0, 0};
	passInfo.renderArea.extent = {static_cast<uint32_t>(width), static_cast<uint32_t>(height)};
	passInfo.clearValueCount = 0;
	passInfo.pClearValues = nullptr;
	vkCmdBeginRenderPass(commandBuffer, &passInfo, VK_SUBPASS_CONTENTS_INLINE);
	ImGui_ImplVulkan_RenderDrawData(ImGui::GetDrawData(), commandBuffer);
	vkCmdEndRenderPass(commandBuffer);

	imageBarrier(commandBuffer, image, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR);

	return vkEndCommandBuffer(commandBuffer) == VK_SUCCESS;
}

bool VulkanBackend::present(long long image, int width, int height, long long& wait) {
	const CachedFrame* frame = getFrame(image, width, height);
	if (!frame || !record(reinterpret_cast<VkImage>(image), frame->framebuffer, width, height)) return false;
	if (vkResetFences(device, 1, &submitted) != VK_SUCCESS) return false;
	const VkSemaphore gameReady = reinterpret_cast<VkSemaphore>(wait);
	const VkPipelineStageFlags stage = VK_PIPELINE_STAGE_ALL_COMMANDS_BIT;
	VkSubmitInfo submitInfo{};
	submitInfo.sType = VK_STRUCTURE_TYPE_SUBMIT_INFO;
	submitInfo.commandBufferCount = 1;
	submitInfo.pCommandBuffers = &commandBuffer;
	submitInfo.waitSemaphoreCount = 1;
	submitInfo.pWaitSemaphores = &gameReady;
	submitInfo.pWaitDstStageMask = &stage;
	submitInfo.signalSemaphoreCount = 1;
	submitInfo.pSignalSemaphores = &frame->ready;
	if (vkQueueSubmit(queue, 1, &submitInfo, submitted) != VK_SUCCESS) return false;
	inFlight = true;
	wait = reinterpret_cast<long long>(frame->ready);
	return true;
}

}
