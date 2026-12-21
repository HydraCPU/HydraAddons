#include "bridge.h"
#include "ui.h"
#include "gl_backend.h"
#include "vulkan_backend.h"
#include "glfw_keys.h"
#include "imgui_impl_opengl3.h"
#include <algorithm>
#include <chrono>
#include <cmath>
#include <deque>
#include <mutex>
#include <stdexcept>

namespace hydra {

namespace {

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
	float scroll = 0.0f;
	float relativeX = 0.0f;
	float relativeY = 0.0f;
};

struct RendererState {
	std::mutex mutex;
	VulkanBackend vulkan;
	bool glMode = false;
	bool imguiReady = false;
	std::string fontDir;
	ImFont* fontRegular = nullptr;
	ImFont* fontSemi = nullptr;
	std::deque<RawInput> pendingInputs;
	AppUi app;
	float openAlpha = 0.0f;
	std::chrono::steady_clock::time_point lastTime{};
};

RendererState g;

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

void shutdownImGui() {
	if (!g.imguiReady) return;
	if (g.glMode) opengl::shutdown();
	else g.vulkan.shutdown();
	ImGui::DestroyContext();
	g.imguiReady = false;
	g.fontRegular = nullptr;
	g.fontSemi = nullptr;
}

void initialize(float scale, VkFormat format) {
	if (g.imguiReady && !g.glMode && !g.vulkan.matches(format)) shutdownImGui();
	if (g.imguiReady) return;
	IMGUI_CHECKVERSION();
	ImGui::CreateContext();
	auto& io = ImGui::GetIO();
	io.IniFilename = nullptr;
	io.LogFilename = nullptr;
	const auto regular = g.fontDir + "/Inter-Regular.ttf";
	const auto semi = g.fontDir + "/Inter-SemiBold.ttf";
	g.fontRegular = io.Fonts->AddFontFromFileTTF(regular.c_str(), 15.0f * scale);
	g.fontSemi = io.Fonts->AddFontFromFileTTF(semi.c_str(), 15.0f * scale);
	if (!g.fontRegular) g.fontRegular = io.Fonts->AddFontDefault();
	if (!g.fontSemi) g.fontSemi = g.fontRegular;
	g.imguiReady = g.glMode ? opengl::initialize() : g.vulkan.initialize(format);
	if (!g.imguiReady) {
		ImGui::DestroyContext();
		g.fontRegular = nullptr;
		g.fontSemi = nullptr;
		throw std::runtime_error("Cannot initialize ImGui backend");
	}
}

void clearInput() {
	g.pendingInputs.clear();
	g.app.cancelInput();
	if (!g.imguiReady) return;
	auto& io = ImGui::GetIO();
	io.ClearEventsQueue();
	io.ClearInputKeys();
	io.ClearInputMouse();
}

void resetMenu() {
	clearInput();
	g.openAlpha = 0;
	g.lastTime = {};
}

void enqueue(RawInput input) {
	std::lock_guard lock(g.mutex);
	if (!g.app.isOpenRequested()) return;
	if (g.pendingInputs.size() >= 512) clearInput();
	g.pendingInputs.push_back(input);
}

void applyMouseButton(ImGuiIO& io, const RawInput& input, int width, int height) {
	const int button = input.a;
	const bool pressed = input.b != 0;
	if (button < 0 || button > keys::LAST_MOUSE_BUTTON) return;
	const bool bindMiddle = button == ImGuiMouseButton_Middle && pressed && g.app.isCapturingBinding();
	if (button > ImGuiMouseButton_Middle || bindMiddle) {
		if (pressed) g.app.onRawKey(keys::mouseKey(button), keys::PRESS);
		return;
	}
	io.AddMousePosEvent(input.relativeX * width, input.relativeY * height);
	io.AddMouseButtonEvent(button, pressed);
}

void applyInput(float mouseX, float mouseY, int width, int height) {
	ImGuiIO& io = ImGui::GetIO();
	while (!g.pendingInputs.empty()) {
		const RawInput input = g.pendingInputs.front();
		g.pendingInputs.pop_front();
		switch (input.kind) {
			case InputKind::MouseButton:
				applyMouseButton(io, input, width, height);
				return;
			case InputKind::Scroll:
				io.AddMouseWheelEvent(0.0f, input.scroll);
				break;
			case InputKind::Key: {
				if (g.app.onRawKey(input.a, input.b)) {
					break;
				}
				const ImGuiKey imKey = mapKey(input.a);
				if (imKey != ImGuiKey_None) {
					if (imKey == ImGuiKey_LeftCtrl || imKey == ImGuiKey_RightCtrl)
						io.AddKeyEvent(ImGuiMod_Ctrl, input.b != 0);
					if (imKey == ImGuiKey_LeftShift || imKey == ImGuiKey_RightShift)
						io.AddKeyEvent(ImGuiMod_Shift, input.b != 0);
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
}

float frameTime() {
	const auto now = std::chrono::steady_clock::now();
	const float dt = g.lastTime.time_since_epoch().count() == 0 ? 1.0f / 60.0f :
		std::chrono::duration<float>(now - g.lastTime).count();
	g.lastTime = now;
	return std::clamp(dt, 0.0005f, 0.1f);
}

void drawAlert(const HudAlert& alert, float scale, ImVec2 screen) {
	const float size = std::round(34.0f * scale);
	auto* font = g.fontSemi;
	const auto bounds = font->CalcTextSizeA(size, FLT_MAX, 0, alert.text.c_str());
	const ImVec2 pos(std::round((screen.x - bounds.x) * 0.5f), std::round(screen.y * 0.38f - bounds.y * 0.5f));
	auto* draw = ImGui::GetForegroundDrawList();
	const int alpha = static_cast<int>(255 * std::clamp(alert.alpha, 0.f, 1.f));
	const float offset = std::round(2 * scale);
	draw->AddText(font, size, ImVec2(pos.x + offset, pos.y + offset), IM_COL32(0, 0, 0, alpha * 3 / 4), alert.text.c_str());
	draw->AddText(font, size, pos, IM_COL32(255, 67, 67, alpha), alert.text.c_str());
}

void drawMenu(float scale, float dt) {
	g.openAlpha += (1.0f - g.openAlpha) * (1.0f - std::exp(-14.0f * dt));
	if (g.openAlpha > 0.998f) g.openAlpha = 1.0f;
	auto& io = ImGui::GetIO();
	ImGui::SetNextWindowPos(ImVec2(0.0f, 0.0f));
	ImGui::SetNextWindowSize(io.DisplaySize);
	const ImGuiWindowFlags windowFlags =
		ImGuiWindowFlags_NoDecoration |
		ImGuiWindowFlags_NoMove |
		ImGuiWindowFlags_NoBackground |
		ImGuiWindowFlags_NoSavedSettings |
		ImGuiWindowFlags_NoBringToFrontOnFocus |
		ImGuiWindowFlags_NoNavFocus |
		ImGuiWindowFlags_NoScrollWithMouse;
	ImGui::Begin("##hydraaddons_overlay", nullptr, windowFlags);
	ImDrawList* drawList = ImGui::GetWindowDrawList();
	g.app.frame(drawList, ImVec2(0.0f, 0.0f), io.DisplaySize, dt, g.openAlpha, scale, g.fontRegular, g.fontSemi);
	ImGui::End();
}

std::string render(int width, int height, float mouseX, float mouseY, VkFormat format, long long image, long long& wait, const HudAlert& alert) {
	const bool menu = g.app.isOpenRequested();
	if ((!menu && alert.text.empty() && !g.app.menu().panel.visible) || width <= 0 || height <= 0) return {};
	const float scale = std::clamp(height / 900.0f, 0.75f, 2.5f);
	initialize(scale, format);
	if (menu) applyInput(mouseX, mouseY, width, height);
	if (menu && !g.app.isOpenRequested()) {
		resetMenu();
		return g.app.collectEvents();
	}
	if (g.glMode) ImGui_ImplOpenGL3_NewFrame();
	else if (!g.vulkan.begin()) throw std::runtime_error("Could not reuse Vulkan command buffer");
	auto& io = ImGui::GetIO();
	io.DisplaySize = ImVec2(static_cast<float>(width), static_cast<float>(height));
	io.DeltaTime = frameTime();
	ImGui::NewFrame();
	if (menu) drawMenu(scale, io.DeltaTime);
	else {
		drawHudPanel(g.app.menu(), ImGui::GetForegroundDrawList(), io.DisplaySize, scale, g.fontRegular, g.fontSemi);
		if (!alert.text.empty()) drawAlert(alert, scale, io.DisplaySize);
	}
	ImGui::Render();
	auto events = g.app.collectEvents();
	if (g.glMode) opengl::draw();
	else if (!g.vulkan.present(image, width, height, wait)) throw std::runtime_error("Could not submit Vulkan UI");
	if (menu && !g.app.isOpenRequested()) resetMenu();
	return events;
}

}

void initRenderer(long long instance, long long physicalDevice, long long device, int queueFamily, long long queue, const std::string& fontDir) {
	std::lock_guard lock(g.mutex);
	g.glMode = false;
	g.vulkan.configure(instance, physicalDevice, device, queueFamily, queue);
	g.fontDir = fontDir;
}

void initOpenGl(const std::string& fontDir) {
	std::lock_guard lock(g.mutex);
	g.glMode = true;
	g.fontDir = fontDir;
}

void shutdownRenderer() {
	std::lock_guard lock(g.mutex);
	resetMenu();
	shutdownImGui();
	g.app = AppUi{};
	g.glMode = false;
}

void invalidateSwapchain() {
	std::lock_guard lock(g.mutex);
	if (!g.glMode) g.vulkan.invalidate();
}

void setPanelData(const std::string& json) {
	std::lock_guard lock(g.mutex);
	g.app.menu().panel.load(json);
}

void setSchema(const std::string& json) {
	std::lock_guard lock(g.mutex);
	g.app.loadSchema(json);
}

void setOpen(bool open) {
	std::lock_guard lock(g.mutex);
	g.app.requestOpen(open);
	if (!open) resetMenu();
}

void cancelInput() {
	std::lock_guard lock(g.mutex);
	clearInput();
}

void onMouseButton(int button, bool pressed, float relativeX, float relativeY) {
	enqueue({InputKind::MouseButton, button, pressed ? 1 : 0, 0.0f, relativeX, relativeY});
}

void onScroll(float delta) {
	enqueue({InputKind::Scroll, 0, 0, delta});
}

void onKey(int key, int action) {
	enqueue({InputKind::Key, key, action});
}

void onChar(int codePoint) {
	enqueue({InputKind::Char, codePoint});
}

std::string renderOpenGlFrame(int width, int height, float mouseX, float mouseY, const HudAlert& alert) {
	std::lock_guard lock(g.mutex);
	long long unused = 0;
	return render(width, height, mouseX, mouseY, VK_FORMAT_UNDEFINED, 0, unused, alert);
}

std::string renderFrame(long long image, int width, int height, int format, float mouseX, float mouseY, long long& wait, const HudAlert& alert) {
	std::lock_guard lock(g.mutex);
	return render(width, height, mouseX, mouseY, static_cast<VkFormat>(format), image, wait, alert);
}

}
