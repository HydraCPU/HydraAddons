#include "ui.h"
#include "json.hpp"

#include "glfw_keys.h"
#include <algorithm>
#include <cmath>
#include <cstdio>

using json = nlohmann::json;

namespace hydra {

namespace {

constexpr float kAnimFast = 18.0f;
constexpr float kAnimMedium = 12.0f;

ImU32 rgba(int r, int g, int b, float a) {
	const float clamped = std::clamp(a / 255.0f, 0.0f, 1.0f);
	return IM_COL32(r, g, b, static_cast<int>(clamped * 255.0f + 0.5f));
}

ImU32 mixColor(ImU32 from, ImU32 to, float t) {
	const float k = std::clamp(t, 0.0f, 1.0f);
	const int fr = (from >> IM_COL32_R_SHIFT) & 0xFF;
	const int fg = (from >> IM_COL32_G_SHIFT) & 0xFF;
	const int fb = (from >> IM_COL32_B_SHIFT) & 0xFF;
	const int fa = (from >> IM_COL32_A_SHIFT) & 0xFF;
	const int tr = (to >> IM_COL32_R_SHIFT) & 0xFF;
	const int tg = (to >> IM_COL32_G_SHIFT) & 0xFF;
	const int tb = (to >> IM_COL32_B_SHIFT) & 0xFF;
	const int ta = (to >> IM_COL32_A_SHIFT) & 0xFF;
	return IM_COL32(
		static_cast<int>(fr + (tr - fr) * k),
		static_cast<int>(fg + (tg - fg) * k),
		static_cast<int>(fb + (tb - fb) * k),
		static_cast<int>(fa + (ta - fa) * k)
	);
}

float easeOutCubic(float t) {
	const float c = 1.0f - std::clamp(t, 0.0f, 1.0f);
	return 1.0f - c * c * c;
}

bool inRect(ImVec2 p, ImVec2 min, ImVec2 max) {
	return p.x >= min.x && p.y >= min.y && p.x <= max.x && p.y <= max.y;
}

void drawIcon(ImDrawList* dl, const std::string& name, ImVec2 c, float s, ImU32 col, float th) {
	const float h = s * 0.5f;
	if (name == "swords") {
		dl->AddLine(ImVec2(c.x - h, c.y + h), ImVec2(c.x + h, c.y - h), col, th);
		dl->AddLine(ImVec2(c.x + h, c.y + h), ImVec2(c.x - h, c.y - h), col, th);
		dl->AddLine(ImVec2(c.x - h * 0.85f, c.y - h * 0.35f), ImVec2(c.x - h * 0.35f, c.y - h * 0.85f), col, th);
		dl->AddLine(ImVec2(c.x + h * 0.85f, c.y - h * 0.35f), ImVec2(c.x + h * 0.35f, c.y - h * 0.85f), col, th);
	} else if (name == "eye") {
		dl->AddBezierQuadratic(ImVec2(c.x - h, c.y), ImVec2(c.x, c.y - h * 1.15f), ImVec2(c.x + h, c.y), col, th);
		dl->AddBezierQuadratic(ImVec2(c.x - h, c.y), ImVec2(c.x, c.y + h * 1.15f), ImVec2(c.x + h, c.y), col, th);
		dl->AddCircleFilled(c, s * 0.16f, col, 16);
	} else if (name == "user") {
		dl->AddCircle(ImVec2(c.x, c.y - h * 0.35f), s * 0.22f, col, 20, th);
		dl->AddBezierQuadratic(ImVec2(c.x - h * 0.7f, c.y + h * 0.72f), ImVec2(c.x, c.y - h * 0.05f), ImVec2(c.x + h * 0.7f, c.y + h * 0.72f), col, th);
	} else {
		const float y1 = c.y - h * 0.45f;
		const float y2 = c.y;
		const float y3 = c.y + h * 0.45f;
		dl->AddLine(ImVec2(c.x - h, y1), ImVec2(c.x + h, y1), col, th);
		dl->AddLine(ImVec2(c.x - h, y2), ImVec2(c.x + h, y2), col, th);
		dl->AddLine(ImVec2(c.x - h, y3), ImVec2(c.x + h, y3), col, th);
		dl->AddCircleFilled(ImVec2(c.x - h * 0.25f, y1), s * 0.13f, col, 12);
		dl->AddCircleFilled(ImVec2(c.x + h * 0.3f, y2), s * 0.13f, col, 12);
		dl->AddCircleFilled(ImVec2(c.x - h * 0.05f, y3), s * 0.13f, col, 12);
	}
}

void drawToggle(ImDrawList* dl, ImVec2 min, float k, float progress, float hover, float alpha) {
	const float w = 36.0f * k;
	const float h = 20.0f * k;
	const float radius = h * 0.5f;
	const ImVec2 max(min.x + w, min.y + h);
	const ImU32 track = mixColor(rgba(255, 255, 255, 40 * alpha), rgba(245, 247, 250, 245 * alpha), progress);
	const ImU32 border = rgba(255, 255, 255, (30.0f + 16.0f * hover) * alpha);
	dl->AddRectFilled(min, max, track, radius);
	dl->AddRect(min, max, border, radius, 1.0f, 0);
	const float pad = 2.5f * k;
	const float knobR = radius - pad;
	const float knobX = min.x + pad + knobR + (w - pad * 2.0f - knobR * 2.0f) * progress;
	const ImVec2 knob(knobX, min.y + radius);
	dl->AddCircleFilled(ImVec2(knob.x, knob.y + 1.0f * k), knobR + 0.5f * k, rgba(0, 0, 0, 60 * alpha), 24);
	dl->AddCircleFilled(knob, knobR, mixColor(rgba(236, 239, 243, 255 * alpha), rgba(14, 14, 17, 255 * alpha), progress), 24);
}

float formatDecimals(double step) {
	if (step >= 1.0) return 0;
	if (step >= 0.1) return 1;
	return 2;
}

}

std::string glfwKeyName(int key) {
	switch (key) {
		case 0: return "None";
		case keys::SPACE: return "Space";
		case keys::APOSTROPHE: return "'";
		case keys::COMMA: return ",";
		case keys::MINUS: return "-";
		case keys::PERIOD: return ".";
		case keys::SLASH: return "/";
		case keys::SEMICOLON: return ";";
		case keys::EQUAL: return "=";
		case keys::LEFT_BRACKET: return "[";
		case keys::BACKSLASH: return "\\";
		case keys::RIGHT_BRACKET: return "]";
		case keys::GRAVE_ACCENT: return "`";
		case keys::ESCAPE: return "Escape";
		case keys::ENTER: return "Enter";
		case keys::TAB: return "Tab";
		case keys::BACKSPACE: return "Backspace";
		case keys::INSERT: return "Insert";
		case keys::DELETE_KEY: return "Delete";
		case keys::RIGHT: return "Right";
		case keys::LEFT: return "Left";
		case keys::DOWN: return "Down";
		case keys::UP: return "Up";
		case keys::PAGE_UP: return "Page Up";
		case keys::PAGE_DOWN: return "Page Down";
		case keys::HOME: return "Home";
		case keys::END: return "End";
		case keys::CAPS_LOCK: return "Caps Lock";
		case keys::SCROLL_LOCK: return "Scroll Lock";
		case keys::NUM_LOCK: return "Num Lock";
		case keys::PRINT_SCREEN: return "Print Screen";
		case keys::PAUSE: return "Pause";
		case keys::LEFT_SHIFT: return "Left Shift";
		case keys::LEFT_CONTROL: return "Left Ctrl";
		case keys::LEFT_ALT: return "Left Alt";
		case keys::LEFT_SUPER: return "Left Super";
		case keys::RIGHT_SHIFT: return "Right Shift";
		case keys::RIGHT_CONTROL: return "Right Ctrl";
		case keys::RIGHT_ALT: return "Right Alt";
		case keys::RIGHT_SUPER: return "Right Super";
		case keys::MENU: return "Menu";
		default: break;
	}
	if (key >= keys::F1 && key <= keys::F25) {
		return "F" + std::to_string(key - keys::F1 + 1);
	}
	if (key >= keys::KP_0 && key <= keys::KP_9) {
		return "Num " + std::to_string(key - keys::KP_0);
	}
	if (key >= keys::A && key <= keys::Z) {
		return std::string(1, static_cast<char>('A' + (key - keys::A)));
	}
	if (key >= keys::D0 && key <= keys::D9) {
		return std::string(1, static_cast<char>('0' + (key - keys::D0)));
	}
	return "Key " + std::to_string(key);
}

ModuleUi* AppUi::findModule(const std::string& id) {
	for (auto& module : modules) {
		if (module.id == id) return &module;
	}
	return nullptr;
}

SettingUi* AppUi::findSetting(const std::string& moduleId, const std::string& settingId) {
	ModuleUi* module = findModule(moduleId);
	if (!module) return nullptr;
	for (auto& setting : module->settings) {
		if (setting.id == settingId) return &setting;
	}
	return nullptr;
}

CategoryUi* AppUi::findCategory(const std::string& id) {
	for (auto& category : categories) {
		if (category.id == id) return &category;
	}
	return nullptr;
}

float AppUi::anim(const std::string& key, float target, float speed, float dt) {
	auto it = anims.find(key);
	if (it == anims.end()) {
		it = anims.emplace(key, target).first;
	}
	const float factor = 1.0f - std::exp(-speed * dt);
	it->second += (target - it->second) * factor;
	if (std::abs(it->second - target) < 0.0005f) it->second = target;
	return it->second;
}

void AppUi::requestOpen(bool value) {
	openRequested = value;
	if (!value) {
		openDropdown.clear();
		clearCapturePending();
	}
}

void AppUi::clearCapturePending() {
	captureModule.clear();
	captureSetting.clear();
	captured = false;
}

void AppUi::resetCapture() {
	clearCapturePending();
}

void AppUi::loadSchema(const std::string& text) {
	try {
		const json root = json::parse(text);
		categories.clear();
		modules.clear();
		for (const auto& item : root.value("categories", json::array())) {
			CategoryUi category;
			category.id = item.value("id", "");
			category.name = item.value("name", "");
			category.icon = item.value("icon", "");
			categories.push_back(category);
		}
		for (const auto& item : root.value("modules", json::array())) {
			ModuleUi module;
			module.id = item.value("id", "");
			module.name = item.value("name", "");
			module.description = item.value("description", "");
			module.category = item.value("category", "");
			module.enabled = item.value("enabled", false);
			for (const auto& s : item.value("settings", json::array())) {
				SettingUi setting;
				setting.id = s.value("id", "");
				setting.label = s.value("label", "");
				setting.type = s.value("type", "TOGGLE");
				setting.unit = s.value("unit", "");
				if (setting.type == "TOGGLE") {
					setting.toggle = s.value("value", false);
					setting.value = setting.toggle ? 1.0 : 0.0;
				} else if (setting.type == "SLIDER") {
					setting.value = s.value("value", 0.0);
					setting.min = s.value("min", 0.0);
					setting.max = s.value("max", 1.0);
					setting.step = s.value("step", 0.0);
				} else if (setting.type == "DROPDOWN") {
					setting.value = s.value("value", 0);
					for (const auto& option : s.value("options", json::array())) {
						setting.options.push_back(option.get<std::string>());
					}
				} else if (setting.type == "KEYBIND") {
					setting.key = s.value("value", 0);
					setting.value = setting.key;
				}
				module.settings.push_back(setting);
			}
			const std::string toggleKey = "toggle|" + module.id;
			if (anims.find(toggleKey) == anims.end()) {
				anims[toggleKey] = module.enabled ? 1.0f : 0.0f;
			}
			modules.push_back(module);
		}
		if (categories.empty()) {
			categories.push_back({"COMBAT", "Combat", "swords"});
		}
		if (!findCategory(activeCategory)) {
			activeCategory = categories.front().id;
			for (const auto& module : modules) {
				if (findCategory(module.category)) {
					activeCategory = module.category;
					break;
				}
			}
		}
		if (!openModule.empty() && !findModule(openModule)) {
			openModule.clear();
		}
	} catch (...) {
	}
}

std::string AppUi::collectEvents() {
	std::string out;
	for (const auto& event : events) {
		out += event.type;
		out += '|';
		out += event.moduleId;
		out += '|';
		out += event.settingId;
		out += '|';
		out += event.value;
		out += '\n';
	}
	events.clear();
	return out;
}

bool AppUi::onRawKey(int glfwKey, int action) {
	if (!openRequested) return false;
	if (!captureModule.empty()) {
		if (action == keys::PRESS) {
			if (glfwKey == keys::ESCAPE) {
				clearCapturePending();
			} else {
				capturedKey = glfwKey;
				captured = true;
			}
		}
		return true;
	}
	if (glfwKey == keys::ESCAPE && action == keys::PRESS) {
		requestOpen(false);
		events.push_back({"close", "", "", "1"});
		return true;
	}
	return false;
}

void AppUi::frame(ImDrawList* dl, ImVec2 origin, ImVec2 size, float dt, float openAlpha, float k, ImFont* regular, ImFont* semibold) {
	const float alpha = std::clamp(openAlpha, 0.0f, 1.0f);
	if (alpha <= 0.001f) return;
	heightHint = size.y;
	const float eased = easeOutCubic(alpha);
	const float slideY = (1.0f - eased) * 14.0f * k;

	ImGuiIO& io = ImGui::GetIO();
	const ImVec2 mouse = io.MousePos;
	const bool clickedLeft = io.MouseClicked[0] && !clickConsumed;
	const bool clickedRight = io.MouseClicked[1];
	const bool mouseDown = io.MouseDown[0];
	const bool mouseReleased = io.MouseReleased[0];
	clickConsumed = false;

	dl->AddRectFilled(origin, ImVec2(origin.x + size.x, origin.y + size.y), rgba(0, 0, 0, 130 * alpha));

	const float winW = std::min(920.0f * k, size.x - 60.0f * k);
	const float winH = std::min(580.0f * k, size.y - 60.0f * k);
	const float winX = origin.x + (size.x - winW) * 0.5f;
	const float winY = origin.y + (size.y - winH) * 0.5f + slideY;
	const ImVec2 winMin(winX, winY);
	const ImVec2 winMax(winX + winW, winY + winH);
	const float radius = 14.0f * k;

	for (float layer = 1.0f; layer <= 5.0f; layer += 1.0f) {
		const float spread = layer * 6.0f * k * eased;
		dl->AddRectFilled(
			ImVec2(winMin.x - spread, winMin.y - spread * 0.4f),
			ImVec2(winMax.x + spread, winMax.y + spread * 1.3f),
			rgba(0, 0, 0, 12 * alpha * eased),
			radius + spread
		);
	}
	dl->AddRectFilled(winMin, winMax, rgba(15, 15, 18, 244 * alpha), radius);
	dl->AddRect(winMin, winMax, rgba(255, 255, 255, 26 * alpha), radius, 1.0f, 0);

	const ImU32 textWhite = rgba(246, 247, 250, 255 * alpha);
	const ImU32 textMuted = rgba(255, 255, 255, 140 * alpha);
	const ImU32 textDim = rgba(255, 255, 255, 96 * alpha);
	const ImU32 borderSoft = rgba(255, 255, 255, 18 * alpha);
	const ImU32 borderStrong = rgba(255, 255, 255, 44 * alpha);

	dl->PushClipRect(winMin, winMax, true);

	const float sbW = 150.0f * k;
	dl->AddRectFilled(winMin, ImVec2(winX + sbW, winMax.y), rgba(255, 255, 255, 6 * alpha), radius, ImDrawFlags_RoundCornersLeft);
	dl->AddLine(ImVec2(winX + sbW, winY + radius), ImVec2(winX + sbW, winMax.y - radius), rgba(255, 255, 255, 14 * alpha), 1.0f);

	const float headerCenter = winY + 32.0f * k;
	const float headerBase = winY + 38.0f * k;
	const float subBase = winY + 51.0f * k;
	const float dividerY = winY + 60.0f * k;
	drawIcon(dl, "menu", ImVec2(winX + 22.0f * k, headerCenter), 13.0f * k, textWhite, 1.3f * k);
	dl->AddText(semibold, 14.0f * k, ImVec2(winX + 38.0f * k, headerBase - 11.2f * k), textWhite, "HydraAddons");
	dl->AddText(regular, 8.5f * k, ImVec2(winX + 20.0f * k, subBase - 6.8f * k), textDim, "MOD MENU");
	dl->AddLine(ImVec2(winX + 16.0f * k, dividerY), ImVec2(winX + sbW - 16.0f * k, dividerY), rgba(255, 255, 255, 12 * alpha), 1.0f);

	float categoryY = dividerY + 14.0f * k;
	for (const auto& category : categories) {
		const ImVec2 itemMin(winX + 8.0f * k, categoryY);
		const ImVec2 itemMax(winX + sbW - 8.0f * k, categoryY + 32.0f * k);
		const bool active = category.id == activeCategory;
		const bool hovered = inRect(mouse, itemMin, itemMax);
		const float hoverAnim = anim("cathover|" + category.id, hovered ? 1.0f : 0.0f, kAnimFast, dt);
		const float activeAnim = anim("catactive|" + category.id, active ? 1.0f : 0.0f, kAnimMedium, dt);
		const float bgAlpha = (4.0f + 4.0f * hoverAnim + 8.0f * activeAnim) * alpha;
		if (bgAlpha > 0.5f) {
			dl->AddRectFilled(itemMin, itemMax, rgba(255, 255, 255, bgAlpha), 7.0f * k);
		}
		const ImU32 iconColor = mixColor(textMuted, textWhite, std::max(activeAnim, hoverAnim * 0.6f));
		drawIcon(dl, category.icon, ImVec2(winX + 22.0f * k, categoryY + 16.0f * k), 12.0f * k, iconColor, 1.3f * k);
		const ImU32 labelColor = mixColor(textMuted, textWhite, std::max(activeAnim, hoverAnim * 0.5f));
		dl->AddText(active ? semibold : regular, 12.0f * k, ImVec2(winX + 38.0f * k, categoryY + 9.0f * k), labelColor, category.name.c_str());
		if (clickedLeft && hovered) {
			activeCategory = category.id;
			clickConsumed = true;
		}
		categoryY += 36.0f * k;
	}

	CategoryUi* activeCat = findCategory(activeCategory);
	const float contentX = winX + sbW + 26.0f * k;
	const float contentTop = winY + 20.0f * k;
	const float contentW = std::max(200.0f * k, winW - sbW - 52.0f * k);
	dl->AddText(semibold, 18.0f * k, ImVec2(contentX, headerBase - 14.4f * k), textWhite, activeCat ? activeCat->name.c_str() : "Modules");

	int visibleCount = 0;
	for (const auto& module : modules) {
		if (module.category == activeCategory) visibleCount++;
	}
	char countText[64];
	std::snprintf(countText, sizeof(countText), "%d %s", visibleCount, visibleCount == 1 ? "MODULE" : "MODULES");
	dl->AddText(regular, 9.0f * k, ImVec2(contentX + 1.0f * k, subBase - 7.2f * k), textDim, countText);
	dl->AddLine(
		ImVec2(contentX, dividerY),
		ImVec2(contentX + contentW, dividerY),
		rgba(255, 255, 255, 14 * alpha),
		1.0f
	);

	const float panelW = 320.0f * k;
	const float panelAnim = anim("panel", openModule.empty() ? 0.0f : 1.0f, 16.0f, dt);
	const float panelSlide = (1.0f - easeOutCubic(panelAnim)) * panelW;
	const float panelX0 = winX + winW - panelW + panelSlide;
	const ImVec2 panelMin(panelX0, winY);
	const ImVec2 panelMax(panelX0 + panelW, winY + winH);
	const bool panelInteractive = !openModule.empty() && panelAnim > 0.5f;

	const float cardGap = 10.0f * k;
	const float cardH = 56.0f * k;
	const float rowStep = 64.0f * k;
	const float cardW = std::max(120.0f * k, (contentW - cardGap) * 0.5f);
	const float cardsTop = dividerY + 14.0f * k;
	int cardIndex = 0;
	for (auto& module : modules) {
		if (module.category != activeCategory) continue;
		const int column = cardIndex % 2;
		const int row = cardIndex / 2;
		cardIndex++;
		const ImVec2 cardMin(contentX + column * (cardW + cardGap), cardsTop + row * rowStep);
		const ImVec2 cardMax(cardMin.x + cardW, cardMin.y + cardH);
		const bool hovered = inRect(mouse, cardMin, cardMax);
		const float hoverAnim = anim("modhover|" + module.id, hovered ? 1.0f : 0.0f, kAnimFast, dt);
		const float toggleAnim = anim("toggle|" + module.id, module.enabled ? 1.0f : 0.0f, kAnimFast, dt);
		const ImU32 cardTop = mixColor(rgba(255, 255, 255, 11 * alpha), rgba(255, 255, 255, 20 * alpha), hoverAnim);
		const ImU32 cardBottom = mixColor(rgba(255, 255, 255, 7 * alpha), rgba(255, 255, 255, 14 * alpha), hoverAnim);
		dl->AddRectFilledMultiColor(cardMin, cardMax, cardTop, cardTop, cardBottom, cardBottom);
		dl->AddRect(cardMin, cardMax, mixColor(borderSoft, borderStrong, hoverAnim), 8.0f * k, 1.0f, 0);
		dl->AddText(semibold, 12.5f * k, ImVec2(cardMin.x + 14.0f * k, cardMin.y + 10.0f * k), textWhite, module.name.c_str());

		const float toggleW = 36.0f * k;
		const float toggleH = 20.0f * k;
		const ImVec2 toggleMin(cardMax.x - 14.0f * k - toggleW, cardMin.y + (cardH - toggleH) * 0.5f);
		const ImVec2 toggleMax(toggleMin.x + toggleW, toggleMin.y + toggleH);
		dl->AddText(
			regular, 10.5f * k,
			ImVec2(cardMin.x + 14.0f * k, cardMin.y + 29.0f * k),
			mixColor(textMuted, rgba(255, 255, 255, 175 * alpha), hoverAnim),
			module.description.c_str(),
			nullptr,
			cardW - 48.0f * k
		);
		const bool toggleHovered = inRect(mouse, toggleMin, toggleMax);
		const float toggleHover = anim("togglehover|" + module.id, toggleHovered ? 1.0f : 0.0f, kAnimFast, dt);
		drawToggle(dl, toggleMin, k, toggleAnim, toggleHover, alpha);

		if (hovered || toggleHovered) {
			if (clickedLeft) {
				if (panelInteractive && !inRect(mouse, panelMin, panelMax)) {
					openModule.clear();
					openDropdown.clear();
				} else {
					module.enabled = !module.enabled;
					events.push_back({"toggle", module.id, "", module.enabled ? "1" : "0"});
				}
				clickConsumed = true;
			} else if (clickedRight && !module.settings.empty()) {
				openModule = module.id;
				openDropdown.clear();
				panelScroll = 0.0f;
				panelScrollTarget = 0.0f;
				clickConsumed = true;
			}
		}
	}

	if (!openModule.empty() || panelAnim > 0.002f) {
		for (float layer = 1.0f; layer <= 4.0f; layer += 1.0f) {
			const float spread = layer * 8.0f * k * panelAnim;
			dl->AddRectFilled(
				ImVec2(panelMin.x - spread, panelMin.y),
				ImVec2(panelMin.x, panelMax.y),
				rgba(0, 0, 0, 16 * alpha * panelAnim),
				0.0f, ImDrawFlags_RoundCornersLeft
			);
		}
		dl->AddRectFilledMultiColor(
			panelMin, panelMax,
			rgba(24, 24, 28, 250 * alpha),
			rgba(24, 24, 28, 250 * alpha),
			rgba(15, 15, 18, 252 * alpha),
			rgba(15, 15, 18, 252 * alpha)
		);
		dl->AddRect(panelMin, panelMax, rgba(255, 255, 255, 24 * alpha), radius, 1.0f, ImDrawFlags_RoundCornersLeft);

		ModuleUi* module = findModule(openModule);
		if (!module) {
			openModule.clear();
		} else {
			const float padX = 20.0f * k;
			dl->AddText(semibold, 16.0f * k, ImVec2(panelMin.x + padX, headerBase - 12.8f * k), textWhite, module->name.c_str());

			const ImVec2 closeCenter(panelMax.x - 26.0f * k, headerCenter);
			const float closeR = 9.0f * k;
			const bool closeHovered = std::hypot(mouse.x - closeCenter.x, mouse.y - closeCenter.y) <= closeR + 4.0f * k;
			const float closeHover = anim("closehover", closeHovered ? 1.0f : 0.0f, kAnimFast, dt);
			if (closeHover > 0.01f) {
				dl->AddCircleFilled(closeCenter, closeR + 3.0f * k, rgba(255, 255, 255, 22 * closeHover * alpha * panelAnim), 24);
			}
			const float cross = 3.6f * k;
			const ImU32 crossColor = mixColor(textMuted, textWhite, closeHover);
			dl->AddLine(ImVec2(closeCenter.x - cross, closeCenter.y - cross), ImVec2(closeCenter.x + cross, closeCenter.y + cross), crossColor, 1.5f * k);
			dl->AddLine(ImVec2(closeCenter.x + cross, closeCenter.y - cross), ImVec2(closeCenter.x - cross, closeCenter.y + cross), crossColor, 1.5f * k);
			if (clickedLeft && closeHovered) {
				openModule.clear();
				openDropdown.clear();
				clearCapturePending();
				clickConsumed = true;
			}

			dl->PushClipRect(ImVec2(panelMin.x, headerCenter + 6.0f * k), ImVec2(panelMax.x, dividerY - 3.0f * k), true);
			dl->AddText(
				regular, 11.0f * k,
				ImVec2(panelMin.x + padX, subBase - 8.8f * k),
				textMuted,
				module->description.c_str(),
				nullptr,
				panelW - padX * 2.0f
			);
			dl->PopClipRect();
			dl->AddLine(ImVec2(panelMin.x + padX, dividerY), ImVec2(panelMax.x - padX, dividerY), rgba(255, 255, 255, 16 * alpha), 1.0f);

			const float listTop = dividerY + 10.0f * k;
			const float listBottom = panelMax.y - 14.0f * k;
			const float listHeight = std::max(1.0f, listBottom - listTop);
			const float sx = panelMin.x + padX;
			const float sw = panelW - padX * 2.0f;

			dl->PushClipRect(ImVec2(panelMin.x, listTop), ImVec2(panelMax.x, listBottom), true);

			float totalHeight = 0.0f;
			for (auto& setting : module->settings) {
				const float rowBase = setting.type == "TOGGLE" ? 46.0f * k
					: setting.type == "SLIDER" ? 62.0f * k
					: setting.type == "KEYBIND" ? 62.0f * k
					: 74.0f * k;
				totalHeight += rowBase;
				if (setting.type == "DROPDOWN" && openDropdown == module->id + "\x1f" + setting.id) {
					totalHeight += setting.options.size() * 28.0f * k;
				}
			}
			totalHeight += 10.0f * k;

			if (inRect(mouse, ImVec2(panelMin.x, listTop), ImVec2(panelMax.x, listBottom)) && io.MouseWheel != 0.0f) {
				panelScrollTarget -= io.MouseWheel * 50.0f * k;
			}
			const float maxScroll = std::max(0.0f, totalHeight - listHeight);
			panelScrollTarget = std::clamp(panelScrollTarget, 0.0f, maxScroll);
			panelScroll += (panelScrollTarget - panelScroll) * (1.0f - std::exp(-18.0f * dt));

			if (captured && !captureModule.empty()) {
				SettingUi* target = findSetting(captureModule, captureSetting);
				if (target) {
					target->key = capturedKey;
					target->value = capturedKey;
					events.push_back({"value", captureModule, captureSetting, std::to_string(capturedKey)});
				}
				captured = false;
				captureModule.clear();
				captureSetting.clear();
			}

			float sy = listTop + 6.0f * k - panelScroll;
			for (auto& setting : module->settings) {
				const bool rowVisible = sy + 80.0f * k >= listTop && sy <= listBottom;
				const std::string toggleKey = module->id + "|" + setting.id;

				if (setting.type == "TOGGLE") {
					const float rowH = 46.0f * k;
					if (rowVisible) {
						dl->AddText(regular, 12.0f * k, ImVec2(sx, sy + 14.0f * k), textWhite, setting.label.c_str());
						const float tw = 36.0f * k;
						const float th = 20.0f * k;
						const ImVec2 tMin(sx + sw - tw, sy + (rowH - th) * 0.5f);
						const ImVec2 tMax(tMin.x + tw, tMin.y + th);
						const bool tHovered = inRect(mouse, tMin, tMax);
						const float tHover = anim("sethover|" + toggleKey, tHovered ? 1.0f : 0.0f, kAnimFast, dt);
						const float tAnim = anim("settoggle|" + toggleKey, setting.toggle ? 1.0f : 0.0f, kAnimFast, dt);
						drawToggle(dl, tMin, k, tAnim, tHover, alpha);
						if (clickedLeft && tHovered && !clickConsumed) {
							setting.toggle = !setting.toggle;
							setting.value = setting.toggle ? 1.0 : 0.0;
							events.push_back({"value", module->id, setting.id, setting.toggle ? "true" : "false"});
							clickConsumed = true;
						}
					}
					sy += rowH;
				} else if (setting.type == "SLIDER") {
					const float rowH = 62.0f * k;
					if (rowVisible) {
						char valueText[64];
						const int decimals = static_cast<int>(formatDecimals(setting.step));
						std::snprintf(valueText, sizeof(valueText), "%.*f%s%s", decimals, setting.value, setting.unit.empty() ? "" : " ", setting.unit.c_str());
						dl->AddText(regular, 11.5f * k, ImVec2(sx, sy + 4.0f * k), textWhite, setting.label.c_str());
						const float valueW = regular->CalcTextSizeA(11.5f * k, FLT_MAX, 0.0f, valueText).x;
						dl->AddText(regular, 11.5f * k, ImVec2(sx + sw - valueW, sy + 4.0f * k), textMuted, valueText);

						const float trackY = sy + 32.0f * k;
						const float trackH = 5.0f * k;
						const ImVec2 trackMin(sx, trackY);
						const ImVec2 trackMax(sx + sw, trackY + trackH);
						const bool dragging = draggingSlider && dragModule == module->id && dragSetting == setting.id;
						const ImVec2 hitMin(sx - 8.0f * k, trackY - 10.0f * k);
						const ImVec2 hitMax(sx + sw + 8.0f * k, trackY + trackH + 10.0f * k);
						const bool hovered = inRect(mouse, hitMin, hitMax);
						const float hoverAnim = anim("sliderhover|" + toggleKey, (hovered || dragging) ? 1.0f : 0.0f, kAnimFast, dt);

						if (clickedLeft && hovered && !clickConsumed) {
							draggingSlider = true;
							dragModule = module->id;
							dragSetting = setting.id;
							clickConsumed = true;
						}
						const bool activeDrag = draggingSlider && dragModule == module->id && dragSetting == setting.id;
						if (activeDrag && (mouseDown || mouseReleased)) {
							const double frac = std::clamp((mouse.x - trackMin.x) / std::max(1.0f, sw), 0.0f, 1.0f);
							double raw = setting.min + frac * (setting.max - setting.min);
							if (setting.step > 0.0) {
								raw = std::round((raw - setting.min) / setting.step) * setting.step + setting.min;
							}
							raw = std::round(raw * 1000000.0) / 1000000.0;
							raw = std::clamp(raw, setting.min, setting.max);
							if (raw != setting.value) {
								setting.value = raw;
								char rawText[64];
								std::snprintf(rawText, sizeof(rawText), "%.6f", raw);
								events.push_back({"value", module->id, setting.id, rawText});
							}
						}

						const double span = setting.max - setting.min;
						const float frac = span > 0.0 ? static_cast<float>((setting.value - setting.min) / span) : 0.0f;
						const float fillX = trackMin.x + sw * std::clamp(frac, 0.0f, 1.0f);
						dl->AddRectFilled(trackMin, trackMax, rgba(255, 255, 255, 26 * alpha), trackH * 0.5f);
						if (fillX > trackMin.x + 1.0f) {
							dl->AddRectFilled(trackMin, ImVec2(fillX, trackMax.y), rgba(246, 247, 250, 235 * alpha), trackH * 0.5f);
						}
						const float thumbR = (5.5f + 1.5f * hoverAnim) * k;
						dl->AddCircleFilled(ImVec2(fillX, trackY + trackH * 0.5f), thumbR + 2.0f * k, rgba(0, 0, 0, 50 * alpha), 24);
						dl->AddCircleFilled(ImVec2(fillX, trackY + trackH * 0.5f), thumbR, textWhite, 24);
					}
					sy += rowH;
				} else if (setting.type == "DROPDOWN") {
					const float rowH = 74.0f * k;
					const std::string ddKey = module->id + "\x1f" + setting.id;
					const bool isOpen = openDropdown == ddKey;
					if (rowVisible) {
						dl->AddText(regular, 11.5f * k, ImVec2(sx, sy + 2.0f * k), textMuted, setting.label.c_str());
						const ImVec2 fieldMin(sx, sy + 20.0f * k);
						const ImVec2 fieldMax(sx + sw, sy + 48.0f * k);
						const bool hovered = inRect(mouse, fieldMin, fieldMax);
						const float hoverAnim = anim("ddhover|" + toggleKey, hovered ? 1.0f : 0.0f, kAnimFast, dt);
						const float ddAnim = anim("dd|" + ddKey, isOpen ? 1.0f : 0.0f, kAnimMedium, dt);
						dl->AddRectFilled(fieldMin, fieldMax, mixColor(rgba(255, 255, 255, 14 * alpha), rgba(255, 255, 255, 22 * alpha), hoverAnim), 7.0f * k);
						dl->AddRect(fieldMin, fieldMax, mixColor(borderSoft, borderStrong, std::max(hoverAnim, ddAnim)), 7.0f * k, 1.0f, 0);
						const int index = std::clamp(static_cast<int>(setting.value), 0, std::max(0, static_cast<int>(setting.options.size()) - 1));
						const std::string current = setting.options.empty() ? "" : setting.options[index];
						dl->AddText(regular, 11.5f * k, ImVec2(fieldMin.x + 10.0f * k, fieldMin.y + 9.0f * k), textWhite, current.c_str());

						const ImVec2 chevCenter(fieldMax.x - 15.0f * k, (fieldMin.y + fieldMax.y) * 0.5f);
						const float chevOff = (ddAnim - 0.5f) * 3.0f * k;
						dl->AddLine(ImVec2(chevCenter.x - 3.5f * k, chevCenter.y - 1.5f * k + chevOff), ImVec2(chevCenter.x, chevCenter.y + 2.0f * k + chevOff), textMuted, 1.4f * k);
						dl->AddLine(ImVec2(chevCenter.x + 3.5f * k, chevCenter.y - 1.5f * k + chevOff), ImVec2(chevCenter.x, chevCenter.y + 2.0f * k + chevOff), textMuted, 1.4f * k);

						if (clickedLeft && hovered && !clickConsumed) {
							openDropdown = isOpen ? "" : ddKey;
							clickConsumed = true;
						}

						if (ddAnim > 0.01f && !setting.options.empty()) {
							const float optionsH = setting.options.size() * 28.0f * k * easeOutCubic(ddAnim);
							const ImVec2 listMin(fieldMin.x, fieldMax.y + 4.0f * k);
							const ImVec2 listMax(fieldMax.x, listMin.y + optionsH);
							dl->PushClipRect(listMin, listMax, true);
							dl->AddRectFilled(listMin, listMax, rgba(28, 28, 33, 250 * alpha), 7.0f * k);
							dl->AddRect(listMin, listMax, rgba(255, 255, 255, 28 * alpha), 7.0f * k, 1.0f, 0);
							for (size_t i = 0; i < setting.options.size(); ++i) {
								const float oy0 = listMin.y + i * 28.0f * k;
								const ImVec2 optMin(listMin.x + 4.0f * k, oy0 + 2.0f * k);
								const ImVec2 optMax(listMax.x - 4.0f * k, oy0 + 26.0f * k);
								const bool optHovered = inRect(mouse, optMin, optMax) && isOpen;
								const float optHover = anim("ddopt|" + toggleKey + "|" + std::to_string(i), optHovered ? 1.0f : 0.0f, kAnimFast, dt);
								if (optHover > 0.01f) {
									dl->AddRectFilled(optMin, optMax, rgba(255, 255, 255, 6.0f * optHover * alpha), 5.0f * k);
								}
								const bool selected = static_cast<int>(i) == index;
								const ImU32 optColor = selected ? textWhite : mixColor(textMuted, textWhite, optHover);
								dl->AddText(selected ? semibold : regular, 11.5f * k, ImVec2(optMin.x + 8.0f * k, oy0 + 7.0f * k), optColor, setting.options[i].c_str());
								if (clickedLeft && optHovered && !clickConsumed) {
									setting.value = static_cast<double>(i);
									events.push_back({"value", module->id, setting.id, std::to_string(i)});
									openDropdown.clear();
									clickConsumed = true;
								}
							}
							dl->PopClipRect();
						}
					}
					sy += rowH;
					if (isOpen) sy += setting.options.size() * 28.0f * k;
				} else if (setting.type == "KEYBIND") {
					const float rowH = 62.0f * k;
					if (rowVisible) {
						dl->AddText(regular, 11.5f * k, ImVec2(sx, sy + 2.0f * k), textMuted, setting.label.c_str());
						const ImVec2 boxMin(sx, sy + 20.0f * k);
						const ImVec2 boxMax(sx + sw, sy + 48.0f * k);
						const bool hovered = inRect(mouse, boxMin, boxMax);
						const bool listening = captureModule == module->id && captureSetting == setting.id;
						const float hoverAnim = anim("kbhover|" + toggleKey, hovered ? 1.0f : 0.0f, kAnimFast, dt);
						const float pulse = listening ? 0.5f + 0.5f * std::sin(static_cast<float>(ImGui::GetTime()) * 6.0f) : 0.0f;
						dl->AddRectFilled(boxMin, boxMax, rgba(255, 255, 255, (14.0f + 8.0f * hoverAnim) * alpha), 7.0f * k);
						const ImU32 boxBorder = listening
							? rgba(255, 255, 255, (110.0f + 120.0f * pulse) * alpha)
							: mixColor(borderSoft, borderStrong, hoverAnim);
						dl->AddRect(boxMin, boxMax, boxBorder, 7.0f * k, listening ? 1.5f : 1.0f, 0);
						const std::string label = listening ? "Press a key..." : glfwKeyName(setting.key);
						dl->AddText(regular, 11.5f * k, ImVec2(boxMin.x + 10.0f * k, boxMin.y + 9.0f * k), listening ? textMuted : textWhite, label.c_str());
						if (clickedLeft && hovered && !clickConsumed) {
							captureModule = module->id;
							captureSetting = setting.id;
							captured = false;
							clickConsumed = true;
						}
					}
					sy += rowH;
				}
			}
			dl->PopClipRect();

			if (maxScroll > 0.5f) {
				const float trackX = panelMax.x - 8.0f * k;
				const float trackTop = listTop + 4.0f * k;
				const float trackBottom = listBottom - 4.0f * k;
				const float trackH = trackBottom - trackTop;
				const float thumbH = std::max(24.0f * k, trackH * (listHeight / totalHeight));
				const float thumbY = trackTop + (trackH - thumbH) * (panelScroll / maxScroll);
				dl->AddRectFilled(ImVec2(trackX, trackTop), ImVec2(trackX + 3.0f * k, trackBottom), rgba(255, 255, 255, 18 * alpha), 2.0f * k);
				dl->AddRectFilled(ImVec2(trackX, thumbY), ImVec2(trackX + 3.0f * k, thumbY + thumbH), rgba(255, 255, 255, 120 * alpha), 2.0f * k);
			}

			if (panelInteractive && clickedLeft && !inRect(mouse, panelMin, panelMax)) {
				openModule.clear();
				openDropdown.clear();
				clearCapturePending();
				clickConsumed = true;
			}
		}
	}

	dl->PopClipRect();

	if (mouseReleased && draggingSlider) {
		draggingSlider = false;
		dragModule.clear();
		dragSetting.clear();
	}
}

}
