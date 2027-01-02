#include "bridge.h"
#include "ui.h"
#include "gl_backend.h"
#include "vulkan_backend.h"
#include "glfw_keys.h"
#include "imgui_impl_opengl3.h"
#include <algorithm>
#include <cfloat>
#include <chrono>
#include <cmath>
#include <cstring>
#include <deque>
#include <mutex>
#include <stdexcept>

namespace hydra {

namespace {

constexpr std::size_t MAX_PENDING_INPUTS = 512;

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
	bool backendReady = false;
	bool glMode = false;
	bool imguiReady = false;
	std::string fontDir;
	ImFont* fontRegular = nullptr;
	ImFont* fontSemi = nullptr;
	std::deque<RawInput> pendingInputs;
	bool inputOverflow = false;
	bool ctrlLeft = false;
	bool ctrlRight = false;
	bool shiftLeft = false;
	bool shiftRight = false;
	bool altLeft = false;
	bool altRight = false;
	bool superLeft = false;
	bool superRight = false;
	AppUi app;
	ImGuiContext* tabContext = nullptr;
	ImFont* tabRegular = nullptr;
	ImFont* tabSemi = nullptr;
	float openAlpha = 0.0f;
	bool lastFrameMenu = false;
	std::chrono::steady_clock::time_point lastTime{};
};

RendererState& g = *new RendererState();

ImGuiKey mapKey(int key) {
	if (key >= keys::A && key <= keys::Z) {
		return static_cast<ImGuiKey>(ImGuiKey_A + (key - keys::A));
	}
	if (key >= keys::D0 && key <= keys::D9) {
		return static_cast<ImGuiKey>(ImGuiKey_0 + (key - keys::D0));
	}
	if (key >= keys::F1 && key <= keys::F24) {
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

void releaseTabContext() {
	if (g.tabContext) ImGui::DestroyContext(g.tabContext);
	g.tabContext = nullptr;
	g.tabRegular = nullptr;
	g.tabSemi = nullptr;
}

void shutdownImGui() {
	releaseTabContext();
	g.ctrlLeft = false;
	g.ctrlRight = false;
	g.shiftLeft = false;
	g.shiftRight = false;
	g.altLeft = false;
	g.altRight = false;
	g.superLeft = false;
	g.superRight = false;
	if (!g.imguiReady) return;
	if (g.glMode) opengl::shutdown();
	else g.vulkan.shutdown();
	ImGui::DestroyContext();
	g.imguiReady = false;
	g.fontRegular = nullptr;
	g.fontSemi = nullptr;
}

void loadFonts(float scale, ImFont*& fontRegular, ImFont*& fontSemi) {
	auto& io = ImGui::GetIO();
	io.IniFilename = nullptr;
	io.LogFilename = nullptr;
	const auto regular = g.fontDir + "/Inter-Regular.ttf";
	const auto semi = g.fontDir + "/Inter-SemiBold.ttf";
	fontRegular = io.Fonts->AddFontFromFileTTF(regular.c_str(), 15.0f * scale);
	fontSemi = io.Fonts->AddFontFromFileTTF(semi.c_str(), 15.0f * scale);
	if (!fontRegular) fontRegular = io.Fonts->AddFontDefault();
	if (!fontSemi) fontSemi = fontRegular;
}

float hudScale(int height) {
	return std::clamp(height / 900.0f, 0.75f, 2.5f);
}

void initialize(float scale, VkFormat format) {
	if (g.imguiReady && !g.glMode && !g.vulkan.matches(format)) shutdownImGui();
	if (g.imguiReady) return;
	IMGUI_CHECKVERSION();
	ImGui::CreateContext();
	loadFonts(scale, g.fontRegular, g.fontSemi);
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
	g.inputOverflow = false;
	g.ctrlLeft = false;
	g.ctrlRight = false;
	g.shiftLeft = false;
	g.shiftRight = false;
	g.altLeft = false;
	g.altRight = false;
	g.superLeft = false;
	g.superRight = false;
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
	g.lastFrameMenu = false;
	g.lastTime = {};
}

void enqueue(RawInput input) {
	std::lock_guard lock(g.mutex);
	if (!g.app.isOpenRequested() || g.inputOverflow) return;
	if (g.pendingInputs.size() >= MAX_PENDING_INPUTS) {
		g.pendingInputs.clear();
		g.inputOverflow = true;
		return;
	}
	g.pendingInputs.push_back(input);
}

bool applyMouseButton(ImGuiIO& io, const RawInput& input, int width, int height) {
	const int button = input.a;
	const bool pressed = input.b != 0;
	if (button < 0 || button > keys::LAST_MOUSE_BUTTON) return false;
	const bool bindMiddle = button == ImGuiMouseButton_Middle && pressed && g.app.isCapturingBinding();
	if (button > ImGuiMouseButton_Middle || bindMiddle) {
		if (pressed) g.app.onRawKey(keys::mouseKey(button), keys::PRESS);
		return false;
	}
	io.AddMousePosEvent(input.relativeX * width, input.relativeY * height);
	io.AddMouseButtonEvent(button, pressed);
	return true;
}

void applyInput(float mouseX, float mouseY, int width, int height) {
	if (g.inputOverflow) clearInput();
	ImGuiIO& io = ImGui::GetIO();
	while (!g.pendingInputs.empty()) {
		const RawInput input = g.pendingInputs.front();
		g.pendingInputs.pop_front();
		switch (input.kind) {
			case InputKind::MouseButton:
				if (applyMouseButton(io, input, width, height)) return;
				break;
			case InputKind::Scroll:
				io.AddMouseWheelEvent(0.0f, input.scroll);
				break;
			case InputKind::Key: {
				const ImGuiKey imKey = mapKey(input.a);
				const bool down = input.b != 0;
				const bool isMod = imKey == ImGuiKey_LeftCtrl || imKey == ImGuiKey_RightCtrl ||
					imKey == ImGuiKey_LeftShift || imKey == ImGuiKey_RightShift ||
					imKey == ImGuiKey_LeftAlt || imKey == ImGuiKey_RightAlt ||
					imKey == ImGuiKey_LeftSuper || imKey == ImGuiKey_RightSuper;
				if (isMod) {
					if (imKey == ImGuiKey_LeftCtrl) g.ctrlLeft = down;
					if (imKey == ImGuiKey_RightCtrl) g.ctrlRight = down;
					if (imKey == ImGuiKey_LeftCtrl || imKey == ImGuiKey_RightCtrl)
						io.AddKeyEvent(ImGuiMod_Ctrl, g.ctrlLeft || g.ctrlRight);
					if (imKey == ImGuiKey_LeftShift) g.shiftLeft = down;
					if (imKey == ImGuiKey_RightShift) g.shiftRight = down;
					if (imKey == ImGuiKey_LeftShift || imKey == ImGuiKey_RightShift)
						io.AddKeyEvent(ImGuiMod_Shift, g.shiftLeft || g.shiftRight);
					if (imKey == ImGuiKey_LeftAlt) g.altLeft = down;
					if (imKey == ImGuiKey_RightAlt) g.altRight = down;
					if (imKey == ImGuiKey_LeftAlt || imKey == ImGuiKey_RightAlt)
						io.AddKeyEvent(ImGuiMod_Alt, g.altLeft || g.altRight);
					if (imKey == ImGuiKey_LeftSuper) g.superLeft = down;
					if (imKey == ImGuiKey_RightSuper) g.superRight = down;
					if (imKey == ImGuiKey_LeftSuper || imKey == ImGuiKey_RightSuper)
						io.AddKeyEvent(ImGuiMod_Super, g.superLeft || g.superRight);
					io.AddKeyEvent(imKey, down);
				}
				const bool searchShortcut = input.a == keys::K && (g.ctrlLeft || g.ctrlRight);
				if (g.app.onRawKey(input.a, input.b, searchShortcut)) {
					if (!isMod && !down && imKey != ImGuiKey_None) io.AddKeyEvent(imKey, false);
					break;
				}
				if (!isMod && imKey != ImGuiKey_None) {
					io.AddKeyEvent(imKey, down);
				}
				break;
			}
			case InputKind::Char:
				if (input.a > 0 && input.a <= 0x10FFFF) {
					io.AddInputCharacter(static_cast<unsigned int>(input.a));
				}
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
	if (!std::isfinite(alert.alpha) || alert.alpha <= 0.f || alert.text.empty()) return;
	const float size = std::round(34.0f * scale);
	auto* font = g.fontSemi;
	const float lineHeight = font->CalcTextSizeA(size, FLT_MAX, 0, "A").y;
	size_t lineCount = 1;
	for (char ch : alert.text) {
		if (ch == '\n') ++lineCount;
	}
	float y = std::round(screen.y * 0.38f - lineHeight * static_cast<float>(lineCount) * 0.5f);
	auto* draw = ImGui::GetForegroundDrawList();
	const int alpha = static_cast<int>(255.0f * std::clamp(alert.alpha, 0.f, 1.f));
	const float offset = std::round(2 * scale);
	const char* data = alert.text.data();
	const char* endAll = data + alert.text.size();
	const char* lineStart = data;
	while (true) {
		const char* lineEnd = lineStart;
		while (lineEnd < endAll && *lineEnd != '\n') ++lineEnd;
		if (lineEnd > lineStart) {
			const float width = font->CalcTextSizeA(size, FLT_MAX, 0, lineStart, lineEnd).x;
			const ImVec2 pos(std::round((screen.x - width) * 0.5f), std::round(y));
			draw->AddText(font, size, ImVec2(pos.x + offset, pos.y + offset), IM_COL32(0, 0, 0, alpha * 3 / 4), lineStart, lineEnd);
			draw->AddText(font, size, pos, IM_COL32(255, 67, 67, alpha), lineStart, lineEnd);
		}
		if (lineEnd == endAll) break;
		lineStart = lineEnd + 1;
		y += lineHeight;
	}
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

std::string render(int width, int height, float mouseX, float mouseY, VkFormat format, long long image, long long& wait, const HudAlert& alert, bool expectGl) {
	if (!g.backendReady || g.glMode != expectGl) return {};
	const bool menu = g.app.isOpenRequested();
	const bool hasAlert = !alert.text.empty() && std::isfinite(alert.alpha) && alert.alpha > 0.f;
	if ((!menu && !hasAlert && !g.app.menu().anyHudVisible() && !g.app.menu().editor.active()) || width <= 0 || height <= 0) {
		g.lastFrameMenu = false;
		return {};
	}
	if (menu && !g.lastFrameMenu) g.lastTime = {};
	g.lastFrameMenu = menu;
	const float scale = hudScale(height);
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
		if (hasAlert) drawAlert(alert, scale, io.DisplaySize);
	}
	ImGui::Render();
	if (g.glMode) opengl::draw();
	else if (!g.vulkan.present(image, width, height, wait)) throw std::runtime_error("Could not submit Vulkan UI");
	auto events = g.app.collectEvents();
	if (menu && !g.app.isOpenRequested()) resetMenu();
	return events;
}

}

std::vector<int> extractDungeonMap(const std::string& json, int width, int height, bool needAtlas) {
	std::lock_guard lock(g.mutex);
	if (!g.backendReady || width <= 0 || height <= 0) return {};
	MenuState state;
	state.panel.load(json);
	if (!state.panel.visible || state.panel.style != "dungeon_map") return {};

	struct RestoreContext {
		ImGuiContext* previous = ImGui::GetCurrentContext();
		~RestoreContext() { ImGui::SetCurrentContext(previous); }
	} restore;

	try {
		const float scale = hudScale(height);
		if (!g.tabContext) {
			g.tabContext = ImGui::CreateContext();
			ImGui::SetCurrentContext(g.tabContext);
			auto& io = ImGui::GetIO();
			io.BackendFlags |= ImGuiBackendFlags_RendererHasTextures;
			io.Fonts->TexMinWidth = 1024;
			io.Fonts->TexMinHeight = 512;
			loadFonts(scale, g.tabRegular, g.tabSemi);
		}
		ImGui::SetCurrentContext(g.tabContext);
		auto& io = ImGui::GetIO();
		io.DisplaySize = {static_cast<float>(width), static_cast<float>(height)};
		ImGui::NewFrame();
		auto* draw = ImGui::GetForegroundDrawList();
		drawHudPanel(state, draw, io.DisplaySize, scale, g.tabRegular, g.tabSemi);
		ImGui::Render();

		auto* atlas = io.Fonts->TexData;
		const int vertices = draw->VtxBuffer.Size;
		const int indices = draw->IdxBuffer.Size;
		if (!atlas || vertices <= 0 || indices <= 0 || indices % 3 != 0) return {};
		const bool upload = needAtlas || atlas->Status != ImTextureStatus_OK;
		const int w = upload ? atlas->Width : 0;
		const int h = upload ? atlas->Height : 0;
		if (upload && (w <= 0 || h <= 0 || atlas->GetSizeInBytes() <= 0 ||
			static_cast<size_t>(atlas->GetSizeInBytes()) != static_cast<size_t>(w) * static_cast<size_t>(h) * sizeof(int))) {
			return {};
		}
		static_assert(sizeof(ImDrawVert) == 5 * sizeof(int));
		std::vector<int> mesh(4 + vertices * 5 + indices + w * h);
		mesh[0] = w;
		mesh[1] = h;
		mesh[2] = vertices;
		mesh[3] = indices;
		auto* data = mesh.data() + 4;
		std::memcpy(data, draw->VtxBuffer.Data, vertices * sizeof(ImDrawVert));
		data += vertices * 5;
		std::copy(draw->IdxBuffer.begin(), draw->IdxBuffer.end(), data);
		if (upload) {
			std::memcpy(data + indices, atlas->GetPixels(), atlas->GetSizeInBytes());
			atlas->SetTexID(1);
			atlas->SetStatus(ImTextureStatus_OK);
		}
		return mesh;
	} catch (...) {
		releaseTabContext();
		throw;
	}
}

void initRenderer(long long instance, long long physicalDevice, long long device, int queueFamily, long long queue, const std::string& fontDir) {
	std::lock_guard lock(g.mutex);
	resetMenu();
	shutdownImGui();
	g.vulkan.reset();
	g.glMode = false;
	g.vulkan.configure(instance, physicalDevice, device, queueFamily, queue);
	g.fontDir = fontDir;
	g.backendReady = true;
}

void initOpenGl(const std::string& fontDir) {
	std::lock_guard lock(g.mutex);
	resetMenu();
	shutdownImGui();
	g.vulkan.reset();
	g.glMode = true;
	g.fontDir = fontDir;
	g.backendReady = true;
}

void shutdownRenderer() {
	std::lock_guard lock(g.mutex);
	resetMenu();
	shutdownImGui();
	g.vulkan.reset();
	g.app = AppUi{};
	g.backendReady = false;
	g.glMode = false;
	g.fontDir.clear();
}

void invalidateSwapchain() {
	std::lock_guard lock(g.mutex);
	if (!g.glMode) g.vulkan.invalidate();
}

void setPanelData(const std::string& json) {
	std::lock_guard lock(g.mutex);
	auto& menu = g.app.menu();
	std::unordered_map<std::string, ImVec2> previousAnchors;
	const bool editing = menu.editor.active();
	if (editing) {
		previousAnchors[menu.panel.id] = menu.panel.anchor;
		for (const auto& extra : menu.extraPanels) previousAnchors[extra.id] = extra.anchor;
	}
	std::vector<HudPanel> nextPanels;
	HudPanel::loadPanels(json, nextPanels);
	if (nextPanels.empty()) {
		menu.panel = HudPanel{};
		menu.extraPanels.clear();
		return;
	}
	menu.panel = std::move(nextPanels.front());
	menu.extraPanels.clear();
	for (std::size_t i = 1; i < nextPanels.size(); ++i) menu.extraPanels.push_back(std::move(nextPanels[i]));
	if (editing) {
		if (auto it = previousAnchors.find(menu.panel.id); it != previousAnchors.end()) menu.panel.anchor = it->second;
		for (auto& extra : menu.extraPanels) {
			if (auto it = previousAnchors.find(extra.id); it != previousAnchors.end()) extra.anchor = it->second;
		}
	}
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
	return render(width, height, mouseX, mouseY, VK_FORMAT_UNDEFINED, 0, unused, alert, true);
}

std::string renderFrame(long long image, int width, int height, int format, float mouseX, float mouseY, long long& wait, const HudAlert& alert) {
	std::lock_guard lock(g.mutex);
	return render(width, height, mouseX, mouseY, static_cast<VkFormat>(format), image, wait, alert, false);
}

}
