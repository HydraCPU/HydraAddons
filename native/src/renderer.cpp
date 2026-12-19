#include "bridge.h"
#include "ui.h"
#include "glfw_keys.h"

#include <vulkan/vulkan.h>
#include "imgui.h"
#include "imgui_impl_vulkan.h"
#include "imgui_impl_opengl3.h"

#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#include <GL/gl.h>
#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace hydra {

namespace {

struct CachedFrame {
	VkImageView view = VK_NULL_HANDLE;
	VkFramebuffer framebuffer = VK_NULL_HANDLE;
	int width = 0;
	int height = 0;
};

enum class InputKind {
	MouseButton,
	Scroll,
	Key,
	Char,
};

struct RawInput {
	InputKind kind;
	int a = 0;
	int b = 0;
	float f = 0.0f;
};

struct RendererState {
	std::mutex mutex;
	bool apiReady = false;
	VkInstance instance = VK_NULL_HANDLE;
	VkPhysicalDevice physicalDevice = VK_NULL_HANDLE;
	VkDevice device = VK_NULL_HANDLE;
	uint32_t queueFamily = 0;
	VkQueue queue = VK_NULL_HANDLE;
	std::string fontDir;

	bool imguiReady = false;
	bool glMode = false;
	VkFormat swapchainFormat = VK_FORMAT_UNDEFINED;
	VkRenderPass renderPass = VK_NULL_HANDLE;
	VkCommandPool commandPool = VK_NULL_HANDLE;
	VkCommandBuffer commandBuffer = VK_NULL_HANDLE;
	std::unordered_map<unsigned long long, CachedFrame> frames;
	ImFont* fontRegular = nullptr;
	ImFont* fontSemi = nullptr;
	float uiScale = 1.0f;

	std::vector<RawInput> pendingInputs;
	AppUi app;
	float openAlpha = 0.0f;
	bool hasTime = false;
	std::chrono::steady_clock::time_point lastTime;
	bool failed = false;
};

RendererState g;

typedef void (WINAPI *PFN_glBindFramebuffer)(GLenum, GLuint);
PFN_glBindFramebuffer pGlBindFramebuffer = nullptr;
typedef void (WINAPI *PFN_glViewport)(GLint, GLint, GLsizei, GLsizei);
PFN_glViewport pGlViewport = nullptr;

void logMessage(const char* format, ...) {
	char buffer[1024];
	va_list args;
	va_start(args, format);
	vsnprintf(buffer, sizeof(buffer), format, args);
	va_end(args);
	char temp[MAX_PATH];
	GetTempPathA(MAX_PATH, temp);
	std::string path = std::string(temp) + "hydraaddons-native.log";
	FILE* file = fopen(path.c_str(), "a");
	if (file) {
		fputs(buffer, file);
		fputc('\n', file);
		fclose(file);
	}
}

ImGuiKey mapKey(int key) {
	if (key >= keys::A && key <= keys::Z) {
		return static_cast<ImGuiKey>(ImGuiKey_A + (key - keys::A));
	}
	if (key >= keys::D0 && key <= keys::D9) {
		return static_cast<ImGuiKey>(ImGuiKey_0 + (key - keys::D0));
	}
	if (key >= keys::F1 && key <= keys::F25) {
		return static_cast<ImGuiKey>(ImGuiKey_F1 + (key - keys::F1));
	}
	if (key >= keys::KP_0 && key <= keys::KP_9) {
		return static_cast<ImGuiKey>(ImGuiKey_Keypad0 + (key - keys::KP_0));
	}
	switch (key) {
		case keys::SPACE: return ImGuiKey_Space;
		case keys::APOSTROPHE: return ImGuiKey_Apostrophe;
		case keys::COMMA: return ImGuiKey_Comma;
		case keys::MINUS: return ImGuiKey_Minus;
		case keys::PERIOD: return ImGuiKey_Period;
		case keys::SLASH: return ImGuiKey_Slash;
		case keys::SEMICOLON: return ImGuiKey_Semicolon;
		case keys::EQUAL: return ImGuiKey_Equal;
		case keys::LEFT_BRACKET: return ImGuiKey_LeftBracket;
		case keys::BACKSLASH: return ImGuiKey_Backslash;
		case keys::RIGHT_BRACKET: return ImGuiKey_RightBracket;
		case keys::GRAVE_ACCENT: return ImGuiKey_GraveAccent;
		case keys::ESCAPE: return ImGuiKey_Escape;
		case keys::ENTER: return ImGuiKey_Enter;
		case keys::TAB: return ImGuiKey_Tab;
		case keys::BACKSPACE: return ImGuiKey_Backspace;
		case keys::INSERT: return ImGuiKey_Insert;
		case keys::DELETE_KEY: return ImGuiKey_Delete;
		case keys::RIGHT: return ImGuiKey_RightArrow;
		case keys::LEFT: return ImGuiKey_LeftArrow;
		case keys::DOWN: return ImGuiKey_DownArrow;
		case keys::UP: return ImGuiKey_UpArrow;
		case keys::PAGE_UP: return ImGuiKey_PageUp;
		case keys::PAGE_DOWN: return ImGuiKey_PageDown;
		case keys::HOME: return ImGuiKey_Home;
		case keys::END: return ImGuiKey_End;
		case keys::CAPS_LOCK: return ImGuiKey_CapsLock;
		case keys::SCROLL_LOCK: return ImGuiKey_ScrollLock;
		case keys::NUM_LOCK: return ImGuiKey_NumLock;
		case keys::PRINT_SCREEN: return ImGuiKey_PrintScreen;
		case keys::PAUSE: return ImGuiKey_Pause;
		case keys::KP_DECIMAL: return ImGuiKey_KeypadDecimal;
		case keys::KP_DIVIDE: return ImGuiKey_KeypadDivide;
		case keys::KP_MULTIPLY: return ImGuiKey_KeypadMultiply;
		case keys::KP_SUBTRACT: return ImGuiKey_KeypadSubtract;
		case keys::KP_ADD: return ImGuiKey_KeypadAdd;
		case keys::KP_ENTER: return ImGuiKey_KeypadEnter;
		case keys::KP_EQUAL: return ImGuiKey_KeypadEqual;
		case keys::LEFT_SHIFT: return ImGuiKey_LeftShift;
		case keys::LEFT_CONTROL: return ImGuiKey_LeftCtrl;
		case keys::LEFT_ALT: return ImGuiKey_LeftAlt;
		case keys::LEFT_SUPER: return ImGuiKey_LeftSuper;
		case keys::RIGHT_SHIFT: return ImGuiKey_RightShift;
		case keys::RIGHT_CONTROL: return ImGuiKey_RightCtrl;
		case keys::RIGHT_ALT: return ImGuiKey_RightAlt;
		case keys::RIGHT_SUPER: return ImGuiKey_RightSuper;
		case keys::MENU: return ImGuiKey_Menu;
		default: return ImGuiKey_None;
	}
}

void destroyFramesLocked() {
	for (auto& entry : g.frames) {
		if (entry.second.framebuffer) vkDestroyFramebuffer(g.device, entry.second.framebuffer, nullptr);
		if (entry.second.view) vkDestroyImageView(g.device, entry.second.view, nullptr);
	}
	g.frames.clear();
}

void shutdownImGuiLocked() {
	if (!g.imguiReady) return;
	if (g.glMode) {
		ImGui_ImplOpenGL3_Shutdown();
		ImGui::DestroyContext();
		g.imguiReady = false;
		g.fontRegular = nullptr;
		g.fontSemi = nullptr;
		return;
	}
	vkDeviceWaitIdle(g.device);
	destroyFramesLocked();
	ImGui_ImplVulkan_Shutdown();
	ImGui::DestroyContext();
	g.imguiReady = false;
	g.fontRegular = nullptr;
	g.fontSemi = nullptr;
	if (g.renderPass) {
		vkDestroyRenderPass(g.device, g.renderPass, nullptr);
		g.renderPass = VK_NULL_HANDLE;
	}
	if (g.commandPool) {
		vkDestroyCommandPool(g.device, g.commandPool, nullptr);
		g.commandPool = VK_NULL_HANDLE;
	}
	g.commandBuffer = VK_NULL_HANDLE;
	g.swapchainFormat = VK_FORMAT_UNDEFINED;
}

bool createRenderPassLocked(VkFormat format) {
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
	dependencies[0].dstAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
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

	const VkResult result = vkCreateRenderPass(g.device, &info, nullptr, &g.renderPass);
	if (result != VK_SUCCESS) {
		logMessage("[hydra] vkCreateRenderPass failed: %d", static_cast<int>(result));
		g.renderPass = VK_NULL_HANDLE;
		return false;
	}
	return true;
}

bool initImGuiLocked(int width, int height, VkFormat format) {
	g.swapchainFormat = format;
	if (!createRenderPassLocked(format)) return false;

	VkCommandPoolCreateInfo poolInfo{};
	poolInfo.sType = VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO;
	poolInfo.flags = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;
	poolInfo.queueFamilyIndex = g.queueFamily;
	if (vkCreateCommandPool(g.device, &poolInfo, nullptr, &g.commandPool) != VK_SUCCESS) {
		logMessage("[hydra] vkCreateCommandPool failed");
		return false;
	}
	VkCommandBufferAllocateInfo allocInfo{};
	allocInfo.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO;
	allocInfo.commandPool = g.commandPool;
	allocInfo.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
	allocInfo.commandBufferCount = 1;
	if (vkAllocateCommandBuffers(g.device, &allocInfo, &g.commandBuffer) != VK_SUCCESS) {
		logMessage("[hydra] vkAllocateCommandBuffers failed");
		return false;
	}

	IMGUI_CHECKVERSION();
	ImGui::CreateContext();
	ImGuiIO& io = ImGui::GetIO();
	io.IniFilename = nullptr;
	io.LogFilename = nullptr;
	g.uiScale = std::clamp(height / 900.0f, 0.75f, 2.5f);

	const std::string regularPath = g.fontDir + "/Inter-Regular.ttf";
	const std::string semiPath = g.fontDir + "/Inter-SemiBold.ttf";
	g.fontRegular = io.Fonts->AddFontFromFileTTF(regularPath.c_str(), 15.0f * g.uiScale);
	g.fontSemi = io.Fonts->AddFontFromFileTTF(semiPath.c_str(), 15.0f * g.uiScale);
	if (!g.fontRegular) {
		logMessage("[hydra] Failed to load font: %s", regularPath.c_str());
		g.fontRegular = io.Fonts->AddFontDefault();
	}
	if (!g.fontSemi) {
		g.fontSemi = g.fontRegular;
	}

	ImGui_ImplVulkan_InitInfo initInfo{};
	initInfo.ApiVersion = VK_API_VERSION_1_3;
	initInfo.Instance = g.instance;
	initInfo.PhysicalDevice = g.physicalDevice;
	initInfo.Device = g.device;
	initInfo.QueueFamily = g.queueFamily;
	initInfo.Queue = g.queue;
	initInfo.DescriptorPoolSize = 32;
	initInfo.MinImageCount = 2;
	initInfo.ImageCount = 3;
	initInfo.PipelineInfoMain.RenderPass = g.renderPass;
	initInfo.PipelineInfoMain.Subpass = 0;
	initInfo.PipelineInfoMain.MSAASamples = VK_SAMPLE_COUNT_1_BIT;
	if (!ImGui_ImplVulkan_Init(&initInfo)) {
		logMessage("[hydra] ImGui_ImplVulkan_Init failed");
		ImGui::DestroyContext();
		return false;
	}
	g.imguiReady = true;
	logMessage("[hydra] ImGui initialized: %dx%d format=%d scale=%.2f", width, height, static_cast<int>(format), g.uiScale);
	return true;
}

bool initImGuiOpenGlLocked(int width, int height) {
	if (!pGlBindFramebuffer) {
		pGlBindFramebuffer = reinterpret_cast<PFN_glBindFramebuffer>(wglGetProcAddress("glBindFramebuffer"));
		pGlViewport = reinterpret_cast<PFN_glViewport>(wglGetProcAddress("glViewport"));
	}
	IMGUI_CHECKVERSION();
	ImGui::CreateContext();
	ImGuiIO& io = ImGui::GetIO();
	io.IniFilename = nullptr;
	io.LogFilename = nullptr;
	g.uiScale = std::clamp(height / 900.0f, 0.75f, 2.5f);

	const std::string regularPath = g.fontDir + "/Inter-Regular.ttf";
	const std::string semiPath = g.fontDir + "/Inter-SemiBold.ttf";
	g.fontRegular = io.Fonts->AddFontFromFileTTF(regularPath.c_str(), 15.0f * g.uiScale);
	g.fontSemi = io.Fonts->AddFontFromFileTTF(semiPath.c_str(), 15.0f * g.uiScale);
	if (!g.fontRegular) {
		logMessage("[hydra] Failed to load font: %s", regularPath.c_str());
		g.fontRegular = io.Fonts->AddFontDefault();
	}
	if (!g.fontSemi) {
		g.fontSemi = g.fontRegular;
	}

	if (!ImGui_ImplOpenGL3_Init("#version 150")) {
		logMessage("[hydra] ImGui_ImplOpenGL3_Init failed");
		ImGui::DestroyContext();
		return false;
	}
	g.imguiReady = true;
	logMessage("[hydra] ImGui OpenGL initialized: %dx%d scale=%.2f", width, height, g.uiScale);
	return true;
}

CachedFrame* getFrameLocked(unsigned long long image, int width, int height) {
	auto it = g.frames.find(image);
	if (it != g.frames.end()) {
		if (it->second.width == width && it->second.height == height) {
			return &it->second;
		}
		if (it->second.framebuffer) vkDestroyFramebuffer(g.device, it->second.framebuffer, nullptr);
		if (it->second.view) vkDestroyImageView(g.device, it->second.view, nullptr);
		g.frames.erase(it);
	}
	CachedFrame frame{};
	VkImageViewCreateInfo viewInfo{};
	viewInfo.sType = VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO;
	viewInfo.image = reinterpret_cast<VkImage>(static_cast<uintptr_t>(image));
	viewInfo.viewType = VK_IMAGE_VIEW_TYPE_2D;
	viewInfo.format = g.swapchainFormat;
	viewInfo.components.r = VK_COMPONENT_SWIZZLE_IDENTITY;
	viewInfo.components.g = VK_COMPONENT_SWIZZLE_IDENTITY;
	viewInfo.components.b = VK_COMPONENT_SWIZZLE_IDENTITY;
	viewInfo.components.a = VK_COMPONENT_SWIZZLE_IDENTITY;
	viewInfo.subresourceRange.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT;
	viewInfo.subresourceRange.baseMipLevel = 0;
	viewInfo.subresourceRange.levelCount = 1;
	viewInfo.subresourceRange.baseArrayLayer = 0;
	viewInfo.subresourceRange.layerCount = 1;
	VkResult result = vkCreateImageView(g.device, &viewInfo, nullptr, &frame.view);
	if (result != VK_SUCCESS) {
		logMessage("[hydra] vkCreateImageView failed: %d", static_cast<int>(result));
		return nullptr;
	}
	VkFramebufferCreateInfo fbInfo{};
	fbInfo.sType = VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO;
	fbInfo.renderPass = g.renderPass;
	fbInfo.attachmentCount = 1;
	fbInfo.pAttachments = &frame.view;
	fbInfo.width = static_cast<uint32_t>(width);
	fbInfo.height = static_cast<uint32_t>(height);
	fbInfo.layers = 1;
	result = vkCreateFramebuffer(g.device, &fbInfo, nullptr, &frame.framebuffer);
	if (result != VK_SUCCESS) {
		logMessage("[hydra] vkCreateFramebuffer failed: %d", static_cast<int>(result));
		vkDestroyImageView(g.device, frame.view, nullptr);
		return nullptr;
	}
	frame.width = width;
	frame.height = height;
	auto inserted = g.frames.emplace(image, frame).first;
	return &inserted->second;
}

void imageBarrierLocked(VkCommandBuffer cmd, VkImage image, VkImageLayout oldLayout, VkImageLayout newLayout) {
	VkImageMemoryBarrier barrier{};
	barrier.sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER;
	barrier.srcAccessMask = oldLayout == VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL ? VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT : 0;
	barrier.dstAccessMask = newLayout == VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL ? VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT : 0;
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
		VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT,
		VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT,
		0,
		0, nullptr,
		0, nullptr,
		1, &barrier
	);
}

void presentImageLocked(VkImage image, VkFramebuffer framebuffer, int width, int height) {
	VkCommandBufferBeginInfo beginInfo{};
	beginInfo.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO;
	beginInfo.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
	if (vkBeginCommandBuffer(g.commandBuffer, &beginInfo) != VK_SUCCESS) return;

	imageBarrierLocked(g.commandBuffer, image, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);

	VkRenderPassBeginInfo passInfo{};
	passInfo.sType = VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO;
	passInfo.renderPass = g.renderPass;
	passInfo.framebuffer = framebuffer;
	passInfo.renderArea.offset = {0, 0};
	passInfo.renderArea.extent = {static_cast<uint32_t>(width), static_cast<uint32_t>(height)};
	passInfo.clearValueCount = 0;
	passInfo.pClearValues = nullptr;
	vkCmdBeginRenderPass(g.commandBuffer, &passInfo, VK_SUBPASS_CONTENTS_INLINE);
	ImGui_ImplVulkan_RenderDrawData(ImGui::GetDrawData(), g.commandBuffer);
	vkCmdEndRenderPass(g.commandBuffer);

	imageBarrierLocked(g.commandBuffer, image, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR);

	if (vkEndCommandBuffer(g.commandBuffer) != VK_SUCCESS) return;

	VkSubmitInfo submitInfo{};
	submitInfo.sType = VK_STRUCTURE_TYPE_SUBMIT_INFO;
	submitInfo.commandBufferCount = 1;
	submitInfo.pCommandBuffers = &g.commandBuffer;
	if (vkQueueSubmit(g.queue, 1, &submitInfo, VK_NULL_HANDLE) != VK_SUCCESS) return;
	vkQueueWaitIdle(g.queue);
}

}

void initRenderer(long long instance, long long physicalDevice, long long device, int queueFamily, long long queue, const std::string& fontDir) {
	std::lock_guard<std::mutex> lock(g.mutex);
	g.instance = reinterpret_cast<VkInstance>(static_cast<uintptr_t>(instance));
	g.physicalDevice = reinterpret_cast<VkPhysicalDevice>(static_cast<uintptr_t>(physicalDevice));
	g.device = reinterpret_cast<VkDevice>(static_cast<uintptr_t>(device));
	g.queueFamily = static_cast<uint32_t>(queueFamily);
	g.queue = reinterpret_cast<VkQueue>(static_cast<uintptr_t>(queue));
	g.fontDir = fontDir;
	g.apiReady = g.instance && g.physicalDevice && g.device && g.queue;
	g.failed = false;
	logMessage("[hydra] Renderer API captured: %s", g.apiReady ? "ok" : "invalid");
}

void initOpenGl(const std::string& fontDir) {
	std::lock_guard<std::mutex> lock(g.mutex);
	g.glMode = true;
	g.fontDir = fontDir;
	g.failed = false;
	logMessage("[hydra] OpenGL backend captured");
}

void shutdownRenderer() {
	std::lock_guard<std::mutex> lock(g.mutex);
	shutdownImGuiLocked();
	g.pendingInputs.clear();
	g.apiReady = false;
	g.glMode = false;
	g.app.requestOpen(false);
}

void invalidateSwapchain() {
	std::lock_guard<std::mutex> lock(g.mutex);
	if (!g.apiReady) return;
	vkDeviceWaitIdle(g.device);
	destroyFramesLocked();
}

void setSchema(const std::string& json) {
	std::lock_guard<std::mutex> lock(g.mutex);
	g.app.loadSchema(json);
}

void setOpen(bool open) {
	std::lock_guard<std::mutex> lock(g.mutex);
	g.app.requestOpen(open);
}

void onMouseButton(int button, bool pressed) {
	std::lock_guard<std::mutex> lock(g.mutex);
	RawInput input{};
	input.kind = InputKind::MouseButton;
	input.a = button;
	input.b = pressed ? 1 : 0;
	g.pendingInputs.push_back(input);
}

void onScroll(float delta) {
	std::lock_guard<std::mutex> lock(g.mutex);
	RawInput input{};
	input.kind = InputKind::Scroll;
	input.f = delta;
	g.pendingInputs.push_back(input);
}

void onKey(int key, int action) {
	std::lock_guard<std::mutex> lock(g.mutex);
	RawInput input{};
	input.kind = InputKind::Key;
	input.a = key;
	input.b = action;
	g.pendingInputs.push_back(input);
}

void onChar(int codePoint) {
	std::lock_guard<std::mutex> lock(g.mutex);
	RawInput input{};
	input.kind = InputKind::Char;
	input.a = codePoint;
	g.pendingInputs.push_back(input);
}

std::string renderOpenGlFrame(int width, int height, float mouseX, float mouseY) {
	std::lock_guard<std::mutex> lock(g.mutex);
	if (!g.glMode || g.failed || width <= 0 || height <= 0) {
		g.pendingInputs.clear();
		return "";
	}

	const auto now = std::chrono::steady_clock::now();
	float dt = 1.0f / 60.0f;
	if (g.hasTime) {
		dt = std::chrono::duration<float>(now - g.lastTime).count();
	}
	g.lastTime = now;
	g.hasTime = true;
	dt = std::clamp(dt, 0.0005f, 0.1f);

	if (!g.imguiReady) {
		if (!initImGuiOpenGlLocked(width, height)) {
			g.failed = true;
			g.pendingInputs.clear();
			return "";
		}
	}

	g.uiScale = std::clamp(static_cast<float>(height) / 900.0f, 0.75f, 2.5f);

	const float targetAlpha = g.app.isOpenRequested() ? 1.0f : 0.0f;
	g.openAlpha += (targetAlpha - g.openAlpha) * (1.0f - std::exp(-14.0f * dt));
	if (std::abs(g.openAlpha - targetAlpha) < 0.002f) g.openAlpha = targetAlpha;

	std::vector<RawInput> inputs;
	inputs.swap(g.pendingInputs);

	ImGuiIO& io = ImGui::GetIO();
	for (const RawInput& input : inputs) {
		switch (input.kind) {
			case InputKind::MouseButton:
				io.AddMouseButtonEvent(input.a, input.b != 0);
				break;
			case InputKind::Scroll:
				io.AddMouseWheelEvent(0.0f, input.f);
				break;
			case InputKind::Key: {
				if (g.app.onRawKey(input.a, input.b)) {
					break;
				}
				const ImGuiKey imKey = mapKey(input.a);
				if (imKey != ImGuiKey_None) {
					io.AddKeyEvent(imKey, input.b != 0);
				}
				break;
			}
			case InputKind::Char:
				io.AddInputCharacter(static_cast<unsigned int>(input.a));
				break;
		}
	}
	io.AddMousePosEvent(mouseX, mouseY);

	if (!g.app.wantsFrame()) {
		g.openAlpha = 0.0f;
		g.app.resetCapture();
		return g.app.collectEvents();
	}

	io.DisplaySize = ImVec2(static_cast<float>(width), static_cast<float>(height));
	io.DeltaTime = dt;

	ImGui_ImplOpenGL3_NewFrame();
	ImGui::NewFrame();
	ImGui::SetNextWindowPos(ImVec2(0.0f, 0.0f));
	ImGui::SetNextWindowSize(ImVec2(static_cast<float>(width), static_cast<float>(height)));
	const ImGuiWindowFlags windowFlags =
		ImGuiWindowFlags_NoDecoration |
		ImGuiWindowFlags_NoMove |
		ImGuiWindowFlags_NoBackground |
		ImGuiWindowFlags_NoSavedSettings |
		ImGuiWindowFlags_NoBringToFrontOnFocus |
		ImGuiWindowFlags_NoNavFocus |
		ImGuiWindowFlags_NoInputs;
	ImGui::Begin("##hydraaddons_overlay", nullptr, windowFlags);
	ImDrawList* drawList = ImGui::GetWindowDrawList();
	g.app.frame(drawList, ImVec2(0.0f, 0.0f), ImVec2(static_cast<float>(width), static_cast<float>(height)), dt, g.openAlpha, g.uiScale, g.fontRegular, g.fontSemi);
	ImGui::End();
	ImGui::Render();

	if (pGlBindFramebuffer) pGlBindFramebuffer(0x8D40, 0);
	if (pGlViewport) pGlViewport(0, 0, width, height);
	ImGui_ImplOpenGL3_RenderDrawData(ImGui::GetDrawData());

	std::string events = g.app.collectEvents();
	if (g.openAlpha <= 0.001f && !g.app.isOpenRequested()) {
		g.openAlpha = 0.0f;
	}
	return events;
}

std::string renderFrame(long long image, int width, int height, int format, float mouseX, float mouseY) {
	std::lock_guard<std::mutex> lock(g.mutex);
	if (!g.apiReady || g.failed || image == 0 || width <= 0 || height <= 0) {
		g.pendingInputs.clear();
		return "";
	}

	const auto now = std::chrono::steady_clock::now();
	float dt = 1.0f / 60.0f;
	if (g.hasTime) {
		dt = std::chrono::duration<float>(now - g.lastTime).count();
	}
	g.lastTime = now;
	g.hasTime = true;
	dt = std::clamp(dt, 0.0005f, 0.1f);

	const VkFormat vkFormat = static_cast<VkFormat>(format);
	if (!g.imguiReady) {
		if (!initImGuiLocked(width, height, vkFormat)) {
			g.failed = true;
			g.pendingInputs.clear();
			return "";
		}
	} else if (g.swapchainFormat != vkFormat) {
		shutdownImGuiLocked();
		if (!initImGuiLocked(width, height, vkFormat)) {
			g.failed = true;
			g.pendingInputs.clear();
			return "";
		}
	}

	g.uiScale = std::clamp(static_cast<float>(height) / 900.0f, 0.75f, 2.5f);

	const float targetAlpha = g.app.isOpenRequested() ? 1.0f : 0.0f;
	g.openAlpha += (targetAlpha - g.openAlpha) * (1.0f - std::exp(-14.0f * dt));
	if (std::abs(g.openAlpha - targetAlpha) < 0.002f) g.openAlpha = targetAlpha;

	std::vector<RawInput> inputs;
	inputs.swap(g.pendingInputs);

	ImGuiIO& io = ImGui::GetIO();
	for (const RawInput& input : inputs) {
		switch (input.kind) {
			case InputKind::MouseButton:
				io.AddMouseButtonEvent(input.a, input.b != 0);
				break;
			case InputKind::Scroll:
				io.AddMouseWheelEvent(0.0f, input.f);
				break;
			case InputKind::Key: {
				if (g.app.onRawKey(input.a, input.b)) {
					break;
				}
				const ImGuiKey imKey = mapKey(input.a);
				if (imKey != ImGuiKey_None) {
					io.AddKeyEvent(imKey, input.b != 0);
				}
				break;
			}
			case InputKind::Char:
				io.AddInputCharacter(static_cast<unsigned int>(input.a));
				break;
		}
	}
	io.AddMousePosEvent(mouseX, mouseY);

	if (!g.app.wantsFrame()) {
		g.openAlpha = 0.0f;
		g.app.resetCapture();
		return g.app.collectEvents();
	}

	io.DisplaySize = ImVec2(static_cast<float>(width), static_cast<float>(height));
	io.DeltaTime = dt;

	ImGui_ImplVulkan_NewFrame();
	ImGui::NewFrame();
	ImGui::SetNextWindowPos(ImVec2(0.0f, 0.0f));
	ImGui::SetNextWindowSize(ImVec2(static_cast<float>(width), static_cast<float>(height)));
	const ImGuiWindowFlags windowFlags =
		ImGuiWindowFlags_NoDecoration |
		ImGuiWindowFlags_NoMove |
		ImGuiWindowFlags_NoBackground |
		ImGuiWindowFlags_NoSavedSettings |
		ImGuiWindowFlags_NoBringToFrontOnFocus |
		ImGuiWindowFlags_NoNavFocus |
		ImGuiWindowFlags_NoInputs;
	ImGui::Begin("##hydraaddons_overlay", nullptr, windowFlags);
	ImDrawList* drawList = ImGui::GetWindowDrawList();
	g.app.frame(drawList, ImVec2(0.0f, 0.0f), ImVec2(static_cast<float>(width), static_cast<float>(height)), dt, g.openAlpha, g.uiScale, g.fontRegular, g.fontSemi);
	ImGui::End();
	ImGui::Render();

	const ImDrawData* drawData = ImGui::GetDrawData();
	if (drawData && drawData->Valid) {
		CachedFrame* frame = getFrameLocked(static_cast<unsigned long long>(image), width, height);
		if (frame) {
			presentImageLocked(reinterpret_cast<VkImage>(static_cast<uintptr_t>(image)), frame->framebuffer, width, height);
		}
	}

	std::string events = g.app.collectEvents();
	if (g.openAlpha <= 0.001f && !g.app.isOpenRequested()) {
		g.openAlpha = 0.0f;
	}
	return events;
}

}
