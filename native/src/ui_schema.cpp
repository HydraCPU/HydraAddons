#include "ui.h"
#include "json.hpp"
#include <algorithm>
#include <cmath>

namespace hydra {

using json = nlohmann::json;

static HudPanel parsePanel(const nlohmann::ordered_json& data) {
	HudPanel next;
	next.id = data.value("id", std::string{"slayer_info"});
	next.style = data.value("style", std::string{"card"});
	next.visible = data.at("visible").get<bool>();
	next.background = data.at("background").get<bool>();
	const float ax = data.at("x").get<int>() / 10000.f;
	const float ay = data.at("y").get<int>() / 10000.f;
	next.anchor = {std::isfinite(ax) ? std::clamp(ax, 0.f, 1.f) : 0.f,
				   std::isfinite(ay) ? std::clamp(ay, 0.f, 1.f) : 0.f};
	if (next.style == "compact") {
		if (data.contains("lines")) {
			for (const auto& line : data.at("lines")) next.lines.push_back(line.get<std::string>());
		}
	} else {
		next.title = data.at("title").get<std::string>();
		next.status = data.at("status").get<std::string>();
		for (const auto& [key, value] : data.at("rows").items()) next.rows.push_back({key, value.get<std::string>()});
	}
	return next;
}

void HudPanel::load(const std::string& text) {
	const auto data = nlohmann::ordered_json::parse(text);
	*this = parsePanel(data);
}

void HudPanel::loadPanels(const std::string& text, std::vector<HudPanel>& out) {
	const auto data = nlohmann::ordered_json::parse(text);
	std::vector<HudPanel> next;
	if (data.contains("panels") && data.at("panels").is_array()) {
		for (const auto& entry : data.at("panels")) next.push_back(parsePanel(entry));
	} else {
		next.push_back(parsePanel(data));
	}
	out.swap(next);
}

static SettingUi readSetting(const json& s) {
	SettingUi setting;
	setting.id = s.value("id", "");
	setting.label = s.value("label", "");
	setting.type = s.value("type", "TOGGLE");
	setting.unit = s.value("unit", "");
	if (setting.type == "TOGGLE") {
		setting.toggle = s.value("value", false);
		setting.value = setting.toggle ? 1.0 : 0.0;
	} else if (setting.type == "SLIDER" || setting.type == "RANGE") {
		setting.min = s.value("min", 0.0);
		setting.max = s.value("max", 1.0);
		if (!std::isfinite(setting.min)) setting.min = 0.0;
		if (!std::isfinite(setting.max)) setting.max = setting.min + 1.0;
		if (setting.max < setting.min) std::swap(setting.min, setting.max);
		setting.step = s.value("step", 0.0);
		if (!std::isfinite(setting.step) || setting.step < 0.0) setting.step = 0.0;
		setting.value = s.value("value", setting.min);
		if (!std::isfinite(setting.value)) setting.value = setting.min;
		setting.value = std::clamp(setting.value, setting.min, setting.max);
		setting.upper = s.value("upper", setting.value);
		if (!std::isfinite(setting.upper)) setting.upper = setting.value;
		setting.upper = std::clamp(setting.upper, setting.value, setting.max);
		setting.quadratic = s.value("quadratic", false);
	} else if (setting.type == "COLOR") {
		setting.value = static_cast<double>(s.value("value", 0xFFFFFF) & 0xFFFFFF);
	} else if (setting.type == "DROPDOWN") {
		for (const auto& option : s.value("options", json::array())) {
			setting.options.push_back(option.get<std::string>());
		}
		const int maxIndex = setting.options.empty() ? 0 : static_cast<int>(setting.options.size()) - 1;
		setting.value = static_cast<double>(std::clamp(s.value("value", 0), 0, maxIndex));
	} else if (setting.type == "KEYBIND") {
		setting.key = s.value("value", 0);
		setting.value = setting.key;
	}
	return setting;
}

static ModuleUi readModule(const json& item) {
	ModuleUi module;
	module.id = item.value("id", "");
	module.name = item.value("name", "");
	module.description = item.value("description", "");
	module.category = item.value("category", "");
	module.section = item.value("section", "");
	module.settingsOnly = item.value("settingsOnly", false);
	module.menuKey = item.value("menuKey", "");
	module.bindKey = item.value("bindKey", 0);
	module.bindConflict = item.value("bindConflict", "");
	module.supportsHoldBind = !module.settingsOnly && module.menuKey.empty() && item.value("supportsHoldBind", false);
	module.holdBind = module.supportsHoldBind && item.value("holdBind", false);
	module.enabled = item.value("enabled", false);
	for (const auto& s : item.value("settings", json::array())) {
		auto setting = readSetting(s);
		if (!module.menuKey.empty() && setting.id == module.menuKey) module.bindKey = setting.key;
		else module.settings.push_back(std::move(setting));
	}
	return module;
}

void MenuState::loadSchema(const std::string& text) {
	const json root = json::parse(text);
	std::vector<CategoryUi> nextCategories;
	std::vector<ModuleUi> nextModules;
	for (const auto& item : root.value("categories", json::array())) {
		CategoryUi category;
		category.id = item.value("id", "");
		category.name = item.value("name", "");
		category.icon = item.value("icon", "");
		for (const auto& section : item.value("sections", json::array())) {
			category.sections.push_back({section.at("id").get<std::string>(), section.at("name").get<std::string>()});
		}
		nextCategories.push_back(std::move(category));
	}

	for (const auto& item : root.value("modules", json::array())) {
		nextModules.push_back(readModule(item));
	}
	categories.swap(nextCategories);
	modules.swap(nextModules);
	std::vector<std::string> nextConfigs;
	for (const auto& entry : root.value("configs", json::array())) {
		if (entry.is_string()) nextConfigs.push_back(entry.get<std::string>());
	}
	configs.swap(nextConfigs);
	if (root.contains("activeConfig") && root.at("activeConfig").is_string()) {
		activeConfig = root.at("activeConfig").get<std::string>();
	} else {
		activeConfig.clear();
	}
	if (!renamingConfig.empty() && std::find(configs.begin(), configs.end(), renamingConfig) == configs.end()) {
		renamingConfig.clear();
		renameBuf[0] = 0;
		focusRenameInput = false;
	}
	if (!confirmDeleteConfig.empty() && std::find(configs.begin(), configs.end(), confirmDeleteConfig) == configs.end()) {
		confirmDeleteConfig.clear();
	}
	const int noticeSeq = root.value("configNoticeSeq", 0);
	if (noticeSeq > 0 && noticeSeq != configNoticeSeq) {
		configNoticeSeq = noticeSeq;
		configNotice = root.value("configNotice", std::string{});
		configNoticeError = root.value("configNoticeError", false);
		configNoticeTimer = configNotice.empty() ? 0.0f : 3.2f;
	}
	for (const auto& module : modules)
		anims.try_emplace("toggle|" + module.id, module.enabled ? 1.0f : 0.0f);
	if (categories.empty()) categories.push_back({"COMBAT", "Combat", "swords", {}});
	const auto* category = findCategory(activeCategory);
	if (!category) {
		selectCategory(categories.front());
	} else if ((!category->sections.empty() || !activeSection.empty()) && !currentSection(*category)) {
		selectCategory(*category);
	}
	if (!openModule.empty()) {
		const auto* module = findModule(openModule);
		if (!module || !matchesSection(*module)) setPanel("");
	}
	if (!dragModule.empty() && !findSetting(dragModule, dragSetting)) {
		draggingSlider = false;
		dragModule.clear();
		dragSetting.clear();
	}
	if (!openDropdown.empty()) {
		const auto sep = openDropdown.find('\x1f');
		if (sep == std::string::npos || !findSetting(openDropdown.substr(0, sep), openDropdown.substr(sep + 1))) {
			openDropdown.clear();
		}
	}
	if (!captureModule.empty() && (!findModule(captureModule) || (!captureSetting.empty() && !findSetting(captureModule, captureSetting)))) {
		clearCapturePending();
	}
	if (editor.active() && !findSetting(editor.module, editor.setting)) {
		editor = {};
	}
	for (auto it = pickers.begin(); it != pickers.end();) {
		const auto sep = it->first.find('|');
		if (sep == std::string::npos || !findSetting(it->first.substr(0, sep), it->first.substr(sep + 1))) {
			it = pickers.erase(it);
		} else {
			++it;
		}
	}
	for (auto it = lastSections.begin(); it != lastSections.end();) {
		if (!findCategory(it->first)) it = lastSections.erase(it);
		else ++it;
	}
	for (auto it = anims.begin(); it != anims.end();) {
		const auto sep = it->first.find('|');
		if (sep == std::string::npos) {
			++it;
			continue;
		}
		const auto prefix = it->first.substr(0, sep);
		const auto rest = it->first.substr(sep + 1);
		bool stale = false;
		if (prefix == "toggle" || prefix == "modhover" || prefix == "selected" ||
			prefix == "muted" || prefix == "togglehover" || prefix == "bindwidth") {
			stale = !findModule(rest);
		} else if (prefix == "cathover" || prefix == "catactive") {
			stale = !findCategory(rest);
		} else if (prefix == "section") {
			const auto inner = rest.find('|');
			const auto* cat = inner == std::string::npos ? nullptr : findCategory(rest.substr(0, inner));
			const auto sectionId = inner == std::string::npos ? std::string{} : rest.substr(inner + 1);
			stale = !cat || std::none_of(cat->sections.begin(), cat->sections.end(),
										 [&sectionId](const SectionUi& section) { return section.id == sectionId; });
		} else if (prefix == "dd") {
			const auto inner = rest.find('\x1f');
			stale = inner == std::string::npos || !findSetting(rest.substr(0, inner), rest.substr(inner + 1));
		} else if (prefix == "cfghover" || prefix == "cfgbtn" || prefix == "cfgdel" || prefix == "cfgexp") {
			stale = std::find(configs.begin(), configs.end(), rest) == configs.end();
		} else if (prefix == "sethover" || prefix == "settoggle" || prefix == "kbhover" ||
				   prefix == "ddhover" || prefix == "sliderhover" || prefix == "ddopt") {
			const auto inner = rest.find('|');
			const auto next = inner == std::string::npos ? std::string::npos : rest.find('|', inner + 1);
			const auto settingId = inner == std::string::npos ? std::string{}
				: next == std::string::npos ? rest.substr(inner + 1) : rest.substr(inner + 1, next - inner - 1);
			stale = inner == std::string::npos || !findSetting(rest.substr(0, inner), settingId);
		}
		if (stale) it = anims.erase(it);
		else ++it;
	}
}
}
