#include "ui_layout.h"
#include "glfw_keys.h"
#include "json.hpp"
#include <algorithm>
#include <cmath>
#include <cstdio>

namespace hydra {

ModuleUi* MenuState::findModule(const std::string& id) {
	for (auto& module : modules) {
		if (module.id == id) return &module;
	}
	return nullptr;
}

SettingUi* MenuState::findSetting(const std::string& moduleId, const std::string& settingId) {
	ModuleUi* module = findModule(moduleId);
	if (!module) return nullptr;
	for (auto& setting : module->settings) {
		if (setting.id == settingId) return &setting;
	}
	return nullptr;
}

CategoryUi* MenuState::findCategory(const std::string& id) {
	for (auto& category : categories) {
		if (category.id == id) return &category;
	}
	return nullptr;
}

float MenuState::anim(const std::string& key, float target, float speed, float deltaTime) {
	auto it = anims.find(key);
	if (it == anims.end()) {
		it = anims.emplace(key, target).first;
	}
	const float factor = 1.0f - std::exp(-speed * deltaTime);
	it->second += (target - it->second) * factor;
	if (std::abs(it->second - target) < 0.0005f) it->second = target;
	return it->second;
}

void MenuState::setPanel(const std::string& id) {
	openModule = id;
	openDropdown.clear();
	cancelInput();
	if (id.empty()) return;
	displayedModule = id;
	panelScroll = 0.0f;
	panelScrollTarget = 0.0f;
}

void MenuState::toggle(ModuleUi& module) {
	if (module.settingsOnly) return;
	module.enabled = !module.enabled;
	events.push_back({"toggle", module.id, "", module.enabled ? "1" : "0"});
}

void MenuState::clearConfigUi() {
	creatingConfig = false;
	configPickMode = false;
	configNameBuf[0] = 0;
	focusConfigInput = false;
	renamingConfig.clear();
	renameBuf[0] = 0;
	focusRenameInput = false;
	confirmDeleteConfig.clear();
	configError.clear();
}

void MenuState::selectCategory(const CategoryUi& category) {
	search.reset();
	clearConfigUi();
	if (!activeSection.empty()) lastSections[activeCategory] = activeSection;
	activeCategory = category.id;
	const auto saved = lastSections.find(activeCategory);
	activeSection = saved == lastSections.end() ? "" : saved->second;
	if (!currentSection(category)) {
		activeSection = category.sections.empty() ? "" : category.sections.front().id;
	}
	modulesScroll = 0.0f;
	modulesScrollTarget = 0.0f;
	setPanel("");
}

const SectionUi* MenuState::currentSection(const CategoryUi& category) const {
	for (const auto& section : category.sections) {
		if (section.id == activeSection) return &section;
	}
	return nullptr;
}

bool MenuState::matchesSection(const ModuleUi& module) const {
	if (search.filtering()) {
		if (!search.matches(module)) return false;
		if (module.section.empty()) return true;
		for (const auto& category : categories) {
			if (category.id != module.category) continue;
			for (const auto& section : category.sections)
				if (section.id == module.section) return true;
		}
		return false;
	}
	return module.category == activeCategory && module.section == activeSection;
}

void MenuState::requestOpen(bool value) {
	openRequested = value;
	if (!value) {
		search.reset();
		clearConfigUi();
		copiedConfig.clear();
		copiedTimer = 0.0f;
		configNoticeTimer = 0.0f;
		openDropdown.clear();
		cancelInput();
	}
}

void MenuState::cancelInput() {
	editor = {};
	draggingSlider = false;
	chooseThumb = false;
	dragModule.clear();
	dragSetting.clear();
	clearCapturePending();
}

void MenuState::clearCapturePending() {
	captureModule.clear();
	captureSetting.clear();
	bindVisual.clear();
	bindPhase = 0.0f;
	pendingAlt = 0;
}

std::string MenuState::collectEvents() {
	if (events.empty()) return {};
	auto payload = nlohmann::json::array();
	for (const auto& event : events) {
		auto fields = nlohmann::json::array({event.type, event.moduleId, event.settingId, event.value});
		if (event.extraValue) fields.push_back(*event.extraValue);
		payload.push_back(std::move(fields));
	}
	auto out = payload.dump(-1, ' ', true);
	events.clear();
	return out;
}

void MenuState::setModuleBinding(ModuleUi& module, int key, bool hold) {
	if (module.bindKey != key) module.bindConflict.clear();
	module.bindKey = key;
	if (!module.menuKey.empty()) {
		events.push_back({"value", module.id, module.menuKey, std::to_string(key)});
		return;
	}
	module.holdBind = module.supportsHoldBind && hold;
	events.push_back({"bind", module.id, module.holdBind ? "1" : "0", std::to_string(key)});
}

void MenuState::applyBinding(int key) {
	if (captureSetting.empty()) {
		auto* module = findModule(captureModule);
		if (module && module->canBind()) setModuleBinding(*module, key, module->holdBind);
	} else if (auto* target = findSetting(captureModule, captureSetting)) {
		target->key = key;
		target->value = key;
		events.push_back({"value", captureModule, captureSetting, std::to_string(key)});
	}
	clearCapturePending();
}

bool MenuState::onRawKey(int glfwKey, int action, bool searchShortcut) {
	if (!openRequested) return false;
	if (editor.active()) {
		if (glfwKey == keys::ESCAPE && action == keys::PRESS) editor = {};
		return true;
	}
	if (!captureModule.empty()) {
		if (action == keys::RELEASE && pendingAlt != 0 && glfwKey == pendingAlt) {
			applyBinding(glfwKey);
		} else if (action == keys::PRESS && glfwKey > 0) {
			if (pendingAlt != 0) clearCapturePending();
			else if (glfwKey == keys::LEFT_ALT || glfwKey == keys::RIGHT_ALT) pendingAlt = glfwKey;
			else applyBinding(glfwKey == keys::ESCAPE ? 0 : glfwKey);
		}
		return true;
	}
	if (action != keys::PRESS || glfwKey <= 0) return false;
	const bool escape = glfwKey == keys::ESCAPE;
	if (escape && (editingConfigInput() || !confirmDeleteConfig.empty())) {
		clearConfigUi();
		return true;
	}
	const bool shortcut = !searchShortcut && !search.focused && !editingConfigInput() &&
		std::any_of(modules.begin(), modules.end(), [glfwKey](const ModuleUi& module) {
			return !module.menuKey.empty() && module.bindKey == glfwKey;
		});
	if (escape || shortcut) {
		if (escape && (search.focused || search.text[0])) {
			search.reset();
			setPanel("");
			return true;
		}
		requestOpen(false);
		events.push_back({"close", "", "", "1"});
		return true;
	}
	return false;
}

void AppUi::frame(ImDrawList* drawList, ImVec2 origin, ImVec2 size, float deltaTime, float openAlpha, float scale,
				  ImFont* regular, ImFont* semibold) {
	if (state.editor.active()) {
		drawHudPanel(state, drawList, size, scale, regular, semibold);
		return;
	}
	const float alpha = std::clamp(openAlpha, 0.0f, 1.0f);
	if (alpha <= 0.001f || !state.findCategory(state.activeCategory)) return;
	scale = std::min({scale, size.x / 940.0f, size.y / 560.0f});
	const float eased = easeOutCubic(alpha);
	const float slideY = (1.0f - eased) * 14.0f * scale;
	drawList->AddRectFilled(origin, ImVec2(origin.x + size.x, origin.y + size.y), rgba(0, 0, 0, 130 * alpha));

	const float winW = std::min(920.0f * scale, size.x - 60.0f * scale);
	const float winH = std::min(580.0f * scale, size.y - 60.0f * scale);
	const float winX = origin.x + (size.x - winW) * 0.5f;
	const float winY = origin.y + (size.y - winH) * 0.5f + slideY;
	const ImVec2 winMin(winX, winY);
	const ImVec2 winMax(winX + winW, winY + winH);
	const float radius = 14.0f * scale;

	const float spread = 3.0f * scale * eased;
	drawList->AddRectFilled(ImVec2(winMin.x - spread, winMin.y - spread), ImVec2(winMax.x + spread, winMax.y + spread),
							rgba(0, 0, 0, 12 * alpha), radius + spread);
	drawList->AddRectFilled(winMin, winMax, rgba(15, 15, 18, 244 * alpha), radius);
	drawList->PushClipRect(winMin, winMax, true);

	MenuFrame frame(state, drawList, regular, semibold, scale, deltaTime, alpha, winMin, winMax);
	if (frame.clickedLeft || frame.clickedRight || frame.clickedMiddle) state.clearCapturePending();
	const bool capturing = !state.captureModule.empty() && state.captureSetting.empty();
	if (capturing && state.bindVisual != state.captureModule) {
		state.bindVisual = state.captureModule;
		state.bindPhase = 0.0f;
	}
	const float bindDirection = capturing ? 1.0f : -1.0f;
	state.bindPhase = std::clamp(state.bindPhase + bindDirection * deltaTime / 0.175f, 0.0f, 1.0f);
	drawSidebar(frame);
	if (state.copiedTimer > 0.0f) {
		state.copiedTimer = std::max(0.0f, state.copiedTimer - deltaTime);
		if (state.copiedTimer == 0.0f) state.copiedConfig.clear();
	}
	if (state.configNoticeTimer > 0.0f) {
		state.configNoticeTimer = std::max(0.0f, state.configNoticeTimer - deltaTime);
		if (state.configNoticeTimer == 0.0f) state.configNotice.clear();
	}
	const PanelLayout panel(frame);
	if (state.activeCategory == "CONFIGS" && !state.search.filtering()) {
		drawConfigs(frame);
	} else {
		drawModules(frame, panel);
		drawPanel(frame, panel);
	}
	if (frame.clickedMiddle && !frame.clickConsumed && state.captureModule.empty()) {
		state.onRawKey(keys::mouseKey(ImGuiMouseButton_Middle), keys::PRESS);
	}
	drawList->PopClipRect();
	drawList->AddRect(winMin, winMax, rgba(255, 255, 255, 26 * alpha), radius);
	if ((frame.mouseReleased || !frame.mouseDown) && state.draggingSlider) {
		state.draggingSlider = false;
		state.dragModule.clear();
		state.dragSetting.clear();
	}
}
}
